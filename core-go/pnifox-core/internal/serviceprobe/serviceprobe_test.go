package serviceprobe

import (
	"context"
	"net"
	"net/http"
	"net/http/httptest"
	"testing"
	"time"
)

func TestDefaultCatalogLoadsAndPolicies(t *testing.T) {
	cat, err := LoadDefaultCatalog()
	if err != nil {
		t.Fatalf("LoadDefaultCatalog failed: %v", err)
	}
	if svc := cat.MatchService("robinfrontend-pa.googleapis.com:443"); svc == nil || svc.ID != "ai_google" {
		t.Fatalf("expected ai_google, got %+v", svc)
	}
	if svc := cat.MatchService("api.binance.com:443"); svc == nil || svc.ID != "finance_strict" || svc.Probe.Type != "none" || !svc.DisableAutoSwitch {
		t.Fatalf("expected finance_strict with probe.type=none & DisableAutoSwitch, got %+v", svc)
	}
	if svc := cat.MatchService("149.154.167.91:443"); svc == nil || svc.ID != "telegram_raw" || svc.OnAllFail != "fallback_fast" {
		t.Fatalf("expected telegram_raw with fallback_fast, got %+v", svc)
	}
}

func TestCatalogRejectsURLInExitNames(t *testing.T) {
	badJSON := []byte(`{
		"version": 2,
		"services": [{
			"id": "ai_google",
			"domain_suffixes": ["gemini.google.com"],
			"probe": {"type": "tcp", "target": "1.1.1.1:443"},
			"prefer_exits": ["http://127.0.0.1:9999"],
			"bootstrap_exit": "psiphon",
			"on_all_fail": "fail_closed"
		}]
	}`)
	if _, err := ParseCatalog(badJSON); err == nil {
		t.Fatal("expected ParseCatalog to reject URL in prefer_exits")
	}
}

func TestThreeStateVerdicts(t *testing.T) {
	directDial := func(ctx context.Context, network, addr string) (net.Conn, error) {
		var d net.Dialer
		return d.DialContext(ctx, network, addr)
	}

	// 1. Google /sorry redirect -> INCONCLUSIVE (NOT BLOCKED!)
	sorrySrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Location", "https://www.google.com/sorry/index?continue=https://gemini.google.com/app")
		w.WriteHeader(http.StatusFound)
	}))
	defer sorrySrv.Close()

	svcSorry := &ServiceRule{
		ID: "ai_google",
		Probe: ProbeSpec{
			Type:                         "http",
			Method:                       "GET",
			URL:                          sorrySrv.URL,
			TimeoutMs:                    2000,
			ExpectStatus:                 []int{200},
			InconclusiveLocationContains: []string{"/sorry"},
		},
	}
	res := ProbeServiceOnExit(context.Background(), svcSorry, ExitSpec{Name: "psiphon", Dial: directDial}, "172.235.167.0/24")
	if res.Verdict != VerdictInconclusive {
		t.Fatalf("expected INCONCLUSIVE for /sorry redirect, got %+v", res)
	}

	// 2. Cloudflare cf-mitigated: challenge -> INCONCLUSIVE
	cfSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("cf-mitigated", "challenge")
		w.WriteHeader(http.StatusForbidden)
	}))
	defer cfSrv.Close()

	svcCF := &ServiceRule{
		ID: "ai_other",
		Probe: ProbeSpec{
			Type:         "http",
			Method:       "GET",
			URL:          cfSrv.URL,
			TimeoutMs:    2000,
			RejectStatus: []int{403},
		},
	}
	resCF := ProbeServiceOnExit(context.Background(), svcCF, ExitSpec{Name: "psiphon", Dial: directDial}, "172.235.167.0/24")
	if resCF.Verdict != VerdictInconclusive {
		t.Fatalf("expected INCONCLUSIVE for cf-mitigated: challenge, got %+v", resCF)
	}

	// 3. Anthropic 401 (no key, region allowed) -> PASS; 403 -> BLOCKED
	anthSrv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusUnauthorized)
	}))
	defer anthSrv.Close()

	svcAnth := &ServiceRule{
		ID: "ai_anthropic",
		Probe: ProbeSpec{
			Type:         "http",
			Method:       "GET",
			URL:          anthSrv.URL,
			TimeoutMs:    2000,
			ExpectStatus: []int{401, 200},
			RejectStatus: []int{403, 451},
		},
	}
	resAnth := ProbeServiceOnExit(context.Background(), svcAnth, ExitSpec{Name: "psiphon", Dial: directDial}, "172.235.167.0/24")
	if resAnth.Verdict != VerdictPass {
		t.Fatalf("expected PASS for Anthropic 401, got %+v", resAnth)
	}
}

func TestSlash24KeyingAndInconclusiveDoesNotSwitch(t *testing.T) {
	cat, err := LoadDefaultCatalog()
	if err != nil {
		t.Fatal(err)
	}
	fakeNow := time.Date(2026, 12, 12, 12, 0, 0, 0, time.UTC)
	noopDial := func(ctx context.Context, network, addr string) (net.Conn, error) { return nil, nil }

	eng := NewEngine(cat, ModeActive, []ExitSpec{
		{Name: "opera", Dial: noopDial},
		{Name: "psiphon", Dial: noopDial},
	})
	eng.Now = func() time.Time { return fakeNow }
	eng.SetExitHealth("opera", ExitHealth{State: StateReady, ExitIP: "77.111.246.10"})
	eng.SetExitHealth("psiphon", ExitHealth{State: StateReady, ExitIP: "172.235.167.87"})

	// Opera 77.111.246.0/24 is BLOCKED on dev_sanctioned; psiphon PASSES
	eng.RecordProbeOutcome("dev_sanctioned", "opera", ProbeResult{Verdict: VerdictBlocked, ExitSlash24: "77.111.246.0/24", CheckedAt: fakeNow})
	eng.RecordProbeOutcome("dev_sanctioned", "psiphon", ProbeResult{Verdict: VerdictPass, ExitSlash24: "172.235.167.0/24", CheckedAt: fakeNow})

	ex, err := eng.SelectExit("dev_sanctioned")
	if err != nil || ex != "psiphon" {
		t.Fatalf("expected psiphon, got %q err=%v", ex, err)
	}

	// INCONCLUSIVE on psiphon must NOT drop psiphon!
	eng.RecordProbeOutcome("dev_sanctioned", "psiphon", ProbeResult{Verdict: VerdictInconclusive, ExitSlash24: "172.235.167.0/24", CheckedAt: fakeNow.Add(1 * time.Minute)})
	ex, err = eng.SelectExit("dev_sanctioned")
	if err != nil || ex != "psiphon" {
		t.Fatalf("INCONCLUSIVE must not switch away from psiphon, got %q err=%v", ex, err)
	}

	// Opera rotates to a brand-new /24 (77.111.247.0/24) and passes 3 times after min_stick_sec
	eng.SetExitHealth("opera", ExitHealth{State: StateReady, ExitIP: "77.111.247.80"})
	fakeNow = fakeNow.Add(35 * time.Minute)
	for i := 0; i < 3; i++ {
		eng.RecordProbeOutcome("dev_sanctioned", "opera", ProbeResult{Verdict: VerdictPass, ExitSlash24: "77.111.247.0/24", CheckedAt: fakeNow})
	}
	ex, err = eng.SelectExit("dev_sanctioned")
	if err != nil || ex != "opera" {
		t.Fatalf("expected promotion to opera on new /24 after hysteresis, got %q err=%v", ex, err)
	}
}
