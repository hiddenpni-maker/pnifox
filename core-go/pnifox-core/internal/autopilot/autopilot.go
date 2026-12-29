package autopilot

import (
	"context"
	"crypto/tls"
	"fmt"
	"net"
	"sync"
	"time"

	"ir.pnifox/pnifox-core/internal/antidpi"
)

// Strategy represents the automatically selected anti-DPI profile for the active ISP.
type Strategy string

const (
	StrategyDirectFast        Strategy = "DIRECT_FAST"
	StrategyRecordSplitLight  Strategy = "TLS_RECORD_SPLIT_LIGHT"
	StrategyRecordSplitStrong Strategy = "TLS_RECORD_SPLIT_AGGRESSIVE"
	StrategyPreFreezeRotate   Strategy = "PRE_FREEZE_ROTATION"
)

// Diagnosis holds the live ISP fingerprint and recommended pnifox-core anti-DPI configuration.
type Diagnosis struct {
	Strategy      Strategy
	DirectTLSOK   bool
	SplitTLSOK    bool
	UDPOpen       bool
	DirectRTT     time.Duration
	SplitRTT      time.Duration
	FragConfig    antidpi.FragmentConfig
	PreWarmTTL    time.Duration
	SummaryEn     string
	SummaryFa     string
}

// ProbeNetwork fingerprints the current ISP in ~3 seconds by racing plain TLS vs.
// True TLS Record-Layer Splitting and testing UDP reachability.
func ProbeNetwork(ctx context.Context, targetHostPort, sni string) Diagnosis {
	if targetHostPort == "" {
		targetHostPort = "162.159.198.1:443"
	}
	if sni == "" || sni == "cloudflareaccess.com" {
		sni = "cdnjs.cloudflare.com"
	}

	probeCtx, cancel := context.WithTimeout(ctx, 4*time.Second)
	defer cancel()

	var (
		directOK, splitOK, udpOK bool
		directRTT, splitRTT      time.Duration
		wg                       sync.WaitGroup
	)

	wg.Add(3)
	go func() {
		defer wg.Done()
		directRTT, directOK = probeTLSMode(probeCtx, targetHostPort, sni, antidpi.FragmentConfig{Enabled: false})
	}()
	go func() {
		defer wg.Done()
		splitRTT, splitOK = probeTLSMode(probeCtx, targetHostPort, sni, antidpi.DefaultFragmentConfig())
	}()
	go func() {
		defer wg.Done()
		udpOK = probeUDPReachable(probeCtx, targetHostPort)
	}()
	wg.Wait()

	return SelectStrategy(directOK, splitOK, udpOK, directRTT, splitRTT)
}

// SelectStrategy chooses the optimal anti-DPI + Pre-Freeze Rotation configuration from probe signals.
func SelectStrategy(directOK, splitOK, udpOK bool, directRTT, splitRTT time.Duration) Diagnosis {
	switch {
	case !directOK && splitOK:
		return Diagnosis{
			Strategy:    StrategyRecordSplitStrong,
			DirectTLSOK: directOK,
			SplitTLSOK:  splitOK,
			UDPOpen:     udpOK,
			DirectRTT:   directRTT,
			SplitRTT:    splitRTT,
			FragConfig: antidpi.FragmentConfig{
				Enabled:        true,
				TLSRecordSplit: true,
				MinBytes:       8,
				MaxBytes:       24,
				DelayMin:       4 * time.Millisecond,
				DelayMax:       14 * time.Millisecond,
			},
			PreWarmTTL: 9 * time.Second,
			SummaryEn:  fmt.Sprintf("SNI DPI detected (plain TLS blocked, TLS Record Split OK in %s) -> Aggressive Record Split + 9s Pre-Freeze Rotation", splitRTT.Round(time.Millisecond)),
			SummaryFa:  fmt.Sprintf("فیلتر SNI شناسایی شد (TLS عادی بسته، شکست رکورد TLS سالم با %s) ← حالت ضد-DPI قوی + چرخش ۹ ثانیه‌ای", splitRTT.Round(time.Millisecond)),
		}
	case directOK && splitOK && !udpOK:
		return Diagnosis{
			Strategy:    StrategyPreFreezeRotate,
			DirectTLSOK: directOK,
			SplitTLSOK:  splitOK,
			UDPOpen:     udpOK,
			DirectRTT:   directRTT,
			SplitRTT:    splitRTT,
			FragConfig:  antidpi.DefaultFragmentConfig(),
			PreWarmTTL:  9 * time.Second,
			SummaryEn:   fmt.Sprintf("UDP restricted on this ISP -> TLS Record Split + 9s Proactive Pre-Freeze Rotation (RTT %s)", splitRTT.Round(time.Millisecond)),
			SummaryFa:   fmt.Sprintf("روی این اپراتور UDP محدود است ← شکست رکورد TLS + چرخش پیش‌گیرانه ۹ ثانیه‌ای (پینگ %s)", splitRTT.Round(time.Millisecond)),
		}
	case directOK && !splitOK:
		return Diagnosis{
			Strategy:    StrategyDirectFast,
			DirectTLSOK: directOK,
			SplitTLSOK:  splitOK,
			UDPOpen:     udpOK,
			DirectRTT:   directRTT,
			SplitRTT:    splitRTT,
			FragConfig:  antidpi.FragmentConfig{Enabled: false},
			PreWarmTTL:  12 * time.Second,
			SummaryEn:   fmt.Sprintf("Plain TLS OK (%s) while fragmented ClientHello dropped -> Direct unfragmented TLS", directRTT.Round(time.Millisecond)),
			SummaryFa:   fmt.Sprintf("TLS عادی سالم (%s) و فرگمنت دراپ می‌شود ← استفاده از TLS مستقیم بدون فرگمنت", directRTT.Round(time.Millisecond)),
		}
	case directOK && splitOK:
		return Diagnosis{
			Strategy:    StrategyRecordSplitLight,
			DirectTLSOK: directOK,
			SplitTLSOK:  splitOK,
			UDPOpen:     udpOK,
			DirectRTT:   directRTT,
			SplitRTT:    splitRTT,
			FragConfig:  antidpi.DefaultFragmentConfig(),
			PreWarmTTL:  12 * time.Second,
			SummaryEn:   fmt.Sprintf("Healthy network (UDP open, TLS %s) -> Light TLS Record Split + 12s Pre-Warmed Pool", splitRTT.Round(time.Millisecond)),
			SummaryFa:   fmt.Sprintf("شبکه پایدار (UDP باز، TLS %s) ← شکست رکورد TLS سبک + استخر اتصال گرم ۱۲ ثانیه‌ای", splitRTT.Round(time.Millisecond)),
		}
	default:
		return Diagnosis{
			Strategy:    StrategyRecordSplitStrong,
			DirectTLSOK: directOK,
			SplitTLSOK:  splitOK,
			UDPOpen:     udpOK,
			DirectRTT:   directRTT,
			SplitRTT:    splitRTT,
			FragConfig: antidpi.FragmentConfig{
				Enabled:        true,
				TLSRecordSplit: true,
				MinBytes:       8,
				MaxBytes:       20,
				DelayMin:       5 * time.Millisecond,
				DelayMax:       16 * time.Millisecond,
			},
			PreWarmTTL: 8 * time.Second,
			SummaryEn:  "Heavy filtering detected -> Maximum TLS Record Split + 8s Pre-Freeze Rotation + Edge Rescan",
			SummaryFa:  "فیلترینگ شدید شناسایی شد ← حداکثر شکست رکورد TLS + چرخش ۸ ثانیه‌ای + اسکن تازه آی‌پی",
		}
	}
}

func probeTLSMode(ctx context.Context, addr, sni string, frag antidpi.FragmentConfig) (time.Duration, bool) {
	d := &net.Dialer{Timeout: 3 * time.Second}
	start := time.Now()
	raw, err := d.DialContext(ctx, "tcp", addr)
	if err != nil {
		return 0, false
	}
	defer raw.Close()
	_ = raw.SetDeadline(time.Now().Add(3 * time.Second))

	wrapped := antidpi.WrapFragmentConn(raw, frag)
	tc := tls.Client(wrapped, &tls.Config{
		ServerName:         sni,
		InsecureSkipVerify: true,
		NextProtos:         []string{"h2", "http/1.1"},
		MinVersion:         tls.VersionTLS12,
	})
	if err := tc.HandshakeContext(ctx); err != nil {
		return 0, false
	}
	return time.Since(start), true
}

func probeUDPReachable(ctx context.Context, addr string) bool {
	// Send a 1200-byte QUIC Version Negotiation trigger (unsupported version 0x0a0a0a0a)
	// to UDP/443 instead of UDP/53 so ISP transparent DNS proxies cannot fake UDP openness.
	d := &net.Dialer{Timeout: 2 * time.Second}
	c, err := d.DialContext(ctx, "udp", addr)
	if err != nil {
		return false
	}
	defer c.Close()
	_ = c.SetDeadline(time.Now().Add(1800 * time.Millisecond))
	pkt := make([]byte, 1200)
	pkt[0] = 0xC0 // QUIC Long Header (Initial)
	pkt[1], pkt[2], pkt[3], pkt[4] = 0x0a, 0x0a, 0x0a, 0x0a // GREASE version -> triggers Version Negotiation
	pkt[5] = 0x08 // DCID len = 8
	pkt[6], pkt[7], pkt[8], pkt[9] = 0x50, 0x4e, 0x49, 0x46
	pkt[10], pkt[11], pkt[12], pkt[13] = 0x4f, 0x58, 0x01, 0x02
	pkt[14] = 0x00 // SCID len = 0
	if _, err := c.Write(pkt); err != nil {
		return false
	}
	buf := make([]byte, 256)
	n, err := c.Read(buf)
	return err == nil && n >= 7 && (buf[0]&0x80) != 0 &&
		buf[1] == 0 && buf[2] == 0 && buf[3] == 0 && buf[4] == 0
}
