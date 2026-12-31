package ir.pnifox.core.vpn

import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.Authenticator
import java.net.PasswordAuthentication
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Process-private per-session 128-bit RFC 1929 SOCKS5 & localhost Control API credential holder.
 *
 * Credentials are generated fresh per VPN session using [SecureRandom], passed to `pnifox-core`
 * exclusively via process environment variables (`PNIFOX_SOCKS_USER`, `PNIFOX_SOCKS_PASS`,
 * `PNIFOX_CONTROL_TOKEN` — never CLI argv), and wiped on disconnect.
 */
object LocalSocksSessionAuth {

    private val rng = SecureRandom()

    @Volatile
    var activeUser: String? = null
        private set

    @Volatile
    var activePass: String? = null
        private set

    @Volatile
    var activeControlToken: String? = null
        private set

    val isActive: Boolean
        get() = !activeUser.isNullOrEmpty() && !activePass.isNullOrEmpty()

    @Synchronized
    fun generateControlToken(): String {
        val bytes = ByteArray(16).also { rng.nextBytes(it) }
        val token = bytes.joinToString("") { "%02x".format(it) }
        activeControlToken = token
        return token
    }

    @Synchronized
    fun generateNewSession(): Pair<String, String> {
        val uBytes = ByteArray(8).also { rng.nextBytes(it) }
        val pBytes = ByteArray(16).also { rng.nextBytes(it) }
        val user = "pf-" + uBytes.joinToString("") { "%02x".format(it) }
        val pass = pBytes.joinToString("") { "%02x".format(it) }
        activeUser = user
        activePass = pass
        generateControlToken()
        installJvmAuthenticator(user, pass)
        return user to pass
    }

    @Synchronized
    fun clear() {
        activeUser = null
        activePass = null
        activeControlToken = null
        runCatching { Authenticator.setDefault(null) }
    }

    private fun installJvmAuthenticator(user: String, pass: String) {
        runCatching {
            Authenticator.setDefault(object : Authenticator() {
                override fun getPasswordAuthentication(): PasswordAuthentication? {
                    val host = requestingHost ?: requestingSite?.hostAddress ?: ""
                    val proto = requestingProtocol.orEmpty().lowercase()
                    val isLoopback = host == "127.0.0.1" || host == "localhost" || host == "::1"
                    val isSocks = proto.startsWith("socks")
                    return if (isLoopback && isSocks) {
                        PasswordAuthentication(user, pass.toCharArray())
                    } else {
                        null
                    }
                }
            })
        }
    }

    fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    /**
     * Performs client-side SOCKS5 greeting + optional RFC 1929 username/password subnegotiation.
     * Automatically falls back to NO-AUTH (0x00) if the server selects 0x00 (e.g. non-pnifox-core
     * upstreams like Aether/Xray) when both methods are offered.
     */
    fun performClientGreetingAndAuth(
        inp: InputStream,
        out: OutputStream,
        user: String? = activeUser,
        pass: String? = activePass,
    ): Boolean {
        val hasCreds = !user.isNullOrEmpty() && !pass.isNullOrEmpty()
        if (hasCreds) {
            // Offer both NO-AUTH (0x00) and RFC 1929 USER/PASS (0x02) so non-auth cores still work
            out.write(byteArrayOf(0x05, 0x02, 0x00, 0x02))
        } else {
            out.write(byteArrayOf(0x05, 0x01, 0x00))
        }
        out.flush()

        val greet = ByteArray(2)
        readExact(inp, greet)
        if (greet[0] != 0x05.toByte()) return false
        return when (greet[1].toInt() and 0xFF) {
            0x00 -> true
            0x02 -> {
                if (!hasCreds) return false
                val uBytes = user!!.toByteArray(Charsets.UTF_8)
                val pBytes = pass!!.toByteArray(Charsets.UTF_8)
                if (uBytes.size > 255 || pBytes.size > 255) return false
                val frame = ByteArray(3 + uBytes.size + pBytes.size)
                frame[0] = 0x01
                frame[1] = uBytes.size.toByte()
                System.arraycopy(uBytes, 0, frame, 2, uBytes.size)
                frame[2 + uBytes.size] = pBytes.size.toByte()
                System.arraycopy(pBytes, 0, frame, 3 + uBytes.size, pBytes.size)
                out.write(frame)
                out.flush()
                val authRep = ByteArray(2)
                readExact(inp, authRep)
                authRep[0] == 0x01.toByte() && authRep[1] == 0x00.toByte()
            }
            else -> false
        }
    }

    private fun readExact(ins: InputStream, buf: ByteArray) {
        var off = 0
        while (off < buf.size) {
            val n = ins.read(buf, off, buf.size - off)
            if (n < 0) throw EOFException("Unexpected SOCKS5 EOF")
            off += n
        }
    }

    /**
     * Configures an OkHttpClient.Builder to tunnel through local SOCKS5 [socksPort] using
     * synthetic DNS + ATYP=0x03 remote hostname resolution and RFC 1929 per-session auth,
     * preventing local DNS leaks and supporting authenticated pnifox-core sessions.
     */
    fun applySocks5RemoteDns(builder: okhttp3.OkHttpClient.Builder, socksPort: Int): okhttp3.OkHttpClient.Builder {
        val syntheticToHost = java.util.concurrent.ConcurrentHashMap<String, String>()
        val hostToSynthetic = java.util.concurrent.ConcurrentHashMap<String, java.net.InetAddress>()
        val counter = java.util.concurrent.atomic.AtomicInteger(1)
        val dns = object : okhttp3.Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> {
                if (hostToSynthetic.size >= 512 && !hostToSynthetic.containsKey(hostname)) {
                    hostToSynthetic.clear()
                    syntheticToHost.clear()
                }
                val addr = hostToSynthetic.computeIfAbsent(hostname) { host ->
                    val idx = counter.getAndIncrement()
                    val third = ((idx / 254) % 254) + 1
                    val fourth = (idx % 254) + 1
                    val synthetic = java.net.InetAddress.getByAddress(host, byteArrayOf(127, 19, third.toByte(), fourth.toByte()))
                    syntheticToHost[synthetic.hostAddress] = host
                    synthetic
                }
                return listOf(addr)
            }
        }
        val socketFactory = object : javax.net.SocketFactory() {
            override fun createSocket(): java.net.Socket = AuthSocks5HostnameSocket(socksPort, syntheticToHost)
            override fun createSocket(host: String, port: Int): java.net.Socket =
                createSocket().apply { connect(java.net.InetSocketAddress.createUnresolved(host, port)) }
            override fun createSocket(host: String, port: Int, localHost: java.net.InetAddress?, localPort: Int): java.net.Socket =
                createSocket().apply {
                    if (localHost != null) bind(java.net.InetSocketAddress(localHost, localPort))
                    connect(java.net.InetSocketAddress.createUnresolved(host, port))
                }
            override fun createSocket(address: java.net.InetAddress, port: Int): java.net.Socket =
                createSocket().apply { connect(java.net.InetSocketAddress(address, port)) }
            override fun createSocket(address: java.net.InetAddress, port: Int, localAddress: java.net.InetAddress?, localPort: Int): java.net.Socket =
                createSocket().apply {
                    if (localAddress != null) bind(java.net.InetSocketAddress(localAddress, localPort))
                    connect(java.net.InetSocketAddress(address, port))
                }
        }
        return builder
            .proxy(java.net.Proxy.NO_PROXY)
            .dns(dns)
            .socketFactory(socketFactory)
    }

    private class AuthSocks5HostnameSocket(
        private val socksPort: Int,
        private val syntheticToHost: Map<String, String>,
    ) : java.net.Socket() {
        override fun connect(endpoint: java.net.SocketAddress, timeout: Int) {
            val isa = endpoint as? java.net.InetSocketAddress ?: error("Expected InetSocketAddress")
            val rawHost = isa.address?.hostAddress?.let { syntheticToHost[it] } ?: isa.hostString
            val targetPort = isa.port
            val effectiveTimeout = if (timeout > 0) timeout else 8_000
            val savedSoTimeout = runCatching { super.getSoTimeout() }.getOrDefault(0)
            super.connect(java.net.InetSocketAddress("127.0.0.1", socksPort), effectiveTimeout)
            super.setSoTimeout(effectiveTimeout.coerceAtLeast(3_000))

            val out = super.getOutputStream()
            val ins = super.getInputStream()
            if (!performClientGreetingAndAuth(ins, out)) {
                throw java.io.IOException("SOCKS5 auth/greeting rejected")
            }
            val hostBytes = rawHost.toByteArray(Charsets.US_ASCII)
            if (hostBytes.size > 255) throw java.io.IOException("Hostname exceeds SOCKS5 limit")
            val req = ByteArray(7 + hostBytes.size)
            req[0] = 0x05
            req[1] = 0x01
            req[2] = 0x00
            req[3] = 0x03
            req[4] = hostBytes.size.toByte()
            System.arraycopy(hostBytes, 0, req, 5, hostBytes.size)
            req[5 + hostBytes.size] = ((targetPort ushr 8) and 0xFF).toByte()
            req[6 + hostBytes.size] = (targetPort and 0xFF).toByte()
            out.write(req)
            out.flush()

            val repHead = ByteArray(4)
            readExact(ins, repHead)
            if (repHead[0] != 0x05.toByte() || repHead[1] != 0x00.toByte()) {
                throw java.io.IOException("SOCKS5 CONNECT rejected (reply=${repHead[1].toInt() and 0xFF})")
            }
            when (repHead[3].toInt() and 0xFF) {
                0x01 -> readExact(ins, ByteArray(6))
                0x04 -> readExact(ins, ByteArray(18))
                0x03 -> {
                    val len = ins.read()
                    if (len <= 0) throw java.io.IOException("Invalid SOCKS5 domain reply len")
                    readExact(ins, ByteArray(len + 2))
                }
                else -> throw java.io.IOException("Unsupported SOCKS5 ATYP: ${repHead[3].toInt() and 0xFF}")
            }
            super.setSoTimeout(savedSoTimeout)
        }
    }
}
