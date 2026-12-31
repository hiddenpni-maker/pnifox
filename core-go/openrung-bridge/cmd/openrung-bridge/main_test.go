package main

import (
	"encoding/json"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"github.com/openrung/openrung/brokerapi"
)

func TestDeviceKeyPersistence(t *testing.T) {
	dir := t.TempDir()
	keyPath := filepath.Join(dir, "device.pem")
	k1, err := loadOrCreateDeviceKey(keyPath)
	if err != nil {
		t.Fatalf("create key: %v", err)
	}
	k2, err := loadOrCreateDeviceKey(keyPath)
	if err != nil {
		t.Fatalf("reload key: %v", err)
	}
	if k1.D.Cmp(k2.D) != 0 {
		t.Fatalf("reloaded key does not match persisted key")
	}
}

func TestBuildXrayConfig(t *testing.T) {
	rel := brokerapi.RelayDescriptor{
		ID:               "rel-1",
		Label:            "loyal-ibex",
		PublicHost:       "203.0.113.10",
		PublicPort:       443,
		ClientID:         "11111111-2222-3333-4444-555555555555",
		RealityPublicKey: "test-pub-key",
		ShortID:          "abcd1234",
		ServerName:       "www.example.com",
		Flow:             brokerapi.FlowVision,
	}
	raw, err := buildXrayConfig(rel, "127.0.0.1", 45123, 10820, 10821)
	if err != nil {
		t.Fatalf("buildXrayConfig: %v", err)
	}
	var parsed map[string]any
	if err := json.Unmarshal(raw, &parsed); err != nil {
		t.Fatalf("invalid json: %v", err)
	}
	inbounds := parsed["inbounds"].([]any)
	if len(inbounds) != 2 {
		t.Fatalf("expected 2 inbounds (socks+http), got %d", len(inbounds))
	}
	text := string(raw)
	if !strings.Contains(text, `"domainStrategy": "AsIs"`) {
		t.Fatalf("expected domainStrategy AsIs to prevent ISP DNS poisoning bypass")
	}
	if strings.Contains(text, "geoip:private") {
		t.Fatalf("unexpected geoip:private dependency in xray config")
	}
	if !strings.Contains(text, "127.0.0.0/8") {
		t.Fatalf("expected explicit RFC1918 direct rule")
	}
	if !strings.Contains(text, `"bufferSize": 32`) {
		t.Fatalf("expected 32KB BDP bufferSize in policy")
	}
}

func TestBuildXrayConfigPoolLeastPing(t *testing.T) {
	makeTarget := func(id, ip string) xrayTarget {
		return xrayTarget{
			relay: brokerapi.RelayDescriptor{
				ID:               id,
				PublicHost:       ip,
				PublicPort:       443,
				ClientID:         "11111111-2222-3333-4444-555555555555",
				RealityPublicKey: "test-pub-key",
				ShortID:          "abcd1234",
				ServerName:       "www.example.com",
				Flow:             brokerapi.FlowVision,
			},
			host: ip,
			port: 443,
		}
	}
	targets := []xrayTarget{
		makeTarget("r1", "203.0.113.1"),
		makeTarget("r2", "203.0.113.2"),
		makeTarget("r3", "203.0.113.3"),
	}
	raw, err := buildXrayConfigPool(targets, 10820, 0)
	if err != nil {
		t.Fatalf("buildXrayConfigPool: %v", err)
	}
	text := string(raw)
	if !strings.Contains(text, `"type": "leastPing"`) {
		t.Fatalf("expected leastPing balancer strategy")
	}
	if !strings.Contains(text, `"fallbackTag": "openrung-out-0"`) {
		t.Fatalf("expected fallbackTag openrung-out-0 so startup traffic never fails with empty tag")
	}
	if !strings.Contains(text, `"balancerTag": "openrung-pool"`) {
		t.Fatalf("expected openrung-pool balancerTag rule")
	}
	if !strings.Contains(text, `"openrung-out-2"`) {
		t.Fatalf("expected pooled outbound tags")
	}
}

func TestBuildWSSBrokerURLsExcludesUnboundFronts(t *testing.T) {
	candidates := brokerapi.BrokerCandidates("")
	urls := buildWSSBrokerURLs("https://broker.openrung.org", candidates.URLs)
	if len(urls) == 0 {
		t.Fatalf("expected at least one exact-TLS broker URL")
	}
	seen := make(map[string]bool, len(urls))
	for _, u := range urls {
		if brokerapi.EndpointUnboundBrokerFront(u) {
			t.Fatalf("unbound broker front %q must not be included for WSS tickets", u)
		}
		if seen[u] {
			t.Fatalf("duplicate broker URL %q", u)
		}
		seen[u] = true
	}
}

func TestCorruptDeviceKeyNotOverwritten(t *testing.T) {
	dir := t.TempDir()
	keyPath := filepath.Join(dir, "corrupt.pem")
	if err := os.WriteFile(keyPath, []byte("not-a-valid-pem"), 0o600); err != nil {
		t.Fatalf("seed corrupt key: %v", err)
	}
	if _, err := loadOrCreateDeviceKey(keyPath); err == nil {
		t.Fatalf("expected error for corrupt device key, got nil")
	}
	after, err := os.ReadFile(keyPath)
	if err != nil || string(after) != "not-a-valid-pem" {
		t.Fatalf("corrupt device key must not be overwritten")
	}
}

func TestValidateBrokerAndWSSTicketURLs(t *testing.T) {
	if _, err := validateBrokerOverride("http://broker.openrung.org"); err == nil {
		t.Fatalf("expected http:// broker to be rejected")
	}
	if _, err := validateBrokerOverride("https://127.0.0.1:8443"); err == nil {
		t.Fatalf("expected loopback broker to be rejected")
	}
	if _, err := validateBrokerOverride("https://broker.openrung.org"); err != nil {
		t.Fatalf("expected valid https broker, got %v", err)
	}
	if err := validateWSSTicketURL("ws://cdn.example.com/ws"); err == nil {
		t.Fatalf("expected ws:// ticket URL to be rejected")
	}
	if err := validateWSSTicketURL("wss://169.254.169.254/latest"); err == nil {
		t.Fatalf("expected link-local WSS ticket URL to be rejected")
	}
	if err := validateWSSTicketURL("wss://cdn.example.com/ws"); err != nil {
		t.Fatalf("expected valid wss:// ticket URL, got %v", err)
	}
}

func TestBuildXrayConfigPoolValidationAndTCPOnly(t *testing.T) {
	rel := brokerapi.RelayDescriptor{
		ID:               "rel-1",
		PublicHost:       "203.0.113.10",
		PublicPort:       443,
		ClientID:         "11111111-2222-3333-4444-555555555555",
		RealityPublicKey: "test-pub-key",
		ShortID:          "abcd1234",
		ServerName:       "www.example.com",
	}
	if _, err := buildXrayConfig(rel, "203.0.113.10", 443, 0, 0); err == nil {
		t.Fatalf("expected invalid socksPort 0 to fail")
	}
	if _, err := buildXrayConfig(rel, "203.0.113.10", 443, 10822, 10822); err == nil {
		t.Fatalf("expected colliding httpPort == socksPort to fail")
	}
	raw, err := buildXrayConfig(rel, "203.0.113.10", 443, 10822, 0)
	if err != nil {
		t.Fatalf("unexpected error: %v", err)
	}
	text := string(raw)
	if !strings.Contains(text, `"udp": false`) {
		t.Fatalf("expected socks-in udp=false for TCP-only OpenRung relays")
	}
	if !strings.Contains(text, "169.254.0.0/16") || !strings.Contains(text, "fe80::/10") {
		t.Fatalf("expected link-local CIDRs in direct bypass rule")
	}
}
