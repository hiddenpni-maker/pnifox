package tun

import (
	"context"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"net"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	"golang.zx2c4.com/wireguard/tun"
	"gvisor.dev/gvisor/pkg/buffer"
	"gvisor.dev/gvisor/pkg/tcpip"
	"gvisor.dev/gvisor/pkg/tcpip/adapters/gonet"
	"gvisor.dev/gvisor/pkg/tcpip/header"
	"gvisor.dev/gvisor/pkg/tcpip/link/channel"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv4"
	"gvisor.dev/gvisor/pkg/tcpip/network/ipv6"
	"gvisor.dev/gvisor/pkg/tcpip/stack"
	"gvisor.dev/gvisor/pkg/tcpip/transport/icmp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/tcp"
	"gvisor.dev/gvisor/pkg/tcpip/transport/udp"
	"gvisor.dev/gvisor/pkg/waiter"

	"ir.pnifox/pnifox-core/internal/socks"
)

const (
	DefaultName   = "pnifox-tun0"
	DefaultMTU    = 1400
	DefaultTunIP  = "198.18.0.1"
	DefaultTunGW  = "198.18.0.2"
	DefaultPrefix = 16
	nicID         = tcpip.NICID(1)
)

// Config configures the native Go Layer-3 TUN engine backed by gVisor netstack.
type Config struct {
	Name       string
	MTU        int
	DialTCP    func(ctx context.Context, network, addr string) (net.Conn, error)
	DialUDP    func(ctx context.Context, addr string) (net.Conn, error)
	SniffHost  bool
	Logf       func(format string, args ...any)
	SkipRoutes bool // For unit tests or externally managed routes (e.g. Android VpnService)
}

// Engine owns the virtual TUN device, gVisor netstack, and OS routing state.
type Engine struct {
	dev      tun.Device
	stack    *stack.Stack
	linkEP   *channel.Endpoint
	route    *RouteGuard
	cancel   context.CancelFunc
	closeMu  sync.Mutex
	closed   bool
	tcpCount atomic.Int64
	udpCount atomic.Int64
}

var relayBufPool = sync.Pool{
	New: func() any {
		b := make([]byte, 128*1024)
		return &b
	},
}

// Start creates a system TUN interface (Wintun on Windows, /dev/net/tun on Linux),
// configures split-default routes with automatic Cloudflare MASQUE loop bypass,
// and forwards all OS TCP/UDP flows through cfg.DialTCP and cfg.DialUDP.
func Start(ctx context.Context, cfg Config) (*Engine, error) {
	name := strings.TrimSpace(cfg.Name)
	if name == "" {
		name = DefaultName
	}
	mtu := cfg.MTU
	if mtu <= 0 {
		mtu = DefaultMTU
	}
	cfg.Name = name
	cfg.MTU = mtu

	dev, err := tun.CreateTUN(name, mtu)
	if err != nil {
		return nil, wrapCreateTUNError(err)
	}
	realName, nErr := dev.Name()
	if nErr == nil && realName != "" {
		cfg.Name = realName
	}

	eng, err := StartWithDevice(ctx, dev, cfg)
	if err != nil {
		_ = dev.Close()
		return nil, err
	}
	return eng, nil
}

// StartWithDevice attaches the gVisor netstack TCP/UDP forwarder to an existing tun.Device.
func StartWithDevice(ctx context.Context, dev tun.Device, cfg Config) (*Engine, error) {
	if dev == nil {
		return nil, errors.New("tun: nil device")
	}
	if cfg.DialTCP == nil {
		return nil, errors.New("tun: DialTCP callback is required")
	}
	logf := cfg.Logf
	if logf == nil {
		logf = func(string, ...any) {}
	}
	mtu := cfg.MTU
	if mtu <= 0 {
		mtu = DefaultMTU
	}

	s := stack.New(stack.Options{
		NetworkProtocols: []stack.NetworkProtocolFactory{
			ipv4.NewProtocol,
			ipv6.NewProtocol,
		},
		TransportProtocols: []stack.TransportProtocolFactory{
			tcp.NewProtocol,
			udp.NewProtocol,
			icmp.NewProtocol4,
			icmp.NewProtocol6,
		},
	})

	linkEP := channel.New(512, uint32(mtu), "")
	if tcErr := s.CreateNIC(nicID, linkEP); tcErr != nil {
		s.Close()
		return nil, fmt.Errorf("tun: create gvisor NIC: %v", tcErr)
	}

	// Enable promiscuous mode + spoofing so gVisor accepts packets destined for any internet IP.
	if tcErr := s.SetPromiscuousMode(nicID, true); tcErr != nil {
		s.Close()
		return nil, fmt.Errorf("tun: set promiscuous mode: %v", tcErr)
	}
	if tcErr := s.SetSpoofing(nicID, true); tcErr != nil {
		s.Close()
		return nil, fmt.Errorf("tun: set spoofing: %v", tcErr)
	}

	// Route all IPv4 and IPv6 traffic in netstack back out of our single virtual NIC.
	s.SetRouteTable([]tcpip.Route{
		{Destination: header.IPv4EmptySubnet, NIC: nicID},
		{Destination: header.IPv6EmptySubnet, NIC: nicID},
	})

	// Enable SACK for higher throughput over high-RTT links.
	sackOpt := tcpip.TCPSACKEnabled(true)
	_ = s.SetTransportProtocolOption(tcp.ProtocolNumber, &sackOpt)

	runCtx, cancel := context.WithCancel(ctx)
	eng := &Engine{
		dev:    dev,
		stack:  s,
		linkEP: linkEP,
		cancel: cancel,
	}

	// TCP Forwarder: accept OS TCP flows, optionally sniff TLS SNI / HTTP Host, dial via SmartRouter.
	tcpFwd := tcp.NewForwarder(s, 0, 2048, func(r *tcp.ForwarderRequest) {
		id := r.ID()
		var wq waiter.Queue
		ep, tcErr := r.CreateEndpoint(&wq)
		if tcErr != nil {
			r.Complete(true)
			return
		}
		r.Complete(false)
		eng.tcpCount.Add(1)
		conn := gonet.NewTCPConn(&wq, ep)
		dstIP := id.LocalAddress.String()
		dstPort := id.LocalPort
		go handleTCPFlow(runCtx, conn, dstIP, dstPort, cfg.SniffHost, cfg.DialTCP)
	})
	s.SetTransportProtocolHandler(tcp.ProtocolNumber, tcpFwd.HandlePacket)

	// UDP Forwarder: accept OS UDP flows (DNS, Telegram/Discord voice, games) and relay via DialUDP.
	udpFwd := udp.NewForwarder(s, func(r *udp.ForwarderRequest) {
		if cfg.DialUDP == nil {
			return
		}
		dstIP := r.ID().LocalAddress.String()
		dstPort := r.ID().LocalPort
		// Drop loopback, unspecified, own TUN subnet, and broadcast/multicast noise inside TUN.
		if ip := net.ParseIP(dstIP); ip == nil || ip.IsLoopback() || ip.IsUnspecified() || ip.IsMulticast() || ip.Equal(net.IPv4bcast) || strings.HasPrefix(dstIP, "198.18.") || strings.HasPrefix(dstIP, "198.19.") {
			return
		}
		var wq waiter.Queue
		ep, tcErr := r.CreateEndpoint(&wq)
		if tcErr != nil {
			return
		}
		eng.udpCount.Add(1)
		conn := gonet.NewUDPConn(&wq, ep)
		go handleUDPFlow(runCtx, conn, net.JoinHostPort(dstIP, strconv.Itoa(int(dstPort))), cfg.DialUDP)
	})
	s.SetTransportProtocolHandler(udp.ProtocolNumber, udpFwd.HandlePacket)

	// Configure OS IP address, DNS, Cloudflare bypass routes, and split-default TUN routes.
	if !cfg.SkipRoutes {
		rg, rErr := setupOSRoutes(cfg.Name, mtu, logf)
		if rErr != nil {
			cancel()
			s.Close()
			return nil, rErr
		}
		eng.route = rg
	}

	// Start bidirectional packet pumps between OS TUN device and gVisor channel endpoint.
	go eng.tunToStackLoop(runCtx, mtu)
	go eng.stackToTunLoop(runCtx, mtu)

	logf("[+] native Go TUN engine ACTIVE on %s (ip=%s/%d, mtu=%d, tcp+udp)", cfg.Name, DefaultTunIP, DefaultPrefix, mtu)
	return eng, nil
}

// DirectControl returns a net.Dialer.Control callback that binds direct outbound sockets
// to the physical OS network interface so LaneDirectIR never loops back into TUN.
func (e *Engine) DirectControl() func(network, address string, c syscall.RawConn) error {
	if e == nil || e.route == nil {
		return nil
	}
	return e.route.DirectControl()
}

// Stats returns cumulative TCP and UDP flow counts handled by the TUN engine.
func (e *Engine) Stats() (tcpFlows, udpFlows int64) {
	if e == nil {
		return 0, 0
	}
	return e.tcpCount.Load(), e.udpCount.Load()
}

// Close restores OS routes, stops the netstack, and closes the virtual TUN adapter.
func (e *Engine) Close() error {
	if e == nil {
		return nil
	}
	e.closeMu.Lock()
	if e.closed {
		e.closeMu.Unlock()
		return nil
	}
	e.closed = true
	e.closeMu.Unlock()

	if e.cancel != nil {
		e.cancel()
	}
	if e.route != nil {
		e.route.Restore()
	}
	if e.linkEP != nil {
		e.linkEP.Close()
	}
	if e.stack != nil {
		e.stack.Close()
	}
	if e.dev != nil {
		return e.dev.Close()
	}
	return nil
}

func (e *Engine) tunToStackLoop(ctx context.Context, mtu int) {
	const offset = 16
	bufs := [][]byte{make([]byte, offset+mtu+128)}
	sizes := make([]int, 1)
	for {
		select {
		case <-ctx.Done():
			return
		default:
		}
		n, err := e.dev.Read(bufs, sizes, offset)
		if err != nil {
			return
		}
		if n <= 0 || sizes[0] <= 0 {
			continue
		}
		raw := bufs[0][offset : offset+sizes[0]]
		var proto tcpip.NetworkProtocolNumber
		switch raw[0] >> 4 {
		case 4:
			proto = ipv4.ProtocolNumber
		case 6:
			proto = ipv6.ProtocolNumber
		default:
			continue
		}
		pktCopy := make([]byte, len(raw))
		copy(pktCopy, raw)
		pb := stack.NewPacketBuffer(stack.PacketBufferOptions{
			Payload: buffer.MakeWithData(pktCopy),
		})
		e.linkEP.InjectInbound(proto, pb)
		pb.DecRef()
	}
}

func (e *Engine) stackToTunLoop(ctx context.Context, mtu int) {
	const offset = 16
	writeBuf := make([]byte, offset+mtu+128)
	bufs := [][]byte{nil}
	for {
		pkt := e.linkEP.ReadContext(ctx)
		if pkt == nil {
			return
		}
		view := pkt.ToView()
		raw := view.AsSlice()
		if len(raw) > 0 && offset+len(raw) <= len(writeBuf) {
			copy(writeBuf[offset:], raw)
			bufs[0] = writeBuf[:offset+len(raw)]
			_, _ = e.dev.Write(bufs, offset)
		}
		view.Release()
		pkt.DecRef()
	}
}

func handleTCPFlow(
	ctx context.Context,
	clientConn net.Conn,
	dstIP string,
	dstPort uint16,
	sniffHost bool,
	dialTCP func(ctx context.Context, network, addr string) (net.Conn, error),
) {
	defer clientConn.Close()
	if ip := net.ParseIP(dstIP); ip == nil || ip.IsLoopback() || ip.IsUnspecified() || ip.IsMulticast() || strings.HasPrefix(dstIP, "198.18.") || strings.HasPrefix(dstIP, "198.19.") {
		return
	}
	target := net.JoinHostPort(dstIP, strconv.Itoa(int(dstPort)))

	var initialPayload []byte
	if sniffHost && (dstPort == 443 || dstPort == 80 || dstPort == 8443 || dstPort == 8080) {
		_ = clientConn.SetReadDeadline(time.Now().Add(2 * time.Second))
		peekBuf := make([]byte, 8192)
		n, readErr := clientConn.Read(peekBuf)
		_ = clientConn.SetReadDeadline(time.Time{})
		if n > 0 {
			if peekBuf[0] == 0x16 && n >= 5 {
				recTotal := 5 + int(binary.BigEndian.Uint16(peekBuf[3:5]))
				if recTotal > n && recTotal <= len(peekBuf) {
					_ = clientConn.SetReadDeadline(time.Now().Add(400 * time.Millisecond))
					extra, _ := io.ReadFull(clientConn, peekBuf[n:recTotal])
					_ = clientConn.SetReadDeadline(time.Time{})
					n += extra
				}
			}
			initialPayload = peekBuf[:n]
			if host := socks.ExtractHostFromPayload(initialPayload); host != "" {
				target = net.JoinHostPort(host, strconv.Itoa(int(dstPort)))
			}
		} else if readErr != nil {
			return
		}
	}

	dialCtx, cancel := context.WithTimeout(ctx, 15*time.Second)
	upstream, err := dialTCP(dialCtx, "tcp", target)
	cancel()
	if err != nil {
		return
	}
	defer upstream.Close()

	if len(initialPayload) > 0 {
		if _, err := upstream.Write(initialPayload); err != nil {
			return
		}
	}

	done := make(chan struct{}, 2)
	copyPipe := func(dst, src net.Conn) {
		bufPtr := relayBufPool.Get().(*[]byte)
		defer relayBufPool.Put(bufPtr)
		_, _ = io.CopyBuffer(dst, src, *bufPtr)
		if cw, ok := dst.(interface{ CloseWrite() error }); ok {
			_ = cw.CloseWrite()
		}
		done <- struct{}{}
	}
	go copyPipe(upstream, clientConn)
	go copyPipe(clientConn, upstream)
	select {
	case <-done:
		// One direction finished (half-close); allow up to 5s for the reverse direction to drain cleanly.
		grace := time.NewTimer(5 * time.Second)
		defer grace.Stop()
		select {
		case <-done:
		case <-grace.C:
		case <-ctx.Done():
		}
	case <-ctx.Done():
	}
}

func handleUDPFlow(
	ctx context.Context,
	clientConn net.Conn,
	dstAddr string,
	dialUDP func(ctx context.Context, addr string) (net.Conn, error),
) {
	defer clientConn.Close()

	dialCtx, cancel := context.WithTimeout(ctx, 10*time.Second)
	upstream, err := dialUDP(dialCtx, dstAddr)
	cancel()
	if err != nil {
		return
	}
	defer upstream.Close()

	idleTimeout := 45 * time.Second
	if strings.HasSuffix(dstAddr, ":53") {
		idleTimeout = 8 * time.Second
	}

	done := make(chan struct{}, 2)
	relayUDP := func(dst, src net.Conn) {
		buf := make([]byte, 65535)
		for {
			_ = src.SetReadDeadline(time.Now().Add(idleTimeout))
			n, rErr := src.Read(buf)
			if n > 0 {
				_ = dst.SetWriteDeadline(time.Now().Add(10 * time.Second))
				if _, wErr := dst.Write(buf[:n]); wErr != nil {
					break
				}
			}
			if rErr != nil {
				break
			}
		}
		done <- struct{}{}
	}
	go relayUDP(upstream, clientConn)
	go relayUDP(clientConn, upstream)
	select {
	case <-done:
	case <-ctx.Done():
	}
}
