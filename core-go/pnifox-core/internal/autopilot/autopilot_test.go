package autopilot

import (
	"testing"
	"time"
)

func TestSelectStrategyDetectsSNIDPI(t *testing.T) {
	diag := SelectStrategy(false, true, false, 0, 140*time.Millisecond)
	if diag.Strategy != StrategyRecordSplitStrong {
		t.Fatalf("expected %s, got %s", StrategyRecordSplitStrong, diag.Strategy)
	}
	if !diag.FragConfig.TLSRecordSplit || diag.PreWarmTTL != 9*time.Second {
		t.Fatalf("expected aggressive TLSRecordSplit + 9s PreWarmTTL")
	}
}

func TestSelectStrategyDetectsUDPRestriction(t *testing.T) {
	diag := SelectStrategy(true, true, false, 90*time.Millisecond, 100*time.Millisecond)
	if diag.Strategy != StrategyPreFreezeRotate {
		t.Fatalf("expected %s, got %s", StrategyPreFreezeRotate, diag.Strategy)
	}
}

func TestSelectStrategyHealthyNetwork(t *testing.T) {
	diag := SelectStrategy(true, true, true, 70*time.Millisecond, 80*time.Millisecond)
	if diag.Strategy != StrategyRecordSplitLight {
		t.Fatalf("expected %s, got %s", StrategyRecordSplitLight, diag.Strategy)
	}
}

func TestSelectStrategyDirectOnlyDisablesFragmentation(t *testing.T) {
	d := SelectStrategy(true, false, true, 120*time.Millisecond, 0)
	if d.Strategy != StrategyDirectFast {
		t.Fatalf("expected StrategyDirectFast, got %s", d.Strategy)
	}
	if d.FragConfig.Enabled {
		t.Fatalf("expected FragConfig.Enabled=false when direct TLS succeeds and split fails")
	}
}
