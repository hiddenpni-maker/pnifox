package tunnel

import (
	"context"
	"net"
	"sync"
	"sync/atomic"
	"time"
)

type warmEntry struct {
	conn      net.Conn
	createdAt time.Time
}

// PreWarmPool maintains background pre-warmed connections that rotate BEFORE
// ISP stateful DPI hits its 12-15s TCP freeze window, giving 0ms handoff latency.
type PreWarmPool struct {
	dialFn func(ctx context.Context) (net.Conn, error)
	maxTTL time.Duration
	size   int

	mu           sync.Mutex
	entries      []warmEntry
	closed       bool
	done         chan struct{}
	poolCtx      context.Context
	replenishing atomic.Bool
}

// NewPreWarmPool creates a proactive rotation pool with the given capacity and max age (e.g. 9s).
func NewPreWarmPool(size int, maxTTL time.Duration, dialFn func(ctx context.Context) (net.Conn, error)) *PreWarmPool {
	if size <= 0 {
		size = 2
	}
	if maxTTL <= 0 {
		maxTTL = 9 * time.Second
	}
	return &PreWarmPool{
		dialFn: dialFn,
		maxTTL: maxTTL,
		size:   size,
		done:   make(chan struct{}),
	}
}

// Start launches the background warmer & pre-freeze evictor until ctx is cancelled or Close is called.
func (p *PreWarmPool) Start(ctx context.Context) {
	p.mu.Lock()
	if p.closed {
		p.mu.Unlock()
		return
	}
	p.poolCtx = ctx
	doneCh := p.done
	p.mu.Unlock()
	go func() {
		ticker := time.NewTicker(1 * time.Second)
		defer ticker.Stop()
		p.replenish(ctx)
		for {
			select {
			case <-ctx.Done():
				p.Close()
				return
			case <-doneCh:
				return
			case <-ticker.C:
				p.evictExpired()
				p.replenish(ctx)
			}
		}
	}()
}

// Acquire returns a fresh pre-warmed connection immediately if available, or dials on demand.
func (p *PreWarmPool) Acquire(ctx context.Context) (net.Conn, bool, error) {
	p.mu.Lock()
	if p.closed {
		p.mu.Unlock()
		return nil, false, net.ErrClosed
	}
	now := time.Now()
	for len(p.entries) > 0 {
		e := p.entries[0]
		p.entries = p.entries[1:]
		if now.Sub(e.createdAt) < p.maxTTL {
			bgCtx := p.poolCtx
			if bgCtx == nil {
				bgCtx = context.Background()
			}
			p.mu.Unlock()
			go p.replenish(bgCtx)
			return e.conn, true, nil
		}
		_ = e.conn.Close()
	}
	p.mu.Unlock()

	c, err := p.dialFn(ctx)
	return c, false, err
}

func (p *PreWarmPool) evictExpired() {
	p.mu.Lock()
	defer p.mu.Unlock()
	now := time.Now()
	kept := p.entries[:0]
	for _, e := range p.entries {
		if now.Sub(e.createdAt) < p.maxTTL {
			kept = append(kept, e)
		} else {
			_ = e.conn.Close()
		}
	}
	p.entries = kept
}

func (p *PreWarmPool) replenish(ctx context.Context) {
	if !p.replenishing.CompareAndSwap(false, true) {
		return
	}
	defer p.replenishing.Store(false)
	p.mu.Lock()
	if p.closed || len(p.entries) >= p.size {
		p.mu.Unlock()
		return
	}
	needed := p.size - len(p.entries)
	p.mu.Unlock()

	for i := 0; i < needed; i++ {
		dctx, cancel := context.WithTimeout(ctx, 4*time.Second)
		c, err := p.dialFn(dctx)
		cancel()
		if err != nil || c == nil {
			return
		}
		p.mu.Lock()
		if p.closed || len(p.entries) >= p.size {
			p.mu.Unlock()
			_ = c.Close()
			return
		}
		p.entries = append(p.entries, warmEntry{conn: c, createdAt: time.Now()})
		p.mu.Unlock()
	}
}

// Close closes all queued warm connections and stops the background ticker goroutine.
func (p *PreWarmPool) Close() {
	p.mu.Lock()
	defer p.mu.Unlock()
	if !p.closed {
		p.closed = true
		if p.done != nil {
			close(p.done)
		}
	}
	for _, e := range p.entries {
		_ = e.conn.Close()
	}
	p.entries = nil
}
