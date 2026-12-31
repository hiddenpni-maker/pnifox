package tunnel

import (
	"context"
	"net"
	"sync/atomic"
	"testing"
	"time"
)

func TestPreWarmPoolInstantHandoffAndExpiration(t *testing.T) {
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("listen: %v", err)
	}
	defer ln.Close()
	go func() {
		for {
			c, err := ln.Accept()
			if err != nil {
				return
			}
			go func(conn net.Conn) {
				buf := make([]byte, 8)
				_, _ = conn.Read(buf)
				_ = conn.Close()
			}(c)
		}
	}()

	var dials atomic.Int32
	pool := NewPreWarmPool(2, 200*time.Millisecond, func(ctx context.Context) (net.Conn, error) {
		dials.Add(1)
		var d net.Dialer
		return d.DialContext(ctx, "tcp", ln.Addr().String())
	})

	ctx, cancel := context.WithCancel(context.Background())
	defer cancel()
	pool.replenish(ctx)

	if dials.Load() < 2 {
		t.Fatalf("expected pool to pre-warm 2 connections, got %d", dials.Load())
	}

	c1, wasWarm, err := pool.Acquire(ctx)
	if err != nil || !wasWarm {
		t.Fatalf("expected instant pre-warmed connection, got wasWarm=%v err=%v", wasWarm, err)
	}
	_ = c1.Close()

	// Wait past maxTTL so remaining warm connection expires and gets evicted.
	time.Sleep(260 * time.Millisecond)
	pool.evictExpired()

	c2, wasWarm2, err := pool.Acquire(ctx)
	if err != nil {
		t.Fatalf("on-demand fallback dial failed: %v", err)
	}
	if wasWarm2 {
		t.Fatalf("expected expired connection to be evicted before acquire")
	}
	_ = c2.Close()
	pool.Close()
}
