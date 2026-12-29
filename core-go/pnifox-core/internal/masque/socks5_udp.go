package masque

import (
	"context"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"strings"
	"sync"
	"time"
)

// socks5UDPConn implements net.PacketConn over an RFC 1928 SOCKS5 UDP ASSOCIATE relay.
// It is used for QUIC Connection Migration (--handshake-via): the initial QUIC handshake
// runs through the foreign SOCKS5 UDP proxy to anchor Cloudflare egress geo, and then
// quic-go migrates the live connection to a direct local STUN-wrapped UDP socket.
type socks5UDPConn struct {
	tcpCtrl   net.Conn
	udpConn   *net.UDPConn
	relayAddr *net.UDPAddr
	closeOnce sync.Once
}

func dialSOCKS5UDP(ctx context.Context, proxyAddr string) (*socks5UDPConn, error) {
	addr := strings.TrimSpace(proxyAddr)
	addr = strings.TrimPrefix(addr, "socks5://")
	addr = strings.TrimPrefix(addr, "socks5h://")
	if addr == "" {
		return nil, errors.New("masque/migration: empty handshake-via proxy address")
	}

	dialer := &net.Dialer{Timeout: 8 * time.Second}
	tcpConn, err := dialer.DialContext(ctx, "tcp", addr)
	if err != nil {
		return nil, fmt.Errorf("masque/migration: dial socks5 %s: %w", addr, err)
	}
	dl := time.Now().Add(8 * time.Second)
	if ctxDl, ok := ctx.Deadline(); ok && ctxDl.Before(dl) {
		dl = ctxDl
	}
	_ = tcpConn.SetDeadline(dl)
	stopCancel := context.AfterFunc(ctx, func() { _ = tcpConn.Close() })
	defer stopCancel()

	// 1. Greeting: VER=5, NMETHODS=1, METHOD=0x00 (no auth)
	if _, err := tcpConn.Write([]byte{0x05, 0x01, 0x00}); err != nil {
		_ = tcpConn.Close()
		return nil, err
	}
	var greetResp [2]byte
	if _, err := io.ReadFull(tcpConn, greetResp[:]); err != nil {
		_ = tcpConn.Close()
		return nil, err
	}
	if greetResp[0] != 0x05 || greetResp[1] != 0x00 {
		_ = tcpConn.Close()
		return nil, fmt.Errorf("masque/migration: socks5 auth rejected (%x %x)", greetResp[0], greetResp[1])
	}

	// 2. UDP ASSOCIATE request: VER=5, CMD=3 (UDP ASSOCIATE), RSV=0, ATYP=1 (IPv4), 0.0.0.0:0
	req := []byte{0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0}
	if _, err := tcpConn.Write(req); err != nil {
		_ = tcpConn.Close()
		return nil, err
	}
	var hdr [4]byte
	if _, err := io.ReadFull(tcpConn, hdr[:]); err != nil {
		_ = tcpConn.Close()
		return nil, err
	}
	if hdr[0] != 0x05 || hdr[1] != 0x00 {
		_ = tcpConn.Close()
		return nil, fmt.Errorf("masque/migration: socks5 UDP ASSOCIATE failed (rep=0x%02x)", hdr[1])
	}

	var relayIP net.IP
	switch hdr[3] {
	case 0x01: // IPv4
		var b [4]byte
		if _, err := io.ReadFull(tcpConn, b[:]); err != nil {
			_ = tcpConn.Close()
			return nil, err
		}
		relayIP = net.IP(b[:])
	case 0x04: // IPv6
		var b [16]byte
		if _, err := io.ReadFull(tcpConn, b[:]); err != nil {
			_ = tcpConn.Close()
			return nil, err
		}
		relayIP = net.IP(b[:])
	case 0x03: // Domain
		var lb [1]byte
		if _, err := io.ReadFull(tcpConn, lb[:]); err != nil {
			_ = tcpConn.Close()
			return nil, err
		}
		dom := make([]byte, lb[0])
		if _, err := io.ReadFull(tcpConn, dom); err != nil {
			_ = tcpConn.Close()
			return nil, err
		}
		resCtx, resCancel := context.WithTimeout(ctx, 4*time.Second)
		ipAddrs, rerr := net.DefaultResolver.LookupIPAddr(resCtx, string(dom))
		resCancel()
		if rerr != nil || len(ipAddrs) == 0 {
			_ = tcpConn.Close()
			return nil, fmt.Errorf("masque/migration: resolve relay host %q failed", string(dom))
		}
		relayIP = ipAddrs[0].IP
	default:
		_ = tcpConn.Close()
		return nil, fmt.Errorf("masque/migration: unsupported socks5 ATYP 0x%02x", hdr[3])
	}

	var portBuf [2]byte
	if _, err := io.ReadFull(tcpConn, portBuf[:]); err != nil {
		_ = tcpConn.Close()
		return nil, err
	}
	relayPort := int(binary.BigEndian.Uint16(portBuf[:]))
	if relayPort == 0 {
		_ = tcpConn.Close()
		return nil, fmt.Errorf("masque/migration: socks5 udp associate returned invalid port 0")
	}

	// If proxy returned 0.0.0.0 as BND.ADDR, substitute the proxy TCP peer IP.
	if relayIP.IsUnspecified() {
		if ta, ok := tcpConn.RemoteAddr().(*net.TCPAddr); ok && ta.IP != nil {
			relayIP = ta.IP
		}
	}
	_ = tcpConn.SetDeadline(time.Time{})

	udpNet := "udp4"
	if relayIP.To4() == nil {
		udpNet = "udp6"
	}
	udpConn, err := net.ListenUDP(udpNet, nil)
	if err != nil {
		_ = tcpConn.Close()
		return nil, err
	}

	cObj := &socks5UDPConn{
		tcpCtrl:   tcpConn,
		udpConn:   udpConn,
		relayAddr: &net.UDPAddr{IP: relayIP, Port: relayPort},
	}
	// RFC 1928 §7: UDP association terminates when TCP control connection closes.
	go func() {
		var drain [16]byte
		for {
			if _, err := tcpConn.Read(drain[:]); err != nil {
				_ = cObj.Close()
				return
			}
		}
	}()
	return cObj, nil
}

func (c *socks5UDPConn) ReadFrom(p []byte) (int, net.Addr, error) {
	buf := make([]byte, len(p)+64)
	for {
		n, fromAddr, err := c.udpConn.ReadFromUDP(buf)
		if err != nil {
			return 0, nil, err
		}
		if c.relayAddr != nil && c.relayAddr.IP != nil && !c.relayAddr.IP.Equal(fromAddr.IP) {
			continue
		}
		if c.relayAddr != nil && c.relayAddr.Port > 0 && c.relayAddr.Port != fromAddr.Port {
			continue
		}
		src, payload, ok := unwrapSOCKS5UDPPacket(buf[:n])
		if !ok {
			continue
		}
		copied := copy(p, payload)
		return copied, src, nil
	}
}

func (c *socks5UDPConn) WriteTo(p []byte, addr net.Addr) (int, error) {
	ua, ok := addr.(*net.UDPAddr)
	if !ok {
		var err error
		ua, err = net.ResolveUDPAddr("udp", addr.String())
		if err != nil {
			return 0, err
		}
	}
	wrapped, err := wrapSOCKS5UDPPacket(ua, p)
	if err != nil {
		return 0, err
	}
	if _, err := c.udpConn.WriteToUDP(wrapped, c.relayAddr); err != nil {
		return 0, err
	}
	return len(p), nil
}

func (c *socks5UDPConn) Close() error {
	c.closeOnce.Do(func() {
		if c.udpConn != nil {
			_ = c.udpConn.Close()
		}
		if c.tcpCtrl != nil {
			_ = c.tcpCtrl.Close()
		}
	})
	return nil
}

func (c *socks5UDPConn) LocalAddr() net.Addr                { return c.udpConn.LocalAddr() }
func (c *socks5UDPConn) SetDeadline(t time.Time) error      { return c.udpConn.SetDeadline(t) }
func (c *socks5UDPConn) SetReadDeadline(t time.Time) error  { return c.udpConn.SetReadDeadline(t) }
func (c *socks5UDPConn) SetWriteDeadline(t time.Time) error { return c.udpConn.SetWriteDeadline(t) }

func wrapSOCKS5UDPPacket(dst *net.UDPAddr, payload []byte) ([]byte, error) {
	if dst == nil || dst.IP == nil {
		return nil, errors.New("nil udp destination")
	}
	if ip4 := dst.IP.To4(); ip4 != nil {
		out := make([]byte, 10+len(payload))
		out[3] = 0x01
		copy(out[4:8], ip4)
		binary.BigEndian.PutUint16(out[8:10], uint16(dst.Port))
		copy(out[10:], payload)
		return out, nil
	}
	ip16 := dst.IP.To16()
	out := make([]byte, 22+len(payload))
	out[3] = 0x04
	copy(out[4:20], ip16)
	binary.BigEndian.PutUint16(out[20:22], uint16(dst.Port))
	copy(out[22:], payload)
	return out, nil
}

func unwrapSOCKS5UDPPacket(pkt []byte) (*net.UDPAddr, []byte, bool) {
	if len(pkt) < 7 || pkt[0] != 0x00 || pkt[1] != 0x00 || pkt[2] != 0x00 { // RSV=0x0000, FRAG=0
		return nil, nil, false
	}
	switch pkt[3] {
	case 0x01:
		if len(pkt) < 10 {
			return nil, nil, false
		}
		ip := make(net.IP, 4)
		copy(ip, pkt[4:8])
		port := int(binary.BigEndian.Uint16(pkt[8:10]))
		return &net.UDPAddr{IP: ip, Port: port}, pkt[10:], true
	case 0x03:
		dlen := int(pkt[4])
		hdrLen := 5 + dlen + 2
		if len(pkt) < hdrLen {
			return nil, nil, false
		}
		host := string(pkt[5 : 5+dlen])
		port := int(binary.BigEndian.Uint16(pkt[5+dlen : hdrLen]))
		ip := net.ParseIP(host)
		if ip == nil {
			return nil, nil, false
		}
		return &net.UDPAddr{IP: ip, Port: port}, pkt[hdrLen:], true
	case 0x04:
		if len(pkt) < 22 {
			return nil, nil, false
		}
		ip := make(net.IP, 16)
		copy(ip, pkt[4:20])
		port := int(binary.BigEndian.Uint16(pkt[20:22]))
		return &net.UDPAddr{IP: ip, Port: port}, pkt[22:], true
	default:
		return nil, nil, false
	}
}
