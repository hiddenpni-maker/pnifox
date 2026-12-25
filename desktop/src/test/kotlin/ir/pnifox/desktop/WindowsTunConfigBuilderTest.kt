package ir.pnifox.desktop

import ir.pnifox.core.model.AppSettings
import ir.pnifox.desktop.core.WindowsSecurityHelper
import ir.pnifox.desktop.core.WindowsTunConfigBuilder
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowsTunConfigBuilderTest {

    @Test
    fun `tun bridge config sets wintun interface, socks detour, process bypass, and iran rules`() {
        val app = AppSettings(
            bypassIranEnabled = true,
            bypassPrivateLanEnabled = true,
            blockAdsEnabled = true,
            mtu = 1420,
        )
        val json = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = app,
            socksPort = 10818,
            clashApiPort = 19090,
            clashSecret = "tok123",
            bypassTargetIps = listOf("162.159.198.2", "216.239.38.120"),
        )
        assertTrue(json.contains("\"type\":\"tun\""))
        assertTrue(json.contains("\"stack\":\"mixed\""))
        assertTrue(json.contains("\"auto_route\":true"))
        assertTrue(json.contains("\"162.159.198.2/32\""))
        assertTrue(json.contains("\"216.239.38.120/32\""))
        assertTrue(json.contains("\"server_port\":10818"))
        assertTrue(json.contains("\"aether.exe\""))
        assertTrue(json.contains("\"pnifox.exe\""))
        assertTrue(json.contains("\"mhrv-rs.exe\""))
        assertTrue(json.contains("\"firefox-vpn-core.exe\""))
        assertTrue(json.contains("\"pnifox-core.exe\""))
        assertTrue(json.indexOf("\"process_name\"") < json.indexOf("\"hijack-dns\""))
        assertTrue(json.contains("\"external_controller\":\"127.0.0.1:19090\""))
        assertTrue(json.contains("\"secret\":\"tok123\""))
        assertTrue(json.contains("\"ip_is_private\":true"))

        val dnsOnlyJson = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = app,
            socksPort = 10818,
            bypassTargetIps = listOf("10.202.10.10"),
            dnsChangerOnly = true,
            overrideResolver = "10.202.10.10",
        )
        assertTrue(dnsOnlyJson.contains("\"final\":\"direct\""))
        assertTrue(dnsOnlyJson.contains("\"server\":\"10.202.10.10\""))
        assertFalse(dnsOnlyJson.contains("\"server\":\"10.202.10.10\",\"detour\":\"socks-out\""))
    }

    @Test
    fun `system gateway config exposes authenticated localhost ports and sanitizes secrets in logs`() {
        val gwJson = WindowsTunConfigBuilder.buildSystemGatewayConfig(
            appSettings = AppSettings(allowLan = false, bypassIranEnabled = true, blockAdsEnabled = true),
            socksListenPort = 10820,
            httpListenPort = 10821,
            upstreamSocksPort = 10818,
            clashApiPort = 19090,
            clashSecret = "secretXYZ",
        )
        assertTrue(gwJson.contains("\"type\":\"socks\""))
        assertTrue(gwJson.contains("\"type\":\"http\""))
        assertTrue(gwJson.contains("\"listen\":\"127.0.0.1\""))
        assertTrue(gwJson.contains("\"listen_port\":10820"))
        assertTrue(gwJson.contains("\"listen_port\":10821"))
        assertTrue(gwJson.contains("\"secret\":\"secretXYZ\""))
        assertTrue(!gwJson.contains("\"0.0.0.0\""))

        val redacted = WindowsSecurityHelper.sanitizeLogLine("""Connecting vless://my-secret-uuid@host.com:443 Authorization: Bearer abc12345 "auth_key":"TopSecretKey" """)
        assertFalse(redacted.contains("my-secret-uuid"))
        assertFalse(redacted.contains("abc12345"))
        assertFalse(redacted.contains("TopSecretKey"))
        assertTrue(redacted.contains("***"))
    }

    @Test
    fun `tun bridge preserves DoH custom path and emits dns rules for iran bypass and whitelist mode`() {
        val iranJson = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = AppSettings(
                localDns = "https://dns.nextdns.io/abc123",
                bypassIranEnabled = true,
            ),
        )
        assertTrue(iranJson.contains("\"server\":\"dns.nextdns.io\""))
        assertTrue(iranJson.contains("\"path\":\"/abc123\""))
        assertTrue(iranJson.contains("\"domain_suffix\":[\".ir\""))
        assertTrue(iranJson.contains("\"server\":\"dns-direct\""))

        val wlJson = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = AppSettings(
                localDns = "https://1.1.1.1/dns-query",
                perAppProxyEnabled = true,
                perAppWhitelistMode = true,
                perAppPackages = setOf("chrome.exe"),
            ),
        )
        assertTrue(wlJson.contains("\"process_name\":[\"chrome.exe\"]"))
        assertTrue(wlJson.contains("\"final\":\"dns-direct\""))

        // Malformed "quic" or DoH URL in secondary fallback must never emit invalid UDP host strings
        val sanitizedDnsOnlyJson = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = AppSettings(),
            dnsChangerOnly = true,
            overrideResolver = "quic",
            secondaryOverrideResolver = "https://dns.google/dns-query",
        )
        assertFalse(sanitizedDnsOnlyJson.contains("\"server\":\"quic\""))
        assertFalse(sanitizedDnsOnlyJson.contains("\"server\":\"https\""))
        assertTrue(sanitizedDnsOnlyJson.contains("\"server\":\"10.202.10.10\""))
        assertTrue(sanitizedDnsOnlyJson.contains("\"server\":\"178.22.122.100\""))
    }

    @Test
    fun `ipv4-only tun enables strict_route, omits ipv6 tun address, and suppresses AAAA queries`() {
        val v4Only = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = AppSettings(ipv6Enabled = false),
        )
        assertTrue(v4Only.contains("\"strict_route\":true"))
        assertFalse(v4Only.contains("fdfe:dcba:9876::1/126"))
        assertTrue(v4Only.contains("\"strategy\":\"ipv4_only\""))
        assertTrue(v4Only.contains("\"query_type\":[\"AAAA\"]"))
        assertTrue(v4Only.contains("\"rcode\":\"NOERROR\""))

        val dualStack = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = AppSettings(ipv6Enabled = true),
        )
        assertTrue(dualStack.contains("fdfe:dcba:9876::1/126"))
        assertFalse(dualStack.contains("\"strategy\":\"ipv4_only\""))
        assertFalse(dualStack.contains("\"query_type\":[\"AAAA\"]"))
    }

    @Test
    fun `custom direct rules emit separate OR sing-box rules and sanitize URLs, ports, and IPv6`() {
        val json = WindowsTunConfigBuilder.buildTunBridgeConfig(
            appSettings = AppSettings(
                bypassIranEnabled = true,
                customDirectRules = """
                    https://my-bank.com:443/login
                    full:exact.example.org
                    keyword:shaparak
                    185.143.234.10
                    2001:db8::1
                """.trimIndent(),
            ),
        )
        // Must sanitize URL/port into domain suffix, never misclassify as ip_cidr
        assertTrue(json.contains("\"my-bank.com\""))
        assertFalse(json.contains("\"my-bank.com:443/32\""))
        assertFalse(json.contains("https://"))
        // Must format IPv4 with /32 and IPv6 with /128
        assertTrue(json.contains("\"185.143.234.10/32\""))
        assertTrue(json.contains("\"2001:db8::1/128\""))
        assertFalse(json.contains("\"2001:db8::1/32\""))
        // Must NOT combine domain_suffix and domain (or domain_keyword / ip_cidr) inside the same rule object
        assertFalse(json.contains("\"domain_suffix\":[") && json.contains("],\"domain\":["))
        assertFalse(json.contains("\"domain\":[") && json.contains("],\"domain_keyword\":["))
        assertFalse(json.contains("\"domain_keyword\":[") && json.contains("],\"ip_cidr\":["))
    }
}
