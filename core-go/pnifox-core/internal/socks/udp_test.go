package socks

import (
	"bytes"
	"context"
	"encoding/binary"
	"io"
	"net"
	"testing"
	"time"
)

func TestSOCKS5UDPAssociateRoundTrip(t *testing.T) {
	// 1. Start a local UDP echo server as the simulated remote target (e.g. Telegram VoIP reflector).
	echoConn, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: 0})
	if err != nil {
		t.Fatalf("listen echo udp: %v", err)
	}
	defer echoConn.Close()
	go func() {
		buf := make([]byte, 2048)
		for {
			n, addr, rerr := echoConn.ReadFromUDP(buf)
			if rerr != nil {
				return
			}
			_, _ = echoConn.WriteToUDP(append([]byte("echo:"), buf[:n]...), addr)
		}
	}()

	// 2. Start SOCKS5 server with DialUDP enabled.
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	srv := &Server{
		BindAddr: "127.0.0.1:0",
		DialUDP: func(dctx context.Context, addr string) (net.Conn, error) {
			var d net.Dialer
			return d.DialContext(dctx, "udp4", addr)
		},
	}
	readyCh := make(chan string, 1)
	go func() {
		_ = srv.ListenAndServe(ctx, func(addr string) { readyCh <- addr })
	}()
	socksAddr := <-readyCh

	// 3. Perform SOCKS5 handshake + UDP ASSOCIATE (CMD=0x03).
	tcpConn, err := net.DialTimeout("tcp", socksAddr, 3*time.Second)
	if err != nil {
		t.Fatalf("dial socks5: %v", err)
	}
	defer tcpConn.Close()

	if _, err := tcpConn.Write([]byte{0x05, 0x01, 0x00}); err != nil {
		t.Fatalf("write greeting: %v", err)
	}
	greetResp := make([]byte, 2)
	if _, err := io.ReadFull(tcpConn, greetResp); err != nil || greetResp[1] != 0x00 {
		t.Fatalf("bad greeting resp: %v %x", err, greetResp)
	}

	if _, err := tcpConn.Write([]byte{0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0}); err != nil {
		t.Fatalf("write udp associate: %v", err)
	}
	assocResp := make([]byte, 10)
	if _, err := io.ReadFull(tcpConn, assocResp); err != nil {
		t.Fatalf("read assoc resp: %v", err)
	}
	if assocResp[0] != 0x05 || assocResp[1] != 0x00 || assocResp[3] != 0x01 {
		t.Fatalf("unexpected assoc resp: %x", assocResp)
	}
	relayPort := int(binary.BigEndian.Uint16(assocResp[8:10]))
	relayAddr := &net.UDPAddr{IP: net.IP(assocResp[4:8]), Port: relayPort}

	// 4. Send a SOCKS5-wrapped UDP packet to the echo target and verify round-trip response.
	clientUDP, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: 0})
	if err != nil {
		t.Fatalf("listen client udp: %v", err)
	}
	defer clientUDP.Close()

	pkt, err := encodeSOCKS5UDPDatagram(echoConn.LocalAddr().String(), []byte("tg-voice-ping"))
	if err != nil {
		t.Fatalf("encode udp datagram: %v", err)
	}
	if _, err := clientUDP.WriteToUDP(pkt, relayAddr); err != nil {
		t.Fatalf("write to relay: %v", err)
	}

	_ = clientUDP.SetReadDeadline(time.Now().Add(3 * time.Second))
	respBuf := make([]byte, 2048)
	n, _, err := clientUDP.ReadFromUDP(respBuf)
	if err != nil {
		t.Fatalf("read from relay: %v", err)
	}
	target, payload, ok := parseSOCKS5UDPDatagram(respBuf[:n])
	if !ok {
		t.Fatalf("failed to parse relay response")
	}
	if target != echoConn.LocalAddr().String() {
		t.Fatalf("unexpected target: got %s want %s", target, echoConn.LocalAddr().String())
	}
	if !bytes.Equal(payload, []byte("echo:tg-voice-ping")) {
		t.Fatalf("unexpected payload: got %q", string(payload))
	}
}
