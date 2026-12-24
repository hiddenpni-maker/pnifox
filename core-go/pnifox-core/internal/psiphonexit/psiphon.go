package psiphonexit

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/Psiphon-Labs/psiphon-tunnel-core/psiphon"

	"ir.pnifox/pnifox-core/internal/socks"
)

const (
	defaultPropagationChannelID = "FFFFFFFFFFFFFFFF"
	defaultSponsorID            = "FFFFFFFFFFFFFFFF"
	defaultRemoteServerListURL  = "https://s3.amazonaws.com//psiphon/web/mjr4-p23r-puwl/server_list_compressed"
	defaultRemoteServerListPub  = "MIICIDANBgkqhkiG9w0BAQEFAAOCAg0AMIICCAKCAgEAt7Ls+/39r+T6zNW7GiVpJfzq/xvL9SBH5rIFnk0RXYEYavax3WS6HOD35eTAqn8AniOwiH+DOkvgSKF2caqk/y1dfq47Pdymtwzp9ikpB1C5OfAysXzBiwVJlCdajBKvBZDerV1cMvRzCKvKwRmvDmHgphQQ7WfXIGbRbmmk6opMBh3roE42KcotLFtqp0RRwLtcBRNtCdsrVsjiI1Lqz/lH+T61sGjSjQ3CHMuZYSQJZo/KrvzgQXpkaCTdbObxHqb6/+i1qaVOfEsvjoiyzTxJADvSytVtcTjijhPEV6XskJVHE1Zgl+7rATr/pDQkw6DPCNBS1+Y6fy7GstZALQXwEDN/qhQI9kWkHijT8ns+i1vGg00Mk/6J75arLhqcodWsdeG/M/moWgqQAnlZAGVtJI1OgeF5fsPpXu4kctOfuZlGjVZXQNW34aOzm8r8S0eVZitPlbhcPiR4gT/aSMz/wd8lZlzZYsje/Jr8u/YtlwjjreZrGRmG8KMOzukV3lLmMppXFMvl4bxv6YFEmIuTsOhbLTwFgh7KYNjodLj/LsqRVfwz31PgWQFTEPICV7GCvgVlPRxnofqKSjgTWI4mxDhBpVcATvaoBl1L/6WLbFvBsoAUBItWwctO2xalKxF5szhGm8lccoc5MZr8kfE0uxMgsxz4er68iCID+rsCAQM="
)

// ErrRegionUnavailable is returned immediately when Psiphon reports its live AvailableEgressRegions
// and the requested non-empty Country code is absent (e.g. TR), preventing a 45s silent timeout.
var ErrRegionUnavailable = errors.New("psiphon-exit: requested egress region is unavailable")

func containsRegion(regions []string, want string) bool {
	w := strings.ToUpper(strings.TrimSpace(want))
	if w == "" {
		return true
	}
	for _, r := range regions {
		if strings.EqualFold(strings.TrimSpace(r), w) {
			return true
		}
	}
	return false
}

// Config configures the embedded Psiphon-over-MASQUE clean foreign-IP exit.
type Config struct {
	DataDir        string
	Country        string // Optional ISO-2 egress region (e.g. "DE", "NL", "US", "GB"), empty = fastest auto
	UpstreamDial   func(ctx context.Context, network, addr string) (net.Conn, error)
	ConnectTimeout time.Duration
	Logf           func(format string, args ...any)
}

// Exit represents a live embedded Psiphon clean foreign-IP exit chained over MASQUE.
type Exit struct {
	cancel    context.CancelFunc
	socksAddr string
	done      chan struct{}
	closeOnce sync.Once
}

var (
	psiphonStartMu sync.Mutex
	psiphonActive  atomic.Bool
)

// Start launches an embedded Psiphon controller chained through cfg.UpstreamDial (outer MASQUE)
// and waits until a clean foreign-IP tunnel and local SOCKS5 port are ready.
func Start(ctx context.Context, cfg Config) (*Exit, error) {
	psiphonStartMu.Lock()
	if psiphonActive.Load() {
		psiphonStartMu.Unlock()
		return nil, errors.New("psiphon-exit: another embedded Psiphon controller is already active")
	}
	psiphonActive.Store(true)
	released := false
	releaseActive := func() {
		if !released {
			released = true
			psiphonActive.Store(false)
		}
	}
	psiphonStartMu.Unlock()
	defer func() {
		// Release only if controller goroutine was not started.
		if !released {
			// Caller clears `released = true` right before launching controller goroutine.
		}
	}()
	logf := cfg.Logf
	if logf == nil {
		logf = func(string, ...any) {}
	}
	dataDir := strings.TrimSpace(cfg.DataDir)
	if dataDir == "" {
		dataDir = "pnifox-psiphon-cache"
	}
	absDataDir, err := filepath.Abs(dataDir)
	if err != nil {
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: resolve data dir: %w", err)
	}
	if err := os.MkdirAll(absDataDir, 0o700); err != nil {
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: create data dir: %w", err)
	}
	timeout := cfg.ConnectTimeout
	if timeout <= 0 {
		timeout = 45 * time.Second
	}

	runCtx, cancel := context.WithCancel(ctx)

	var upstreamURL string
	if cfg.UpstreamDial != nil {
		bridgeReady := make(chan string, 1)
		bridgeErr := make(chan error, 1)
		bridgeSrv := &socks.Server{
			BindAddr: "127.0.0.1:0",
			Dial:     cfg.UpstreamDial,
		}
		go func() {
			err := bridgeSrv.ListenAndServe(runCtx, func(addr string) {
				bridgeReady <- addr
			})
			if err != nil && runCtx.Err() == nil {
				bridgeErr <- err
			}
		}()
		select {
		case addr := <-bridgeReady:
			upstreamURL = "socks5://" + addr
			logf("[psiphon-exit] internal MASQUE SOCKS5 bridge listening on %s", addr)
		case bErr := <-bridgeErr:
			cancel()
			releaseActive()
			return nil, fmt.Errorf("psiphon-exit: start MASQUE bridge: %w", bErr)
		case <-time.After(3 * time.Second):
			cancel()
			releaseActive()
			return nil, errors.New("psiphon-exit: timed out starting internal MASQUE bridge")
		case <-ctx.Done():
			cancel()
			releaseActive()
			return nil, ctx.Err()
		}
	}

	country := strings.ToUpper(strings.TrimSpace(cfg.Country))
	rawCfg := map[string]any{
		"ClientPlatform":                       "pnifox-core",
		"ClientVersion":                        "1",
		"PropagationChannelId":                 defaultPropagationChannelID,
		"SponsorId":                            defaultSponsorID,
		"RemoteServerListUrl":                  defaultRemoteServerListURL,
		"RemoteServerListSignaturePublicKey":   defaultRemoteServerListPub,
		"DataRootDirectory":                    absDataDir,
		"LocalSocksProxyPort":                  0,
		"DisableLocalHTTPProxy":                true,
		"UseIndistinguishableTLS":              true,
		"EmitDiagnosticNotices":                false,
		"EgressRegion":                         country,
		"UpstreamProxyAllowAllServerEntrySources": true,
	}
	if upstreamURL != "" {
		rawCfg["UpstreamProxyUrl"] = upstreamURL
	}
	cfgBytes, err := json.Marshal(rawCfg)
	if err != nil {
		cancel()
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: marshal config: %w", err)
	}

	var socksPort atomic.Int32
	var tunnelUp atomic.Bool
	readyCh := make(chan struct{})
	var readyOnce sync.Once
	unavailableRegionCh := make(chan string, 1)
	var unavailableOnce sync.Once
	checkReady := func() {
		if socksPort.Load() > 0 && tunnelUp.Load() {
			readyOnce.Do(func() { close(readyCh) })
		}
	}

	psiphon.ResetNoticeWriter()
	if err := psiphon.SetNoticeWriter(psiphon.NewNoticeReceiver(func(notice []byte) {
		var msg struct {
			NoticeType string          `json:"noticeType"`
			Data       json.RawMessage `json:"data"`
		}
		if json.Unmarshal(notice, &msg) != nil {
			return
		}
		switch msg.NoticeType {
		case "AvailableEgressRegions":
			var d struct {
				Regions []string `json:"regions"`
			}
			if json.Unmarshal(msg.Data, &d) == nil && len(d.Regions) > 0 {
				logf("[psiphon-exit] available egress regions: %s", strings.Join(d.Regions, ","))
				if country != "" && !containsRegion(d.Regions, country) {
					unavailableOnce.Do(func() {
						unavailableRegionCh <- strings.Join(d.Regions, ",")
					})
				}
			}
		case "ListeningSocksProxyPort":
			var d struct {
				Port int `json:"port"`
			}
			if json.Unmarshal(msg.Data, &d) == nil && d.Port > 0 {
				socksPort.Store(int32(d.Port))
				checkReady()
			}
		case "Tunnels":
			var d struct {
				Count int `json:"count"`
			}
			if json.Unmarshal(msg.Data, &d) == nil && d.Count >= 1 {
				tunnelUp.Store(true)
				checkReady()
			}
		case "ActiveTunnel":
			tunnelUp.Store(true)
			checkReady()
		}
	})); err != nil {
		cancel()
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: set notice writer: %w", err)
	}

	pCfg, err := psiphon.LoadConfig(cfgBytes)
	if err != nil {
		cancel()
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: load config: %w", err)
	}
	if err := pCfg.Commit(true); err != nil {
		cancel()
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: commit config: %w", err)
	}
	if err := psiphon.OpenDataStore(pCfg); err != nil {
		cancel()
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: open datastore: %w", err)
	}
	controller, err := psiphon.NewController(pCfg)
	if err != nil {
		psiphon.CloseDataStore()
		cancel()
		releaseActive()
		return nil, fmt.Errorf("psiphon-exit: new controller: %w", err)
	}

	done := make(chan struct{})
	released = true // Ownership transfers to goroutine below (released after CloseDataStore)
	go func() {
		defer close(done)
		defer psiphonActive.Store(false)
		defer psiphon.CloseDataStore()
		controller.Run(runCtx)
	}()

	regionLabel := country
	if regionLabel == "" {
		regionLabel = "AUTO"
	}
	logf("[psiphon-exit] establishing clean foreign-IP tunnel over MASQUE (region=%s)...", regionLabel)

	waitTimer := time.NewTimer(timeout)
	defer waitTimer.Stop()
	select {
	case <-readyCh:
		addr := fmt.Sprintf("127.0.0.1:%d", socksPort.Load())
		logf("[+] embedded Psiphon clean foreign-IP exit ACTIVE on %s (region=%s)", addr, regionLabel)
		return &Exit{
			cancel:    cancel,
			socksAddr: addr,
			done:      done,
		}, nil
	case avail := <-unavailableRegionCh:
		cancel()
		select {
		case <-done:
		case <-time.After(2 * time.Second):
		}
		return nil, fmt.Errorf("%w: %s (available: %s)", ErrRegionUnavailable, country, avail)
	case <-done:
		cancel()
		return nil, errors.New("psiphon-exit: controller exited before establishing tunnel")
	case <-waitTimer.C:
		cancel()
		select {
		case avail := <-unavailableRegionCh:
		cancel()
		select {
		case <-done:
		case <-time.After(2 * time.Second):
		}
		return nil, fmt.Errorf("%w: %s (available: %s)", ErrRegionUnavailable, country, avail)
	case <-done:
		case <-time.After(2 * time.Second):
		}
		return nil, fmt.Errorf("psiphon-exit: timed out after %s waiting for foreign-IP tunnel", timeout)
	case <-ctx.Done():
		cancel()
		select {
		case avail := <-unavailableRegionCh:
		cancel()
		select {
		case <-done:
		case <-time.After(2 * time.Second):
		}
		return nil, fmt.Errorf("%w: %s (available: %s)", ErrRegionUnavailable, country, avail)
	case <-done:
		case <-time.After(2 * time.Second):
		}
		return nil, ctx.Err()
	}
}

// SocksAddr returns the local loopback SOCKS5 address (127.0.0.1:<port>) of the Psiphon exit.
func (e *Exit) SocksAddr() string {
	if e == nil {
		return ""
	}
	return e.socksAddr
}

// DialContext dials target through the embedded Psiphon clean foreign-IP SOCKS5 listener.
func (e *Exit) DialContext(ctx context.Context, network, addr string) (net.Conn, error) {
	if e == nil || e.socksAddr == "" {
		return nil, net.ErrClosed
	}
	return socks.DialViaUpstream(ctx, e.socksAddr, addr)
}

// ProbeTrace queries https://cloudflare.com/cdn-cgi/trace through the foreign-IP exit.
func (e *Exit) ProbeTrace(ctx context.Context) (ip, loc, colo string, rtt time.Duration, err error) {
	if e == nil || e.socksAddr == "" {
		return "", "", "", 0, net.ErrClosed
	}
	client := &http.Client{
		Timeout: 12 * time.Second,
		Transport: &http.Transport{
			DialContext: e.DialContext,
		},
	}
	start := time.Now()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, "https://cloudflare.com/cdn-cgi/trace", nil)
	if err != nil {
		return "", "", "", 0, err
	}
	resp, err := client.Do(req)
	if err != nil {
		return "", "", "", 0, err
	}
	defer resp.Body.Close()
	body, err := io.ReadAll(io.LimitReader(resp.Body, 16*1024))
	if err != nil {
		return "", "", "", 0, err
	}
	rtt = time.Since(start)
	for _, line := range strings.Split(string(body), "\n") {
		k, v, ok := strings.Cut(strings.TrimSpace(line), "=")
		if !ok {
			continue
		}
		switch k {
		case "ip":
			ip = v
		case "loc":
			loc = v
		case "colo":
			colo = v
		}
	}
	return ip, loc, colo, rtt, nil
}

// Close shuts down the embedded Psiphon controller and its internal MASQUE bridge.
func (e *Exit) Close() error {
	if e == nil {
		return nil
	}
	e.closeOnce.Do(func() {
		e.cancel()
		select {
		case <-e.done:
		case <-time.After(3 * time.Second):
		}
	})
	return nil
}
