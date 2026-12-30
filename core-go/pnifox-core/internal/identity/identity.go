package identity

import (
	"bytes"
	"context"
	"crypto/ecdh"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/tls"
	"crypto/x509"
	"crypto/x509/pkix"
	"encoding/base64"
	"encoding/json"
	"encoding/pem"
	"errors"
	"fmt"
	"io"
	"math/big"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"strings"
	"time"

	"ir.pnifox/pnifox-core/internal/antidpi"
)

const (
	DefaultWarpAPIBase = "https://api.cloudflareclient.com/v0a2158"
)

// Identity stores a registered Cloudflare WARP / MASQUE / Zero Trust device identity.
type Identity struct {
	DeviceID         string    `json:"device_id"`
	Token            string    `json:"token"`
	AccountType      string    `json:"account_type"`
	TeamName         string    `json:"team_name,omitempty"`
	WGPrivateKey     string    `json:"wg_private_key"`
	WGPublicKey      string    `json:"wg_public_key"`
	MasqueKeyPEM     string    `json:"masque_key_pem"`
	MasqueCertPEM    string    `json:"masque_cert_pem"`
	IPv4             string    `json:"ipv4"`
	IPv6             string    `json:"ipv6"`
	EndpointHost       string    `json:"endpoint_host"`
	MasqueEnrolled     bool      `json:"masque_enrolled,omitempty"`
	MasqueEndpoint     string    `json:"masque_endpoint,omitempty"`
	MasquePeerPubKey   string    `json:"masque_peer_pub_key,omitempty"`
	MasqueClientPubKey string    `json:"masque_client_pub_key,omitempty"`
	RegisteredAtUTC    time.Time `json:"registered_at_utc"`
}

// IsRejectionStatus returns true when Cloudflare rejects an expired/invalid device identity.
func IsRejectionStatus(statusCode int) bool {
	return statusCode == http.StatusBadRequest ||
		statusCode == http.StatusUnauthorized ||
		statusCode == http.StatusForbidden
}

// IsRejectionMessage returns true when an error/log line indicates a rejected WARP/MASQUE key.
func IsRejectionMessage(msg string) bool {
	l := strings.ToLower(msg)
	return strings.Contains(l, "status: 400") ||
		strings.Contains(l, "status 400") ||
		strings.Contains(l, "status: 401") ||
		strings.Contains(l, "status: 403") ||
		strings.Contains(l, "code=0x102") ||
		strings.Contains(l, "invalid identity")
}

// Load reads an existing identity JSON file from disk.
func Load(path string) (*Identity, error) {
	raw, err := os.ReadFile(path)
	if err != nil {
		return nil, err
	}
	var id Identity
	if err := json.Unmarshal(raw, &id); err != nil {
		return nil, fmt.Errorf("invalid identity json: %w", err)
	}
	if id.DeviceID == "" || id.WGPrivateKey == "" || id.MasqueKeyPEM == "" {
		return nil, errors.New("incomplete identity file")
	}
	return &id, nil
}

// Save writes the identity JSON atomically to disk.
func Save(path string, id *Identity) error {
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return err
	}
	data, err := json.MarshalIndent(id, "", "  ")
	if err != nil {
		return err
	}
	tmp := path + ".tmp"
	if err := os.WriteFile(tmp, data, 0o600); err != nil {
		return err
	}
	if err := os.Rename(tmp, path); err != nil {
		// On Windows, renaming over an existing file can fail; remove target and retry once.
		_ = os.Remove(path)
		if retryErr := os.Rename(tmp, path); retryErr != nil {
			_ = os.Remove(tmp)
			return retryErr
		}
	}
	return nil
}

// Reset removes the stored identity file so the next connect registers a fresh key.
func Reset(path string) error {
	err := os.Remove(path)
	if errors.Is(err, os.ErrNotExist) {
		return nil
	}
	return err
}

// GenerateLocalKeyMaterial creates fresh Curve25519 (WG) and ECDSA P-256 (MASQUE) keys offline.
func GenerateLocalKeyMaterial() (wgPrivB64, wgPubB64, masqueKeyPEM, masqueCertPEM string, err error) {
	xPriv, err := ecdh.X25519().GenerateKey(rand.Reader)
	if err != nil {
		return "", "", "", "", err
	}
	wgPrivB64 = base64.StdEncoding.EncodeToString(xPriv.Bytes())
	wgPubB64 = base64.StdEncoding.EncodeToString(xPriv.PublicKey().Bytes())

	ecKey, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return "", "", "", "", err
	}
	derKey, err := x509.MarshalECPrivateKey(ecKey)
	if err != nil {
		return "", "", "", "", err
	}
	masqueKeyPEM = string(pem.EncodeToMemory(&pem.Block{Type: "EC PRIVATE KEY", Bytes: derKey}))

	serialLimit := new(big.Int).Lsh(big.NewInt(1), 128)
	serial, err := rand.Int(rand.Reader, serialLimit)
	if err != nil {
		return "", "", "", "", err
	}
	tmpl := &x509.Certificate{
		SerialNumber: serial,
		Subject:      pkix.Name{CommonName: "pnifox-masque-client"},
		NotBefore:    time.Now().Add(-5 * time.Minute),
		NotAfter:     time.Now().Add(365 * 24 * time.Hour),
		KeyUsage:     x509.KeyUsageDigitalSignature,
		ExtKeyUsage:  []x509.ExtKeyUsage{x509.ExtKeyUsageClientAuth},
	}
	certDER, err := x509.CreateCertificate(rand.Reader, tmpl, tmpl, &ecKey.PublicKey, ecKey)
	if err != nil {
		return "", "", "", "", err
	}
	masqueCertPEM = string(pem.EncodeToMemory(&pem.Block{Type: "CERTIFICATE", Bytes: certDER}))
	return wgPrivB64, wgPubB64, masqueKeyPEM, masqueCertPEM, nil
}

// DialContextFunc dials a TCP target, optionally via a local SOCKS5/HTTP proxy.
type DialContextFunc func(ctx context.Context, network, addr string) (net.Conn, error)

var cloudflareAPIFallbackIPs = []string{
	"104.24.4.6:443",
	"104.18.0.6:443",
	"162.159.137.105:443",
	"162.159.192.1:443",
	"162.159.193.1:443",
	"162.159.195.1:443",
	"104.16.80.230:443",
	"104.17.143.163:443",
}

// effectiveEnrollFragmentConfig enforces true TLS ClientHello Record Splitting for direct
// Cloudflare WARP/MASQUE enrollment so Iran stateful DPI cannot blackhole ServerHello
// even when the caller started with --tls-record-split=false.
func effectiveEnrollFragmentConfig(cfg antidpi.FragmentConfig) antidpi.FragmentConfig {
	out := cfg
	out.Enabled = true
	out.TLSRecordSplit = true
	if out.MinBytes <= 0 || out.MinBytes > 32 {
		out.MinBytes = 24
	}
	if out.MaxBytes < out.MinBytes || out.MaxBytes > 64 {
		out.MaxBytes = 48
	}
	if out.DelayMin <= 0 || out.DelayMin > 5*time.Millisecond {
		out.DelayMin = 2 * time.Millisecond
	}
	if out.DelayMax < out.DelayMin || out.DelayMax > 10*time.Millisecond {
		out.DelayMax = 6 * time.Millisecond
	}
	return out
}

// dialCloudflareAPITLS races FULL TCP + fragmented TLS handshakes across Cloudflare's
// consumer API anycast IPs (zero system DNS for api.cloudflareclient.com to avoid WinTUN
// svchost DNS deadlocks). Racing the full TLS handshake instead of TCP SYN/ACK guarantees
// that an IP whose TLS ClientHello is blackholed by DPI never wins the race.
func dialCloudflareAPITLS(ctx context.Context, network, addr string, fragCfg antidpi.FragmentConfig) (net.Conn, error) {
	host, _, err := net.SplitHostPort(addr)
	if err != nil {
		host = addr
	}
	cleanHost := strings.TrimSpace(host)
	isCloudflareAPI := strings.EqualFold(cleanHost, "api.devices.cloudflare.com") || strings.EqualFold(cleanHost, "api.cloudflareclient.com")

	var targets []string
	if isCloudflareAPI {
		targets = append(targets, cloudflareAPIFallbackIPs...)
	} else {
		targets = []string{addr}
	}

	effFrag := effectiveEnrollFragmentConfig(fragCfg)
	raceCtx, cancel := context.WithTimeout(ctx, 9*time.Second)
	defer cancel()

	type dialAttempt struct {
		target   string
		fragment bool
	}
	var attempts []dialAttempt
	if isCloudflareAPI {
		// Race BOTH plain TLS and TLS Record Split in parallel:
		// - On ISPs that drop fragmented ClientHello (like Auto-Pilot DIRECT_FAST), plain TLS wins in ~180ms.
		// - On ISPs that DPI-block plain api.cloudflareclient.com SNI, fragmented TLS Record Split wins.
		for _, t := range targets {
			attempts = append(attempts, dialAttempt{target: t, fragment: false})
			attempts = append(attempts, dialAttempt{target: t, fragment: true})
		}
	} else {
		for _, t := range targets {
			attempts = append(attempts, dialAttempt{target: t, fragment: false})
		}
	}

	type res struct {
		conn net.Conn
		err  error
	}
	batchSize := 4
	if !isCloudflareAPI || batchSize > len(attempts) {
		batchSize = len(attempts)
	}
	var lastErr error
	for start := 0; start < len(attempts); start += batchSize {
		if raceCtx.Err() != nil {
			break
		}
		end := start + batchSize
		if end > len(attempts) {
			end = len(attempts)
		}
		batch := attempts[start:end]
		ch := make(chan res, len(batch))
		batchCtx, batchCancel := context.WithTimeout(raceCtx, 4*time.Second)
		for _, a := range batch {
			att := a
			go func() {
				d := &net.Dialer{Timeout: 4 * time.Second}
				rawConn, dialErr := d.DialContext(batchCtx, "tcp", att.target)
				if dialErr != nil {
					ch <- res{err: dialErr}
					return
				}
				wrapped := rawConn
				if att.fragment {
					wrapped = antidpi.WrapFragmentConn(rawConn, effFrag)
				}
				tlsConn := tls.Client(wrapped, &tls.Config{
					ServerName:       cleanHost,
					MinVersion:       tls.VersionTLS12,
					NextProtos:       []string{"http/1.1"},
					CurvePreferences: []tls.CurveID{tls.CurveP256, tls.X25519},
				})
				if hsErr := tlsConn.HandshakeContext(batchCtx); hsErr != nil {
					_ = tlsConn.Close()
					ch <- res{err: hsErr}
					return
				}
				ch <- res{conn: tlsConn}
			}()
		}
		for i := 0; i < len(batch); i++ {
			r := <-ch
			if r.err == nil && r.conn != nil {
				batchCancel()
				cancel()
				remaining := len(batch) - 1 - i
				if remaining > 0 {
					go func(rem int) {
						for j := 0; j < rem; j++ {
							if extra := <-ch; extra.conn != nil {
								_ = extra.conn.Close()
							}
						}
					}(remaining)
				}
				return r.conn, nil
			}
			if r.err != nil {
				lastErr = r.err
			}
		}
		batchCancel()
	}
	if lastErr == nil {
		lastErr = errors.New("all Cloudflare API TLS targets failed")
	}
	return nil, lastErr
}

// newCloudflareAPIClient returns an HTTP client for Cloudflare WARP/MASQUE enrollment.
// When customDial is nil, HTTPS calls use dialCloudflareAPITLS (full TLS race + TLS Record Split).
func newCloudflareAPIClient(fragCfg antidpi.FragmentConfig, customDial DialContextFunc) *http.Client {
	tr := &http.Transport{
		TLSClientConfig:   &tls.Config{MinVersion: tls.VersionTLS12},
		ForceAttemptHTTP2: false,
	}
	if customDial != nil {
		tr.DialContext = func(dctx context.Context, network, addr string) (net.Conn, error) {
			return customDial(dctx, network, addr)
		}
	} else {
		tr.DialContext = (&net.Dialer{Timeout: 5 * time.Second}).DialContext
		tr.DialTLSContext = func(dctx context.Context, network, addr string) (net.Conn, error) {
			return dialCloudflareAPITLS(dctx, network, addr, fragCfg)
		}
	}
	return &http.Client{Transport: tr, Timeout: 14 * time.Second}
}

// RegisterFresh registers a new WARP or Cloudflare Zero Trust (Teams) device via Cloudflare API.
func RegisterFresh(ctx context.Context, apiBase, zeroTrustJWT string, fragCfg antidpi.FragmentConfig) (*Identity, error) {
	return RegisterFreshWithDialer(ctx, apiBase, zeroTrustJWT, fragCfg, nil)
}

// RegisterFreshWithDialer registers a new WARP device using customDial (or direct fragmented IP-race if nil).
func RegisterFreshWithDialer(ctx context.Context, apiBase, zeroTrustJWT string, fragCfg antidpi.FragmentConfig, customDial DialContextFunc) (*Identity, error) {
	if strings.TrimSpace(apiBase) == "" {
		apiBase = DefaultWarpAPIBase
	}
	wgPriv, wgPub, masqueKeyPEM, masqueCertPEM, err := GenerateLocalKeyMaterial()
	if err != nil {
		return nil, fmt.Errorf("key generation failed: %w", err)
	}

	payload := map[string]any{
		"key":      wgPub,
		"install_id": "",
		"fcm_token":  "",
		"tos":      time.Now().UTC().Format(time.RFC3339Nano),
		"model":    "Android",
		"serial_number": "",
		"locale":   "en_US",
	}
	bodyBytes, _ := json.Marshal(payload)

	client := newCloudflareAPIClient(fragCfg, customDial)
	defer client.CloseIdleConnections()

	req, err := http.NewRequestWithContext(ctx, http.MethodPost, strings.TrimRight(apiBase, "/")+"/reg", bytes.NewReader(bodyBytes))
	if err != nil {
		return nil, err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("User-Agent", "okhttp/3.12.1")
	req.Header.Set("CF-Client-Version", "a-6.30-3596")
	if jwt := strings.TrimSpace(zeroTrustJWT); jwt != "" {
		req.Header.Set("CF-Access-Jwt-Assertion", jwt)
	}

	resp, err := client.Do(req)
	if err != nil {
		return nil, fmt.Errorf("cloudflare reg request failed: %w", err)
	}
	defer resp.Body.Close()

	respBytes, _ := io.ReadAll(io.LimitReader(resp.Body, 64*1024))
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		if ra := strings.TrimSpace(resp.Header.Get("Retry-After")); ra != "" {
			return nil, fmt.Errorf("cloudflare reg failed with status %d (Retry-After=%s): %s", resp.StatusCode, ra, strings.TrimSpace(string(respBytes)))
		}
		return nil, fmt.Errorf("cloudflare reg failed with status %d: %s", resp.StatusCode, strings.TrimSpace(string(respBytes)))
	}

	var parsed struct {
		ID      string `json:"id"`
		Token   string `json:"token"`
		Account struct {
			AccountType string `json:"account_type"`
		} `json:"account"`
		Config struct {
			Interface struct {
				Addresses struct {
					V4 string `json:"v4"`
					V6 string `json:"v6"`
				} `json:"addresses"`
			} `json:"interface"`
			Peers []struct {
				Endpoint struct {
					Host string `json:"host"`
				} `json:"endpoint"`
			} `json:"peers"`
		} `json:"config"`
	}
	if err := json.Unmarshal(respBytes, &parsed); err != nil {
		return nil, fmt.Errorf("parse reg response: %w", err)
	}
	if parsed.ID == "" {
		return nil, errors.New("cloudflare reg returned empty device id")
	}

	endpointHost := "engage.cloudflareclient.com:2408"
	if len(parsed.Config.Peers) > 0 && parsed.Config.Peers[0].Endpoint.Host != "" {
		endpointHost = parsed.Config.Peers[0].Endpoint.Host
	}
	acctType := parsed.Account.AccountType
	if acctType == "" {
		if strings.TrimSpace(zeroTrustJWT) != "" {
			acctType = "team"
		} else {
			acctType = "free"
		}
	}

	return &Identity{
		DeviceID:        parsed.ID,
		Token:           parsed.Token,
		AccountType:     acctType,
		WGPrivateKey:    wgPriv,
		WGPublicKey:     wgPub,
		MasqueKeyPEM:    masqueKeyPEM,
		MasqueCertPEM:   masqueCertPEM,
		IPv4:            parsed.Config.Interface.Addresses.V4,
		IPv6:            parsed.Config.Interface.Addresses.V6,
		EndpointHost:    endpointHost,
		RegisteredAtUTC: time.Now().UTC(),
	}, nil
}

// TLSCertificate parses the stored ECDSA MASQUE key/cert pair into a tls.Certificate.
func (id *Identity) TLSCertificate() (tls.Certificate, error) {
	return tls.X509KeyPair([]byte(id.MasqueCertPEM), []byte(id.MasqueKeyPEM))
}
