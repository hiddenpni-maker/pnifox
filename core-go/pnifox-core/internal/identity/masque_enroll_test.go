package identity

import (
	"context"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"

	"ir.pnifox/pnifox-core/internal/antidpi"
)

func TestExtractECDSAPublicKeySPKIB64(t *testing.T) {
	_, _, keyPEM, _, err := GenerateLocalKeyMaterial()
	if err != nil {
		t.Fatalf("GenerateLocalKeyMaterial failed: %v", err)
	}
	pubB64, err := ExtractECDSAPublicKeySPKIB64(keyPEM)
	if err != nil {
		t.Fatalf("ExtractECDSAPublicKeySPKIB64 failed: %v", err)
	}
	if len(pubB64) < 60 {
		t.Fatalf("unexpectedly short SPKI base64: %q", pubB64)
	}
}

func TestEnrollMasqueSuccess(t *testing.T) {
	_, _, keyPEM, certPEM, err := GenerateLocalKeyMaterial()
	if err != nil {
		t.Fatalf("GenerateLocalKeyMaterial failed: %v", err)
	}

	var gotAuth, gotMethod, gotPath string
	var gotBody map[string]any

	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		gotAuth = r.Header.Get("Authorization")
		gotMethod = r.Method
		gotPath = r.URL.Path
		_ = json.NewDecoder(r.Body).Decode(&gotBody)

		w.Header().Set("Content-Type", "application/json")
		_, _ = w.Write([]byte(`{
			"config": {
				"interface": {
					"addresses": {
						"v4": "172.16.0.2",
						"v6": "2606:4700:110::2"
					}
				},
				"peers": [{
					"public_key": "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEFAKEPEERKEY",
					"endpoint": {
						"v4": "162.159.198.1:0",
						"host": "engage.cloudflareclient.com:2408"
					}
				}]
			}
		}`))
	}))
	defer srv.Close()

	baseID := &Identity{
		DeviceID:      "dev-1234",
		Token:         "tok-secret",
		MasqueKeyPEM:  keyPEM,
		MasqueCertPEM: certPEM,
	}

	enrolled, err := EnrollMasque(context.Background(), srv.URL, baseID, antidpi.FragmentConfig{Enabled: false})
	if err != nil {
		t.Fatalf("EnrollMasque failed: %v", err)
	}

	if gotMethod != http.MethodPatch {
		t.Fatalf("expected PATCH, got %s", gotMethod)
	}
	if gotPath != "/reg/dev-1234" {
		t.Fatalf("unexpected path: %s", gotPath)
	}
	if gotAuth != "Bearer tok-secret" {
		t.Fatalf("unexpected auth header: %s", gotAuth)
	}
	if gotBody["key_type"] != "secp256r1" || gotBody["tunnel_type"] != "masque" {
		t.Fatalf("unexpected enroll payload: %+v", gotBody)
	}
	if !enrolled.MasqueEnrolled {
		t.Fatalf("expected MasqueEnrolled=true")
	}
	if enrolled.MasqueEndpoint != "162.159.198.1:443" {
		t.Fatalf("expected port 0 normalized to 443, got %s", enrolled.MasqueEndpoint)
	}
	if !strings.HasPrefix(enrolled.MasquePeerPubKey, "MFkwEwYHKoZIzj0") {
		t.Fatalf("unexpected peer pubkey: %s", enrolled.MasquePeerPubKey)
	}
	if enrolled.IPv4 != "172.16.0.2" {
		t.Fatalf("unexpected ipv4: %s", enrolled.IPv4)
	}
}
