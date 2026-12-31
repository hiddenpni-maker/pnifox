package ir.pnifox.core.vpn

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lightweight local loopback SOCKS5 bridge placed between `hev-socks5-tunnel` and the active
 * VPN core.
 *
 * Responsibilities:
 * 1. **TCP-only guard (`blockNonTcp = true`)**: When `hev-socks5-tunnel` runs with `udp: 'tcp'`
 *    in front of TCP-only cores (`Psiphon`, `Tor`, `MHR`, `OpenRung`, `TunnelBear`, `CUSTOM_DNSTT`),
 *    Chrome/QUIC/Google Play UDP packets arrive as non-`0x01` commands (`0x05`/`0x03`). This bridge
 *    replies cleanly with RFC-1928 `REP=0x07 (Command not supported)` so browsers fall back to
 *    HTTPS/TCP immediately without churning the upstream core.
 * 2. **Engine-agnostic Bypass Iran / AdBlock / Custom Direct & Block routing (`routingPolicy`)**:
 *    Evaluates `LocalSocksRoutingPolicy` on every TCP `CONNECT (0x01)` target (domain or IP).
 *    - `BLOCK`  -> replies RFC-1928 `REP=0x02 (Connection not allowed by ruleset)`.
 *    - `DIRECT` -> opens a direct `Socket()` straight to the target (bypassing the Android VPN TUN
 *      because `PniVpnService` calls `addDisallowedApplication(packageName)`).
 *    - `PROXY`  -> forwards transparently to the upstream VPN core on `upstreamHost:upstreamPort`.
 */
class TcpOnlySocks5Sanitizer(
    private val upstreamPort: Int,
    private val upstreamHost: String = "127.0.0.1",
    listenPort: Int = 0,
    private val bindHost: String = "127.0.0.1",
    private val upstreamConnectTimeoutMs: Int = 4500,
    private val authUser: String? = null,
    private val authPass: String? = null,
    private val blockNonTcp: Boolean = true,
    private val routingPolicy: LocalSocksRoutingPolicy? = null,
    private val directConnectTimeoutMs: Int = 6000,
) : Closeable {

    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private val activeSockets = java.util.concurrent.ConcurrentHashMap.newKeySet<Socket>()
    private val executor: ExecutorService = java.util.concurrent.ThreadPoolExecutor(
        4,
        128,
        30L,
        java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.SynchronousQueue(),
        { r -> Thread(r, "pnifox-socks-router").apply { isDaemon = true } },
    ).apply { allowCoreThreadTimeOut(true) }

    val blockedNonTcpCount = AtomicLong(0L)
    val forwardedTcpCount = AtomicLong(0L)
    val directBypassCount = AtomicLong(0L)
    val blockedByRuleCount = AtomicLong(0L)

    @Volatile
    var actualListenPort: Int = listenPort
        private set

    fun start(): Int {
        if (running.getAndSet(true)) return actualListenPort
        val srv = ServerSocket()
        srv.reuseAddress = true
        srv.bind(InetSocketAddress(InetAddress.getByName(bindHost), actualListenPort), 128)
        serverSocket = srv
        actualListenPort = srv.localPort

        executor.execute {
            while (running.get() && !srv.isClosed) {
                try {
                    val client = srv.accept()
                    try {
                        executor.execute { handleClient(client) }
                    } catch (_: Throwable) {
                        runCatching { client.close() }
                    }
                } catch (_: Throwable) {
                    if (!running.get()) break
                }
            }
        }
        return actualListenPort
    }

    private fun handleClient(client: Socket) {
        activeSockets.add(client)
        var upstream: Socket? = null
        try {
            client.tcpNoDelay = true
            client.soTimeout = 15_000
            val cIn = client.getInputStream()
            val cOut = client.getOutputStream()

            // 1. Read SOCKS5 client greeting: VER(1) | NMETHODS(1) | METHODS(N)
            val ver = cIn.read()
            if (ver != 0x05) return
            val nMethods = cIn.read()
            if (nMethods <= 0 || nMethods > 255) return
            val methods = ByteArray(nMethods)
            readExact(cIn, methods)

            val requireAuth = !authUser.isNullOrEmpty() && !authPass.isNullOrEmpty()
            if (requireAuth) {
                if (!methods.contains(0x02.toByte())) {
                    cOut.write(byteArrayOf(0x05, 0xFF.toByte()))
                    cOut.flush()
                    return
                }
                cOut.write(byteArrayOf(0x05, 0x02))
                cOut.flush()
                val authVer = cIn.read()
                val uLen = cIn.read()
                if (authVer != 0x01 || uLen < 0 || uLen > 255) {
                    cOut.write(byteArrayOf(0x01, 0x01))
                    cOut.flush()
                    return
                }
                val uBytes = ByteArray(uLen)
                readExact(cIn, uBytes)
                val pLen = cIn.read()
                if (pLen < 0 || pLen > 255) {
                    cOut.write(byteArrayOf(0x01, 0x01))
                    cOut.flush()
                    return
                }
                val pBytes = ByteArray(pLen)
                readExact(cIn, pBytes)
                val uOk = LocalSocksSessionAuth.constantTimeEquals(uBytes, authUser!!.toByteArray(Charsets.UTF_8))
                val pOk = LocalSocksSessionAuth.constantTimeEquals(pBytes, authPass!!.toByteArray(Charsets.UTF_8))
                if (!(uOk && pOk)) {
                    cOut.write(byteArrayOf(0x01, 0x01))
                    cOut.flush()
                    return
                }
                cOut.write(byteArrayOf(0x01, 0x00))
                cOut.flush()
            } else {
                // Reply No-Auth
                cOut.write(byteArrayOf(0x05, 0x00))
                cOut.flush()
            }

            // 2. Read SOCKS5 command request: VER(1) | CMD(1) | RSV(1) | ATYP(1) | DST.ADDR | DST.PORT(2)
            val reqHead = ByteArray(4)
            readExact(cIn, reqHead)
            if (reqHead[0] != 0x05.toByte()) return
            val cmd = reqHead[1].toInt() and 0xFF
            val atyp = reqHead[3].toInt() and 0xFF

            val fullReq = ByteArrayOutputStream(32)
            fullReq.write(reqHead)
            var targetHost = ""
            var targetPort = 0
            when (atyp) {
                0x01 -> { // IPv4 (4) + Port (2)
                    val tail = ByteArray(6)
                    readExact(cIn, tail)
                    fullReq.write(tail)
                    targetHost = "${tail[0].toInt() and 0xFF}.${tail[1].toInt() and 0xFF}.${tail[2].toInt() and 0xFF}.${tail[3].toInt() and 0xFF}"
                    targetPort = ((tail[4].toInt() and 0xFF) shl 8) or (tail[5].toInt() and 0xFF)
                }
                0x03 -> { // Domain len (1) + Domain + Port (2)
                    val dLen = cIn.read()
                    if (dLen <= 0 || dLen > 255) {
                        sendSocksErrorReply(cOut, 0x08)
                        return
                    }
                    fullReq.write(dLen)
                    val tail = ByteArray(dLen + 2)
                    readExact(cIn, tail)
                    fullReq.write(tail)
                    targetHost = String(tail, 0, dLen, Charsets.UTF_8)
                    targetPort = ((tail[dLen].toInt() and 0xFF) shl 8) or (tail[dLen + 1].toInt() and 0xFF)
                }
                0x04 -> { // IPv6 (16) + Port (2)
                    val tail = ByteArray(18)
                    readExact(cIn, tail)
                    fullReq.write(tail)
                    targetHost = runCatching {
                        InetAddress.getByAddress(tail.copyOfRange(0, 16)).hostAddress.orEmpty()
                    }.getOrDefault("")
                    targetPort = ((tail[16].toInt() and 0xFF) shl 8) or (tail[17].toInt() and 0xFF)
                }
                else -> {
                    sendSocksErrorReply(cOut, 0x08)
                    return
                }
            }

            // Intercept UDP-over-TCP (0x05), UDP ASSOCIATE (0x03), or BIND (0x02) on TCP-only cores
            if (cmd != 0x01 && blockNonTcp) {
                blockedNonTcpCount.incrementAndGet()
                sendSocksErrorReply(cOut, 0x07) // Command not supported
                return
            }

            // 3. Evaluate engine-agnostic local routing policy for TCP CONNECT (0x01)
            if (cmd == 0x01 && routingPolicy != null && targetHost.isNotBlank() && targetPort in 1..65535) {
                when (routingPolicy.decide(targetHost)) {
                    LocalSocksDecision.BLOCK -> {
                        blockedByRuleCount.incrementAndGet()
                        sendSocksErrorReply(cOut, 0x02) // Connection not allowed by ruleset
                        return
                    }
                    LocalSocksDecision.DIRECT -> {
                        directBypassCount.incrementAndGet()
                        val directSock = Socket()
                        upstream = directSock
                        activeSockets.add(directSock)
                        directSock.tcpNoDelay = true
                        try {
                            directSock.connect(InetSocketAddress(targetHost, targetPort), directConnectTimeoutMs)
                        } catch (_: Throwable) {
                            sendSocksErrorReply(cOut, 0x04) // Host unreachable
                            return
                        }
                        // Reply RFC-1928 Success (0x00)
                        cOut.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
                        cOut.flush()
                        client.soTimeout = 0
                        directSock.soTimeout = 0
                        relayBidirectional(client, cIn, cOut, directSock, directSock.getInputStream(), directSock.getOutputStream())
                        return
                    }
                    LocalSocksDecision.PROXY -> Unit
                }
            }

            // 4. Forward to upstream VPN core SOCKS5
            forwardedTcpCount.incrementAndGet()
            val up = Socket()
            upstream = up
            activeSockets.add(up)
            up.tcpNoDelay = true
            up.connect(InetSocketAddress(upstreamHost, upstreamPort), upstreamConnectTimeoutMs)
            up.soTimeout = 15_000
            val uIn = up.getInputStream()
            val uOut = up.getOutputStream()

            if (!LocalSocksSessionAuth.performClientGreetingAndAuth(uIn, uOut, authUser, authPass)) {
                sendSocksErrorReply(cOut, 0x01)
                return
            }

            uOut.write(fullReq.toByteArray())
            uOut.flush()

            // Remove short handshake timeout for long-lived streams (matching hev 300s idle timeout)
            client.soTimeout = 0
            up.soTimeout = 0

            relayBidirectional(client, cIn, cOut, up, uIn, uOut)
        } catch (_: Throwable) {
            // Normal client EOF / upstream refusal
        } finally {
            upstream?.let {
                activeSockets.remove(it)
                runCatching { it.close() }
            }
            activeSockets.remove(client)
            runCatching { client.close() }
        }
    }

    private fun relayBidirectional(
        client: Socket,
        cIn: InputStream,
        cOut: OutputStream,
        peer: Socket,
        pIn: InputStream,
        pOut: OutputStream,
    ) {
        val upDone = java.util.concurrent.CountDownLatch(1)
        executor.execute {
            try {
                pump(pIn, cOut)
            } finally {
                runCatching { client.shutdownOutput() }
                upDone.countDown()
            }
        }
        pump(cIn, pOut)
        runCatching { peer.shutdownOutput() }
        // Wait briefly for upstream->client drain before finally closing both sockets
        runCatching { upDone.await(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
    }

    private fun pump(src: InputStream, dst: OutputStream) {
        val buf = ByteArray(16 * 1024)
        try {
            while (true) {
                val n = src.read(buf)
                if (n < 0) break
                dst.write(buf, 0, n)
                dst.flush()
            }
        } catch (_: Throwable) {
            // Stream closed or reset
        }
    }

    private fun sendSocksErrorReply(out: OutputStream, rep: Int) {
        runCatching {
            out.write(byteArrayOf(0x05, rep.toByte(), 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            out.flush()
        }
    }

    private fun readExact(ins: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = ins.read(buf, off, buf.size - off)
            if (n < 0) throw EOFException("Unexpected SOCKS EOF")
            off += n
        }
    }

    fun stop() {
        if (!running.getAndSet(false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { sock -> runCatching { sock.close() } }
        activeSockets.clear()
        runCatching { executor.shutdownNow() }
    }

    override fun close() = stop()
}
