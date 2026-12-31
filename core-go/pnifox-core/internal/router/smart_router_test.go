package router

import "testing"

func TestSmartRouterClassification(t *testing.T) {
	r := &SmartRouter{
		BypassIran:   true,
		HasCleanExit: true,
	}

	cases := []struct {
		addr string
		want Lane
	}{
		{"bankmellat.ir:443", LaneDirectIR},
		{"www.digikala.com:443", LaneDirectIR},
		{"192.168.1.1:80", LaneDirectIR},
		{"127.0.0.1:8080", LaneDirectIR},
		{"chatgpt.com:443", LaneCleanExit},
		{"api.openai.com:443", LaneCleanExit},
		{"gemini.google.com:443", LaneCleanExit},
		{"claude.ai:443", LaneCleanExit},
		{"open.spotify.com:443", LaneCleanExit},
		{"soundcloud.com:443", LaneCleanExit},
		{"challenges.cloudflare.com:443", LaneCleanExit},
		{"www.amd.com:443", LaneCleanExit},
		{"store.steampowered.com:443", LaneCleanExit},
		{"www.binance.com:443", LaneCleanExit},
		{"www.youtube.com:443", LaneFastTunnel},
		{"instagram.com:443", LaneFastTunnel},
		{"web.telegram.org:443", LaneFastTunnel},
		{"1.1.1.1:443", LaneFastTunnel},
	}

	for _, tc := range cases {
		if got := r.Classify(tc.addr); got != tc.want {
			t.Errorf("Classify(%q) = %s, want %s", tc.addr, got, tc.want)
		}
	}
}

func TestSmartRouterFallbackWhenNoCleanExit(t *testing.T) {
	r := &SmartRouter{
		BypassIran:   true,
		HasCleanExit: false,
	}
	if got := r.Classify("chatgpt.com:443"); got != LaneFastTunnel {
		t.Fatalf("expected LaneFastTunnel when HasCleanExit=false, got %s", got)
	}
}

func TestSmartRouterGlobalCleanExit(t *testing.T) {
	r := &SmartRouter{
		BypassIran:      true,
		HasCleanExit:    true,
		GlobalCleanExit: true,
	}
	if got := r.Classify("www.youtube.com:443"); got != LaneCleanExit {
		t.Fatalf("expected LaneCleanExit in GlobalCleanExit mode, got %s", got)
	}
	if got := r.Classify("browserleaks.com:443"); got != LaneCleanExit {
		t.Fatalf("expected LaneCleanExit for browserleaks.com, got %s", got)
	}
	if got := r.Classify("digikala.com:443"); got != LaneDirectIR {
		t.Fatalf("expected LaneDirectIR for digikala.com even in GlobalCleanExit mode, got %s", got)
	}
}

func TestSmartRouterStrictCleanExitGroup(t *testing.T) {
	r := &SmartRouter{
		BypassIran:            true,
		HasCleanExit:          true,
		GlobalCleanExit:       false,
		ExtraStrictCleanHosts: []string{"custom-ai.example.com"},
	}

	strictTargets := []string{
		"gemini.google.com:443",
		"geminiweb-pa.clients6.google.com:443",
		"robinfrontend-pa.googleapis.com:443",
		"proactivebackend-pa.googleapis.com:443",
		"signaler-pa.googleapis.com:443",
		"aistudio.google.com:443",
		"generativelanguage.googleapis.com:443",
		"custom-ai.example.com:443",
	}
	for _, target := range strictTargets {
		if !r.IsStrictCleanExit(target) {
			t.Fatalf("expected %s to match IsStrictCleanExit", target)
		}
		if target != "custom-ai.example.com:443" {
			if got := r.Classify(target); got != LaneCleanExit {
				t.Fatalf("expected %s to classify as LaneCleanExit, got %s", target, got)
			}
		}
	}

	nonStrictTargets := []string{
		"play.googleapis.com:443",
		"speed.cloudflare.com:443",
		"i.instagram.com:443",
		"149.154.167.91:443",
	}
	for _, target := range nonStrictTargets {
		if r.IsStrictCleanExit(target) {
			t.Fatalf("expected %s NOT to match IsStrictCleanExit", target)
		}
	}
}

func TestIsExplicitCleanExitDistinguishesSanctionedFromGeneralWeb(t *testing.T) {
	r := &SmartRouter{
		BypassIran:      true,
		HasCleanExit:    true,
		GlobalCleanExit: true,
	}
	if !r.IsExplicitCleanExit("gemini.google.com:443") {
		t.Fatalf("expected gemini.google.com to be explicit clean exit")
	}
	if !r.IsExplicitCleanExit("ipleak.net:443") {
		t.Fatalf("expected ipleak.net to be explicit clean exit")
	}
	if r.IsExplicitCleanExit("youtube.com:443") {
		t.Fatalf("expected youtube.com NOT to be explicit clean exit")
	}
	if r.IsExplicitCleanExit("149.154.167.51:443") {
		t.Fatalf("expected raw IP NOT to be explicit clean exit")
	}
}
