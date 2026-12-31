//go:build !windows

package sysproxy

import "errors"

// Snapshot holds previous system proxy state (no-op on headless Linux/OpenWrt/Android).
type Snapshot struct{}

// Enable is currently supported natively on Windows; on Linux/macOS/OpenWrt configure the SOCKS5/HTTP proxy or TUN.
func Enable(httpProxyAddr string, bypassIran bool) (*Snapshot, error) {
	return nil, errors.New("sysproxy: automatic system proxy is currently supported on Windows; use --bind / --http-bind on this OS")
}

// Restore is a no-op on non-Windows platforms.
func (s *Snapshot) Restore() error {
	return nil
}
