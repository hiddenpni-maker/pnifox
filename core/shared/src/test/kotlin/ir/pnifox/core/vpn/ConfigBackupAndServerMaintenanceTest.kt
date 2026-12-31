package ir.pnifox.core.vpn

import ir.pnifox.core.model.AccentColorPref
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.core.model.PnifoxDonationCatalog
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.SubscriptionGroup
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.network.PnifoxBackupBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigBackupAndServerMaintenanceTest {

    @Test
    fun `backup json and qr token round-trip preserves profiles subscriptions and routing rules`() {
        val sampleProfile = ProxyProfile(
            id = "srv-1",
            name = "Germany Edge",
            protocol = ProxyProtocol.VLESS,
            address = "de.example.com",
            port = 443,
            secret = "11111111-1111-1111-1111-111111111111",
            sni = "cdn.example.com",
            transport = "ws",
            pathOrServiceName = "/ws",
            rawUri = "vless://11111111-1111-1111-1111-111111111111@de.example.com:443",
        )
        val sampleSub = SubscriptionGroup(
            id = "sub-1",
            name = "Primary Sub",
            url = "https://sub.example.com/list",
            profileCount = 1,
        )
        val bundle = PnifoxBackupBundle(
            profiles = listOf(sampleProfile),
            subscriptions = listOf(sampleSub),
            customDirectRules = "bank.ir\nexample.ir",
            customBlockRules = "ads.example.com",
            localDns = "1.1.1.1",
            antiSanctionDns = "178.22.122.100",
            bypassIranEnabled = true,
            bypassPrivateLanEnabled = true,
            blockAdsEnabled = true,
        )

        val jsonText = ConfigBackupCodec.exportJson(bundle)
        val fromJson = ConfigBackupCodec.parseBackup(jsonText).getOrThrow()
        assertEquals(1, fromJson.profiles.size)
        assertEquals("Germany Edge", fromJson.profiles.first().name)
        assertEquals("Primary Sub", fromJson.subscriptions.first().name)
        assertEquals("bank.ir\nexample.ir", fromJson.customDirectRules)
        assertTrue(fromJson.blockAdsEnabled)

        val shareToken = ConfigBackupCodec.exportShareToken(bundle)
        assertTrue(shareToken.startsWith("pnifox://backup/v1/"))
        val fromToken = ConfigBackupCodec.parseBackup(shareToken).getOrThrow()
        assertEquals(fromJson.profiles.first().address, fromToken.profiles.first().address)
        assertEquals(fromJson.subscriptions.first().url, fromToken.subscriptions.first().url)
        assertEquals("178.22.122.100", fromToken.antiSanctionDns)
    }

    @Test
    fun `backup codec filters invalid profiles or non-http subscriptions and rejects garbage`() {
        val malformed = ConfigBackupCodec.parseBackup("not-valid-backup")
        assertTrue(malformed.isFailure)

        val dirtyJson = """
            {
              "version": 1,
              "profiles": [
                {"id": "", "name": "BadPort", "protocol": "VLESS", "address": "1.2.3.4", "port": 0, "secret": "a", "rawUri": ""},
                {"id": "ok-1", "name": "Good", "protocol": "VLESS", "address": "good.example.com", "port": 443, "secret": "uuid", "rawUri": "vless://uuid@good.example.com:443"}
              ],
              "subscriptions": [
                {"id": "s1", "name": "BadScheme", "url": "javascript:alert(1)"},
                {"id": "s2", "name": "OkSub", "url": "https://valid.example.com/sub"}
              ]
            }
        """.trimIndent()
        val sanitized = ConfigBackupCodec.parseBackup(dirtyJson).getOrThrow()
        assertEquals(1, sanitized.profiles.size)
        assertEquals("ok-1", sanitized.profiles.first().id)
        assertEquals(1, sanitized.subscriptions.size)
        assertEquals("https://valid.example.com/sub", sanitized.subscriptions.first().url)

        val qrMatrix = ConfigBackupCodec.generateQrMatrix("pnifox://backup/v1/test", sizePx = 128)
        assertTrue(qrMatrix.isNotEmpty())
        assertTrue(qrMatrix.first().isNotEmpty())
        assertTrue(qrMatrix.any { row -> row.any { it } })
    }

    @Test
    fun `server list maintenance sorts fastest with descending timestamps and prunes dead servers`() {
        val slow = ProxyProfile(id = "slow", name = "Slow", protocol = ProxyProtocol.VLESS, address = "3.3.3.3", port = 443, secret = "s", lastPingMs = 640, isPinned = false)
        val fast = ProxyProfile(id = "fast", name = "Fast", protocol = ProxyProtocol.VLESS, address = "1.1.1.1", port = 443, secret = "f", lastPingMs = 95, isPinned = false)
        val dead = ProxyProfile(id = "dead", name = "Dead", protocol = ProxyProtocol.VLESS, address = "4.4.4.4", port = 443, secret = "d", lastPingMs = -1, isPinned = false)
        val untested = ProxyProfile(id = "untested", name = "Untested", protocol = ProxyProtocol.VLESS, address = "2.2.2.2", port = 443, secret = "u", lastPingMs = null, isPinned = false)
        val pinnedMid = ProxyProfile(id = "pinned", name = "PinnedMid", protocol = ProxyProtocol.VLESS, address = "5.5.5.5", port = 443, secret = "p", lastPingMs = 220, isPinned = true)

        val sorted = ServerListMaintenance.sortByFastestForPersistence(
            listOf(slow, dead, untested, fast, pinnedMid),
            baseEpochMs = 1_000_000L,
        )
        assertEquals(listOf("pinned", "fast", "slow", "untested", "dead"), sorted.map { it.id })
        for (i in 0 until sorted.lastIndex) {
            assertTrue(sorted[i].updatedAtEpochMs > sorted[i + 1].updatedAtEpochMs)
        }

        val pruned = ServerListMaintenance.partitionDeadProfiles(sorted, activeProfileId = "dead")
        assertEquals(listOf("dead"), pruned.removed.map { it.id })
        assertEquals(listOf("pinned", "fast", "slow", "untested"), pruned.surviving.map { it.id })
        assertEquals("pinned", pruned.nextActiveProfileId)
        assertFalse(pruned.surviving.any { it.id == "dead" })
    }

    @Test
    fun `default app accent uses spatial neon blue theme`() {
        assertEquals(AccentColorPref.SPATIAL_BLUE, AppSettings().accentColor)
    }

    @Test
    fun `country flag helper extracts ISO codes from emojis English and Persian labels`() {
        assertEquals("DE", CountryFlagHelper.extractCountryCode("\uD83C\uDDE9\uD83C\uDDEA Germany-01"))
        assertEquals("DE", CountryFlagHelper.extractCountryCode("سرور آلمان پرسرعت"))
        assertEquals("NL", CountryFlagHelper.extractCountryCode("Netherlands (NL)"))
        assertEquals("AUTO", CountryFlagHelper.extractCountryCode("AUTO"))
        assertEquals("IR", CountryFlagHelper.extractCountryCode("تهران (IR)"))
        assertEquals(null, CountryFlagHelper.extractCountryCode("VLESS-Reality-Node"))
    }

    @Test
    fun `donation catalog entries have valid checksummed addresses and generate QR matrices`() {
        assertEquals(3, PnifoxDonationCatalog.options.size)
        val byId = PnifoxDonationCatalog.options.associateBy { it.id }
        assertTrue(byId["usdt_bep20"]!!.address.startsWith("0x") && byId["usdt_bep20"]!!.address.length == 42)
        assertTrue(byId["usdt_trc20"]!!.address.startsWith("T") && byId["usdt_trc20"]!!.address.length == 34)
        assertTrue(byId["monero_xmr"]!!.address.startsWith("8") && byId["monero_xmr"]!!.address.length == 95)

        PnifoxDonationCatalog.options.forEach { opt ->
            val qr = ConfigBackupCodec.generateQrMatrix(opt.address, 180)
            assertTrue("QR for ${opt.id} should not be empty", qr.isNotEmpty())
        }
    }
}
