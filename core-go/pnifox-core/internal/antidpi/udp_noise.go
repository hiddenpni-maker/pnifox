package antidpi

import (
	"crypto/rand"
	"net"
	"sync"
	"time"
)

// UDPNoiseConfig configures pre-handshake decoy UDP junk packets to bypass UDP DPI.
type UDPNoiseConfig struct {
	Enabled      bool
	JunkCount    int
	JunkMinBytes int
	JunkMaxBytes int
	JunkDelay    time.Duration
}

// DefaultUDPNoiseConfig returns Iran-ISP-tuned UDP obfuscation defaults.
func DefaultUDPNoiseConfig() UDPNoiseConfig {
	return UDPNoiseConfig{
		Enabled:      true,
		JunkCount:    5,
		JunkMinBytes: 48,
		JunkMaxBytes: 128,
		JunkDelay:    4 * time.Millisecond,
	}
}

// NoisePacketConn wraps a net.PacketConn and injects randomized decoy UDP datagrams
// to each new peer address before the first real handshake packet (WireGuard / QUIC).
type NoisePacketConn struct {
	net.PacketConn
	cfg       UDPNoiseConfig
	mu        sync.Mutex
	warm      map[string]time.Time
	inflight  map[string]chan struct{}
	done      chan struct{}
	closeOnce sync.Once
}

// WrapUDPNoise wraps pc with pre-handshake decoy UDP noise injection.
func WrapUDPNoise(pc net.PacketConn, cfg UDPNoiseConfig) net.PacketConn {
	if !cfg.Enabled || pc == nil {
		return pc
	}
	if cfg.JunkCount <= 0 {
		cfg.JunkCount = 4
	}
	if cfg.JunkMinBytes <= 0 {
		cfg.JunkMinBytes = 40
	}
	if cfg.JunkMaxBytes < cfg.JunkMinBytes {
		cfg.JunkMaxBytes = cfg.JunkMinBytes + 64
	}
	return &NoisePacketConn{
		PacketConn: pc,
		cfg:        cfg,
		warm:       make(map[string]time.Time),
		inflight:   make(map[string]chan struct{}),
		done:       make(chan struct{}),
	}
}

func (n *NoisePacketConn) Close() error {
	n.closeOnce.Do(func() {
		close(n.done)
	})
	return n.PacketConn.Close()
}

func (n *NoisePacketConn) SetReadBuffer(bytes int) error {
	if setter, ok := n.PacketConn.(interface{ SetReadBuffer(int) error }); ok {
		return setter.SetReadBuffer(bytes)
	}
	return nil
}

func (n *NoisePacketConn) SetWriteBuffer(bytes int) error {
	if setter, ok := n.PacketConn.(interface{ SetWriteBuffer(int) error }); ok {
		return setter.SetWriteBuffer(bytes)
	}
	return nil
}

func (n *NoisePacketConn) WriteTo(p []byte, addr net.Addr) (int, error) {
	if addr != nil {
		key := addr.String()
		for {
			now := time.Now()
			n.mu.Lock()
			if ch, busy := n.inflight[key]; busy {
				n.mu.Unlock()
				select {
				case <-ch:
					continue
				case <-n.done:
					return 0, net.ErrClosed
				}
			}
			if len(n.warm) > 128 {
				for k, ts := range n.warm {
					if now.Sub(ts) > 2*time.Minute {
						delete(n.warm, k)
					}
				}
				for len(n.warm) > 128 {
					var oldestK string
					var oldestT time.Time
					for k, ts := range n.warm {
						if oldestK == "" || ts.Before(oldestT) {
							oldestK = k
							oldestT = ts
						}
					}
					if oldestK == "" {
						break
					}
					delete(n.warm, oldestK)
				}
			}
			lastWarm, ok := n.warm[key]
			needNoise := !ok || now.Sub(lastWarm) > 45*time.Second
			var ch chan struct{}
			if needNoise {
				ch = make(chan struct{})
				n.inflight[key] = ch
			}
			n.mu.Unlock()

			if needNoise {
				aborted := false
				for i := 0; i < n.cfg.JunkCount; i++ {
					sz := randomIntRange(n.cfg.JunkMinBytes, n.cfg.JunkMaxBytes)
					junk := make([]byte, sz)
					_, _ = rand.Read(junk)
					// Ensure first byte is not a standard WireGuard type (1..4) so peer drops it cleanly.
					if junk[0] >= 1 && junk[0] <= 4 {
						junk[0] ^= 0xA0
					}
					if _, wErr := n.PacketConn.WriteTo(junk, addr); wErr != nil {
						aborted = true
						break
					}
					if n.cfg.JunkDelay > 0 {
						timer := time.NewTimer(n.cfg.JunkDelay)
						select {
						case <-timer.C:
						case <-n.done:
							timer.Stop()
							aborted = true
						}
						if aborted {
							break
						}
					}
				}
				n.mu.Lock()
				if !aborted {
					n.warm[key] = time.Now()
				}
				delete(n.inflight, key)
				close(ch)
				n.mu.Unlock()
				if aborted {
					return 0, net.ErrClosed
				}
			}
			break
		}
	}
	return n.PacketConn.WriteTo(p, addr)
}
