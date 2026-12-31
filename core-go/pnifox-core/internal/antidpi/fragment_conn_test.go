package antidpi

import (
	"bytes"
	"encoding/binary"
	"net"
	"sync"
	"testing"
	"time"
)

type recordingConn struct {
	net.Conn
	mu     sync.Mutex
	chunks [][]byte
}

func (r *recordingConn) Write(p []byte) (int, error) {
	r.mu.Lock()
	defer r.mu.Unlock()
	cp := make([]byte, len(p))
	copy(cp, p)
	r.chunks = append(r.chunks, cp)
	return len(p), nil
}

func TestFragmentConnTCPFallback(t *testing.T) {
	rec := &recordingConn{}
	cfg := FragmentConfig{
		Enabled:        true,
		TLSRecordSplit: false,
		MinBytes:       8,
		MaxBytes:       16,
		DelayMin:       0,
		DelayMax:       1 * time.Millisecond,
	}
	fc := WrapFragmentConn(rec, cfg)

	payload := append([]byte{0x16, 0x03, 0x01, 0x00, 0x60}, bytes.Repeat([]byte("A"), 96)...)
	n, err := fc.Write(payload)
	if err != nil || n != len(payload) {
		t.Fatalf("unexpected write result: n=%d err=%v", n, err)
	}
	if len(rec.chunks) < 5 {
		t.Fatalf("expected >=5 chunks, got %d", len(rec.chunks))
	}
	var reassembled []byte
	for _, c := range rec.chunks {
		reassembled = append(reassembled, c...)
	}
	if !bytes.Equal(reassembled, payload) {
		t.Fatalf("reassembled TCP payload mismatch")
	}
}

func TestTrueTLSRecordLayerSplitting(t *testing.T) {
	rec := &recordingConn{}
	cfg := FragmentConfig{
		Enabled:        true,
		TLSRecordSplit: true,
		MinBytes:       10,
		MaxBytes:       20,
		DelayMin:       0,
		DelayMax:       0,
	}
	fc := WrapFragmentConn(rec, cfg)

	inner := bytes.Repeat([]byte("HELLO_SNI_TEST"), 7) // 98 bytes
	record := make([]byte, 5+len(inner))
	record[0] = 0x16
	record[1] = 0x03
	record[2] = 0x01
	binary.BigEndian.PutUint16(record[3:5], uint16(len(inner)))
	copy(record[5:], inner)

	n, err := fc.Write(record)
	if err != nil || n != len(record) {
		t.Fatalf("write failed: n=%d err=%v", n, err)
	}
	if len(rec.chunks) < 4 {
		t.Fatalf("expected >=4 valid TLS records, got %d", len(rec.chunks))
	}

	var reassembledInner []byte
	for idx, chunk := range rec.chunks {
		if len(chunk) < 6 || chunk[0] != 0x16 || chunk[1] != 0x03 || chunk[2] != 0x01 {
			t.Fatalf("chunk %d is not a valid TLS Handshake record header", idx)
		}
		l := int(binary.BigEndian.Uint16(chunk[3:5]))
		if len(chunk) != 5+l {
			t.Fatalf("chunk %d length mismatch: header=%d actual=%d", idx, l, len(chunk)-5)
		}
		reassembledInner = append(reassembledInner, chunk[5:]...)
	}
	if !bytes.Equal(reassembledInner, inner) {
		t.Fatalf("reassembled TLS record body does not match original ClientHello")
	}
}

func TestUDPNoiseInjectsDecoyPackets(t *testing.T) {
	srv, err := net.ListenPacket("udp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("listen udp: %v", err)
	}
	defer srv.Close()

	cliRaw, err := net.ListenPacket("udp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("client udp: %v", err)
	}
	defer cliRaw.Close()

	cli := WrapUDPNoise(cliRaw, UDPNoiseConfig{
		Enabled:      true,
		JunkCount:    3,
		JunkMinBytes: 24,
		JunkMaxBytes: 40,
		JunkDelay:    0,
	})

	realMsg := []byte("REAL_WG_INIT")
	if _, err := cli.WriteTo(realMsg, srv.LocalAddr()); err != nil {
		t.Fatalf("WriteTo failed: %v", err)
	}

	_ = srv.SetReadDeadline(time.Now().Add(2 * time.Second))
	buf := make([]byte, 512)
	received := 0
	var last []byte
	for received < 4 {
		n, _, err := srv.ReadFrom(buf)
		if err != nil {
			t.Fatalf("expected 4 packets (3 junk + 1 real), got %d: %v", received, err)
		}
		received++
		last = append([]byte(nil), buf[:n]...)
	}
	if !bytes.Equal(last, realMsg) {
		t.Fatalf("expected final packet %q, got %q", string(realMsg), string(last))
	}
}
