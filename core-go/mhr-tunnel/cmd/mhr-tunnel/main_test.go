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
