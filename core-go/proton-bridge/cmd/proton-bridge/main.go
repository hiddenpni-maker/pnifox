package main

import (
	"bytes"
	"context"
	"crypto/subtle"
	"crypto/tls"
	"encoding/base64"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"os"
	"os/signal"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"syscall"
	"time"

	"github.com/ProtonMail/go-srp"
	"github.com/ProtonVPN/go-vpn-lib/ed25519"
	"golang.org/x/net/proxy"
)

const (
	bridgeVersion   = "1.0.1"
	protonAPIBase   = "https://vpn-api.proton.me"
	protonAppVer    = "linux-vpn@6.3.0"
	protonUserAgent = "ProtonVPN/6.3.0 (Linux; pnifox)"
)

var stealthSNIs = []string{
	"www.cloudflare.com",
	"www.microsoft.com",
	"cdn.jsdelivr.net",
	"www.apple.com",
	"ajax.googleapis.com",
}

type protonSession struct {
	Username     string    `json:"username"`
	UID          string    `json:"uid"`
	AccessToken  string    `json:"access_token"`
	RefreshToken string    `json:"refresh_token"`
	MaxTier      int       `json:"max_tier"`
	PlanName     string    `json:"plan_name"`
	UpdatedAt    time.Time `json:"updated_at"`
}

type wgCertCache struct {
	PrivateKeyBase64 string    `json:"private_key_base64"`
	PublicKeyPEM     string    `json:"public_key_pem"`
	CertificatePEM   string    `json:"certificate_pem"`
	ExpiresAt        time.Time `json:"expires_at"`
}

type cachedServer struct {
	ID          string  `json:"id"`
	Name        string  `json:"name"`
	Country     string  `json:"country"`
	City        string  `json:"city"`
	Tier        int     `json:"tier"`
	Load        int     `json:"load"`
	Score       float64 `json:"score"`
	EntryIP     string  `json:"entry_ip"`
	WGIP        string  `json:"wg_ip,omitempty"`
	WGPort      int     `json:"wg_port,omitempty"`
	StealthIP   string  `json:"stealth_ip"`
	StealthPort int     `json:"stealth_port"`
	PublicKey   string  `json:"public_key"`
}

type serverCacheFile struct {
	UpdatedAt time.Time      `json:"updated_at"`
	Servers   []cachedServer `json:"servers"`
}

type apiClient struct {
	http   *http.Client
	uid    string
	token  string
	appVer string
}

func newAPIClient(proxyRaw string) (*apiClient, error) {
	tr := &http.Transport{
		DialContext:         (&net.Dialer{Timeout: 15 * time.Second, KeepAlive: 30 * time.Second}).DialContext,
		TLSHandshakeTimeout: 15 * time.Second,
	}
	if p := strings.TrimSpace(proxyRaw); p != "" {
		u, err := url.Parse(p)
		if err != nil {
			return nil, fmt.Errorf("invalid api-proxy URL: %w", err)
		}
		scheme := strings.ToLower(u.Scheme)
		switch scheme {
		case "socks5", "socks5h":
			d, err := proxy.FromURL(u, proxy.Direct)
			if err != nil {
				return nil, fmt.Errorf("socks proxy setup: %w", err)
			}
			tr.DialContext = func(ctx context.Context, network, addr string) (net.Conn, error) {
				if cd, ok := d.(proxy.ContextDialer); ok {
					return cd.DialContext(ctx, network, addr)
				}
				return d.Dial(network, addr)
			}
		case "http", "https":
			tr.Proxy = http.ProxyURL(u)
		default:
			return nil, fmt.Errorf("unsupported api-proxy scheme %q (use socks5, socks5h, http, or https)", scheme)
		}
	} else {
		tr.Proxy = http.ProxyFromEnvironment
	}
	return &apiClient{
		http:   &http.Client{Transport: tr, Timeout: 30 * time.Second},
		appVer: protonAppVer,
	}, nil
}

func (c *apiClient) doJSON(ctx context.Context, method, path string, reqBody any, out any) error {
	var body io.Reader
	if reqBody != nil {
		b, err := json.Marshal(reqBody)
		if err != nil {
			return err
		}
		body = bytes.NewReader(b)
	}
	req, err := http.NewRequestWithContext(ctx, method, protonAPIBase+path, body)
	if err != nil {
		return err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("Accept", "application/vnd.protonmail.v1+json")
	req.Header.Set("x-pm-appversion", c.appVer)
	req.Header.Set("User-Agent", protonUserAgent)
	if c.uid != "" {
		req.Header.Set("x-pm-uid", c.uid)
	}
	if c.token != "" {
		req.Header.Set("Authorization", "Bearer "+c.token)
	}
	resp, err := c.http.Do(req)
	if err != nil {
		return err
	}
	defer resp.Body.Close()
	raw, err := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
	if err != nil {
		return err
	}
	var base struct {
		Code  int    `json:"Code"`
		Error string `json:"Error"`
	}
	if err := json.Unmarshal(raw, &base); err != nil {
		snippet := strings.TrimSpace(string(raw))
		if len(snippet) > 120 {
			snippet = snippet[:120] + "..."
		}
		return fmt.Errorf("proton api %s returned non-JSON (HTTP %d): %s", path, resp.StatusCode, snippet)
	}
	if resp.StatusCode >= 400 || (base.Code != 0 && base.Code != 1000 && base.Code != 1001) {
		msg := base.Error
		if msg == "" {
			msg = string(raw)
		}
		return fmt.Errorf("proton api %s (HTTP %d, code %d): %s", path, resp.StatusCode, base.Code, msg)
	}
	if out != nil {
		return json.Unmarshal(raw, out)
	}
	return nil
}

func (c *apiClient) login(ctx context.Context, username, password, totp string) (*protonSession, error) {
	var info struct {
		Version         int    `json:"Version"`
		Modulus         string `json:"Modulus"`
		ServerEphemeral string `json:"ServerEphemeral"`
		Salt            string `json:"Salt"`
		SRPSession      string `json:"SRPSession"`
	}
	if err := c.doJSON(ctx, http.MethodPost, "/core/v4/auth/info", map[string]any{"Username": username}, &info); err != nil {
		return nil, fmt.Errorf("auth/info: %w", err)
	}
	auth, err := srp.NewAuth(info.Version, username, []byte(password), info.Salt, info.Modulus, info.ServerEphemeral)
	if err != nil {
		return nil, fmt.Errorf("srp init: %w", err)
	}
	proofs, err := auth.GenerateProofs(2048)
	if err != nil {
		return nil, fmt.Errorf("srp proofs: %w", err)
	}
	var authResp struct {
		UID          string   `json:"UID"`
		AccessToken  string   `json:"AccessToken"`
		RefreshToken string   `json:"RefreshToken"`
		ServerProof  string   `json:"ServerProof"`
		Scope        string   `json:"Scope"`
		Scopes       []string `json:"Scopes"`
		TwoFA        struct {
			Enabled int `json:"Enabled"`
		} `json:"2FA"`
	}
	req := map[string]any{
		"Username":        username,
		"ClientEphemeral": base64.StdEncoding.EncodeToString(proofs.ClientEphemeral),
		"ClientProof":     base64.StdEncoding.EncodeToString(proofs.ClientProof),
		"SRPSession":      info.SRPSession,
	}
	if err := c.doJSON(ctx, http.MethodPost, "/core/v4/auth", req, &authResp); err != nil {
		return nil, fmt.Errorf("auth: %w", err)
	}
	expected := base64.StdEncoding.EncodeToString(proofs.ExpectedServerProof)
	if subtle.ConstantTimeCompare([]byte(authResp.ServerProof), []byte(expected)) != 1 {
		return nil, errors.New("proton server proof mismatch")
	}
	c.uid = authResp.UID
	c.token = authResp.AccessToken

	hasVpnScope := false
	for _, s := range strings.Fields(authResp.Scope) {
		if s == "vpn" {
			hasVpnScope = true
			break
		}
	}
	if !hasVpnScope {
		for _, s := range authResp.Scopes {
			if strings.TrimSpace(s) == "vpn" {
				hasVpnScope = true
				break
			}
		}
	}
	needs2FA := authResp.TwoFA.Enabled != 0 && !hasVpnScope
	if needs2FA {
		if strings.TrimSpace(totp) == "" {
			return nil, errors.New("2FA required: pass --totp-env / PROTON_TOTP")
		}
		if err := c.doJSON(ctx, http.MethodPost, "/core/v4/auth/2fa", map[string]any{"TwoFactorCode": strings.TrimSpace(totp)}, nil); err != nil {
			return nil, fmt.Errorf("2fa: %w", err)
		}
	}

	var vpnInfo struct {
		VPN struct {
			PlanName string `json:"PlanName"`
			MaxTier  int    `json:"MaxTier"`
		} `json:"VPN"`
	}
	_ = c.doJSON(ctx, http.MethodGet, "/vpn/v2", nil, &vpnInfo)
	plan := vpnInfo.VPN.PlanName
	if plan == "" {
		plan = "free"
	}
	return &protonSession{
		Username:     username,
		UID:          authResp.UID,
		AccessToken:  authResp.AccessToken,
		RefreshToken: authResp.RefreshToken,
		MaxTier:      vpnInfo.VPN.MaxTier,
		PlanName:     plan,
		UpdatedAt:    time.Now().UTC(),
	}, nil
}

func (c *apiClient) requestCert(ctx context.Context) (*wgCertCache, error) {
	kp, err := ed25519.NewKeyPair()
	if err != nil {
		return nil, fmt.Errorf("ed25519 keygen: %w", err)
	}
	pubPEM, err := kp.PublicKeyPKIXPem()
	if err != nil {
		return nil, fmt.Errorf("pubkey pem: %w", err)
	}
	host, _ := os.Hostname()
	if host == "" {
		host = "device"
	}
	var resp struct {
		Certificate    string `json:"Certificate"`
		ExpirationTime int64  `json:"ExpirationTime"`
	}
	req := map[string]any{
		"ClientPublicKey":     pubPEM,
		"ClientPublicKeyMode": "EC",
		"Mode":                "persistent",
		"DeviceName":          "pnifox-" + host,
		"Duration":            "10080 min",
		"Features":            map[string]any{"bouncing": "0"},
	}
	if err := c.doJSON(ctx, http.MethodPost, "/vpn/v1/certificate", req, &resp); err != nil {
		return nil, fmt.Errorf("certificate: %w", err)
	}
	exp := time.Unix(resp.ExpirationTime, 0).UTC()
	if resp.ExpirationTime == 0 {
		exp = time.Now().UTC().Add(6 * 24 * time.Hour)
	}
	return &wgCertCache{
		PrivateKeyBase64: kp.ToX25519Base64(),
		PublicKeyPEM:     pubPEM,
		CertificatePEM:   resp.Certificate,
		ExpiresAt:        exp,
	}, nil
}

func (c *apiClient) fetchServers(ctx context.Context, maxTier int) ([]cachedServer, error) {
	var resp struct {
		LogicalServers []struct {
			ID          string  `json:"ID"`
			Name        string  `json:"Name"`
			ExitCountry string  `json:"ExitCountry"`
			City        string  `json:"City"`
			Tier        int     `json:"Tier"`
			Load        int     `json:"Load"`
			Score       float64 `json:"Score"`
			Status      int     `json:"Status"`
			Servers     []struct {
				EntryIP          string `json:"EntryIP"`
				X25519PublicKey  string `json:"X25519PublicKey"`
				Status           int    `json:"Status"`
				EntryPerProtocol map[string]struct {
					IPv4  string `json:"IPv4"`
					Ports []int  `json:"Ports"`
				} `json:"EntryPerProtocol"`
			} `json:"Servers"`
		} `json:"LogicalServers"`
	}
	if err := c.doJSON(ctx, http.MethodGet, "/vpn/v1/logicals", nil, &resp); err != nil {
		return nil, fmt.Errorf("logicals: %w", err)
	}
	var out []cachedServer
	for _, ls := range resp.LogicalServers {
		if ls.Status != 1 || ls.Tier > maxTier {
			continue
		}
		for _, srv := range ls.Servers {
			if srv.Status != 1 || srv.X25519PublicKey == "" || srv.EntryIP == "" {
				continue
			}
			wgIP := srv.EntryIP
			wgPort := 51820
			if ep, ok := srv.EntryPerProtocol["WireGuardUDP"]; ok {
				if ep.IPv4 != "" {
					wgIP = ep.IPv4
				}
				if len(ep.Ports) > 0 && ep.Ports[0] > 0 {
					wgPort = ep.Ports[0]
				}
			}
			stealthIP := srv.EntryIP
			stealthPort := 443
			if ep, ok := srv.EntryPerProtocol["WireGuardTLS"]; ok {
				if ep.IPv4 != "" {
					stealthIP = ep.IPv4
				}
				if len(ep.Ports) > 0 && ep.Ports[0] > 0 {
					stealthPort = ep.Ports[0]
				}
			}
			out = append(out, cachedServer{
				ID:          ls.ID,
				Name:        ls.Name,
				Country:     ls.ExitCountry,
				City:        ls.City,
				Tier:        ls.Tier,
				Load:        ls.Load,
				Score:       ls.Score,
				EntryIP:     srv.EntryIP,
				WGIP:        wgIP,
				WGPort:      wgPort,
				StealthIP:   stealthIP,
				StealthPort: stealthPort,
				PublicKey:   srv.X25519PublicKey,
			})
			break
		}
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].Score != out[j].Score {
			return out[i].Score < out[j].Score
		}
		return out[i].Load < out[j].Load
	})
	return out, nil
}

func buildSingBoxWireGuardConfig(srv cachedServer, privKey, peerAddr string, peerPort, socksPort, mtu int) ([]byte, error) {
	return buildSingBoxWireGuardConfigWithSchema(srv, privKey, peerAddr, peerPort, socksPort, mtu, "v14")
}

func buildSingBoxWireGuardConfigWithSchema(srv cachedServer, privKey, peerAddr string, peerPort, socksPort, mtu int, schema string) ([]byte, error) {
	if mtu <= 0 {
		mtu = 1280
	}
	var dnsServer map[string]any
	if strings.EqualFold(strings.TrimSpace(schema), "v11") {
		dnsServer = map[string]any{
			"tag":     "proton-dns",
			"address": "tcp://8.8.8.8:53",
			"detour":  "proton-wg",
		}
	} else {
		dnsServer = map[string]any{
			"tag":         "proton-dns",
			"type":        "tcp",
			"server":      "8.8.8.8",
			"server_port": 53,
			"detour":      "proton-wg",
		}
	}
	cfg := map[string]any{
		"log": map[string]any{"level": "warn"},
		"dns": map[string]any{
			"servers":  []map[string]any{dnsServer},
			"strategy": "ipv4_only",
			"final":    "proton-dns",
		},
		"inbounds": []map[string]any{
			{
				"type":        "socks",
				"tag":         "socks-in",
				"listen":      "127.0.0.1",
				"listen_port": socksPort,
			},
		},
		"endpoints": []map[string]any{
			{
				"type":        "wireguard",
				"tag":         "proton-wg",
				"system":      false,
				"mtu":         mtu,
				"address":     []string{"10.2.0.2/32"},
				"private_key": privKey,
				"peers": []map[string]any{
					{
						"address":                       peerAddr,
						"port":                          peerPort,
						"public_key":                    srv.PublicKey,
						"allowed_ips":                   []string{"0.0.0.0/0"},
						"persistent_keepalive_interval": 25,
					},
				},
			},
		},
		"outbounds": []map[string]any{
			{"type": "direct", "tag": "direct"},
		},
		"route": map[string]any{
			"final":                   "proton-wg",
			"default_domain_resolver": "proton-dns",
			"rules": []map[string]any{
				{"action": "sniff"},
				{
					"ip_version": 6,
					"action":     "reject",
				},
				{
					"ip_cidr":  []string{"10.2.0.1/32", "8.8.8.8/32"},
					"action":   "route",
					"outbound": "proton-wg",
				},
			},
		},
	}
	return json.MarshalIndent(cfg, "", "  ")
}

func runStealthBridge(ctx context.Context, serverIP string, port int, sni, dialProxy string) (int, <-chan error, error) {
	udpAddr, err := net.ResolveUDPAddr("udp", "127.0.0.1:0")
	if err != nil {
		return 0, nil, err
	}
	udpConn, err := net.ListenUDP("udp", udpAddr)
	if err != nil {
		return 0, nil, err
	}
	localPort := udpConn.LocalAddr().(*net.UDPAddr).Port

	if sni == "" {
		sni = stealthSNIs[0]
		if ip := net.ParseIP(serverIP).To4(); ip != nil {
			idx := (int(ip[2])*256 + int(ip[3])) % len(stealthSNIs)
			sni = stealthSNIs[idx]
		}
	}
	target := net.JoinHostPort(serverIP, strconv.Itoa(port))
	dialTLS := func(dialCtx context.Context) (*tls.Conn, *FrameWriter, *FrameReader, error) {
		var raw net.Conn
		var err error
		if dp := strings.TrimSpace(dialProxy); dp != "" {
			u, perr := url.Parse(dp)
			if perr != nil {
				return nil, nil, nil, fmt.Errorf("invalid dial-proxy: %w", perr)
			}
			d, derr := proxy.FromURL(u, &net.Dialer{Timeout: 12 * time.Second})
			if derr != nil {
				return nil, nil, nil, fmt.Errorf("dial-proxy setup: %w", derr)
			}
			if cd, ok := d.(proxy.ContextDialer); ok {
				raw, err = cd.DialContext(dialCtx, "tcp", target)
			} else {
				type dialResult struct {
					c   net.Conn
					err error
				}
				ch := make(chan dialResult, 1)
				go func() {
					c, e := d.Dial("tcp", target)
					ch <- dialResult{c: c, err: e}
				}()
				select {
				case res := <-ch:
					raw, err = res.c, res.err
				case <-dialCtx.Done():
					go func() {
						if res := <-ch; res.c != nil {
							_ = res.c.Close()
						}
					}()
					err = dialCtx.Err()
				}
			}
		} else {
			raw, err = (&net.Dialer{Timeout: 4 * time.Second}).DialContext(dialCtx, "tcp", target)
		}
		if err != nil {
			return nil, nil, nil, err
		}
		if tcp, ok := raw.(*net.TCPConn); ok {
			_ = tcp.SetNoDelay(true)
			_ = tcp.SetKeepAlive(true)
		}
		tc := tls.Client(raw, &tls.Config{InsecureSkipVerify: true, ServerName: sni})
		hsTimeout := 8 * time.Second
		if strings.TrimSpace(dialProxy) != "" {
			hsTimeout = 14 * time.Second
		}
		hsCtx, hsCancel := context.WithTimeout(dialCtx, hsTimeout)
		err = tc.HandshakeContext(hsCtx)
		hsCancel()
		if err != nil {
			_ = tc.Close()
			return nil, nil, nil, err
		}
		_ = tc.SetDeadline(time.Time{})
		select {
		case <-dialCtx.Done():
			_ = tc.Close()
			return nil, nil, nil, dialCtx.Err()
		case <-time.After(100 * time.Millisecond):
		}
		return tc, NewFrameWriter(tc), NewFrameReader(tc), nil
	}

	tc, fw, fr, err := dialTLS(ctx)
	if err != nil {
		_ = udpConn.Close()
		return 0, nil, fmt.Errorf("stealth TLS dial %s (sni=%s): %w", target, sni, err)
	}

	errCh := make(chan error, 1)
	var peerMu sync.RWMutex
	var lastPeer *net.UDPAddr

	var connMu sync.Mutex
	var reconnMu sync.Mutex
	var writeMu sync.Mutex
	curConn, curW, curR := tc, fw, fr

	reconnect := func(failedConn net.Conn) error {
		if ctx.Err() != nil {
			return ctx.Err()
		}
		reconnMu.Lock()
		defer reconnMu.Unlock()
		if ctx.Err() != nil {
			return ctx.Err()
		}
		connMu.Lock()
		if curConn != failedConn {
			connMu.Unlock()
			return nil
		}
		old := curConn
		connMu.Unlock()
		if old != nil {
			_ = old.Close()
		}
		nc, nw, nr, err := dialTLS(ctx)
		if err != nil {
			return err
		}
		if ctx.Err() != nil {
			_ = nc.Close()
			return ctx.Err()
		}
		connMu.Lock()
		curConn, curW, curR = nc, nw, nr
		connMu.Unlock()
		return nil
	}

	go func() {
		<-ctx.Done()
		_ = udpConn.Close()
		connMu.Lock()
		if curConn != nil {
			_ = curConn.Close()
		}
		connMu.Unlock()
	}()

	var txCount, rxCount int
	var lastRxNano atomic.Int64
	var firstUnackedTxNano atomic.Int64
	var txSinceRx atomic.Int64
	lastRxNano.Store(time.Now().UnixNano())

	// Watchdog: break silent half-open TLS stalls when tx keeps flowing with zero rx.
	// Uses firstUnackedTxNano (not lastRxNano) so healthy idle-to-active bursts are never killed.
	go func() {
		ticker := time.NewTicker(3 * time.Second)
		defer ticker.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-ticker.C:
				pending := txSinceRx.Load()
				unackedSince := firstUnackedTxNano.Load()
				if pending < 4 || unackedSince == 0 {
					continue
				}
				stallFor := time.Since(time.Unix(0, unackedSince))
				if stallFor >= 12*time.Second {
					fmt.Fprintf(os.Stderr, "[stealth-watchdog] %s rx stalled (%d tx with no rx for %v), reconnecting\n", target, pending, stallFor.Round(time.Millisecond))
					txSinceRx.Store(0)
					firstUnackedTxNano.Store(0)
					lastRxNano.Store(time.Now().UnixNano())
					connMu.Lock()
					c := curConn
					connMu.Unlock()
					if c != nil {
						_ = c.Close()
					}
				}
			}
		}
	}()

	var lastPeerSeenNano atomic.Int64
	go func() {
		buf := make([]byte, 65535)
		for {
			n, addr, err := udpConn.ReadFromUDP(buf)
			if err != nil {
				errCh <- err
				return
			}
			// Pin local UDP peer on first valid WireGuard packet (type 1..4) to prevent return-path hijacking.
			if n >= 4 && buf[0] >= 1 && buf[0] <= 4 && addr.IP.IsLoopback() {
				nowNs := time.Now().UnixNano()
				peerMu.Lock()
				if lastPeer == nil || (lastPeer.IP.Equal(addr.IP) && lastPeer.Port == addr.Port) ||
					time.Since(time.Unix(0, lastPeerSeenNano.Load())) > 30*time.Second {
					lastPeer = addr
					lastPeerSeenNano.Store(nowNs)
				}
				peerMu.Unlock()
			}

			connMu.Lock()
			c, w := curConn, curW
			connMu.Unlock()
			writeMu.Lock()
			if c != nil {
				_ = c.SetWriteDeadline(time.Now().Add(8 * time.Second))
			}
			ft, werr := w.WritePacketWithMeta(buf[:n])
			if c != nil {
				_ = c.SetWriteDeadline(time.Time{})
			}
			writeMu.Unlock()
			err = werr
			if err != nil {
				fmt.Fprintf(os.Stderr, "[stealth-tx-err] %s: %v\n", target, err)
				if recErr := reconnect(c); recErr == nil {
					connMu.Lock()
					nc, nw := curConn, curW
					connMu.Unlock()
					writeMu.Lock()
					if nc != nil {
						_ = nc.SetWriteDeadline(time.Now().Add(8 * time.Second))
					}
					if _, rerr := nw.WritePacketWithMeta(buf[:n]); rerr != nil {
						fmt.Fprintf(os.Stderr, "[stealth-tx-retry-err] %s: %v\n", target, rerr)
					} else {
						txCount++
						if txSinceRx.Add(1) == 1 {
							firstUnackedTxNano.Store(time.Now().UnixNano())
						}
					}
					if nc != nil {
						_ = nc.SetWriteDeadline(time.Time{})
					}
					writeMu.Unlock()
				}
			} else {
				txCount++
				if txSinceRx.Add(1) == 1 {
					firstUnackedTxNano.Store(time.Now().UnixNano())
				}
				if txCount <= 25 && n > 0 {
					wgType, ridx, ctr := inspectWgHeader(buf[:n])
					if wgType == wgDataPrefix {
						fmt.Fprintf(os.Stderr, "[stealth-tx] %s pkt#%d len=%d t=%d wgType=%d ridx=%08x ctr=%d\n", target, txCount, n, ft, wgType, ridx, ctr)
					} else {
						fmt.Fprintf(os.Stderr, "[stealth-tx] %s pkt#%d len=%d t=%d wgType=%d\n", target, txCount, n, ft, wgType)
					}
				}
			}
		}
	}()

	go func() {
		buf := make([]byte, 65535)
		rxBackoff := 300 * time.Millisecond
		for {
			connMu.Lock()
			c, r := curConn, curR
			connMu.Unlock()
			if c != nil {
				// 3x WireGuard 25s keepalive so healthy idle Stealth tunnels do not churn every 45s.
				_ = c.SetReadDeadline(time.Now().Add(75 * time.Second))
			}
			n, ft, err := r.ReadPacketWithMeta(buf)
			if err != nil {
				if ctx.Err() != nil {
					return
				}
				fmt.Fprintf(os.Stderr, "[stealth-rx-err] %s: %v\n", target, err)
				select {
				case <-ctx.Done():
					return
				case <-time.After(rxBackoff):
				}
				if rxBackoff < 12*time.Second {
					rxBackoff *= 2
					if rxBackoff > 12*time.Second {
						rxBackoff = 12 * time.Second
					}
				}
				for {
					if rerr := reconnect(c); rerr == nil {
						lastRxNano.Store(time.Now().UnixNano())
						txSinceRx.Store(0)
						firstUnackedTxNano.Store(0)
						rxBackoff = 300 * time.Millisecond
						break
					} else {
						fmt.Fprintf(os.Stderr, "[stealth-rx-reconnect-err] %s: %v\n", target, rerr)
					}
					select {
					case <-ctx.Done():
						return
					case <-time.After(rxBackoff):
					}
					if rxBackoff < 12*time.Second {
						rxBackoff *= 2
						if rxBackoff > 12*time.Second {
							rxBackoff = 12 * time.Second
						}
					}
				}
				continue
			}
			rxBackoff = 300 * time.Millisecond
			rxCount++
			lastRxNano.Store(time.Now().UnixNano())
			txSinceRx.Store(0)
			firstUnackedTxNano.Store(0)
			if rxCount <= 25 && n > 0 {
				wgType, ridx, ctr := inspectWgHeader(buf[:n])
				if wgType == wgDataPrefix {
					fmt.Fprintf(os.Stderr, "[stealth-rx] %s pkt#%d len=%d t=%d wgType=%d ridx=%08x ctr=%d\n", target, rxCount, n, ft, wgType, ridx, ctr)
				} else {
					fmt.Fprintf(os.Stderr, "[stealth-rx] %s pkt#%d len=%d t=%d wgType=%d\n", target, rxCount, n, ft, wgType)
				}
			}
			peerMu.RLock()
			p := lastPeer
			peerMu.RUnlock()
			if p != nil {
				if _, werr := udpConn.WriteToUDP(buf[:n], p); werr != nil {
					fmt.Fprintf(os.Stderr, "[stealth-udp-write-err] %s: %v\n", target, werr)
				}
			}
		}
	}()

	return localPort, errCh, nil
}

func buildSingBoxWarpWGConfig(srv cachedServer, privKeyB64 string, warpSocksPort, localSocksPort, mtu int, schema string) ([]byte, error) {
	if mtu <= 0 {
		mtu = 1080
	}
	wgAddr := strings.TrimSpace(srv.WGIP)
	if wgAddr == "" {
		wgAddr = srv.EntryIP
	}
	wgPort := srv.WGPort
	if wgPort <= 0 {
		wgPort = 51820
	}
	if warpSocksPort <= 0 {
		warpSocksPort = 10850
	}
	var dnsServer map[string]any
	if strings.EqualFold(strings.TrimSpace(schema), "v11") {
		dnsServer = map[string]any{
			"tag":     "proton-dns",
			"address": "tcp://8.8.8.8:53",
			"detour":  "proton-wg",
		}
	} else {
		dnsServer = map[string]any{
			"tag":         "proton-dns",
			"type":        "tcp",
			"server":      "8.8.8.8",
			"server_port": 53,
			"detour":      "proton-wg",
		}
	}
	cfg := map[string]any{
		"log": map[string]any{"level": "warn"},
		"dns": map[string]any{
			"servers":  []any{dnsServer},
			"strategy": "ipv4_only",
			"final":    "proton-dns",
		},
		"inbounds": []any{
			map[string]any{
				"type":        "socks",
				"tag":         "socks-in",
				"listen":      "127.0.0.1",
				"listen_port": localSocksPort,
			},
		},
		"endpoints": []any{
			map[string]any{
				"type":        "wireguard",
				"tag":         "proton-wg",
				"system":      false,
				"mtu":         mtu,
				"address":     []string{"10.2.0.2/32"},
				"private_key": privKeyB64,
				"detour":      "warp-socks",
				"peers": []any{
					map[string]any{
						"address":                       wgAddr,
						"port":                          wgPort,
						"public_key":                    srv.PublicKey,
						"allowed_ips":                   []string{"0.0.0.0/0"},
						"persistent_keepalive_interval": 25,
					},
				},
			},
		},
		"outbounds": []any{
			map[string]any{
				"type":         "socks",
				"tag":          "warp-socks",
				"server":       "127.0.0.1",
				"server_port":  warpSocksPort,
				"version":      "5",
				"udp_fragment": true,
			},
			map[string]any{
				"type": "direct",
				"tag":  "direct",
			},
		},
		"route": map[string]any{
			"final":                   "proton-wg",
			"default_domain_resolver": "proton-dns",
			"rules": []any{
				map[string]any{"action": "sniff"},
				map[string]any{"ip_version": 6, "action": "reject"},
				map[string]any{"ip_cidr": []string{"10.2.0.1/32", "8.8.8.8/32"}, "action": "route", "outbound": "proton-wg"},
			},
		},
	}
	return json.MarshalIndent(cfg, "", "  ")
}

func emit(v any) {
	b, _ := json.Marshal(v)
	fmt.Println(string(b))
}

func emitErr(msg string) {
	emit(map[string]any{"status": "error", "error": msg})
	os.Exit(1)
}

func writeJSONFile(path string, v any) error {
	b, err := json.MarshalIndent(v, "", "  ")
	if err != nil {
		return err
	}
	dir := filepath.Dir(path)
	tmp, err := os.CreateTemp(dir, ".proton-tmp-*")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()
	_ = tmp.Chmod(0600)
	if _, err := tmp.Write(b); err != nil {
		_ = tmp.Close()
		return err
	}
	if err := tmp.Sync(); err != nil {
		_ = tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if err := os.Rename(tmpPath, path); err != nil {
		return err
	}
	cleanup = false
	return nil
}

func readJSONFile(path string, v any) error {
	b, err := os.ReadFile(path)
	if err != nil {
		return err
	}
	return json.Unmarshal(b, v)
}

func main() {
	if len(os.Args) < 2 {
		fmt.Printf("proton-bridge/%s\nUsage: proton-bridge <version|status|login|refresh|servers|connect|logout>\n", bridgeVersion)
		return
	}
	sub := os.Args[1]
	switch sub {
	case "version":
		fmt.Printf("proton-bridge/%s (srp+stealth)\n", bridgeVersion)
	case "login":
		fs := flag.NewFlagSet("login", flag.ExitOnError)
		stateDir := fs.String("state-dir", ".", "state dir")
		user := fs.String("username", "", "Proton username/email")
		passEnv := fs.String("password-env", "PROTON_PASS", "env var holding password")
		totp := fs.String("totp", "", "optional 2FA code (prefer --totp-env)")
		totpEnv := fs.String("totp-env", "PROTON_TOTP", "env var holding optional 2FA code")
		apiProxy := fs.String("api-proxy", "", "optional proxy URL (e.g. socks5://127.0.0.1:10820)")
		_ = fs.Parse(os.Args[2:])
		pass := os.Getenv(*passEnv)
		totpVal := ""
		if *totpEnv != "" {
			totpVal = strings.TrimSpace(os.Getenv(*totpEnv))
		}
		if totpVal == "" {
			totpVal = strings.TrimSpace(*totp)
		}
		userVal := strings.TrimSpace(*user)
		if userVal == "" {
			userVal = strings.TrimSpace(os.Getenv("PROTON_USER"))
		}
		apiProxyVal := strings.TrimSpace(*apiProxy)
		if apiProxyVal == "" {
			apiProxyVal = strings.TrimSpace(os.Getenv("PROTON_API_PROXY"))
		}
		if userVal == "" || pass == "" {
			emitErr("username and password (via --password-env) are required")
		}
		if err := os.MkdirAll(*stateDir, 0700); err != nil {
			emitErr("failed creating state-dir: " + err.Error())
		}
		cli, err := newAPIClient(apiProxyVal)
		if err != nil {
			emitErr(err.Error())
		}
		ctx, cancel := context.WithTimeout(context.Background(), 45*time.Second)
		defer cancel()
		sess, err := cli.login(ctx, userVal, pass, totpVal)
		if err != nil {
			emitErr(err.Error())
		}
		cert, err := cli.requestCert(ctx)
		if err != nil {
			emitErr(err.Error())
		}
		servers, err := cli.fetchServers(ctx, sess.MaxTier)
		if err != nil {
			emitErr(err.Error())
		}
		if err := writeJSONFile(filepath.Join(*stateDir, "session.json"), sess); err != nil {
			emitErr("failed saving session.json: " + err.Error())
		}
		if err := writeJSONFile(filepath.Join(*stateDir, "wg_cert.json"), cert); err != nil {
			emitErr("failed saving wg_cert.json: " + err.Error())
		}
		if err := writeJSONFile(filepath.Join(*stateDir, "servers.json"), serverCacheFile{UpdatedAt: time.Now().UTC(), Servers: servers}); err != nil {
			emitErr("failed saving servers.json: " + err.Error())
		}
		emit(map[string]any{
			"status":          "ok",
			"username":        sess.Username,
			"plan":            sess.PlanName,
			"max_tier":        sess.MaxTier,
			"server_count":    len(servers),
			"cert_expires_at": cert.ExpiresAt.Format(time.RFC3339),
		})
	case "refresh":
		fs := flag.NewFlagSet("refresh", flag.ExitOnError)
		stateDir := fs.String("state-dir", ".", "state dir")
		apiProxy := fs.String("api-proxy", "", "optional proxy URL (e.g. socks5://127.0.0.1:10820)")
		_ = fs.Parse(os.Args[2:])
		var sess protonSession
		if err := readJSONFile(filepath.Join(*stateDir, "session.json"), &sess); err != nil {
			emitErr("not logged in — sign in first: " + err.Error())
		}
		if strings.TrimSpace(sess.UID) == "" || strings.TrimSpace(sess.AccessToken) == "" {
			emitErr("saved Proton session is incomplete — please sign in again")
		}
		apiProxyVal := strings.TrimSpace(*apiProxy)
		if apiProxyVal == "" {
			apiProxyVal = strings.TrimSpace(os.Getenv("PROTON_API_PROXY"))
		}
		cli, err := newAPIClient(apiProxyVal)
		if err != nil {
			emitErr(err.Error())
		}
		cli.uid = sess.UID
		cli.token = sess.AccessToken
		ctx, cancel := context.WithTimeout(context.Background(), 35*time.Second)
		defer cancel()
		servers, err := cli.fetchServers(ctx, sess.MaxTier)
		if err != nil {
			emitErr("failed refreshing Proton servers: " + err.Error())
		}
		if err := writeJSONFile(filepath.Join(*stateDir, "servers.json"), serverCacheFile{UpdatedAt: time.Now().UTC(), Servers: servers}); err != nil {
			emitErr("failed saving servers.json: " + err.Error())
		}
		var cert wgCertCache
		errC := readJSONFile(filepath.Join(*stateDir, "wg_cert.json"), &cert)
		if errC != nil || cert.ExpiresAt.IsZero() || time.Now().UTC().After(cert.ExpiresAt.Add(-24*time.Hour)) {
			if newCert, cErr := cli.requestCert(ctx); cErr == nil && newCert != nil {
				cert = *newCert
				_ = writeJSONFile(filepath.Join(*stateDir, "wg_cert.json"), newCert)
			}
		}
		ccMap := make(map[string]bool)
		var countries []string
		for _, srv := range servers {
			cc := strings.ToUpper(strings.TrimSpace(srv.Country))
			if cc != "" && !ccMap[cc] {
				ccMap[cc] = true
				countries = append(countries, cc)
			}
		}
		sort.Strings(countries)
		emit(map[string]any{
			"status":          "ok",
			"logged_in":       true,
			"username":        sess.Username,
			"plan":            sess.PlanName,
			"max_tier":        sess.MaxTier,
			"server_count":    len(servers),
			"cert_expires_at": cert.ExpiresAt.Format(time.RFC3339),
			"cert_expired":    !cert.ExpiresAt.IsZero() && time.Now().UTC().After(cert.ExpiresAt),
			"countries":       countries,
		})
	case "status":
		fs := flag.NewFlagSet("status", flag.ExitOnError)
		stateDir := fs.String("state-dir", ".", "state dir")
		_ = fs.Parse(os.Args[2:])
		var sess protonSession
		var cert wgCertCache
		var sc serverCacheFile
		errS := readJSONFile(filepath.Join(*stateDir, "session.json"), &sess)
		errC := readJSONFile(filepath.Join(*stateDir, "wg_cert.json"), &cert)
		errV := readJSONFile(filepath.Join(*stateDir, "servers.json"), &sc)
		if errS != nil || errC != nil || errV != nil || len(sc.Servers) == 0 {
			emit(map[string]any{
				"status":       "ok",
				"logged_in":    false,
				"server_count": 0,
				"countries":    []string{},
			})
			return
		}
		ccMap := make(map[string]bool)
		var countries []string
		for _, s := range sc.Servers {
			cc := strings.ToUpper(strings.TrimSpace(s.Country))
			if cc != "" && !ccMap[cc] {
				ccMap[cc] = true
				countries = append(countries, cc)
			}
		}
		sort.Strings(countries)
		emit(map[string]any{
			"status":          "ok",
			"logged_in":       true,
			"username":        sess.Username,
			"plan":            sess.PlanName,
			"max_tier":        sess.MaxTier,
			"server_count":    len(sc.Servers),
			"cert_expires_at": cert.ExpiresAt.Format(time.RFC3339),
			"cert_expired":    !cert.ExpiresAt.IsZero() && time.Now().UTC().After(cert.ExpiresAt),
			"countries":       countries,
		})
	case "servers":
		fs := flag.NewFlagSet("servers", flag.ExitOnError)
		stateDir := fs.String("state-dir", ".", "state dir")
		country := fs.String("country", "", "optional country filter")
		_ = fs.Parse(os.Args[2:])
		var sc serverCacheFile
		if err := readJSONFile(filepath.Join(*stateDir, "servers.json"), &sc); err != nil {
			emitErr("not logged in or no cached servers: " + err.Error())
		}
		list := make([]cachedServer, 0)
		cFilter := strings.ToUpper(strings.TrimSpace(*country))
		for _, s := range sc.Servers {
			if cFilter != "" && cFilter != "AUTO" && !strings.EqualFold(s.Country, cFilter) {
				continue
			}
			list = append(list, s)
		}
		emit(map[string]any{"status": "ok", "count": len(list), "servers": list})
	case "connect":
		fs := flag.NewFlagSet("connect", flag.ExitOnError)
		stateDir := fs.String("state-dir", ".", "state dir")
		cfgOut := fs.String("singbox-config", "", "path to write sing-box WireGuard JSON")
		socksPort := fs.Int("socks-port", 10820, "local SOCKS5 port")
		country := fs.String("country", "AUTO", "country code or AUTO")
		serverName := fs.String("server", "", "specific server name (e.g. NL-FREE#1)")
		mode := fs.String("mode", "warp-wg", "warp-wg, stealth, or wireguard")
		warpSocksPort := fs.Int("warp-socks-port", 10850, "local WARP MASQUE SOCKS5 port for warp-wg mode")
		sbSchema := fs.String("singbox-schema", "v14", "sing-box DNS schema: v14 (default) or v11 (legacy)")
		sni := fs.String("sni", "", "optional TLS SNI for stealth")
		dialProxy := fs.String("dial-proxy", "", "optional SOCKS5 upstream proxy for chaining")
		_ = fs.Parse(os.Args[2:])
		if *cfgOut == "" {
			emitErr("--singbox-config is required")
		}
		var cert wgCertCache
		if err := readJSONFile(filepath.Join(*stateDir, "wg_cert.json"), &cert); err != nil {
			emitErr("no WireGuard cert cached — login first: " + err.Error())
		}
		if !cert.ExpiresAt.IsZero() && time.Now().UTC().After(cert.ExpiresAt.Add(-5*time.Minute)) {
			emitErr("Proton WireGuard certificate expired (" + cert.ExpiresAt.Format(time.RFC3339) + ") — re-login in Proton tab to renew")
		}
		var sc serverCacheFile
		if err := readJSONFile(filepath.Join(*stateDir, "servers.json"), &sc); err != nil || len(sc.Servers) == 0 {
			emitErr("no servers cached — login first")
		}
		var candidates []cachedServer
		wantSrv := strings.TrimSpace(*serverName)
		wantCC := strings.ToUpper(strings.TrimSpace(*country))
		for _, s := range sc.Servers {
			if wantSrv != "" {
				if strings.EqualFold(s.Name, wantSrv) {
					candidates = append(candidates, s)
					break
				}
				continue
			}
			if wantCC == "" || wantCC == "AUTO" || strings.EqualFold(s.Country, wantCC) {
				candidates = append(candidates, s)
				if len(candidates) >= 25 {
					break
				}
			}
		}
		if len(candidates) == 0 {
			if wantSrv != "" {
				emitErr("requested Proton server not found: " + wantSrv)
			}
			if wantCC != "" && wantCC != "AUTO" {
				emitErr("no Proton servers available for requested country: " + wantCC)
			}
			candidates = append(candidates, sc.Servers[0])
		}
		m := strings.ToLower(strings.TrimSpace(*mode))
		if m == "warp-wg" || m == "warp" {
			picked := &candidates[0]
			wgIP := strings.TrimSpace(picked.WGIP)
			if wgIP == "" {
				wgIP = picked.EntryIP
			}
			// Keep inner WG MTU at 1080 so WG(32B)+IP/UDP(28B)+MASQUE(1B) = 1141B fits inside every QUIC H3 datagram without DatagramTooLargeError.
			raw, err := buildSingBoxWarpWGConfig(*picked, cert.PrivateKeyBase64, *warpSocksPort, *socksPort, 1080, *sbSchema)
			if err != nil {
				emitErr(err.Error())
			}
			if dir := filepath.Dir(*cfgOut); dir != "" && dir != "." {
				_ = os.MkdirAll(dir, 0o700)
			}
			if err := os.WriteFile(*cfgOut, raw, 0600); err != nil {
				emitErr(err.Error())
			}
			emit(map[string]any{
				"status":    "ready",
				"transport": "warp-wg",
				"server":    picked.Name,
				"country":   picked.Country,
				"city":      picked.City,
				"entry_ip":  wgIP,
			})
			return
		}
		if m == "wireguard" || m == "direct" {
			picked := &candidates[0]
			wgIP := strings.TrimSpace(picked.WGIP)
			if wgIP == "" {
				wgIP = picked.EntryIP
			}
			wgPort := picked.WGPort
			if wgPort <= 0 {
				wgPort = 51820
			}
			raw, err := buildSingBoxWireGuardConfigWithSchema(*picked, cert.PrivateKeyBase64, wgIP, wgPort, *socksPort, 1200, *sbSchema)
			if err != nil {
				emitErr(err.Error())
			}
			if dir := filepath.Dir(*cfgOut); dir != "" && dir != "." {
				_ = os.MkdirAll(dir, 0o700)
			}
			if err := os.WriteFile(*cfgOut, raw, 0600); err != nil {
				emitErr(err.Error())
			}
			emit(map[string]any{
				"status":    "ready",
				"transport": "wireguard",
				"server":    picked.Name,
				"country":   picked.Country,
				"city":      picked.City,
				"entry_ip":  wgIP,
			})
			return
		}
		if m != "" && m != "stealth" {
			emitErr("unknown --mode: " + m)
		}
		ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
		defer stop()

		type raceRes struct {
			idx       int
			srv       cachedServer
			localPort int
			errCh     <-chan error
			cancel    context.CancelFunc
			err       error
		}
		// Cap parallel Stealth TLS handshake races to 6 in all modes to avoid flooding upstream/ISP DPI.
		if len(candidates) > 6 {
			candidates = candidates[:6]
		}
		resCh := make(chan raceRes, len(candidates))
		cancels := make([]context.CancelFunc, len(candidates))
		for idx, cand := range candidates {
			i := idx
			c := cand
			if strings.TrimSpace(c.StealthIP) == "" {
				c.StealthIP = c.EntryIP
			}
			if c.StealthPort <= 0 {
				c.StealthPort = 443
			}
			cCtx, cCancel := context.WithCancel(ctx)
			cancels[i] = cCancel
			go func() {
				lp, ech, err := runStealthBridge(cCtx, c.StealthIP, c.StealthPort, *sni, *dialProxy)
				if err != nil {
					cCancel()
				}
				resCh <- raceRes{idx: i, srv: c, localPort: lp, errCh: ech, cancel: cCancel, err: err}
			}()
		}
		var picked *cachedServer
		var localPort int
		var errCh <-chan error
		var winCancel context.CancelFunc
		var lastErr error
		remaining := len(candidates)
		for i := 0; i < len(candidates); i++ {
			r := <-resCh
			remaining--
			if r.err == nil && picked == nil {
				sCopy := r.srv
				picked = &sCopy
				localPort = r.localPort
				errCh = r.errCh
				winCancel = r.cancel
				for j, cfn := range cancels {
					if j != r.idx && cfn != nil {
						cfn()
					}
				}
				break
			}
			if r.cancel != nil {
				r.cancel()
			}
			if r.err != nil {
				lastErr = r.err
			}
		}
		if remaining > 0 {
			go func(rem int) {
				for j := 0; j < rem; j++ {
					r := <-resCh
					if r.cancel != nil {
						r.cancel()
					}
				}
			}(remaining)
		}
		if picked == nil {
			emitErr(fmt.Sprintf("all %d stealth candidates failed: %v", len(candidates), lastErr))
		}
		defer winCancel()
		raw, err := buildSingBoxWireGuardConfigWithSchema(*picked, cert.PrivateKeyBase64, "127.0.0.1", localPort, *socksPort, 1200, *sbSchema)
		if err != nil {
			winCancel()
			emitErr(err.Error())
		}
		if dir := filepath.Dir(*cfgOut); dir != "" && dir != "." {
			if mkErr := os.MkdirAll(dir, 0o700); mkErr != nil {
				winCancel()
				emitErr("failed creating config dir: " + mkErr.Error())
			}
		}
		if err := os.WriteFile(*cfgOut, raw, 0600); err != nil {
			winCancel()
			emitErr(err.Error())
		}
		emit(map[string]any{
			"status":       "ready",
			"transport":    "stealth",
			"server":       picked.Name,
			"country":      picked.Country,
			"city":         picked.City,
			"entry_ip":     picked.StealthIP,
			"stealth_port": picked.StealthPort,
			"local_udp":    localPort,
		})
		select {
		case <-ctx.Done():
		case <-errCh:
		}
	case "logout":
		fs := flag.NewFlagSet("logout", flag.ExitOnError)
		stateDir := fs.String("state-dir", ".", "state dir")
		_ = fs.Parse(os.Args[2:])
		_ = os.Remove(filepath.Join(*stateDir, "session.json"))
		_ = os.Remove(filepath.Join(*stateDir, "wg_cert.json"))
		_ = os.Remove(filepath.Join(*stateDir, "servers.json"))
		emit(map[string]any{"status": "ok"})
	default:
		emitErr("unknown command: " + sub)
	}
}