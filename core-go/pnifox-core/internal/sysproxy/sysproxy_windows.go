//go:build windows

package sysproxy

import (
	"fmt"
	"strings"
	"syscall"

	"golang.org/x/sys/windows/registry"
)

const (
	internetSettingsKeyPath       = `Software\Microsoft\Windows\CurrentVersion\Internet Settings`
	internetOptionSettingsChanged = 39
	internetOptionRefresh         = 37
	defaultBypassList             = "localhost;127.*;10.*;172.16.*;192.168.*;*.ir;*.local;<local>"
)

var (
	wininetDLL          = syscall.NewLazyDLL("wininet.dll")
	procInternetSetOptW = wininetDLL.NewProc("InternetSetOptionW")
)

// Snapshot stores the user's previous system proxy settings so they are cleanly restored on exit.
type Snapshot struct {
	hadEnable   bool
	prevEnable  uint64
	hadServer   bool
	prevServer  string
	hadOverride bool
	prevOverride string
}

// Enable sets the current user's Windows HTTP/HTTPS system proxy (no Administrator rights required)
// and notifies WinINet so browsers and apps switch immediately.
func Enable(httpProxyAddr string, bypassIran bool) (*Snapshot, error) {
	addr := strings.TrimSpace(httpProxyAddr)
	if addr == "" {
		return nil, fmt.Errorf("sysproxy: empty proxy address")
	}
	k, err := registry.OpenKey(registry.CURRENT_USER, internetSettingsKeyPath, registry.QUERY_VALUE|registry.SET_VALUE)
	if err != nil {
		return nil, fmt.Errorf("sysproxy: open registry key: %w", err)
	}
	defer k.Close()

	snap := &Snapshot{}
	if v, _, err := k.GetIntegerValue("ProxyEnable"); err == nil {
		snap.hadEnable = true
		snap.prevEnable = v
	}
	if v, _, err := k.GetStringValue("ProxyServer"); err == nil {
		snap.hadServer = true
		snap.prevServer = v
	}
	if v, _, err := k.GetStringValue("ProxyOverride"); err == nil {
		snap.hadOverride = true
		snap.prevOverride = v
	}

	bypass := "localhost;127.*;10.*;172.16.*;192.168.*;*.local;<local>"
	if bypassIran {
		bypass = defaultBypassList
	}
	if err := k.SetStringValue("ProxyServer", addr); err != nil {
		return nil, fmt.Errorf("sysproxy: set ProxyServer: %w", err)
	}
	if err := k.SetStringValue("ProxyOverride", bypass); err != nil {
		_ = snap.Restore()
		return nil, fmt.Errorf("sysproxy: set ProxyOverride: %w", err)
	}
	if err := k.SetDWordValue("ProxyEnable", 1); err != nil {
		_ = snap.Restore()
		return nil, fmt.Errorf("sysproxy: set ProxyEnable: %w", err)
	}
	notifyWinINet()
	return snap, nil
}

// Restore reverts the Windows system proxy back to the saved snapshot.
func (s *Snapshot) Restore() error {
	if s == nil {
		return nil
	}
	k, err := registry.OpenKey(registry.CURRENT_USER, internetSettingsKeyPath, registry.SET_VALUE)
	if err != nil {
		return err
	}
	defer k.Close()

	if s.hadEnable {
		_ = k.SetDWordValue("ProxyEnable", uint32(s.prevEnable))
	} else {
		_ = k.SetDWordValue("ProxyEnable", 0)
	}
	if s.hadServer {
		_ = k.SetStringValue("ProxyServer", s.prevServer)
	} else {
		_ = k.DeleteValue("ProxyServer")
	}
	if s.hadOverride {
		_ = k.SetStringValue("ProxyOverride", s.prevOverride)
	} else {
		_ = k.DeleteValue("ProxyOverride")
	}
	notifyWinINet()
	return nil
}

func notifyWinINet() {
	_, _, _ = procInternetSetOptW.Call(0, internetOptionSettingsChanged, 0, 0)
	_, _, _ = procInternetSetOptW.Call(0, internetOptionRefresh, 0, 0)
}
