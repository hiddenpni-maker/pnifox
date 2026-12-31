package identity

import (
	"path/filepath"
	"testing"
	"time"
)

func TestGenerateSaveLoadResetIdentity(t *testing.T) {
	wgPriv, wgPub, mKey, mCert, err := GenerateLocalKeyMaterial()
	if err != nil {
		t.Fatalf("GenerateLocalKeyMaterial failed: %v", err)
	}
	id := &Identity{
		DeviceID:        "test-device-1234",
		Token:           "secret-token",
		AccountType:     "free",
		WGPrivateKey:    wgPriv,
		WGPublicKey:     wgPub,
		MasqueKeyPEM:    mKey,
		MasqueCertPEM:   mCert,
		IPv4:            "172.16.0.2",
		IPv6:            "2606:4700:110::2",
		EndpointHost:    "engage.cloudflareclient.com:2408",
		RegisteredAtUTC: time.Now().UTC(),
	}
	if _, err := id.TLSCertificate(); err != nil {
		t.Fatalf("TLSCertificate parse failed: %v", err)
	}

	path := filepath.Join(t.TempDir(), "pnifox-identity.json")
	if err := Save(path, id); err != nil {
		t.Fatalf("Save failed: %v", err)
	}
	loaded, err := Load(path)
	if err != nil {
		t.Fatalf("Load failed: %v", err)
	}
	if loaded.DeviceID != id.DeviceID || loaded.WGPublicKey != id.WGPublicKey {
		t.Fatalf("loaded identity mismatch")
	}
	if err := Reset(path); err != nil {
		t.Fatalf("Reset failed: %v", err)
	}
	if _, err := Load(path); err == nil {
		t.Fatalf("expected error after Reset")
	}
}

func TestRejectionDetection(t *testing.T) {
	if !IsRejectionStatus(400) || !IsRejectionStatus(401) || !IsRejectionStatus(403) {
		t.Fatalf("expected 400/401/403 to be treated as identity rejections")
	}
	if IsRejectionStatus(200) {
		t.Fatalf("200 should not be treated as rejection")
	}
	if !IsRejectionMessage("peer closed: code=0x102 app=true") {
		t.Fatalf("expected 0x102 to trigger identity rejection")
	}
}
