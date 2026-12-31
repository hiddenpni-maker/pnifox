package ir.pnifox.core.vpn

import java.net.ServerSocket
import kotlin.concurrent.thread

import ir.pnifox.core.model.DnsEducationCatalog
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.network.VersionComparator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DnsProScannerAndCacheTest {

    @Test
    fun `expandIpInputs supports single ips cidr subnets and dash ranges`() {
        val slash29 = DnsE2EScanner.expandIpInputs("178.22.122.96/29")
        assertEquals(
            listOf(
                "178.22.122.97",
                "178.22.122.98",
                "178.22.122.99",
                "178.22.122.100",
                "178.22.122.101",
                "178.22.122.102",
            ),
            slash29,
        )

        val dash = DnsE2EScanner.expandIpInputs("10.202.10.9-12, 1.1.1.1")
        assertEquals(
            listOf("10.202.10.9", "10.202.10.10", "10.202.10.11", "10.202.10.12", "1.1.1.1"),
            dash,
        )

        val invalid = DnsE2EScanner.expandIpInputs("not-an-ip, 999.999.1.1/24, 1.2.3.4/8")
        assertTrue(invalid.isEmpty())
    }

    @Test
    fun `dns education catalog covers all engines protocols and inner modes in both languages`() {
        DnsEngineType.entries.forEach { e ->
            val g = DnsEducationCatalog.guideForEngine(e)
            assertTrue(g.bestForFa.isNotBlank() && g.notForFa.isNotBlank() && g.prosFa.isNotBlank() && g.consFa.isNotBlank())
        }
        DnsTunnelMode.entries.forEach { m ->
            val g = DnsEducationCatalog.guideForProtocol(m)
            assertTrue(g.bestForEn.isNotBlank() && g.notForEn.isNotBlank() && g.prosEn.isNotBlank() && g.consEn.isNotBlank())
        }
        DnsInnerProtocol.entries.forEach { p ->
            val g = DnsEducationCatalog.guideForInnerProtocol(p)
            assertTrue(g.bestForFa.isNotBlank() && g.consFa.isNotBlank())
        }
    }

    @Test
    fun `isStaleCachedInstaller cleans installed and older apks while preserving newer downloads`() {
        assertTrue(VersionComparator.isStaleCachedInstaller("pnifox-2.9.0.apk", "2.9.0"))
        assertTrue(VersionComparator.isStaleCachedInstaller("pnifox-2.8.8.apk", "2.9.0"))
        assertTrue(VersionComparator.isStaleCachedInstaller("pnifox-update-2.8.9.deb.part", "2.9.0"))
        assertFalse(VersionComparator.isStaleCachedInstaller("pnifox-2.9.1.apk", "2.9.0"))
        assertFalse(VersionComparator.isStaleCachedInstaller("pnifox-2.9.1.apk.part", "2.9.0"))
        assertFalse(VersionComparator.isStaleCachedInstaller("readme.txt", "2.9.0"))
    }

    @Test
    fun `opera bootstrap dns list uses ip literals only to avoid android localhost resolver failures`() {
        val entries = DnsWireCodec.OPERA_BOOTSTRAP_DNS_IP_ONLY.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        assertTrue(entries.size >= 5)
        val ipv4HostRegex = Regex("""^\d{1,3}\.\d{1,3}\.\d{1,3}\.\d{1,3}$""")
        entries.forEach { entry ->
            val hostPart = entry.substringAfter("://").substringBefore("/").substringBefore(":")
            assertTrue("Expected IP literal host in $entry, got $hostPart", ipv4HostRegex.matches(hostPart))
        }
    }

    @Test
    fun `probeTcpDnsViaSocks resolves clean ipv4 over loopback socks5 server`() {
        ServerSocket(0).use { server ->
            val port = server.localPort
            val worker = thread(start = true) {
                server.accept().use { client ->
                    val inp = client.getInputStream()
                    val out = client.getOutputStream()
                    // Read SOCKS5 greeting
                    val g = ByteArray(3)
                    inp.read(g)
                    out.write(byteArrayOf(0x05, 0x00))
                    // Read SOCKS5 IPv4 CONNECT (10 bytes)
                    val req = ByteArray(10)
                    var read = 0
                    while (read < 10) read += inp.read(req, read, 10 - read)
                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 53))
                    // Read 2-byte DNS length + query
                    val lenHi = inp.read()
                    val lenLo = inp.read()
                    val qLen = (lenHi shl 8) or lenLo
                    val q = ByteArray(qLen)
                    var qr = 0
                    while (qr < qLen) qr += inp.read(q, qr, qLen - qr)
                    // Build DNS A response (77.111.247.18) echoing TX ID + question
                    val resp = ByteArray(qLen + 16)
                    System.arraycopy(q, 0, resp, 0, qLen)
                    resp[2] = 0x81.toByte() // QR=1, RD=1
                    resp[3] = 0x80.toByte() // RA=1, NOERROR
                    resp[6] = 0x00
                    resp[7] = 0x01 // ANCOUNT=1
                    val off = qLen
                    resp[off] = 0xC0.toByte()
                    resp[off + 1] = 0x0C // pointer to question name
                    resp[off + 2] = 0x00; resp[off + 3] = 0x01 // TYPE A
                    resp[off + 4] = 0x00; resp[off + 5] = 0x01 // CLASS IN
                    resp[off + 6] = 0x00; resp[off + 7] = 0x00; resp[off + 8] = 0x00; resp[off + 9] = 0x3C // TTL 60
                    resp[off + 10] = 0x00; resp[off + 11] = 0x04 // RDLENGTH 4
                    resp[off + 12] = 77; resp[off + 13] = 111; resp[off + 14] = 247.toByte(); resp[off + 15] = 18
                    out.write(byteArrayOf(((resp.size ushr 8) and 0xFF).toByte(), (resp.size and 0xFF).toByte()))
                    out.write(resp)
                    out.flush()
                }
            }
            val outcome = DnsWireCodec.probeTcpDnsViaSocks(
                resolverIp = "1.1.1.1",
                domain = DnsWireCodec.OPERA_API_DOMAIN,
                socksProxyPort = port,
                timeoutMs = 2500,
            )
            worker.join(2500)
            assertTrue("Expected clean resolved outcome, got error=${outcome.errorMessage}", outcome.isCleanResolved)
            assertEquals("77.111.247.18", outcome.firstIpv4)
        }
    }
}
