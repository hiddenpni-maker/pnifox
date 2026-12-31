package ir.pnifox.core.vpn

import com.sun.net.httpserver.HttpServer
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class RealSpeedTestEngineTest {

    @Test
    fun `parses Cloudflare meta json accurately`() {
        val sample = """
            {
              "clientIp": "198.51.100.42",
              "country": "de",
              "city": "Frankfurt am Main",
              "asn": 24940,
              "asOrganization": "Hetzner Online GmbH",
              "colo": "fra",
              "httpProtocol": "h2"
            }
        """.trimIndent()

        val parsed = RealSpeedTestEngine.parseCloudflareMetaJson(sample)
        assertNotNull(parsed)
        assertEquals("198.51.100.42", parsed!!.ip)
        assertEquals("DE", parsed.loc)
        assertEquals("Frankfurt am Main", parsed.city)
        assertEquals("FRA", parsed.colo)
        assertEquals("AS24940 Hetzner Online GmbH", parsed.isp)
        assertEquals("h2", parsed.protocol)

        assertNull(RealSpeedTestEngine.parseCloudflareMetaJson("<html>not json</html>"))
        assertNull(RealSpeedTestEngine.parseCloudflareMetaJson("{}"))
    }

    @Test
    fun `parses Cloudflare cdn-cgi trace accurately`() {
        val trace = """
            fl=523f11
            h=speed.cloudflare.com
            ip=203.0.113.7
            ts=1733000000.123
            loc=NL
            tls=TLSv1.3
            http=http/2
            colo=AMS
        """.trimIndent()

        val parsed = RealSpeedTestEngine.parseCloudflareTraceText(trace)
        assertNotNull(parsed)
        assertEquals("203.0.113.7", parsed!!.ip)
        assertEquals("NL", parsed.loc)
        assertEquals("AMS", parsed.colo)
        assertEquals("http/2 / TLSv1.3", parsed.protocol)
    }

    @Test
    fun `math helpers compute jitter trimmed mean percentile bufferbloat and quality honestly`() {
        assertEquals(0, RealSpeedTestEngine.computeJitterMs(listOf(40)))
        assertEquals(6, RealSpeedTestEngine.computeJitterMs(listOf(40, 48, 42, 46))) // (8+6+4)/3 = 6

        val samples = listOf(1.0, 2.0, 10.0, 12.0, 14.0, 16.0, 18.0, 20.0, 22.0, 99.0)
        val trimmed = RealSpeedTestEngine.trimmedMean(samples)!!
        assertEquals(16.0, trimmed, 0.001)
        assertEquals(22.0, RealSpeedTestEngine.percentileDouble(samples.sorted(), 0.90)!!, 0.001)
        assertEquals(25, RealSpeedTestEngine.percentileInt(listOf(10, 20, 25, 30, 80), 0.50))

        assertNull(RealSpeedTestEngine.computeBufferbloatGrade(null, 50, 60))
        assertNull(RealSpeedTestEngine.computeBufferbloatGrade(40, null, null))
        assertEquals(BufferbloatGrade.A_PLUS, RealSpeedTestEngine.computeBufferbloatGrade(40, 44, 42))
        assertEquals(BufferbloatGrade.A, RealSpeedTestEngine.computeBufferbloatGrade(40, 60, 65))
        assertEquals(BufferbloatGrade.C, RealSpeedTestEngine.computeBufferbloatGrade(40, 150, 95))
        assertEquals(BufferbloatGrade.F, RealSpeedTestEngine.computeBufferbloatGrade(30, 500, 120))

        val great = RealSpeedTestEngine.computeQualityVerdict(
            pingMs = 45,
            jitterMs = 8,
            lossPct = 0,
            dlMbps = 42.0,
            ulMbps = 18.0,
            dlLoadedPingMs = 60,
            ulLoadedPingMs = 62,
        )
        assertEquals(NetworkQualityTier.GREAT, great.streaming)
        assertEquals(NetworkQualityTier.GREAT, great.gaming)
        assertEquals(NetworkQualityTier.GREAT, great.videoCalls)

        val gamingOnly = RealSpeedTestEngine.computeQualityVerdict(
            pingMs = 150,
            jitterMs = 20,
            lossPct = 2,
            dlMbps = null,
            ulMbps = null,
            dlLoadedPingMs = null,
            ulLoadedPingMs = null,
        )
        assertNull(gamingOnly.streaming)
        assertNull(gamingOnly.videoCalls)
        assertEquals(NetworkQualityTier.FAIR, gamingOnly.gaming)
    }

    @Test
    fun `share report stays honest when upload is unsupported`() {
        val snap = SpeedTestSnapshot(
            server = SpeedTestServer.IRAN_DOMESTIC,
            mode = SpeedTestMode.MULTI,
            phase = SpeedTestPhase.DONE,
            pingMs = 18,
            pingMinMs = 18,
            pingMedianMs = 20,
            pingMaxMs = 25,
            probesSent = 10,
            probesSucceeded = 10,
            jitterMs = 2,
            packetLossPct = 0,
            downloadMbps = 85.4,
            downloadP90Mbps = 92.1,
            downloadPeakMbps = 96.0,
            downloadedBytes = 104_857_600L,
            uploadMbps = null,
            uploadSupported = false,
            uploadNote = "Domestic endpoint rejected HTTP POST",
            activeServerLabel = "ArvanCloud (Tehran)",
            routeMode = SpeedTestRouteMode.DIRECT_BYPASS_IRAN,
            completedAtEpochMs = 1733000000000L,
        )
        val report = snap.toShareReport(isFa = false)
        assertTrue(report.contains("ArvanCloud (Tehran)"))
        assertTrue(report.contains("85.40 Mbps"))
        assertTrue(report.contains("Upload:   N/A"))
        assertTrue(report.contains("DIRECT (IR BYPASS)"))
    }

    @Test
    fun `socks5 bridge forwards unresolved hostname remotely via ATYP 0x03 without OS DNS lookup`() {
        val httpPayload = "PNIFOX_SOCKS5_OK"
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 4)
        httpServer.createContext("/ping") { ex ->
            val bytes = httpPayload.toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        httpServer.start()
        val httpPort = httpServer.address.port

        val requestedSocksHost = AtomicReference("")
        val requestedSocksPort = AtomicReference(0)
        val socksServer = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val socksPort = socksServer.localPort

        val proxyThread = thread(isDaemon = true) {
            runCatching {
                socksServer.accept().use { clientSock ->
                    val ins = clientSock.getInputStream()
                    val out = clientSock.getOutputStream()
                    val greeting = ByteArray(3)
                    readFully(ins, greeting)
                    out.write(byteArrayOf(0x05, 0x00))
                    out.flush()

                    val hdr = ByteArray(4)
                    readFully(ins, hdr)
                    val atyp = hdr[3].toInt() and 0xFF
                    if (atyp == 0x03) {
                        val len = ins.read()
                        val hostBuf = ByteArray(len)
                        readFully(ins, hostBuf)
                        requestedSocksHost.set(String(hostBuf, Charsets.US_ASCII))
                    }
                    val portBytes = ByteArray(2)
                    readFully(ins, portBytes)
                    val targetPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)
                    requestedSocksPort.set(targetPort)

                    out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 127, 0, 0, 1, 0, 0))
                    out.flush()

                    Socket("127.0.0.1", httpPort).use { upstream ->
                        val t1 = thread(isDaemon = true) {
                            runCatching { ins.copyTo(upstream.getOutputStream()) }
                            runCatching { upstream.shutdownOutput() }
                        }
                        runCatching { upstream.getInputStream().copyTo(out) }
                        t1.join(1000)
                    }
                }
            }
        }

        try {
            val client = RealSpeedTestEngine.buildSpeedOkHttpClient(socksPort = socksPort)
            val req = Request.Builder()
                .url("http://poisoned.domain.invalid:$httpPort/ping")
                .header("Connection", "close")
                .build()
            client.newCall(req).execute().use { resp ->
                assertEquals(200, resp.code)
                assertEquals(httpPayload, resp.body?.string())
            }
            assertEquals("poisoned.domain.invalid", requestedSocksHost.get())
            assertEquals(httpPort, requestedSocksPort.get())
        } finally {
            runCatching { socksServer.close() }
            runCatching { httpServer.stop(0) }
            proxyThread.join(1000)
        }
    }

    private fun readFully(ins: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = ins.read(buf, off, buf.size - off)
            if (n < 0) error("EOF")
            off += n
        }
    }
}
