package socks

import (
	"bytes"
	"encoding/binary"
	"net"
	"strings"
)

// extractHostFromPayload inspects the initial client bytes of a TCP stream and extracts
// either the TLS ClientHello SNI hostname or the HTTP/1.x Host header.
// Returns "" if the payload is neither TLS ClientHello nor plain HTTP.
func extractHostFromPayload(data []byte) string {
	if len(data) < 5 {
		return ""
	}
	if data[0] == 0x16 {
		if sni := extractTLSSNI(data); sni != "" {
			return sni
		}
	}
	return extractHTTPHost(data)
}

func extractTLSSNI(data []byte) string {
	// TLS record header: type(1)=0x16, version(2), length(2)
	if len(data) < 5 || data[0] != 0x16 {
		return ""
	}
	recLen := int(binary.BigEndian.Uint16(data[3:5]))
	pos := 5
	end := pos + recLen
	if end > len(data) {
		end = len(data)
	}
	// Handshake header: msg_type(1)=0x01 (ClientHello), length(3)
	if pos+4 > end || data[pos] != 0x01 {
		return ""
	}
	pos += 4
	// ClientVersion(2) + Random(32)
	if pos+34 > end {
		return ""
	}
	pos += 34
	// SessionID
	if pos+1 > end {
		return ""
	}
	sidLen := int(data[pos])
	pos += 1 + sidLen
	// CipherSuites
	if pos+2 > end {
		return ""
	}
	csLen := int(binary.BigEndian.Uint16(data[pos : pos+2]))
	pos += 2 + csLen
	// CompressionMethods
	if pos+1 > end {
		return ""
	}
	cmLen := int(data[pos])
	pos += 1 + cmLen
	// Extensions
	if pos+2 > end {
		return ""
	}
	extTotal := int(binary.BigEndian.Uint16(data[pos : pos+2]))
	pos += 2
	extEnd := pos + extTotal
	if extEnd > end {
		extEnd = end
	}
	for pos+4 <= extEnd {
		extType := binary.BigEndian.Uint16(data[pos : pos+2])
		extLen := int(binary.BigEndian.Uint16(data[pos+2 : pos+4]))
		pos += 4
		if pos+extLen > extEnd {
			break
		}
		if extType == 0x0000 { // server_name
			sniPos := pos
			sniEnd := pos + extLen
			if sniPos+2 > sniEnd {
				return ""
			}
			listLen := int(binary.BigEndian.Uint16(data[sniPos : sniPos+2]))
			sniPos += 2
			if sniPos+listLen > sniEnd {
				listLen = sniEnd - sniPos
			}
			listEnd := sniPos + listLen
			for sniPos+3 <= listEnd {
				nameType := data[sniPos]
				nameLen := int(binary.BigEndian.Uint16(data[sniPos+1 : sniPos+3]))
				sniPos += 3
				if sniPos+nameLen > listEnd {
					break
				}
				if nameType == 0x00 && nameLen > 0 {
					host := strings.TrimSpace(string(data[sniPos : sniPos+nameLen]))
					if isValidSniffedHost(host) {
						return host
					}
				}
				sniPos += nameLen
			}
		}
		pos += extLen
	}
	return ""
}

func extractHTTPHost(data []byte) string {
	// Check common HTTP request methods
	prefixes := [][]byte{
		[]byte("GET "), []byte("POST "), []byte("HEAD "),
		[]byte("PUT "), []byte("DELETE "), []byte("OPTIONS "), []byte("PATCH "),
	}
	ok := false
	for _, p := range prefixes {
		if bytes.HasPrefix(data, p) {
			ok = true
			break
		}
	}
	if !ok {
		return ""
	}
	normalized := strings.ReplaceAll(string(data), "\r\n", "\n")
	lines := strings.Split(normalized, "\n")
	for _, line := range lines[1:] {
		line = strings.TrimRight(line, "\r")
		if line == "" {
			break
		}
		lower := strings.ToLower(line)
		if strings.HasPrefix(lower, "host:") {
			val := strings.TrimSpace(line[5:])
			if h, _, err := net.SplitHostPort(val); err == nil {
				val = h
			}
			val = strings.TrimSuffix(strings.Trim(val, "[]"), ".")
			if val != "" && isValidSniffedHost(val) {
				return val
			}
		}
	}
	return ""
}

// ExtractHostFromPayload exports TLS SNI / HTTP Host sniffing for Layer-3 TUN engines.
func ExtractHostFromPayload(data []byte) string {
	return extractHostFromPayload(data)
}

func isValidSniffedHost(host string) bool {
	host = strings.TrimSuffix(host, ".")
	if len(host) == 0 || len(host) > 253 {
		return false
	}
	if host[0] == '.' || host[len(host)-1] == '.' {
		return false
	}
	labels := strings.Split(host, ".")
	for _, label := range labels {
		if len(label) == 0 || len(label) > 63 {
			return false
		}
		if label[0] == '-' || label[len(label)-1] == '-' {
			return false
		}
		for i := 0; i < len(label); i++ {
			c := label[i]
			if !((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == '-') {
				return false
			}
		}
	}
	return net.ParseIP(host) == nil
}
