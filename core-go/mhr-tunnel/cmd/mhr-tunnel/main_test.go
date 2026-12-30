package main

import (
	"bytes"
	"testing"
)

func TestDeriveGateKeyDeterministic(t *testing.T) {
	k1 := deriveGateKey("test-app-key-123")
	k2 := deriveGateKey("test-app-key-123")
	if len(k1) != 16 {
		t.Fatalf("expected 16 hex chars, got %d (%q)", len(k1), k1)
	}
	if k1 != k2 {
		t.Fatalf("gate key not deterministic: %q vs %q", k1, k2)
	}
	k3 := deriveGateKey("different-key")
	if k1 == k3 {
		t.Fatalf("different keys produced identical gate key: %q", k1)
	}
}

func TestEncryptDecryptBatchRoundTrip(t *testing.T) {
	aead, err := deriveGCM("super-secret-app-key")
	if err != nil {
		t.Fatalf("deriveGCM failed: %v", err)
	}
	plain := []byte("hello from pnifox mhr-tunnel")
	sid := "0123456789abcdef"

	ct, err := encryptBatch(aead, sid, plain)
	if err != nil {
		t.Fatalf("encryptBatch failed: %v", err)
	}
	got, err := decryptBatch(aead, sid, ct)
	if err != nil {
		t.Fatalf("decryptBatch failed: %v", err)
	}
	if !bytes.Equal(got, plain) {
		t.Fatalf("round-trip mismatch: got %q want %q", got, plain)
	}
	if _, err := decryptBatch(aead, "wrong-session-id", ct); err == nil {
		t.Fatalf("expected AAD mismatch error for wrong session id")
	}
}

func TestEncodeDecodeFramesRoundTrip(t *testing.T) {
	in := []Frame{
		{Type: FrameOpen, StreamID: 1, Seq: 0, Payload: []byte("example.com:443")},
		{Type: FrameData, StreamID: 1, Seq: 1, Payload: []byte{0x01, 0x02, 0x03, 0x04}},
		{Type: FrameClose, StreamID: 1, Seq: 2, Payload: nil},
	}
	wire := encodeFrames(in)
	out := decodeFrames(wire)
	if len(out) != len(in) {
		t.Fatalf("frame count mismatch: got %d want %d", len(out), len(in))
	}
	for i := range in {
		if out[i].Type != in[i].Type || out[i].StreamID != in[i].StreamID || out[i].Seq != in[i].Seq {
			t.Fatalf("frame %d header mismatch: got %+v want %+v", i, out[i], in[i])
		}
		if !bytes.Equal(out[i].Payload, in[i].Payload) {
			t.Fatalf("frame %d payload mismatch: got %x want %x", i, out[i].Payload, in[i].Payload)
		}
	}
}

func TestDrainUpCapsFrameOpensAndPreservesDataOrder(t *testing.T) {
	tm := &TunnelManager{}
	// Queue 25 simultaneous CONNECTs plus DATA for an already-open stream #999
	// and DATA for a deferred stream #12.
	for i := uint32(1); i <= 25; i++ {
		tm.enqueueUp(Frame{Type: FrameOpen, StreamID: i, Seq: 0, Payload: []byte("213.133.102.106:443")})
	}
	tm.enqueueUp(Frame{Type: FrameData, StreamID: 999, Seq: 1, Payload: []byte("active-stream-data")})
	tm.enqueueUp(Frame{Type: FrameData, StreamID: 12, Seq: 1, Payload: []byte("deferred-stream-data")})

	batch1 := tm.drainUp()
	opens1 := 0
	hasActiveData := false
	hasDeferredData := false
	for _, f := range batch1 {
		if f.Type == FrameOpen {
			opens1++
		}
		if f.StreamID == 999 && f.Type == FrameData {
			hasActiveData = true
		}
		if f.StreamID == 12 && f.Type == FrameData {
			hasDeferredData = true
		}
	}
	if opens1 != defaultMaxOpensPerPush {
		t.Fatalf("batch1 opens=%d, want %d", opens1, defaultMaxOpensPerPush)
	}
	if !hasActiveData {
		t.Fatalf("expected active stream #999 DATA to bypass FrameOpen burst cap")
	}
	if hasDeferredData {
		t.Fatalf("expected deferred stream #12 DATA to stay behind its deferred FrameOpen")
	}

	totalOpens := opens1
	sawStream12Open := false
	sawStream12DataAfterOpen := false
	for {
		b := tm.drainUp()
		if len(b) == 0 {
			break
		}
		opens := 0
		for _, f := range b {
			if f.Type == FrameOpen {
				opens++
				if f.StreamID == 12 {
					sawStream12Open = true
				}
			}
			if f.StreamID == 12 && f.Type == FrameData && sawStream12Open {
				sawStream12DataAfterOpen = true
			}
		}
		if opens > defaultMaxOpensPerPush {
			t.Fatalf("subsequent batch exceeded cap: %d > %d", opens, defaultMaxOpensPerPush)
		}
		totalOpens += opens
	}
	if totalOpens != 25 {
		t.Fatalf("total drained opens=%d, want 25", totalOpens)
	}
	if !sawStream12DataAfterOpen {
		t.Fatalf("expected stream #12 DATA to drain after stream #12 OPEN")
	}
}

func TestIsNonRoutableHost(t *testing.T) {
	nonRoutable := []string{"198.18.0.10", "198.19.255.1", "127.0.0.1", "10.0.0.1", "192.168.1.5", "172.16.0.2", "[::1]", "[fe80::1]"}
	for _, h := range nonRoutable {
		if !isNonRoutableHost(h) {
			t.Fatalf("expected %q to be non-routable", h)
		}
	}
	routable := []string{"1.1.1.1", "149.154.167.92", "google.com", "twp-cf-otaqe-pni.pnijohn8.workers.dev", "[2606:4700:4700::1111]"}
	for _, h := range routable {
		if isNonRoutableHost(h) {
			t.Fatalf("expected %q to be routable", h)
		}
	}
}
