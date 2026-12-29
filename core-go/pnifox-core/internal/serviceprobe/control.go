package serviceprobe

import (
	"context"
	"crypto/subtle"
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"strconv"
	"strings"
	"time"
)

type StatusSnapshot struct {
	Mode     string                      `json:"mode"`
	Exits    map[string]ExitHealthStatus `json:"exits"`
	Services []ServiceStatusRow          `json:"services"`
}

type ExitHealthStatus struct {
	State   ReadinessState `json:"state"`
	Slash24 string         `json:"slash24"`
	Loc     string         `json:"loc"`
	RTTMs   int64          `json:"rtt_ms"`
}

type ServiceStatusRow struct {
	ID             string   `json:"id"`
	CurrentExit    string   `json:"current_exit"`
	PinnedExit     string   `json:"pinned_exit,omitempty"`
	PinRemainingS  int64    `json:"pin_remaining_sec,omitempty"`
	PreferExits    []string `json:"prefer_exits"`
	AutoSwitch     bool     `json:"auto_switch"`
	ProbeType      string   `json:"probe_type"`
}

// Snapshot returns an observability summary of all exits and service sticky/pin states.
func (e *Engine) Snapshot() StatusSnapshot {
	e.mu.RLock()
	defer e.mu.RUnlock()

	now := e.now()
	exitsOut := make(map[string]ExitHealthStatus, len(e.health))
	for name, h := range e.health {
		exitsOut[name] = ExitHealthStatus{
			State:   h.State,
			Slash24: h.ExitSlash24,
			Loc:     h.ExitLoc,
			RTTMs:   h.RTT.Milliseconds(),
		}
	}
	var svcOut []ServiceStatusRow
	if e.Catalog != nil {
		for _, svc := range e.Catalog.Services {
			row := ServiceStatusRow{
				ID:          svc.ID,
				PreferExits: svc.PreferExits,
				AutoSwitch:  !svc.DisableAutoSwitch,
				ProbeType:   svc.Probe.Type,
			}
			if st, ok := e.states[svc.ID]; ok {
				row.CurrentExit = st.currentExit
				if st.pinnedExit != "" && now.Before(st.pinUntil) {
					row.PinnedExit = st.pinnedExit
					row.PinRemainingS = int64(st.pinUntil.Sub(now).Seconds())
				}
			}
			if row.CurrentExit == "" {
				row.CurrentExit = svc.BootstrapExit
			}
			svcOut = append(svcOut, row)
		}
	}
	return StatusSnapshot{
		Mode:     e.Mode,
		Exits:    exitsOut,
		Services: svcOut,
	}
}

// CycleNextExit pins serviceID to the next available exit in its prefer_exits list for ttl.
// Returns the newly pinned exit name.
func (e *Engine) CycleNextExit(serviceID string, ttl time.Duration) (string, error) {
	svc := e.Catalog.ServiceByID(serviceID)
	if svc == nil {
		return "", fmt.Errorf("unknown service %q", serviceID)
	}
	if ttl <= 0 {
		ttl = 2 * time.Hour
	}
	if ttl > 24*time.Hour {
		ttl = 24 * time.Hour
	}
	e.mu.Lock()
	defer e.mu.Unlock()

	var available []string
	for _, cand := range svc.PreferExits {
		if _, ok := e.exits[cand]; ok {
			available = append(available, cand)
		}
	}
	if len(available) == 0 {
		return "", fmt.Errorf("no configured exits for service %q", serviceID)
	}
	st := e.getOrCreateStateLocked(serviceID)
	cur := st.currentExit
	if cur == "" {
		cur = svc.BootstrapExit
	}
	nextIdx := 0
	for i, name := range available {
		if name == cur {
			nextIdx = (i + 1) % len(available)
			break
		}
	}
	chosen := available[nextIdx]
	now := e.now()
	st.pinnedExit = chosen
	st.pinUntil = now.Add(ttl)
	st.currentExit = chosen
	st.stuckSince = now
	return chosen, nil
}

// ControlHandler exposes localhost-only GET /status and POST /override?service=&exit=&ttl_min=.
// When bearerToken is non-empty, every request MUST present "Authorization: Bearer <token>"
// verified with crypto/subtle.ConstantTimeCompare.
func (e *Engine) ControlHandler(bearerToken string) http.Handler {
	mux := http.NewServeMux()
	checkAuth := func(w http.ResponseWriter, r *http.Request) bool {
		if bearerToken == "" {
			http.Error(w, "control token not configured", http.StatusForbidden)
			return false
		}
		auth := r.Header.Get("Authorization")
		if !strings.HasPrefix(auth, "Bearer ") {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return false
		}
		got := strings.TrimPrefix(auth, "Bearer ")
		if subtle.ConstantTimeCompare([]byte(got), []byte(bearerToken)) != 1 {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return false
		}
		return true
	}

	mux.HandleFunc("/status", func(w http.ResponseWriter, r *http.Request) {
		if !checkAuth(w, r) {
			return
		}
		if r.Method != http.MethodGet {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(e.Snapshot())
	})

	mux.HandleFunc("/override", func(w http.ResponseWriter, r *http.Request) {
		if !checkAuth(w, r) {
			return
		}
		if r.Method != http.MethodPost {
			http.Error(w, "method not allowed", http.StatusMethodNotAllowed)
			return
		}
		serviceID := strings.TrimSpace(r.URL.Query().Get("service"))
		exitArg := strings.TrimSpace(r.URL.Query().Get("exit"))
		ttlMin := 120
		if rawTTL := strings.TrimSpace(r.URL.Query().Get("ttl_min")); rawTTL != "" {
			parsed, pErr := strconv.Atoi(rawTTL)
			if pErr != nil || parsed <= 0 {
				http.Error(w, "invalid ttl_min: must be a positive integer", http.StatusBadRequest)
				return
			}
			ttlMin = parsed
		}
		if ttlMin > 24*60 {
			ttlMin = 24 * 60
		}
		ttl := time.Duration(ttlMin) * time.Minute

		var chosen string
		var err error
		if exitArg == "" || strings.EqualFold(exitArg, "next") {
			chosen, err = e.CycleNextExit(serviceID, ttl)
		} else {
			err = e.PinServiceExit(serviceID, exitArg, ttl)
			chosen = exitArg
		}
		if err != nil {
			http.Error(w, err.Error(), http.StatusBadRequest)
			return
		}
		w.Header().Set("Content-Type", "application/json")
		_ = json.NewEncoder(w).Encode(map[string]any{
			"service":     serviceID,
			"pinned_exit": chosen,
			"ttl_min":     ttlMin,
		})
	})

	return mux
}

// ServeControl starts the localhost authenticated HTTP control API until ctx is cancelled.
func (e *Engine) ServeControl(ctx context.Context, bindAddr, bearerToken string, onReady func(addr string)) error {
	ln, err := net.Listen("tcp", bindAddr)
	if err != nil {
		return err
	}
	if onReady != nil {
		onReady(ln.Addr().String())
	}
	srv := &http.Server{
		Handler:           e.ControlHandler(bearerToken),
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       15 * time.Second,
		WriteTimeout:      15 * time.Second,
		IdleTimeout:       60 * time.Second,
	}
	go func() {
		<-ctx.Done()
		_ = srv.Close()
	}()
	if err := srv.Serve(ln); err != nil && err != http.ErrServerClosed {
		return err
	}
	return nil
}
