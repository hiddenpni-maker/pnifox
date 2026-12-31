package tunnel

import (
	"context"
	"errors"
	"net"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

// EndpointPool manages a ranked list of clean edge endpoints with automatic stall blacklisting,
// per-network winner caching, and staggered handshake-verified racing (RFC 8305 style).
type EndpointPool struct {
	mu           sync.Mutex
	endpoints    []string
	cooldowns    map[string]time.Time
	winners      map[string]string
	networkKey   string
	cooldownDur  time.Duration
	staggerDelay time.Duration

	// Strict-priority resilience state (for Clean Exit: Opera primary, Psiphon backup).
	hostFallbacks      map[string]time.Time
	hostFallbackTTL    time.Duration
	primaryFailHosts   map[string]time.Time
	primaryFailWindow  time.Duration
	primaryFailThresh  int
	primaryStalled     bool
	primaryBackoffStep int
	probeRunning       bool
}

// NewEndpointPool initializes a failover pool from ranked host:port endpoints.
func NewEndpointPool(endpoints []string, cooldown time.Duration) *EndpointPool {
	if cooldown <= 0 {
		cooldown = 3 * time.Minute
	}
	cp := make([]string, 0, len(endpoints))
	for _, ep := range endpoints {
		if ep != "" {
			cp = append(cp, ep)
		}
	}
	return &EndpointPool{
		endpoints:    cp,
		cooldowns:    make(map[string]time.Time),
		winners:      make(map[string]string),
		networkKey:   "default",
		cooldownDur:       cooldown,
		staggerDelay:      250 * time.Millisecond,
		hostFallbacks:     make(map[string]time.Time),
		hostFallbackTTL:   10 * time.Minute,
		primaryFailHosts:  make(map[string]time.Time),
		primaryFailWindow: 15 * time.Second,
		primaryFailThresh: 3,
	}
}

// SetNetworkKey updates the active network identifier (e.g. wifi/cellular/subnet) for per-network winner caching.
func (p *EndpointPool) SetNetworkKey(key string) {
	if key == "" {
		key = "default"
	}
	p.mu.Lock()
	p.networkKey = key
	p.mu.Unlock()
}

// MarkStalled places a stalled/frozen endpoint on cooldown so subsequent dials skip it.
func (p *EndpointPool) MarkStalled(addr string) {
	p.mu.Lock()
	defer p.mu.Unlock()
	p.cooldowns[addr] = time.Now().Add(p.cooldownDur)
	if p.winners[p.networkKey] == addr {
		delete(p.winners, p.networkKey)
	}
}

func (p *EndpointPool) recordWinner(addr string) {
	p.mu.Lock()
	p.winners[p.networkKey] = addr
	delete(p.cooldowns, addr)
	p.mu.Unlock()
}

// ActiveCandidates returns up to maxCount endpoints not currently on stall cooldown,
// prioritizing the cached winning endpoint for the current network.
func (p *EndpointPool) ActiveCandidates(maxCount int) []string {
	p.mu.Lock()
	defer p.mu.Unlock()

	now := time.Now()
	out := make([]string, 0, len(p.endpoints))
	preferred := p.winners[p.networkKey]
	if preferred != "" {
		if until, ok := p.cooldowns[preferred]; !ok || !now.Before(until) {
			out = append(out, preferred)
		}
	}

	for _, ep := range p.endpoints {
		if ep == preferred && len(out) > 0 && out[0] == preferred {
			continue
		}
		if until, ok := p.cooldowns[ep]; ok && now.Before(until) {
			continue
		}
		out = append(out, ep)
		if maxCount > 0 && len(out) >= maxCount {
			break
		}
	}
	if len(out) == 0 && len(p.endpoints) > 0 {
		p.cooldowns = make(map[string]time.Time)
		for _, ep := range p.endpoints {
			out = append(out, ep)
			if maxCount > 0 && len(out) >= maxCount {
				break
			}
		}
	}
	return out
}

// RaceDial dials up to 4 active endpoints in staggered parallel (250ms apart) and returns the first
// handshake-verified connection, guaranteeing every losing connection is closed (zero FD leaks)
// and never blacklisting candidates that only failed because another candidate won first.
func (p *EndpointPool) RaceDial(
	ctx context.Context,
	dialOne func(ctx context.Context, addr string) (net.Conn, error),
) (net.Conn, string, error) {
	cands := p.ActiveCandidates(4)
	if len(cands) == 0 {
		return nil, "", errors.New("endpoint pool is empty")
	}

	type result struct {
		conn net.Conn
		addr string
		err  error
	}

	raceCtx, cancel := context.WithCancel(ctx)
	defer cancel()

	var won atomic.Bool
	var handoffMu sync.Mutex
	var callerGone bool
	ch := make(chan result, len(cands))
	for i, ep := range cands {
		delay := time.Duration(i) * p.staggerDelay
		go func(target string, wait time.Duration) {
			if wait > 0 {
				t := time.NewTimer(wait)
				select {
				case <-raceCtx.Done():
					t.Stop()
					ch <- result{addr: target, err: raceCtx.Err()}
					return
				case <-t.C:
				}
			}
			conn, err := dialOne(raceCtx, target)
			if err != nil {
				// Only blacklist genuinely failed/timed-out endpoints, never losers cancelled after a winner is picked.
				if raceCtx.Err() == nil && !errors.Is(err, context.Canceled) {
					p.MarkStalled(target)
				}
				ch <- result{addr: target, err: err}
				return
			}
			if conn == nil {
				ch <- result{addr: target, err: errors.New("nil connection returned")}
				return
			}
			// Synchronized winner handoff: guarantees at most ONE connection is delivered
			// and any winner racing with caller cancellation is closed cleanly.
			handoffMu.Lock()
			if callerGone || !won.CompareAndSwap(false, true) {
				handoffMu.Unlock()
				_ = conn.Close()
				ch <- result{addr: target, err: context.Canceled}
				return
			}
			cancel()
			p.recordWinner(target)
			ch <- result{conn: conn, addr: target, err: nil}
			handoffMu.Unlock()
		}(ep, delay)
	}

	var lastErr error
	for i := 0; i < len(cands); i++ {
		select {
		case <-ctx.Done():
			handoffMu.Lock()
			callerGone = true
			for {
				select {
				case res := <-ch:
					if res.conn != nil {
						_ = res.conn.Close()
					}
				default:
					handoffMu.Unlock()
					return nil, "", ctx.Err()
				}
			}
		case res := <-ch:
			if res.err == nil && res.conn != nil {
				return res.conn, res.addr, nil
			}
			if res.err != nil && !errors.Is(res.err, context.Canceled) {
				lastErr = res.err
			}
		}
	}
	if lastErr == nil {
		lastErr = errors.New("all raced endpoints failed")
	}
	return nil, "", lastErr
}

func normalizeTargetHost(targetAddr string) string {
	host := strings.TrimSpace(targetAddr)
	if h, _, err := net.SplitHostPort(host); err == nil {
		host = h
	}
	return strings.ToLower(strings.TrimSpace(host))
}

var primaryBackoffSchedule = []time.Duration{
	30 * time.Second,
	60 * time.Second,
	120 * time.Second,
	300 * time.Second,
}

func (p *EndpointPool) scheduleBackgroundProbeLocked(
	bgCtx context.Context,
	primary string,
	initialDelay time.Duration,
	bgProbe func(ctx context.Context, primaryAddr string) error,
	onRecover func(primaryAddr string),
) {
	if bgProbe == nil || p.probeRunning {
		return
	}
	p.probeRunning = true
	go func(wait time.Duration) {
		for {
			if wait > 0 {
				t := time.NewTimer(wait)
				select {
				case <-bgCtx.Done():
					t.Stop()
					p.mu.Lock()
					p.probeRunning = false
					p.mu.Unlock()
					return
				case <-t.C:
				}
			}
			probeCtx, cancel := context.WithTimeout(bgCtx, 3500*time.Millisecond)
			err := bgProbe(probeCtx, primary)
			cancel()
			if err == nil {
				p.mu.Lock()
				p.primaryStalled = false
				p.primaryBackoffStep = 0
				p.primaryFailHosts = make(map[string]time.Time)
				delete(p.cooldowns, primary)
				p.probeRunning = false
				p.mu.Unlock()
				if onRecover != nil {
					onRecover(primary)
				}
				return
			}
			if bgCtx.Err() != nil {
				p.mu.Lock()
				p.probeRunning = false
				p.mu.Unlock()
				return
			}
			p.mu.Lock()
			idx := p.primaryBackoffStep
			if idx >= len(primaryBackoffSchedule) {
				idx = len(primaryBackoffSchedule) - 1
			}
			wait = primaryBackoffSchedule[idx]
			if p.primaryBackoffStep < len(primaryBackoffSchedule)-1 {
				p.primaryBackoffStep++
			}
			p.mu.Unlock()
		}
	}(initialDelay)
}

// PriorityDialForHost dials endpoints strictly in priority order (ep[0] primary, ep[1..] backups)
// with per-host sticky fallback (10m) so one blocked/slow site never disables primary for all sites,
// a multi-host circuit breaker (3 distinct failing hosts within 15s) to isolate true primary outages,
// and an out-of-band background probe with exponential backoff (30s->60s->120s->300s) so recovery
// never stalls live user traffic.
func (p *EndpointPool) PriorityDialForHost(
	ctx context.Context,
	bgCtx context.Context,
	targetAddr string,
	perAttemptTimeout time.Duration,
	fallbackAttemptTimeout time.Duration,
	warmupRetryDelay time.Duration,
	isFastFail func(error) bool,
	dialOne func(ctx context.Context, addr string) (net.Conn, error),
	bgProbe func(ctx context.Context, primaryAddr string) error,
	onRecover func(primaryAddr string),
) (net.Conn, string, error) {
	p.mu.Lock()
	if len(p.endpoints) == 0 {
		p.mu.Unlock()
		return nil, "", errors.New("endpoint pool is empty")
	}
	endpoints := make([]string, len(p.endpoints))
	copy(endpoints, p.endpoints)
	primary := endpoints[0]
	hostKey := normalizeTargetHost(targetAddr)
	now := time.Now()

	isRawIP := hostKey != "" && net.ParseIP(hostKey) != nil
	rawIPOnHTTPPrimary := isRawIP && strings.HasPrefix(primary, "http://")

	skipPrimary := p.primaryStalled || rawIPOnHTTPPrimary
	if !skipPrimary && hostKey != "" {
		if until, ok := p.hostFallbacks[hostKey]; ok {
			if now.Before(until) {
				skipPrimary = true
			} else {
				delete(p.hostFallbacks, hostKey)
			}
		}
	}
	p.mu.Unlock()

	// Opera HTTP CONNECT rejects raw IP targets (e.g. Telegram DCs) with 500; in Opera-only mode
	// return immediately so smartDial falls back to WARP Fast Lane without stalling Opera.
	if rawIPOnHTTPPrimary && len(endpoints) == 1 {
		return nil, "", errors.New("raw ip target bypassed on http connect primary")
	}

	tryList := endpoints
	if skipPrimary && len(endpoints) > 1 {
		tryList = endpoints[1:]
	}

	var lastErr error
	for _, ep := range tryList {
		attemptCtx := ctx
		var cancel context.CancelFunc
		attemptTimeout := perAttemptTimeout
		if ep != primary && fallbackAttemptTimeout > 0 {
			attemptTimeout = fallbackAttemptTimeout
		}
		if attemptTimeout > 0 {
			attemptCtx, cancel = context.WithTimeout(ctx, attemptTimeout)
		}
		conn, err := dialOne(attemptCtx, ep)
		if cancel != nil {
			cancel()
		}
		if err == nil && conn != nil {
			if ep == primary {
				p.mu.Lock()
				if hostKey != "" {
					delete(p.primaryFailHosts, hostKey)
					delete(p.hostFallbacks, hostKey)
				}
				p.primaryBackoffStep = 0
				p.mu.Unlock()
			}
			return conn, ep, nil
		}
		if err == nil {
			err = errors.New("nil connection returned")
		}
		lastErr = err
		if ctx.Err() != nil {
			break
		}

		if ep == primary && len(endpoints) > 1 {
			p.mu.Lock()
			if isFastFail != nil && isFastFail(err) {
				// Startup warmup (connection refused): pause primary briefly and let background probe re-enable it.
				p.primaryStalled = true
				delay := warmupRetryDelay
				if delay <= 0 {
					delay = 3 * time.Second
				}
				p.scheduleBackgroundProbeLocked(bgCtx, primary, delay, bgProbe, onRecover)
			} else {
				// Isolate failing host to backup (sticky IP for this site for hostFallbackTTL).
				nowFail := time.Now()
				if hostKey != "" {
					if len(p.hostFallbacks) > 512 {
						for hk, exp := range p.hostFallbacks {
							if nowFail.After(exp) {
								delete(p.hostFallbacks, hk)
							}
						}
					}
					p.hostFallbacks[hostKey] = nowFail.Add(p.hostFallbackTTL)
					p.primaryFailHosts[hostKey] = nowFail
				}
				// Prune expired entries outside the circuit-breaker window.
				cutoff := nowFail.Add(-p.primaryFailWindow)
				for h, ts := range p.primaryFailHosts {
					if ts.Before(cutoff) {
						delete(p.primaryFailHosts, h)
					}
				}
				// Trip global primary stall only when multiple distinct hosts fail within the window.
				if len(p.primaryFailHosts) >= p.primaryFailThresh {
					p.primaryStalled = true
					p.primaryFailHosts = make(map[string]time.Time)
					idx := p.primaryBackoffStep
					if idx >= len(primaryBackoffSchedule) {
						idx = len(primaryBackoffSchedule) - 1
					}
					delay := primaryBackoffSchedule[idx]
					if p.primaryBackoffStep < len(primaryBackoffSchedule)-1 {
						p.primaryBackoffStep++
					}
					p.scheduleBackgroundProbeLocked(bgCtx, primary, delay, bgProbe, onRecover)
				}
			}
			p.mu.Unlock()
		}
	}

	if lastErr == nil {
		lastErr = errors.New("all priority endpoints failed")
	}
	return nil, "", lastErr
}
