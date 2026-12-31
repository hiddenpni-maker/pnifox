package serviceprobe

import (
	_ "embed"
	"encoding/json"
	"fmt"
	"net"
	"os"
	"regexp"
	"strings"
)

//go:embed default_probes.json
var defaultProbesJSON []byte

var validExitNameRe = regexp.MustCompile(`^[a-z0-9][a-z0-9_-]{0,31}$`)

// ProbeCatalog defines service groups and per-service capability probes.
// Security invariant: JSON may ONLY reference named exits configured locally via CLI;
// it must NEVER specify or inject proxy URLs.
type ProbeCatalog struct {
	Version                  int           `json:"version"`
	CacheTTLSec              int           `json:"cache_ttl_sec"`
	MinStickSec              int           `json:"min_stick_sec"`
	PromoteConsecutivePasses int           `json:"promote_consecutive_passes"`
	Services                 []ServiceRule `json:"services"`
}

type ServiceRule struct {
	ID                string    `json:"id"`
	DomainSuffixes    []string  `json:"domain_suffixes,omitempty"`
	CIDRs             []string  `json:"cidrs,omitempty"`
	Probe             ProbeSpec `json:"probe"`
	PreferExits       []string  `json:"prefer_exits"`
	BootstrapExit     string    `json:"bootstrap_exit"`
	OnAllFail         string    `json:"on_all_fail"` // "fail_closed" | "fallback_fast"
	DisableAutoSwitch bool      `json:"disable_auto_switch,omitempty"`

	parsedNets []*net.IPNet
	normSuffix []string
}

type ProbeSpec struct {
	Type                         string   `json:"type"` // "http" | "tcp" | "none"
	Method                       string   `json:"method,omitempty"`
	URL                          string   `json:"url,omitempty"`
	Target                       string   `json:"target,omitempty"`
	TimeoutMs                    int      `json:"timeout_ms,omitempty"`
	MaxBodyBytes                 int      `json:"max_body_bytes,omitempty"`
	ExpectStatus                 []int    `json:"expect_status,omitempty"`
	RejectStatus                 []int    `json:"reject_status,omitempty"`
	InconclusiveLocationContains []string `json:"inconclusive_location_contains,omitempty"`
	RejectLocationContains       []string `json:"reject_location_contains,omitempty"`
	RejectBodyContains           []string `json:"reject_body_contains,omitempty"`
}

func LoadDefaultCatalog() (*ProbeCatalog, error) {
	return ParseCatalog(defaultProbesJSON)
}

func LoadCatalogFromFile(path string) (*ProbeCatalog, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return nil, fmt.Errorf("read service probes %q: %w", path, err)
	}
	return ParseCatalog(raw)
}

func ParseCatalog(raw []byte) (*ProbeCatalog, error) {
	var cat ProbeCatalog
	if err := json.Unmarshal(raw, &cat); err != nil {
		return nil, fmt.Errorf("parse service probes json: %w", err)
	}
	if cat.CacheTTLSec <= 0 {
		cat.CacheTTLSec = 14400
	}
	if cat.MinStickSec <= 0 {
		cat.MinStickSec = 1800
	}
	if cat.PromoteConsecutivePasses <= 0 {
		cat.PromoteConsecutivePasses = 3
	}
	seenIDs := make(map[string]struct{}, len(cat.Services))
	for i := range cat.Services {
		svc := &cat.Services[i]
		svc.ID = strings.TrimSpace(svc.ID)
		if !validExitNameRe.MatchString(svc.ID) {
			return nil, fmt.Errorf("invalid service id %q", svc.ID)
		}
		if _, dup := seenIDs[svc.ID]; dup {
			return nil, fmt.Errorf("duplicate service id %q", svc.ID)
		}
		seenIDs[svc.ID] = struct{}{}

		if len(svc.PreferExits) == 0 {
			return nil, fmt.Errorf("service %q has empty prefer_exits", svc.ID)
		}
		for _, ex := range svc.PreferExits {
			if !validExitNameRe.MatchString(ex) {
				return nil, fmt.Errorf("service %q has invalid exit name %q (URLs are forbidden in probe catalog)", svc.ID, ex)
			}
		}
		if svc.BootstrapExit != "" && !validExitNameRe.MatchString(svc.BootstrapExit) {
			return nil, fmt.Errorf("service %q has invalid bootstrap_exit %q", svc.ID, svc.BootstrapExit)
		}
		switch svc.OnAllFail {
		case "", "fail_closed":
			svc.OnAllFail = "fail_closed"
		case "fallback_fast":
		default:
			return nil, fmt.Errorf("service %q has invalid on_all_fail %q", svc.ID, svc.OnAllFail)
		}
		switch strings.ToLower(strings.TrimSpace(svc.Probe.Type)) {
		case "", "none":
			svc.Probe.Type = "none"
		case "http", "tcp":
			svc.Probe.Type = strings.ToLower(strings.TrimSpace(svc.Probe.Type))
		default:
			return nil, fmt.Errorf("service %q has invalid probe type %q", svc.ID, svc.Probe.Type)
		}

		for _, sfx := range svc.DomainSuffixes {
			clean := strings.TrimPrefix(strings.ToLower(strings.TrimSpace(sfx)), ".")
			if clean != "" {
				svc.normSuffix = append(svc.normSuffix, clean)
			}
		}
		for _, cidr := range svc.CIDRs {
			_, ipNet, err := net.ParseCIDR(strings.TrimSpace(cidr))
			if err != nil {
				return nil, fmt.Errorf("service %q invalid cidr %q: %w", svc.ID, cidr, err)
			}
			svc.parsedNets = append(svc.parsedNets, ipNet)
		}
		if svc.Probe.TimeoutMs <= 0 {
			svc.Probe.TimeoutMs = 5000
		}
		if svc.Probe.MaxBodyBytes <= 0 {
			svc.Probe.MaxBodyBytes = 8192
		}
		if svc.Probe.MaxBodyBytes > 65536 {
			svc.Probe.MaxBodyBytes = 65536
		}
	}
	return &cat, nil
}

// MatchService matches a host or host:port against domain_suffixes (exact or subdomain)
// and parsed IP CIDRs in catalog order.
func (c *ProbeCatalog) MatchService(addr string) *ServiceRule {
	if c == nil {
		return nil
	}
	host := addr
	if h, _, err := net.SplitHostPort(addr); err == nil {
		host = h
	}
	host = strings.Trim(strings.TrimSpace(host), "[]")
	host = strings.TrimSuffix(strings.ToLower(host), ".")
	if host == "" {
		return nil
	}
	ip := net.ParseIP(host)
	for i := range c.Services {
		svc := &c.Services[i]
		if ip != nil {
			for _, ipNet := range svc.parsedNets {
				if ipNet.Contains(ip) {
					return svc
				}
			}
			continue
		}
		for _, sfx := range svc.normSuffix {
			if host == sfx || strings.HasSuffix(host, "."+sfx) {
				return svc
			}
		}
	}
	return nil
}

func (c *ProbeCatalog) ServiceByID(id string) *ServiceRule {
	if c == nil {
		return nil
	}
	for i := range c.Services {
		if c.Services[i].ID == id {
			return &c.Services[i]
		}
	}
	return nil
}
