package masque

import (
	"testing"

	"ir.pnifox/pnifox-core/internal/identity"
)

func TestDefaultMiMIdentityPath(t *testing.T) {
	cases := []struct {
		in   string
		want string
	}{
		{"", "pnifox-identity-mim.json"},
		{"pnifox-identity.json", "pnifox-identity-mim.json"},
		{"/tmp/warp.JSON", "/tmp/warp-mim.json"},
		{"/tmp/myid", "/tmp/myid-mim.json"},
	}
	for _, tc := range cases {
		if got := DefaultMiMIdentityPath(tc.in); got != tc.want {
			t.Errorf("DefaultMiMIdentityPath(%q) = %q, want %q", tc.in, got, tc.want)
		}
	}
}

func TestDefaultMiMConfig(t *testing.T) {
	id := &identity.Identity{DeviceID: "dev-1"}
	cfg := DefaultMiMConfig(id, nil, "", "", nil)
	if cfg.Transport != "h3" {
		t.Fatalf("Transport = %q, want h3", cfg.Transport)
	}
	if cfg.MTU != DefaultMiMMTU {
		t.Fatalf("MTU = %d, want %d", cfg.MTU, DefaultMiMMTU)
	}
	if cfg.SNI != identity.DefaultMasqueSNI {
		t.Fatalf("SNI = %q, want %q", cfg.SNI, identity.DefaultMasqueSNI)
	}
	if cfg.STUNPreamble.Enabled {
		t.Fatalf("STUNPreamble.Enabled should be false for inner MiM tunnel")
	}
	if cfg.Endpoint == "" {
		t.Fatalf("Endpoint should default to non-empty Cloudflare MASQUE edge")
	}
}
