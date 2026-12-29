package socks

import (
	"context"
	"encoding/binary"
	"fmt"
	"io"
	"net"
	"strconv"
	"sync"
	"sync/atomic"
	"time"
)

const (
	udpMaxDatagramSize = 65507
	udpIdleTimeout     = 60 * time.Second
	udpMaxSessions     = 256
)

type udpSession struct {
	target     string
	up         net.Conn
	lastActive atomic.Int64
}

// handleUDPAssociate implements RFC 1928 SOCKS5 UDP ASSOCIATE (CMD = 0x03).
// It binds a local UDP relay socket matched to the TCP control connection's interface,
// forwards client UDP datagrams through s.DialUDP (e.g. native MASQUE gVisor netstack),
// and tears down all upstream UDP sessions as soon as the TCP control connection closes.
func (s *Server) handleUDPAssociate(ctx context.Context, tcpConn net.Conn) {
	bindIP := net.IPv4(127, 0, 0, 1)
	if ta, ok := tcpConn.LocalAddr().(*net.TCPAddr); ok && ta.IP != nil && !ta.IP.IsUnspecified() {
		bindIP = ta.IP
	}

	udpConn, err := net.ListenUDP("udp", &net.UDPAddr{IP: bindIP, Port: 0})
	if err != nil {
		_, _ = tcpConn.Write([]byte{0x05, 0x01, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}
	defer udpConn.Close()
	_ = udpConn.SetReadBuffer(2 * 1024 * 1024)
	_ = udpConn.SetWriteBuffer(2 * 1024 * 1024)

	relayAddr := udpConn.LocalAddr().(*net.UDPAddr)
	reply := buildSOCKS5AddrReply(0x00, relayAddr.IP, relayAddr.Port)
	if _, err := tcpConn.Write(reply); err != nil {
		return
	}
	_ = tcpConn.SetDeadline(time.Time{})

	assocCtx, cancelAssoc := context.WithCancel(ctx)
	defer cancelAssoc()

	// Per RFC 1928 §7: UDP association terminates when the TCP control connection closes.
	go func() {
		defer cancelAssoc()
		_, _ = io.Copy(io.Discard, tcpConn)
	}()
	go func() {
		<-assocCtx.Done()
		_ = udpConn.Close()
	}()

	var expectedClientIP net.IP
	if ra, ok := tcpConn.RemoteAddr().(*net.TCPAddr); ok && ra.IP != nil {
		expectedClientIP = ra.IP
	}

	var (
		mu         sync.Mutex
		sessions   = make(map[string]*udpSession)
		clientAddr *net.UDPAddr
		udpLogLeft atomic.Int32
	)
	udpLogLeft.Store(12)
	logUDP := func(format string, args ...any) {
		if s.Logf != nil && udpLogLeft.Add(-1) >= 0 {
			s.Logf(format, args...)
		}
	}
	logUDP("[socks5/udp] UDP ASSOCIATE open (relay=%s)", relayAddr.String())

	closeAllSessions := func() {
		mu.Lock()
		for k, sess := range sessions {
			_ = sess.up.Close()
			delete(sessions, k)
		}
		mu.Unlock()
	}
	defer closeAllSessions()

	// Idle session reaper so WebRTC/ICE candidate probes never leak descriptors.
	go func() {
		ticker := time.NewTicker(15 * time.Second)
		defer ticker.Stop()
		for {
			select {
			case <-assocCtx.Done():
				return
			case <-ticker.C:
				cutoff := time.Now().Add(-udpIdleTimeout).UnixNano()
				mu.Lock()
				for k, sess := range sessions {
					if sess.lastActive.Load() < cutoff {
						_ = sess.up.Close()
						delete(sessions, k)
					}
				}
				mu.Unlock()
			}
		}
	}()

	getOrCreateSession := func(target string) (*udpSession, error) {
		mu.Lock()
		if sess, ok := sessions[target]; ok {
			sess.lastActive.Store(time.Now().UnixNano())
			mu.Unlock()
			return sess, nil
		}
		if len(sessions) >= udpMaxSessions {
			// Evict oldest idle session to stay strictly bounded.
			var oldestKey string
			var oldestTs int64 = 1<<63 - 1
			for k, s := range sessions {
				if ts := s.lastActive.Load(); ts < oldestTs {
					oldestTs = ts
					oldestKey = k
				}
			}
			if oldestKey != "" {
				_ = sessions[oldestKey].up.Close()
				delete(sessions, oldestKey)
			}
		}
		mu.Unlock()

		dialCtx, cancel := context.WithTimeout(assocCtx, 5*time.Second)
		up, err := s.DialUDP(dialCtx, target)
		cancel()
		if err != nil {
			logUDP("[socks5/udp] DialUDP %s failed: %v", target, err)
			return nil, err
		}
		logUDP("[socks5/udp] session opened -> %s", target)

		sess := &udpSession{target: target, up: up}
		sess.lastActive.Store(time.Now().UnixNano())

		mu.Lock()
		if assocCtx.Err() != nil {
			mu.Unlock()
			_ = up.Close()
			return nil, assocCtx.Err()
		}
		if existing, ok := sessions[target]; ok {
			mu.Unlock()
			_ = up.Close()
			existing.lastActive.Store(time.Now().UnixNano())
			return existing, nil
		}
		sessions[target] = sess
		mu.Unlock()

		// Spawn upstream -> client datagram pump for this destination.
		go func() {
			defer func() {
				_ = up.Close()
				mu.Lock()
				if cur, ok := sessions[target]; ok && cur == sess {
					delete(sessions, target)
				}
				mu.Unlock()
			}()

			buf := make([]byte, udpMaxDatagramSize)
			loggedRx := false
			for {
				_ = up.SetReadDeadline(time.Now().Add(udpIdleTimeout))
				n, rerr := up.Read(buf)
				if n > 0 {
					if !loggedRx {
						loggedRx = true
						logUDP("[socks5/udp] first rx from %s (%dB)", target, n)
					}
					sess.lastActive.Store(time.Now().UnixNano())
					mu.Lock()
					dstClient := clientAddr
					mu.Unlock()
					if dstClient != nil {
						pkt, perr := encodeSOCKS5UDPDatagram(target, buf[:n])
						if perr == nil {
							_, _ = udpConn.WriteToUDP(pkt, dstClient)
						}
					}
				}
				if rerr != nil {
					return
				}
			}
		}()

		return sess, nil
	}

	buf := make([]byte, udpMaxDatagramSize)
	for {
		n, srcAddr, err := udpConn.ReadFromUDP(buf)
		if err != nil {
			return
		}
		if expectedClientIP != nil && !expectedClientIP.IsUnspecified() && !expectedClientIP.Equal(srcAddr.IP) && !(expectedClientIP.IsLoopback() && srcAddr.IP.IsLoopback()) {
			continue
		}
		target, payload, ok := parseSOCKS5UDPDatagram(buf[:n])
		if !ok || len(payload) == 0 {
			continue
		}

		mu.Lock()
		clientAddr = srcAddr
		mu.Unlock()

		sess, err := getOrCreateSession(target)
		if err != nil {
			continue
		}
		sess.lastActive.Store(time.Now().UnixNano())
		if _, werr := sess.up.Write(payload); werr != nil {
			logUDP("[socks5/udp] write -> %s (%dB) failed: %v", target, len(payload), werr)
		}
	}
}

func buildSOCKS5AddrReply(rep byte, ip net.IP, port int) []byte {
	if ip4 := ip.To4(); ip4 != nil {
		out := make([]byte, 10)
		out[0] = 0x05
		out[1] = rep
		out[2] = 0x00
		out[3] = 0x01
		copy(out[4:8], ip4)
		binary.BigEndian.PutUint16(out[8:10], uint16(port))
		return out
	}
	ip16 := ip.To16()
	if ip16 == nil {
		ip16 = net.IPv6loopback
	}
	out := make([]byte, 22)
	out[0] = 0x05
	out[1] = rep
	out[2] = 0x00
	out[3] = 0x04
	copy(out[4:20], ip16)
	binary.BigEndian.PutUint16(out[20:22], uint16(port))
	return out
}

// parseSOCKS5UDPDatagram parses an RFC 1928 UDP request header:
// RSV(2) | FRAG(1) | ATYP(1) | DST.ADDR | DST.PORT(2) | DATA.
func parseSOCKS5UDPDatagram(pkt []byte) (target string, payload []byte, ok bool) {
	if len(pkt) < 7 {
		return "", nil, false
	}
	// Drop fragmented SOCKS5 UDP datagrams (FRAG != 0) per RFC 1928.
	if pkt[2] != 0x00 {
		return "", nil, false
	}
	switch pkt[3] {
	case 0x01: // IPv4
		if len(pkt) < 10 {
			return "", nil, false
		}
		host := net.IP(pkt[4:8]).String()
		port := binary.BigEndian.Uint16(pkt[8:10])
		return net.JoinHostPort(host, strconv.Itoa(int(port))), pkt[10:], true
	case 0x03: // Domain
		dlen := int(pkt[4])
		if len(pkt) < 5+dlen+2 {
			return "", nil, false
		}
		host := string(pkt[5 : 5+dlen])
		port := binary.BigEndian.Uint16(pkt[5+dlen : 5+dlen+2])
		return net.JoinHostPort(host, strconv.Itoa(int(port))), pkt[5+dlen+2:], true
	case 0x04: // IPv6
		if len(pkt) < 22 {
			return "", nil, false
		}
		host := net.IP(pkt[4:20]).String()
		port := binary.BigEndian.Uint16(pkt[20:22])
		return net.JoinHostPort(host, strconv.Itoa(int(port))), pkt[22:], true
	default:
		return "", nil, false
	}
}

func encodeSOCKS5UDPDatagram(target string, payload []byte) ([]byte, error) {
	host, portStr, err := net.SplitHostPort(target)
	if err != nil {
		return nil, err
	}
	portNum, err := strconv.Atoi(portStr)
	if err != nil || portNum < 0 || portNum > 65535 {
		return nil, fmt.Errorf("invalid udp port: %s", portStr)
	}
	if ip := net.ParseIP(host); ip != nil {
		if ip4 := ip.To4(); ip4 != nil {
			out := make([]byte, 10+len(payload))
			out[3] = 0x01
			copy(out[4:8], ip4)
			binary.BigEndian.PutUint16(out[8:10], uint16(portNum))
			copy(out[10:], payload)
			return out, nil
		}
		ip16 := ip.To16()
		out := make([]byte, 22+len(payload))
		out[3] = 0x04
		copy(out[4:20], ip16)
		binary.BigEndian.PutUint16(out[20:22], uint16(portNum))
		copy(out[22:], payload)
		return out, nil
	}
	if len(host) > 255 {
		return nil, fmt.Errorf("udp domain too long")
	}
	out := make([]byte, 7+len(host)+len(payload))
	out[3] = 0x03
	out[4] = byte(len(host))
	copy(out[5:5+len(host)], host)
	binary.BigEndian.PutUint16(out[5+len(host):7+len(host)], uint16(portNum))
	copy(out[7+len(host):], payload)
	return out, nil
}
