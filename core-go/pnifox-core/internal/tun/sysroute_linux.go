//go:build linux

package tun

import (
	"fmt"
	"os"
	"os/exec"
	"strings"
	"syscall"
)

var cloudflareBypassCIDRs = []string{
	"162.159.192.0/18",
	"162.159.128.0/19",
	"104.16.0.0/12",
	"188.114.96.0/20",
}

// RouteGuard tracks added Linux routes and physical interface so DIRECT traffic bypasses TUN.
type RouteGuard struct {
	tunName          string
	physDev          string
	addedBypass      []string
	splitAdded       bool
	ipv6SplitAdded   bool
	usedResolvectl   bool
	origResolvConf   []byte
	replacedResolv   bool
	logf             func(format string, args ...any)
}

func wrapCreateTUNError(err error) error {
	return fmt.Errorf("tun: create Linux TUN device (requires root or CAP_NET_ADMIN): %w", err)
}

func runQuiet(name string, args ...string) error {
	cmd := exec.Command(name, args...)
	out, err := cmd.CombinedOutput()
	if err != nil {
		return fmt.Errorf("%s %s: %v (%s)", name, strings.Join(args, " "), err, strings.TrimSpace(string(out)))
	}
	return nil
}

func detectLinuxDefaultGateway() (gw, dev string, err error) {
	out, err := exec.Command("ip", "route", "show", "default").Output()
	if err != nil {
		return "", "", err
	}
	// Parse line-by-line so `via` and `dev` always come from the same route entry.
	for _, line := range strings.Split(string(out), "\n") {
		fields := strings.Fields(line)
		var lGw, lDev string
		for i := 0; i < len(fields)-1; i++ {
			if fields[i] == "via" && lGw == "" {
				lGw = fields[i+1]
			}
			if fields[i] == "dev" && lDev == "" {
				lDev = fields[i+1]
			}
		}
		if lGw != "" && lDev != "" {
			return lGw, lDev, nil
		}
	}
	return "", "", fmt.Errorf("no default IPv4 gateway found")
}

func setupOSRoutes(tunName string, mtu int, logf func(format string, args ...any)) (*RouteGuard, error) {
	gw, physDev, err := detectLinuxDefaultGateway()
	if err != nil {
		return nil, fmt.Errorf("tun: detect Linux gateway: %w", err)
	}
	if err := runQuiet("ip", "addr", "replace", fmt.Sprintf("%s/%d", DefaultTunIP, DefaultPrefix), "dev", tunName); err != nil {
		return nil, fmt.Errorf("tun: assign IP on %s: %w", tunName, err)
	}
	if err := runQuiet("ip", "link", "set", "dev", tunName, "up", "mtu", fmt.Sprintf("%d", mtu)); err != nil {
		return nil, fmt.Errorf("tun: bring up %s: %w", tunName, err)
	}

	rg := &RouteGuard{tunName: tunName, physDev: physDev, logf: logf}
	for _, cidr := range cloudflareBypassCIDRs {
		if rErr := runQuiet("ip", "route", "replace", cidr, "via", gw, "dev", physDev); rErr == nil {
			rg.addedBypass = append(rg.addedBypass, cidr)
		}
	}
	if err := runQuiet("ip", "route", "replace", "0.0.0.0/1", "dev", tunName); err != nil {
		rg.Restore()
		return nil, fmt.Errorf("tun: add 0.0.0.0/1: %w", err)
	}
	if err := runQuiet("ip", "route", "replace", "128.0.0.0/1", "dev", tunName); err != nil {
		_ = runQuiet("ip", "route", "del", "0.0.0.0/1", "dev", tunName)
		rg.Restore()
		return nil, fmt.Errorf("tun: add 128.0.0.0/1: %w", err)
	}
	rg.splitAdded = true
	// Capture IPv6 traffic into TUN on dual-stack Linux hosts so real IPv6 never leaks to the ISP.
	if err := runQuiet("ip", "-6", "addr", "replace", "fd00:233::1/126", "dev", tunName); err == nil {
		if r1 := runQuiet("ip", "-6", "route", "replace", "::/1", "dev", tunName); r1 == nil {
			if r2 := runQuiet("ip", "-6", "route", "replace", "8000::/1", "dev", tunName); r2 == nil {
				rg.ipv6SplitAdded = true
			} else {
				_ = runQuiet("ip", "-6", "route", "del", "::/1", "dev", tunName)
			}
		}
	}
	// Configure DNS on Linux so LAN/ISP resolvers never leak outside TUN.
	if _, lpErr := exec.LookPath("resolvectl"); lpErr == nil {
		if runQuiet("resolvectl", "dns", tunName, "1.1.1.1", "8.8.8.8", "2606:4700:4700::1111") == nil &&
			runQuiet("resolvectl", "domain", tunName, "~.") == nil {
			rg.usedResolvectl = true
		}
	}
	if !rg.usedResolvectl {
		if raw, rErr := os.ReadFile("/etc/resolv.conf"); rErr == nil {
			rg.origResolvConf = raw
			if os.WriteFile("/etc/resolv.conf", []byte("nameserver 1.1.1.1\nnameserver 8.8.8.8\n"), 0o644) == nil {
				rg.replacedResolv = true
			}
		}
	}
	logf("[+] Linux TUN routes active (physical gw=%s dev=%s -> tun=%s, ipv6=%v, resolvectl=%v)", gw, physDev, tunName, rg.ipv6SplitAdded, rg.usedResolvectl)
	return rg, nil
}

// DirectControl returns a net.Dialer.Control function binding DIRECT sockets to physDev via SO_BINDTODEVICE.
func (rg *RouteGuard) DirectControl() func(network, address string, c syscall.RawConn) error {
	if rg == nil || rg.physDev == "" {
		return nil
	}
	dev := rg.physDev
	return func(network, address string, c syscall.RawConn) error {
		var setErr error
		ctrlErr := c.Control(func(fd uintptr) {
			setErr = syscall.SetsockoptString(int(fd), syscall.SOL_SOCKET, syscall.SO_BINDTODEVICE, dev)
		})
		if ctrlErr != nil {
			return ctrlErr
		}
		return setErr
	}
}

// Restore removes added Linux routes cleanly.
func (rg *RouteGuard) Restore() {
	if rg == nil {
		return
	}
	if rg.usedResolvectl {
		_ = runQuiet("resolvectl", "revert", rg.tunName)
		rg.usedResolvectl = false
	}
	if rg.replacedResolv && len(rg.origResolvConf) > 0 {
		_ = os.WriteFile("/etc/resolv.conf", rg.origResolvConf, 0o644)
		rg.replacedResolv = false
		rg.origResolvConf = nil
	}
	if rg.ipv6SplitAdded {
		_ = runQuiet("ip", "-6", "route", "del", "::/1", "dev", rg.tunName)
		_ = runQuiet("ip", "-6", "route", "del", "8000::/1", "dev", rg.tunName)
		_ = runQuiet("ip", "-6", "addr", "del", "fd00:233::1/126", "dev", rg.tunName)
		rg.ipv6SplitAdded = false
	}
	if rg.splitAdded {
		_ = runQuiet("ip", "route", "del", "0.0.0.0/1", "dev", rg.tunName)
		_ = runQuiet("ip", "route", "del", "128.0.0.0/1", "dev", rg.tunName)
		rg.splitAdded = false
	}
	for _, cidr := range rg.addedBypass {
		_ = runQuiet("ip", "route", "del", cidr)
	}
	rg.addedBypass = nil
	if rg.logf != nil {
		rg.logf("[+] Linux TUN routes cleanly restored")
	}
}
