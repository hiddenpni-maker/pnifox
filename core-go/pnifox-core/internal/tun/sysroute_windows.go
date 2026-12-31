//go:build windows

package tun

import (
	"encoding/binary"
	"fmt"
	"net"
	"os/exec"
	"strconv"
	"strings"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

var (
	iphlpapiDLL      = syscall.NewLazyDLL("iphlpapi.dll")
	procGetBestRoute = iphlpapiDLL.NewProc("GetBestRoute")
)

const (
	winIPUnicastIf   = 31 // IP_UNICAST_IF (network byte order)
	winIPv6UnicastIf = 31 // IPV6_UNICAST_IF (host byte order)
)

type mibIPForwardRow struct {
	ForwardDest      uint32
	ForwardMask      uint32
	ForwardPolicy    uint32
	ForwardNextHop   uint32
	ForwardIfIndex   uint32
	ForwardType      uint32
	ForwardProto     uint32
	ForwardAge       uint32
	ForwardNextHopAS uint32
	ForwardMetric1   uint32
	ForwardMetric2   uint32
	ForwardMetric3   uint32
	ForwardMetric4   uint32
	ForwardMetric5   uint32
}

type bypassPrefix struct {
	network string
	mask    string
}

// Cloudflare WARP/MASQUE & enrollment CIDR ranges bypassed via physical interface to prevent routing loops.
var cloudflareBypassPrefixes = []bypassPrefix{
	{network: "162.159.192.0", mask: "255.255.192.0"},
	{network: "162.159.128.0", mask: "255.255.224.0"},
	{network: "104.16.0.0", mask: "255.240.0.0"},
	{network: "188.114.96.0", mask: "255.255.240.0"},
}

// RouteGuard tracks added Windows routes and physical NIC index so DIRECT traffic bypasses TUN cleanly.
type RouteGuard struct {
	tunName        string
	physIfIndex    uint32
	addedBypass    []bypassPrefix
	splitAdded     bool
	ipv6SplitAdded bool
	logf           func(format string, args ...any)
}

func wrapCreateTUNError(err error) error {
	msg := strings.ToLower(err.Error())
	if strings.Contains(msg, "wintun") || strings.Contains(msg, "module could not be found") || strings.Contains(msg, "dll") {
		return fmt.Errorf("tun: wintun.dll not found — download official wintun.dll (amd64) and place it next to pnifox-core.exe (%w)", err)
	}
	if strings.Contains(msg, "access is denied") || strings.Contains(msg, "privilege") {
		return fmt.Errorf("tun: Administrator privileges required on Windows — right-click PowerShell and select 'Run as Administrator' (%w)", err)
	}
	return fmt.Errorf("tun: create Wintun adapter: %w", err)
}

func getPhysicalDefaultRoute() (gwIP string, ifIndex uint32, err error) {
	var row mibIPForwardRow
	// 1.1.1.1 in network byte order = 0x01010101
	ret, _, _ := procGetBestRoute.Call(uintptr(0x01010101), 0, uintptr(unsafe.Pointer(&row)))
	if ret != 0 {
		return "", 0, fmt.Errorf("GetBestRoute failed with code %d", ret)
	}
	nh := row.ForwardNextHop
	ip := net.IPv4(byte(nh), byte(nh>>8), byte(nh>>16), byte(nh>>24))
	return ip.String(), row.ForwardIfIndex, nil
}

func runQuiet(name string, args ...string) error {
	cmd := exec.Command(name, args...)
	out, err := cmd.CombinedOutput()
	if err != nil {
		return fmt.Errorf("%s %s: %v (%s)", name, strings.Join(args, " "), err, strings.TrimSpace(string(out)))
	}
	return nil
}

func setupOSRoutes(tunName string, mtu int, logf func(format string, args ...any)) (*RouteGuard, error) {
	// Clear any stale split-default routes left behind by a previous crashed --tun process
	// BEFORE calling GetBestRoute(1.1.1.1), otherwise we'd pick the dead TUN adapter itself.
	_ = runQuiet("route", "delete", "0.0.0.0", "mask", "128.0.0.0")
	_ = runQuiet("route", "delete", "128.0.0.0", "mask", "128.0.0.0")

	gwIP, physIf, err := getPhysicalDefaultRoute()
	if err != nil {
		return nil, fmt.Errorf("tun: detect physical gateway: %w", err)
	}
	tunIface, err := net.InterfaceByName(tunName)
	if err != nil {
		return nil, fmt.Errorf("tun: find adapter %q: %w", tunName, err)
	}

	// 1. Assign static RFC 2544 IP, MTU, and clean DNS to the Wintun adapter.
	if err := runQuiet("netsh", "interface", "ipv4", "set", "address",
		"name="+tunName, "source=static", "addr="+DefaultTunIP, "mask=255.255.0.0", "gateway=none"); err != nil {
		return nil, fmt.Errorf("tun: set IP on %s: %w", tunName, err)
	}
	_ = runQuiet("netsh", "interface", "ipv4", "set", "subinterface", tunName,
		fmt.Sprintf("mtu=%d", mtu), "store=active")
	_ = runQuiet("netsh", "interface", "ipv4", "set", "dnsservers",
		"name="+tunName, "source=static", "addr=1.1.1.1", "register=none", "validate=no")
	_ = runQuiet("netsh", "interface", "ipv4", "add", "dnsservers",
		"name="+tunName, "addr=8.8.8.8", "index=2", "validate=no")

	rg := &RouteGuard{
		tunName:     tunName,
		physIfIndex: physIf,
		logf:        logf,
	}

	// 2. Pin Cloudflare MASQUE/WARP ranges to the physical adapter to prevent routing loops.
	physIfStr := strconv.FormatUint(uint64(physIf), 10)
	for _, bp := range cloudflareBypassPrefixes {
		_ = runQuiet("route", "delete", bp.network, "mask", bp.mask)
		if rErr := runQuiet("route", "add", bp.network, "mask", bp.mask, gwIP, "if", physIfStr, "metric", "1"); rErr != nil {
			rg.Restore()
			return nil, fmt.Errorf("tun: add bypass route %s: %w", bp.network, rErr)
		}
		rg.addedBypass = append(rg.addedBypass, bp)
	}

	// 3. Install split-default routes (0.0.0.0/1 + 128.0.0.0/1) pointing to TUN without touching original 0.0.0.0/0.
	tunIfStr := strconv.Itoa(tunIface.Index)
	_ = runQuiet("route", "delete", "0.0.0.0", "mask", "128.0.0.0")
	_ = runQuiet("route", "delete", "128.0.0.0", "mask", "128.0.0.0")
	if err := runQuiet("route", "add", "0.0.0.0", "mask", "128.0.0.0", DefaultTunGW, "if", tunIfStr, "metric", "5"); err != nil {
		rg.Restore()
		return nil, fmt.Errorf("tun: add 0.0.0.0/1 route: %w", err)
	}
	if err := runQuiet("route", "add", "128.0.0.0", "mask", "128.0.0.0", DefaultTunGW, "if", tunIfStr, "metric", "5"); err != nil {
		_ = runQuiet("route", "delete", "0.0.0.0", "mask", "128.0.0.0")
		rg.Restore()
		return nil, fmt.Errorf("tun: add 128.0.0.0/1 route: %w", err)
	}
	rg.splitAdded = true
	// Also capture IPv6 traffic & DNS into TUN on dual-stack hosts so real IPv6 never leaks to the ISP.
	if err := runQuiet("netsh", "interface", "ipv6", "set", "address",
		"interface="+tunName, "address=fd00:233::1/126", "store=active"); err == nil {
		_ = runQuiet("netsh", "interface", "ipv6", "set", "dnsservers",
			"name="+tunName, "source=static", "addr=2606:4700:4700::1111", "register=none", "validate=no")
		_ = runQuiet("netsh", "interface", "ipv6", "delete", "route", "::/1", tunName)
		_ = runQuiet("netsh", "interface", "ipv6", "delete", "route", "8000::/1", tunName)
		if r1 := runQuiet("netsh", "interface", "ipv6", "add", "route", "::/1", tunName, "metric=5", "store=active"); r1 == nil {
			if r2 := runQuiet("netsh", "interface", "ipv6", "add", "route", "8000::/1", tunName, "metric=5", "store=active"); r2 == nil {
				rg.ipv6SplitAdded = true
			} else {
				_ = runQuiet("netsh", "interface", "ipv6", "delete", "route", "::/1", tunName)
			}
		}
	}
	logf("[+] Windows TUN routes active (physical gw=%s if=%d -> tun=%s if=%d, ipv6=%v)", gwIP, physIf, tunName, tunIface.Index, rg.ipv6SplitAdded)
	return rg, nil
}

// DirectControl returns a net.Dialer.Control function that binds outbound DIRECT_IR sockets
// directly to the physical Windows NIC via IP_UNICAST_IF so they never loop back into TUN.
func (rg *RouteGuard) DirectControl() func(network, address string, c syscall.RawConn) error {
	if rg == nil || rg.physIfIndex == 0 {
		return nil
	}
	ifIdx := rg.physIfIndex
	return func(network, address string, c syscall.RawConn) error {
		var setErr error
		ctrlErr := c.Control(func(fd uintptr) {
			if strings.HasSuffix(network, "6") {
				// physIfIndex comes from IPv4 GetBestRoute(1.1.1.1); only bind IPv6 when that interface has an IPv6 address.
				if iface, err := net.InterfaceByIndex(int(ifIdx)); err == nil {
					if addrs, aErr := iface.Addrs(); aErr == nil {
						for _, a := range addrs {
							if ipn, ok := a.(*net.IPNet); ok && ipn.IP.To4() == nil {
								setErr = windows.SetsockoptInt(windows.Handle(fd), windows.IPPROTO_IPV6, winIPv6UnicastIf, int(ifIdx))
								return
							}
						}
					}
				}
				return
			}
			var b [4]byte
			binary.BigEndian.PutUint32(b[:], ifIdx)
			beIdx := *(*uint32)(unsafe.Pointer(&b[0]))
			setErr = windows.SetsockoptInt(windows.Handle(fd), windows.IPPROTO_IP, winIPUnicastIf, int(beIdx))
		})
		if ctrlErr != nil {
			return ctrlErr
		}
		return setErr
	}
}

// Restore removes the split-default TUN routes and Cloudflare bypass routes cleanly.
func (rg *RouteGuard) Restore() {
	if rg == nil {
		return
	}
	if rg.ipv6SplitAdded && rg.tunName != "" {
		_ = runQuiet("netsh", "interface", "ipv6", "delete", "route", "::/1", rg.tunName)
		_ = runQuiet("netsh", "interface", "ipv6", "delete", "route", "8000::/1", rg.tunName)
		_ = runQuiet("netsh", "interface", "ipv6", "delete", "address", "interface="+rg.tunName, "address=fd00:233::1")
		_ = runQuiet("netsh", "interface", "ipv6", "set", "dnsservers", "name="+rg.tunName, "source=dhcp")
		rg.ipv6SplitAdded = false
	}
	if rg.splitAdded {
		_ = runQuiet("route", "delete", "0.0.0.0", "mask", "128.0.0.0")
		_ = runQuiet("route", "delete", "128.0.0.0", "mask", "128.0.0.0")
		rg.splitAdded = false
	}
	for _, bp := range rg.addedBypass {
		_ = runQuiet("route", "delete", bp.network, "mask", bp.mask)
	}
	rg.addedBypass = nil
	if rg.logf != nil {
		rg.logf("[+] Windows TUN routes cleanly restored")
	}
}
