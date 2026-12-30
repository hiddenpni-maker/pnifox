package masque

import (
	"bufio"
	"context"
	"crypto/tls"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/netip"
	"net/url"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	"github.com/quic-go/quic-go"
	"github.com/quic-go/quic-go/http3"
	"golang.zx2c4.com/wireguard/tun"
	"golang.zx2c4.com/wireguard/tun/netstack"

	"ir.pnifox/pnifox-core/internal/antidpi"
	"ir.pnifox/pnifox-core/internal/identity"
)

const (
	// DefaultConnectIPHost is Cloudflare's MASQUE RFC 9484 CONNECT-IP authority.
	DefaultConnectIPHost = "cloudflareaccess.com"
	// DefaultTunnelMTU matches Cloudflare WARP MASQUE safe inner IPv4/IPv6 MTU.
	DefaultTunnelMTU = 1280
	// DefaultQUICConnIDLen avoids Cloudflare edge PROTOCOL_VIOLATION seen with 4-byte CIDs.
	DefaultQUICConnIDLen = 20
	// DefaultQUICInitialPacketSize fits IPv6 minimum MTU to avoid PPPoE/mobile fragmentation.
	DefaultQUICInitialPacketSize = 1280
)

// Config configures a native Go Cloudflare WARP MASQUE HTTP/3 tunnel.
// LiveTunnel is implemented by both HTTP/3 (QUIC) and HTTP/2 (TCP) native MASQUE tunnels.
type LiveTunnel interface {
	DialContext(ctx context.Context, network, addr string) (net.Conn, error)
	ProbeTrace(ctx context.Context) (TraceResult, error)
	LastRxTime() time.Time
	Done() <-chan struct{}
	IsAlive() bool
	Close() error
}

type Config struct {
	Identity       *identity.Identity
	Endpoint       string
	SNI            string
	Transport      string // "auto" (default), "h3", or "h2"
	MTU            int
	DNSServers     []string
	HandshakeVia   string // Optional SOCKS5 UDP proxy for initial QUIC handshake before migrating to direct internet
	STUNPreamble   antidpi.STUNPreambleConfig
	FragConfig     antidpi.FragmentConfig
	ConnectTimeout time.Duration
	// CustomTCPDial optionally overrides the TCP dialer for MASQUE HTTP/2 (used by MASQUE-in-MASQUE).
	CustomTCPDial  func(ctx context.Context, network, addr string) (net.Conn, error)
	// CustomPacketConn optionally overrides the UDP PacketConn for MASQUE HTTP/3 (used by MASQUE-in-MASQUE).
	CustomPacketConn func(ctx context.Context, remoteAddr *net.UDPAddr) (net.PacketConn, error)
	// Control optionally binds outbound MASQUE sockets directly to the physical NIC (prevents --tun routing loops).
	Control          func(network, address string, c syscall.RawConn) error
	// GatewayCachePath optionally caches the last fast-working outer MASQUE edge+port for <500ms reconnect.
	GatewayCachePath string
	Logf           func(format string, args ...any)
}

// Stats exposes runtime packet and byte counters for a MASQUE tunnel.
type Stats struct {
	Endpoint    string
	TxPackets   int64
	RxPackets   int64
	TxBytes     int64
	RxBytes     int64
	ConnectedAt time.Time
}

// TraceResult holds parsed fields from https://1.1.1.1/cdn-cgi/trace over the tunnel.
type TraceResult struct {
	Warp string
	IP   string
	Loc  string
	Colo string
	RTT  time.Duration
	Raw  map[string]string
}

// Tunnel is a live RFC 9484 MASQUE HTTP/3 IP tunnel backed by a userspace gVisor netstack.
type Tunnel struct {
	endpoint    string
	connectedAt time.Time
	cancel      context.CancelFunc
	udpConn     net.PacketConn
	quicTr      *quic.Transport
	migUDPConn  net.PacketConn
	migQuicTr   *quic.Transport
	quicConn    *quic.Conn
	h3Stream    *http3.RequestStream
	tunDev      tun.Device
	tnet        *netstack.Net

	txPackets atomic.Int64
	rxPackets atomic.Int64
	txBytes    atomic.Int64
	rxBytes    atomic.Int64
	lastRxUnix atomic.Int64

	closed    atomic.Bool
	closeOnce sync.Once
	done      chan struct{}
}

// Connect establishes a native Cloudflare WARP MASQUE HTTP/3 (QUIC) tunnel with
// automatic RFC 5389 STUN preamble injection and a userspace gVisor TCP/IP stack.
func Connect(ctx context.Context, cfg Config) (*Tunnel, error) {
	if cfg.Identity == nil {
		return nil, errors.New("masque: nil identity")
	}
	clientCert, err := cfg.Identity.TLSCertificate()
	if err != nil {
		return nil, fmt.Errorf("masque: load client TLS cert: %w", err)
	}

	endpoint := strings.TrimSpace(cfg.Endpoint)
	if endpoint == "" {
		endpoint = strings.TrimSpace(cfg.Identity.MasqueEndpoint)
	}
	if endpoint == "" {
		endpoint = "162.159.198.1:443"
	}
	if _, _, splitErr := net.SplitHostPort(endpoint); splitErr != nil {
		endpoint = net.JoinHostPort(endpoint, "443")
	}

	sni := strings.TrimSpace(cfg.SNI) // empty string intentionally omits DPI-flagged SNI
	mtu := cfg.MTU
	if mtu <= 0 {
		mtu = DefaultTunnelMTU
	}
	timeout := cfg.ConnectTimeout
	if timeout <= 0 {
		timeout = 12 * time.Second
	}
	logf := cfg.Logf
	if logf == nil {
		logf = func(string, ...any) {}
	}

	remoteUDP, err := net.ResolveUDPAddr("udp", endpoint)
	if err != nil {
		return nil, fmt.Errorf("masque: resolve endpoint %q: %w", endpoint, err)
	}

	udpNetwork := "udp4"
	if remoteUDP.IP != nil && remoteUDP.IP.To4() == nil {
		udpNetwork = "udp6"
	}
	var rawPktConn net.PacketConn
	var pktConn net.PacketConn
	usingHandshakeVia := strings.TrimSpace(cfg.HandshakeVia) != ""
	if cfg.CustomPacketConn != nil {
		usingHandshakeVia = false
		logf("[masque/h3-mim] dialing inner QUIC %s via outer tunnel (sni=%s)", endpoint, sni)
		cPkt, cErr := cfg.CustomPacketConn(ctx, remoteUDP)
		if cErr != nil {
			return nil, fmt.Errorf("masque: custom packet conn %s: %w", endpoint, cErr)
		}
		rawPktConn = cPkt
		pktConn = cPkt
	} else if usingHandshakeVia {
		logf("[masque/h3] initiating QUIC handshake via SOCKS5 UDP proxy %s (for foreign-IP migration)...", cfg.HandshakeVia)
		s5Conn, sErr := dialSOCKS5UDP(ctx, cfg.HandshakeVia)
		if sErr != nil {
			logf("[masque/h3] handshake-via proxy failed (%v); falling back to direct UDP+STUN", sErr)
			usingHandshakeVia = false
		} else {
			rawPktConn = s5Conn
			pktConn = s5Conn
		}
	}
	if rawPktConn == nil {
		lc := net.ListenConfig{Control: cfg.Control}
		lpConn, lErr := lc.ListenPacket(ctx, udpNetwork, ":0")
		if lErr != nil {
			return nil, fmt.Errorf("masque: listen udp: %w", lErr)
		}
		uConn, ok := lpConn.(*net.UDPConn)
		if !ok {
			_ = lpConn.Close()
			return nil, errors.New("masque: unexpected non-UDP packet conn")
		}
		_ = uConn.SetReadBuffer(4 * 1024 * 1024)
		_ = uConn.SetWriteBuffer(4 * 1024 * 1024)
		rawPktConn = uConn
		pktConn = uConn
		if cfg.STUNPreamble.Enabled {
			pktConn = antidpi.WrapSTUNPreamble(uConn, cfg.STUNPreamble)
		}
	}
	udpConn := pktConn

	qTr := &quic.Transport{
		Conn:               pktConn,
		ConnectionIDLength: DefaultQUICConnIDLen,
	}

	peerVerifier, pinErr := makePeerPubKeyVerifierStrict(cfg.Identity.MasquePeerPubKey)
	if pinErr != nil {
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, pinErr
	}
	tlsCfg := &tls.Config{
		ServerName:            sni,
		Certificates:          []tls.Certificate{clientCert},
		NextProtos:            []string{http3.NextProtoH3},
		MinVersion:            tls.VersionTLS13,
		InsecureSkipVerify:    true, // Cloudflare MASQUE uses enrolled SPKI pinning instead of WebPKI
		VerifyPeerCertificate: peerVerifier,
		CurvePreferences:      []tls.CurveID{tls.CurveP256, tls.CurveP384, tls.CurveP521},
	}

	initPktSize := uint16(DefaultQUICInitialPacketSize)
	disablePMTUD := false
	if cfg.CustomPacketConn != nil {
		initPktSize = 1200
		disablePMTUD = true
	}
	quicCfg := &quic.Config{
		EnableDatagrams:             true,
		InitialPacketSize:           initPktSize,
		DisablePathMTUDiscovery:     disablePMTUD,
		KeepAlivePeriod:             25 * time.Second,
		MaxIdleTimeout:              60 * time.Second,
		HandshakeIdleTimeout:        timeout,
		MaxIncomingStreams:          64,
		MaxIncomingUniStreams:       64,
		InitialStreamReceiveWindow:  4 * 1024 * 1024,
		MaxStreamReceiveWindow:      16 * 1024 * 1024,
		InitialConnectionReceiveWindow: 8 * 1024 * 1024,
		MaxConnectionReceiveWindow:     32 * 1024 * 1024,
	}

	dialCtx, dialCancel := context.WithTimeout(ctx, timeout)
	defer dialCancel()

	logf("[masque/h3] dialing %s (sni=%s, stunPreamble=%v)", endpoint, sni, cfg.STUNPreamble.Enabled)
	qConn, err := qTr.Dial(dialCtx, remoteUDP, tlsCfg, quicCfg)
	if err != nil {
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: quic dial %s: %w", endpoint, err)
	}

	h3Tr := &http3.Transport{
		EnableDatagrams: true,
	}
	h3Conn := h3Tr.NewClientConn(qConn)

	select {
	case <-h3Conn.ReceivedSettings():
	case <-dialCtx.Done():
		_ = qConn.CloseWithError(0, "settings timeout")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: timed out waiting for HTTP/3 SETTINGS: %w", dialCtx.Err())
	case <-qConn.Context().Done():
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: quic connection closed before SETTINGS: %w", qConn.Context().Err())
	}

	settings := h3Conn.Settings()
	if !settings.EnableDatagrams {
		_ = qConn.CloseWithError(0, "no datagrams")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, errors.New("masque: remote peer did not advertise HTTP/3 datagram support")
	}

	rstr, err := h3Conn.OpenRequestStream(dialCtx)
	if err != nil {
		_ = qConn.CloseWithError(0, "open stream failed")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: open HTTP/3 request stream: %w", err)
	}

	req := &http.Request{
		Method: http.MethodConnect,
		Proto:  "cf-connect-ip",
		Host:   DefaultConnectIPHost,
		URL: &url.URL{
			Scheme: "https",
			Host:   DefaultConnectIPHost,
			Path:   "/",
		},
		Header: http.Header{
			"Capsule-Protocol":  []string{"?1"},
			"User-Agent":        []string{""},
			"CF-Client-Version": []string{"a-6.35-4471"},
		},
	}
	stopCancel := context.AfterFunc(dialCtx, func() {
		_ = qConn.CloseWithError(0, "connect-ip dial canceled")
	})
	if err := rstr.SendRequestHeader(req); err != nil {
		stopCancel()
		_ = qConn.CloseWithError(0, "send header failed")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: send connect-ip headers: %w", err)
	}

	resp, err := rstr.ReadResponse()
	stopCancel()
	if err != nil {
		_ = qConn.CloseWithError(0, "read response failed")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: read connect-ip response: %w", err)
	}
	if resp.StatusCode != http.StatusOK {
		var errBody string
		if resp.Body != nil {
			b, _ := io.ReadAll(io.LimitReader(resp.Body, 256))
			errBody = strings.TrimSpace(string(b))
		}
		_ = qConn.CloseWithError(0, "connect-ip rejected")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: cf-connect-ip rejected with status: %d (%s)", resp.StatusCode, errBody)
	}

	var migUDP net.PacketConn
	var migTr *quic.Transport
	if usingHandshakeVia {
		migLC := net.ListenConfig{Control: cfg.Control}
		lpMig, dErr := migLC.ListenPacket(ctx, udpNetwork, ":0")
		directUDP, okMig := lpMig.(*net.UDPConn)
		if dErr == nil && okMig {
			_ = directUDP.SetReadBuffer(4 * 1024 * 1024)
			_ = directUDP.SetWriteBuffer(4 * 1024 * 1024)
			var directPC net.PacketConn = directUDP
			if cfg.STUNPreamble.Enabled {
				directPC = antidpi.WrapSTUNPreamble(directUDP, cfg.STUNPreamble)
			}
			tr2 := &quic.Transport{
				Conn:               directPC,
				ConnectionIDLength: DefaultQUICConnIDLen,
			}
			path, pErr := qConn.AddPath(tr2)
			if pErr == nil {
				probeCtx, probeCancel := context.WithTimeout(ctx, 4*time.Second)
				prErr := path.Probe(probeCtx)
				probeCancel()
				if prErr == nil {
					if swErr := path.Switch(); swErr == nil {
						migUDP = directPC
						migTr = tr2
						logf("[masque/h3] QUIC Connection Migration SUCCEEDED: switched to direct STUN UDP (foreign geo preserved at full speed!)")
					} else {
						logf("[masque/h3] QUIC path.Switch failed (%v); staying on initial path", swErr)
						_ = path.Close()
						_ = tr2.Close()
						_ = directPC.Close()
					}
				} else {
					logf("[masque/h3] QUIC path.Probe failed (%v); staying on initial path", prErr)
					_ = path.Close()
					_ = tr2.Close()
					_ = directPC.Close()
				}
			} else {
				_ = tr2.Close()
				_ = directPC.Close()
			}
		} else if lpMig != nil {
			_ = lpMig.Close()
		}
	}

	localAddrs, err := parseLocalAddresses(cfg.Identity.IPv4, cfg.Identity.IPv6)
	if err != nil {
		if migTr != nil {
			_ = migTr.Close()
		}
		if migUDP != nil {
			_ = migUDP.Close()
		}
		_ = qConn.CloseWithError(0, "invalid local addresses")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, err
	}
	dnsAddrs := parseDNSAddresses(cfg.DNSServers)

	tunDev, tnet, err := netstack.CreateNetTUN(localAddrs, dnsAddrs, mtu)
	if err != nil {
		if migTr != nil {
			_ = migTr.Close()
		}
		if migUDP != nil {
			_ = migUDP.Close()
		}
		_ = qConn.CloseWithError(0, "netstack init failed")
		_ = qTr.Close()
		_ = udpConn.Close()
		return nil, fmt.Errorf("masque: create gVisor netstack TUN: %w", err)
	}

	runCtx, cancel := context.WithCancel(context.Background())
	t := &Tunnel{
		endpoint:    endpoint,
		connectedAt: time.Now(),
		cancel:      cancel,
		udpConn:     udpConn,
		quicTr:      qTr,
		migUDPConn:  migUDP,
		migQuicTr:   migTr,
		quicConn:    qConn,
		h3Stream:    rstr,
		tunDev:      tunDev,
		tnet:        tnet,
		done:        make(chan struct{}),
	}

	t.lastRxUnix.Store(time.Now().UnixNano())
	go t.txLoop(runCtx, mtu)
	go t.rxLoop(runCtx)
	go t.capsuleDrainLoop(runCtx)
	go func() {
		select {
		case <-qConn.Context().Done():
			_ = t.Close()
		case <-t.done:
		}
	}()

	logf("[masque/h3] connect-ip 200 OK on %s (local=%v, mtu=%d)", endpoint, localAddrs, mtu)
	return t, nil
}

// DialContext opens a TCP or UDP connection through the MASQUE tunnel via gVisor netstack.
func (t *Tunnel) DialContext(ctx context.Context, network, addr string) (net.Conn, error) {
	if t == nil || t.closed.Load() {
		return nil, net.ErrClosed
	}
	return t.tnet.DialContext(ctx, network, addr)
}

// LastRxTime returns the timestamp of the last IP datagram received from the tunnel.
func (t *Tunnel) LastRxTime() time.Time {
	if t == nil {
		return time.Time{}
	}
	ns := t.lastRxUnix.Load()
	if ns <= 0 {
		return t.connectedAt
	}
	return time.Unix(0, ns)
}

// Done is closed when the underlying QUIC/MASQUE tunnel terminates.
func (t *Tunnel) Done() <-chan struct{} {
	return t.done
}

// IsAlive reports whether the tunnel is still open and not closed.
func (t *Tunnel) IsAlive() bool {
	if t == nil || t.closed.Load() {
		return false
	}
	select {
	case <-t.done:
		return false
	default:
		return true
	}
}

// Stats returns current packet/byte counters for the tunnel.
func (t *Tunnel) Stats() Stats {
	return Stats{
		Endpoint:    t.endpoint,
		TxPackets:   t.txPackets.Load(),
		RxPackets:   t.rxPackets.Load(),
		TxBytes:     t.txBytes.Load(),
		RxBytes:     t.rxBytes.Load(),
		ConnectedAt: t.connectedAt,
	}
}

// ProbeTrace verifies live end-to-end traffic by fetching https://1.1.1.1/cdn-cgi/trace through the tunnel.
func (t *Tunnel) ProbeTrace(ctx context.Context) (TraceResult, error) {
	return probeTraceViaDialer(ctx, t.DialContext)
}

func probeTraceViaDialer(ctx context.Context, dial func(context.Context, string, string) (net.Conn, error)) (TraceResult, error) {
	tr := &http.Transport{
		DialContext:     dial,
		TLSClientConfig: &tls.Config{MinVersion: tls.VersionTLS12},
	}
	defer tr.CloseIdleConnections()

	client := &http.Client{Transport: tr, Timeout: 10 * time.Second}
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, "https://1.1.1.1/cdn-cgi/trace", nil)
	if err != nil {
		return TraceResult{}, err
	}
	start := time.Now()
	resp, err := client.Do(req)
	if err != nil {
		return TraceResult{}, err
	}
	defer resp.Body.Close()

	body, err := io.ReadAll(io.LimitReader(resp.Body, 8192))
	if err != nil {
		return TraceResult{}, err
	}
	res := parseTraceBody(string(body))
	res.RTT = time.Since(start)
	return res, nil
}

// Close shuts down the MASQUE HTTP/3 tunnel, gVisor netstack, and UDP socket.
func (t *Tunnel) Close() error {
	if t == nil {
		return nil
	}
	t.closeOnce.Do(func() {
		t.closed.Store(true)
		if t.cancel != nil {
			t.cancel()
		}
		if t.h3Stream != nil {
			_ = t.h3Stream.Close()
		}
		if t.quicConn != nil {
			_ = t.quicConn.CloseWithError(0, "client shutdown")
		}
		if t.tunDev != nil {
			_ = t.tunDev.Close()
		}
		if t.quicTr != nil {
			_ = t.quicTr.Close()
		}
		if t.migQuicTr != nil {
			_ = t.migQuicTr.Close()
		}
		if t.migUDPConn != nil {
			_ = t.migUDPConn.Close()
		}
		if t.udpConn != nil {
			_ = t.udpConn.Close()
		}
		close(t.done)
	})
	return nil
}

func (t *Tunnel) txLoop(ctx context.Context, mtu int) {
	defer t.Close()
	bufs := [][]byte{make([]byte, mtu+64)}
	sizes := make([]int, 1)
	dgramBuf := make([]byte, mtu+65)

	for {
		select {
		case <-ctx.Done():
			return
		default:
		}
		n, err := t.tunDev.Read(bufs, sizes, 0)
		if err != nil {
			return
		}
		if n <= 0 || sizes[0] <= 0 {
			continue
		}
		pkt := bufs[0][:sizes[0]]
		frame := encodeIPDatagramInto(dgramBuf, pkt)
		if err := t.h3Stream.SendDatagram(frame); err != nil {
			// Oversized single packet can return DatagramTooLargeError; skip rather than killing tunnel.
			if strings.Contains(strings.ToLower(err.Error()), "too large") {
				continue
			}
			return
		}
		t.txPackets.Add(1)
		t.txBytes.Add(int64(len(pkt)))
	}
}

func (t *Tunnel) rxLoop(ctx context.Context) {
	defer t.Close()
	for {
		dgram, err := t.h3Stream.ReceiveDatagram(ctx)
		if err != nil {
			return
		}
		ipPkt, ok := decodeIPDatagram(dgram)
		if !ok {
			continue
		}
		if _, err := t.tunDev.Write([][]byte{ipPkt}, 0); err != nil {
			return
		}
		t.rxPackets.Add(1)
		t.rxBytes.Add(int64(len(ipPkt)))
		t.lastRxUnix.Store(time.Now().UnixNano())
	}
}

func (t *Tunnel) capsuleDrainLoop(ctx context.Context) {
	buf := make([]byte, 2048)
	for {
		select {
		case <-ctx.Done():
			return
		default:
		}
		if _, err := t.h3Stream.Read(buf); err != nil {
			return
		}
	}
}

// encodeIPDatagram prepends RFC 9484 Context ID 0 (varint 0x00) to a raw IP packet.
func encodeIPDatagram(ipPacket []byte) []byte {
	out := make([]byte, 1+len(ipPacket))
	out[0] = 0x00
	copy(out[1:], ipPacket)
	return out
}

func encodeIPDatagramInto(dst, ipPacket []byte) []byte {
	need := 1 + len(ipPacket)
	if len(dst) < need {
		return encodeIPDatagram(ipPacket)
	}
	dst[0] = 0x00
	copy(dst[1:need], ipPacket)
	return dst[:need]
}

// decodeIPDatagram validates RFC 9484 Context ID 0 (0x00) and returns the inner IP packet.
func decodeIPDatagram(dgram []byte) ([]byte, bool) {
	if len(dgram) < 2 || dgram[0] != 0x00 {
		return nil, false
	}
	return dgram[1:], true
}

func parseLocalAddresses(v4Str, v6Str string) ([]netip.Addr, error) {
	var addrs []netip.Addr
	if v4Str != "" {
		clean := strings.Split(strings.TrimSpace(v4Str), "/")[0]
		if ip, err := netip.ParseAddr(clean); err == nil {
			addrs = append(addrs, ip)
		}
	}
	if v6Str != "" {
		clean := strings.Split(strings.TrimSpace(v6Str), "/")[0]
		if ip, err := netip.ParseAddr(clean); err == nil {
			addrs = append(addrs, ip)
		}
	}
	if len(addrs) == 0 {
		return nil, errors.New("masque: identity has no valid IPv4 or IPv6 interface address")
	}
	return addrs, nil
}

func parseDNSAddresses(servers []string) []netip.Addr {
	var out []netip.Addr
	for _, s := range servers {
		if ip, err := netip.ParseAddr(strings.TrimSpace(s)); err == nil {
			out = append(out, ip)
		}
	}
	if len(out) == 0 {
		out = []netip.Addr{
			netip.MustParseAddr("1.1.1.1"),
			netip.MustParseAddr("1.0.0.1"),
		}
	}
	return out
}

func parseTraceBody(body string) TraceResult {
	kv := make(map[string]string)
	sc := bufio.NewScanner(strings.NewReader(body))
	for sc.Scan() {
		line := strings.TrimSpace(sc.Text())
		if k, v, ok := strings.Cut(line, "="); ok {
			kv[strings.TrimSpace(k)] = strings.TrimSpace(v)
		}
	}
	return TraceResult{
		Warp: kv["warp"],
		IP:   kv["ip"],
		Loc:  kv["loc"],
		Colo: kv["colo"],
		Raw:  kv,
	}
}
