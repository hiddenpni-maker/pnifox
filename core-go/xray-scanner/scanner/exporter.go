package scanner

import (
	"encoding/base64"
	"encoding/json"
	"fmt"
	"net"
	"net/url"
	"strconv"
	"strings"
)

// Export converts healthy scanned results into portable client formats:
// "endpoints", "links", "base64", "singbox", or "clash".
func Export(results []Result, format string, baseShareLink string) (string, error) {
	var healthy []Result
	for _, r := range results {
		if r.Healthy {
			healthy = append(healthy, r)
		}
	}
	if len(healthy) == 0 {
		return "", fmt.Errorf("no healthy endpoints to export")
	}

	switch strings.ToLower(strings.TrimSpace(format)) {
	case "endpoints", "ip":
		lines := make([]string, 0, len(healthy))
		for _, r := range healthy {
			lines = append(lines, net.JoinHostPort(r.IP, strconv.Itoa(r.Port)))
		}
		return strings.Join(lines, "\n"), nil

	case "links":
		links := rewriteShareLinks(healthy, baseShareLink)
		return strings.Join(links, "\n"), nil

	case "base64", "sub":
		links := rewriteShareLinks(healthy, baseShareLink)
		return base64.StdEncoding.EncodeToString([]byte(strings.Join(links, "\n"))), nil

	case "singbox":
		return exportSingBox(healthy, baseShareLink)

	case "clash":
		return exportClash(healthy, baseShareLink)

	default:
		return "", fmt.Errorf("unknown export format %q", format)
	}
}

func rewriteShareLinks(results []Result, baseShareLink string) []string {
	link := strings.TrimSpace(baseShareLink)
	if link == "" {
		out := make([]string, 0, len(results))
		for _, r := range results {
			out = append(out, net.JoinHostPort(r.IP, strconv.Itoa(r.Port)))
		}
		return out
	}

	out := make([]string, 0, len(results))
	for i, r := range results {
		tag := fmt.Sprintf("PNI-%s-%d-%s", strings.ToUpper(r.Provider), i+1, r.Colo)
		if r.Colo == "" {
			tag = fmt.Sprintf("PNI-%s-%d-%dms", strings.ToUpper(r.Provider), i+1, r.LatencyMs)
		}
		if rewritten, err := RewriteSingleShareLink(link, r.IP, r.Port, tag); err == nil {
			out = append(out, rewritten)
		}
	}
	return out
}

// RewriteSingleShareLink updates server host & port in a vless://, trojan://, or vmess:// link
// while preserving original TLS SNI, Host header, UUID/password, and PattN params.
func RewriteSingleShareLink(link, newIP string, newPort int, remark string) (string, error) {
	link = strings.TrimSpace(link)
	switch {
	case strings.HasPrefix(link, "vless://"), strings.HasPrefix(link, "trojan://"):
		u, err := url.Parse(link)
		if err != nil {
			return "", err
		}
		origHost := u.Hostname()
		q := u.Query()
		if q.Get("sni") == "" && origHost != "" && net.ParseIP(origHost) == nil {
			q.Set("sni", origHost)
		}
		if q.Get("host") == "" && origHost != "" && net.ParseIP(origHost) == nil {
			q.Set("host", origHost)
		}
		u.RawQuery = q.Encode()
		u.Host = net.JoinHostPort(newIP, strconv.Itoa(newPort))
		if remark != "" {
			u.Fragment = remark
		}
		return u.String(), nil

	case strings.HasPrefix(link, "vmess://"):
		rawB64 := strings.TrimPrefix(link, "vmess://")
		if hashIdx := strings.IndexByte(rawB64, '#'); hashIdx >= 0 {
			rawB64 = rawB64[:hashIdx]
		}
		rawB64 = strings.TrimSpace(rawB64)
		decoded, err := base64.StdEncoding.DecodeString(padB64(rawB64))
		if err != nil {
			decoded, err = base64.RawStdEncoding.DecodeString(rawB64)
		}
		if err != nil {
			decoded, err = base64.URLEncoding.DecodeString(padB64(rawB64))
		}
		if err != nil {
			return "", err
		}
		var vm map[string]any
		if err := json.Unmarshal(decoded, &vm); err != nil {
			return "", err
		}
		origAdd, _ := vm["add"].(string)
		if sni, _ := vm["sni"].(string); sni == "" && origAdd != "" && net.ParseIP(origAdd) == nil {
			vm["sni"] = origAdd
		}
		if h, _ := vm["host"].(string); h == "" && origAdd != "" && net.ParseIP(origAdd) == nil {
			vm["host"] = origAdd
		}
		vm["add"] = newIP
		vm["port"] = newPort
		if remark != "" {
			vm["ps"] = remark
		}
		enc, _ := json.Marshal(vm)
		return "vmess://" + base64.StdEncoding.EncodeToString(enc), nil

	default:
		return "", fmt.Errorf("unsupported share link scheme")
	}
}

type exportBaseConfig struct {
	Scheme      string // "vless", "trojan", "vmess"
	Credential  string // uuid or password
	SNI         string
	Host        string
	Path        string
	Security    string // "tls", "reality", "none"
	NetType     string // "ws", "grpc", "tcp", "raw"
	GrpcService string
	Cipher      string // vmess security/cipher
	ALPN        []string
	Fingerprint string
	Insecure    bool
	RealityPBK  string
	RealitySID  string
}

func parseExportBaseLink(baseShareLink string) (*exportBaseConfig, error) {
	link := strings.TrimSpace(baseShareLink)
	switch {
	case strings.HasPrefix(link, "vless://"), strings.HasPrefix(link, "trojan://"):
		u, err := url.Parse(link)
		if err != nil {
			return nil, err
		}
		q := u.Query()
		sni := strings.TrimSpace(q.Get("sni"))
		if sni == "" {
			sni = u.Hostname()
		}
		host := strings.TrimSpace(q.Get("host"))
		if host == "" {
			host = sni
		}
		path := q.Get("path")
		if path == "" {
			path = "/"
		}
		security := strings.ToLower(strings.TrimSpace(q.Get("security")))
		if security == "" {
			security = "tls"
		}
		netType := strings.ToLower(strings.TrimSpace(q.Get("type")))
		if netType == "" {
			netType = "ws"
		}
		grpcSvc := strings.TrimSpace(q.Get("serviceName"))
		if grpcSvc == "" {
			grpcSvc = strings.TrimPrefix(path, "/")
		}
		var alpns []string
		if alpn := strings.TrimSpace(q.Get("alpn")); alpn != "" {
			for _, a := range strings.Split(alpn, ",") {
				if a = strings.TrimSpace(a); a != "" {
					alpns = append(alpns, a)
				}
			}
		}
		fp := strings.TrimSpace(q.Get("fp"))
		insecure := fp == "unsafe" || q.Get("allowInsecure") == "1" || strings.EqualFold(q.Get("allowInsecure"), "true") || q.Get("insecure") == "1"
		if fp == "unsafe" {
			fp = ""
		}
		cred := ""
		if u.User != nil {
			cred = u.User.Username()
		}
		return &exportBaseConfig{
			Scheme:      u.Scheme,
			Credential:  cred,
			SNI:         sni,
			Host:        host,
			Path:        path,
			Security:    security,
			NetType:     netType,
			GrpcService: grpcSvc,
			ALPN:        alpns,
			Fingerprint: fp,
			Insecure:    insecure,
			RealityPBK:  strings.TrimSpace(q.Get("pbk")),
			RealitySID:  strings.TrimSpace(q.Get("sid")),
		}, nil

	case strings.HasPrefix(link, "vmess://"):
		rawB64 := strings.TrimPrefix(link, "vmess://")
		if hashIdx := strings.IndexByte(rawB64, '#'); hashIdx >= 0 {
			rawB64 = rawB64[:hashIdx]
		}
		rawB64 = strings.TrimSpace(rawB64)
		decoded, err := base64.StdEncoding.DecodeString(padB64(rawB64))
		if err != nil {
			decoded, err = base64.RawStdEncoding.DecodeString(rawB64)
		}
		if err != nil {
			decoded, err = base64.URLEncoding.DecodeString(padB64(rawB64))
		}
		if err != nil {
			return nil, fmt.Errorf("invalid vmess base64: %w", err)
		}
		var vm map[string]any
		if err := json.Unmarshal(decoded, &vm); err != nil {
			return nil, fmt.Errorf("invalid vmess json: %w", err)
		}
		strField := func(k string) string {
			v, _ := vm[k].(string)
			return strings.TrimSpace(v)
		}
		origAdd := strField("add")
		sni := strField("sni")
		if sni == "" {
			sni = strField("host")
		}
		if sni == "" {
			sni = origAdd
		}
		host := strField("host")
		if host == "" {
			host = sni
		}
		path := strField("path")
		if path == "" {
			path = "/"
		}
		tlsRaw := strings.ToLower(strField("tls"))
		security := "none"
		if tlsRaw == "tls" || tlsRaw == "1" || tlsRaw == "true" {
			security = "tls"
		}
		netType := strings.ToLower(strField("net"))
		if netType == "" {
			netType = "ws"
		}
		cipher := strField("scy")
		if cipher == "" {
			cipher = "auto"
		}
		var alpns []string
		if alpn := strField("alpn"); alpn != "" {
			for _, a := range strings.Split(alpn, ",") {
				if a = strings.TrimSpace(a); a != "" {
					alpns = append(alpns, a)
				}
			}
		}
		fp := strField("fp")
		insecure := fp == "unsafe" || strField("allowInsecure") == "1" || strings.EqualFold(strField("allowInsecure"), "true")
		if fp == "unsafe" {
			fp = ""
		}
		return &exportBaseConfig{
			Scheme:      "vmess",
			Credential:  strField("id"),
			SNI:         sni,
			Host:        host,
			Path:        path,
			Security:    security,
			NetType:     netType,
			GrpcService: strings.TrimPrefix(path, "/"),
			Cipher:      cipher,
			ALPN:        alpns,
			Fingerprint: fp,
			Insecure:    insecure,
		}, nil

	default:
		return nil, fmt.Errorf("export requires a vless://, trojan://, or vmess:// share link")
	}
}

func exportSingBox(results []Result, baseShareLink string) (string, error) {
	cfg, err := parseExportBaseLink(baseShareLink)
	if err != nil {
		return "", fmt.Errorf("sing-box %w", err)
	}
	tlsEnabled := cfg.Security != "none"

	var outbounds []map[string]any
	for i, r := range results {
		ob := map[string]any{
			"type":        cfg.Scheme,
			"tag":         fmt.Sprintf("pni-%d", i+1),
			"server":      r.IP,
			"server_port": r.Port,
		}
		if tlsEnabled {
			tlsObj := map[string]any{
				"enabled":     true,
				"server_name": cfg.SNI,
				"insecure":    cfg.Insecure,
			}
			if len(cfg.ALPN) > 0 {
				tlsObj["alpn"] = cfg.ALPN
			}
			if cfg.Fingerprint != "" {
				tlsObj["utls"] = map[string]any{
					"enabled":     true,
					"fingerprint": cfg.Fingerprint,
				}
			}
			if cfg.Security == "reality" {
				rObj := map[string]any{
					"enabled":    true,
					"public_key": cfg.RealityPBK,
				}
				if cfg.RealitySID != "" {
					rObj["short_id"] = cfg.RealitySID
				}
				tlsObj["reality"] = rObj
			}
			ob["tls"] = tlsObj
		}
		switch cfg.NetType {
		case "ws":
			ob["transport"] = map[string]any{
				"type": "ws",
				"path": cfg.Path,
				"headers": map[string]any{
					"Host": cfg.Host,
				},
			}
		case "grpc":
			ob["transport"] = map[string]any{
				"type":         "grpc",
				"service_name": cfg.GrpcService,
			}
		}
		switch cfg.Scheme {
		case "vless":
			ob["uuid"] = cfg.Credential
		case "vmess":
			ob["uuid"] = cfg.Credential
			ob["security"] = cfg.Cipher
			ob["alter_id"] = 0
		default:
			ob["password"] = cfg.Credential
		}
		outbounds = append(outbounds, ob)
	}
	raw, _ := json.MarshalIndent(map[string]any{"outbounds": outbounds}, "", "  ")
	return string(raw), nil
}

func exportClash(results []Result, baseShareLink string) (string, error) {
	cfg, err := parseExportBaseLink(baseShareLink)
	if err != nil {
		return "", fmt.Errorf("clash %w", err)
	}
	tlsEnabled := cfg.Security != "none"
	yamlStr := func(s string) string {
		s = strings.NewReplacer("\r", "", "\n", "", "\x00", "").Replace(s)
		return strconv.Quote(s)
	}

	var sb strings.Builder
	sb.WriteString("proxies:\n")
	for i, r := range results {
		sb.WriteString(fmt.Sprintf("  - name: %s\n", yamlStr(fmt.Sprintf("PNI-%s-%d", r.Provider, i+1))))
		sb.WriteString(fmt.Sprintf("    type: %s\n", yamlStr(cfg.Scheme)))
		sb.WriteString(fmt.Sprintf("    server: %s\n", yamlStr(r.IP)))
		sb.WriteString(fmt.Sprintf("    port: %d\n", r.Port))
		switch cfg.Scheme {
		case "vless":
			sb.WriteString(fmt.Sprintf("    uuid: %s\n", yamlStr(cfg.Credential)))
		case "vmess":
			sb.WriteString(fmt.Sprintf("    uuid: %s\n", yamlStr(cfg.Credential)))
			sb.WriteString("    alterId: 0\n")
			sb.WriteString(fmt.Sprintf("    cipher: %s\n", yamlStr(cfg.Cipher)))
		default:
			sb.WriteString(fmt.Sprintf("    password: %s\n", yamlStr(cfg.Credential)))
		}
		if tlsEnabled {
			sb.WriteString("    tls: true\n")
			sb.WriteString(fmt.Sprintf("    servername: %s\n", yamlStr(cfg.SNI)))
			if cfg.Insecure {
				sb.WriteString("    skip-cert-verify: true\n")
			}
			if cfg.Fingerprint != "" {
				sb.WriteString(fmt.Sprintf("    client-fingerprint: %s\n", yamlStr(cfg.Fingerprint)))
			}
			if len(cfg.ALPN) > 0 {
				sb.WriteString("    alpn:\n")
				for _, a := range cfg.ALPN {
					sb.WriteString(fmt.Sprintf("      - %s\n", yamlStr(a)))
				}
			}
			if cfg.Security == "reality" && cfg.RealityPBK != "" {
				sb.WriteString("    reality-opts:\n")
				sb.WriteString(fmt.Sprintf("      public-key: %s\n", yamlStr(cfg.RealityPBK)))
				if cfg.RealitySID != "" {
					sb.WriteString(fmt.Sprintf("      short-id: %s\n", yamlStr(cfg.RealitySID)))
				}
			}
		} else {
			sb.WriteString("    tls: false\n")
		}
		switch cfg.NetType {
		case "grpc":
			sb.WriteString("    network: grpc\n")
			sb.WriteString("    grpc-opts:\n")
			sb.WriteString(fmt.Sprintf("      grpc-service-name: %s\n", yamlStr(cfg.GrpcService)))
		case "tcp", "raw":
			sb.WriteString("    network: tcp\n")
		default:
			sb.WriteString("    network: ws\n")
			sb.WriteString("    ws-opts:\n")
			sb.WriteString(fmt.Sprintf("      path: %s\n", yamlStr(cfg.Path)))
			sb.WriteString("      headers:\n")
			sb.WriteString(fmt.Sprintf("        Host: %s\n", yamlStr(cfg.Host)))
		}
	}
	return sb.String(), nil
}
