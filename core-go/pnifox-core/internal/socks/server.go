package socks

import (
	"bufio"
	"context"
	"crypto/subtle"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"strconv"
	"strings"
	"sync"
	"time"
)

// DialFunc dials an upstream TCP target (direct, fragmented, or chained via upstream SOCKS5).
type DialFunc func(ctx context.Context, network, addr string) (net.Conn, error)

// relayBufPool reuses 256KB buffers across SOCKS5/HTTP streams for maximum multi-stream throughput & low GC overhead.
var relayBufPool = sync.Pool{
	New: func() any {
		b := make([]byte, 256*1024)
		return &b
	},
}

// Server is a lightweight zero-dependency RFC 1928 SOCKS5 TCP + UDP ASSOCIATE server.
type Server struct {
	BindAddr   string
	Dial       DialFunc
	DialUDP    func(ctx context.Context, addr string) (net.Conn, error)
	SniffRawIP bool
	// Optional RFC 1929 username/password authentication (supplied via env, never argv).
	AuthUser string
	AuthPass string
	// Optional bounded diagnostic logger (used for UDP ASSOCIATE visibility).
	Logf func(format string, args ...any)

	mu       sync.Mutex
	listener net.Listener
}

// ListenAndServe binds the SOCKS5 listener and serves connections until ctx is cancelled.
func (s *Server) ListenAndServe(ctx context.Context, onReady func(addr string)) error {
	ln, err := net.Listen("tcp", s.BindAddr)
	if err != nil {
		return err
	}
	s.mu.Lock()
	s.listener = ln
	s.mu.Unlock()

	if onReady != nil {
		onReady(ln.Addr().String())
	}

	go func() {
		<-ctx.Done()
		_ = ln.Close()
	}()

	for {
		conn, err := ln.Accept()
		if err != nil {
			select {
			case <-ctx.Done():
				return nil
			default:
				return err
			}
		}
		go s.handleConn(ctx, conn)
	}
}

func (s *Server) handleConn(ctx context.Context, c net.Conn) {
	defer c.Close()
	_ = c.SetDeadline(time.Now().Add(15 * time.Second))

	// 1. Greeting: VER, NMETHODS, METHODS...
	hdr := make([]byte, 2)
	if _, err := io.ReadFull(c, hdr); err != nil {
		return
	}
	if hdr[0] != 0x05 {
		return
	}
	methods := make([]byte, int(hdr[1]))
	if _, err := io.ReadFull(c, methods); err != nil {
		return
	}
	if s.AuthUser != "" || s.AuthPass != "" {
		hasUserPass := false
		for _, m := range methods {
			if m == 0x02 {
				hasUserPass = true
				break
			}
		}
		if !hasUserPass {
			_, _ = c.Write([]byte{0x05, 0xFF})
			return
		}
		if _, err := c.Write([]byte{0x05, 0x02}); err != nil {
			return
		}
		// RFC 1929 subnegotiation: VER(1)=0x01, ULEN(1), UNAME, PLEN(1), PASSWD
		verUlen := make([]byte, 2)
		if _, err := io.ReadFull(c, verUlen); err != nil || verUlen[0] != 0x01 {
			_, _ = c.Write([]byte{0x01, 0x01})
			return
		}
		uBytes := make([]byte, int(verUlen[1]))
		if _, err := io.ReadFull(c, uBytes); err != nil {
			_, _ = c.Write([]byte{0x01, 0x01})
			return
		}
		pLenBuf := make([]byte, 1)
		if _, err := io.ReadFull(c, pLenBuf); err != nil {
			_, _ = c.Write([]byte{0x01, 0x01})
			return
		}
		pBytes := make([]byte, int(pLenBuf[0]))
		if _, err := io.ReadFull(c, pBytes); err != nil {
			_, _ = c.Write([]byte{0x01, 0x01})
			return
		}
		uOK := subtle.ConstantTimeCompare(uBytes, []byte(s.AuthUser)) == 1
		pOK := subtle.ConstantTimeCompare(pBytes, []byte(s.AuthPass)) == 1
		if !(uOK && pOK) {
			_, _ = c.Write([]byte{0x01, 0x01})
			return
		}
		if _, err := c.Write([]byte{0x01, 0x00}); err != nil {
			return
		}
	} else {
		if _, err := c.Write([]byte{0x05, 0x00}); err != nil {
			return
		}
	}

	// 2. Request: VER, CMD, RSV, ATYP, DST.ADDR, DST.PORT
	reqHdr := make([]byte, 4)
	if _, err := io.ReadFull(c, reqHdr); err != nil {
		return
	}
	cmd := reqHdr[1]
	if reqHdr[0] != 0x05 || (cmd != 0x01 && (cmd != 0x03 || s.DialUDP == nil)) {
		_, _ = c.Write([]byte{0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}

	var host string
	switch reqHdr[3] {
	case 0x01: // IPv4
		addr := make([]byte, 4)
		if _, err := io.ReadFull(c, addr); err != nil {
			return
		}
		host = net.IP(addr).String()
	case 0x03: // Domain
		lenBuf := make([]byte, 1)
		if _, err := io.ReadFull(c, lenBuf); err != nil {
			return
		}
		dom := make([]byte, int(lenBuf[0]))
		if _, err := io.ReadFull(c, dom); err != nil {
			return
		}
		host = string(dom)
	case 0x04: // IPv6
		addr := make([]byte, 16)
		if _, err := io.ReadFull(c, addr); err != nil {
			return
		}
		host = net.IP(addr).String()
	default:
		_, _ = c.Write([]byte{0x05, 0x08, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}

	portBuf := make([]byte, 2)
	if _, err := io.ReadFull(c, portBuf); err != nil {
		return
	}
	port := binary.BigEndian.Uint16(portBuf)
	if cmd == 0x03 {
		s.handleUDPAssociate(ctx, c)
		return
	}
	target := net.JoinHostPort(host, strconv.Itoa(int(port)))

	dialFn := s.Dial
	if dialFn == nil {
		d := &net.Dialer{Timeout: 12 * time.Second}
		dialFn = d.DialContext
	}

	var initialPayload []byte
	repliedEarly := false
	if s.SniffRawIP && net.ParseIP(host) != nil && !isPublicDNSIP(host) && (port == 443 || port == 80 || port == 8443 || port == 8080) {
		// Reply SOCKS5 success so TUN/Wintun clients transmit TLS ClientHello / HTTP headers,
		// allowing SmartRouter to classify the real domain even when TUN only sent a raw IP.
		if _, err := c.Write([]byte{0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0}); err != nil {
			return
		}
		repliedEarly = true
		_ = c.SetReadDeadline(time.Now().Add(3 * time.Second))
		peekBuf := make([]byte, 8192)
		n, readErr := c.Read(peekBuf)
		if n > 0 {
			// If TLS ClientHello record was split across TCP segments, read remainder up to 8KB.
			if peekBuf[0] == 0x16 && n >= 5 {
				recTotal := 5 + int(binary.BigEndian.Uint16(peekBuf[3:5]))
				if recTotal > n && recTotal <= len(peekBuf) {
					_ = c.SetReadDeadline(time.Now().Add(500 * time.Millisecond))
					extra, _ := io.ReadFull(c, peekBuf[n:recTotal])
					n += extra
				}
			}
			initialPayload = peekBuf[:n]
			if sniffed := extractHostFromPayload(initialPayload); sniffed != "" {
				target = net.JoinHostPort(sniffed, strconv.Itoa(int(port)))
			}
		} else if readErr != nil {
			return
		}
	}

	upCtx, cancel := context.WithTimeout(ctx, 15*time.Second)
	up, err := dialFn(upCtx, "tcp", target)
	cancel()
	if err != nil {
		if !repliedEarly {
			_, _ = c.Write([]byte{0x05, 0x05, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		}
		return
	}
	defer up.Close()

	// Clear handshake deadline and tune TCP sockets for max throughput & lowest latency.
	_ = c.SetDeadline(time.Time{})
	_ = up.SetDeadline(time.Time{})
	if tc, ok := c.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
		_ = tc.SetReadBuffer(256 * 1024)
		_ = tc.SetWriteBuffer(256 * 1024)
		_ = tc.SetKeepAlive(true)
		_ = tc.SetKeepAlivePeriod(30 * time.Second)
	}
	if tc, ok := up.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
		_ = tc.SetReadBuffer(256 * 1024)
		_ = tc.SetWriteBuffer(256 * 1024)
		_ = tc.SetKeepAlive(true)
		_ = tc.SetKeepAlivePeriod(30 * time.Second)
	}

	if !repliedEarly {
		if _, err := c.Write([]byte{0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0}); err != nil {
			return
		}
	}
	if len(initialPayload) > 0 {
		if _, err := up.Write(initialPayload); err != nil {
			return
		}
	}

	var wg sync.WaitGroup
	wg.Add(2)
	go func() {
		defer wg.Done()
		bufPtr := relayBufPool.Get().(*[]byte)
		defer relayBufPool.Put(bufPtr)
		_, _ = io.CopyBuffer(up, c, *bufPtr)
		closeWriteOrDeadline(up)
	}()
	go func() {
		defer wg.Done()
		bufPtr := relayBufPool.Get().(*[]byte)
		defer relayBufPool.Put(bufPtr)
		_, _ = io.CopyBuffer(c, up, *bufPtr)
		closeWriteOrDeadline(c)
	}()
	wg.Wait()
}

type closeWriter interface {
	CloseWrite() error
}

// closeWriteOrDeadline propagates TCP half-close on both *net.TCPConn and gVisor *gonet.TCPConn;
// for wrappers without CloseWrite (e.g. bufferedConn / FragmentConn), it sets a short deadline
// so the reverse relay goroutine cannot stall indefinitely.
func closeWriteOrDeadline(conn net.Conn) {
	if cw, ok := conn.(closeWriter); ok {
		_ = cw.CloseWrite()
		return
	}
	_ = conn.SetReadDeadline(time.Now().Add(2 * time.Second))
}

// applyHandshakeDeadline enforces the tighter of ctx.Deadline() and maxWait on conn,
// and immediately interrupts blocked reads/writes if ctx is cancelled.
func applyHandshakeDeadline(ctx context.Context, conn net.Conn, maxWait time.Duration) func() {
	deadline := time.Now().Add(maxWait)
	if dl, ok := ctx.Deadline(); ok && dl.Before(deadline) {
		deadline = dl
	}
	_ = conn.SetDeadline(deadline)
	var mu sync.Mutex
	finished := false
	stop := context.AfterFunc(ctx, func() {
		mu.Lock()
		defer mu.Unlock()
		if !finished {
			_ = conn.SetDeadline(time.Now())
		}
	})
	return func() {
		stop()
		mu.Lock()
		finished = true
		_ = conn.SetDeadline(time.Time{})
		mu.Unlock()
	}
}

// DialViaSocks5 establishes a TCP connection to target through an upstream SOCKS5 proxy.
func DialViaSocks5(ctx context.Context, proxyAddr, targetAddr string) (net.Conn, error) {
	d := &net.Dialer{Timeout: 10 * time.Second}
	conn, err := d.DialContext(ctx, "tcp", proxyAddr)
	if err != nil {
		return nil, err
	}
	clearDeadline := applyHandshakeDeadline(ctx, conn, 12*time.Second)
	ok := false
	defer func() {
		clearDeadline()
		if !ok {
			_ = conn.Close()
		}
	}()

	if _, err := conn.Write([]byte{0x05, 0x01, 0x00}); err != nil {
		_ = conn.Close()
		return nil, err
	}
	resp := make([]byte, 2)
	if _, err := io.ReadFull(conn, resp); err != nil || resp[0] != 0x05 || resp[1] != 0x00 {
		_ = conn.Close()
		return nil, fmt.Errorf("upstream socks5 greeting failed: %v", err)
	}

	host, portStr, err := net.SplitHostPort(targetAddr)
	if err != nil {
		_ = conn.Close()
		return nil, err
	}
	portNum, err := strconv.Atoi(portStr)
	if err != nil || portNum < 1 || portNum > 65535 {
		_ = conn.Close()
		return nil, errors.New("invalid target port")
	}

	if len(host) == 0 || len(host) > 255 {
		_ = conn.Close()
		return nil, errors.New("invalid target host length")
	}
	req := make([]byte, 0, 7+len(host))
	if ip := net.ParseIP(host); ip != nil {
		if ip4 := ip.To4(); ip4 != nil {
			req = append(req, 0x05, 0x01, 0x00, 0x01)
			req = append(req, ip4...)
		} else {
			req = append(req, 0x05, 0x01, 0x00, 0x04)
			req = append(req, ip.To16()...)
		}
	} else {
		req = append(req, 0x05, 0x01, 0x00, 0x03, byte(len(host)))
		req = append(req, []byte(host)...)
	}
	req = append(req, byte(portNum>>8), byte(portNum&0xff))
	if _, err := conn.Write(req); err != nil {
		_ = conn.Close()
		return nil, err
	}

	replyHdr := make([]byte, 4)
	if _, err := io.ReadFull(conn, replyHdr); err != nil {
		_ = conn.Close()
		return nil, err
	}
	if replyHdr[1] != 0x00 {
		_ = conn.Close()
		return nil, fmt.Errorf("upstream socks5 connect rejected with code 0x%02x", replyHdr[1])
	}
	var discardLen int
	switch replyHdr[3] {
	case 0x01:
		discardLen = 4 + 2
	case 0x03:
		lb := make([]byte, 1)
		if _, err := io.ReadFull(conn, lb); err != nil {
			_ = conn.Close()
			return nil, err
		}
		discardLen = int(lb[0]) + 2
	case 0x04:
		discardLen = 16 + 2
	}
	if discardLen > 0 {
		if _, err := io.ReadFull(conn, make([]byte, discardLen)); err != nil {
			_ = conn.Close()
			return nil, err
		}
	}

	ok = true
	return conn, nil
}

// DialViaHTTPConnect establishes a TCP tunnel through an upstream HTTP CONNECT proxy (e.g. Opera VPN).
func DialViaHTTPConnect(ctx context.Context, proxyAddr, targetAddr string) (net.Conn, error) {
	for i := 0; i < len(targetAddr); i++ {
		c := targetAddr[i]
		if c <= 0x20 || c == 0x7f {
			return nil, fmt.Errorf("upstream http connect: invalid control/whitespace char in target")
		}
	}
	d := &net.Dialer{Timeout: 10 * time.Second}
	conn, err := d.DialContext(ctx, "tcp", proxyAddr)
	if err != nil {
		return nil, err
	}
	clearDeadline := applyHandshakeDeadline(ctx, conn, 12*time.Second)
	ok := false
	defer func() {
		clearDeadline()
		if !ok {
			_ = conn.Close()
		}
	}()

	req := fmt.Sprintf("CONNECT %s HTTP/1.1\r\nHost: %s\r\nProxy-Connection: Keep-Alive\r\n\r\n", targetAddr, targetAddr)
	if _, err := conn.Write([]byte(req)); err != nil {
		_ = conn.Close()
		return nil, err
	}

	br := bufio.NewReader(conn)
	statusLine, err := br.ReadString('\n')
	if err != nil {
		_ = conn.Close()
		return nil, fmt.Errorf("upstream http connect read failed: %w", err)
	}
	if !strings.Contains(statusLine, " 200 ") && !strings.HasSuffix(strings.TrimSpace(statusLine), " 200") {
		_ = conn.Close()
		return nil, fmt.Errorf("upstream http connect rejected: %s", strings.TrimSpace(statusLine))
	}
	for {
		line, err := br.ReadString('\n')
		if err != nil {
			_ = conn.Close()
			return nil, err
		}
		if line == "\r\n" || line == "\n" {
			break
		}
	}
	ok = true
	if br.Buffered() > 0 {
		return &bufferedConn{Conn: conn, br: br}, nil
	}
	return conn, nil
}

type bufferedConn struct {
	net.Conn
	br *bufio.Reader
}

func (b *bufferedConn) Read(p []byte) (int, error) {
	return b.br.Read(p)
}

func (b *bufferedConn) CloseWrite() error {
	if cw, ok := b.Conn.(closeWriter); ok {
		return cw.CloseWrite()
	}
	return nil
}

// DialViaUpstream dials targetAddr through either an HTTP CONNECT proxy ("http://host:port")
// or a SOCKS5 proxy ("socks5://host:port" or bare "host:port").
func DialViaUpstream(ctx context.Context, proxyAddr, targetAddr string) (net.Conn, error) {
	trimmed := strings.TrimSpace(proxyAddr)
	if strings.HasPrefix(trimmed, "http://") {
		return DialViaHTTPConnect(ctx, strings.TrimPrefix(trimmed, "http://"), targetAddr)
	}
	if strings.HasPrefix(trimmed, "socks5h://") {
		return DialViaSocks5(ctx, strings.TrimPrefix(trimmed, "socks5h://"), targetAddr)
	}
	if strings.HasPrefix(trimmed, "socks5://") {
		return DialViaSocks5(ctx, strings.TrimPrefix(trimmed, "socks5://"), targetAddr)
	}
	return DialViaSocks5(ctx, trimmed, targetAddr)
}

// isPublicDNSIP reports whether host is a well-known public DNS resolver IP literal.
// SniffRawIP must not rewrite IP-literal DoH/DoT dials (e.g. 1.1.1.1:443 with SNI cloudflare-dns.com)
// back into hostnames, which would force recursive DNS lookups inside the MASQUE gVisor netstack.
func isPublicDNSIP(host string) bool {
	switch strings.Trim(strings.TrimSpace(host), "[]") {
	case "1.1.1.1", "1.0.0.1", "8.8.8.8", "8.8.4.4", "9.9.9.9", "149.112.112.112",
		"2606:4700:4700::1111", "2606:4700:4700::1001",
		"2001:4860:4860::8888", "2001:4860:4860::8844":
		return true
	default:
		return false
	}
}
