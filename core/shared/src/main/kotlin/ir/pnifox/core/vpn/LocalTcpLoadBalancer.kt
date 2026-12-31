package ir.pnifox.core.vpn

import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Genuine round-robin TCP load balancer with automatic channel failover for
 * Multi-Frequency parallel DNSTT tunnels (`tunnelFrequency` = 2..8).
 *
 * Accepts local connections on `127.0.0.1:<listenPort>` and distributes each TCP stream
 * across live parallel `dnstt-client` / `libdnstt.so` upstream channels.
 */
class LocalTcpLoadBalancer(
    private val listenPort: Int,
    private val upstreamPorts: List<Int>,
    private val bindHost: String = "127.0.0.1",
) {
    private val running = AtomicBoolean(false)
    private val rrIndex = AtomicInteger(0)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    @Volatile
    private var serverSocket: ServerSocket? = null
    private val executor = java.util.concurrent.ThreadPoolExecutor(
        4,
        128,
        30L,
        java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.SynchronousQueue(),
        { r -> Thread(r, "pnifox-dnstt-lb").apply { isDaemon = true } },
        java.util.concurrent.ThreadPoolExecutor.AbortPolicy(),
    ).apply { allowCoreThreadTimeOut(true) }

    fun start(): Boolean {
        if (upstreamPorts.isEmpty()) return false
        if (!running.compareAndSet(false, true)) return true
        return try {
            val srv = ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(InetAddress.getByName(bindHost), listenPort), 64)
            }
            serverSocket = srv
            executor.submit { acceptLoop(srv) }
            true
        } catch (_: Exception) {
            running.set(false)
            false
        }
    }

    private fun acceptLoop(srv: ServerSocket) {
        while (running.get() && !srv.isClosed) {
            val client = try {
                srv.accept()
            } catch (_: Exception) {
                break
            }
            try {
                executor.submit { handleClient(client) }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
                runCatching { client.close() }
            }
        }
    }

    private fun handleClient(client: Socket) {
        activeSockets.add(client)
        var upstream: Socket? = null
        try {
            upstream = connectNextHealthyUpstream()
            if (upstream == null || !running.get()) {
                return
            }
            activeSockets.add(upstream)
            runCatching {
                client.tcpNoDelay = true
                upstream.tcpNoDelay = true
            }
            val up = upstream
            val t1 = executor.submit { pipe(client.getInputStream(), up.getOutputStream(), up) }
            val t2 = executor.submit { pipe(up.getInputStream(), client.getOutputStream(), client) }
            runCatching { t1.get() }
            runCatching { t2.get() }
        } finally {
            activeSockets.remove(client)
            runCatching { client.close() }
            upstream?.let { up ->
                activeSockets.remove(up)
                runCatching { up.close() }
            }
        }
    }

    private fun connectNextHealthyUpstream(): Socket? {
        val n = upstreamPorts.size
        if (n == 0) return null
        val start = (rrIndex.getAndIncrement() and 0x7FFFFFFF) % n
        for (attempt in 0 until n) {
            val port = upstreamPorts[(start + attempt) % n]
            val sock = try {
                Socket().apply {
                    connect(InetSocketAddress("127.0.0.1", port), 2500)
                }
            } catch (_: Exception) {
                null
            }
            if (sock != null) return sock
        }
        return null
    }

    private fun pipe(inp: InputStream, out: OutputStream, peerToShutdown: Socket) {
        val buf = ByteArray(16 * 1024)
        try {
            while (running.get()) {
                val read = inp.read(buf)
                if (read <= 0) break
                out.write(buf, 0, read)
                out.flush()
            }
        } catch (_: Exception) {
            // Stream closed or reset
        } finally {
            runCatching { peerToShutdown.shutdownOutput() }
        }
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
        activeSockets.forEach { sock -> runCatching { sock.close() } }
        activeSockets.clear()
        runCatching { executor.shutdownNow() }
    }
}
