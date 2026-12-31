package main

import (
	"bytes"
	"context"
	"crypto/aes"
	"crypto/cipher"
	"crypto/rand"
	"crypto/sha256"
	"crypto/tls"
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"log"
	"net"
	"net/http"
	"net/url"
	"os"
	"strings"
	"sync"
	"sync/atomic"
	"time"
)

const (
	FrameOpen   byte = 0x01
	FrameOpenOK byte = 0x02
	FrameData   byte = 0x03
	FrameClose  byte = 0x04
	FramePing   byte = 0x05

	// Keep each Worker invocation well under Cloudflare Free plan's 50-subrequest limit
	// (even when direct connect falls back to PROXY_IP = 2 subrequests per stream).
	defaultMaxOpensPerPush = 8
)

type Config struct {
	Listen       string   `json:"listen"`
	AppKey       string   `json:"app_key"`
	Scripts      []string `json:"scripts"`
	GoogleIP     string   `json:"google_ip"`
	SNI          string   `json:"sni"`
	DirectWorker string   `json:"direct_worker"`
	PollMs       int      `json:"poll_ms"`
	BatchMs         int      `json:"batch_ms"`
	DialTimeoutS    int      `json:"dial_timeout_s"`
	MaxOpensPerPush int      `json:"max_opens_per_push"`
}

type Frame struct {
	Type     byte
	StreamID uint32
	Seq      uint32
	Payload  []byte
}

type WireReq struct {
	K string `json:"k"`
	S string `json:"s"`
	M string `json:"m"`
	W int    `json:"w"`
	P string `json:"p"`
}

type WireResp struct {
	OK  bool   `json:"ok"`
	P   string `json:"p"`
	N   int    `json:"n"`
	Err string `json:"err"`
}

func deriveGateKey(appKey string) string {
	clean := strings.TrimSpace(appKey)
	h := sha256.Sum256([]byte("gate:" + clean))
	return hex.EncodeToString(h[:])[:16]
}

func deriveGCM(appKey string) (cipher.AEAD, error) {
	clean := strings.TrimSpace(appKey)
	h := sha256.Sum256([]byte(clean))
	blk, err := aes.NewCipher(h[:])
	if err != nil {
		return nil, err
	}
	return cipher.NewGCM(blk)
}

func encryptBatch(aead cipher.AEAD, sessionID string, plain []byte) (string, error) {
	nonce := make([]byte, 12)
	if _, err := io.ReadFull(rand.Reader, nonce); err != nil {
		return "", err
	}
	ct := aead.Seal(nonce, nonce, plain, []byte(sessionID))
	return base64.StdEncoding.EncodeToString(ct), nil
}

func decryptBatch(aead cipher.AEAD, sessionID string, b64 string) ([]byte, error) {
	raw, err := base64.StdEncoding.DecodeString(b64)
	if err != nil {
		return nil, err
	}
	if len(raw) < 28 {
		return nil, errors.New("ciphertext too short")
	}
	return aead.Open(nil, raw[:12], raw[12:], []byte(sessionID))
}

func encodeFrames(frames []Frame) []byte {
	total := 0
	for _, f := range frames {
		total += 13 + len(f.Payload)
	}
	buf := make([]byte, total)
	off := 0
	for _, f := range frames {
		buf[off] = f.Type
		binary.BigEndian.PutUint32(buf[off+1:off+5], f.StreamID)
		binary.BigEndian.PutUint32(buf[off+5:off+9], f.Seq)
		binary.BigEndian.PutUint32(buf[off+9:off+13], uint32(len(f.Payload)))
		copy(buf[off+13:], f.Payload)
		off += 13 + len(f.Payload)
	}
	return buf
}

func decodeFrames(buf []byte) []Frame {
	var out []Frame
	off := 0
	for off+13 <= len(buf) {
		t := buf[off]
		sid := binary.BigEndian.Uint32(buf[off+1 : off+5])
		seq := binary.BigEndian.Uint32(buf[off+5 : off+9])
		l := int(binary.BigEndian.Uint32(buf[off+9 : off+13]))
		off += 13
		if l < 0 || off+l > len(buf) {
			break
		}
		p := make([]byte, l)
		copy(p, buf[off:off+l])
		out = append(out, Frame{Type: t, StreamID: sid, Seq: seq, Payload: p})
		off += l
	}
	return out
}

// ---------------------------------------------------------------------------
// Google Domain Fronting HTTP Client (Keep-Alive + Manual 302 Follow)
// ---------------------------------------------------------------------------
type FrontedPool struct {
	scripts      []string
	cooldowns    []time.Time
	rr           uint64
	mu           sync.Mutex
	client       *http.Client
	directWorker string
	googleIP     string
	sni          string
}

func newFrontedPool(cfg Config) *FrontedPool {
	dialer := &net.Dialer{Timeout: 12 * time.Second, KeepAlive: 30 * time.Second}
	tr := &http.Transport{
		MaxIdleConns:        16,
		MaxIdleConnsPerHost: 8,
		IdleConnTimeout:     90 * time.Second,
		ForceAttemptHTTP2:   true,
	}

	if cfg.DirectWorker == "" && cfg.GoogleIP != "" {
		sni := cfg.SNI
		if sni == "" {
			sni = "dl.google.com"
		}
		targetAddr := net.JoinHostPort(cfg.GoogleIP, "443")
		tr.DialTLSContext = func(ctx context.Context, network, addr string) (net.Conn, error) {
			rawConn, err := dialer.DialContext(ctx, "tcp", targetAddr)
			if err != nil {
				return nil, err
			}
			tlsConn := tls.Client(rawConn, &tls.Config{
				ServerName: sni,
				MinVersion: tls.VersionTLS12,
				NextProtos: []string{"h2", "http/1.1"},
			})
			if err := tlsConn.HandshakeContext(ctx); err != nil {
				rawConn.Close()
				return nil, err
			}
			return tlsConn, nil
		}
	}

	hc := &http.Client{
		Transport: tr,
		Timeout:   35 * time.Second,
		// Intercept 302 manually so POST -> 302 -> GET stays on our Domain Fronted pool!
		CheckRedirect: func(req *http.Request, via []*http.Request) error {
			return http.ErrUseLastResponse
		},
	}

	return &FrontedPool{
		scripts:      cfg.Scripts,
		cooldowns:    make([]time.Time, len(cfg.Scripts)),
		client:       hc,
		directWorker: cfg.DirectWorker,
		googleIP:     cfg.GoogleIP,
		sni:          cfg.SNI,
	}
}

func (p *FrontedPool) pickScript() (int, string, error) {
	if p.directWorker != "" {
		return 0, p.directWorker, nil
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	if len(p.scripts) == 0 {
		return -1, "", errors.New("no Apps Script URLs configured")
	}
	now := time.Now()
	n := len(p.scripts)
	start := int(atomic.AddUint64(&p.rr, 1)-1) % n
	for i := 0; i < n; i++ {
		idx := (start + i) % n
		if now.After(p.cooldowns[idx]) {
			return idx, p.scripts[idx], nil
		}
	}
	// All cooled down: pick the one whose cooldown expires soonest
	best := 0
	for i := 1; i < n; i++ {
		if p.cooldowns[i].Before(p.cooldowns[best]) {
			best = i
		}
	}
	return best, p.scripts[best], nil
}

func (p *FrontedPool) markCooldown(idx int, d time.Duration) {
	if p.directWorker != "" || idx < 0 || idx >= len(p.cooldowns) {
		return
	}
	p.mu.Lock()
	p.cooldowns[idx] = time.Now().Add(d)
	p.mu.Unlock()
}

func (p *FrontedPool) Post(body []byte) ([]byte, int, time.Duration, error) {
	idx, targetURL, err := p.pickScript()
	if err != nil {
		return nil, -1, 0, err
	}
	start := time.Now()
	req, err := http.NewRequest("POST", targetURL, bytes.NewReader(body))
	if err != nil {
		return nil, idx, 0, err
	}
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")

	resp, err := p.client.Do(req)
	if err != nil {
		p.markCooldown(idx, 15*time.Second)
		return nil, idx, time.Since(start), err
	}
	defer resp.Body.Close()

	// Follow Google Apps Script 302 -> script.googleusercontent.com with GET
	if resp.StatusCode == http.StatusFound || resp.StatusCode == http.StatusMovedPermanently || resp.StatusCode == http.StatusSeeOther {
		loc := resp.Header.Get("Location")
		_, _ = io.Copy(io.Discard, resp.Body)
		if loc == "" {
			return nil, idx, time.Since(start), fmt.Errorf("HTTP %d without Location header", resp.StatusCode)
		}
		u, err := url.Parse(loc)
		if err != nil {
			return nil, idx, time.Since(start), err
		}
		getReq, err := http.NewRequest("GET", u.String(), nil)
		if err != nil {
			return nil, idx, time.Since(start), err
		}
		getReq.Header.Set("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
		resp2, err := p.client.Do(getReq)
		if err != nil {
			return nil, idx, time.Since(start), err
		}
		defer resp2.Body.Close()
		raw, err := io.ReadAll(io.LimitReader(resp2.Body, 4*1024*1024))
		if err != nil {
			return nil, idx, time.Since(start), err
		}
		if resp2.StatusCode == 429 || bytes.Contains(raw, []byte("Bandwidth quota exceeded")) || bytes.Contains(raw, []byte("Service invoked too many times")) {
			p.markCooldown(idx, 10*time.Minute)
			return nil, idx, time.Since(start), fmt.Errorf("GAS #%d quota/rate limit (HTTP %d)", idx+1, resp2.StatusCode)
		}
		if resp2.StatusCode < 200 || resp2.StatusCode >= 300 {
			return nil, idx, time.Since(start), fmt.Errorf("GAS #%d redirect HTTP %d", idx+1, resp2.StatusCode)
		}
		return raw, idx, time.Since(start), nil
	}

	raw, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return nil, idx, time.Since(start), err
	}
	if resp.StatusCode == 429 || bytes.Contains(raw, []byte("Bandwidth quota exceeded")) || bytes.Contains(raw, []byte("Service invoked too many times")) {
		p.markCooldown(idx, 10*time.Minute)
		return nil, idx, time.Since(start), fmt.Errorf("GAS #%d quota/rate limit (HTTP %d)", idx+1, resp.StatusCode)
	}
	if resp.StatusCode < 200 || resp.StatusCode >= 300 {
		return nil, idx, time.Since(start), fmt.Errorf("HTTP %d: %s", resp.StatusCode, string(raw[:min(len(raw), 140)]))
	}
	return raw, idx, time.Since(start), nil
}

// ---------------------------------------------------------------------------
// Multiplexed Session (Uplink Batch + Downlink Long-Poll + Ordered Delivery)
// ---------------------------------------------------------------------------
type Stream struct {
	id         uint32
	target     string
	conn       net.Conn
	openCh     chan error
	openOnce   sync.Once
	upSeq      uint32
	downMu     sync.Mutex
	nextDown   uint32
	pending    map[uint32][]byte
	closed     atomic.Bool
}

func (s *Stream) signalOpen(err error) {
	s.openOnce.Do(func() {
		s.openCh <- err
		close(s.openCh)
	})
}

func (s *Stream) deliverDown(seq uint32, data []byte, isClose bool) bool {
	if s.closed.Load() {
		return true
	}
	s.downMu.Lock()
	defer s.downMu.Unlock()
	if s.closed.Load() {
		return true
	}
	if isClose {
		if seq == 0 || seq <= s.nextDown {
			s.closed.Store(true)
			clear(s.pending)
			_ = s.conn.Close()
			return true
		}
		s.pending[seq] = nil
	} else {
		if seq < s.nextDown {
			return false
		}
		if len(s.pending) >= 256 {
			s.closed.Store(true)
			clear(s.pending)
			_ = s.conn.Close()
			return true
		}
		s.pending[seq] = data
	}
	for {
		chunk, ok := s.pending[s.nextDown]
		if !ok {
			break
		}
		delete(s.pending, s.nextDown)
		s.nextDown++
		if chunk == nil {
			s.closed.Store(true)
			clear(s.pending)
			_ = s.conn.Close()
			return true
		}
		if _, err := s.conn.Write(chunk); err != nil {
			s.closed.Store(true)
			clear(s.pending)
			_ = s.conn.Close()
			return true
		}
	}
	return s.closed.Load()
}

type TunnelManager struct {
	cfg       Config
	sessionID string
	gateKey   string
	aead      cipher.AEAD
	pool      *FrontedPool

	nextStreamID atomic.Uint32
	streamsMu    sync.RWMutex
	streams      map[uint32]*Stream

	upMu    sync.Mutex
	upQueue []Frame
	upBytes int
	upSig   chan struct{}

	activeWake chan struct{}
	txTotal    atomic.Uint64
	rxTotal    atomic.Uint64
}

func newTunnelManager(cfg Config) (*TunnelManager, error) {
	aead, err := deriveGCM(cfg.AppKey)
	if err != nil {
		return nil, err
	}
	sidBytes := make([]byte, 8)
	_, _ = io.ReadFull(rand.Reader, sidBytes)
	tm := &TunnelManager{
		cfg:        cfg,
		sessionID:  hex.EncodeToString(sidBytes),
		gateKey:    deriveGateKey(cfg.AppKey),
		aead:       aead,
		pool:       newFrontedPool(cfg),
		streams:    make(map[uint32]*Stream),
		upSig:      make(chan struct{}, 1),
		activeWake: make(chan struct{}, 1),
	}
	go tm.uplinkLoop()
	go tm.downlinkPollLoop()
	return tm, nil
}

func (tm *TunnelManager) activeCount() int {
	tm.streamsMu.RLock()
	defer tm.streamsMu.RUnlock()
	return len(tm.streams)
}

const maxUpQueueBytes = 4 * 1024 * 1024

func (tm *TunnelManager) enqueueUp(f Frame) {
	if f.Type == FrameData {
		for waited := 0; waited < 250; waited++ {
			tm.upMu.Lock()
			over := tm.upBytes >= maxUpQueueBytes
			tm.upMu.Unlock()
			if !over {
				break
			}
			select {
			case tm.upSig <- struct{}{}:
			default:
			}
			time.Sleep(20 * time.Millisecond)
		}
	}
	tm.upMu.Lock()
	tm.upQueue = append(tm.upQueue, f)
	tm.upBytes += len(f.Payload)
	tm.upMu.Unlock()
	select {
	case tm.upSig <- struct{}{}:
	default:
	}
}

func (tm *TunnelManager) maxOpensPerPush() int {
	if tm.cfg.MaxOpensPerPush > 0 {
		return tm.cfg.MaxOpensPerPush
	}
	return defaultMaxOpensPerPush
}

func (tm *TunnelManager) drainUp() []Frame {
	tm.upMu.Lock()
	defer tm.upMu.Unlock()
	if len(tm.upQueue) == 0 {
		return nil
	}
	maxOpens := tm.maxOpensPerPush()
	var out []Frame
	var remaining []Frame
	deferredStreams := make(map[uint32]bool)
	bytesAcc := 0
	opensAcc := 0
	for _, f := range tm.upQueue {
		if f.Type == FrameOpen {
			if opensAcc >= maxOpens || (len(out) > 0 && bytesAcc+len(f.Payload) > 192*1024) {
				deferredStreams[f.StreamID] = true
				remaining = append(remaining, f)
				continue
			}
			out = append(out, f)
			bytesAcc += len(f.Payload)
			opensAcc++
			continue
		}
		// Preserve per-stream ordering if this stream's OPEN or earlier frame was deferred,
		// while allowing active streams' DATA/CLOSE frames to flow without head-of-line blocking.
		if deferredStreams[f.StreamID] || (len(out) > 0 && bytesAcc+len(f.Payload) > 192*1024) {
			deferredStreams[f.StreamID] = true
			remaining = append(remaining, f)
			continue
		}
		out = append(out, f)
		bytesAcc += len(f.Payload)
	}
	tm.upQueue = remaining
	remBytes := 0
	for _, f := range remaining {
		remBytes += len(f.Payload)
	}
	tm.upBytes = remBytes
	return out
}

func (tm *TunnelManager) sendWire(mode string, waitMs int, frames []Frame) error {
	plain := encodeFrames(frames)
	enc, err := encryptBatch(tm.aead, tm.sessionID, plain)
	if err != nil {
		return err
	}
	reqObj := WireReq{K: tm.gateKey, S: tm.sessionID, M: mode, W: waitMs, P: enc}
	body, _ := json.Marshal(reqObj)
	tm.txTotal.Add(uint64(len(plain)))

	raw, idx, rtt, err := tm.pool.Post(body)
	if err != nil {
		log.Printf("[ERR] %s via GAS#%d failed (%v) rtt=%dms", mode, idx+1, err, rtt.Milliseconds())
		return err
	}
	var resp WireResp
	if err := json.Unmarshal(raw, &resp); err != nil {
		log.Printf("[ERR] %s via GAS#%d invalid JSON: %s", mode, idx+1, string(raw[:min(len(raw), 160)]))
		return err
	}
	if !resp.OK {
		log.Printf("[ERR] %s via GAS#%d remote error: %s", mode, idx+1, resp.Err)
		return errors.New(resp.Err)
	}
	if resp.P == "" {
		return nil
	}
	respPlain, err := decryptBatch(tm.aead, tm.sessionID, resp.P)
	if err != nil {
		log.Printf("[ERR] decrypt failed (check APP_KEY match): %v", err)
		return err
	}
	if len(respPlain) > 0 {
		tm.rxTotal.Add(uint64(len(respPlain)))
	}
	inFrames := decodeFrames(respPlain)
	if len(frames) > 0 || len(inFrames) > 0 {
		log.Printf("[TUN] %-4s GAS#%d rtt=%4dms | up=%dB(%df) down=%dB(%df) | total TX=%dKB RX=%dKB",
			mode, idx+1, rtt.Milliseconds(), len(plain), len(frames), len(respPlain), len(inFrames),
			tm.txTotal.Load()/1024, tm.rxTotal.Load()/1024)
	}
	tm.dispatchDown(inFrames)
	return nil
}

func (tm *TunnelManager) dispatchDown(frames []Frame) {
	for _, f := range frames {
		tm.streamsMu.RLock()
		st := tm.streams[f.StreamID]
		tm.streamsMu.RUnlock()
		if st == nil {
			continue
		}
		switch f.Type {
		case FrameOpenOK:
			st.signalOpen(nil)
		case FrameData:
			if st.deliverDown(f.Seq, f.Payload, false) {
				tm.removeStream(st.id)
			}
		case FrameClose:
			reason := string(f.Payload)
			if reason != "" {
				log.Printf("[STREAM #%d] remote closed (%s): %s", st.id, st.target, reason)
				st.signalOpen(errors.New(reason))
			} else {
				st.signalOpen(io.EOF)
			}
			if st.deliverDown(f.Seq, nil, true) {
				tm.removeStream(st.id)
			}
		}
	}
}

func (tm *TunnelManager) removeStream(id uint32) {
	tm.streamsMu.Lock()
	delete(tm.streams, id)
	tm.streamsMu.Unlock()
}

func (tm *TunnelManager) uplinkLoop() {
	batchDelay := time.Duration(tm.cfg.BatchMs) * time.Millisecond
	if batchDelay < 20*time.Millisecond {
		batchDelay = 60 * time.Millisecond
	}
	for range tm.upSig {
		time.Sleep(batchDelay)
		for {
			frames := tm.drainUp()
			if len(frames) == 0 {
				break
			}
			// Retry once on failover if a GAS script hit quota
			if err := tm.sendWire("push", 60, frames); err != nil {
				time.Sleep(300 * time.Millisecond)
				_ = tm.sendWire("push", 60, frames)
			}
		}
	}
}

func (tm *TunnelManager) downlinkPollLoop() {
	pollMs := tm.cfg.PollMs
	if pollMs < 3000 {
		pollMs = 18000
	}
	for {
		if tm.activeCount() == 0 {
			// Idle: 0 Google Apps Script calls consumed!
			<-tm.activeWake
			continue
		}
		if err := tm.sendWire("poll", pollMs, nil); err != nil {
			time.Sleep(1200 * time.Millisecond)
		}
	}
}

// ---------------------------------------------------------------------------
// Local SOCKS5 Server (RFC 1928, TCP CONNECT)
// ---------------------------------------------------------------------------
func (tm *TunnelManager) handleSocks5(conn net.Conn) {
	defer conn.Close()
	_ = conn.SetDeadline(time.Now().Add(20 * time.Second))

	hdr := make([]byte, 2)
	if _, err := io.ReadFull(conn, hdr); err != nil || hdr[0] != 0x05 {
		return
	}
	methods := make([]byte, int(hdr[1]))
	if _, err := io.ReadFull(conn, methods); err != nil {
		return
	}
	// Reply: version 5, no auth (0x00)
	if _, err := conn.Write([]byte{0x05, 0x00}); err != nil {
		return
	}

	req := make([]byte, 4)
	if _, err := io.ReadFull(conn, req); err != nil || req[0] != 0x05 {
		return
	}
	if req[1] != 0x01 { // Only TCP CONNECT
		_, _ = conn.Write([]byte{0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}

	var host string
	switch req[3] {
	case 0x01: // IPv4
		ip := make([]byte, 4)
		if _, err := io.ReadFull(conn, ip); err != nil {
			return
		}
		host = net.IP(ip).String()
	case 0x03: // Domain
		l := make([]byte, 1)
		if _, err := io.ReadFull(conn, l); err != nil {
			return
		}
		d := make([]byte, int(l[0]))
		if _, err := io.ReadFull(conn, d); err != nil {
			return
		}
		host = string(d)
	case 0x04: // IPv6
		ip := make([]byte, 16)
		if _, err := io.ReadFull(conn, ip); err != nil {
			return
		}
		host = "[" + net.IP(ip).String() + "]"
	default:
		return
	}
	portBuf := make([]byte, 2)
	if _, err := io.ReadFull(conn, portBuf); err != nil {
		return
	}
	port := binary.BigEndian.Uint16(portBuf)
	target := fmt.Sprintf("%s:%d", host, port)

	if isNonRoutableHost(host) {
		log.Printf("[SOCKS5] SKIP non-routable %s", target)
		_, _ = conn.Write([]byte{0x05, 0x02, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		return
	}

	sid := tm.nextStreamID.Add(1)
	st := &Stream{
		id:       sid,
		target:   target,
		conn:     conn,
		openCh:   make(chan error, 1),
		nextDown: 1,
		pending:  make(map[uint32][]byte),
	}
	tm.streamsMu.Lock()
	tm.streams[sid] = st
	tm.streamsMu.Unlock()
	select {
	case tm.activeWake <- struct{}{}:
	default:
	}

	log.Printf("[SOCKS5] CONNECT #%d -> %s", sid, target)
	tm.enqueueUp(Frame{Type: FrameOpen, StreamID: sid, Seq: 0, Payload: []byte(target)})

	dialTimeout := time.Duration(tm.cfg.DialTimeoutS) * time.Second
	if dialTimeout < 5*time.Second {
		dialTimeout = 20 * time.Second
	}
	select {
	case err := <-st.openCh:
		if err != nil {
			log.Printf("[SOCKS5] CONNECT #%d FAILED (%s): %v", sid, target, err)
			_, _ = conn.Write([]byte{0x05, 0x04, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
			tm.removeStream(sid)
			return
		}
	case <-time.After(dialTimeout):
		log.Printf("[SOCKS5] CONNECT #%d TIMEOUT (%s)", sid, target)
		_, _ = conn.Write([]byte{0x05, 0x04, 0x00, 0x01, 0, 0, 0, 0, 0, 0})
		tm.enqueueUp(Frame{Type: FrameClose, StreamID: sid, Seq: 0})
		tm.removeStream(sid)
		return
	}

	// Clear handshake deadline; stream is now open
	_ = conn.SetDeadline(time.Time{})
	if _, err := conn.Write([]byte{0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0}); err != nil {
		tm.enqueueUp(Frame{Type: FrameClose, StreamID: sid, Seq: 0})
		tm.removeStream(sid)
		return
	}

	// Pump local SOCKS5 client -> uplink frames
	buf := make([]byte, 32*1024)
	for {
		n, err := conn.Read(buf)
		if n > 0 {
			chunk := make([]byte, n)
			copy(chunk, buf[:n])
			st.upSeq++
			tm.enqueueUp(Frame{Type: FrameData, StreamID: sid, Seq: st.upSeq, Payload: chunk})
		}
		if err != nil {
			break
		}
	}
	if !st.closed.Swap(true) {
		tm.enqueueUp(Frame{Type: FrameClose, StreamID: sid, Seq: st.upSeq + 1})
	}
	tm.removeStream(sid)
}

func isNonRoutableHost(host string) bool {
	h := strings.TrimSpace(host)
	if strings.HasPrefix(h, "[") && strings.HasSuffix(h, "]") {
		h = h[1 : len(h)-1]
	}
	ip := net.ParseIP(h)
	if ip == nil {
		return false
	}
	if ip.IsLoopback() || ip.IsPrivate() || ip.IsLinkLocalUnicast() || ip.IsLinkLocalMulticast() || ip.IsMulticast() || ip.IsUnspecified() {
		return true
	}
	// Reject RFC 2544 / FakeIP range (198.18.0.0/15) so it never wastes a GAS/Worker subrequest.
	if ip4 := ip.To4(); ip4 != nil && ip4[0] == 198 && (ip4[1] == 18 || ip4[1] == 19) {
		return true
	}
	return false
}

func min(a, b int) int {
	if a < b {
		return a
	}
	return b
}

func main() {
	cfgPath := flag.String("config", "", "Path to config.json")
	listen := flag.String("listen", "127.0.0.1:1080", "Local SOCKS5 listen address")
	appKey := flag.String("key", "", "Shared APP_KEY (must match Worker/VPS)")
	scriptsCSV := flag.String("scripts", "", "Comma-separated Google Apps Script Web App URLs")
	googleIP := flag.String("google-ip", "142.250.185.78", "Clean Google IP for Domain Fronting (empty = normal DNS)")
	sni := flag.String("sni", "dl.google.com", "TLS SNI for Google Domain Fronting")
	directWorker := flag.String("direct-worker", "", "Optional: call Worker/VPS directly (bypassing Apps Script) for debugging")
	pollMs := flag.Int("poll-ms", 18000, "Downlink long-poll window in ms (default 18000)")
	batchMs := flag.Int("batch-ms", 60, "Uplink batching window in ms (default 60)")
	printGate := flag.Bool("print-gate-key", false, "Print 16-char GATE_KEY for Code.gs and exit")
	flag.Parse()

	cfg := Config{
		Listen:       *listen,
		AppKey:       *appKey,
		GoogleIP:     *googleIP,
		SNI:          *sni,
		DirectWorker: *directWorker,
		PollMs:       *pollMs,
		BatchMs:      *batchMs,
		DialTimeoutS: 20,
	}
	if *cfgPath != "" {
		raw, err := os.ReadFile(*cfgPath)
		if err != nil {
			log.Fatalf("Failed to read config: %v", err)
		}
		if err := json.Unmarshal(raw, &cfg); err != nil {
			log.Fatalf("Invalid config JSON: %v", err)
		}
	}
	if *scriptsCSV != "" {
		for _, s := range strings.Split(*scriptsCSV, ",") {
			if t := strings.TrimSpace(s); t != "" {
				cfg.Scripts = append(cfg.Scripts, t)
			}
		}
	}
	if cfg.AppKey == "" {
		log.Fatal("APP_KEY is required (-key or config.json)")
	}
	if *printGate {
		fmt.Println(deriveGateKey(cfg.AppKey))
		return
	}
	if cfg.DirectWorker == "" && len(cfg.Scripts) == 0 {
		log.Fatal("Provide at least one Google Apps Script URL (-scripts or config.json)")
	}

	tm, err := newTunnelManager(cfg)
	if err != nil {
		log.Fatalf("Init failed: %v", err)
	}
	ln, err := net.Listen("tcp", cfg.Listen)
	if err != nil {
		log.Fatalf("SOCKS5 listen failed on %s: %v", cfg.Listen, err)
	}

	log.Printf("=== MHR-Tunnel v1 Ready ===")
	log.Printf("SOCKS5 Proxy : socks5://%s", cfg.Listen)
	log.Printf("Session ID   : %s", tm.sessionID)
	log.Printf("Gate Key     : %s (paste into Code.gs)", tm.gateKey)
	if cfg.DirectWorker != "" {
		log.Printf("Mode         : DIRECT WORKER (%s)", cfg.DirectWorker)
	} else {
		log.Printf("Mode         : Google Apps Script (%d script(s)) | Fronting IP=%s SNI=%s", len(cfg.Scripts), cfg.GoogleIP, cfg.SNI)
	}

	for {
		conn, err := ln.Accept()
		if err != nil {
			continue
		}
		go tm.handleSocks5(conn)
	}
}
