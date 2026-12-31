package ir.pnifox.core.vpn

import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.Base64

class BlackoutRescueToolsTest {

    @Test
    fun `slipnet link parser decodes base64 json and query schemes cleanly`() {
        val rawJson = """
            {
              "name": "Iran-Rescue-01",
              "protocol": "dnstt",
              "nameserver": "t1.example.org",
              "pubkey": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
              "resolver": "217.218.127.127",
              "username": "alice",
              "password": "secret"
            }
        """.trimIndent()
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(rawJson.toByteArray(StandardCharsets.UTF_8))
        val parsed = SlipnetLinkParser.parse("slipnet://$encoded").getOrThrow()

        assertEquals("Iran-Rescue-01", parsed.name)
        assertEquals(SlipnetProtocolKind.DNSTT_SSH, parsed.protocolKind)
        assertEquals("t1.example.org", parsed.nameserver)
        assertEquals("217.218.127.127:53", parsed.resolverAddress)
        assertEquals(DnsTunnelMode.UDP, parsed.tunnelMode)
        assertEquals(DnsInnerProtocol.SSH, parsed.innerProtocol)
        assertEquals("alice", parsed.sshUsername)
        assertEquals("secret", parsed.sshPassword)

        val streamLink = SlipnetLinkParser.parse(
            "slipstream://?ns=q.example.net&dns=85.15.1.14&pubkey=abcd1234&name=SlipStreamTest",
        ).getOrThrow()
        assertEquals(SlipnetProtocolKind.SLIPSTREAM_QUIC, streamLink.protocolKind)
        assertEquals("85.15.1.14:53", streamLink.resolverAddress)
        assertTrue(streamLink.noteFa.contains("DNSTT"))

        assertTrue(SlipnetLinkParser.parse("not-a-valid-link").isFailure)
    }

    @Test
    fun `telegram proxy toolkit extracts ee fakels domain builds uris and handles closed ports`() {
        val domainHex = "cloudflare.com".toByteArray(StandardCharsets.US_ASCII)
            .joinToString("") { "%02x".format(it) }
        val eeSecret = "ee" + "0123456789abcdef0123456789abcdef" + domainHex
        val textBlock = """
            Relay 1: tg://proxy?server=185.10.20.30&port=443&secret=$eeSecret
            Relay 2: https://t.me/proxy?server=9.8.7.6&port=8443&secret=dd00112233445566778899aabbccddeeff
        """.trimIndent()

        val proxies = TelegramProxyToolkit.parseProxies(textBlock)
        assertEquals(2, proxies.size)
        assertTrue(proxies[0].isFakeTls)
        assertEquals("cloudflare.com", proxies[0].domainSni)
        assertFalse(proxies[1].isFakeTls)
        assertEquals("", proxies[1].domainSni)

        assertEquals("tg://socks?server=127.0.0.1&port=10820", TelegramProxyToolkit.buildTgSocksUri("127.0.0.1", 10820))

        // Grab an unused local ephemeral port then close it to test failure reporting cleanly without external network calls
        val freePort = ServerSocket(0).use { it.localPort }
        val deadResult = TelegramProxyToolkit.probeProxy(
            proxies[0].copy(server = "127.0.0.1", port = freePort),
            timeoutMs = 500,
        )
        assertEquals(false, deadResult.isReachable)
        assertEquals(-1, deadResult.lastPingMs)
    }

    @Test
    fun `blackout scanner diagnosis distinguishes external NS leak vs domestic only vs cut`() {
        val leakOpen = DnsE2EScanner.diagnoseBlackout(
            results = listOf(
                DnsE2EResult("TCI", "217.218.127.127", "Iran-ISP", 38L, isReachable = true, isPoisoned = false, resolvedSampleIp = "1.2.3.4", statusNoteEn = "OK", statusNoteFa = "OK", nsLeakVerified = true, leakStatus = DnsLeakStatus.EXTERNAL_LEAK_OPEN),
            ),
            hasCustomTunnel = true,
        )
        assertEquals(BlackoutDiagnosisLevel.READY_LEAK_OPEN, leakOpen.level)
        assertEquals("217.218.127.127", leakOpen.bestLeakIp)

        val domesticOnly = DnsE2EScanner.diagnoseBlackout(
            results = listOf(
                DnsE2EResult("Shecan", "178.22.122.100", "Gaming", 42L, isReachable = true, isPoisoned = false, resolvedSampleIp = "1.2.3.4", statusNoteEn = "Limited", statusNoteFa = "محدود", nsLeakVerified = false, leakStatus = DnsLeakStatus.DOMESTIC_ONLY_OR_BLOCKED),
            ),
            hasCustomTunnel = false,
        )
        assertEquals(BlackoutDiagnosisLevel.LIMITED_RETRY_OR_RELAY, domesticOnly.level)

        val totalCut = DnsE2EScanner.diagnoseBlackout(
            results = listOf(
                DnsE2EResult("TCI", "217.218.127.127", "Iran-ISP", 9999L, isReachable = false, isPoisoned = false, resolvedSampleIp = null, statusNoteEn = "Timeout", statusNoteFa = "قطع", nsLeakVerified = false, leakStatus = DnsLeakStatus.TIMEOUT),
            ),
            hasCustomTunnel = false,
        )
        assertEquals(BlackoutDiagnosisLevel.BLOCKED_NEED_RELAY, totalCut.level)
        assertEquals(null, totalCut.bestLeakIp)
    }

    @Test
    fun `dnstt arg builder respects allowLan 0_0_0_0 bindHost`() {
        val dns = DnsTunnelSettings(
            mode = DnsTunnelMode.UDP,
            resolverAddress = "217.218.127.127",
            nameserver = "ns.example.com",
            publicKeyHex = "aabbccdd",
        )
        val args = AetherArgBuilder().buildDnsttArgs(dns, localSocksPort = 10820, bindHost = "0.0.0.0")
        assertEquals(listOf("-udp", "217.218.127.127:53", "-pubkey", "aabbccdd", "ns.example.com", "0.0.0.0:10820"), args)
    }
}
