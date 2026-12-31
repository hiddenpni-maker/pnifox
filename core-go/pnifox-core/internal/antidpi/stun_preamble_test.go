package antidpi

import (
	"bytes"
	"encoding/binary"
	"net"
	"sync"
	"testing"
	"time"
)

type recordingPacketConn struct {
	mu      sync.Mutex
	packets [][]byte
}

func (r *recordingPacketConn) ReadFrom(p []byte) (int, net.Addr, error) {
	return 0, nil, net.ErrClosed
}

func (r *recordingPacketConn) WriteTo(p []byte, addr net.Addr) (int, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	cp := make([]byte, len(p))
	copy(cp, p)
	r.packets = append(r.packets, cp)
	return len(p), nil
}

func (r *recordingPacketConn) Close() error                       { return nil }
func (r *recordingPacketConn) LocalAddr() net.Addr                { return &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: 50000} }
func (r *recordingPacketConn) SetDeadline(t time.Time) error      { return nil }
func (r *recordingPacketConn) SetReadDeadline(t time.Time) error  { return nil }
func (r *recordingPacketConn) SetWriteDeadline(t time.Time) error { return nil }

func TestBuildSTUNBindingRequest(t *testing.T) {
	pkt1 := BuildSTUNBindingRequest()
	pkt2 := BuildSTUNBindingRequest()

	if len(pkt1) != 20 {
		t.Fatalf("expected 20-byte STUN Binding Request, got %d", len(pkt1))
	}
	if typ := binary.BigEndian.Uint16(pkt1[0:2]); typ != 0x0001 {
		t.Fatalf("unexpected STUN message type: 0x%04x", typ)
	}
	if length := binary.BigEndian.Uint16(pkt1[2:4]); length != 0 {
		t.Fatalf("unexpected STUN payload length: %d", length)
	}
	if cookie := binary.BigEndian.Uint32(pkt1[4:8]); cookie != 0x2112A442 {
		t.Fatalf("unexpected STUN magic cookie: 0x%08x", cookie)
	}
	if bytes.Equal(pkt1[8:20], pkt2[8:20]) {
		t.Fatalf("expected distinct random transaction IDs across STUN packets")
	}
}

func TestSTUNPacketConnInjectsPreambleOncePerPeerWindow(t *testing.T) {
	rec := &recordingPacketConn{}
	pc := WrapSTUNPreamble(rec, STUNPreambleConfig{
		Enabled:     true,
		PacketCount: 3,
		Interval:    1 * time.Millisecond,
		RewarmIdle:  30 * time.Second,
	})

	peer := &net.UDPAddr{IP: net.IPv4(162, 159, 198, 1), Port: 443}
	payload1 := []byte("quic-initial-1")
	payload2 := []byte("quic-packet-2")

	if _, err := pc.WriteTo(payload1, peer); err != nil {
		t.Fatalf("first WriteTo failed: %v", err)
	}
	if _, err := pc.WriteTo(payload2, peer); err != nil {
		t.Fatalf("second WriteTo failed: %v", err)
	}

	if len(rec.packets) != 5 {
		t.Fatalf("expected 3 STUN + 2 QUIC packets = 5, got %d", len(rec.packets))
	}
	for i := 0; i < 3; i++ {
		if len(rec.packets[i]) != 20 || binary.BigEndian.Uint32(rec.packets[i][4:8]) != 0x2112A442 {
			t.Fatalf("packet %d was not a valid STUN Binding Request", i)
		}
	}
	if !bytes.Equal(rec.packets[3], payload1) {
		t.Fatalf("packet 3 mismatch: got %q", rec.packets[3])
	}
	if !bytes.Equal(rec.packets[4], payload2) {
		t.Fatalf("packet 4 mismatch: got %q", rec.packets[4])
	}
}
