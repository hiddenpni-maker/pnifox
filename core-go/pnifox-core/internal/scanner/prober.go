package scanner

import (
	"context"
	"crypto/rand"
	"crypto/tls"
	"fmt"
	"math/big"
	"net"
	"sort"
	"sync"
	"time"

	"ir.pnifox/pnifox-core/internal/antidpi"
)

// DefaultMasquePrefixes lists Cloudflare WARP/MASQUE IPv4 /24 prefixes.
var DefaultMasquePrefixes = []string{
	"162.159.198",
	"162.159.199",
	"162.159.192",
	"162.159.193",
	"162.159.195",
	"188.114.96",
	"188.114.97",
	"188.114.98",
	"188.114.99",
}

// DefaultScanSNIs lists clean Cloudflare CDN SNIs rotated during edge scanning
// so ISPs blocking a single hardcoded SNI (e.g. cloudflareaccess.com) do not
// cause false zero-result scans on Wi-Fi or fixed broadband.
var DefaultScanSNIs = []string{
	"cloudflareaccess.com",
	"cdnjs.cloudflare.com",
	"speed.cloudflare.com",
	"developers.cloudflare.com",
	"blog.cloudflare.com",
	"imagedelivery.net",
	"static.cloudflareinsights.com",
	"dash.cloudflare.com",
}

// Candidate represents a verified Cloudflare edge endpoint with real TLS ALPN h2 RTT.
type Candidate struct {
	IP   string
	Port int
	RTT  time.Duration
	ALPN string
	SNI  string
}

func (c Candidate) Address() string {
	return fmt.Sprintf("%s:%d", c.IP, c.Port)
}

// ScanOptions configures concurrent Cloudflare edge scanning.
type ScanOptions struct {
	SNI         string
	Port        int
	MaxProbes   int
	TargetCount int
	Concurrency int
	Timeout     time.Duration
	FragConfig  antidpi.FragmentConfig
}

// ScanEndpoints probes random IPs across Cloudflare WARP/MASQUE ranges using real
// TLS ALPN h2 handshakes (rotating clean Cloudflare SNIs and testing both fragmented
// and unfragmented TLS when needed) so both mobile data and Wi-Fi ISPs succeed.
func ScanEndpoints(ctx context.Context, opts ScanOptions) []Candidate {
	if opts.Port <= 0 {
		opts.Port = 443
	}
	if opts.MaxProbes <= 0 {
		opts.MaxProbes = 48
	}
	if opts.TargetCount <= 0 {
		opts.TargetCount = 6
	}
	if opts.Concurrency <= 0 {
		opts.Concurrency = 16
	}
	if opts.Timeout <= 0 {
		opts.Timeout = 3500 * time.Millisecond
	}

	sniPool := DefaultScanSNIs
	if opts.SNI != "" && opts.SNI != "cloudflareaccess.com" {
		sniPool = []string{opts.SNI}
	}

	ips := sampleCandidateIPs(opts.MaxProbes)
	scanCtx, cancel := context.WithCancel(ctx)
	defer cancel()

	type probeJob struct {
		ip  string
		idx int
	}
	jobs := make(chan probeJob, len(ips))
	for i, ip := range ips {
		jobs <- probeJob{ip: ip, idx: i}
	}
	close(jobs)

	var mu sync.Mutex
	var results []Candidate
	var wg sync.WaitGroup

	for i := 0; i < opts.Concurrency; i++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for job := range jobs {
				select {
				case <-scanCtx.Done():
					return
				default:
				}
				primarySNI := sniPool[job.idx%len(sniPool)]
				cand, ok := ProbeTLS(scanCtx, job.ip, opts.Port, primarySNI, opts.Timeout, opts.FragConfig)
				if !ok && opts.FragConfig.Enabled && scanCtx.Err() == nil {
					// Some Wi-Fi/fixed ISPs drop fragmented ClientHellos while allowing
					// clean unfragmented TLS with rotated Cloudflare CDN SNIs.
					fallbackSNI := sniPool[(job.idx+1)%len(sniPool)]
					plainFrag := antidpi.FragmentConfig{Enabled: false}
					cand, ok = ProbeTLS(scanCtx, job.ip, opts.Port, fallbackSNI, opts.Timeout, plainFrag)
				}
				if ok {
					mu.Lock()
					results = append(results, cand)
					done := len(results) >= opts.TargetCount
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

// ProbeTLS executes a real TCP + TLS ALPN h2 handshake to verify edge reachability.
func ProbeTLS(ctx context.Context, ip string, port int, sni string, timeout time.Duration, fragCfg antidpi.FragmentConfig) (Candidate, bool) {
	addr := net.JoinHostPort(ip, fmt.Sprintf("%d", port))
	dialer := &net.Dialer{Timeout: timeout}
	start := time.Now()
	rawConn, err := dialer.DialContext(ctx, "tcp", addr)
	if err != nil {
		return Candidate{}, false
	}
	defer rawConn.Close()
	_ = rawConn.SetDeadline(time.Now().Add(timeout))

	var transport net.Conn = rawConn
	if fragCfg.Enabled {
		transport = antidpi.WrapFragmentConn(rawConn, fragCfg)
	}
	tlsConn := tls.Client(transport, &tls.Config{
		ServerName:         sni,
		InsecureSkipVerify: true,
		NextProtos:         []string{"h2", "http/1.1"},
		MinVersion:         tls.VersionTLS12,
		CurvePreferences:   []tls.CurveID{tls.CurveP256, tls.X25519},
	})
	defer tlsConn.Close()
	if err := tlsConn.HandshakeContext(ctx); err != nil {
		return Candidate{}, false
	}
	rtt := time.Since(start)
	state := tlsConn.ConnectionState()
	return Candidate{
		IP:   ip,
		Port: port,
		RTT:  rtt,
		ALPN: state.NegotiatedProtocol,
		SNI:  sni,
	}, true
}

func sampleCandidateIPs(count int) []string {
	maxUnique := len(DefaultMasquePrefixes) * 254
	if count > maxUnique {
		count = maxUnique
	}
	seen := make(map[string]struct{}, count)
	out := make([]string, 0, count)
	for len(out) < count {
		prefix := DefaultMasquePrefixes[randInt(len(DefaultMasquePrefixes))]
		host := 1 + randInt(254)
		ip := fmt.Sprintf("%s.%d", prefix, host)
		if _, exists := seen[ip]; exists {
			continue
		}
		seen[ip] = struct{}{}
		out = append(out, ip)
	}
	return out
}

func randInt(n int) int {
	if n <= 1 {
		return 0
	}
	v, err := rand.Int(rand.Reader, big.NewInt(int64(n)))
	if err != nil {
		return 0
	}
	return int(v.Int64())
}
