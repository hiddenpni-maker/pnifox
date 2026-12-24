package main

import (
	"bytes"
	"encoding/json"
	"strings"
	"testing"
)

func TestTunSafeFramingRoundTrip(t *testing.T) {
	var buf bytes.Buffer
	fw := NewFrameWriter(&buf)
	fr := NewFrameReader(&buf)

	pkt := make([]byte, 32)
	pkt[0] = 4 // WG data type
	pkt[16] = 0xAB
	pkt[31] = 0xCD

	if err := fw.WritePacket(pkt); err != nil {
		t.Fatalf("WritePacket: %v", err)
	}
	out := make([]byte, 64)
	n, err := fr.ReadPacket(out)
	if err != nil {
		t.Fatalf("ReadPacket: %v", err)
	}
	if !bytes.Equal(out[:n], pkt) {
		t.Fatalf("roundtrip mismatch")
	}
}

func TestBuildSingBoxWireGuardConfig(t *testing.T) {
	srv := cachedServer{Name: "NL-FREE#1", Country: "NL", EntryIP: "198.51.100.5", PublicKey: "pubKey=="}
	raw, err := buildSingBoxWireGuardConfig(srv, "privKey==", "127.0.0.1", 41234, 10820, 1280)
	if err != nil {
		t.Fatalf("build config: %v", err)
	}
	s := string(raw)
	var m map[string]any
	if err := json.Unmarshal(raw, &m); err != nil {
		t.Fatalf("invalid json: %v", err)
	}
	if !strings.Contains(s, `"type": "wireguard"`) || !strings.Contains(s, "41234") || !strings.Contains(s, `"system": false`) {
		t.Fatalf("unexpected sing-box config: %s", s)
	}
	if !strings.Contains(s, `"type": "udp"`) || !strings.Contains(s, `"10.2.0.1"`) || !strings.Contains(s, `"detour": "proton-wg"`) {
		t.Fatalf("expected Proton native 10.2.0.1 UDP DNS in stealth/wg config, got: %s", s)
	}
	if !strings.Contains(s, `"ip_version": 6`) || strings.Contains(s, `"::/0"`) || strings.Contains(s, `"ip_is_private"`) {
		t.Fatalf("expected IPv4-only allowed_ips, IPv6 reject, and no ip_is_private leak, got: %s", s)
	}
	if !strings.Contains(s, `"10.2.0.1/32"`) {
		t.Fatalf("expected explicit 10.2.0.1/32 route rule to proton-wg, got: %s", s)
	}
}

func TestTunSafeFramingMultiPacketDataMode(t *testing.T) {
	var buf bytes.Buffer
	fw := NewFrameWriter(&buf)
	fr := NewFrameReader(&buf)

	type sample struct {
		pkt    []byte
		wantFT byte
	}
	var samples []sample
	hsInit := make([]byte, 148)
	hsInit[0] = 1
	samples = append(samples, sample{pkt: hsInit, wantFT: tunSafeNormalType})

	hsResp := make([]byte, 92)
	hsResp[0] = 2
	samples = append(samples, sample{pkt: hsResp, wantFT: tunSafeNormalType})

	for _, seq := range []uint64{0, 1, 2, 5, 6} {
		pkt := make([]byte, 32+int(seq)*16)
		pkt[0] = 4 // WG transport data type
		pkt[4] = 0xAA
		pkt[5] = 0xBB
		pkt[8] = byte(seq) // little-endian counter
		pkt[len(pkt)-1] = byte(0x50 + seq)
		wantFT := tunSafeDataType
		if seq == 0 || seq == 5 {
			wantFT = tunSafeNormalType
		}
		samples = append(samples, sample{pkt: pkt, wantFT: wantFT})
	}
	for i, sm := range samples {
		ft, err := fw.WritePacketWithMeta(sm.pkt)
		if err != nil {
			t.Fatalf("WritePacketWithMeta #%d: %v", i, err)
		}
		if ft != sm.wantFT {
			t.Fatalf("sample #%d frameType=%d want=%d", i, ft, sm.wantFT)
		}
	}
	out := make([]byte, 2048)
	for i, sm := range samples {
		n, ft, err := fr.ReadPacketWithMeta(out)
		if err != nil {
			t.Fatalf("ReadPacketWithMeta #%d: %v", i, err)
		}
		if ft != sm.wantFT {
			t.Fatalf("recv sample #%d frameType=%d want=%d", i, ft, sm.wantFT)
		}
		if !bytes.Equal(out[:n], sm.pkt) {
			t.Fatalf("sample #%d mismatch:\n got=%x\nwant=%x", i, out[:n], sm.pkt)
		}
	}
}
func TestBuildSingBoxWarpWGConfig(t *testing.T) {
	srv := cachedServer{Name: "NL#958", Country: "NL", EntryIP: "23.109.47.201", WGIP: "23.109.47.202", WGPort: 51820, PublicKey: "pubKey=="}
	raw14, err := buildSingBoxWarpWGConfig(srv, "privKey==", 10850, 10820, 1080, "v14")
	if err != nil {
		t.Fatalf("v14 config: %v", err)
	}
	s14 := string(raw14)
	if !strings.Contains(s14, `"detour": "warp-socks"`) || !strings.Contains(s14, `"udp_fragment": true`) || !strings.Contains(s14, `"type": "udp"`) || !strings.Contains(s14, `"10.2.0.1"`) || !strings.Contains(s14, `"system": false`) || strings.Contains(s14, `"::/0"`) {
		t.Fatalf("unexpected v14 warp-wg config: %s", s14)
	}
	raw11, err := buildSingBoxWarpWGConfig(srv, "privKey==", 10862, 10820, 1180, "v11")
	if err != nil {
		t.Fatalf("v11 config: %v", err)
	}
	if !strings.Contains(string(raw11), `"address": "udp://10.2.0.1"`) || !strings.Contains(string(raw11), `10862`) {
		t.Fatalf("unexpected v11 warp-wg config: %s", string(raw11))
	}
}