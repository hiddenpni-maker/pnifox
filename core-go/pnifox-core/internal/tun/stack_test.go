package tun

import (
	"context"
	"net"
	"os"
	"sync"
	"testing"
	"time"

	wgtun "golang.zx2c4.com/wireguard/tun"
)

type memTunDevice struct {
	rxCh   chan []byte
	txCh   chan []byte
	events chan wgtun.Event
	closed chan struct{}
	once   sync.Once
}

func newMemTunDevice() *memTunDevice {
	return &memTunDevice{
		rxCh:   make(chan []byte, 16),
		txCh:   make(chan []byte, 16),
		events: make(chan wgtun.Event, 4),
		closed: make(chan struct{}),
	}
}

func (m *memTunDevice) File() *os.File { return nil }

func (m *memTunDevice) Read(bufs [][]byte, sizes []int, offset int) (int, error) {
	select {
	case <-m.closed:
		return 0, os.ErrClosed
	case pkt := <-m.rxCh:
		n := copy(bufs[0][offset:], pkt)
		sizes[0] = n
		return 1, nil
	}
}

func (m *memTunDevice) Write(bufs [][]byte, offset int) (int, error) {
	select {
	case <-m.closed:
		return 0, os.ErrClosed
	default:
	}
	if len(bufs) > 0 && len(bufs[0]) > offset {
		cp := append([]byte(nil), bufs[0][offset:]...)
		select {
		case m.txCh <- cp:
		default:
		}
	}
	return len(bufs), nil
}

func (m *memTunDevice) MTU() (int, error)          { return DefaultMTU, nil }
func (m *memTunDevice) Name() (string, error)      { return "memtun0", nil }
func (m *memTunDevice) Events() <-chan wgtun.Event { return m.events }
func (m *memTunDevice) BatchSize() int             { return 1 }
func (m *memTunDevice) Close() error {
	m.once.Do(func() {
		close(m.closed)
		close(m.events)
	})
	return nil
}

func TestStartWithDeviceLifecycle(t *testing.T) {
	dev := newMemTunDevice()
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	eng, err := StartWithDevice(ctx, dev, Config{
		Name:       "memtun0",
		MTU:        DefaultMTU,
		SniffHost:  true,
		SkipRoutes: true,
		DialTCP: func(ctx context.Context, network, addr string) (net.Conn, error) {
			return nil, net.ErrClosed
		},
		DialUDP: func(ctx context.Context, addr string) (net.Conn, error) {
			return nil, net.ErrClosed
		},
	})
	if err != nil {
		t.Fatalf("StartWithDevice failed: %v", err)
	}

	// Inject a minimal dummy IPv4 packet to verify pump handles packets cleanly without panic.
	dummyIPv4 := make([]byte, 20)
	dummyIPv4[0] = 0x45
	dev.rxCh <- dummyIPv4

	time.Sleep(50 * time.Millisecond)
	if err := eng.Close(); err != nil {
		t.Fatalf("Close failed: %v", err)
	}
	// Idempotent second close must succeed cleanly.
	if err := eng.Close(); err != nil {
		t.Fatalf("second Close failed: %v", err)
	}
}
