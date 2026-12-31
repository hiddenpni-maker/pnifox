package ir.pnifox.core.vpn

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger

class CdnEdgeAutoResolverTest {

    @Test
    fun `rejects hijacked private loopback and reserved IPv4 addresses`() {
        assertFalse(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("10.10.34.35"))
        assertFalse(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("127.0.0.1"))
        assertFalse(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("192.168.1.1"))
        assertFalse(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("172.16.0.1"))
        assertFalse(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("169.254.1.1"))
        assertFalse(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("224.0.0.1"))
        assertFalse(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("bad.ip"))

        assertTrue(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("23.64.16.10"))
        assertTrue(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("2.16.100.5"))
        assertTrue(CdnEdgeAutoResolver.isValidPublicEdgeIpv4("151.101.1.69"))
    }

    @Test
    fun `builds prioritized SNI list preserving custom and cached SNIs before defaults`() {
        val snis = CdnEdgeAutoResolver.buildSniCandidatesForSet(
            cleanSet = "psiphon-akamai",
            preferredSnis = listOf("custom.cdn.example", "www.akamai.com"),
            cachedSni = "a248.e.akamai.net",
        )
        assertEquals("custom.cdn.example", snis[0])
        assertEquals("www.akamai.com", snis[1])
        assertEquals("a248.e.akamai.net", snis[2])
        assertEquals(snis.size, snis.distinct().size)
    }

    @Test
    fun `verifyEdgeListWithTls rejects TCP-open DPI blackhole sockets that drop TLS handshake`() = runBlocking {
        // Simulate Iranian modem DPI: TCP :port accepts SYN-ACK immediately, then drops/closes before TLS ServerHello
        ServerSocket(0, 4, InetAddress.getByName("127.0.0.1")).use { blackholeTcp ->
            val port = blackholeTcp.localPort
            val t = Thread {
                runCatching {
                    blackholeTcp.accept().use { sock ->
                        // Read ClientHello bytes then immediately close with RST/EOF (DPI TLS block)
                        runCatching { sock.getInputStream().read(ByteArray(256)) }
                    }
                }
            }.apply { isDaemon = true; start() }

            // Private loopback won't pass isValidPublicEdgeIpv4; verify directly via probeTlsSniMs that TLS-drop returns null
            val tlsMs = CdnEdgeAutoResolver.probeTlsSniMs("127.0.0.1", port, "www.akamai.com", timeoutMs = 800)
            assertEquals(null, tlsMs)
            t.join(500)
        }
    }

    @Test
    fun `tcpOnlySocks5Sanitizer blocks 0x05 and 0x03 commands while forwarding 0x01 CONNECT cleanly`() {
        val upstreamInvalidCmdSeen = AtomicInteger(0)
        // Mock upstream TCP-only Psiphon SOCKS5 server: rejects anything except 0x01 and echoes HTTP-like TCP payload
        ServerSocket(0, 8, InetAddress.getByName("127.0.0.1")).use { upstreamSrv ->
            val srvThread = Thread {
                while (!upstreamSrv.isClosed) {
                    try {
                        val s = upstreamSrv.accept()
                        Thread {
                            s.use { sock ->
                                val ins = sock.getInputStream()
                                val out = sock.getOutputStream()
                                val greet = ByteArray(3)
                                if (ins.read(greet) < 2) return@use
                                out.write(byteArrayOf(0x05, 0x00))
                                out.flush()
                                val hdr = ByteArray(4)
                                if (ins.read(hdr) < 4) return@use
                                val cmd = hdr[1].toInt() and 0xFF
                                if (cmd != 0x01) {
                                    upstreamInvalidCmdSeen.incrementAndGet()
                                    return@use
                                }
                                // Drain ATYP=0x01 (4+2)
                                ins.read(ByteArray(6))
                                out.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                                out.flush()
                                val ping = ByteArray(4)
                                val n = ins.read(ping)
                                if (n > 0) {
                                    out.write("PONG".toByteArray())
                                    out.flush()
                                }
                            }
                        }.apply { isDaemon = true; start() }
                    } catch (_: Throwable) {
                        break
                    }
                }
            }.apply { isDaemon = true; start() }

            val sanitizer = TcpOnlySocks5Sanitizer(upstreamPort = upstreamSrv.localPort)
            val sanPort = sanitizer.start()
            try {
                // 1. Send custom hev-socks5-tunnel CMD=0x05 (udp-in-tcp) -> must return 0x07 and NEVER touch upstream
                Socket("127.0.0.1", sanPort).use { c ->
                    val out = c.getOutputStream()
                    val ins = c.getInputStream()
                    out.write(byteArrayOf(0x05, 0x01, 0x00))
                    out.flush()
                    assertEquals(0x05, ins.read())
                    assertEquals(0x00, ins.read())
                    out.write(byteArrayOf(0x05, 0x05, 0x00, 0x01, 1, 1, 1, 1, 0x01, 0xBB.toByte()))
                    out.flush()
                    val rep = ByteArray(10)
                    assertEquals(10, ins.read(rep))
                    assertEquals(0x07, rep[1].toInt() and 0xFF) // Command not supported
                }

                // 2. Send RFC-1928 CMD=0x03 (UDP ASSOCIATE) -> must return 0x07
                Socket("127.0.0.1", sanPort).use { c ->
                    val out = c.getOutputStream()
                    val ins = c.getInputStream()
                    out.write(byteArrayOf(0x05, 0x01, 0x00))
                    out.flush()
                    assertEquals(0x05, ins.read())
                    assertEquals(0x00, ins.read())
                    out.write(byteArrayOf(0x05, 0x03, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                    out.flush()
                    val rep = ByteArray(10)
                    assertEquals(10, ins.read(rep))
                    assertEquals(0x07, rep[1].toInt() and 0xFF)
                }

                // 3. Send valid TCP CMD=0x01 (CONNECT) -> must tunnel cleanly through upstream and receive PONG
                Socket("127.0.0.1", sanPort).use { c ->
                    val out = c.getOutputStream()
                    val ins = c.getInputStream()
                    out.write(byteArrayOf(0x05, 0x01, 0x00))
                    out.flush()
                    assertEquals(0x05, ins.read())
                    assertEquals(0x00, ins.read())
                    out.write(byteArrayOf(0x05, 0x01, 0x00, 0x01, 93, 184.toByte(), 216.toByte(), 34, 0x01, 0xBB.toByte()))
                    out.flush()
                    val rep = ByteArray(10)
                    assertEquals(10, ins.read(rep))
                    assertEquals(0x00, rep[1].toInt() and 0xFF)
                    out.write("PING".toByteArray())
                    out.flush()
                    val payload = ByteArray(4)
                    assertEquals(4, ins.read(payload))
                    assertEquals("PONG", String(payload))
                }

                assertEquals(0, upstreamInvalidCmdSeen.get())
                assertEquals(2L, sanitizer.blockedNonTcpCount.get())
                assertEquals(1L, sanitizer.forwardedTcpCount.get())
            } finally {
                sanitizer.stop()
                srvThread.interrupt()
            }
        }
    }
}
