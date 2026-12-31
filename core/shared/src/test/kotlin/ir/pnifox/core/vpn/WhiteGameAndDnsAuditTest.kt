package ir.pnifox.core.vpn

import com.sun.net.httpserver.HttpServer
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.GamingSettings
import ir.pnifox.core.model.IranPresetsCatalog
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class WhiteGameAndDnsAuditTest {

    private fun buildDnsReply(
        query: ByteArray,
        rcode: Int = 0,
        answerIpv4: String? = null,
        nsAuthorityName: String? = null,
    ): ByteArray {
        val tx0 = query[0]
        val tx1 = query[1]
        // Walk end of QNAME
        var qEnd = 12
        while (qEnd < query.size && query[qEnd].toInt() != 0) {
            qEnd += (query[qEnd].toInt() and 0xFF) + 1
        }
        val questionSectionEnd = (qEnd + 5).coerceAtMost(query.size)
        val out = ByteArrayOutputStream(128)
        out.write(byteArrayOf(tx0, tx1))
        out.write(0x81) // QR=1, RD=1
        out.write(0x80 or (rcode and 0x0F)) // RA=1, RCODE
        out.write(byteArrayOf(0x00, 0x01)) // QDCOUNT = 1
        out.write(byteArrayOf(0x00, if (answerIpv4 != null) 0x01 else 0x00)) // ANCOUNT
        out.write(byteArrayOf(0x00, if (nsAuthorityName != null) 0x01 else 0x00)) // NSCOUNT
        out.write(byteArrayOf(0x00, 0x00)) // ARCOUNT
        out.write(query, 12, questionSectionEnd - 12)

        if (answerIpv4 != null) {
            out.write(byteArrayOf(0xC0.toByte(), 0x0C)) // Name pointer to QNAME
            out.write(byteArrayOf(0x00, 0x01)) // TYPE A
            out.write(byteArrayOf(0x00, 0x01)) // CLASS IN
            out.write(byteArrayOf(0x00, 0x00, 0x00, 0x3C)) // TTL 60s
            out.write(byteArrayOf(0x00, 0x04)) // RDLENGTH 4
            answerIpv4.split('.').forEach { out.write(it.toInt() and 0xFF) }
        }
        if (nsAuthorityName != null) {
            val rdata = ByteArrayOutputStream()
            nsAuthorityName.split('.').forEach { lbl ->
                val b = lbl.toByteArray(Charsets.US_ASCII)
                rdata.write(b.size)
                rdata.write(b)
            }
            rdata.write(0x00)
            val nsBytes = rdata.toByteArray()
            out.write(byteArrayOf(0xC0.toByte(), 0x0C))
            out.write(byteArrayOf(0x00, 0x02)) // TYPE NS
            out.write(byteArrayOf(0x00, 0x01)) // CLASS IN
            out.write(byteArrayOf(0x00, 0x00, 0x00, 0x3C))
            out.write((nsBytes.size ushr 8) and 0xFF)
            out.write(nsBytes.size and 0xFF)
            out.write(nsBytes)
        }
        return out.toByteArray()
    }

    private fun extractQType(query: ByteArray): Int {
        var idx = 12
        while (idx < query.size && query[idx].toInt() != 0) {
            idx += (query[idx].toInt() and 0xFF) + 1
        }
        idx += 1 // skip 0x00
        if (idx + 2 > query.size) return 1
        return ((query[idx].toInt() and 0xFF) shl 8) or (query[idx + 1].toInt() and 0xFF)
    }

    private fun startMockUdpDns(handler: (qType: Int, rawQuery: ByteArray) -> ByteArray): DatagramSocket {
        val sock = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        sock.soTimeout = 5000
        thread(isDaemon = true) {
            val buf = ByteArray(1024)
            while (!sock.isClosed) {
                try {
                    val rx = DatagramPacket(buf, buf.size)
                    sock.receive(rx)
                    val query = buf.copyOf(rx.length)
                    val reply = handler(extractQType(query), query)
                    sock.send(DatagramPacket(reply, reply.size, rx.address, rx.port))
                } catch (_: Throwable) {
                    break
                }
            }
        }
        return sock
    }

    @Test
    fun `dns e2e scanner rejects REFUSED SERVFAIL and empty NOERROR replies`() {
        val refusedSock = startMockUdpDns { _, q -> buildDnsReply(q, rcode = 5) }
        val emptyLeakSock = startMockUdpDns { _, q -> buildDnsReply(q, rcode = 0, answerIpv4 = null, nsAuthorityName = null) }
        val cleanLeakSock = startMockUdpDns { qType, q ->
            if (qType == DnsWireCodec.QTYPE_NS || qType == DnsWireCodec.QTYPE_TXT) {
                buildDnsReply(q, rcode = 0, nsAuthorityName = "ns1.cloudflare.com")
            } else {
                buildDnsReply(q, rcode = 0, answerIpv4 = "198.51.100.42")
            }
        }
        try {
            val refused = DnsE2EScanner.probeSingle(
                candidate = DnsResolverCandidate("Refused", "127.0.0.1:${refusedSock.localPort}", "Test"),
                blackoutLeakCheck = false,
            )
            assertFalse(refused.isReachable)
            assertFalse(refused.nsLeakVerified)
            assertNull(refused.resolvedSampleIp)
            assertTrue(refused.statusNoteEn.contains("REFUSED"))

            val emptyNoError = DnsE2EScanner.probeSingle(
                candidate = DnsResolverCandidate("Empty", "127.0.0.1:${emptyLeakSock.localPort}", "Test"),
                blackoutLeakCheck = true,
                tunnelNameserver = "t1.example.org",
            )
            assertFalse(emptyNoError.isReachable)
            assertFalse(emptyNoError.nsLeakVerified)

            val leakOpen = DnsE2EScanner.probeSingle(
                candidate = DnsResolverCandidate("Clean", "127.0.0.1:${cleanLeakSock.localPort}", "Test"),
                blackoutLeakCheck = true,
            )
            assertTrue(leakOpen.isReachable)
            assertFalse(leakOpen.isPoisoned)
            assertTrue(leakOpen.nsLeakVerified)
            assertEquals("198.51.100.42", leakOpen.resolvedSampleIp)
            assertEquals(DnsLeakStatus.EXTERNAL_LEAK_OPEN, leakOpen.leakStatus)
        } finally {
            refusedSock.close()
            emptyLeakSock.close()
            cleanLeakSock.close()
        }
    }

    @Test
    fun `whitegame doh probe strictly enforces http 2xx rcode 0 and sinkhole checks`() = runBlocking {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/http404") { ex ->
            val msg = "Not found".toByteArray()
            ex.sendResponseHeaders(404, msg.size.toLong())
            ex.responseBody.use { it.write(msg) }
        }
        server.createContext("/servfail") { ex ->
            val q = ex.requestBody.readBytes()
            val body = buildDnsReply(q, rcode = 2)
            ex.responseHeaders.add("Content-Type", "application/dns-message")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/hijacked") { ex ->
            val q = ex.requestBody.readBytes()
            val body = buildDnsReply(q, rcode = 0, answerIpv4 = "10.10.34.36")
            ex.responseHeaders.add("Content-Type", "application/dns-message")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/clean") { ex ->
            val q = ex.requestBody.readBytes()
            val body = buildDnsReply(q, rcode = 0, answerIpv4 = "198.51.100.77")
            ex.responseHeaders.add("Content-Type", "application/dns-message")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.start()
        try {
            val base = "http://127.0.0.1:${server.address.port}"
            val resolvers = listOf(
                DnsSpyResolverEntry("err404", "404 DoH", "404", "127.0.0.1", "DoH", dohUrl = "$base/http404"),
                DnsSpyResolverEntry("sf", "Servfail DoH", "SF", "127.0.0.1", "DoH", dohUrl = "$base/servfail"),
                DnsSpyResolverEntry("hijack", "Hijack DoH", "HJ", "127.0.0.1", "DoH", dohUrl = "$base/hijacked"),
                DnsSpyResolverEntry("ok", "Valid DoH", "OK", "127.0.0.1", "DoH", dohUrl = "$base/clean"),
            )
            val results = WhiteGameOptimizer.runDnsSpyScan(resolvers = resolvers, verifySanctionTls = false)
            val byId = results.associateBy { it.resolver.id }

            assertNull("HTTP 404 must fail", byId["err404"]?.latencyMs)
            assertNull("SERVFAIL must fail", byId["sf"]?.latencyMs)
            assertEquals(2, byId["sf"]?.rcode)

            assertTrue("10.10.34.36 must flag hijacked", byId["hijack"]?.hijacked == true)
            assertEquals("10.10.34.36", byId["hijack"]?.resolvedSampleIp)

            assertNotNull("Valid RFC8484 DoH should succeed", byId["ok"]?.latencyMs)
            assertFalse(byId["ok"]!!.hijacked)
            assertEquals("198.51.100.77", byId["ok"]?.resolvedSampleIp)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun `game ping respects selectedDnsIp hijacks custom TCP 1x RTT and active SOCKS5 routing`() = runBlocking {
        // 1. Hijacked DNS returns 10.10.34.34 -> game ping must abort & mark sanctionBlocked (never report 15ms green!)
        val hijackUdp = startMockUdpDns { _, q -> buildDnsReply(q, rcode = 0, answerIpv4 = "10.10.34.34") }
        // 2. Local plain TCP server to verify genuine 1x TCP connect RTT & jitter calculation
        val tcpServer = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        val acceptThread = thread(isDaemon = true) {
            while (!tcpServer.isClosed) {
                try {
                    tcpServer.accept().close()
                } catch (_: Throwable) {
                    break
                }
            }
        }
        // 3. Mock SOCKS5 server verifying ATYP=0x03 domain pass-through
        val socksServer = ServerSocket(0, 8, InetAddress.getByName("127.0.0.1"))
        var sawSocksDomainTarget = ""
        val socksThread = thread(isDaemon = true) {
            while (!socksServer.isClosed) {
                try {
                    val client = socksServer.accept()
                    thread(isDaemon = true) {
                        client.use { sock ->
                            val ins = sock.getInputStream()
                            val out = sock.getOutputStream()
                            val greet = ByteArray(3)
                            ins.read(greet)
                            out.write(byteArrayOf(0x05, 0x00))
                            out.flush()
                            val hdr = ByteArray(5)
                            ins.read(hdr)
                            val domainLen = hdr[4].toInt() and 0xFF
                            val domainBytes = ByteArray(domainLen)
                            ins.read(domainBytes)
                            val portBytes = ByteArray(2)
                            ins.read(portBytes)
                            sawSocksDomainTarget = String(domainBytes, Charsets.US_ASCII)
                            // Respond SOCKS5 success (0x05, 0x00, 0x00, IPv4 0.0.0.0:0)
                            out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                            out.flush()
                        }
                    }
                } catch (_: Throwable) {
                    break
                }
            }
        }

        try {
            val hijackedCatalog = WhiteGameOptimizer.probeGameCatalog(
                games = listOf(GameCatalogEntry("val", "Valorant", "FPS", "EU", 100, "auth.riotgames.com", 443)),
                activeSocksPort = null,
                selectedDnsIp = "127.0.0.1:${hijackUdp.localPort}",
                sampleCount = 2,
            )
            val hijackedItem = hijackedCatalog.single()
            assertNull(hijackedItem.latencyMs)
            assertEquals(100, hijackedItem.lossPct)
            assertFalse(hijackedItem.isGoodForGaming)
            assertTrue(hijackedItem.sanctionBlocked)
            assertEquals("10.10.34.34", hijackedItem.resolvedIp)

            // Custom direct IP:port TCP 1x RTT test (skips 443 TLS check for port > 1000)
            val customTcp = WhiteGameOptimizer.probeCustomGameHost(
                rawHostPort = "127.0.0.1:${tcpServer.localPort}",
                activeSocksPort = null,
                selectedDnsIp = null,
                sampleCount = 4,
            )
            assertNotNull(customTcp.latencyMs)
            assertNotNull(customTcp.minPingMs)
            assertNotNull(customTcp.jitterMs)
            assertEquals(0, customTcp.lossPct)
            assertFalse(customTcp.sanctionBlocked)
            assertEquals("TCP 1x RTT", customTcp.methodLabel)

            // Active SOCKS5 tunnel routing on non-TLS game port (27015) verifies tunnel was actually used
            val socksRes = WhiteGameOptimizer.probeGameCatalog(
                games = listOf(GameCatalogEntry("cs2", "CS2 Node", "FPS", "EU", 100, "match.valve.test", 27015)),
                activeSocksPort = socksServer.localPort,
                sampleCount = 2,
            ).single()
            assertEquals("match.valve.test", sawSocksDomainTarget)
            assertEquals("VPN :${socksServer.localPort}", socksRes.routeLabel)
            assertNotNull(socksRes.latencyMs)
            assertEquals(0, socksRes.lossPct)
        } finally {
            hijackUdp.close()
            tcpServer.close()
            socksServer.close()
            acceptThread.interrupt()
            socksThread.interrupt()
        }
    }

    @Test
    fun `findBestGamingDns prioritizes verified unlocked gaming resolvers over hijacked or broken ones`() {
        val radar = DnsSpyResolverEntry("r1", "Radar", "رادار", "10.202.10.10", "Gaming", secondaryIp = "10.202.10.11")
        val isp = DnsSpyResolverEntry("isp", "ISP", "اپراتور", "217.218.127.127", "Domestic")
        val doh = DnsSpyResolverEntry("cf_doh", "CF DoH", "CF", "1.1.1.1", "DoH", dohUrl = "https://1.1.1.1/dns-query")
        val cf = DnsSpyResolverEntry("cf", "CF", "CF", "1.1.1.1", "Global")

        val best = WhiteGameOptimizer.findBestGamingDns(
            listOf(
                DnsSpyProbeResult(isp, 12, hijacked = true, resolvedSampleIp = "10.10.34.34", statusNoteEn = "Hijacked", statusNoteFa = "جعل"),
                DnsSpyProbeResult(cf, 28, hijacked = false, resolvedSampleIp = "104.16.1.1", statusNoteEn = "Global", statusNoteFa = "جهانی", unlockedAuth = false),
                DnsSpyProbeResult(doh, 35, hijacked = false, resolvedSampleIp = "104.16.1.1", statusNoteEn = "DoH", statusNoteFa = "DoH", unlockedAuth = true),
                DnsSpyProbeResult(radar, 32, hijacked = false, resolvedSampleIp = "5.1.2.3", statusNoteEn = "Unlocked", statusNoteFa = "باز", jitterMs = 2, unlockedAuth = true),
            ),
        )
        assertNotNull(best)
        assertEquals("r1", best?.resolver?.id)
    }

    @Test
    fun `real delay prober and active gaming verifier enforce rcode 0 http 2xx and sinkhole rejection`() = runBlocking {
        val servfailUdp = startMockUdpDns { _, q -> buildDnsReply(q, rcode = 2) }
        val cleanUdp = startMockUdpDns { _, q -> buildDnsReply(q, rcode = 0, answerIpv4 = "198.51.100.88") }
        val hijackUdp = startMockUdpDns { _, q -> buildDnsReply(q, rcode = 0, answerIpv4 = "10.10.34.35") }
        val dohServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        dohServer.createContext("/bad404") { ex ->
            ex.sendResponseHeaders(404, 0)
            ex.responseBody.close()
        }
        dohServer.createContext("/good") { ex ->
            val q = ex.requestBody.readBytes()
            val body = buildDnsReply(q, rcode = 0, answerIpv4 = "198.51.100.99")
            ex.responseHeaders.add("Content-Type", "application/dns-message")
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        dohServer.start()

        try {
            assertNull(
                RealDelaySocketProber.measureDnsResolverLatencyMs(
                    DnsTunnelSettings(mode = DnsTunnelMode.UDP, resolverAddress = "127.0.0.1:${servfailUdp.localPort}"),
                ),
            )
            assertNotNull(
                RealDelaySocketProber.measureDnsResolverLatencyMs(
                    DnsTunnelSettings(mode = DnsTunnelMode.UDP, resolverAddress = "127.0.0.1:${cleanUdp.localPort}"),
                ),
            )
            val dohBase = "http://127.0.0.1:${dohServer.address.port}"
            assertNull(
                RealDelaySocketProber.measureDnsResolverLatencyMs(
                    DnsTunnelSettings(mode = DnsTunnelMode.DOH, resolverAddress = "$dohBase/bad404"),
                ),
            )
            assertNotNull(
                RealDelaySocketProber.measureDnsResolverLatencyMs(
                    DnsTunnelSettings(mode = DnsTunnelMode.DOH, resolverAddress = "$dohBase/good"),
                ),
            )

            val report = WhiteGameOptimizer.verifyActiveGamingDns(
                activeSocksPort = null,
                selectedDnsIp = "127.0.0.1:${hijackUdp.localPort}",
            )
            assertFalse(report.isEffective)
            assertEquals(report.items.size, report.hijackedCount)
            assertEquals(0, report.cleanCount)
            assertTrue(report.routeSummaryEn.contains("127.0.0.1:${hijackUdp.localPort}"))
        } finally {
            servfailUdp.close()
            cleanUdp.close()
            hijackUdp.close()
            dohServer.stop(0)
        }
    }

    @Test
    fun `gaming dns catalog excludes PDoQ quic URLs, resolves preset matches, and distinguishes DNS-only routes`() {
        val gamePresets = IranPresetsCatalog.gameDnsPresets
        assertTrue(gamePresets.any { it.id == "quad9_unfiltered" })
        assertTrue(gamePresets.any { it.id == "radar_game" })
        assertFalse(gamePresets.any { it.id == "cf_pdoq" })
        gamePresets.forEach { preset ->
            val host = IranPresetsCatalog.extractDnsHostOrIp(preset.address)
            assertTrue("Expected valid IPv4 for ${preset.id}, got $host", IranPresetsCatalog.isValidIpv4(host))
        }

        // Prevent "quic" or incomplete "10.202.10." inputs from corrupting Gaming DNS
        assertEquals("10.202.10.10", IranPresetsCatalog.sanitizeGamingDnsIp("quic"))
        assertEquals("10.202.10.10", IranPresetsCatalog.sanitizeGamingDnsIp("quic://dns.cloudflare.com"))
        assertEquals("10.202.10.10", IranPresetsCatalog.sanitizeGamingDnsIp("10.202.10."))
        assertEquals("78.157.42.100", IranPresetsCatalog.sanitizeGamingDnsIp("78.157.42.100:53"))

        // Stale selectedPresetId must never falsely match an unrelated custom/applied DNS
        assertNull(IranPresetsCatalog.findMatchingDnsPreset("217.218.127.127:53", selectedPresetId = "google_udp_1"))
        val shecanMatch = IranPresetsCatalog.findMatchingDnsPreset("178.22.122.100:53", selectedPresetId = "google_udp_1")
        assertNotNull(shecanMatch)
        assertEquals("178.22.122.100:53", shecanMatch?.address)

        // Anti-sanction candidates exclude domestic ISP censor resolvers
        val changerCandidates = DnsE2EScanner.antiSanctionScanCandidates()
        assertFalse(changerCandidates.any { it.category == "Iran-ISP" })
        assertTrue(changerCandidates.any { it.ip == "78.157.42.100" })

        // DNS-only vs full VPN tunnel detection
        assertTrue(
            IranPresetsCatalog.isDnsOnlyTunnel(
                ActiveSectionEngine.GAMING,
                DnsTunnelSettings(),
                GamingSettings(mode = GamingMode.DNS_ANTI_SANCTION),
            ),
        )
        assertTrue(
            IranPresetsCatalog.isDnsOnlyTunnel(
                ActiveSectionEngine.DNS,
                DnsTunnelSettings(engineType = DnsEngineType.DNS_CHANGER),
                GamingSettings(),
            ),
        )
        assertFalse(
            IranPresetsCatalog.isDnsOnlyTunnel(
                ActiveSectionEngine.GAMING,
                DnsTunnelSettings(),
                GamingSettings(mode = GamingMode.AETHER_UDP_QUIC),
            ),
        )
        assertFalse(
            IranPresetsCatalog.isDnsOnlyTunnel(
                ActiveSectionEngine.DNS,
                DnsTunnelSettings(engineType = DnsEngineType.CUSTOM_DNSTT),
                GamingSettings(),
            ),
        )
    }

    @Test
    fun `pingPresetResolvers scores clean UDP reply and rejects poisoned or malformed addresses`() = runBlocking {
        val cleanUdp = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        val cleanThread = thread {
            val buf = ByteArray(512)
            val pkt = DatagramPacket(buf, buf.size)
            runCatching {
                cleanUdp.soTimeout = 3_000
                cleanUdp.receive(pkt)
                val reply = buildDnsReply(pkt.data.copyOf(pkt.length), rcode = 0, answerIpv4 = "104.16.119.50")
                cleanUdp.send(DatagramPacket(reply, reply.size, pkt.address, pkt.port))
            }
        }
        try {
            val map = WhiteGameOptimizer.pingPresetResolvers(
                addresses = listOf("quic://dns.cloudflare.com", "10.202.10.", "127.0.0.1:${cleanUdp.localPort}"),
                timeoutMs = 1_500,
            )
            assertEquals(1, map.size)
            assertNotNull(map["127.0.0.1"])
        } finally {
            cleanUdp.close()
            cleanThread.join(1_000)
        }
    }
}
