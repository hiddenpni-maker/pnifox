package serviceprobe

import (
	"context"
	"crypto/tls"
	"errors"
	"fmt"
	"io"
	"log"
	"math/rand"
	"net"
	"net/http"
	"strings"
	"sync"
	"time"
)

const (
	ModeOff    = "off"
	ModeShadow = "shadow"
	ModeActive = "active"

	chromeProbeUA = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
)

type Verdict string

const (
	VerdictPass         Verdict = "PASS"
	VerdictBlocked      Verdict = "BLOCKED"
	VerdictInconclusive Verdict = "INCONCLUSIVE"
	VerdictSkipped      Verdict = "SKIP"
)

type ReadinessState string

const (
	StateStarting ReadinessState = "STARTING"
	StateReady    ReadinessState = "READY"
	StateDegraded ReadinessState = "DEGRADED"
)

var (
	ErrFailClosed   = errors.New("service-probe: all exits failed (fail-closed)")
	ErrFallbackFast = errors.New("service-probe: all exits failed (fallback-fast)")
)

type ExitSpec struct {
	Name string
	Dial func(ctx context.Context, network, addr string) (net.Conn, error)
}

type ExitHealth struct {
	State        ReadinessState
	ExitIP       string
	ExitSlash24  string
	ExitLoc      string
	RTT          time.Duration
	LastError    string
	CheckedAt    time.Time
}

type ProbeResult struct {
	Verdict     Verdict
	StatusCode  int
	RTT         time.Duration
	Reason      string
	ExitSlash24 string
	CheckedAt   time.Time
}

type verdictKey struct {
	exitName string
	slash24  string
}

type serviceState struct {
	currentExit       string
	stuckSince        time.Time
	consecutivePasses map[verdictKey]int
	results           map[verdictKey]ProbeResult

	pinnedExit string
	pinUntil   time.Time

	lastProbeTrigger time.Time
	probingInFlight  bool
}

type Engine struct {
	Catalog   *ProbeCatalog
	Mode      string // "off" | "shadow" | "active"
	Now       func() time.Time
	CanaryURL string

	mu     sync.RWMutex
	exits  map[string]ExitSpec
	health map[string]ExitHealth
	states map[string]*serviceState
}

func NewEngine(cat *ProbeCatalog, mode string, exits []ExitSpec) *Engine {
	m := strings.ToLower(strings.TrimSpace(mode))
	switch m {
	case ModeOff, ModeShadow, ModeActive:
	default:
		m = ModeShadow
	}
	exMap := make(map[string]ExitSpec, len(exits))
	healthMap := make(map[string]ExitHealth, len(exits))
	for _, ex := range exits {
		if ex.Name != "" && ex.Dial != nil {
			exMap[ex.Name] = ex
			healthMap[ex.Name] = ExitHealth{State: StateStarting}
		}
	}
	return &Engine{
		Catalog:   cat,
		Mode:      m,
		Now:       time.Now,
		CanaryURL: "https://cloudflare.com/cdn-cgi/trace",
		exits:     exMap,
		health:    healthMap,
		states:    make(map[string]*serviceState),
	}
}

func (e *Engine) now() time.Time {
	if e.Now != nil {
		return e.Now()
	}
	return time.Now()
}

func (e *Engine) getOrCreateStateLocked(serviceID string) *serviceState {
	st, ok := e.states[serviceID]
	if !ok {
		st = &serviceState{
			consecutivePasses: make(map[verdictKey]int),
			results:           make(map[verdictKey]ProbeResult),
		}
		e.states[serviceID] = st
	}
	return st
}

// ComputeIPPrefix converts an IPv4 address into its /24 prefix (e.g. "77.111.247.0/24")
// or an IPv6 address into its /48 prefix for cache keying.
func ComputeIPPrefix(ipStr string) string {
	ip := net.ParseIP(strings.TrimSpace(ipStr))
	if ip == nil {
		return "unknown"
	}
	if v4 := ip.To4(); v4 != nil {
		return fmt.Sprintf("%d.%d.%d.0/24", v4[0], v4[1], v4[2])
	}
	mask := net.CIDRMask(48, 128)
	return fmt.Sprintf("%s/48", ip.Mask(mask).String())
}

// SetExitHealth manually updates an exit's readiness state (also used in tests & canary loop).
func (e *Engine) SetExitHealth(exitName string, h ExitHealth) {
	e.mu.Lock()
	defer e.mu.Unlock()
	if h.ExitSlash24 == "" && h.ExitIP != "" {
		h.ExitSlash24 = ComputeIPPrefix(h.ExitIP)
	}
	if h.CheckedAt.IsZero() {
		h.CheckedAt = e.now()
	}
	e.health[exitName] = h
}

func (e *Engine) ExitHealthSnapshot(exitName string) ExitHealth {
	e.mu.RLock()
	defer e.mu.RUnlock()
	return e.health[exitName]
}

// ProbeExitCanary checks whether exit is READY via cdn-cgi/trace and extracts its IP, /24, and loc.
func ProbeExitCanary(ctx context.Context, exit ExitSpec, canaryURL string) ExitHealth {
	if canaryURL == "" {
		canaryURL = "https://cloudflare.com/cdn-cgi/trace"
	}
	start := time.Now()
	pctx, cancel := context.WithTimeout(ctx, 6*time.Second)
	defer cancel()

	tr := &http.Transport{
		DialContext: func(dctx context.Context, network, addr string) (net.Conn, error) {
			return exit.Dial(dctx, network, addr)
		},
		TLSClientConfig:   &tls.Config{MinVersion: tls.VersionTLS12},
		DisableKeepAlives: true,
	}
	defer tr.CloseIdleConnections()

	client := &http.Client{Transport: tr, Timeout: 6 * time.Second}
	req, err := http.NewRequestWithContext(pctx, http.MethodGet, canaryURL, nil)
	if err != nil {
		return ExitHealth{State: StateStarting, LastError: err.Error(), CheckedAt: time.Now()}
	}
	req.Header.Set("User-Agent", chromeProbeUA)

	resp, err := client.Do(req)
	rtt := time.Since(start)
	if err != nil {
		return ExitHealth{State: StateStarting, RTT: rtt, LastError: err.Error(), CheckedAt: time.Now()}
	}
	defer resp.Body.Close()

	if resp.StatusCode != http.StatusOK {
		return ExitHealth{State: StateDegraded, RTT: rtt, LastError: fmt.Sprintf("canary_http_%d", resp.StatusCode), CheckedAt: time.Now()}
	}
	body, _ := io.ReadAll(io.LimitReader(resp.Body, 4096))
	var ip, loc string
	for _, line := range strings.Split(string(body), "\n") {
		line = strings.TrimSpace(line)
		if strings.HasPrefix(line, "ip=") {
			ip = strings.TrimPrefix(line, "ip=")
		} else if strings.HasPrefix(line, "loc=") {
			loc = strings.TrimPrefix(line, "loc=")
		}
	}
	if ip == "" {
		return ExitHealth{State: StateDegraded, RTT: rtt, LastError: "canary_missing_ip", CheckedAt: time.Now()}
	}
	return ExitHealth{
		State:       StateReady,
		ExitIP:      ip,
		ExitSlash24: ComputeIPPrefix(ip),
		ExitLoc:     loc,
		RTT:         rtt,
		CheckedAt:   time.Now(),
	}
}

// PinServiceExit manually pins a service to a specific named exit for ttl
// (backs the one-tap "This service isn't working -> next exit" button).
func (e *Engine) PinServiceExit(serviceID, exitName string, ttl time.Duration) error {
	if e.Catalog == nil || e.Catalog.ServiceByID(serviceID) == nil {
		return fmt.Errorf("unknown service %q", serviceID)
	}
	e.mu.Lock()
	defer e.mu.Unlock()
	if _, ok := e.exits[exitName]; !ok {
		return fmt.Errorf("unknown exit %q", exitName)
	}
	if ttl <= 0 {
		ttl = 15 * time.Minute
	}
	st := e.getOrCreateStateLocked(serviceID)
	now := e.now()
	st.pinnedExit = exitName
	st.pinUntil = now.Add(ttl)
	st.currentExit = exitName
	st.stuckSince = now
	return nil
}

// RecordProbeOutcome updates the capability matrix with 3-state verdicts, /24 keying,
// and anti-flapping hysteresis. Only definitive BLOCKED triggers a switch away from currentExit.
func (e *Engine) RecordProbeOutcome(serviceID, exitName string, res ProbeResult) {
	svc := e.Catalog.ServiceByID(serviceID)
	if svc == nil {
		return
	}
	e.mu.Lock()
	defer e.mu.Unlock()

	now := res.CheckedAt
	if now.IsZero() {
		now = e.now()
		res.CheckedAt = now
	}
	slash24 := res.ExitSlash24
	if slash24 == "" {
		slash24 = e.health[exitName].ExitSlash24
	}
	if slash24 == "" {
		slash24 = "unknown"
	}
	res.ExitSlash24 = slash24
	key := verdictKey{exitName: exitName, slash24: slash24}

	st := e.getOrCreateStateLocked(serviceID)
	st.results[key] = res

	switch res.Verdict {
	case VerdictPass:
		st.consecutivePasses[key]++
	case VerdictBlocked:
		st.consecutivePasses[key] = 0
	case VerdictInconclusive, VerdictSkipped:
		// INCONCLUSIVE never resets or forces a switch.
		return
	}

	if st.pinnedExit != "" && now.Before(st.pinUntil) {
		return
	}

	if st.currentExit == "" {
		if res.Verdict == VerdictPass {
			st.currentExit = exitName
			st.stuckSince = now
		}
		return
	}

	// Only a definitive BLOCKED verdict moves away from currentExit.
	if st.currentExit == exitName && res.Verdict == VerdictBlocked {
		if svc.DisableAutoSwitch {
			return
		}
		for _, cand := range svc.PreferExits {
			if cand == exitName {
				continue
			}
			if _, exists := e.exits[cand]; !exists {
				continue
			}
			cKey := verdictKey{exitName: cand, slash24: e.currentSlash24Locked(cand)}
			if r, ok := st.results[cKey]; ok && r.Verdict == VerdictPass {
				st.currentExit = cand
				st.stuckSince = now
				return
			}
		}
		st.currentExit = ""
		return
	}

	// Anti-flapping promotion: only promote to a higher-priority exit if:
	// 1. Auto-switch is allowed
	// 2. MinStickSec has elapsed on currentExit
	// 3. Candidate (/24) has >= PromoteConsecutivePasses consecutive PASS verdicts
	if svc.DisableAutoSwitch || res.Verdict != VerdictPass || st.currentExit == exitName {
		return
	}
	curIdx := exitPriorityIndex(svc.PreferExits, st.currentExit)
	candIdx := exitPriorityIndex(svc.PreferExits, exitName)
	if candIdx < 0 || (curIdx >= 0 && candIdx >= curIdx) {
		return
	}
	minStick := time.Duration(e.Catalog.MinStickSec) * time.Second
	if now.Sub(st.stuckSince) < minStick {
		return
	}
	if st.consecutivePasses[key] < e.Catalog.PromoteConsecutivePasses {
		return
	}
	st.currentExit = exitName
	st.stuckSince = now
}

func (e *Engine) currentSlash24Locked(exitName string) string {
	if h, ok := e.health[exitName]; ok && h.ExitSlash24 != "" {
		return h.ExitSlash24
	}
	return "unknown"
}

// SelectExit returns the chosen named exit for a matched service according to
// manual pins, sticky state, /24-keyed verdicts, bootstrap fallback, and fail-closed policy.
func (e *Engine) SelectExit(serviceID string) (string, error) {
	svc := e.Catalog.ServiceByID(serviceID)
	if svc == nil {
		return "", fmt.Errorf("unknown service %q", serviceID)
	}
	e.mu.RLock()
	defer e.mu.RUnlock()

	now := e.now()
	st := e.states[serviceID]

	// 1. Active manual pin always wins.
	if st != nil && st.pinnedExit != "" && now.Before(st.pinUntil) {
		if _, ok := e.exits[st.pinnedExit]; ok {
			return st.pinnedExit, nil
		}
	}

	// 2. No-probe services (e.g. finance_strict) always stay on bootstrap_exit.
	if svc.Probe.Type == "none" {
		if svc.BootstrapExit != "" {
			if _, ok := e.exits[svc.BootstrapExit]; ok {
				return svc.BootstrapExit, nil
			}
		}
		for _, cand := range svc.PreferExits {
			if _, ok := e.exits[cand]; ok {
				return cand, nil
			}
		}
		return "", ErrFailClosed
	}

	// 3. Current sticky exit if not definitively BLOCKED on its current /24.
	if st != nil && st.currentExit != "" {
		if _, ok := e.exits[st.currentExit]; ok {
			curKey := verdictKey{exitName: st.currentExit, slash24: e.currentSlash24Locked(st.currentExit)}
			if r, hasRes := st.results[curKey]; !hasRes || r.Verdict != VerdictBlocked || svc.DisableAutoSwitch {
				return st.currentExit, nil
			}
		}
	}

	// 4. Before verdicts exist for active /24s, use safe bootstrap_exit without blocking startup.
	hasAnyDefinitive := false
	if st != nil {
		for _, cand := range svc.PreferExits {
			if _, ok := e.exits[cand]; !ok {
				continue
			}
			cKey := verdictKey{exitName: cand, slash24: e.currentSlash24Locked(cand)}
			if r, ok := st.results[cKey]; ok {
				if r.Verdict == VerdictPass {
					return cand, nil
				}
				if r.Verdict == VerdictBlocked {
					hasAnyDefinitive = true
				}
			}
		}
	}
	if !hasAnyDefinitive {
		if svc.BootstrapExit != "" {
			if _, ok := e.exits[svc.BootstrapExit]; ok {
				return svc.BootstrapExit, nil
			}
		}
		for _, cand := range svc.PreferExits {
			if _, ok := e.exits[cand]; ok {
				return cand, nil
			}
		}
	}

	if svc.OnAllFail == "fallback_fast" {
		return "", ErrFallbackFast
	}
	return "", ErrFailClosed
}

// ProbeServiceOnExit executes a single lightweight HTTP or TCP capability probe through exit
// and returns a 3-state verdict (PASS / BLOCKED / INCONCLUSIVE).
func ProbeServiceOnExit(ctx context.Context, svc *ServiceRule, exit ExitSpec, exitSlash24 string) ProbeResult {
	if svc.Probe.Type == "none" {
		return ProbeResult{Verdict: VerdictSkipped, Reason: "no_probe_policy", ExitSlash24: exitSlash24, CheckedAt: time.Now()}
	}
	start := time.Now()
	timeout := time.Duration(svc.Probe.TimeoutMs) * time.Millisecond
	if timeout <= 0 {
		timeout = 5 * time.Second
	}
	pctx, cancel := context.WithTimeout(ctx, timeout)
	defer cancel()

	if svc.Probe.Type == "tcp" {
		conn, err := exit.Dial(pctx, "tcp", svc.Probe.Target)
		rtt := time.Since(start)
		if err != nil {
			// Distinguish HTTP 500/502 proxy rejection (BLOCKED by exit) vs generic timeout (INCONCLUSIVE).
			msg := strings.ToLower(err.Error())
			if strings.Contains(msg, " 502 ") || strings.Contains(msg, "status 502") || strings.Contains(msg, "bad gateway") ||
				strings.Contains(msg, " 500 ") || strings.Contains(msg, "status 500") ||
				strings.Contains(msg, " 403 ") || strings.Contains(msg, "status 403") || strings.Contains(msg, "forbidden") {
				return ProbeResult{Verdict: VerdictBlocked, RTT: rtt, Reason: err.Error(), ExitSlash24: exitSlash24, CheckedAt: time.Now()}
			}
			return ProbeResult{Verdict: VerdictInconclusive, RTT: rtt, Reason: err.Error(), ExitSlash24: exitSlash24, CheckedAt: time.Now()}
		}
		_ = conn.Close()
		return ProbeResult{Verdict: VerdictPass, RTT: rtt, Reason: "tcp_ok", ExitSlash24: exitSlash24, CheckedAt: time.Now()}
	}

	tr := &http.Transport{
		DialContext: func(dctx context.Context, network, addr string) (net.Conn, error) {
			return exit.Dial(dctx, network, addr)
		},
		TLSClientConfig:   &tls.Config{MinVersion: tls.VersionTLS12},
		DisableKeepAlives: true,
	}
	defer tr.CloseIdleConnections()

	client := &http.Client{
		Transport: tr,
		Timeout:   timeout,
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}

	method := strings.ToUpper(strings.TrimSpace(svc.Probe.Method))
	if method == "" {
		method = http.MethodGet
	}
	req, err := http.NewRequestWithContext(pctx, method, svc.Probe.URL, nil)
	if err != nil {
		return ProbeResult{Verdict: VerdictInconclusive, RTT: time.Since(start), Reason: err.Error(), ExitSlash24: exitSlash24, CheckedAt: time.Now()}
	}
	req.Header.Set("User-Agent", chromeProbeUA)
	req.Header.Set("Accept-Language", "en-US,en;q=0.9")

	resp, err := client.Do(req)
	rtt := time.Since(start)
	if err != nil {
		return ProbeResult{Verdict: VerdictInconclusive, RTT: rtt, Reason: err.Error(), ExitSlash24: exitSlash24, CheckedAt: time.Now()}
	}
	defer resp.Body.Close()

	code := resp.StatusCode

	// Cloudflare bot challenge header is always INCONCLUSIVE (not a definitive geo-block).
	if strings.EqualFold(strings.TrimSpace(resp.Header.Get("cf-mitigated")), "challenge") {
		return ProbeResult{Verdict: VerdictInconclusive, StatusCode: code, RTT: rtt, Reason: "cf_mitigated_challenge", ExitSlash24: exitSlash24, CheckedAt: time.Now()}
	}

	// Rate-limits and transient 5xx are INCONCLUSIVE.
	if code == http.StatusTooManyRequests || code >= 500 {
		return ProbeResult{Verdict: VerdictInconclusive, StatusCode: code, RTT: rtt, Reason: fmt.Sprintf("transient_http_%d", code), ExitSlash24: exitSlash24, CheckedAt: time.Now()}
	}

	// Check inconclusive redirects first (e.g. google.com/sorry CAPTCHA).
	loc := strings.ToLower(resp.Header.Get("Location"))
	if loc != "" {
		for _, needle := range svc.Probe.InconclusiveLocationContains {
			if needle != "" && strings.Contains(loc, strings.ToLower(needle)) {
				return ProbeResult{Verdict: VerdictInconclusive, StatusCode: code, RTT: rtt, Reason: "inconclusive_location:" + needle, ExitSlash24: exitSlash24, CheckedAt: time.Now()}
			}
		}
		for _, needle := range svc.Probe.RejectLocationContains {
			if needle != "" && strings.Contains(loc, strings.ToLower(needle)) {
				return ProbeResult{Verdict: VerdictBlocked, StatusCode: code, RTT: rtt, Reason: "reject_location:" + needle, ExitSlash24: exitSlash24, CheckedAt: time.Now()}
			}
		}
	}

	for _, rej := range svc.Probe.RejectStatus {
		if code == rej {
			return ProbeResult{Verdict: VerdictBlocked, StatusCode: code, RTT: rtt, Reason: fmt.Sprintf("reject_status_%d", code), ExitSlash24: exitSlash24, CheckedAt: time.Now()}
		}
	}

	if method != http.MethodHead && len(svc.Probe.RejectBodyContains) > 0 {
		limit := int64(svc.Probe.MaxBodyBytes)
		if limit <= 0 {
			limit = 8192
		}
		bodyBytes, _ := io.ReadAll(io.LimitReader(resp.Body, limit))
		bodyLower := strings.ToLower(string(bodyBytes))
		for _, needle := range svc.Probe.RejectBodyContains {
			if needle != "" && strings.Contains(bodyLower, strings.ToLower(needle)) {
				return ProbeResult{Verdict: VerdictBlocked, StatusCode: code, RTT: rtt, Reason: "reject_body:" + needle, ExitSlash24: exitSlash24, CheckedAt: time.Now()}
			}
		}
	}

	if len(svc.Probe.ExpectStatus) > 0 {
		matched := false
		for _, exp := range svc.Probe.ExpectStatus {
			if code == exp {
				matched = true
				break
			}
		}
		if !matched {
			return ProbeResult{Verdict: VerdictInconclusive, StatusCode: code, RTT: rtt, Reason: fmt.Sprintf("unexpected_status_%d", code), ExitSlash24: exitSlash24, CheckedAt: time.Now()}
		}
	}

	return ProbeResult{Verdict: VerdictPass, StatusCode: code, RTT: rtt, Reason: "ok", ExitSlash24: exitSlash24, CheckedAt: time.Now()}
}

// StartReadinessWatcher monitors exits via canary until READY, then refreshes periodically with jitter.
// Service probes NEVER fire on exits in STARTING state.
func (e *Engine) StartReadinessWatcher(ctx context.Context) {
	if e == nil || e.Mode == ModeOff || len(e.exits) == 0 {
		return
	}
	e.mu.RLock()
	exitList := make([]ExitSpec, 0, len(e.exits))
	for _, ex := range e.exits {
		exitList = append(exitList, ex)
	}
	e.mu.RUnlock()

	for _, ex := range exitList {
		go func(exit ExitSpec) {
			backoff := 5 * time.Second
			for {
				select {
				case <-ctx.Done():
					return
				case <-time.After(backoff):
				}
				h := ProbeExitCanary(ctx, exit, e.CanaryURL)
				prev := e.ExitHealthSnapshot(exit.Name)
				e.SetExitHealth(exit.Name, h)
				if h.State == StateReady {
					if prev.State != StateReady || prev.ExitSlash24 != h.ExitSlash24 {
						log.Printf("[service-probe][%s] exit=%s state=READY ip=%s slash24=%s loc=%s rtt=%dms",
							e.Mode, exit.Name, h.ExitIP, h.ExitSlash24, h.ExitLoc, h.RTT.Milliseconds())
					}
					// Re-check readiness every 10-14 minutes with jitter.
					backoff = 10*time.Minute + time.Duration(rand.Intn(240))*time.Second
				} else {
					if backoff < 90*time.Second {
						backoff *= 2
						if backoff > 90*time.Second {
							backoff = 90 * time.Second
						}
					}
				}
			}
		}(ex)
	}
}

// NotifyServiceAccess triggers a lazy on-demand probe for serviceID ONLY when a user actually
// accesses a matching domain/CIDR, and ONLY against exits that are currently READY.
func (e *Engine) NotifyServiceAccess(ctx context.Context, serviceID string) {
	if e == nil || e.Catalog == nil || e.Mode == ModeOff {
		return
	}
	svc := e.Catalog.ServiceByID(serviceID)
	if svc == nil || svc.Probe.Type == "none" {
		return
	}
	now := e.now()
	ttl := time.Duration(e.Catalog.CacheTTLSec) * time.Second

	e.mu.Lock()
	st := e.getOrCreateStateLocked(serviceID)
	if st.probingInFlight || (!st.lastProbeTrigger.IsZero() && now.Sub(st.lastProbeTrigger) < 60*time.Second) {
		e.mu.Unlock()
		return
	}

	type probeTask struct {
		exit    ExitSpec
		slash24 string
	}
	var tasks []probeTask
	for _, exName := range svc.PreferExits {
		ex, ok := e.exits[exName]
		if !ok {
			continue
		}
		h := e.health[exName]
		if h.State != StateReady {
			continue
		}
		key := verdictKey{exitName: exName, slash24: h.ExitSlash24}
		if prev, hasPrev := st.results[key]; hasPrev && now.Sub(prev.CheckedAt) < ttl {
			continue
		}
		tasks = append(tasks, probeTask{exit: ex, slash24: h.ExitSlash24})
	}
	if len(tasks) == 0 {
		e.mu.Unlock()
		return
	}
	st.probingInFlight = true
	st.lastProbeTrigger = now
	e.mu.Unlock()

	go func() {
		defer func() {
			e.mu.Lock()
			st.probingInFlight = false
			e.mu.Unlock()
		}()
		for _, t := range tasks {
			// Small random jitter between probes (150-650ms).
			select {
			case <-ctx.Done():
				return
			case <-time.After(time.Duration(150+rand.Intn(500)) * time.Millisecond):
			}
			res := ProbeServiceOnExit(ctx, svc, t.exit, t.slash24)
			if ctx.Err() != nil {
				return
			}
			e.RecordProbeOutcome(svc.ID, t.exit.Name, res)
			log.Printf("[service-probe][%s] service=%s exit=%s slash24=%s verdict=%s code=%d rtt=%dms reason=%s",
				e.Mode, svc.ID, t.exit.Name, t.slash24, res.Verdict, res.StatusCode, res.RTT.Milliseconds(), res.Reason)
		}
	}()
}

// CheckRow represents one cell in the `pnifox-core --mode check` matrix output.
type CheckRow struct {
	ServiceID string
	ExitName  string
	Result    ProbeResult
}

// RunCheckMatrix probes readiness on all exits, then runs all catalog probes concurrently
// and returns exit health + matrix rows (used by `pnifox-core --mode check`).
func (e *Engine) RunCheckMatrix(ctx context.Context) (map[string]ExitHealth, []CheckRow) {
	e.mu.RLock()
	exitList := make([]ExitSpec, 0, len(e.exits))
	for _, ex := range e.exits {
		exitList = append(exitList, ex)
	}
	e.mu.RUnlock()

	healthOut := make(map[string]ExitHealth, len(exitList))
	var hMu sync.Mutex
	var hWg sync.WaitGroup
	for _, ex := range exitList {
		hWg.Add(1)
		go func(exit ExitSpec) {
			defer hWg.Done()
			h := ProbeExitCanary(ctx, exit, e.CanaryURL)
			e.SetExitHealth(exit.Name, h)
			hMu.Lock()
			healthOut[exit.Name] = h
			hMu.Unlock()
		}(ex)
	}
	hWg.Wait()

	var rows []CheckRow
	var rMu sync.Mutex
	var wg sync.WaitGroup
	sem := make(chan struct{}, 4)

	for i := range e.Catalog.Services {
		svc := &e.Catalog.Services[i]
		for _, ex := range exitList {
			h := healthOut[ex.Name]
			if svc.Probe.Type == "none" {
				rMu.Lock()
				rows = append(rows, CheckRow{
					ServiceID: svc.ID,
					ExitName:  ex.Name,
					Result:    ProbeResult{Verdict: VerdictSkipped, Reason: "no_probe_policy", ExitSlash24: h.ExitSlash24},
				})
				rMu.Unlock()
				continue
			}
			if h.State != StateReady {
				rMu.Lock()
				rows = append(rows, CheckRow{
					ServiceID: svc.ID,
					ExitName:  ex.Name,
					Result:    ProbeResult{Verdict: VerdictInconclusive, Reason: "exit_not_ready:" + h.LastError},
				})
				rMu.Unlock()
				continue
			}
			wg.Add(1)
			go func(s *ServiceRule, exit ExitSpec, slash24 string) {
				defer wg.Done()
				select {
				case sem <- struct{}{}:
					defer func() { <-sem }()
				case <-ctx.Done():
					return
				}
				res := ProbeServiceOnExit(ctx, s, exit, slash24)
				rMu.Lock()
				rows = append(rows, CheckRow{ServiceID: s.ID, ExitName: exit.Name, Result: res})
				rMu.Unlock()
			}(svc, ex, h.ExitSlash24)
		}
	}
	wg.Wait()
	return healthOut, rows
}

func exitPriorityIndex(prefer []string, name string) int {
	for i, p := range prefer {
		if p == name {
			return i
		}
	}
	return -1
}
