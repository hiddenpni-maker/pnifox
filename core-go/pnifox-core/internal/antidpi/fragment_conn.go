package antidpi

import (
	"crypto/rand"
	"encoding/binary"
	"errors"
	"math/big"
	"net"
	"sync"
	"time"
)

// FragmentConfig controls TLS ClientHello anti-DPI splitting on the first outgoing TLS handshake record.
type FragmentConfig struct {
	Enabled          bool
	TLSRecordSplit   bool // True RFC 5246/8446 multi-record TLS splitting (defeats TCP-reassembling DPI)
	MinBytes         int
	MaxBytes         int
	DelayMin         time.Duration
	DelayMax         time.Duration
}

// DefaultFragmentConfig returns Iran-DPI-tuned multi-record TLS + TCP fragmentation settings.
func DefaultFragmentConfig() FragmentConfig {
	return FragmentConfig{
		Enabled:        true,
		TLSRecordSplit: true,
		MinBytes:       12,
		MaxBytes:       36,
		DelayMin:       3 * time.Millisecond,
		DelayMax:       12 * time.Millisecond,
	}
}

// FragmentConn wraps a net.Conn and splits the initial TLS ClientHello (0x16)
// into multiple valid TLS Handshake records (when TLSRecordSplit=true) and/or
// randomized small TCP segments with TCP_NODELAY and micro-jitter.
type FragmentConn struct {
	net.Conn
	cfg        FragmentConfig
	mu         sync.Mutex
	fragmented bool
	closeOnce  sync.Once
	done       chan struct{}
}

func (f *FragmentConn) Close() error {
	f.closeOnce.Do(func() {
		if f.done != nil {
			close(f.done)
		}
	})
	return f.Conn.Close()
}

func (f *FragmentConn) CloseWrite() error {
	type closeWriter interface {
		CloseWrite() error
	}
	if cw, ok := f.Conn.(closeWriter); ok {
		return cw.CloseWrite()
	}
	return errors.ErrUnsupported
}

// WrapFragmentConn wraps conn with ClientHello anti-DPI splitting if cfg.Enabled is true.
func WrapFragmentConn(conn net.Conn, cfg FragmentConfig) net.Conn {
	if !cfg.Enabled || conn == nil {
		return conn
	}
	if cfg.MinBytes <= 0 {
		cfg.MinBytes = 10
	}
	if cfg.MaxBytes < cfg.MinBytes {
		cfg.MaxBytes = cfg.MinBytes + 16
	}
	if tc, ok := conn.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
	}
	return &FragmentConn{
		Conn: conn,
		cfg:  cfg,
		done: make(chan struct{}),
	}
}

func (f *FragmentConn) Write(p []byte) (int, error) {
	f.mu.Lock()
	defer f.mu.Unlock()

	if f.fragmented || len(p) == 0 {
		return f.Conn.Write(p)
	}
	f.fragmented = true

	// Only split TLS Handshake ClientHello records (content type 0x16).
	if len(p) < 6 || p[0] != 0x16 {
		return f.Conn.Write(p)
	}

	// Mode 1: True TLS Record Layer Splitting.
	// Splits a single TLS record [0x16, verHi, verLo, lenHi, lenLo, payload...]
	// into multiple valid TLS Handshake records so even TCP-reassembling DPI cannot
	// match the SNI inside the first TLS record.
	if f.cfg.TLSRecordSplit && len(p) >= 5 {
		recLen := int(binary.BigEndian.Uint16(p[3:5]))
		if 5+recLen == len(p) && recLen > f.cfg.MinBytes {
			verHi, verLo := p[1], p[2]
			body := p[5:]
			offset := 0
			for offset < len(body) {
				remaining := len(body) - offset
				chunk := randomIntRange(f.cfg.MinBytes, f.cfg.MaxBytes)
				if chunk > remaining {
					chunk = remaining
				}
				rec := make([]byte, 5+chunk)
				rec[0] = 0x16
				rec[1] = verHi
				rec[2] = verLo
				binary.BigEndian.PutUint16(rec[3:5], uint16(chunk))
				copy(rec[5:], body[offset:offset+chunk])

				if _, err := f.Conn.Write(rec); err != nil {
					if offset == 0 {
						return 0, err
					}
					return 5 + offset, err
				}
				offset += chunk
				if offset < len(body) && f.cfg.DelayMax > 0 {
					if d := randomDurationRange(f.cfg.DelayMin, f.cfg.DelayMax); d > 0 {
						if f.done != nil {
							timer := time.NewTimer(d)
							select {
							case <-timer.C:
							case <-f.done:
								timer.Stop()
								return 5 + offset, net.ErrClosed
							}
						} else {
							time.Sleep(d)
						}
					}
				}
			}
			// Report original slice length written per io.Writer contract.
			return len(p), nil
		}
	}

	// Mode 2: Raw TCP segment fragmentation fallback.
	written := 0
	for written < len(p) {
		remaining := len(p) - written
		chunk := randomIntRange(f.cfg.MinBytes, f.cfg.MaxBytes)
		if chunk > remaining {
			chunk = remaining
		}
		n, err := f.Conn.Write(p[written : written+chunk])
		written += n
		if err != nil {
			return written, err
		}
		if written < len(p) && f.cfg.DelayMax > 0 {
			if d := randomDurationRange(f.cfg.DelayMin, f.cfg.DelayMax); d > 0 {
				if f.done != nil {
					timer := time.NewTimer(d)
					select {
					case <-timer.C:
					case <-f.done:
						timer.Stop()
						return written, net.ErrClosed
					}
				} else {
					time.Sleep(d)
				}
			}
		}
	}
	return written, nil
}

func randomIntRange(minVal, maxVal int) int {
	if maxVal <= minVal {
		return minVal
	}
	n, err := rand.Int(rand.Reader, big.NewInt(int64(maxVal-minVal+1)))
	if err != nil {
		return minVal
	}
	return minVal + int(n.Int64())
}

func randomDurationRange(minD, maxD time.Duration) time.Duration {
	if maxD <= minD {
		return minD
	}
	diff := int64(maxD - minD)
	n, err := rand.Int(rand.Reader, big.NewInt(diff+1))
	if err != nil {
		return minD
	}
	return minD + time.Duration(n.Int64())
}
