package masque

import (
	"context"
	"fmt"
	"net"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"ir.pnifox/pnifox-core/internal/antidpi"
	"ir.pnifox/pnifox-core/internal/identity"
)

// ManagedTunnel maintains a self-healing native MASQUE tunnel (HTTP/3 QUIC+STUN
// with automatic HTTP/2 TCP+Fragment fallback) and reconnects on drop.
type ManagedTunnel struct {
	cfg Config

	baseCtx    context.Context
	baseCancel context.CancelFunc

	mu     sync.RWMutex
	active        LiveTunnel
	mode          string
	closed            bool
	probing           atomic.Bool
	lastProbeUnix     atomic.Int64
	consecH3Timeouts  atomic.Int32
	h3DemoteUntilUnix atomic.Int64
}

// NewManagedTunnel creates and connects an initial native MASQUE tunnel.
func NewManagedTunnel(ctx context.Context, cfg Config) (*ManagedTunnel, error) {
	if cfg.Logf == nil {
		cfg.Logf = func(string, ...any) {}
	}
	baseCtx, baseCancel := context.WithCancel(ctx)
	m := &ManagedTunnel{cfg: cfg, baseCtx: baseCtx, baseCancel: baseCancel}
	if err := m.connectBest(baseCtx); err != nil {
		baseCancel()
		return nil, err
	}
	m.mu.RLock()
	initTun := m.active
	m.mu.RUnlock()
	if initTun != nil && !verifyTunnelDataPlane(ctx, initTun) {
		m.cfg.Logf("[masque] initial data-plane verification (1.1.1.1/8.8.8.8) failed; closing stale tunnel")
		_ = m.Close()
		return nil, fmt.Errorf("masque: tunnel handshake succeeded but data-plane verification failed (identity may be revoked or UDP blocked)")
	}
	go m.watchLoop(baseCtx)
	return m, nil
}

func (m *ManagedTunnel) connectBest(ctx context.Context) error {
	transport := strings.ToLower(strings.TrimSpace(m.cfg.Transport))
	if transport == "" {
		transport = "auto"
	}

	switch transport {
	case "h2":
		return m.connectH2Best(ctx)
	case "h3":
		return m.connectH3Best(ctx)
	default: // "auto": try H3 (QUIC + STUN multi-port) first; if temporarily demoted, try H2 and immediately recover to H3 if H2 fails
		if time.Now().Unix() < m.h3DemoteUntilUnix.Load() {
			m.cfg.Logf("[masque] H3 temporarily demoted after verified UDP stall; trying native H2...")
			if err := m.connectH2Best(ctx); err == nil {
				return nil
			} else {
				m.cfg.Logf("[masque] native H2 unavailable (%v); clearing H3 demotion and reconnecting via H3+STUN...", err)
				m.h3DemoteUntilUnix.Store(0)
			}
		}
		if err := m.connectH3Best(ctx); err == nil {
			return nil
		} else {
			m.cfg.Logf("[masque] H3 (QUIC+STUN) unavailable (%v); falling back to native H2...", err)
		}
		return m.connectH2Best(ctx)
	}
}

func (m *ManagedTunnel) connectH3Best(ctx context.Context) error {
	cfg := m.cfg
	if cfg.CustomPacketConn == nil && strings.TrimSpace(cfg.Endpoint) == "" && strings.TrimSpace(cfg.GatewayCachePath) != "" {
		if cached, ok := LoadGatewayCache(cfg.GatewayCachePath, DefaultGatewayCacheTTL); ok && (cached.Transport == "" || cached.Transport == "h3") {
			tryCfg := cfg
			tryCfg.Endpoint = cached.Endpoint
			cfg.Logf("[masque/cache] fast-connecting cached gateway %s...", cached.Endpoint)
			cacheCtx, cacheCancel := context.WithTimeout(ctx, 4*time.Second)
			t, err := Connect(cacheCtx, tryCfg)
			cacheCancel()
			if err == nil {
				m.cfg.Endpoint = cached.Endpoint
				m.setActive(t, "h3")
				_ = SaveGatewayCache(cfg.GatewayCachePath, cached.Endpoint, "h3")
				return nil
			} else {
				cfg.Logf("[masque/cache] cached gateway %s unavailable (%v); scanning fresh edges...", cached.Endpoint, err)
			}
		}
	}
	if strings.TrimSpace(cfg.Endpoint) != "" {
		if t, err := Connect(ctx, cfg); err == nil {
			m.setActive(t, "h3")
			if cfg.CustomPacketConn == nil && strings.TrimSpace(cfg.GatewayCachePath) != "" {
				_ = SaveGatewayCache(cfg.GatewayCachePath, cfg.Endpoint, "h3")
			}
			return nil
		} else {
			cfg.Logf("[masque/h3] direct endpoint %s failed (%v); scanning multi-port QUIC+STUN edges...", cfg.Endpoint, err)
		}
	}

	if cfg.CustomPacketConn != nil {
		fallbackEdges := []string{
			"162.159.198.2:443",
			"162.159.199.2:443",
			"162.159.198.1:443",
			"162.159.199.1:443",
		}
		var lastErr error
		for _, ep := range fallbackEdges {
			tryCfg := cfg
			tryCfg.Endpoint = ep
			t, err := Connect(ctx, tryCfg)
			if err == nil {
				m.cfg.Endpoint = ep
				m.setActive(t, "h3")
				return nil
			}
			lastErr = err
		}
		return fmt.Errorf("all inner MiM H3 edges failed: %w", lastErr)
	}

	cands := ScanH3EndpointsWithControl(ctx, cfg.Identity, cfg.SNI, cfg.STUNPreamble, cfg.Control, 12, 2, 6, 2500*time.Millisecond)
	if len(cands) == 0 && !strings.EqualFold(strings.TrimSpace(cfg.SNI), "chess.com") {
		cfg.Logf("[masque/h3] no H3 endpoints with sni=%q; auto-pilot retrying scan with sni=chess.com...", cfg.SNI)
		cands = ScanH3EndpointsWithControl(ctx, cfg.Identity, "chess.com", cfg.STUNPreamble, cfg.Control, 10, 2, 6, 2500*time.Millisecond)
		if len(cands) > 0 {
			cfg.SNI = "chess.com"
			m.cfg.SNI = "chess.com"
		}
	}
	if len(cands) == 0 {
		return fmt.Errorf("no reachable QUIC H3 endpoint across MASQUE ports")
	}

	var lastErr error
	for _, c := range cands {
		tryCfg := cfg
		tryCfg.Endpoint = c.Endpoint
		t, err := Connect(ctx, tryCfg)
		if err == nil {
			m.cfg.Endpoint = c.Endpoint
			m.setActive(t, "h3")
			if cfg.CustomPacketConn == nil && strings.TrimSpace(cfg.GatewayCachePath) != "" {
				_ = SaveGatewayCache(cfg.GatewayCachePath, c.Endpoint, "h3")
			}
			return nil
		}
		lastErr = err
	}
	return fmt.Errorf("all scanned H3 candidates failed: %w", lastErr)
}

func normalizeH2Endpoint(ep string) string {
	ep = strings.TrimSpace(ep)
	if ep == "" {
		return ""
	}
	host, port, err := net.SplitHostPort(ep)
	if err != nil {
		return ep
	}
	// If an H3 QUIC UDP port (2408/500/1701/4500) was carried over from H3 failover,
	// rewrite it to TCP/443 so H2 fallback does not waste 10s dialing a UDP-only port.
	switch port {
	case "2408", "500", "1701", "4500", "4443", "8443", "8095", "854", "859", "864", "878", "880", "890", "891", "894", "903", "908", "928", "934", "939", "942", "943", "945", "946", "955", "968", "987", "988", "1002", "1010", "1014", "1018", "1070", "1074", "1180", "1387", "1843", "2371", "2506", "3138", "3476", "3581", "3854", "4177", "4198", "4233", "5279", "5956", "7103", "7152", "7156", "7281", "7559", "8319", "8742", "8854", "8886":
		return net.JoinHostPort(host, "443")
	default:
		return ep
	}
}

func (m *ManagedTunnel) connectH2Best(ctx context.Context) error {
	cfg := m.cfg
	cfg.Endpoint = normalizeH2Endpoint(cfg.Endpoint)
	if cfg.CustomTCPDial == nil && strings.TrimSpace(cfg.Endpoint) == "" && strings.TrimSpace(cfg.GatewayCachePath) != "" {
		if cached, ok := LoadGatewayCache(cfg.GatewayCachePath, DefaultGatewayCacheTTL); ok && cached.Transport == "h2" {
			tryCfg := cfg
			tryCfg.Endpoint = normalizeH2Endpoint(cached.Endpoint)
			cfg.Logf("[masque/h2/cache] fast-connecting cached H2 gateway %s...", tryCfg.Endpoint)
			cacheCtx, cacheCancel := context.WithTimeout(ctx, 4*time.Second)
			t, err := ConnectH2(cacheCtx, tryCfg)
			cacheCancel()
			if err == nil {
				m.cfg.Endpoint = tryCfg.Endpoint
				m.setActive(t, "h2")
				_ = SaveGatewayCache(cfg.GatewayCachePath, tryCfg.Endpoint, "h2")
				return nil
			}
		}
	}
	// First try configured/enrolled endpoint on TCP/443 with a crisp per-attempt timeout
	// so Auto-Pilot can quickly rotate SNI, Fragment mode, and edge IP if DPI blocks the first pair.
	directEp := strings.TrimSpace(cfg.Endpoint)
	if directEp == "" {
		directEp = "162.159.198.2:443"
	}
	attemptTimeout := 5 * time.Second
	if cfg.ConnectTimeout > 0 && cfg.ConnectTimeout < attemptTimeout {
		attemptTimeout = cfg.ConnectTimeout
	}
	firstCfg := cfg
	firstCfg.Endpoint = directEp
	firstCfg.ConnectTimeout = attemptTimeout
	if t, err := ConnectH2(ctx, firstCfg); err == nil {
		m.setActive(t, "h2")
		if cfg.CustomTCPDial == nil && strings.TrimSpace(cfg.GatewayCachePath) != "" {
			_ = SaveGatewayCache(cfg.GatewayCachePath, directEp, "h2")
		}
		return nil
	} else {
		cfg.Logf("[masque/h2] direct endpoint %s (sni=%q) failed (%v); starting Auto-Pilot SNI + Fragment + Edge rotation...", directEp, cfg.SNI, err)
	}

	// Build deduplicated Auto-Pilot SNI pool (configured SNI first, then verified clean SNIs including chess.com).
	defaultAutoSNIs := []string{
		"chess.com",
		"grok.com",
		"sciencedirect.com",
		"speedtest.org",
		"scopus.com",
		"chatgpt.com",
		"challenges.cloudflare.com",
		"elsevier.com",
	}
	sniPool := make([]string, 0, len(defaultAutoSNIs)+1)
	seenSNI := make(map[string]bool)
	addSNI := func(cand string) {
		c := strings.ToLower(strings.TrimSpace(cand))
		if c == "" || seenSNI[c] {
			return
		}
		seenSNI[c] = true
		sniPool = append(sniPool, c)
	}
	addSNI(cfg.SNI)
	for _, cand := range defaultAutoSNIs {
		addSNI(cand)
	}

	// Try known Cloudflare MASQUE TCP/443 anycast edges (162.159.198.x / 162.159.199.x only;
	// 188.114.x CDN edges do not serve WARP MASQUE connect-ip).
	fallbackEdges := []string{
		"162.159.198.2:443",
		"162.159.199.2:443",
		"162.159.198.1:443",
		"162.159.199.1:443",
		"162.159.199.43:443",
		"162.159.198.43:443",
	}

	var lastErr error
	// Pass 1: Rotate SNIs across the fastest edges (with current Fragment setting).
	for idx, sni := range sniPool {
		if ctx.Err() != nil {
			break
		}
		ep := fallbackEdges[idx%len(fallbackEdges)]
		if strings.EqualFold(ep, directEp) && strings.EqualFold(sni, strings.TrimSpace(cfg.SNI)) {
			ep = fallbackEdges[(idx+1)%len(fallbackEdges)]
		}
		tryCfg := cfg
		tryCfg.Endpoint = ep
		tryCfg.SNI = sni
		tryCfg.ConnectTimeout = attemptTimeout
		cfg.Logf("[masque/h2] auto-pilot trying edge=%s sni=%q fragment=%v", ep, sni, tryCfg.FragConfig.Enabled)
		t, err := ConnectH2(ctx, tryCfg)
		if err == nil {
			m.cfg.Endpoint = ep
			m.cfg.SNI = sni
			m.setActive(t, "h2")
			if cfg.CustomTCPDial == nil && strings.TrimSpace(cfg.GatewayCachePath) != "" {
				_ = SaveGatewayCache(cfg.GatewayCachePath, ep, "h2")
			}
			return nil
		}
		lastErr = err
	}

	// Pass 2: Toggle TLS Fragmentation (ON <-> OFF) on top SNIs & edges in case the ISP drops fragmented ClientHellos.
	altFrag := cfg.FragConfig
	altFrag.Enabled = !cfg.FragConfig.Enabled
	for i := 0; i < 3 && i < len(sniPool); i++ {
		if ctx.Err() != nil {
			break
		}
		ep := fallbackEdges[i%len(fallbackEdges)]
		sni := sniPool[i]
		tryCfg := cfg
		tryCfg.Endpoint = ep
		tryCfg.SNI = sni
		tryCfg.FragConfig = altFrag
		tryCfg.ConnectTimeout = attemptTimeout
		cfg.Logf("[masque/h2] auto-pilot fallback edge=%s sni=%q fragment=%v", ep, sni, tryCfg.FragConfig.Enabled)
		t, err := ConnectH2(ctx, tryCfg)
		if err == nil {
			m.cfg.Endpoint = ep
			m.cfg.SNI = sni
			m.cfg.FragConfig = altFrag
			m.setActive(t, "h2")
			if cfg.CustomTCPDial == nil && strings.TrimSpace(cfg.GatewayCachePath) != "" {
				_ = SaveGatewayCache(cfg.GatewayCachePath, ep, "h2")
			}
			return nil
		}
		lastErr = err
	}
	return fmt.Errorf("all MASQUE H2 Auto-Pilot combinations failed: %w", lastErr)
}

func (m *ManagedTunnel) setActive(t LiveTunnel, mode string) {
	m.mu.Lock()
	if m.closed {
		m.mu.Unlock()
		if t != nil {
			_ = t.Close()
		}
		return
	}
	old := m.active
	m.active = t
	m.mode = mode
	m.mu.Unlock()
	if old != nil && old != t {
		_ = old.Close()
	}
}

func (m *ManagedTunnel) ActiveTransport() string {
	m.mu.RLock()
	defer m.mu.RUnlock()
	return m.mode
}

func (m *ManagedTunnel) watchLoop(ctx context.Context) {
	for {
		m.mu.RLock()
		t := m.active
		closed := m.closed
		m.mu.RUnlock()
		if closed {
			return
		}
		if t != nil {
			select {
			case <-ctx.Done():
				m.Close()
				return
			case <-t.Done():
			}
		}

		backoff := 1 * time.Second
		for {
			m.mu.RLock()
			closed = m.closed
			m.mu.RUnlock()
			if closed || ctx.Err() != nil {
				return
			}
			m.cfg.Logf("[masque] tunnel disconnected; reconnecting...")
			if err := m.connectBest(ctx); err == nil {
				m.mu.RLock()
				newTun := m.active
				m.mu.RUnlock()
				if newTun != nil && verifyTunnelDataPlane(ctx, newTun) {
					break
				}
				m.cfg.Logf("[masque] reconnected tunnel failed data-plane verification; closing and retrying in %s", backoff)
				if newTun != nil {
					m.mu.Lock()
					if m.active == newTun {
						m.active = nil
					}
					m.mu.Unlock()
					_ = newTun.Close()
				}
			} else {
				m.cfg.Logf("[masque] reconnect failed: %v (retrying in %s)", err, backoff)
			}
			select {
			case <-ctx.Done():
				return
			case <-time.After(backoff):
			}
			if backoff < 60*time.Second {
				backoff *= 2
				if backoff > 60*time.Second {
					backoff = 60 * time.Second
				}
			}
		}
	}
}

func isLikelyTunnelTimeout(err error) bool {
	if err == nil {
		return false
	}
	if ne, ok := err.(net.Error); ok && ne.Timeout() {
		return true
	}
	msg := strings.ToLower(err.Error())
	// Connection refused / reset / no such host prove the tunnel delivered the reply.
	if strings.Contains(msg, "refused") || strings.Contains(msg, "reset") || strings.Contains(msg, "no such host") {
		return false
	}
	return strings.Contains(msg, "timeout") || strings.Contains(msg, "deadline exceeded")
}

func verifyTunnelDataPlane(ctx context.Context, t LiveTunnel) bool {
	for _, target := range []string{"1.1.1.1:443", "8.8.8.8:443"} {
		pCtx, cancel := context.WithTimeout(ctx, 4*time.Second)
		c, err := t.DialContext(pCtx, "tcp", target)
		cancel()
		if err == nil && c != nil {
			_ = c.Close()
			return true
		}
	}
	return false
}

func (m *ManagedTunnel) maybeProbeAndHeal(t LiveTunnel) {
	if t == nil || !t.IsAlive() {
		return
	}
	// If we received any IP datagram recently, the tunnel is definitely alive.
	if time.Since(t.LastRxTime()) < 10*time.Second {
		return
	}
	now := time.Now().Unix()
	if now-m.lastProbeUnix.Load() < 15 {
		return
	}
	if !m.probing.CompareAndSwap(false, true) {
		return
	}
	m.lastProbeUnix.Store(now)
	go func() {
		defer m.probing.Store(false)
		if !t.IsAlive() || time.Since(t.LastRxTime()) < 10*time.Second {
			return
		}
		probeCtx := m.baseCtx
		if probeCtx == nil {
			probeCtx = context.Background()
		}
		if probeCtx.Err() != nil {
			return
		}
		if !verifyTunnelDataPlane(probeCtx, t) {
			m.cfg.Logf("[masque] dual-target liveness probe (1.1.1.1 & 8.8.8.8) failed after idle rx; closing dead tunnel for reconnect...")
			_ = t.Close()
		}
	}()
}

func isUnroutableMapDNSFakeIP(addr string) bool {
	return strings.HasPrefix(addr, "198.18.") || strings.HasPrefix(addr, "198.19.")
}

func (m *ManagedTunnel) DialContext(ctx context.Context, network, addr string) (net.Conn, error) {
	m.mu.RLock()
	t := m.active
	activeMode := m.mode
	m.mu.RUnlock()
	if t == nil || !t.IsAlive() {
		return nil, net.ErrClosed
	}
	conn, err := t.DialContext(ctx, network, addr)
	if err == nil {
		if activeMode == "h3" {
			m.consecH3Timeouts.Store(0)
		}
		return conn, nil
	}
	if ctx.Err() == nil && !isUnroutableMapDNSFakeIP(addr) && isLikelyTunnelTimeout(err) {
		if activeMode == "h3" && (strings.EqualFold(strings.TrimSpace(m.cfg.Transport), "auto") || strings.TrimSpace(m.cfg.Transport) == "") {
			if hits := m.consecH3Timeouts.Add(1); hits >= 3 {
				m.consecH3Timeouts.Store(0)
				go func(cand LiveTunnel) {
					probeCtx := m.baseCtx
					if probeCtx == nil {
						probeCtx = context.Background()
					}
					if probeCtx.Err() != nil {
						return
					}
					if verifyTunnelDataPlane(probeCtx, cand) {
						// Tunnel itself is healthy (1.1.1.1/8.8.8.8 reachable); timeouts were unreachable target hosts.
						return
					}
					m.h3DemoteUntilUnix.Store(time.Now().Add(4 * time.Minute).Unix())
					m.cfg.Logf("[masque] H3 (UDP) data-plane verified dead after 3 timeouts; reconnecting...")
					_ = cand.Close()
				}(t)
				return nil, err
			}
		}
		m.maybeProbeAndHeal(t)
	}
	return nil, err
}

func (m *ManagedTunnel) ProbeTrace(ctx context.Context) (TraceResult, error) {
	m.mu.RLock()
	t := m.active
	m.mu.RUnlock()
	if t == nil || !t.IsAlive() {
		return TraceResult{}, net.ErrClosed
	}
	return t.ProbeTrace(ctx)
}

func (m *ManagedTunnel) Close() error {
	m.mu.Lock()
	m.closed = true
	t := m.active
	m.active = nil
	cancel := m.baseCancel
	m.mu.Unlock()
	if cancel != nil {
		cancel()
	}
	if t != nil {
		return t.Close()
	}
	return nil
}

// DefaultConfig builds a standard native MASQUE config supporting auto H3->H2 fallback.
func DefaultConfig(id *identity.Identity, endpoint, sni, transport string, stunEnabled bool, fragCfg antidpi.FragmentConfig, logf func(string, ...any)) Config {
	stunCfg := antidpi.DefaultSTUNPreambleConfig()
	stunCfg.Enabled = stunEnabled
	return Config{
		Identity:       id,
		Endpoint:       endpoint,
		SNI:            sni,
		Transport:      transport,
		MTU:            DefaultTunnelMTU,
		DNSServers:     []string{"1.1.1.1", "1.0.0.1"},
		STUNPreamble:   stunCfg,
		FragConfig:     fragCfg,
		ConnectTimeout: 10 * time.Second,
		Logf:           logf,
	}
}
