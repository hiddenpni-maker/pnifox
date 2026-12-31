package socks

import (
	"bufio"
	"context"
	"io"
	"net"
	"net/http"
	"strings"
	"testing"
	"time"
)

func TestHTTPProxyConnectAndPlainHTTP(t *testing.T) {
	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()

	// Start a local echo/HTTP backend server
	backendLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("backend listen: %v", err)
	}
	defer backendLn.Close()
	go func() {
		for {
			c, err := backendLn.Accept()
			if err != nil {
				return
			}
			go func(conn net.Conn) {
				defer conn.Close()
				br := bufio.NewReader(conn)
				req, err := http.ReadRequest(br)
				if err != nil {
					return
				}
				if req.URL.Path == "/generate_204" {
					_, _ = io.WriteString(conn, "HTTP/1.1 204 No Content\r\nContent-Length: 0\r\n\r\n")
				} else {
					_, _ = io.WriteString(conn, "HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok")
				}
			}(c)
		}
	}()

	readyCh := make(chan string, 1)
	srv := &HTTPProxyServer{
		BindAddr: "127.0.0.1:0",
		Dial: func(dctx context.Context, network, addr string) (net.Conn, error) {
			return (&net.Dialer{Timeout: 3 * time.Second}).DialContext(dctx, network, addr)
		},
	}
	go func() {
		_ = srv.ListenAndServe(ctx, func(addr string) { readyCh <- addr })
	}()

	proxyAddr := <-readyCh

	// 1. Plain HTTP proxy request (Android Wi-Fi connectivity check style)
	c1, err := net.DialTimeout("tcp", proxyAddr, 3*time.Second)
	if err != nil {
		t.Fatalf("dial proxy plain: %v", err)
	}
	defer c1.Close()
	_, _ = io.WriteString(c1, "GET http://"+backendLn.Addr().String()+"/generate_204 HTTP/1.1\r\nHost: "+backendLn.Addr().String()+"\r\n\r\n")
	resp1, err := http.ReadResponse(bufio.NewReader(c1), nil)
	if err != nil {
		t.Fatalf("read plain response: %v", err)
	}
	if resp1.StatusCode != 204 {
		t.Fatalf("expected 204, got %d", resp1.StatusCode)
	}

	// 2. HTTP CONNECT tunnel
	c2, err := net.DialTimeout("tcp", proxyAddr, 3*time.Second)
	if err != nil {
		t.Fatalf("dial proxy connect: %v", err)
	}
	defer c2.Close()
	_, _ = io.WriteString(c2, "CONNECT "+backendLn.Addr().String()+" HTTP/1.1\r\nHost: "+backendLn.Addr().String()+"\r\n\r\n")
	br2 := bufio.NewReader(c2)
	statusLine, err := br2.ReadString('\n')
	if err != nil || !strings.Contains(statusLine, "200") {
		t.Fatalf("expected 200 Connection Established, got %q err=%v", statusLine, err)
	}
	for {
		line, _ := br2.ReadString('\n')
		if line == "\r\n" || line == "\n" || line == "" {
			break
		}
	}
	_, _ = io.WriteString(c2, "GET /ping HTTP/1.1\r\nHost: "+backendLn.Addr().String()+"\r\n\r\n")
	resp2, err := http.ReadResponse(br2, nil)
	if err != nil {
		t.Fatalf("read tunnelled response: %v", err)
	}
	if resp2.StatusCode != 200 {
		t.Fatalf("expected 200 over CONNECT, got %d", resp2.StatusCode)
	}
}
