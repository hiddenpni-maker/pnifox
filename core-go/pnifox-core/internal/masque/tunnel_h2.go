package masque

import (
	"bytes"
	"context"
	"crypto/tls"
	"errors"
	"fmt"
	"io"
	"net"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/quic-go/quic-go/quicvarint"
	"golang.org/x/net/http2"
	"golang.org/x/net/http2/hpack"
	"golang.zx2c4.com/wireguard/tun"
	"golang.zx2c4.com/wireguard/tun/netstack"

	"ir.pnifox/pnifox-core/internal/antidpi"
)

const (
	// h2MaxDataChunk keeps HTTP/2 DATA frames within default 16KB RFC 9113 max frame size.
	h2MaxDataChunk = 16384
)

// TunnelH2 is a native Go RFC 9484 MASQUE HTTP/2 (TCP + TLS Fragment) IP tunnel
// backed by the same userspace gVisor netstack as HTTP/3.
type TunnelH2 struct {
	endpoint    string
	connectedAt time.Time
	cancel      context.CancelFunc
	tlsConn     *tls.Conn
	framer      *http2.Framer
	writeMu     sync.Mutex
	tunDev      tun.Device
	tnet        *netstack.Net

	fcMu              sync.Mutex
	fcCond            *sync.Cond
	sendConnWin       int64
	sendStreamWin     int64
	peerInitStreamWin int64

	txPackets atomic.Int64
	rxPackets atomic.Int64
	txBytes    atomic.Int64
	rxBytes    atomic.Int64
	lastRxUnix atomic.Int64

	closed    atomic.Bool
	closeOnce sync.Once
	done      chan struct{}
}

// ConnectH2 establishes a native Cloudflare WARP MASQUE HTTP/2 tunnel over TCP
// with optional TLS ClientHello fragmentation (for ISPs that block UDP/QUIC).
func ConnectH2(ctx context.Context, cfg Config) (*TunnelH2, error) {
	if cfg.Identity == nil {
		return nil, errors.New("masque/h2: nil identity")
	}
	clientCert, err := cfg.Identity.TLSCertificate()
	if err != nil {
		return nil, fmt.Errorf("masque/h2: load client TLS cert: %w", err)
	}

	endpoint := strings.TrimSpace(cfg.Endpoint)
	if endpoint == "" {
		endpoint = strings.TrimSpace(cfg.Identity.MasqueEndpoint)
	}
	if endpoint == "" {
		endpoint = "162.159.198.2:443"
	}
	if host, port, splitErr := net.SplitHostPort(endpoint); splitErr == nil {
		if strings.TrimSpace(port) == "" {
			endpoint = net.JoinHostPort(host, "443")
		}
	} else {
		endpoint = net.JoinHostPort(endpoint, "443")
	}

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

	dialCtx, dialCancel := context.WithTimeout(ctx, timeout)
	defer dialCancel()

	var rawConn net.Conn
	if cfg.CustomTCPDial != nil {
		logf("[masque/h2-mim] dialing inner tcp %s via outer tunnel (sni=%q)", endpoint, cfg.SNI)
		rawConn, err = cfg.CustomTCPDial(dialCtx, "tcp", endpoint)
	} else {
		logf("[masque/h2] dialing tcp %s (sni=%q, fragment=%v)", endpoint, cfg.SNI, cfg.FragConfig.Enabled)
		dialer := &net.Dialer{Timeout: timeout, KeepAlive: 25 * time.Second, Control: cfg.Control}
		rawConn, err = dialer.DialContext(dialCtx, "tcp", endpoint)
	}
	if err != nil {
		return nil, fmt.Errorf("masque/h2: tcp dial %s: %w", endpoint, err)
	}
	if tc, ok := rawConn.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
	}

	wrappedConn := rawConn
	if cfg.CustomTCPDial == nil {
		wrappedConn = antidpi.WrapFragmentConn(rawConn, cfg.FragConfig)
	}
	peerVerifier, pinErr := makePeerPubKeyVerifierStrict(cfg.Identity.MasquePeerPubKey)
	if pinErr != nil {
		_ = rawConn.Close()
		return nil, pinErr
	}
	tlsCfg := &tls.Config{
		ServerName:            strings.TrimSpace(cfg.SNI), // empty string omits SNI extension cleanly
		Certificates:          []tls.Certificate{clientCert},
		NextProtos:            []string{"h2"},
		MinVersion:            tls.VersionTLS13,
		InsecureSkipVerify:    true, // Cloudflare MASQUE uses enrolled SPKI pinning instead of WebPKI
		VerifyPeerCertificate: peerVerifier,
		CurvePreferences:      []tls.CurveID{tls.CurveP256, tls.CurveP384, tls.CurveP521},
	}

	tlsConn := tls.Client(wrappedConn, tlsCfg)
	if err := tlsConn.HandshakeContext(dialCtx); err != nil {
		_ = rawConn.Close()
		return nil, fmt.Errorf("masque/h2: tls handshake %s: %w", endpoint, err)
	}
	if proto := tlsConn.ConnectionState().NegotiatedProtocol; proto != "h2" {
		_ = tlsConn.Close()
		return nil, fmt.Errorf("masque/h2: unexpected ALPN %q (expected h2)", proto)
	}

	_ = tlsConn.SetDeadline(time.Now().Add(timeout))
	stopCancel := context.AfterFunc(dialCtx, func() {
		_ = tlsConn.SetDeadline(time.Now())
	})
	defer stopCancel()
	if _, err := io.WriteString(tlsConn, http2.ClientPreface); err != nil {
		_ = tlsConn.Close()
		return nil, fmt.Errorf("masque/h2: write client preface: %w", err)
	}

	fr := http2.NewFramer(tlsConn, tlsConn)
	fr.SetMaxReadFrameSize(1 << 20)

	if err := fr.WriteSettings(
		http2.Setting{ID: http2.SettingInitialWindowSize, Val: 16 * 1024 * 1024},
		http2.Setting{ID: http2.SettingMaxFrameSize, Val: h2MaxDataChunk},
	); err != nil {
		_ = tlsConn.Close()
		return nil, fmt.Errorf("masque/h2: write settings: %w", err)
	}
	if err := fr.WriteWindowUpdate(0, 32*1024*1024); err != nil {
		_ = tlsConn.Close()
		return nil, fmt.Errorf("masque/h2: write conn window update: %w", err)
	}

	// RFC 9113 default outbound send windows (connection + stream 1)
	var sendConnWin int64 = 65535
	var sendStreamWin int64 = 65535
	var peerInitStreamWin int64 = 65535
	applyServerSettings := func(sf *http2.SettingsFrame) {
		if val, ok := sf.Value(http2.SettingInitialWindowSize); ok {
			delta := int64(val) - peerInitStreamWin
			peerInitStreamWin = int64(val)
			sendStreamWin += delta
		}
	}

	// RFC 8441: MUST wait for server's initial SETTINGS (advertising ENABLE_CONNECT_PROTOCOL)
	// and acknowledge it BEFORE sending an Extended CONNECT (:protocol=connect-ip) request.
	gotServerSettings := false
	for !gotServerSettings {
		f, err := fr.ReadFrame()
		if err != nil {
			_ = tlsConn.Close()
			return nil, fmt.Errorf("masque/h2: wait server settings: %w", err)
		}
		switch frame := f.(type) {
		case *http2.SettingsFrame:
			if !frame.IsAck() {
				applyServerSettings(frame)
				if err := fr.WriteSettingsAck(); err != nil {
					_ = tlsConn.Close()
					return nil, fmt.Errorf("masque/h2: write settings ack: %w", err)
				}
				gotServerSettings = true
			}
		case *http2.PingFrame:
			if !frame.IsAck() {
				_ = fr.WritePing(true, frame.Data)
			}
		case *http2.WindowUpdateFrame:
			if frame.StreamID == 0 {
				sendConnWin += int64(frame.Increment)
			} else if frame.StreamID == 1 {
				sendStreamWin += int64(frame.Increment)
			}
		case *http2.GoAwayFrame:
			_ = tlsConn.Close()
			return nil, fmt.Errorf("masque/h2: goaway before settings (code=%v)", frame.ErrCode)
		}
	}

	// Send RFC 9484 Extended CONNECT-IP on Stream 1.
	var hdrBuf bytes.Buffer
	hEnc := hpack.NewEncoder(&hdrBuf)
	for _, hf := range []hpack.HeaderField{
		{Name: ":method", Value: "CONNECT"},
		{Name: ":protocol", Value: "connect-ip"},
		{Name: ":scheme", Value: "https"},
		{Name: ":authority", Value: DefaultConnectIPHost},
		{Name: ":path", Value: "/"},
		{Name: "capsule-protocol", Value: "?1"},
		{Name: "cf-client-version", Value: "a-6.35-4471"},
	} {
		if err := hEnc.WriteField(hf); err != nil {
			_ = tlsConn.Close()
			return nil, fmt.Errorf("masque/h2: encode header %s: %w", hf.Name, err)
		}
	}

	if err := fr.WriteHeaders(http2.HeadersFrameParam{
		StreamID:      1,
		BlockFragment: hdrBuf.Bytes(),
		EndStream:     false,
		EndHeaders:    true,
	}); err != nil {
		_ = tlsConn.Close()
		return nil, fmt.Errorf("masque/h2: write connect-ip headers: %w", err)
	}

	// Read server frames until Stream 1 HEADERS response arrives.
	var status string
	var hdrBlock bytes.Buffer
	hDec := hpack.NewDecoder(4096, func(f hpack.HeaderField) {
		if f.Name == ":status" {
			status = f.Value
		}
	})
	defer hDec.Close()

	for status == "" {
		f, err := fr.ReadFrame()
		if err != nil {
			_ = tlsConn.Close()
			return nil, fmt.Errorf("masque/h2: read handshake frame: %w", err)
		}
		switch frame := f.(type) {
		case *http2.SettingsFrame:
			if !frame.IsAck() {
				applyServerSettings(frame)
				_ = fr.WriteSettingsAck()
			}
		case *http2.PingFrame:
			if !frame.IsAck() {
				_ = fr.WritePing(true, frame.Data)
			}
		case *http2.WindowUpdateFrame:
			if frame.StreamID == 0 {
				sendConnWin += int64(frame.Increment)
			} else if frame.StreamID == 1 {
				sendStreamWin += int64(frame.Increment)
			}
		case *http2.HeadersFrame:
			if frame.StreamID == 1 {
				hdrBlock.Write(frame.HeaderBlockFragment())
				if frame.HeadersEnded() {
					if _, err := hDec.Write(hdrBlock.Bytes()); err != nil {
						_ = tlsConn.Close()
						return nil, fmt.Errorf("masque/h2: decode response headers: %w", err)
					}
					hdrBlock.Reset()
				}
			}
		case *http2.ContinuationFrame:
			if frame.StreamID == 1 {
				hdrBlock.Write(frame.HeaderBlockFragment())
				if frame.HeadersEnded() {
					if _, err := hDec.Write(hdrBlock.Bytes()); err != nil {
						_ = tlsConn.Close()
						return nil, fmt.Errorf("masque/h2: decode continuation headers: %w", err)
					}
					hdrBlock.Reset()
				}
			}
		case *http2.RSTStreamFrame:
			_ = tlsConn.Close()
			return nil, fmt.Errorf("masque/h2: stream reset during handshake (code=%v)", frame.ErrCode)
		case *http2.GoAwayFrame:
			_ = tlsConn.Close()
			return nil, fmt.Errorf("masque/h2: goaway during handshake (code=%v)", frame.ErrCode)
		}
	}

	if status != "200" {
		_ = tlsConn.Close()
		return nil, fmt.Errorf("masque/h2: connect-ip rejected with status: %s", status)
	}
	stopCancel()
	_ = tlsConn.SetDeadline(time.Time{})

	localAddrs, err := parseLocalAddresses(cfg.Identity.IPv4, cfg.Identity.IPv6)
	if err != nil {
		_ = tlsConn.Close()
		return nil, err
	}
	dnsAddrs := parseDNSAddresses(cfg.DNSServers)

	tunDev, tnet, err := netstack.CreateNetTUN(localAddrs, dnsAddrs, mtu)
	if err != nil {
		_ = tlsConn.Close()
		return nil, fmt.Errorf("masque/h2: create gVisor netstack TUN: %w", err)
	}

	runCtx, cancel := context.WithCancel(context.Background())
	t := &TunnelH2{
		endpoint:          endpoint,
		connectedAt:       time.Now(),
		cancel:            cancel,
		tlsConn:           tlsConn,
		framer:            fr,
		tunDev:            tunDev,
		tnet:              tnet,
		sendConnWin:       sendConnWin,
		sendStreamWin:     sendStreamWin,
		peerInitStreamWin: peerInitStreamWin,
		done:              make(chan struct{}),
	}
	t.fcCond = sync.NewCond(&t.fcMu)

	t.lastRxUnix.Store(time.Now().UnixNano())
	go t.txLoop(runCtx, mtu)
	go t.rxLoop(runCtx)
	go t.keepaliveLoop(runCtx)

	logf("[masque/h2] connect-ip 200 OK on %s (local=%v, mtu=%d)", endpoint, localAddrs, mtu)
	return t, nil
}

// DialContext opens a TCP or UDP connection through the MASQUE HTTP/2 tunnel via gVisor netstack.
func (t *TunnelH2) DialContext(ctx context.Context, network, addr string) (net.Conn, error) {
	if t == nil || t.closed.Load() {
		return nil, net.ErrClosed
	}
	return t.tnet.DialContext(ctx, network, addr)
}

func (t *TunnelH2) LastRxTime() time.Time {
	if t == nil {
		return time.Time{}
	}
	ns := t.lastRxUnix.Load()
	if ns <= 0 {
		return t.connectedAt
	}
	return time.Unix(0, ns)
}

func (t *TunnelH2) Done() <-chan struct{} {
	return t.done
}

func (t *TunnelH2) IsAlive() bool {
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

func (t *TunnelH2) ProbeTrace(ctx context.Context) (TraceResult, error) {
	return probeTraceViaDialer(ctx, t.DialContext)
}

func (t *TunnelH2) Close() error {
	if t == nil {
		return nil
	}
	t.closeOnce.Do(func() {
		t.closed.Store(true)
		if t.cancel != nil {
			t.cancel()
		}
		if t.fcCond != nil {
			t.fcMu.Lock()
			t.fcCond.Broadcast()
			t.fcMu.Unlock()
		}
		if t.tunDev != nil {
			_ = t.tunDev.Close()
		}
		if t.tlsConn != nil {
			_ = t.tlsConn.Close()
		}
		close(t.done)
	})
	return nil
}

func (t *TunnelH2) reserveSendWindow(ctx context.Context, want int) int {
	t.fcMu.Lock()
	defer t.fcMu.Unlock()
	for {
		if ctx.Err() != nil || t.closed.Load() {
			return 0
		}
		avail := t.sendConnWin
		if t.sendStreamWin < avail {
			avail = t.sendStreamWin
		}
		if avail > 0 {
			n := want
			if int64(n) > avail {
				n = int(avail)
			}
			if n > h2MaxDataChunk {
				n = h2MaxDataChunk
			}
			t.sendConnWin -= int64(n)
			t.sendStreamWin -= int64(n)
			return n
		}
		t.fcCond.Wait()
	}
}

func (t *TunnelH2) txLoop(ctx context.Context, mtu int) {
	defer t.Close()
	bufs := [][]byte{make([]byte, mtu+64)}
	sizes := make([]int, 1)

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
		capsule := encodeDatagramCapsule(pkt)

		for off := 0; off < len(capsule); {
			chunkLen := t.reserveSendWindow(ctx, len(capsule)-off)
			if chunkLen <= 0 {
				return
			}
			t.writeMu.Lock()
			err = t.framer.WriteData(1, false, capsule[off:off+chunkLen])
			t.writeMu.Unlock()
			if err != nil {
				return
			}
			off += chunkLen
		}
		t.txPackets.Add(1)
		t.txBytes.Add(int64(len(pkt)))
	}
}

func (t *TunnelH2) rxLoop(ctx context.Context) {
	defer t.Close()
	var capBuf []byte
	var unackedConn, unackedStream uint32

	for {
		select {
		case <-ctx.Done():
			return
		default:
		}
		f, err := t.framer.ReadFrame()
		if err != nil {
			return
		}
		switch frame := f.(type) {
		case *http2.DataFrame:
			if frame.StreamID != 1 {
				continue
			}
			data := frame.Data()
			if n := uint32(len(data)); n > 0 {
				unackedConn += n
				unackedStream += n
				if unackedConn >= 256*1024 {
					t.writeMu.Lock()
					_ = t.framer.WriteWindowUpdate(0, unackedConn)
					t.writeMu.Unlock()
					unackedConn = 0
				}
				if unackedStream >= 256*1024 {
					t.writeMu.Lock()
					_ = t.framer.WriteWindowUpdate(1, unackedStream)
					t.writeMu.Unlock()
					unackedStream = 0
				}

				capBuf = append(capBuf, data...)
				var pkts [][]byte
				pkts, capBuf = drainDatagramCapsules(capBuf)
				for _, ipPkt := range pkts {
					if _, werr := t.tunDev.Write([][]byte{ipPkt}, 0); werr != nil {
						return
					}
					t.rxPackets.Add(1)
					t.rxBytes.Add(int64(len(ipPkt)))
					t.lastRxUnix.Store(time.Now().UnixNano())
				}
			}
			if frame.StreamEnded() {
				return
			}
		case *http2.PingFrame:
			if !frame.IsAck() {
				t.writeMu.Lock()
				_ = t.framer.WritePing(true, frame.Data)
				t.writeMu.Unlock()
			}
		case *http2.WindowUpdateFrame:
			t.fcMu.Lock()
			if frame.StreamID == 0 {
				t.sendConnWin += int64(frame.Increment)
				t.fcCond.Broadcast()
			} else if frame.StreamID == 1 {
				t.sendStreamWin += int64(frame.Increment)
				t.fcCond.Broadcast()
			}
			t.fcMu.Unlock()
		case *http2.SettingsFrame:
			if !frame.IsAck() {
				if val, ok := frame.Value(http2.SettingInitialWindowSize); ok {
					t.fcMu.Lock()
					delta := int64(val) - t.peerInitStreamWin
					t.peerInitStreamWin = int64(val)
					t.sendStreamWin += delta
					t.fcCond.Broadcast()
					t.fcMu.Unlock()
				}
				t.writeMu.Lock()
				_ = t.framer.WriteSettingsAck()
				t.writeMu.Unlock()
			}
		case *http2.RSTStreamFrame:
			if frame.StreamID == 1 {
				return
			}
		case *http2.GoAwayFrame:
			return
		}
	}
}

func (t *TunnelH2) keepaliveLoop(ctx context.Context) {
	ticker := time.NewTicker(25 * time.Second)
	defer ticker.Stop()
	var pingData [8]byte
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			t.writeMu.Lock()
			err := t.framer.WritePing(false, pingData)
			t.writeMu.Unlock()
			if err != nil {
				t.Close()
				return
			}
		}
	}
}

func writeH2DataChunked(fr *http2.Framer, streamID uint32, payload []byte) error {
	for len(payload) > 0 {
		chunk := payload
		if len(chunk) > h2MaxDataChunk {
			chunk = payload[:h2MaxDataChunk]
		}
		if err := fr.WriteData(streamID, false, chunk); err != nil {
			return err
		}
		payload = payload[len(chunk):]
	}
	return nil
}

// encodeDatagramCapsule encodes a raw IP packet as an RFC 9297 DATAGRAM capsule (type 0x00)
// carrying an RFC 9484 Context ID 0 (0x00) followed by the IP packet bytes.
func encodeDatagramCapsule(ipPacket []byte) []byte {
	valLen := uint64(1 + len(ipPacket))
	out := make([]byte, 0, 1+8+1+len(ipPacket))
	out = quicvarint.Append(out, 0x00) // Capsule Type: DATAGRAM (0x00)
	out = quicvarint.Append(out, valLen)
	out = append(out, 0x00) // Context ID 0
	out = append(out, ipPacket...)
	return out
}

// drainDatagramCapsules parses all complete RFC 9297 capsules from buf, returning
// extracted inner IP packets (from DATAGRAM capsules with Context ID 0) and any trailing incomplete bytes.
func drainDatagramCapsules(buf []byte) (packets [][]byte, remainder []byte) {
	offset := 0
	for offset < len(buf) {
		r := bytes.NewReader(buf[offset:])
		capType, err := quicvarint.Read(r)
		if err != nil {
			break
		}
		capLen, err := quicvarint.Read(r)
		if err != nil {
			break
		}
		headerBytes := len(buf[offset:]) - r.Len()
		totalNeed := offset + headerBytes + int(capLen)
		if totalNeed > len(buf) || capLen > 65536 {
			if capLen > 65536 {
				// Corrupt stream framing; discard buffer cleanly.
				return packets, nil
			}
			break
		}
		payload := buf[offset+headerBytes : totalNeed]
		if capType == 0x00 && len(payload) > 1 && payload[0] == 0x00 {
			cp := make([]byte, len(payload)-1)
			copy(cp, payload[1:])
			packets = append(packets, cp)
		}
		offset = totalNeed
	}
	if offset == 0 {
		return packets, buf
	}
	if offset >= len(buf) {
		return packets, buf[:0]
	}
	rem := make([]byte, len(buf)-offset)
	copy(rem, buf[offset:])
	return packets, rem
}
