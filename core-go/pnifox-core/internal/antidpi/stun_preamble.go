package antidpi

import (
	"crypto/rand"
	"encoding/binary"
	"net"
	"sync"
	"time"
)

const (
	stunBindingRequestType uint16 = 0x0001
	stunMagicCookie        uint32 = 0x2112A442
	stunHeaderLen                 = 20
)

// STUNPreambleConfig configures automatic RFC 5389 STUN Binding Request preambles
// sent ahead of QUIC Initial datagrams to bypass ISP UDP DPI drops.
type STUNPreambleConfig struct {
	Enabled     bool
	PacketCount int
	Interval    time.Duration
	RewarmIdle  time.Duration
}

// DefaultSTUNPreambleConfig returns ISP-tuned defaults for HTTP/3 (QUIC) MASQUE tunnels.
func DefaultSTUNPreambleConfig() STUNPreambleConfig {
	return STUNPreambleConfig{
		Enabled:     true,
		PacketCount: 2,
		Interval:    8 * time.Millisecond,
		RewarmIdle:  120 * time.Second,
	}
}

// BuildSTUNBindingRequest constructs a valid 20-byte RFC 5389 STUN Binding Request
// with a cryptographically random 96-bit transaction ID.
func BuildSTUNBindingRequest() []byte {
	pkt := make([]byte, stunHeaderLen)
	binary.BigEndian.PutUint16(pkt[0:2], stunBindingRequestType)
	binary.BigEndian.PutUint16(pkt[2:4], 0) // message length (no attributes)
	binary.BigEndian.PutUint32(pkt[4:8], stunMagicCookie)
	_, _ = rand.Read(pkt[8:20])
	return pkt
}

// STUNPacketConn wraps a net.PacketConn and transmits authentic STUN Binding Requests
// before the first QUIC packet to each peer (and after idle periods).
// It intentionally forwards SetReadBuffer/SetWriteBuffer while omitting SyscallConn
// so quic-go routes outbound datagrams through WriteTo for reliable preamble injection.
type STUNPacketConn struct {
	net.PacketConn
	cfg       STUNPreambleConfig
	mu        sync.Mutex
	warm      map[string]time.Time
	inflight  map[string]chan struct{}
	done      chan struct{}
	closeOnce sync.Once
}

// WrapSTUNPreamble wraps pc with automatic STUN preamble injection when enabled.
func WrapSTUNPreamble(pc net.PacketConn, cfg STUNPreambleConfig) net.PacketConn {
	if !cfg.Enabled || pc == nil {
		return pc
	}
	if cfg.PacketCount <= 0 {
		cfg.PacketCount = 3
	}
	if cfg.Interval <= 0 {
		cfg.Interval = 8 * time.Millisecond
	}
	if cfg.RewarmIdle <= 0 {
		cfg.RewarmIdle = 45 * time.Second
	}
	return &STUNPacketConn{
		PacketConn: pc,
		cfg:        cfg,
		warm:       make(map[string]time.Time),
		inflight:   make(map[string]chan struct{}),
		done:       make(chan struct{}),
	}
}

func (s *STUNPacketConn) Close() error {
	s.closeOnce.Do(func() {
		close(s.done)
	})
	return s.PacketConn.Close()
}

func (s *STUNPacketConn) WriteTo(p []byte, addr net.Addr) (int, error) {
	if addr != nil {
		key := addr.String()
		for {
			now := time.Now()
			s.mu.Lock()
			if ch, busy := s.inflight[key]; busy {
				s.mu.Unlock()
				select {
				case <-ch:
					continue
				case <-s.done:
					return 0, net.ErrClosed
				}
			}
			if len(s.warm) > 128 {
				for k, ts := range s.warm {
					if now.Sub(ts) > 2*time.Minute {
						delete(s.warm, k)
					}
				}
				for len(s.warm) > 128 {
					var oldestK string
					var oldestT time.Time
					for k, ts := range s.warm {
						if oldestK == "" || ts.Before(oldestT) {
							oldestK = k
							oldestT = ts
						}
					}
					if oldestK == "" {
						break
					}
					delete(s.warm, oldestK)
				}
			}
			lastWarm, ok := s.warm[key]
			needPreamble := !ok || now.Sub(lastWarm) > s.cfg.RewarmIdle
			var ch chan struct{}
			if needPreamble {
				ch = make(chan struct{})
				s.inflight[key] = ch
			}
			s.mu.Unlock()

			if needPreamble {
				aborted := false
				for i := 0; i < s.cfg.PacketCount; i++ {
					if _, wErr := s.PacketConn.WriteTo(BuildSTUNBindingRequest(), addr); wErr != nil {
						aborted = true
						break
					}
					if s.cfg.Interval > 0 {
						timer := time.NewTimer(s.cfg.Interval)
						select {
						case <-timer.C:
						case <-s.done:
							timer.Stop()
							aborted = true
						}
						if aborted {
							break
						}
					}
				}
				s.mu.Lock()
				if !aborted {
					s.warm[key] = time.Now()
				}
				delete(s.inflight, key)
				close(ch)
				s.mu.Unlock()
				if aborted {
					return 0, net.ErrClosed
				}
			}
			break
		}
	}
	return s.PacketConn.WriteTo(p, addr)
}

// SetReadBuffer forwards socket buffer tuning to the underlying *net.UDPConn when supported.
func (s *STUNPacketConn) SetReadBuffer(bytes int) error {
	if setter, ok := s.PacketConn.(interface{ SetReadBuffer(int) error }); ok {
		return setter.SetReadBuffer(bytes)
	}
	return nil
}

// SetWriteBuffer forwards socket buffer tuning to the underlying *net.UDPConn when supported.
func (s *STUNPacketConn) SetWriteBuffer(bytes int) error {
	if setter, ok := s.PacketConn.(interface{ SetWriteBuffer(int) error }); ok {
		return setter.SetWriteBuffer(bytes)
	}
	return nil
}
