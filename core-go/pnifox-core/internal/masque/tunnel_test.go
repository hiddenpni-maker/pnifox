package masque

import (
	"errors"
	"bytes"
	"net"
	"testing"
)

func TestEncodeDecodeIPDatagram(t *testing.T) {
	ipPkt := []byte{0x45, 0x00, 0x00, 0x14, 0xde, 0xad, 0xbe, 0xef}
	framed := encodeIPDatagram(ipPkt)
	if len(framed) != len(ipPkt)+1 || framed[0] != 0x00 {
		t.Fatalf("expected context-id 0x00 prefix, got %x", framed)
	}

	decoded, ok := decodeIPDatagram(framed)
	if !ok {
		t.Fatalf("expected valid decode")
	}
	if !bytes.Equal(decoded, ipPkt) {
		t.Fatalf("decoded mismatch: got %x want %x", decoded, ipPkt)
	}

	if _, ok := decodeIPDatagram([]byte{0x01, 0x45, 0x00}); ok {
		t.Fatalf("expected non-zero context-id to be rejected")
	}
	if _, ok := decodeIPDatagram([]byte{0x00}); ok {
		t.Fatalf("expected empty IP payload to be rejected")
	}
}

func TestDatagramCapsuleRoundTripAndChunking(t *testing.T) {
	pkt1 := []byte{0x45, 0x00, 0x00, 0x1c, 0x01, 0x02, 0x03, 0x04}
	pkt2 := []byte{0x45, 0x00, 0x00, 0x20, 0xaa, 0xbb, 0xcc, 0xdd, 0xee}

	stream := append(encodeDatagramCapsule(pkt1), encodeDatagramCapsule(pkt2)...)

	// Simulate partial TCP/HTTP2 frame split right in the middle of pkt2.
	split := len(stream) - 4
	got1, rem := drainDatagramCapsules(stream[:split])
	if len(got1) != 1 || !bytes.Equal(got1[0], pkt1) {
		t.Fatalf("expected pkt1 on first chunk, got %v", got1)
	}
	if len(rem) == 0 {
		t.Fatalf("expected trailing remainder bytes for partial pkt2")
	}

	got2, rem2 := drainDatagramCapsules(append(rem, stream[split:]...))
	if len(got2) != 1 || !bytes.Equal(got2[0], pkt2) {
		t.Fatalf("expected pkt2 on second chunk, got %v", got2)
	}
	if len(rem2) != 0 {
		t.Fatalf("expected empty remainder, got %d bytes", len(rem2))
	}
}

func TestParseTraceBody(t *testing.T) {
	body := "fl=21f100\nh=1.1.1.1\nip=104.28.200.1\ncolo=FRA\nloc=DE\nwarp=on\n"
	res := parseTraceBody(body)
	if res.Warp != "on" || res.IP != "104.28.200.1" || res.Colo != "FRA" || res.Loc != "DE" {
		t.Fatalf("unexpected trace parse result: %+v", res)
	}
}

func TestParseLocalAddresses(t *testing.T) {
	addrs, err := parseLocalAddresses("172.16.0.2/32", "2606:4700:110::2/128")
	if err != nil {
		t.Fatalf("parseLocalAddresses failed: %v", err)
	}
	if len(addrs) != 2 || addrs[0].String() != "172.16.0.2" || addrs[1].String() != "2606:4700:110::2" {
		t.Fatalf("unexpected addresses: %v", addrs)
	}
}

func TestSOCKS5UDPWrapUnwrap(t *testing.T) {
	dst := &net.UDPAddr{IP: net.IPv4(162, 159, 198, 2), Port: 1701}
	payload := []byte("hello-quic")
	wrapped, err := wrapSOCKS5UDPPacket(dst, payload)
	if err != nil {
		t.Fatalf("wrapSOCKS5UDPPacket failed: %v", err)
	}
	src, out, ok := unwrapSOCKS5UDPPacket(wrapped)
	if !ok {
		t.Fatalf("unwrapSOCKS5UDPPacket failed")
	}
	if !src.IP.Equal(dst.IP) || src.Port != dst.Port || !bytes.Equal(out, payload) {
		t.Fatalf("mismatch: src=%v out=%q", src, out)
	}
}

func TestIsLikelyTunnelTimeoutDistinguishesRemoteErrors(t *testing.T) {
	// Errors returned through a live tunnel must NOT be treated as tunnel death.
	for _, msg := range []string{
		"dial tcp 1.2.3.4:443: connect: connection refused",
		"read tcp: connection reset by peer",
		"lookup nonexistent.invalid: no such host",
	} {
		if isLikelyTunnelTimeout(errors.New(msg)) {
			t.Fatalf("expected false for live-tunnel remote error %q", msg)
		}
	}
	// Real timeouts should trigger idle-rx dual-target probe check.
	for _, msg := range []string{
		"dial tcp 1.2.3.4:443: i/o timeout",
		"context deadline exceeded",
	} {
		if !isLikelyTunnelTimeout(errors.New(msg)) {
			t.Fatalf("expected true for timeout error %q", msg)
		}
	}
}
