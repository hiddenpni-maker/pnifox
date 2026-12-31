//go:build !windows && !linux

package tun

import (
	"fmt"
	"syscall"
)

// RouteGuard is a no-op stub on unsupported TUN route platforms.
type RouteGuard struct{}

func wrapCreateTUNError(err error) error {
	return fmt.Errorf("tun: create TUN device: %w", err)
}

func setupOSRoutes(tunName string, mtu int, logf func(format string, args ...any)) (*RouteGuard, error) {
	return nil, fmt.Errorf("tun: automatic OS routing is currently supported on Windows and Linux")
}

// DirectControl returns nil on unsupported platforms.
func (rg *RouteGuard) DirectControl() func(network, address string, c syscall.RawConn) error {
	return nil
}

// Restore is a no-op on unsupported platforms.
func (rg *RouteGuard) Restore() {}
