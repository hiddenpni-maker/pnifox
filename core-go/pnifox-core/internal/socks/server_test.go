package socks

import (
	"context"
	"errors"
	"io"
	"net"
	"testing"
	"time"
)

func TestSocks5ServerAndClientEcho(t *testing.T) {
	// Echo target server
	echoLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("echo listen: %v", err)
	}
	defer echoLn.Close()
	go func() {
		for {
			c, err := echoLn.Accept()
			if err != nil {
				return
			}
			go func(conn net.Conn) {
				defer conn.Close()
				_, _ = io.Copy(conn, conn)
			}(c)
		}
	}()

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	readyCh := make(chan string, 1)
	srv := &Server{BindAddr: "127.0.0.1:0"}
	go func() {
		_ = srv.ListenAndServe(ctx, func(addr string) {
			readyCh <- addr
		})
	}()

	var proxyAddr string
	select {
	case proxyAddr = <-readyCh:
	case <-time.After(3 * time.Second):
		t.Fatalf("socks5 server did not start in time")
	}

	conn, err := DialViaSocks5(ctx, proxyAddr, echoLn.Addr().String())
	if err != nil {
		t.Fatalf("DialViaSocks5 failed: %v", err)
	}
	defer conn.Close()

	msg := "hello-pnifox-core"
	if _, err := conn.Write([]byte(msg)); err != nil {
		t.Fatalf("write failed: %v", err)
	}
	buf := make([]byte, len(msg))
	if _, err := io.ReadFull(conn, buf); err != nil {
		t.Fatalf("read failed: %v", err)
	}
	if string(buf) != msg {
		t.Fatalf("expected %q, got %q", msg, string(buf))
	}
}

func TestDialViaHTTPConnectHonorsContextTimeout(t *testing.T) {
	// Upstream accepts TCP immediately but never sends HTTP/1.1 200.
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("listen: %v", err)
	}
	defer ln.Close()

	accepted := make(chan net.Conn, 4)
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			accepted <- c
		}
	}()
	defer func() {
		for {
			select {
			case c := <-accepted:
				_ = c.Close()
			default:
				return
			}
		}
	}()

	start := time.Now()
	ctx, cancel := context.WithTimeout(context.Background(), 300*time.Millisecond)
	defer cancel()

	conn, err := DialViaHTTPConnect(ctx, ln.Addr().String(), "example.com:443")
	elapsed := time.Since(start)
	if err == nil {
		_ = conn.Close()
		t.Fatalf("expected timeout error from hung HTTP CONNECT upstream, got nil")
	}
	if elapsed > 1500*time.Millisecond {
		t.Fatalf("DialViaHTTPConnect ignored ctx timeout: took %v (expected ~300ms)", elapsed)
	}
}

func TestSocks5RFC1929Auth(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	srv := &Server{
		BindAddr: "127.0.0.1:0",
		AuthUser: "pnifox-session",
		AuthPass: "s3cr3t-t0k3n-128bit",
		Dial: func(ctx context.Context, network, addr string) (net.Conn, error) {
			return nil, errors.New("dial not reached")
		},
	}
	ready := make(chan string, 1)
	go func() { _ = srv.ListenAndServe(ctx, func(a string) { ready <- a }) }()
	addr := <-ready

	// 1. Client offering only NO-AUTH (0x00) must be rejected with 0xFF
	c1, err := net.DialTimeout("tcp", addr, time.Second)
	if err != nil {
		t.Fatal(err)
	}
	_, _ = c1.Write([]byte{0x05, 0x01, 0x00})
	rep1 := make([]byte, 2)
	_, _ = io.ReadFull(c1, rep1)
	_ = c1.Close()
	if rep1[0] != 0x05 || rep1[1] != 0xFF {
		t.Fatalf("expected 0x05 0xFF for unauthenticated client, got %x", rep1)
	}

	// 2. Client with wrong password must be rejected with 0x01 0x01
	c2, err := net.DialTimeout("tcp", addr, time.Second)
	if err != nil {
		t.Fatal(err)
	}
	_, _ = c2.Write([]byte{0x05, 0x01, 0x02})
	rep2 := make([]byte, 2)
	_, _ = io.ReadFull(c2, rep2)
	if rep2[1] != 0x02 {
		t.Fatalf("expected method 0x02, got %x", rep2)
	}
	badCred := append([]byte{0x01, byte(len("pnifox-session"))}, []byte("pnifox-session")...)
	badCred = append(badCred, byte(len("wrong")))
	badCred = append(badCred, []byte("wrong")...)
	_, _ = c2.Write(badCred)
	authRep2 := make([]byte, 2)
	_, _ = io.ReadFull(c2, authRep2)
	_ = c2.Close()
	if authRep2[0] != 0x01 || authRep2[1] != 0x01 {
		t.Fatalf("expected auth failure 0x01 0x01, got %x", authRep2)
	}

	// 3. Client with valid RFC 1929 credentials gets 0x01 0x00
	c3, err := net.DialTimeout("tcp", addr, time.Second)
	if err != nil {
		t.Fatal(err)
	}
	_, _ = c3.Write([]byte{0x05, 0x01, 0x02})
	rep3 := make([]byte, 2)
	_, _ = io.ReadFull(c3, rep3)
	goodCred := append([]byte{0x01, byte(len("pnifox-session"))}, []byte("pnifox-session")...)
	goodCred = append(goodCred, byte(len("s3cr3t-t0k3n-128bit")))
	goodCred = append(goodCred, []byte("s3cr3t-t0k3n-128bit")...)
	_, _ = c3.Write(goodCred)
	authRep3 := make([]byte, 2)
	_, _ = io.ReadFull(c3, authRep3)
	_ = c3.Close()
	if authRep3[0] != 0x01 || authRep3[1] != 0x00 {
		t.Fatalf("expected auth success 0x01 0x00, got %x", authRep3)
	}
}

func TestIsPublicDNSIP(t *testing.T) {
	for _, ip := range []string{"1.1.1.1", "1.0.0.1", "8.8.8.8", "8.8.4.4", "9.9.9.9", "2606:4700:4700::1111"} {
		if !isPublicDNSIP(ip) {
			t.Errorf("expected isPublicDNSIP(%q) = true", ip)
		}
	}
	for _, ip := range []string{"93.184.216.34", "104.28.214.168", "127.0.0.1", "cloudflare-dns.com"} {
		if isPublicDNSIP(ip) {
			t.Errorf("expected isPublicDNSIP(%q) = false", ip)
		}
	}
}
