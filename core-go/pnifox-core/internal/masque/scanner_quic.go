package masque

import (
	"context"
	"crypto/rand"
	"crypto/tls"
	"fmt"
	"math/big"
	"net"
	"sort"
	"sync"
	"syscall"
	"time"

	"github.com/quic-go/quic-go"
	"github.com/quic-go/quic-go/http3"

	"ir.pnifox/pnifox-core/internal/antidpi"
	"ir.pnifox/pnifox-core/internal/identity"
)

// MasqueIPv4Prefixes lists active Cloudflare WARP MASQUE UDP/443 IPv4 /24 prefixes.
var MasqueIPv4Prefixes = []string{
	"162.159.198",
	"162.159.199",
	"162.159.193",
	"162.159.195",
}

// QUICCandidate represents a verified Cloudflare MASQUE HTTP/3 UDP endpoint.
type QUICCandidate struct {
	Endpoint string
	RTT      time.Duration
}

// ScanH3Endpoints probes Cloudflare MASQUE UDP/443 endpoints concurrently using
// real QUIC + STUN preamble handshakes and returns candidates sorted by RTT.
func ScanH3Endpoints(
	ctx context.Context,
	id *identity.Identity,
	sni string,
	stunCfg antidpi.STUNPreambleConfig,
	maxProbes, targetCount, concurrency int,
	perProbeTimeout time.Duration,
) []QUICCandidate {
	return ScanH3EndpointsWithControl(ctx, id, sni, stunCfg, nil, maxProbes, targetCount, concurrency, perProbeTimeout)
}

func ScanH3EndpointsWithControl(
	ctx context.Context,
	id *identity.Identity,
	sni string,
	stunCfg antidpi.STUNPreambleConfig,
	control func(network, address string, c syscall.RawConn) error,
	maxProbes, targetCount, concurrency int,
	perProbeTimeout time.Duration,
) []QUICCandidate {
	if id == nil {
		return nil
	}
	clientCert, err := id.TLSCertificate()
	if err != nil {
		return nil
	}
	// Empty SNI is valid and intentionally avoids Iran ISP SNI DPI.
	if maxProbes <= 0 {
		maxProbes = 24
	}
	if targetCount <= 0 {
		targetCount = 3
	}
	if concurrency <= 0 {
		concurrency = 8
	}
	if perProbeTimeout <= 0 {
		perProbeTimeout = 3500 * time.Millisecond
	}

	endpoints := sampleMasqueEndpoints(maxProbes)
	scanCtx, cancel := context.WithCancel(ctx)
	defer cancel()

	jobs := make(chan string, len(endpoints))
	for _, ep := range endpoints {
		jobs <- ep
	}
	close(jobs)

	var mu sync.Mutex
	var results []QUICCandidate
	var wg sync.WaitGroup

	for i := 0; i < concurrency; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for ep := range jobs {
				select {
				case <-scanCtx.Done():
					return
				default:
				}
				if rtt, ok := probeQUICEndpoint(scanCtx, ep, sni, clientCert, id.MasquePeerPubKey, stunCfg, control, perProbeTimeout); ok {
					mu.Lock()
					results = append(results, QUICCandidate{Endpoint: ep, RTT: rtt})
					done := len(results) >= targetCount
					mu.Unlock()
					if done {
						cancel()
						return
					}
				}
			}
		}()
	}
	wg.Wait()

	sort.Slice(results, func(i, j int) bool {
		return results[i].RTT < results[j].RTT
	})
	return results
}

func probeQUICEndpoint(
	ctx context.Context,
	endpoint, sni string,
	clientCert tls.Certificate,
	peerPubKey string,
	stunCfg antidpi.STUNPreambleConfig,
	control func(network, address string, c syscall.RawConn) error,
	timeout time.Duration,
) (time.Duration, bool) {
	remoteUDP, err := net.ResolveUDPAddr("udp4", endpoint)
	if err != nil {
		return 0, false
	}
	lc := net.ListenConfig{Control: control}
	lpConn, err := lc.ListenPacket(ctx, "udp4", ":0")
	if err != nil {
		return 0, false
	}
	udpConn, ok := lpConn.(*net.UDPConn)
	if !ok {
		_ = lpConn.Close()
		return 0, false
	}
	defer udpConn.Close()

	var pc net.PacketConn = udpConn
	if stunCfg.Enabled {
		pc = antidpi.WrapSTUNPreamble(udpConn, stunCfg)
	}
	qTr := &quic.Transport{
		Conn:               pc,
		ConnectionIDLength: DefaultQUICConnIDLen,
	}
	defer qTr.Close()

	peerVerifier, pinErr := makePeerPubKeyVerifierStrict(peerPubKey)
	if pinErr != nil {
		return 0, false
	}
	tlsCfg := &tls.Config{
		ServerName:            sni,
		Certificates:          []tls.Certificate{clientCert},
		NextProtos:            []string{http3.NextProtoH3},
		MinVersion:            tls.VersionTLS13,
		InsecureSkipVerify:    true,
		VerifyPeerCertificate: peerVerifier,
		CurvePreferences:      []tls.CurveID{tls.CurveP256, tls.CurveP384, tls.CurveP521},
	}
	quicCfg := &quic.Config{
		EnableDatagrams:      true,
		InitialPacketSize:    DefaultQUICInitialPacketSize,
		HandshakeIdleTimeout: timeout,
		MaxIdleTimeout:       timeout,
	}

	pctx, cancel := context.WithTimeout(ctx, timeout)
	defer cancel()

	start := time.Now()
	conn, err := qTr.Dial(pctx, remoteUDP, tlsCfg, quicCfg)
	if err != nil {
		return 0, false
	}
	rtt := time.Since(start)
	_ = conn.CloseWithError(0, "probe done")
	return rtt, true
}

// MasqueUDPPorts lists all active Cloudflare WARP MASQUE UDP/QUIC ports.
var MasqueUDPPorts = []int{443, 500, 4500, 1701, 4443, 8443, 8095}

func sampleMasqueEndpoints(count int) []string {
	seen := make(map[string]struct{}, count)
	out := make([]string, 0, count)
	// Always seed the primary Cloudflare MASQUE anycast IPs across alternate non-443 UDP ports first.
	for _, seed := range []string{
		"162.159.198.2:500", "162.159.198.2:4500", "162.159.198.2:1701", "162.159.198.2:443",
		"162.159.199.2:500", "162.159.199.2:4500", "162.159.198.1:4443", "162.159.199.1:8443",
	} {
		if len(out) >= count {
			break
		}
		seen[seed] = struct{}{}
		out = append(out, seed)
	}
	for len(out) < count {
		prefix := MasqueIPv4Prefixes[cryptoRandInt(len(MasqueIPv4Prefixes))]
		host := 1 + cryptoRandInt(254)
		port := MasqueUDPPorts[cryptoRandInt(len(MasqueUDPPorts))]
		ep := fmt.Sprintf("%s.%d:%d", prefix, host, port)
		if _, ok := seen[ep]; ok {
			continue
		}
		seen[ep] = struct{}{}
		out = append(out, ep)
	}
	return out
}

func cryptoRandInt(n int) int {
	if n <= 1 {
		return 0
	}
	v, err := rand.Int(rand.Reader, big.NewInt(int64(n)))
	if err != nil {
		return 0
	}
	return int(v.Int64())
}
