package tunnel

import (
	"context"
	"errors"
	"net"
	"testing"
	"time"
)

func TestEndpointPoolRaceDialFailover(t *testing.T) {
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
			_ = c.Close()
		}
	}()

	goodAddr := ln.Addr().String()
	pool := NewEndpointPool([]string{"stalled-1:443", goodAddr, "stalled-2:443"}, time.Minute)
	pool.staggerDelay = 10 * time.Millisecond

	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()

	conn, winner, err := pool.RaceDial(ctx, func(dctx context.Context, addr string) (net.Conn, error) {
		if addr != goodAddr {
			return nil, errors.New("simulated DPI stall")
		}
		var d net.Dialer
		return d.DialContext(dctx, "tcp", addr)
	})
	if err != nil {
		t.Fatalf("RaceDial failed: %v", err)
	}
	_ = conn.Close()
	if winner != goodAddr {
		t.Fatalf("expected winner %s, got %s", goodAddr, winner)
	}

	// Verify stalled-1 is now on cooldown and goodAddr is first.
	active := pool.ActiveCandidates(3)
	if len(active) == 0 || active[0] != goodAddr {
		t.Fatalf("expected %s to lead active candidates after failover, got %v", goodAddr, active)
	}
}

func TestPriorityDialPerHostIsolationAndBackgroundRecovery(t *testing.T) {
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
			_ = c.Close()
		}
	}()

	primary := "http://127.0.0.1:10828"
	backup := ln.Addr().String()
	pool := NewEndpointPool([]string{primary, backup}, 30*time.Second)

	bgCtx, bgCancel := context.WithCancel(context.Background())
	defer bgCancel()

	primaryDown := false
	dialFn := func(dctx context.Context, addr string) (net.Conn, error) {
		if addr == primary && primaryDown {
			return nil, errors.New("dial tcp 127.0.0.1:10828: connect: connection refused")
		}
		var d net.Dialer
		return d.DialContext(dctx, "tcp", backup)
	}
	isRefused := func(err error) bool {
		return err != nil && err.Error() == "dial tcp 127.0.0.1:10828: connect: connection refused"
	}

	// Step 1: One failing host ("blocked.example:443") must fall back to backup ONLY for that host,
	//    while "healthy.example:443" continues using primary.
	c1, w1, err := pool.PriorityDialForHost(
		context.Background(), bgCtx, "blocked.example:443", time.Second, time.Second, 20*time.Millisecond, isRefused,
		func(dctx context.Context, addr string) (net.Conn, error) {
			if addr == primary {
				return nil, errors.New("upstream http connect rejected: HTTP/1.1 403 Forbidden")
			}
			return dialFn(dctx, addr)
		}, nil, nil,
	)
	if err != nil || w1 != backup {
		t.Fatalf("expected backup for blocked host, got winner=%s err=%v", w1, err)
	}
	_ = c1.Close()

	c2, w2, err := pool.PriorityDialForHost(
		context.Background(), bgCtx, "healthy.example:443", time.Second, time.Second, 20*time.Millisecond, isRefused,
		dialFn, nil, nil,
	)
	if err != nil || w2 != primary {
		t.Fatalf("expected primary to remain active for healthy host, got winner=%s err=%v", w2, err)
	}
	_ = c2.Close()

	// Step 2: Warmup connection refused triggers background probe recovery (not live-traffic probing).
	primaryDown = true
	recovered := make(chan string, 1)
	probeOK := make(chan struct{})
	c3, w3, err := pool.PriorityDialForHost(
		context.Background(), bgCtx, "startup.example:443", time.Second, time.Second, 25*time.Millisecond, isRefused,
		dialFn,
		func(pctx context.Context, pAddr string) error {
			<-probeOK
			return nil
		},
		func(pAddr string) { recovered <- pAddr },
	)
	if err != nil || w3 != backup {
		t.Fatalf("expected backup during warmup, got winner=%s err=%v", w3, err)
	}
	_ = c3.Close()

	primaryDown = false
	close(probeOK)
	select {
	case r := <-recovered:
		if r != primary {
			t.Fatalf("expected recovery of %s, got %s", primary, r)
		}
	case <-time.After(2 * time.Second):
		t.Fatalf("timed out waiting for background probe recovery")
	}

	c4, w4, err := pool.PriorityDialForHost(
		context.Background(), bgCtx, "after-recover.example:443", time.Second, time.Second, 25*time.Millisecond, isRefused,
		dialFn, nil, nil,
	)
	if err != nil || w4 != primary {
		t.Fatalf("expected primary after background recovery, got winner=%s err=%v", w4, err)
	}
	_ = c4.Close()
}

func TestPriorityDialHungPrimaryFallsBackWithinTimeout(t *testing.T) {
	// Hung primary accepts TCP immediately and never replies.
	hungLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("hung listen: %v", err)
	}
	defer hungLn.Close()
	go func() {
		for {
			c, err := hungLn.Accept()
			if err != nil {
				return
			}
			defer c.Close()
		}
	}()

	// Healthy backup accepts TCP immediately.
	backupLn, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		t.Fatalf("backup listen: %v", err)
	}
	defer backupLn.Close()
	go func() {
		for {
			c, err := backupLn.Accept()
			if err != nil {
				return
			}
			_ = c.Close()
		}
	}()

	primary := hungLn.Addr().String()
	backup := backupLn.Addr().String()
	pool := NewEndpointPool([]string{primary, backup}, 30*time.Second)

	bgCtx, bgCancel := context.WithCancel(context.Background())
	defer bgCancel()

	start := time.Now()
	ctx, cancel := context.WithTimeout(context.Background(), 2*time.Second)
	defer cancel()

	conn, winner, err := pool.PriorityDialForHost(
		ctx, bgCtx, "hung.example:443", 250*time.Millisecond, 500*time.Millisecond, 20*time.Millisecond, nil,
		func(dctx context.Context, addr string) (net.Conn, error) {
			var d net.Dialer
			c, err := d.DialContext(dctx, "tcp", addr)
			if err != nil {
				return nil, err
			}
			if addr == primary {
				// Simulate reading HTTP 200 response from a hung proxy while honoring dctx deadline.
				if dl, ok := dctx.Deadline(); ok {
					_ = c.SetDeadline(dl)
				}
				buf := make([]byte, 1)
				_, rerr := c.Read(buf)
				_ = c.Close()
				return nil, rerr
			}
			return c, nil
		},
		nil, nil,
	)
	elapsed := time.Since(start)
	if err != nil {
		t.Fatalf("expected fallback to backup, got err=%v", err)
	}
	_ = conn.Close()
	if winner != backup {
		t.Fatalf("expected backup %s after hung primary timeout, got %s", backup, winner)
	}
	if elapsed > 1200*time.Millisecond {
		t.Fatalf("failover took too long: %v (expected ~250ms)", elapsed)
	}
}

func TestPriorityDialSkipsPrimaryForRawIPTargets(t *testing.T) {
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
			_ = c.Close()
		}
	}()

	primary := "http://127.0.0.1:10828"
	backup := ln.Addr().String()
	pool := NewEndpointPool([]string{primary, backup}, 30*time.Second)

	bgCtx, bgCancel := context.WithCancel(context.Background())
	defer bgCancel()

	primaryCalled := false
	dialFn := func(dctx context.Context, addr string) (net.Conn, error) {
		if addr == primary {
			primaryCalled = true
		}
		var d net.Dialer
		return d.DialContext(dctx, "tcp", backup)
	}

	// Raw IP target (Telegram DC) must bypass Opera HTTP CONNECT primary and go directly to backup.
	c1, w1, err := pool.PriorityDialForHost(
		context.Background(), bgCtx, "149.154.167.91:443", time.Second, time.Second, 20*time.Millisecond, nil,
		dialFn, nil, nil,
	)
	if err != nil || w1 != backup {
		t.Fatalf("expected backup for raw IP target, got winner=%s err=%v", w1, err)
	}
	_ = c1.Close()
	if primaryCalled {
		t.Fatalf("expected primary NOT to be dialed for raw IP target")
	}

	// Domain target must still use primary.
	c2, w2, err := pool.PriorityDialForHost(
		context.Background(), bgCtx, "speed.cloudflare.com:443", time.Second, time.Second, 20*time.Millisecond, nil,
		dialFn, nil, nil,
	)
	if err != nil || w2 != primary {
		t.Fatalf("expected primary for domain target, got winner=%s err=%v", w2, err)
	}
	_ = c2.Close()
}

func TestPriorityDialUsesSeparateFallbackTimeout(t *testing.T) {
	pool := NewEndpointPool([]string{"primary:1", "backup:2"}, 30*time.Second)
	bgCtx, bgCancel := context.WithCancel(context.Background())
	defer bgCancel()

	var primaryBudget, backupBudget time.Duration
	c, w, err := pool.PriorityDialForHost(
		context.Background(), bgCtx, "example.com:443",
		120*time.Millisecond, 600*time.Millisecond, 3*time.Second, nil,
		func(dctx context.Context, addr string) (net.Conn, error) {
			dl, _ := dctx.Deadline()
			rem := time.Until(dl)
			if addr == "primary:1" {
				primaryBudget = rem
				return nil, errors.New("primary failed")
			}
			backupBudget = rem
			c1, c2 := net.Pipe()
			_ = c2.Close()
			return c1, nil
		},
		nil, nil,
	)
	if err != nil || w != "backup:2" {
		t.Fatalf("expected backup:2, got winner=%s err=%v", w, err)
	}
	_ = c.Close()
	if primaryBudget > 250*time.Millisecond {
		t.Fatalf("primaryBudget too large: %v", primaryBudget)
	}
	if backupBudget < 350*time.Millisecond {
		t.Fatalf("expected backupBudget >= 350ms (from fallbackAttemptTimeout), got %v", backupBudget)
	}
}
