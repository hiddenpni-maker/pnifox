package identity

import (
	"bytes"
	"context"
	"crypto/x509"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"strings"

	"ir.pnifox/pnifox-core/internal/antidpi"
)

const (
	// DefaultMasqueAPIBase is Cloudflare's current WARP API hostname (since 2026.6.0),
	// reachable on Cloudflare edges (104.24.4.6 / 104.18.0.6) even when api.cloudflareclient.com is SNI-blocked.
	DefaultMasqueAPIBase = "https://api.devices.cloudflare.com/v0a4471"
	// LegacyMasqueAPIBase is the fallback Cloudflare WARP API hostname.
	LegacyMasqueAPIBase = "https://api.cloudflareclient.com/v0a4471"
	// DefaultMasqueSNI uses www.cloudflare.com to avoid SNI blocks on consumer-masque.cloudflareclient.com.
	DefaultMasqueSNI = "www.cloudflare.com"
)

// ExtractECDSAPublicKeySPKIB64 derives the base64-encoded PKIX (SPKI) DER public key
// from a PEM-encoded ECDSA P-256 private key for Cloudflare MASQUE enrollment.
func ExtractECDSAPublicKeySPKIB64(masqueKeyPEM string) (string, error) {
	block, _ := pem.Decode([]byte(masqueKeyPEM))
	if block == nil {
		return "", errors.New("invalid PEM block for MASQUE private key")
	}
	ecKey, err := x509.ParseECPrivateKey(block.Bytes)
	if err != nil {
		return "", fmt.Errorf("parse ECDSA private key: %w", err)
	}
	spkiDER, err := x509.MarshalPKIXPublicKey(&ecKey.PublicKey)
	if err != nil {
		return "", fmt.Errorf("marshal PKIX public key: %w", err)
	}
	return base64.StdEncoding.EncodeToString(spkiDER), nil
}

// EnrollMasque performs Step 2 of Cloudflare WARP MASQUE registration:
// PATCH /v0a4471/reg/{device_id} with key_type=secp256r1 and tunnel_type=masque,
// binding the device's ECDSA P-256 client key and retrieving the MASQUE edge endpoint & peer key.
func EnrollMasque(ctx context.Context, apiBase string, id *Identity, fragCfg antidpi.FragmentConfig) (*Identity, error) {
	return EnrollMasqueWithDialer(ctx, apiBase, id, fragCfg, nil)
}

// EnrollMasqueWithDialer performs Step 2 MASQUE enrollment using customDial (or direct fragmented IP-race if nil).
func EnrollMasqueWithDialer(ctx context.Context, apiBase string, id *Identity, fragCfg antidpi.FragmentConfig, customDial DialContextFunc) (*Identity, error) {
	if id == nil || id.DeviceID == "" || id.Token == "" {
		return nil, errors.New("cannot enroll MASQUE: missing device_id or token")
	}
	if strings.TrimSpace(apiBase) == "" {
		apiBase = DefaultMasqueAPIBase
	}

	pubSPKIB64, err := ExtractECDSAPublicKeySPKIB64(id.MasqueKeyPEM)
	if err != nil {
		return nil, err
	}

	payload := map[string]any{
		"key":         pubSPKIB64,
		"key_type":    "secp256r1",
		"tunnel_type": "masque",
	}
	bodyBytes, _ := json.Marshal(payload)

	client := newCloudflareAPIClient(fragCfg, customDial)
	defer client.CloseIdleConnections()

	endpointURL := fmt.Sprintf("%s/reg/%s", strings.TrimRight(apiBase, "/"), id.DeviceID)
	req, err := http.NewRequestWithContext(ctx, http.MethodPatch, endpointURL, bytes.NewReader(bodyBytes))
	if err != nil {
		return nil, err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Authorization", "Bearer "+id.Token)
	req.Header.Set("User-Agent", "okhttp/3.12.1")
	req.Header.Set("CF-Client-Version", "a-6.35-4471")

	resp, err := client.Do(req)
	if err != nil {
		return nil, fmt.Errorf("cloudflare masque enroll request failed: %w", err)
	}
	defer resp.Body.Close()

	respBytes, _ := io.ReadAll(io.LimitReader(resp.Body, 64*1024))
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		if ra := strings.TrimSpace(resp.Header.Get("Retry-After")); ra != "" {
			return nil, fmt.Errorf("cloudflare masque enroll failed with status %d (Retry-After=%s): %s", resp.StatusCode, ra, strings.TrimSpace(string(respBytes)))
		}
		return nil, fmt.Errorf("cloudflare masque enroll failed with status %d: %s", resp.StatusCode, strings.TrimSpace(string(respBytes)))
	}

	var parsed struct {
		Config struct {
			Interface struct {
				Addresses struct {
					V4 string `json:"v4"`
					V6 string `json:"v6"`
				} `json:"addresses"`
			} `json:"interface"`
			Peers []struct {
				PublicKey string `json:"public_key"`
				Endpoint  struct {
					V4   string `json:"v4"`
					V6   string `json:"v6"`
					Host string `json:"host"`
				} `json:"endpoint"`
			} `json:"peers"`
		} `json:"config"`
	}
	if err := json.Unmarshal(respBytes, &parsed); err != nil {
		return nil, fmt.Errorf("parse masque enroll response: %w", err)
	}

	updated := *id
	updated.MasqueClientPubKey = pubSPKIB64
	updated.MasqueEnrolled = true
	if parsed.Config.Interface.Addresses.V4 != "" {
		updated.IPv4 = parsed.Config.Interface.Addresses.V4
	}
	if parsed.Config.Interface.Addresses.V6 != "" {
		updated.IPv6 = parsed.Config.Interface.Addresses.V6
	}
	if len(parsed.Config.Peers) > 0 {
		peer := parsed.Config.Peers[0]
		if peer.PublicKey != "" {
			updated.MasquePeerPubKey = peer.PublicKey
		}
		if v4 := strings.TrimSpace(peer.Endpoint.V4); v4 != "" {
			// Cloudflare returns v4 like "162.159.198.1:0" or "162.159.198.1:443".
			host, port, err := net.SplitHostPort(v4)
			if err == nil {
				if port == "" || port == "0" {
					port = "443"
				}
				updated.MasqueEndpoint = net.JoinHostPort(host, port)
			} else {
				updated.MasqueEndpoint = net.JoinHostPort(v4, "443")
			}
		} else if h := strings.TrimSpace(peer.Endpoint.Host); h != "" {
			updated.MasqueEndpoint = h
		}
	}
	if updated.MasqueEndpoint == "" {
		updated.MasqueEndpoint = "162.159.198.1:443"
	}
	return &updated, nil
}

// EnsureMasqueEnrolled loads an existing MASQUE-enrolled identity from path,
// or registers a fresh device and enrolls it for MASQUE over v0a4471, saving atomically.
func EnsureMasqueEnrolled(ctx context.Context, path, zeroTrustJWT string, fragCfg antidpi.FragmentConfig) (*Identity, error) {
	return EnsureMasqueEnrolledWithProxy(ctx, path, zeroTrustJWT, fragCfg, nil)
}

// EnsureMasqueEnrolledWithProxy tries direct fragmented Cloudflare API registration first,
// and if blocked on the user's ISP, transparently falls back to proxyDial (e.g. local Psiphon SOCKS5).
func EnsureMasqueEnrolledWithProxy(ctx context.Context, path, zeroTrustJWT string, fragCfg antidpi.FragmentConfig, proxyDial DialContextFunc) (*Identity, error) {
	if existing, err := Load(path); err == nil && existing != nil {
		if existing.MasqueEnrolled && existing.IPv4 != "" && existing.MasqueKeyPEM != "" {
			return existing, nil
		}
		if existing.DeviceID != "" && existing.Token != "" {
			enrolled, enrollErr := EnrollMasqueWithDialer(ctx, DefaultMasqueAPIBase, existing, fragCfg, nil)
			if enrollErr == nil {
				_ = Save(path, enrolled)
				return enrolled, nil
			}
			if isPermanentAuthOrNotFound(enrollErr) {
				// Server permanently rejected the half-registered device/token (401/404); clear it to avoid getting stuck.
				_ = Reset(path)
			} else if proxyDial != nil {
				pEnrolled, pErr := EnrollMasqueWithDialer(ctx, DefaultMasqueAPIBase, existing, fragCfg, proxyDial)
				if pErr == nil {
					_ = Save(path, pEnrolled)
					return pEnrolled, nil
				}
				if isPermanentAuthOrNotFound(pErr) {
					_ = Reset(path)
				} else {
					// Transient error: keep Step-1 identity on disk and retry PATCH next time without re-registering.
					return nil, pErr
				}
			} else {
				// Transient error: keep Step-1 identity on disk and retry PATCH next time without re-registering.
				return nil, enrollErr
			}
		}
	}

	var step1 *Identity
	tryFullBase := func(apiBase string, d DialContextFunc) (*Identity, error) {
		if step1 == nil {
			fresh, err := RegisterFreshWithDialer(ctx, apiBase, zeroTrustJWT, fragCfg, d)
			if err != nil {
				return nil, err
			}
			// Persist Step-1 identity immediately so retries resume at Step-2 PATCH
			// instead of creating duplicate accounts and hitting Cloudflare rate limits.
			_ = Save(path, fresh)
			step1 = fresh
		}
		enr, eErr := EnrollMasqueWithDialer(ctx, apiBase, step1, fragCfg, d)
		if eErr != nil && isPermanentAuthOrNotFound(eErr) {
			step1 = nil
			_ = Reset(path)
		}
		return enr, eErr
	}

	enrolled, err := tryFullBase(DefaultMasqueAPIBase, nil)
	if err != nil {
		if legEnrolled, legErr := tryFullBase(LegacyMasqueAPIBase, nil); legErr == nil {
			enrolled = legEnrolled
			err = nil
		}
	}
	if err != nil && proxyDial != nil {
		if pEnrolled, pErr := tryFullBase(DefaultMasqueAPIBase, proxyDial); pErr == nil {
			enrolled = pEnrolled
			err = nil
		} else if pLeg, pLegErr := tryFullBase(LegacyMasqueAPIBase, proxyDial); pLegErr == nil {
			enrolled = pLeg
			err = nil
		}
	}
	if err != nil {
		return nil, err
	}
	if err := Save(path, enrolled); err != nil {
		return nil, fmt.Errorf("save masque identity: %w", err)
	}
	return enrolled, nil
}

// EnsureMasqueEnrolledViaDialer loads an existing MASQUE identity from path, or registers and
// enrolls a fresh device exclusively through customDial (used by MASQUE-in-MASQUE to enroll the
// inner identity via the outer MASQUE tunnel).
func EnsureMasqueEnrolledViaDialer(ctx context.Context, path, zeroTrustJWT string, customDial DialContextFunc) (*Identity, error) {
	if customDial == nil {
		return nil, errors.New("ensure masque via dialer: nil customDial")
	}
	noFrag := antidpi.FragmentConfig{Enabled: false}
	if existing, err := Load(path); err == nil && existing != nil {
		if existing.MasqueEnrolled && existing.IPv4 != "" && existing.MasqueKeyPEM != "" {
			return existing, nil
		}
		if existing.DeviceID != "" && existing.Token != "" {
			enrolled, enrollErr := EnrollMasqueWithDialer(ctx, DefaultMasqueAPIBase, existing, noFrag, customDial)
			if enrollErr == nil {
				_ = Save(path, enrolled)
				return enrolled, nil
			}
			if isPermanentAuthOrNotFound(enrollErr) {
				_ = Reset(path)
			} else {
				return nil, enrollErr
			}
		}
	}

	var step1 *Identity
	tryFullBase := func(apiBase string) (*Identity, error) {
		if step1 == nil {
			fresh, err := RegisterFreshWithDialer(ctx, apiBase, zeroTrustJWT, noFrag, customDial)
			if err != nil {
				return nil, err
			}
			step1 = fresh
			_ = Save(path, step1)
		}
		enr, eErr := EnrollMasqueWithDialer(ctx, apiBase, step1, noFrag, customDial)
		if eErr != nil && isPermanentAuthOrNotFound(eErr) {
			step1 = nil
			_ = Reset(path)
		}
		return enr, eErr
	}

	enrolled, err := tryFullBase(DefaultMasqueAPIBase)
	if err != nil {
		if legEnrolled, legErr := tryFullBase(LegacyMasqueAPIBase); legErr == nil {
			enrolled = legEnrolled
			err = nil
		}
	}
	if err != nil {
		return nil, err
	}
	if err := Save(path, enrolled); err != nil {
		return nil, fmt.Errorf("save masque identity: %w", err)
	}
	return enrolled, nil
}

func isPermanentAuthOrNotFound(err error) bool {
	if err == nil {
		return false
	}
	msg := err.Error()
	return strings.Contains(msg, "status 401") || strings.Contains(msg, "status 404")
}
