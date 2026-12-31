package ir.pnifox.core.vpn

import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.ConnectionError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MasqueProbeAndErrorReportTest {

    @Test
    fun `grok_com is prioritized as default and top MASQUE SNI candidate`() {
        assertEquals("grok.com", MasqueSniScanner.DEFAULT_SNI)
        assertEquals("grok.com", MasqueSniScanner.defaultSniCandidates.first())
        val candidates = MasqueSniScanner.buildCandidates()
        assertEquals("grok.com", candidates.first())
    }

    @Test
    fun `parseSettingsEnableConnectProtocol detects RFC 8441 setting 0x0008 equal to 1`() {
        // Two 6-byte settings: MAX_CONCURRENT_STREAMS (0x0003)=100, ENABLE_CONNECT_PROTOCOL (0x0008)=1
        val validPayload = byteArrayOf(
            0x00, 0x03, 0x00, 0x00, 0x00, 0x64,
            0x00, 0x08, 0x00, 0x00, 0x00, 0x01,
        )
        assertTrue(MasqueSniScanner.parseSettingsEnableConnectProtocol(validPayload))

        // ENABLE_CONNECT_PROTOCOL (0x0008)=0 -> false
        val disabledPayload = byteArrayOf(0x00, 0x08, 0x00, 0x00, 0x00, 0x00)
        assertFalse(MasqueSniScanner.parseSettingsEnableConnectProtocol(disabledPayload))

        // Unrelated setting only -> false
        val otherPayload = byteArrayOf(0x00, 0x04, 0x00, 0x01, 0x00, 0x00)
        assertFalse(MasqueSniScanner.parseSettingsEnableConnectProtocol(otherPayload))
    }

    @Test
    fun `diagnoseFromLogs identifies MASQUE DPI drop and MHR 401 and builds full report`() {
        val masqueLogs = listOf(
            "[01:10:01] INFO/Aether: dialing 162.159.198.2:443",
            "[01:10:02] ERROR/Aether: masque/h2 connect-ip failed: unexpected EOF after handshake",
        )
        val diagMasque = ConnectionErrorAdvisor.diagnoseFromLogs(
            rawError = ConnectionError.ProcessExited(1, "exited"),
            section = ActiveSectionEngine.AETHER,
            recentLogs = masqueLogs,
        )
        assertTrue(diagMasque.reasonFa.contains("grok.com"))

        val mhrLogs = listOf(
            "[01:12:00] INFO/MHR: connecting to script.google.com",
            "[01:12:01] ERROR/MHR: HTTP 401 Unauthorized (AUTH_KEY mismatch)",
        )
        val diagMhr = ConnectionErrorAdvisor.diagnoseFromLogs(
            rawError = ConnectionError.ProcessExited(1, "401"),
            section = ActiveSectionEngine.MHR,
            recentLogs = mhrLogs,
        )
        assertTrue(diagMhr.reasonFa.contains("AUTH_KEY"))

        val report = ConnectionErrorAdvisor.buildDiagnosticReport(
            section = ActiveSectionEngine.AETHER,
            error = diagMasque,
            stageLabelFa = "برقراری تونل MASQUE",
            stageLabelEn = "Establishing MASQUE tunnel",
            recentLogs = masqueLogs,
            platformLabel = "Desktop (Windows)",
        )
        assertTrue(report.contains("=== PNIFOX Connection Error Report ==="))
        assertTrue(report.contains("برقراری تونل MASQUE"))
        assertTrue(report.contains("connect-ip failed"))
    }

    @Test
    fun `H2 Extended CONNECT frame and status decoder handle indexed, literal, and Huffman status codes`() {
        val frame = MasqueSniScanner.buildConnectIpHeadersFrame()
        assertEquals(0x01, frame[3].toInt() and 0xFF)
        assertEquals(0x04, frame[4].toInt() and 0xFF)
        assertEquals(0x01, frame[8].toInt() and 0xFF)

        assertEquals(200, MasqueSniScanner.parseH2ResponseStatusCode(0x04, byteArrayOf(0x88.toByte())))
        assertEquals(400, MasqueSniScanner.parseH2ResponseStatusCode(0x04, byteArrayOf(0x8c.toByte())))
        assertEquals(500, MasqueSniScanner.parseH2ResponseStatusCode(0x04, byteArrayOf(0x8e.toByte())))

        val lit401 = byteArrayOf(0x08, 0x03, '4'.code.toByte(), '0'.code.toByte(), '1'.code.toByte())
        val lit502 = byteArrayOf(0x08, 0x03, '5'.code.toByte(), '0'.code.toByte(), '2'.code.toByte())
        assertEquals(401, MasqueSniScanner.parseH2ResponseStatusCode(0x04, lit401))
        assertEquals(502, MasqueSniScanner.parseH2ResponseStatusCode(0x04, lit502))

        val huff401 = byteArrayOf(0x48, 0x82.toByte(), 0x64, 0x01)
        assertEquals(401, MasqueSniScanner.parseH2ResponseStatusCode(0x04, huff401))

        val huff502 = byteArrayOf(0x48, 0x82.toByte(), 0x68, 0x02)
        assertEquals(502, MasqueSniScanner.parseH2ResponseStatusCode(0x04, huff502))

        assertTrue(MasqueSniScanner.isMasqueConnectStatusAccepted(200))
        assertTrue(MasqueSniScanner.isMasqueConnectStatusAccepted(401))
        assertTrue(MasqueSniScanner.isMasqueConnectStatusAccepted(403))
        assertFalse(MasqueSniScanner.isMasqueConnectStatusAccepted(502))
        assertFalse(MasqueSniScanner.isMasqueConnectStatusAccepted(503))
        assertFalse(MasqueSniScanner.isMasqueConnectStatusAccepted(421))
    }

    @Test
    fun `QUIC v1 Initial packet builder produces RFC 9000 compliant 1200-byte packet and RFC 9001 keys`() {
        val rfcDcid = byteArrayOf(
            0x83.toByte(), 0x94.toByte(), 0xc8.toByte(), 0xf0.toByte(),
            0x3e.toByte(), 0x51.toByte(), 0x57.toByte(), 0x08.toByte(),
        )
        val salt = byteArrayOf(
            0x38.toByte(), 0x76.toByte(), 0x2c.toByte(), 0xf7.toByte(),
            0xf5.toByte(), 0x59.toByte(), 0x34.toByte(), 0xb3.toByte(),
            0x4d.toByte(), 0x17.toByte(), 0x9a.toByte(), 0xe6.toByte(),
            0xa4.toByte(), 0xc8.toByte(), 0x0c.toByte(), 0xad.toByte(),
            0xcc.toByte(), 0xbb.toByte(), 0x7f.toByte(), 0x0a.toByte(),
        )
        val initialSecret = MasqueSniScanner.hkdfExtractSha256(salt, rfcDcid)
        val clientIn = MasqueSniScanner.hkdfExpandLabelSha256(initialSecret, "client in", 32)
        val key = MasqueSniScanner.hkdfExpandLabelSha256(clientIn, "quic key", 16)
        assertEquals("1f369613dd76d5467730efcbe3b1a22d", key.joinToString("") { "%02x".format(it) })

        val pkt = MasqueSniScanner.buildQuicV1InitialPacket("sciencedirect.com", rfcDcid)
        assertTrue(pkt.size >= 1200)
        assertEquals(0xC0, pkt[0].toInt() and 0xF0)
        assertEquals(0x00, pkt[1].toInt() and 0xFF)
        assertEquals(0x00, pkt[2].toInt() and 0xFF)
        assertEquals(0x00, pkt[3].toInt() and 0xFF)
        assertEquals(0x01, pkt[4].toInt() and 0xFF)
    }

    @Test
    fun `diagnose identifies Cloudflare MASQUE proxy CONNECT 50x rejection`() {
        val diag = ConnectionErrorAdvisor.diagnose(
            rawError = ConnectionError.HandshakeTimeout(),
            lastLogLine = "2026-12-31T11:24:42Z WARN proxy CONNECT failed: 502 Bad Gateway",
            usePsiphon = false,
            isAkamaiCdn = false,
            isMasqueHttp2 = true,
        )
        assertTrue(diag.reasonFa.contains("CONNECT"))
        assertTrue(diag.reasonFa.contains("50x"))
    }

    @Test
    fun `H2 anonymous GET probe frame and status policy handle ENABLE_CONNECT_PROTOCOL=0 cleanly`() {
        val getFrame = MasqueSniScanner.buildH2GetProbeHeadersFrame()
        assertEquals(0x01, getFrame[3].toInt() and 0xFF) // HEADERS
        assertEquals(0x05, getFrame[4].toInt() and 0xFF) // END_STREAM | END_HEADERS
        assertEquals(0x01, getFrame[8].toInt() and 0xFF) // Stream 1

        // When ENABLE_CONNECT_PROTOCOL=0 (anonymous non-mTLS probe), Cloudflare MASQUE returns 404/405
        assertTrue(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(404, usedConnectIp = false))
        assertTrue(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(405, usedConnectIp = false))
        assertTrue(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(200, usedConnectIp = false))
        assertFalse(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(421, usedConnectIp = false))
        assertFalse(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(502, usedConnectIp = false))
        assertFalse(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(503, usedConnectIp = false))

        // When Extended CONNECT was sent, 404/405 remain rejected
        assertFalse(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(404, usedConnectIp = true))
        assertTrue(MasqueSniScanner.isMasqueH2ProbeStatusAccepted(401, usedConnectIp = true))
    }

    @Test
    fun `QUIC H3 anti-DPI STUN preamble and UDP noise packets are RFC 5389 and non-QUIC compliant`() {
        val stun1 = MasqueSniScanner.buildStunBindingRequest()
        val stun2 = MasqueSniScanner.buildStunBindingRequest()
        assertEquals(20, stun1.size)
        assertEquals(0x00, stun1[0].toInt() and 0xFF)
        assertEquals(0x01, stun1[1].toInt() and 0xFF) // Binding Request
        assertEquals(0x00, stun1[2].toInt() and 0xFF)
        assertEquals(0x00, stun1[3].toInt() and 0xFF) // Length = 0
        assertEquals(0x21, stun1[4].toInt() and 0xFF)
        assertEquals(0x12, stun1[5].toInt() and 0xFF)
        assertEquals(0xA4, stun1[6].toInt() and 0xFF)
        assertEquals(0x42, stun1[7].toInt() and 0xFF) // Magic cookie
        assertFalse(stun1.contentEquals(stun2)) // Random 96-bit transaction ID

        repeat(20) {
            val noise = MasqueSniScanner.buildUdpNoisePacket()
            assertTrue(noise.size in 48..96)
            val b0 = noise[0].toInt() and 0xFF
            assertEquals(0, b0 and 0x80) // Never QUIC Long Header
            assertFalse(b0 in 0..4) // Never WireGuard handshake type
        }

        val ports = MasqueSniScanner.defaultMasqueQuicEndpoints.map { it.second }.toSet()
        assertTrue(443 in ports && 4500 in ports && 500 in ports && 1701 in ports)
    }
}
