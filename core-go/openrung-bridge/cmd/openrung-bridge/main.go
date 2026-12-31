package main

import (
	"context"
	"crypto/ecdsa"
	"crypto/elliptic"
	"crypto/rand"
	"crypto/x509"
	"encoding/hex"
	"encoding/json"
	"encoding/pem"
	"errors"
	"flag"
	"fmt"
	"net"
	"net/url"
	"os"
	"os/signal"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/openrung/openrung/brokerapi"
	"github.com/openrung/openrung/wsscore"
)

const bridgeVersion = "1.0.4"
const defaultDirectPoolSize = 3

type relaySummary struct {
	ID          string `json:"id"`
	Label       string `json:"label"`
	Country     string `json:"country"`
	CountryCode string `json:"country_code"`
	City        string `json:"city,omitempty"`
	NodeClass   string `json:"node_class"`
	LatencyMs   int    `json:"latency_ms"`
	HasWSS      bool   `json:"has_wss"`
}

type listOutput struct {
	BrokerURL string         `json:"broker_url"`
	Count     int            `json:"count"`
	Relays    []relaySummary `json:"relays"`
}

type connectOutput struct {
	Status         string `json:"status"`
	Transport      string `json:"transport"`
	BrokerURL      string `json:"broker_url"`
	RelayID        string `json:"relay_id"`
	RelayLabel     string `json:"relay_label"`
	Country        string `json:"country"`
	CountryCode    string `json:"country_code"`
	NodeClass      string `json:"node_class"`
	Address        string   `json:"address"`
	Port           int      `json:"port"`
	PoolAddresses  []string `json:"pool_addresses,omitempty"`
	PoolSize       int      `json:"pool_size,omitempty"`
	ServerName     string   `json:"server_name"`
	LatencyMs      int      `json:"latency_ms"`
	LeaseExpiresAt string   `json:"lease_expires_at,omitempty"`
	XrayConfigPath string   `json:"xray_config_path,omitempty"`
	Note           string   `json:"note"`
}

func main() {
	if len(os.Args) < 2 {
		usage()
		os.Exit(2)
	}

	switch os.Args[1] {
	case "version", "-v", "--version":
		fmt.Printf("openrung-bridge/%s (brokerapi/0.13.1 wsscore/0.9.0)\n", bridgeVersion)
	case "list":
		if err := runList(os.Args[2:]); err != nil {
			if errors.Is(err, flag.ErrHelp) {
				os.Exit(0)
			}
			emitError(err)
			os.Exit(1)
		}
	case "connect":
		if err := runConnect(os.Args[2:]); err != nil {
			if errors.Is(err, flag.ErrHelp) {
				os.Exit(0)
			}
			emitError(err)
			os.Exit(1)
		}
	default:
		usage()
		os.Exit(2)
	}
}

func usage() {
	fmt.Fprintln(os.Stderr, "Usage: openrung-bridge <version|list|connect> [flags]")
}

func emitError(err error) {
	b, mErr := json.Marshal(map[string]string{
		"status": "error",
		"error":  err.Error(),
	})
	if mErr != nil {
		fmt.Fprintf(os.Stderr, "openrung-bridge error: %v\n", err)
		return
	}
	fmt.Println(string(b))
}

func isPrivateOrLocalHost(host string) bool {
	h := strings.ToLower(strings.TrimSpace(host))
	if h == "" || h == "localhost" || strings.HasSuffix(h, ".local") || strings.HasSuffix(h, ".internal") {
		return true
	}
	if ip := net.ParseIP(strings.Trim(h, "[]")); ip != nil {
		if ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() || ip.IsLinkLocalMulticast() || ip.IsUnspecified() {
			return true
		}
		// CGNAT 100.64.0.0/10
		if v4 := ip.To4(); v4 != nil && v4[0] == 100 && v4[1] >= 64 && v4[1] <= 127 {
			return true
		}
	}
	return false
}

func validateBrokerOverride(raw string) (string, error) {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return "", nil
	}
	u, err := url.Parse(trimmed)
	if err != nil {
		return "", fmt.Errorf("invalid broker URL: %w", err)
	}
	if !strings.EqualFold(u.Scheme, "https") {
		return "", fmt.Errorf("broker URL must use https:// scheme")
	}
	if isPrivateOrLocalHost(u.Hostname()) {
		return "", fmt.Errorf("broker URL host %q is not allowed", u.Hostname())
	}
	return trimmed, nil
}

func validateWSSTicketURL(raw string) error {
	trimmed := strings.TrimSpace(raw)
	if trimmed == "" {
		return errors.New("empty WSS ticket URL")
	}
	u, err := url.Parse(trimmed)
	if err != nil {
		return fmt.Errorf("invalid WSS ticket URL: %w", err)
	}
	if !strings.EqualFold(u.Scheme, "wss") {
		return fmt.Errorf("WSS ticket URL must use wss:// scheme, got %q", u.Scheme)
	}
	if isPrivateOrLocalHost(u.Hostname()) {
		return fmt.Errorf("WSS ticket URL host %q is not allowed", u.Hostname())
	}
	return nil
}

func resolveStateDir(explicit string) (string, error) {
	if d := strings.TrimSpace(explicit); d != "" {
		return d, nil
	}
	if cfgDir, err := os.UserConfigDir(); err == nil && strings.TrimSpace(cfgDir) != "" {
		return filepath.Join(cfgDir, "pnifox", "openrung"), nil
	}
	if homeDir, err := os.UserHomeDir(); err == nil && strings.TrimSpace(homeDir) != "" {
		return filepath.Join(homeDir, ".config", "pnifox", "openrung"), nil
	}
	return "", errors.New("cannot resolve private state directory (pass --state-dir)")
}

func writeFileAtomic0600(path string, data []byte) error {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(dir, ".openrung_*.tmp")
	if err != nil {
		return err
	}
	tmpPath := tmp.Name()
	cleanup := func() {
		_ = tmp.Close()
		_ = os.Remove(tmpPath)
	}
	if err := tmp.Chmod(0o600); err != nil {
		cleanup()
		return err
	}
	if _, err := tmp.Write(data); err != nil {
		cleanup()
		return err
	}
	if err := tmp.Sync(); err != nil {
		cleanup()
		return err
	}
	if err := tmp.Close(); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	if err := os.Rename(tmpPath, path); err != nil {
		_ = os.Remove(tmpPath)
		return err
	}
	_ = os.Chmod(path, 0o600)
	return nil
}

func newBrokerClient() *brokerapi.Client {
	return brokerapi.NewClient(brokerapi.NewHTTPClient(20*time.Second), brokerapi.Options{
		AppVersion: "pnifox-3.3.2",
	})
}

func discoverBroker(ctx context.Context, client *brokerapi.Client, brokerOverride string, limit int) (brokerapi.Fetch, brokerapi.Candidates, error) {
	candidates := brokerapi.BrokerCandidates(brokerOverride)
	var lastErr error
	for attempt := 0; attempt < 2; attempt++ {
		tryCtx, cancel := context.WithTimeout(ctx, 20*time.Second)
		fetch, err := client.FirstReachable(tryCtx, candidates, brokerapi.ListOptions{
			Limit:   limit,
			Stagger: 500 * time.Millisecond,
		})
		cancel()
		if err == nil {
			return fetch, candidates, nil
		}
		lastErr = err
		if attempt == 0 {
			select {
			case <-ctx.Done():
				return brokerapi.Fetch{}, candidates, ctx.Err()
			case <-time.After(300 * time.Millisecond):
			}
		}
	}
	return brokerapi.Fetch{}, candidates, lastErr
}

func runList(args []string) error {
	fs := flag.NewFlagSet("list", flag.ContinueOnError)
	limit := fs.Int("limit", 20, "maximum relays to fetch")
	country := fs.String("country", "", "optional ISO-2 country code filter (e.g. US, DE, JP)")
	stateDir := fs.String("state-dir", "", "directory for persistent anonymous device key")
	probe := fs.Bool("probe", true, "probe TCP latency for top relays")
	brokerOverride := fs.String("broker", "", "optional broker URL override")
	timeoutSec := fs.Int("timeout", 30, "overall discovery timeout in seconds")
	if err := fs.Parse(args); err != nil {
		return err
	}

	reqLimit := *limit
	if reqLimit < 1 {
		reqLimit = 1
	}
	if reqLimit > 20 {
		reqLimit = 20
	}

	if *timeoutSec <= 0 {
		*timeoutSec = 30
	}
	ctx, cancel := context.WithTimeout(context.Background(), time.Duration(*timeoutSec)*time.Second)
	defer cancel()

	safeBroker, bErr := validateBrokerOverride(*brokerOverride)
	if bErr != nil {
		return bErr
	}
	client := newBrokerClient()
	fetch, candidates, err := discoverBroker(ctx, client, safeBroker, reqLimit)
	if err != nil {
		return fmt.Errorf("broker discovery failed: %w", err)
	}

	var decoded brokerapi.RelayListResponse
	if err := json.Unmarshal(fetch.RelayList.JSON(), &decoded); err != nil {
		return fmt.Errorf("decode relay list: %w", err)
	}

	relaysToUse := decoded.Relays
	cc := strings.ToUpper(strings.TrimSpace(*country))
	if cc != "" && cc != "AUTO" {
		relaysToUse = filterRelays(decoded.Relays, "", cc)
		if len(relaysToUse) < 2 {
			dir, dErr := resolveStateDir(*stateDir)
			if dErr != nil {
				fmt.Fprintf(os.Stderr, "[openrung] warn: resolve state dir: %v\n", dErr)
			} else if privKey, kErr := loadOrCreateDeviceKey(filepath.Join(dir, "openrung_device_key.pem")); kErr != nil {
				fmt.Fprintf(os.Stderr, "[openrung] warn: load device key: %v\n", kErr)
			} else {
				authURLs := []string{fetch.BrokerURL}
				for _, u := range candidates.URLs {
					if u != fetch.BrokerURL {
						authURLs = append(authURLs, u)
					}
				}
				for _, u := range authURLs {
					trySNI := true
					if u == fetch.BrokerURL && !brokerapi.EndpointUnboundBrokerFront(u) {
						trySNI = fetch.AzureSNI
					}
					authCtx := brokerapi.WithAzureSNI(ctx, trySNI)
					cCtx, cCancel := context.WithTimeout(authCtx, 10*time.Second)
					challenge, cErr := client.RequestUserChallenge(cCtx, u)
					cCancel()
					if cErr != nil {
						continue
					}
					authReq, sErr := brokerapi.SignUserAuth(privKey, challenge.Challenge)
					if sErr != nil {
						break
					}
					aCtx, aCancel := context.WithTimeout(authCtx, 10*time.Second)
					aResp, aErr := client.AuthenticateUser(aCtx, u, authReq)
					aCancel()
					if aErr != nil {
						continue
					}
					rCtx, rCancel := context.WithTimeout(authCtx, 10*time.Second)
					accResp, accErr := client.RequestAccess(rCtx, u, brokerapi.AccessRequest{
						Limit:       5,
						Country:     cc,
						AccessToken: aResp.AccessToken,
					})
					rCancel()
					if accErr == nil && len(accResp.Relays) > 0 {
						seen := map[string]bool{}
						var merged []brokerapi.RelayDescriptor
						for _, r := range relaysToUse {
							seen[r.ID] = true
							merged = append(merged, r)
						}
						for _, r := range filterRelays(accResp.Relays, "", cc) {
							if !seen[r.ID] {
								seen[r.ID] = true
								merged = append(merged, r)
							}
						}
						relaysToUse = merged
						break
					}
				}
			}
		}
	}

	summaries := make([]relaySummary, len(relaysToUse))
	for i, r := range relaysToUse {
		label := r.Label
		if label == "" {
			label = r.ID
		}
		summaries[i] = relaySummary{
			ID:          r.ID,
			Label:       label,
			Country:     r.Country,
			CountryCode: r.CountryCode,
			City:        r.City,
			NodeClass:   r.NodeClass,
			LatencyMs:   -1,
			HasWSS:      len(r.WSSFronts) > 0,
		}
	}

	if *probe && len(relaysToUse) > 0 {
		maxProbe := len(relaysToUse)
		if maxProbe > 16 {
			maxProbe = 16
		}
		var wg sync.WaitGroup
		for i := 0; i < maxProbe; i++ {
			wg.Add(1)
			go func(idx int, rel brokerapi.RelayDescriptor) {
				defer wg.Done()
				if ms := probeTCP(ctx, rel.PublicHost, rel.PublicPort, 3*time.Second); ms >= 0 {
					summaries[idx].LatencyMs = ms
				}
			}(i, relaysToUse[i])
		}
		wg.Wait()

		sort.SliceStable(summaries, func(i, j int) bool {
			li, lj := summaries[i].LatencyMs, summaries[j].LatencyMs
			if li >= 0 && lj >= 0 {
				return li < lj
			}
			return li >= 0
		})
	}

	out := listOutput{
		BrokerURL: fetch.BrokerURL,
		Count:     len(summaries),
		Relays:    summaries,
	}
	b, err := json.MarshalIndent(out, "", "  ")
	if err != nil {
		return err
	}
	fmt.Println(string(b))
	return nil
}

func filterRelays(relays []brokerapi.RelayDescriptor, relayID, country string) []brokerapi.RelayDescriptor {
	rid := strings.TrimSpace(relayID)
	cc := strings.ToUpper(strings.TrimSpace(country))
	if rid == "" && cc == "" {
		return relays
	}
	var filtered []brokerapi.RelayDescriptor
	for _, r := range relays {
		if rid != "" && r.ID != rid && !strings.EqualFold(r.Label, rid) {
			continue
		}
		if cc != "" && !strings.EqualFold(r.CountryCode, cc) {
			continue
		}
		filtered = append(filtered, r)
	}
	return filtered
}

func hasUsableClientID(relays []brokerapi.RelayDescriptor) bool {
	if len(relays) == 0 {
		return false
	}
	for _, r := range relays {
		if strings.TrimSpace(r.ClientID) == "" {
			return false
		}
	}
	return true
}

func buildWSSBrokerURLs(primary string, candidates []string) []string {
	seen := make(map[string]struct{}, len(candidates)+1)
	var exact []string
	addIfExact := func(raw string) {
		u := strings.TrimSpace(raw)
		if u == "" {
			return
		}
		if _, dup := seen[u]; dup {
			return
		}
		if brokerapi.EndpointUnboundBrokerFront(u) {
			return
		}
		seen[u] = struct{}{}
		exact = append(exact, u)
	}
	addIfExact(primary)
	for _, u := range candidates {
		addIfExact(u)
	}
	return exact
}

func runConnect(args []string) error {
	fs := flag.NewFlagSet("connect", flag.ContinueOnError)
	relayID := fs.String("relay-id", "", "specific relay ID or label to connect to")
	country := fs.String("country", "", "optional ISO-2 country code (e.g. DE, FI, US)")
	mode := fs.String("mode", "auto", "transport mode: auto, direct, or wss")
	stateDir := fs.String("state-dir", "", "directory for persistent anonymous device key")
	socksPort := fs.Int("socks-port", 10822, "local SOCKS5 port for generated Xray config")
	httpPort := fs.Int("http-port", 0, "optional local HTTP proxy port (0 = disabled)")
	xrayConfigPath := fs.String("xray-config", "", "path to write generated Xray VLESS+REALITY JSON config")
	brokerOverride := fs.String("broker", "", "optional broker URL override")
	timeoutSec := fs.Int("timeout", 90, "overall connection setup timeout in seconds")
	keepAlive := fs.Bool("keep-alive", false, "stay running even in direct mode until SIGTERM")
	if err := fs.Parse(args); err != nil {
		return err
	}

	normalizedMode := strings.ToLower(strings.TrimSpace(*mode))
	if normalizedMode == "reality" {
		normalizedMode = "direct"
	}
	if normalizedMode != "auto" && normalizedMode != "direct" && normalizedMode != "wss" {
		return fmt.Errorf("invalid mode %q (want auto, direct, or wss)", *mode)
	}
	if *socksPort < 1 || *socksPort > 65535 {
		return fmt.Errorf("invalid --socks-port %d (want 1..65535)", *socksPort)
	}
	if *httpPort < 0 || *httpPort > 65535 {
		return fmt.Errorf("invalid --http-port %d (want 0 or 1..65535)", *httpPort)
	}
	if *httpPort > 0 && *httpPort == *socksPort {
		return fmt.Errorf("--http-port (%d) must not equal --socks-port", *httpPort)
	}
	safeBroker, bErr := validateBrokerOverride(*brokerOverride)
	if bErr != nil {
		return bErr
	}
	if *timeoutSec <= 0 {
		*timeoutSec = 90
	}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()

	setupCtx, setupCancel := context.WithTimeout(ctx, time.Duration(*timeoutSec)*time.Second)
	defer setupCancel()

	client := newBrokerClient()
	fetch, candidates, err := discoverBroker(setupCtx, client, safeBroker, 20)
	if err != nil {
		return fmt.Errorf("broker discovery failed: %w", err)
	}
	brokerURL := fetch.BrokerURL
	useAzureSNI := fetch.AzureSNI

	var decoded brokerapi.RelayListResponse
	if err := json.Unmarshal(fetch.RelayList.JSON(), &decoded); err != nil {
		return fmt.Errorf("decode relay list: %w", err)
	}

	reqRelayID := strings.TrimSpace(*relayID)
	reqCountry := strings.ToUpper(strings.TrimSpace(*country))
	if reqCountry == "AUTO" {
		reqCountry = ""
	}
	if reqRelayID != "" {
		reqCountry = ""
	}
	relays := filterRelays(decoded.Relays, reqRelayID, reqCountry)
	leaseExpiresAt := ""
	idRand, rErr := randomHex(6)
	if rErr != nil {
		return fmt.Errorf("generate client identity: %w", rErr)
	}
	clientIdentityID := "pnifox-" + idRand

	// If directory descriptors omit client_id (per-user lease mode), perform anonymous ECDSA auth + RequestAccess
	if !hasUsableClientID(relays) {
		dir, dErr := resolveStateDir(*stateDir)
		if dErr != nil {
			return fmt.Errorf("state dir: %w", dErr)
		}
		privKey, kErr := loadOrCreateDeviceKey(filepath.Join(dir, "openrung_device_key.pem"))
		if kErr != nil {
			return fmt.Errorf("device key: %w", kErr)
		}

		authURLs := []string{brokerURL}
		for _, u := range candidates.URLs {
			if u != brokerURL {
				authURLs = append(authURLs, u)
			}
		}
		var lastAuthErr error
		for _, u := range authURLs {
			trySNI := true
			if u == brokerURL && !brokerapi.EndpointUnboundBrokerFront(u) {
				trySNI = useAzureSNI
			}
			authCtx := brokerapi.WithAzureSNI(setupCtx, trySNI)
			cCtx, cCancel := context.WithTimeout(authCtx, 12*time.Second)
			challenge, cErr := client.RequestUserChallenge(cCtx, u)
			cCancel()
			if cErr != nil {
				lastAuthErr = cErr
				continue
			}
			authReq, sErr := brokerapi.SignUserAuth(privKey, challenge.Challenge)
			if sErr != nil {
				return fmt.Errorf("sign user auth: %w", sErr)
			}
			aCtx, aCancel := context.WithTimeout(authCtx, 12*time.Second)
			aResp, aErr := client.AuthenticateUser(aCtx, u, authReq)
			aCancel()
			if aErr != nil {
				lastAuthErr = aErr
				continue
			}
			rCtx, rCancel := context.WithTimeout(authCtx, 12*time.Second)
			accResp, accErr := client.RequestAccess(rCtx, u, brokerapi.AccessRequest{
				Limit:       5,
				RelayID:     reqRelayID,
				Country:     reqCountry,
				AccessToken: aResp.AccessToken,
			})
			rCancel()
			if accErr != nil {
				lastAuthErr = accErr
				continue
			}
			relays = filterRelays(accResp.Relays, reqRelayID, reqCountry)
			if len(relays) == 0 {
				if reqCountry != "" {
					lastAuthErr = fmt.Errorf("no OpenRung relays currently available for country %s", reqCountry)
				} else {
					lastAuthErr = errors.New("broker returned no matching OpenRung relays")
				}
				continue
			}
			brokerURL = u
			useAzureSNI = trySNI
			clientIdentityID = aResp.UserID
			if !accResp.LeaseExpiresAt.IsZero() {
				leaseExpiresAt = accResp.LeaseExpiresAt.UTC().Format(time.RFC3339)
			}
			lastAuthErr = nil
			break
		}
		if lastAuthErr != nil {
			return fmt.Errorf("relay access auth failed: %w", lastAuthErr)
		}
	}

	if len(relays) == 0 {
		return errors.New("no matching OpenRung relays found")
	}

	var chosen brokerapi.RelayDescriptor
	chosenLatency := -1
	transport := "direct"
	targetHost := ""
	targetPort := 0
	var directTargets []xrayTarget
	var poolAddresses []string
	var wssClient *wsscore.Client

	if normalizedMode == "auto" || normalizedMode == "direct" {
		poolLimit := defaultDirectPoolSize
		if reqRelayID != "" {
			poolLimit = 1
		}
		if picked, ok := pickTopDirectRelays(setupCtx, relays, poolLimit); ok {
			chosen = picked[0].relay
			chosenLatency = picked[0].ms
			transport = "direct"
			targetHost = chosen.PublicHost
			targetPort = chosen.PublicPort
			seenIPs := make(map[string]struct{})
			for _, p := range picked {
				directTargets = append(directTargets, xrayTarget{
					relay: p.relay,
					host:  p.relay.PublicHost,
					port:  p.relay.PublicPort,
				})
				for _, ip := range resolveIPStrings(setupCtx, p.relay.PublicHost) {
					if _, dup := seenIPs[ip]; !dup {
						seenIPs[ip] = struct{}{}
						poolAddresses = append(poolAddresses, ip)
					}
				}
			}
		} else if normalizedMode == "direct" {
			return errors.New("no OpenRung relay reachable via direct TCP")
		}
	}

	if targetHost == "" {
		// Fall back to WSS/CDN (CloudFront/Bunny no-SNI) via wsscore.
		// RequestWSSTicket requires exact TLS authentication of the broker endpoint,
		// so skip unbound domain-fronted brokers and try every exact-TLS candidate.
		sessionID, sRandErr := randomHex(8)
		if sRandErr != nil {
			return fmt.Errorf("generate session id: %w", sRandErr)
		}
		wssBrokerURLs := buildWSSBrokerURLs(brokerURL, candidates.URLs)
		if len(wssBrokerURLs) == 0 && strings.TrimSpace(brokerURL) != "" && !brokerapi.EndpointUnboundBrokerFront(brokerURL) {
			wssBrokerURLs = []string{brokerURL}
		}
		if len(wssBrokerURLs) == 0 {
			return errors.New("no exact-TLS OpenRung broker available for WSS ticket issuance")
		}
		failedBrokers := make(map[string]bool, len(wssBrokerURLs))
		brokerFailures := make(map[string]int, len(wssBrokerURLs))
		var lastWSSErr error
		for _, rel := range relays {
			if setupCtx.Err() != nil {
				lastWSSErr = setupCtx.Err()
				break
			}
			if len(rel.WSSFronts) == 0 {
				continue
			}
			for _, front := range rel.WSSFronts {
				for _, wssBroker := range wssBrokerURLs {
					if failedBrokers[wssBroker] {
						continue
					}
					if setupCtx.Err() != nil {
						lastWSSErr = setupCtx.Err()
						break
					}
					tCtx, tCancel := context.WithTimeout(brokerapi.WithAzureSNI(setupCtx, false), 8*time.Second)
					ticket, tErr := client.RequestWSSTicket(tCtx, wssBroker, brokerapi.WSSTicketRequest{
						RelayID: rel.ID,
						FrontID: front.ID,
						Identity: brokerapi.Identity{
							ClientID:  clientIdentityID,
							SessionID: sessionID,
						},
					})
					tCancel()
					if tErr != nil {
						lastWSSErr = tErr
						errText := strings.ToLower(tErr.Error())
						if strings.Contains(errText, "tls authentication of the exact broker endpoint") {
							failedBrokers[wssBroker] = true
						} else if errors.Is(tErr, context.DeadlineExceeded) ||
							strings.Contains(errText, "deadline exceeded") ||
							strings.Contains(errText, "timeout") ||
							strings.Contains(errText, "forcibly closed") ||
							strings.Contains(errText, "connection reset") ||
							strings.Contains(errText, "connection refused") ||
							strings.Contains(errText, "broken pipe") ||
							strings.Contains(errText, "eof") {
							brokerFailures[wssBroker]++
							if brokerFailures[wssBroker] >= 2 {
								failedBrokers[wssBroker] = true
							}
						}
						continue
					}
					if vErr := validateWSSTicketURL(ticket.URL); vErr != nil {
						lastWSSErr = vErr
						continue
					}
					dialCtx, dialCancel := context.WithTimeout(setupCtx, 12*time.Second)
					wc, dErr := wsscore.DialClient(dialCtx, wsscore.ClientOptions{
						URL:              ticket.URL,
						Ticket:           ticket.Ticket,
						NativeFrontNoSNI: true,
						HandshakeTimeout: 12 * time.Second,
					})
					dialCancel()
					if dErr != nil {
						lastWSSErr = dErr
						continue
					}
					h, p := wc.Endpoint()
					chosen = rel
					brokerURL = wssBroker
					wssClient = wc
					transport = "wss"
					targetHost = h
					targetPort = p
					if u, uErr := url.Parse(ticket.URL); uErr == nil && u.Hostname() != "" {
						poolAddresses = resolveIPStrings(setupCtx, u.Hostname())
					}
					break
				}
				if wssClient != nil || len(failedBrokers) >= len(wssBrokerURLs) || setupCtx.Err() != nil {
					break
				}
			}
			if wssClient != nil || len(failedBrokers) >= len(wssBrokerURLs) || setupCtx.Err() != nil {
				break
			}
		}
		if wssClient == nil {
			if lastWSSErr != nil {
				return fmt.Errorf("direct and WSS fallback both failed: %w", lastWSSErr)
			}
			return errors.New("no direct relay reachable and no WSS-capable relay available")
		}
	}

	if *xrayConfigPath != "" {
		targets := directTargets
		if len(targets) == 0 {
			targets = []xrayTarget{{relay: chosen, host: targetHost, port: targetPort}}
		}
		cfgBytes, err := buildXrayConfigPool(targets, *socksPort, *httpPort)
		if err != nil {
			if wssClient != nil {
				_ = wssClient.Close()
			}
			return fmt.Errorf("build xray config: %w", err)
		}
		if err := writeFileAtomic0600(*xrayConfigPath, cfgBytes); err != nil {
			if wssClient != nil {
				_ = wssClient.Close()
			}
			return err
		}
	}

	label := chosen.Label
	if label == "" {
		label = chosen.ID
	}
	out := connectOutput{
		Status:         "ready",
		Transport:      transport,
		BrokerURL:      brokerURL,
		RelayID:        chosen.ID,
		RelayLabel:     label,
		Country:        chosen.Country,
		CountryCode:    chosen.CountryCode,
		NodeClass:      chosen.NodeClass,
		Address:        targetHost,
		Port:           targetPort,
		PoolAddresses:  poolAddresses,
		PoolSize:       len(directTargets),
		ServerName:     chosen.ServerName,
		LatencyMs:      chosenLatency,
		LeaseExpiresAt: leaseExpiresAt,
		XrayConfigPath: *xrayConfigPath,
		Note:           "TCP/Web/YouTube/Telegram chat ready (UDP/Voice calls are blocked by OpenRung relays)",
	}
	b, mErr := json.Marshal(out)
	if mErr != nil {
		if wssClient != nil {
			_ = wssClient.Close()
		}
		return fmt.Errorf("marshal connect output: %w", mErr)
	}
	fmt.Println(string(b))

	if wssClient != nil {
		defer wssClient.Close()
		err := wssClient.Serve(ctx)
		_ = wssClient.SessionEnd()
		fmt.Fprintf(os.Stderr, "wss session ended (transport=wss)\n")
		if err != nil && !errors.Is(err, context.Canceled) {
			return err
		}
		return nil
	}

	if *keepAlive {
		<-ctx.Done()
	}
	return nil
}

type probedRelay struct {
	relay brokerapi.RelayDescriptor
	ms    int
}

type xrayTarget struct {
	relay brokerapi.RelayDescriptor
	host  string
	port  int
}

func pickTopDirectRelays(ctx context.Context, relays []brokerapi.RelayDescriptor, maxPool int) ([]probedRelay, bool) {
	if maxPool <= 0 {
		maxPool = 1
	}
	maxCheck := len(relays)
	if maxCheck > 12 {
		maxCheck = 12
	}
	ch := make(chan probedRelay, maxCheck)
	var wg sync.WaitGroup
	for i := 0; i < maxCheck; i++ {
		wg.Add(1)
		go func(r brokerapi.RelayDescriptor) {
			defer wg.Done()
			if ms := probeTCP(ctx, r.PublicHost, r.PublicPort, 4000*time.Millisecond); ms >= 0 {
				ch <- probedRelay{relay: r, ms: ms}
			}
		}(relays[i])
	}
	go func() {
		wg.Wait()
		close(ch)
	}()

	var reachable []probedRelay
	for res := range ch {
		reachable = append(reachable, res)
	}
	if len(reachable) == 0 {
		return nil, false
	}
	sort.SliceStable(reachable, func(i, j int) bool {
		return reachable[i].ms < reachable[j].ms
	})
	if len(reachable) > maxPool {
		reachable = reachable[:maxPool]
	}
	return reachable, true
}

func pickFastestDirectRelay(ctx context.Context, relays []brokerapi.RelayDescriptor) (brokerapi.RelayDescriptor, int, bool) {
	picked, ok := pickTopDirectRelays(ctx, relays, 1)
	if !ok || len(picked) == 0 {
		return brokerapi.RelayDescriptor{}, -1, false
	}
	return picked[0].relay, picked[0].ms, true
}

func resolveIPStrings(parentCtx context.Context, host string) []string {
	clean := strings.TrimSpace(host)
	if clean == "" {
		return nil
	}
	if ip := net.ParseIP(strings.Trim(clean, "[]")); ip != nil {
		return []string{ip.String()}
	}
	if parentCtx == nil {
		parentCtx = context.Background()
	}
	ctx, cancel := context.WithTimeout(parentCtx, 1200*time.Millisecond)
	defer cancel()
	ips, err := net.DefaultResolver.LookupIP(ctx, "ip", clean)
	if err != nil {
		return nil
	}
	seen := make(map[string]struct{}, len(ips))
	var out []string
	for _, ip := range ips {
		s := ip.String()
		if _, dup := seen[s]; !dup {
			seen[s] = struct{}{}
			out = append(out, s)
		}
	}
	return out
}

func probeTCP(ctx context.Context, host string, port int, timeout time.Duration) int {
	if host == "" || port <= 0 || port > 65535 {
		return -1
	}
	addr := net.JoinHostPort(host, strconv.Itoa(port))
	start := time.Now()
	conn, err := (&net.Dialer{Timeout: timeout}).DialContext(ctx, "tcp", addr)
	if err != nil {
		return -1
	}
	_ = conn.Close()
	return int(time.Since(start).Milliseconds())
}

func loadOrCreateDeviceKey(path string) (*ecdsa.PrivateKey, error) {
	raw, err := os.ReadFile(path)
	if err == nil {
		block, _ := pem.Decode(raw)
		if block == nil {
			return nil, fmt.Errorf("device key at %s is corrupt (invalid PEM); refusing to overwrite", path)
		}
		if key, pErr := x509.ParseECPrivateKey(block.Bytes); pErr == nil {
			_ = os.Chmod(path, 0o600)
			return key, nil
		}
		if anyKey, pErr := x509.ParsePKCS8PrivateKey(block.Bytes); pErr == nil {
			if ecKey, ok := anyKey.(*ecdsa.PrivateKey); ok {
				_ = os.Chmod(path, 0o600)
				return ecKey, nil
			}
		}
		return nil, fmt.Errorf("device key at %s is unsupported or corrupt; refusing to overwrite", path)
	}
	if !errors.Is(err, os.ErrNotExist) {
		return nil, fmt.Errorf("read device key %s: %w", path, err)
	}
	key, err := ecdsa.GenerateKey(elliptic.P256(), rand.Reader)
	if err != nil {
		return nil, err
	}
	der, err := x509.MarshalECPrivateKey(key)
	if err != nil {
		return nil, err
	}
	pemBytes := pem.EncodeToMemory(&pem.Block{Type: "EC PRIVATE KEY", Bytes: der})
	if err := writeFileAtomic0600(path, pemBytes); err != nil {
		return nil, fmt.Errorf("persist device key %s: %w", path, err)
	}
	return key, nil
}

func randomHex(n int) (string, error) {
	b := make([]byte, n)
	if _, err := rand.Read(b); err != nil {
		return "", err
	}
	return hex.EncodeToString(b), nil
}

func buildXrayConfig(relay brokerapi.RelayDescriptor, targetHost string, targetPort, socksPort, httpPort int) ([]byte, error) {
	return buildXrayConfigPool([]xrayTarget{{relay: relay, host: targetHost, port: targetPort}}, socksPort, httpPort)
}

func buildXrayConfigPool(targets []xrayTarget, socksPort, httpPort int) ([]byte, error) {
	if len(targets) == 0 {
		return nil, errors.New("at least one OpenRung relay target is required")
	}
	if socksPort < 1 || socksPort > 65535 {
		return nil, fmt.Errorf("invalid socksPort %d", socksPort)
	}
	if httpPort < 0 || httpPort > 65535 {
		return nil, fmt.Errorf("invalid httpPort %d", httpPort)
	}
	if httpPort > 0 && httpPort == socksPort {
		return nil, fmt.Errorf("httpPort (%d) collides with socksPort", httpPort)
	}
	inbounds := []map[string]any{
		{
			"tag":      "socks-in",
			"listen":   "127.0.0.1",
			"port":     socksPort,
			"protocol": "socks",
			"settings": map[string]any{
				"auth": "noauth",
				"udp":  false,
			},
			"sniffing": map[string]any{
				"enabled":      true,
				"destOverride": []string{"http", "tls"},
			},
		},
	}
	if httpPort > 0 {
		inbounds = append(inbounds, map[string]any{
			"tag":      "http-in",
			"listen":   "127.0.0.1",
			"port":     httpPort,
			"protocol": "http",
			"settings": map[string]any{},
			"sniffing": map[string]any{
				"enabled":      true,
				"destOverride": []string{"http", "tls"},
			},
		})
	}

	outbounds := make([]map[string]any, 0, len(targets)+1)
	for idx, t := range targets {
		if strings.TrimSpace(t.host) == "" || t.port < 1 || t.port > 65535 {
			return nil, fmt.Errorf("invalid relay target[%d] endpoint %q:%d", idx, t.host, t.port)
		}
		if strings.TrimSpace(t.relay.ClientID) == "" {
			return nil, fmt.Errorf("missing ClientID for relay target[%d]", idx)
		}
		if strings.TrimSpace(t.relay.ServerName) == "" || strings.TrimSpace(t.relay.RealityPublicKey) == "" {
			return nil, fmt.Errorf("missing Reality TLS parameters for relay target[%d]", idx)
		}
		if sid := strings.TrimSpace(t.relay.ShortID); sid != "" {
			if _, hexErr := hex.DecodeString(sid); hexErr != nil {
				return nil, fmt.Errorf("invalid hex ShortID for relay target[%d]", idx)
			}
		}
		flow := t.relay.Flow
		if flow == "" {
			flow = brokerapi.FlowVision
		}
		tag := "openrung-out"
		if len(targets) > 1 {
			tag = fmt.Sprintf("openrung-out-%d", idx)
		}
		outbounds = append(outbounds, map[string]any{
			"tag":      tag,
			"protocol": "vless",
			"settings": map[string]any{
				"address":    t.host,
				"port":       t.port,
				"id":         t.relay.ClientID,
				"encryption": "none",
				"flow":       flow,
			},
			"streamSettings": map[string]any{
				"network":  "tcp",
				"security": "reality",
				"realitySettings": map[string]any{
					"serverName":  t.relay.ServerName,
					"fingerprint": "chrome",
					"publicKey":   t.relay.RealityPublicKey,
					"shortId":     t.relay.ShortID,
					"spiderX":     "/",
				},
			},
		})
	}
	outbounds = append(outbounds, map[string]any{
		"tag":      "direct",
		"protocol": "freedom",
	})

	rules := []map[string]any{
		{
			"type":        "field",
			"ip":          []string{"0.0.0.0/8", "127.0.0.0/8", "10.0.0.0/8", "100.64.0.0/10", "169.254.0.0/16", "172.16.0.0/12", "192.168.0.0/16", "::1/128", "fc00::/7", "fe80::/10"},
			"outboundTag": "direct",
		},
	}
	routing := map[string]any{
		"domainStrategy": "AsIs",
	}
	if len(targets) > 1 {
		routing["balancers"] = []map[string]any{
			{
				"tag":         "openrung-pool",
				"selector":    []string{"openrung-out-"},
				"fallbackTag": "openrung-out-0",
				"strategy": map[string]any{
					"type": "leastPing",
				},
			},
		}
		rules = append(rules, map[string]any{
			"type":        "field",
			"network":     "tcp",
			"balancerTag": "openrung-pool",
		})
	}
	routing["rules"] = rules

	cfg := map[string]any{
		"log": map[string]any{
			"loglevel": "warning",
		},
		"policy": map[string]any{
			"levels": map[string]any{
				"0": map[string]any{
					"bufferSize": 32,
				},
			},
		},
		"inbounds":  inbounds,
		"outbounds": outbounds,
		"routing":   routing,
	}
	if len(targets) > 1 {
		cfg["observatory"] = map[string]any{
			"subjectSelector":   []string{"openrung-out-"},
			"probeURL":          "https://www.gstatic.com/generate_204",
			"probeInterval":     "90s",
			"enableConcurrency": false,
		}
	}
	return json.MarshalIndent(cfg, "", "  ")
}