package ir.pnifox.core.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IranInternetRadarEngineTest {

    @Test
    fun `parseIodaNumericSeries extracts numeric points and ignores nulls or nested objects`() {
        val sampleJson = """
            {
              "type": "signals",
              "data": [[
                {
                  "datasource": "merit-nt",
                  "values": [null, 42.5, {"bad": 1}, 46.8, 51.0]
                },
                {
                  "datasource": "bgp",
                  "values": [41388, 41394]
                }
              ]]
            }
        """.trimIndent()
        val merit = IranInternetRadarEngine.parseIodaNumericSeries(sampleJson, "merit-nt")
        assertEquals(listOf(42.5, 46.8, 51.0), merit)

        val bgp = IranInternetRadarEngine.parseIodaNumericSeries(sampleJson, "bgp")
        assertEquals(listOf(41388.0, 41394.0), bgp)

        assertTrue(IranInternetRadarEngine.parseIodaNumericSeries("not-json", "bgp").isEmpty())
    }

    @Test
    fun `parseOoniAggregation parses real counts and skips unknown or zero-count tests`() {
        val sampleJson = """
            {
              "v": 0,
              "result": [
                {"test_name": "telegram", "ok_count": 0, "anomaly_count": 183, "confirmed_count": 0, "failure_count": 2, "measurement_count": 185},
                {"test_name": "web_connectivity", "ok_count": 800, "anomaly_count": 100, "confirmed_count": 100, "failure_count": 0, "measurement_count": 1000},
                {"test_name": "unknown_test", "ok_count": 5, "anomaly_count": 0, "confirmed_count": 0, "failure_count": 0, "measurement_count": 5}
              ]
            }
        """.trimIndent()
        val list = IranInternetRadarEngine.parseOoniAggregation(sampleJson)
        assertEquals(2, list.size)
        assertEquals("web_connectivity", list[0].testName)
        assertEquals(20, list[0].disruptedPercent)
        assertEquals("telegram", list[1].testName)
        assertEquals(98, list[1].disruptedPercent)
    }

    @Test
    fun `isPoisonedIranDnsIp flags Iranian sinkhole IPs and allows real public IPs`() {
        assertTrue(IranInternetRadarEngine.isPoisonedIranDnsIp("10.10.34.35"))
        assertTrue(IranInternetRadarEngine.isPoisonedIranDnsIp("10.10.35.12"))
        assertTrue(IranInternetRadarEngine.isPoisonedIranDnsIp("10.10.36.4"))
        assertTrue(IranInternetRadarEngine.isPoisonedIranDnsIp("0.0.0.0"))
        assertFalse(IranInternetRadarEngine.isPoisonedIranDnsIp("1.1.1.1"))
        assertFalse(IranInternetRadarEngine.isPoisonedIranDnsIp("142.250.185.78"))
        assertNull(IranInternetRadarEngine.parseIodaAlertCount("bad-json"))
    }

    @Test
    fun `classifyOverallStatus detects National Internet when domestic works and international is blocked`() {
        val dom = listOf(
            LocalSiteProbeResult("دیجی‌کالا", "Digikala", "digikala.com", true, ProbeVerdict.OK, "1.2.3.4", 24),
        )
        val intl = listOf(
            LocalSiteProbeResult("گوگل", "Google", "google.com", false, ProbeVerdict.BLOCKED_OR_TIMEOUT),
            LocalSiteProbeResult("گیت‌هاب", "GitHub", "github.com", false, ProbeVerdict.DNS_POISONED, "10.10.34.35"),
        )
        val (status, recFa, _) = IranInternetRadarEngine.classifyOverallStatus(
            domesticProbes = dom,
            internationalProbes = intl,
            meritNtPercent = 18.0,
            dnsPoisoned = true,
            udpReachable = false,
            dohReachable = false,
        )
        assertEquals(RadarOverallStatus.NATIONAL_INTERNET, status)
        assertTrue(recFa.contains("DNSTT"))
    }
}
