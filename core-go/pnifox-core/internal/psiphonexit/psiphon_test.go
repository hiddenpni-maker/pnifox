package psiphonexit

import "testing"

func TestContainsRegion(t *testing.T) {
	regions := []string{"AT", "BE", "CA", "CH", "CZ", "DE", "DK", "ES", "FI", "FR", "GB", "IN", "IT", "JP", "NL", "NO", "PL", "RO", "SE", "SG", "US"}
	if !containsRegion(regions, "") {
		t.Fatalf("expected empty region to match")
	}
	if !containsRegion(regions, "de") {
		t.Fatalf("expected lowercase de to match DE")
	}
	if !containsRegion(regions, " US ") {
		t.Fatalf("expected trimmed US to match")
	}
	if containsRegion(regions, "TR") {
		t.Fatalf("did not expect TR to match core Psiphon region list")
	}
	if containsRegion(regions, "AE") {
		t.Fatalf("did not expect AE to match core Psiphon region list")
	}
}
