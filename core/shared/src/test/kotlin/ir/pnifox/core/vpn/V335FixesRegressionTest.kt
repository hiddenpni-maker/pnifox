package ir.pnifox.core.vpn

import ir.pnifox.core.model.MhrMode
import ir.pnifox.core.model.MhrSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.Test

class V335FixesRegressionTest {

    @Test
    fun `MasqueSniScanner includes chess dot com while keeping grok dot com default first`() {
        assertEquals("grok.com", MasqueSniScanner.DEFAULT_SNI)
        assertEquals("grok.com", MasqueSniScanner.defaultSniCandidates.first())
        assertTrue(MasqueSniScanner.defaultSniCandidates.contains("chess.com"))
        assertTrue(MasqueSniScanner.quickSniSuggestions.contains("chess.com"))
    }

    @Test
    fun `injectTunnelCodeGs replaces only declaration line and keeps line 25 guard intact`() {
        val template = """
            var WORKER_URL = "https://mhr-tunnel-worker.YOUR-SUBDOMAIN.workers.dev/";
            var GATE_KEY   = "PASTE_16_CHAR_GATE_KEY_HERE";
            function doPost(e) {
                if (!GATE_KEY || GATE_KEY === "PASTE_16_CHAR_GATE_KEY_HERE" || !WORKER_URL || WORKER_URL.indexOf("YOUR-SUBDOMAIN") !== -1) {
                    return "bridge not configured";
                }
            }
        """.trimIndent()

        val injected = MhrConfigBuilder.injectTunnelCodeGs(
            rawScript = template,
            gateKey = "0123456789abcdef",
            workerUrl = "/https://my-worker.example.workers.dev",
        )

        assertTrue(injected.contains("""var GATE_KEY   = "0123456789abcdef";"""))
        assertTrue(
            "Guard check on line 25 must NOT be replaced with the actual GATE_KEY",
            injected.contains("""GATE_KEY === "PASTE_16_CHAR_GATE_KEY_HERE""""),
        )
        assertTrue(injected.contains("""var WORKER_URL = "https://my-worker.example.workers.dev/";"""))
    }

    @Test
    fun `buildTunnelArgs prioritizes Apps Script relays over direct-worker when scripts exist`() {
        val withScripts = MhrSettings(
            mode = MhrMode.TUNNEL,
            scriptIds = listOf("AKfycbx1234567890abcdef"),
            tunnelAppKey = "super-secret-app-key",
            tunnelDirectWorker = "https://my-worker.example.workers.dev",
        )
        val argsWithScripts = MhrConfigBuilder.buildTunnelArgs(withScripts, "127.0.0.1", 8086)
        assertTrue(argsWithScripts.contains("-scripts"))
        assertFalse(
            "-direct-worker must not override configured Google Apps Script relays",
            argsWithScripts.contains("-direct-worker"),
        )

        val directOnly = withScripts.copy(scriptIds = emptyList())
        val argsDirectOnly = MhrConfigBuilder.buildTunnelArgs(directOnly, "127.0.0.1", 8086)
        assertFalse(argsDirectOnly.contains("-scripts"))
        assertTrue(argsDirectOnly.contains("-direct-worker"))
    }

    @Test
    fun `buildWorkerDeployBat auto-copies worker URL to clipboard and saves WORKER_URL txt`() {
        val bat = MhrConfigBuilder.buildWorkerDeployBat()
        assertTrue(bat.contains("Set-Clipboard"))
        assertTrue(bat.contains("WORKER_URL.txt"))
        assertTrue(bat.contains("workers\\.dev"))
    }

    @Test
    fun `parseTargetHostPort parses IPv4, IPv4 port, IPv6 bracketed port, and domain cleanly`() {
        assertEquals("162.159.198.2" to 443, JvmCdnScanner.parseTargetHostPort("162.159.198.2"))
        assertEquals("162.159.198.2" to 8443, JvmCdnScanner.parseTargetHostPort("162.159.198.2:8443"))
        assertEquals("2606:4700:103::1" to 500, JvmCdnScanner.parseTargetHostPort("[2606:4700:103::1]:500"))
        assertEquals("chess.com" to 443, JvmCdnScanner.parseTargetHostPort("https://chess.com/path"))
        assertEquals(null, JvmCdnScanner.parseTargetHostPort("   "))
    }

    @Test
    fun `probeRealEndpoint never fakes healthy on invalid or unreachable target`() = runBlocking {
        val invalid = JvmCdnScanner.probeRealEndpoint("   ", sni = "chess.com", sampleCount = 2, timeoutMs = 400)
        assertFalse(invalid.isGenuinelyHealthy)
        assertEquals(100, invalid.tcpLossPct)

        // 198.51.100.1 is TEST-NET-2 (RFC 5737) — unreachable, must report unhealthy honestly
        val unreachable = JvmCdnScanner.probeRealEndpoint("198.51.100.1:443", sni = "chess.com", sampleCount = 2, timeoutMs = 400)
        assertFalse(unreachable.isGenuinelyHealthy)
        assertEquals(null, unreachable.tlsMs)
        assertEquals(null, unreachable.quicUdpMs)
    }

    @Test
    fun `aether saved masque profile toggles psiphon chain and country while preserving all saved settings`() {
        val originalAether = ir.pnifox.core.model.AetherSettings(
            protocol = ir.pnifox.core.model.AetherProtocol.MASQUE,
            masqueTransport = ir.pnifox.core.model.MasqueTransport.HTTP2,
            endpointIp = "162.159.198.2",
            endpointPort = 443,
            sni = "chess.com",
            fragmentEnabled = true,
            fragmentSizeBytes = "16-32",
            fragmentDelayMs = "4-8",
            psiphonEnabled = false,
            psiphonExitCountry = "AUTO",
        )
        val rawUri = ir.pnifox.core.network.ShareLinkParser.encodeAetherShareUri(
            aether = originalAether,
            app = ir.pnifox.core.model.AppSettings(activePreset = ir.pnifox.core.model.OneTapPreset.WARP_FAST_MASQUE_H2),
            name = "My Fast MASQUE",
        )
        val savedProfile = ir.pnifox.core.network.ShareLinkParser.parseBatch(rawUri).single()
        assertEquals("My Fast MASQUE", savedProfile.name)

        // 1. Enable Psiphon chain with Germany (DE)
        val chainedDe = ir.pnifox.core.network.ShareLinkParser.withUpdatedAetherPsiphonChain(
            profile = savedProfile,
            psiphonEnabled = true,
            exitCountry = "DE",
        )!!
        assertEquals(savedProfile.id, chainedDe.id)
        assertEquals("My Fast MASQUE", chainedDe.name)
        assertEquals("DE", chainedDe.pathOrServiceName)
        val decodedDe = ir.pnifox.core.network.ShareLinkParser.decodeAetherSharePayload(chainedDe.rawUri)!!
        assertTrue(decodedDe.psiphonEnabled)
        assertEquals(ir.pnifox.core.model.PsiphonChainMode.WARP_TO_PSIPHON, decodedDe.psiphonMode)
        assertEquals("DE", decodedDe.psiphonExitCountry)
        assertEquals("162.159.198.2", decodedDe.endpointIp)
        assertEquals(443, decodedDe.endpointPort)
        assertEquals("chess.com", decodedDe.sni)
        assertTrue(decodedDe.fragmentEnabled)
        assertEquals(ir.pnifox.core.model.MasqueTransport.HTTP2, decodedDe.masqueTransport)

        // 2. Disable Psiphon chain again -> back to direct MASQUE with same IP/SNI/Fragment
        val directAgain = ir.pnifox.core.network.ShareLinkParser.withUpdatedAetherPsiphonChain(
            profile = chainedDe,
            psiphonEnabled = false,
            exitCountry = "DE",
        )!!
        val decodedDirect = ir.pnifox.core.network.ShareLinkParser.decodeAetherSharePayload(directAgain.rawUri)!!
        assertFalse(decodedDirect.psiphonEnabled)
        assertEquals("162.159.198.2", decodedDirect.endpointIp)
        assertEquals("chess.com", decodedDirect.sni)
        assertTrue(decodedDirect.fragmentEnabled)
        assertEquals(ir.pnifox.core.model.OneTapPreset.WARP_FAST_MASQUE_H2, decodedDirect.activePreset)
    }
}
