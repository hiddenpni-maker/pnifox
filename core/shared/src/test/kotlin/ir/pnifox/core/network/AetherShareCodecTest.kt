package ir.pnifox.core.network

import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.PsiphonChainMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AetherShareCodecTest {

    @Test
    fun `default AetherSettings encodes non-empty share URI and round-trips through parseBatch`() {
        val uri = ShareLinkParser.encodeAetherShareUri(AetherSettings(), AppSettings())
        assertTrue("Expected aether:// prefix, got: $uri", uri.startsWith("aether://"))
        val payloadPart = uri.substringAfter("aether://").substringBefore('#')
        assertTrue("Expected non-empty base64 payload, got: $uri", payloadPart.length > 20)
        assertTrue("Expected #tag suffix, got: $uri", uri.contains("#"))

        val parsed = ShareLinkParser.parseBatch(uri)
        assertEquals(1, parsed.size)
        val profile = parsed.first()
        assertEquals(ProxyProtocol.AETHER, profile.protocol)
        assertTrue(profile.rawUri.startsWith("aether://"))
        assertTrue(profile.secret.startsWith("aether-"))
        assertFalse(profile.id.isBlank())

        val reExported = ConfigShareExporter.exportUri(profile)
        assertTrue(reExported.startsWith("aether://$payloadPart#"))
    }

    @Test
    fun `custom AetherSettings preserves transport country endpoint fragment without leaking private keys`() {
        val customAether = AetherSettings(
            protocol = AetherProtocol.MASQUE,
            masqueTransport = MasqueTransport.HTTP2,
            endpointIp = "162.159.192.10",
            endpointPort = 443,
            sni = "engage.cloudflareclient.com",
            fragmentEnabled = true,
            fragmentSizeBytes = "10-20",
            fragmentDelayMs = "5-15",
            psiphonEnabled = true,
            psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
            psiphonExitCountry = "US",
        )
        val customApp = AppSettings(activePreset = OneTapPreset.WARP_TO_PSIPHON)

        val uri = ShareLinkParser.encodeAetherShareUri(customAether, customApp, "My US Aether")
        assertTrue(uri.endsWith("#My%20US%20Aether"))

        val parsed = ShareLinkParser.parseBatch(uri)
        assertEquals(1, parsed.size)
        val profile = parsed.first()
        assertEquals("My US Aether", profile.name)
        assertEquals("162.159.192.10", profile.address)
        assertEquals(443, profile.port)
        assertEquals("US", profile.pathOrServiceName)
        assertTrue(profile.fragmentEnabled)

        val decoded = ShareLinkParser.decodeAetherSharePayload(profile.rawUri)
        assertNotNull(decoded)
        val (appliedAether, appliedApp) = decoded!!.applyTo(AetherSettings(), AppSettings())
        assertEquals("162.159.192.10", appliedAether.endpointIp)
        assertEquals("US", appliedAether.psiphonExitCountry)
        assertEquals(OneTapPreset.WARP_TO_PSIPHON, appliedApp.activePreset)
        assertFalse(appliedAether.scanForEndpoint) // pinned endpoint disables blind scan
    }

    @Test
    fun `rejects empty or malformed aether URIs safely`() {
        assertNull(ShareLinkParser.decodeAetherSharePayload("aether://#"))
        assertNull(ShareLinkParser.decodeAetherSharePayload("aether://not_valid_base64!!!#bad"))
        assertTrue(ShareLinkParser.parseBatch("aether://#").isEmpty())
    }

    @Test
    fun `compact v2 aether URI is dramatically shorter and filters non-pure-WARP configs for Hop-1`() {
        val pureWarp = AetherSettings(
            protocol = AetherProtocol.MASQUE,
            masqueTransport = MasqueTransport.HTTP2,
            endpointIp = "162.159.198.2",
            endpointPort = 443,
            sni = "speed.cloudflare.com",
            fragmentEnabled = true,
            fragmentSizeBytes = "12-24",
            fragmentDelayMs = "6-10",
            psiphonEnabled = false,
            torEnabled = false,
        )
        val uri = ShareLinkParser.encodeAetherShareUri(
            pureWarp,
            AppSettings(activePreset = OneTapPreset.WARP_FAST_MASQUE_H2),
            "Irancell WARP",
        )
        assertTrue("Expected compact aether:// URI (< 220 chars), got ${uri.length}: $uri", uri.length < 220)

        val pureProfile = ShareLinkParser.parseBatch(uri).single()
        val psiphonUri = ShareLinkParser.encodeAetherShareUri(
            pureWarp.copy(psiphonEnabled = true, psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON),
            AppSettings(activePreset = OneTapPreset.WARP_TO_PSIPHON),
            "WARP+Psiphon",
        )
        val psiphonProfile = ShareLinkParser.parseBatch(psiphonUri).single()
        val torUri = ShareLinkParser.encodeAetherShareUri(
            pureWarp.copy(torEnabled = true),
            AppSettings(activePreset = OneTapPreset.WARP_TO_TOR),
            "WARP+Tor",
        )
        val torProfile = ShareLinkParser.parseBatch(torUri).single()

        val eligible = ir.pnifox.core.vpn.ChainBridgeArgBuilder.filterEligibleWarpProfiles(
            listOf(pureProfile, psiphonProfile, torProfile),
        )
        assertEquals(1, eligible.size)
        assertEquals("Irancell WARP", eligible.first().first.name)

        val applied = ir.pnifox.core.vpn.ChainBridgeArgBuilder.applySavedAetherToWarpBridge(
            eligible.first().first,
            eligible.first().second,
            ir.pnifox.core.model.ChainBridgeSettings(),
        )
        assertTrue(applied.warpManualMode)
        assertEquals("h2", applied.warpMasqueTransport)
        assertEquals("162.159.198.2:443", applied.warpEndpoint)
        assertEquals("speed.cloudflare.com", applied.warpSni)
        assertEquals(12, applied.warpFragMin)
        assertEquals(24, applied.warpFragMax)
        assertEquals(6, applied.warpFragDelayMs)
        assertFalse(applied.warpPsiphonFallback)
        assertFalse(applied.warpAutopilot)
        assertEquals("Irancell WARP", applied.warpSavedProfileName)
    }
}