package masque

import (
	"path/filepath"
	"testing"
	"time"
)

func TestGatewayCacheSaveAndLoad(t *testing.T) {
	cachePath := filepath.Join(t.TempDir(), "gw-cache.json")
	if err := SaveGatewayCache(cachePath, "162.159.199.2:500", "h3"); err != nil {
		t.Fatalf("SaveGatewayCache failed: %v", err)
	}
	entry, ok := LoadGatewayCache(cachePath, DefaultGatewayCacheTTL)
	if !ok || entry == nil {
		t.Fatalf("expected valid cached entry")
	}
	if entry.Endpoint != "162.159.199.2:500" || entry.Transport != "h3" {
		t.Fatalf("unexpected cached entry: %+v", entry)
	}
	if _, ok := LoadGatewayCache(cachePath, 1*time.Nanosecond); ok {
		// Sleep briefly to guarantee expiry on fast clocks
		time.Sleep(2 * time.Millisecond)
		if _, ok2 := LoadGatewayCache(cachePath, 1*time.Nanosecond); ok2 {
			t.Fatalf("expected expired cache entry to be rejected")
		}
	}
}
