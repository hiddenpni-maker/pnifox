package ir.pnifox.core.vpn

import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.GlobalDnsCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlobalDnsAndMhrWizardTest {

    @Test
    fun `effectiveDnsFor respects per-engine override and falls back to global DNS`() {
        val app = AppSettings(
            localDns = "https://dns.adguard-dns.com/dns-query",
            perEngineDnsOverrides = mapOf(
                ActiveSectionEngine.PROTON.name to "https://1.1.1.1/dns-query",
            ),
        )
        assertEquals("https://1.1.1.1/dns-query", app.effectiveDnsFor(ActiveSectionEngine.PROTON))
        assertEquals("https://dns.adguard-dns.com/dns-query", app.effectiveDnsFor(ActiveSectionEngine.FIREFOX_VPN))
        assertEquals("94.140.14.14", app.effectiveDnsIpFor(ActiveSectionEngine.AETHER))
        assertEquals("1.1.1.1", app.effectiveDnsIpFor(ActiveSectionEngine.PROTON))
        assertEquals("178.22.122.100", GlobalDnsCatalog.toPlainIp("178.22.122.100"))
    }

    @Test
    fun `MhrConfigBuilder generates strong unique random AUTH_KEY and sanitizes script injection`() {
        val k1 = MhrConfigBuilder.generateRandomAuthKey()
        val k2 = MhrConfigBuilder.generateRandomAuthKey()
        assertTrue(k1.startsWith("pnx_"))
        assertEquals(28, k1.length)
        assertNotEquals(k1, k2)

        val sampleScript = """
            // Header
            const AUTH_KEY = "CHANGE_ME_TO_A_STRONG_SECRET";
            const OTHER = "ok";
        """.trimIndent()
        val injected = MhrConfigBuilder.injectAuthKeyIntoScript(sampleScript, k1)
        assertTrue(injected.contains("const AUTH_KEY = \"$k1\";"))
        assertTrue(injected.contains("const OTHER = \"ok\";"))

        // Verify newline/quote sanitization prevents JS injection
        val sanitized = MhrConfigBuilder.injectAuthKeyIntoScript(sampleScript, "abc\"\nconsole.log(1)")
        assertFalse(sanitized.contains("console.log(1)\n"))
        assertTrue(sanitized.contains("const AUTH_KEY = \"abcconsole.log(1)\";"))
    }
}