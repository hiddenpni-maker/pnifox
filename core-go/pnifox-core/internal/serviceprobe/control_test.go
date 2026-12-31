package serviceprobe

import (
	"context"
	"encoding/json"
	"net"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestControlAPIAuthAndOverrideCycle(t *testing.T) {
	cat, err := LoadDefaultCatalog()
	if err != nil {
		t.Fatal(err)
	}
	noopDial := func(ctx context.Context, network, addr string) (net.Conn, error) { return nil, nil }
	eng := NewEngine(cat, ModeActive, []ExitSpec{
		{Name: "psiphon", Dial: noopDial},
		{Name: "opera", Dial: noopDial},
	})
	handler := eng.ControlHandler("super-secret-token")

	// 1. Missing Bearer token -> 401
	req1 := httptest.NewRequest(http.MethodGet, "/status", nil)
	rec1 := httptest.NewRecorder()
	handler.ServeHTTP(rec1, req1)
	if rec1.Code != http.StatusUnauthorized {
		t.Fatalf("expected 401 without token, got %d", rec1.Code)
	}

	// 2. Valid Bearer token -> 200 JSON status
	req2 := httptest.NewRequest(http.MethodGet, "/status", nil)
	req2.Header.Set("Authorization", "Bearer super-secret-token")
	rec2 := httptest.NewRecorder()
	handler.ServeHTTP(rec2, req2)
	if rec2.Code != http.StatusOK {
		t.Fatalf("expected 200 with valid token, got %d", rec2.Code)
	}
	var snap StatusSnapshot
	if err := json.Unmarshal(rec2.Body.Bytes(), &snap); err != nil {
		t.Fatalf("invalid status json: %v", err)
	}
	if len(snap.Services) == 0 {
		t.Fatal("expected non-empty services in snapshot")
	}

	// 3. POST /override?service=ai_google&exit=next&ttl_min=90 cycles psiphon -> opera
	req3 := httptest.NewRequest(http.MethodPost, "/override?service=ai_google&exit=next&ttl_min=90", nil)
	req3.Header.Set("Authorization", "Bearer super-secret-token")
	rec3 := httptest.NewRecorder()
	handler.ServeHTTP(rec3, req3)
	if rec3.Code != http.StatusOK {
		t.Fatalf("expected 200 on override, got %d: %s", rec3.Code, rec3.Body.String())
	}
	chosen, selErr := eng.SelectExit("ai_google")
	if selErr != nil || chosen != "opera" {
		t.Fatalf("expected ai_google pinned to opera, got %q err=%v", chosen, selErr)
	}
	_ = time.Now()
}
