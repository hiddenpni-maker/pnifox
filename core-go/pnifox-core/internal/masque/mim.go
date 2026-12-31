package masque

import (
	"context"
	"errors"
	"fmt"
	"net"
	"strings"
	"time"

	"ir.pnifox/pnifox-core/internal/antidpi"
	"ir.pnifox/pnifox-core/internal/identity"
)

const (
	// DefaultMiMMTU leaves clean encapsulation headroom inside inner 1200-byte QUIC datagrams
	// carried over the outer 1280-byte MASQUE tunnel (avoids IP fragmentation & TCP-over-TCP).
	DefaultMiMMTU = 1120
)

// connectedPacketConn adapts a connected UDP net.Conn (e.g. from gVisor netstack DialContext("udp", ...))
// to a net.PacketConn so quic-go can run an inner MASQUE HTTP/3 tunnel through an outer MASQUE tunnel.
type connectedPacketConn struct {
	conn   net.Conn
	remote net.Addr
}

func (c *connectedPacketConn) ReadFrom(p []byte) (int, net.Addr, error) {
	n, err := c.conn.Read(p)
	return n, c.remote, err
}

func (c *connectedPacketConn) WriteTo(p []byte, _ net.Addr) (int, error) {
	return c.conn.Write(p)
}

func (c *connectedPacketConn) Close() error                       { return c.conn.Close() }
func (c *connectedPacketConn) LocalAddr() net.Addr                { return c.conn.LocalAddr() }
func (c *connectedPacketConn) SetDeadline(t time.Time) error      { return c.conn.SetDeadline(t) }
func (c *connectedPacketConn) SetReadDeadline(t time.Time) error  { return c.conn.SetReadDeadline(t) }
func (c *connectedPacketConn) SetWriteDeadline(t time.Time) error { return c.conn.SetWriteDeadline(t) }

// DefaultMiMIdentityPath derives a separate inner identity file path from the outer identity path
// so the inner MASQUE-in-MASQUE hop has its own independent Cloudflare device/keypair.
func DefaultMiMIdentityPath(outerIdentityPath string) string {
	p := strings.TrimSpace(outerIdentityPath)
	if p == "" {
		return "pnifox-identity-mim.json"
	}
	if strings.HasSuffix(strings.ToLower(p), ".json") {
		return p[:len(p)-5] + "-mim.json"
	}
	return p + "-mim.json"
}

// DefaultMiMConfig builds a native MASQUE HTTP/3 configuration that dials UDP/QUIC through outer.DialContext.
func DefaultMiMConfig(innerID *identity.Identity, outer *ManagedTunnel, endpoint, sni string, logf func(string, ...any)) Config {
	if strings.TrimSpace(sni) == "" {
		sni = identity.DefaultMasqueSNI
	}
	if strings.TrimSpace(endpoint) == "" {
		endpoint = "162.159.198.2:443"
	}
	var pktFn func(ctx context.Context, remoteAddr *net.UDPAddr) (net.PacketConn, error)
	if outer != nil {
		pktFn = func(ctx context.Context, remoteAddr *net.UDPAddr) (net.PacketConn, error) {
			uConn, err := outer.DialContext(ctx, "udp", remoteAddr.String())
			if err != nil {
				return nil, err
			}
			return &connectedPacketConn{conn: uConn, remote: remoteAddr}, nil
		}
	} else {
		pktFn = func(_ context.Context, _ *net.UDPAddr) (net.PacketConn, error) {
			return nil, errors.New("masque/mim: nil outer tunnel")
		}
	}
	return Config{
		Identity:         innerID,
		Endpoint:         endpoint,
		SNI:              sni,
		Transport:        "h3",
		MTU:              DefaultMiMMTU,
		DNSServers:       []string{"1.1.1.1", "1.0.0.1"},
		STUNPreamble:     antidpi.STUNPreambleConfig{Enabled: false},
		FragConfig:       antidpi.FragmentConfig{Enabled: false},
		ConnectTimeout:   12 * time.Second,
		CustomPacketConn: pktFn,
		Logf:             logf,
	}
}

// ConnectMiM enrolls (or loads) an independent inner Cloudflare MASQUE identity through the outer
// MASQUE tunnel and establishes a self-healing inner MASQUE HTTP/3 tunnel for clean foreign-IP egress.
func ConnectMiM(ctx context.Context, outer *ManagedTunnel, innerIdentityPath, zeroTrustJWT, endpoint, sni string, logf func(string, ...any)) (*ManagedTunnel, error) {
	if outer == nil {
		return nil, errors.New("masque/mim: nil outer tunnel")
	}
	if logf == nil {
		logf = func(string, ...any) {}
	}
	if strings.TrimSpace(innerIdentityPath) == "" {
		innerIdentityPath = DefaultMiMIdentityPath("")
	}
	logf("[masque/mim] ensuring inner MASQUE identity at %s (via outer tunnel)...", innerIdentityPath)
	innerID, err := identity.EnsureMasqueEnrolledViaDialer(ctx, innerIdentityPath, zeroTrustJWT, outer.DialContext)
	if err != nil {
		return nil, fmt.Errorf("masque/mim: inner enrollment failed: %w", err)
	}
	cfg := DefaultMiMConfig(innerID, outer, endpoint, sni, logf)
	mt, err := NewManagedTunnel(ctx, cfg)
	if err != nil {
		return nil, fmt.Errorf("masque/mim: inner tunnel connect failed: %w", err)
	}
	return mt, nil
}
