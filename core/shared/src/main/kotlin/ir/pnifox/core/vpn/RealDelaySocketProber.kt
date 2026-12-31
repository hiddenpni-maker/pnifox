package ir.pnifox.core.vpn

import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

object RealDelaySocketProber {

    const val DEFAULT_PROBE_URL = "https://www.gstatic.com/generate_204"

    data class TlsSniCheckResult(
        val tlsOk: Boolean,
        val httpStatus: Int? = null,
        val errorDetail: String? = null,
        val handshakeRttMs: Int? = null,
    ) {
        val isGeoBlocked: Boolean get() = httpStatus == 403 || httpStatus == 451
    }

    data class SocksHttpsProbeOutcome(
        val rttMs: Int?,
        val httpStatus: Int? = null,
        val errorDetail: String? = null,
    ) {
        val isGeoBlocked: Boolean get() = httpStatus == 403 || httpStatus == 451
    }

    /**
     * Opens a TCP tunnel to [targetHost]:[targetPort] through a local SOCKS5 proxy (ATYP=0x03 remote DNS).
     */
    fun openSocks5TcpTunnel(
        socksHost: String = "127.0.0.1",
        socksPort: Int,
        targetHost: String,
        targetPort: Int,
        timeoutMs: Int = 5500,
        onSocketOpened: ((Socket) -> Unit)? = null,
    ): Socket {
        val rawSocket = Socket()
        try {
            onSocketOpened?.invoke(rawSocket)
            rawSocket.soTimeout = timeoutMs
            rawSocket.connect(InetSocketAddress(socksHost, socksPort), minOf(1500, timeoutMs))

            val out = rawSocket.getOutputStream()
            val ins = rawSocket.getInputStream()

            check(LocalSocksSessionAuth.performClientGreetingAndAuth(ins, out)) { "SOCKS5 greeting/auth rejected" }

            val hostBytes = targetHost.toByteArray(Charsets.US_ASCII)
            val req = ByteArrayOutputStream(7 + hostBytes.size)
            req.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()))
            req.write(hostBytes)
            req.write((targetPort ushr 8) and 0xFF)
            req.write(targetPort and 0xFF)
            out.write(req.toByteArray())
            out.flush()

            val repHead = ByteArray(4)
            readExact(ins, repHead)
            check(repHead[0] == 0x05.toByte() && repHead[1] == 0x00.toByte()) { "SOCKS5 CONNECT error ${repHead[1]}" }
            when (repHead[3].toInt() and 0xFF) {
                0x01 -> readExact(ins, ByteArray(4 + 2))
                0x04 -> readExact(ins, ByteArray(16 + 2))
                0x03 -> {
                    val len = ins.read()
                    check(len > 0) { "Invalid SOCKS5 domain addr len" }
                    readExact(ins, ByteArray(len + 2))
                }
            }
            return rawSocket
        } catch (t: Throwable) {
            runCatching { rawSocket.close() }
            throw t
        }
    }

    /**
     * Measures pure 1x TCP SYN-ACK RTT to an already-resolved IP:port (matches ICMP/game ping without TLS inflation).
     */
    fun probeTcp1xRtt(
        resolvedIp: String,
        port: Int,
        timeoutMs: Int = 2200,
    ): Int? = runCatching {
        Socket().use { sock ->
            sock.soTimeout = timeoutMs
            val t0 = System.nanoTime()
            sock.connect(InetSocketAddress(resolvedIp, port), timeoutMs)
            ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
        }
    }.getOrNull()

    /**
     * Verifies TLS + SNI handshake (and optional HTTP HEAD status) against [resolvedIp]:[port]
     * to detect DPI TLS resets or HTTP 403/451 geo-sanctions separately from TCP RTT.
     */
    fun probeTlsSniReachability(
        resolvedIp: String,
        sniHost: String,
        port: Int = 443,
        path: String = "/",
        timeoutMs: Int = 3500,
        checkHttpStatus: Boolean = true,
    ): TlsSniCheckResult = runCatching {
        val rawSocket = Socket()
        val ssl = try {
            rawSocket.soTimeout = timeoutMs
            rawSocket.connect(InetSocketAddress(resolvedIp, port), minOf(2200, timeoutMs))
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            factory.createSocket(rawSocket, sniHost, port, true) as SSLSocket
        } catch (t: Throwable) {
            runCatching { rawSocket.close() }
            throw t
        }
        ssl.use { tls ->
            tls.soTimeout = timeoutMs
            val params = tls.sslParameters
            params.serverNames = listOf(SNIHostName(sniHost))
            params.endpointIdentificationAlgorithm = "HTTPS"
            tls.sslParameters = params
            val hsStartNs = System.nanoTime()
            tls.startHandshake()
            val hsRttMs = ((System.nanoTime() - hsStartNs) / 1_000_000L).toInt().coerceAtLeast(1)

            if (!checkHttpStatus) {
                return@use TlsSniCheckResult(tlsOk = true, handshakeRttMs = hsRttMs)
            }
            val httpStatus = runCatching {
                val httpReq = "HEAD $path HTTP/1.1\r\nHost: $sniHost\r\nUser-Agent: pnifox/2.8\r\nConnection: close\r\n\r\n"
                tls.outputStream.write(httpReq.toByteArray(Charsets.US_ASCII))
                tls.outputStream.flush()
                val line = tls.inputStream.bufferedReader().readLine() ?: return@runCatching null
                line.split(' ').getOrNull(1)?.toIntOrNull()
            }.getOrNull()
            TlsSniCheckResult(tlsOk = true, httpStatus = httpStatus, handshakeRttMs = hsRttMs)
        }
    }.getOrElse { err ->
        TlsSniCheckResult(tlsOk = false, httpStatus = null, errorDetail = err.message ?: "TLS/DPI error")
    }

    fun probeHttp204ViaSocks5(
        socksHost: String = "127.0.0.1",
        socksPort: Int,
        targetHost: String = "www.gstatic.com",
        targetPort: Int = 443,
        path: String = "/generate_204",
        timeoutMs: Int = 5500,
        fastSingleTarget: Boolean = false,
        shouldAbort: () -> Boolean = { false },
        onSocketOpened: ((Socket) -> Unit)? = null,
        extraCaCertFile: File? = null,
    ): Int? {
        val targets = if (fastSingleTarget) {
            listOf(Triple(targetHost, targetPort, path))
        } else {
            listOf(
                Triple(targetHost, targetPort, path),
                Triple("cp.cloudflare.com", 443, "/generate_204"),
                Triple("connectivitycheck.gstatic.com", 443, "/generate_204"),
            ).distinct()
        }
        for ((h, p, reqPath) in targets) {
            if (shouldAbort() || Thread.currentThread().isInterrupted) return null
            val ms = probeSingleHttp204ViaSocks5(socksHost, socksPort, h, p, reqPath, timeoutMs, onSocketOpened, extraCaCertFile)
            if (ms != null) return ms
        }
        return null
    }

    /**
     * Fetches the active tunnel's public Exit IP and location/colo via Cloudflare trace over SOCKS5.
     */
    /**
     * Measures true 1x HTTP/204 RTT directly via the OS network stack (used when WinTUN system VPN is active).
     */
    fun probeHttp204Direct(
        targetHost: String = "www.gstatic.com",
        targetPort: Int = 443,
        path: String = "/generate_204",
        timeoutMs: Int = 5500,
    ): Int? {
        val targets = listOf(
            Triple(targetHost, targetPort, path),
            Triple("cp.cloudflare.com", 443, "/generate_204"),
            Triple("connectivitycheck.gstatic.com", 443, "/generate_204"),
        ).distinct()
        for ((h, p, reqPath) in targets) {
            val ms = runCatching {
                val rawSocket = Socket()
                val ssl = try {
                    rawSocket.soTimeout = timeoutMs
                    rawSocket.connect(InetSocketAddress(h, p), minOf(2500, timeoutMs))
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    factory.createSocket(rawSocket, h, p, true) as SSLSocket
                } catch (t: Throwable) {
                    runCatching { rawSocket.close() }
                    throw t
                }
                ssl.use { tlsSock ->
                    tlsSock.soTimeout = timeoutMs
                    val params = tlsSock.sslParameters
                    params.serverNames = listOf(SNIHostName(h))
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    tlsSock.sslParameters = params
                    tlsSock.startHandshake()
                    val tStart = System.nanoTime()
                    val httpReq = "GET $reqPath HTTP/1.1\r\nHost: $h\r\nUser-Agent: pnifox/2.0\r\nConnection: close\r\n\r\n"
                    tlsSock.outputStream.write(httpReq.toByteArray(Charsets.US_ASCII))
                    tlsSock.outputStream.flush()
                    val line = tlsSock.inputStream.bufferedReader().readLine() ?: error("Empty HTTP response")
                    val rttMs = ((System.nanoTime() - tStart) / 1_000_000L).toInt().coerceAtLeast(1)
                    val statusCode = line.split(' ').getOrNull(1)?.toIntOrNull() ?: error("Malformed HTTP line: $line")
                    check(statusCode in 200..299) { "HTTP error $statusCode" }
                    rttMs
                }
            }.getOrNull()
            if (ms != null) return ms
        }
        return null
    }

    /**
     * Fetches the active tunnel's public Exit IP directly via the OS network stack (used in WinTUN mode).
     */
    fun fetchExitIpDirect(timeoutMs: Int = 4500): Pair<String, String>? {
        val targets = listOf("1.1.1.1" to "1.1.1.1", "cloudflare.com" to "cloudflare.com")
        for ((dialHost, httpHost) in targets) {
            val res = runCatching {
                val rawSocket = Socket()
                val ssl = try {
                    rawSocket.soTimeout = timeoutMs
                    rawSocket.connect(InetSocketAddress(dialHost, 443), minOf(2500, timeoutMs))
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    factory.createSocket(rawSocket, "cloudflare.com", 443, true) as SSLSocket
                } catch (t: Throwable) {
                    runCatching { rawSocket.close() }
                    throw t
                }
                var ip = ""
                var loc = ""
                var colo = ""
                ssl.use { tls ->
                    tls.soTimeout = timeoutMs
                    tls.sslParameters = tls.sslParameters.apply {
                        endpointIdentificationAlgorithm = "HTTPS"
                    }
                    tls.startHandshake()
                    val httpReq = "GET /cdn-cgi/trace HTTP/1.1\r\nHost: $httpHost\r\nConnection: close\r\n\r\n"
                    tls.outputStream.write(httpReq.toByteArray(Charsets.US_ASCII))
                    tls.outputStream.flush()
                    val reader = tls.inputStream.bufferedReader()
                    var linesRead = 0
                    while (linesRead < 64) {
                        val line = reader.readLine() ?: break
                        linesRead++
                        when {
                            line.startsWith("ip=") -> ip = line.removePrefix("ip=").trim()
                            line.startsWith("loc=") -> loc = line.removePrefix("loc=").trim()
                            line.startsWith("colo=") -> colo = line.removePrefix("colo=").trim()
                        }
                        if (ip.isNotBlank() && loc.isNotBlank() && colo.isNotBlank()) break
                    }
                }
                check(ip.isNotBlank())
                val locLabel = listOf(loc, colo).filter { it.isNotBlank() }.joinToString(" / ")
                ip to locLabel
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    fun fetchExitIpViaSocks5(
        socksHost: String = "127.0.0.1",
        socksPort: Int,
        timeoutMs: Int = 4500,
    ): Pair<String, String>? {
        // Try raw IP 1.1.1.1 first (fastest, zero DNS lookup), then fall back to domain cloudflare.com
        // for domain-only relays (MHR, Firefox VPN, OpenRung, or strict custom servers).
        val targets = listOf("1.1.1.1" to "1.1.1.1", "cloudflare.com" to "cloudflare.com")
        for ((dialHost, httpHost) in targets) {
            val res = runCatching {
                val rawSocket = openSocks5TcpTunnel(socksHost, socksPort, dialHost, 443, timeoutMs)
                val ssl = try {
                    val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                    factory.createSocket(rawSocket, "cloudflare.com", 443, true) as SSLSocket
                } catch (t: Throwable) {
                    runCatching { rawSocket.close() }
                    throw t
                }
                var ip = ""
                var loc = ""
                var colo = ""
                ssl.use { tls ->
                    tls.soTimeout = timeoutMs
                    tls.sslParameters = tls.sslParameters.apply {
                        endpointIdentificationAlgorithm = "HTTPS"
                    }
                    tls.startHandshake()
                    val httpReq = "GET /cdn-cgi/trace HTTP/1.1\r\nHost: $httpHost\r\nConnection: close\r\n\r\n"
                    tls.outputStream.write(httpReq.toByteArray(Charsets.US_ASCII))
                    tls.outputStream.flush()
                    val reader = tls.inputStream.bufferedReader()
                    var linesRead = 0
                    while (linesRead < 64) {
                        val line = reader.readLine() ?: break
                        linesRead++
                        when {
                            line.startsWith("ip=") -> ip = line.removePrefix("ip=").trim()
                            line.startsWith("loc=") -> loc = line.removePrefix("loc=").trim()
                            line.startsWith("colo=") -> colo = line.removePrefix("colo=").trim()
                        }
                        if (ip.isNotBlank() && loc.isNotBlank() && colo.isNotBlank()) break
                    }
                }
                check(ip.isNotBlank())
                val locLabel = listOf(loc, colo).filter { it.isNotBlank() }.joinToString(" / ")
                ip to locLabel
            }.getOrNull()
            if (res != null) return res
        }
        return null
    }

    /**
     * Measures pure 1x HTTP RTT inside TLS over SOCKS5 (after SOCKS5 + TLS setup),
     * surfacing HTTP status codes so geo-blocks (403/451) are never reported as clean passes.
     */
    fun probeHttpsViaSocks5(
        socksHost: String = "127.0.0.1",
        socksPort: Int,
        targetHost: String,
        targetPort: Int = 443,
        path: String = "/",
        timeoutMs: Int = 4500,
        method: String = "GET",
        onSocketOpened: ((Socket) -> Unit)? = null,
        extraCaCertFile: File? = null,
    ): SocksHttpsProbeOutcome = runCatching {
        if (targetPort !in setOf(80, 443, 8080, 8443)) {
            val tConnectStart = System.nanoTime()
            val tunnelSock = openSocks5TcpTunnel(socksHost, socksPort, targetHost, targetPort, timeoutMs, onSocketOpened)
            val rttMs = ((System.nanoTime() - tConnectStart) / 1_000_000L).toInt().coerceAtLeast(1)
            tunnelSock.close()
            return SocksHttpsProbeOutcome(rttMs = rttMs, httpStatus = 200)
        }
        val rawSocket = openSocks5TcpTunnel(socksHost, socksPort, targetHost, targetPort, timeoutMs, onSocketOpened)
        if (targetPort == 80 || targetPort == 8080) {
            rawSocket.use { sock ->
                val tStart = System.nanoTime()
                val req = "$method $path HTTP/1.1\r\nHost: $targetHost\r\nConnection: close\r\n\r\n"
                sock.outputStream.write(req.toByteArray(Charsets.US_ASCII))
                sock.outputStream.flush()
                val line = sock.inputStream.bufferedReader().readLine() ?: error("Empty response")
                val rttMs = ((System.nanoTime() - tStart) / 1_000_000L).toInt().coerceAtLeast(1)
                val status = line.split(' ').getOrNull(1)?.toIntOrNull()
                return@use SocksHttpsProbeOutcome(rttMs = rttMs, httpStatus = status)
            }
        }
        val ssl = try {
            val factory = buildSslSocketFactoryWithExtraCa(extraCaCertFile)
            factory.createSocket(rawSocket, targetHost, targetPort, true) as SSLSocket
        } catch (t: Throwable) {
            runCatching { rawSocket.close() }
            throw t
        }
        ssl.use { tlsSock ->
            tlsSock.soTimeout = timeoutMs
            val params = tlsSock.sslParameters
            params.serverNames = listOf(SNIHostName(targetHost))
            params.endpointIdentificationAlgorithm = "HTTPS"
            tlsSock.sslParameters = params
            tlsSock.startHandshake()

            // Measure true single HTTP round-trip (1x RTT) after TCP/TLS setup
            val tStart = System.nanoTime()
            val httpReq = "$method $path HTTP/1.1\r\nHost: $targetHost\r\nUser-Agent: pnifox/2.8\r\nConnection: close\r\n\r\n"
            tlsSock.outputStream.write(httpReq.toByteArray(Charsets.US_ASCII))
            tlsSock.outputStream.flush()

            val line = tlsSock.inputStream.bufferedReader().readLine() ?: error("Empty HTTP response")
            val rttMs = ((System.nanoTime() - tStart) / 1_000_000L).toInt().coerceAtLeast(1)
            val statusCode = line.split(' ').getOrNull(1)?.toIntOrNull() ?: error("Malformed HTTP line: $line")
            SocksHttpsProbeOutcome(rttMs = rttMs, httpStatus = statusCode)
        }
    }.getOrElse { err ->
        SocksHttpsProbeOutcome(rttMs = null, httpStatus = null, errorDetail = err.message ?: "SOCKS5 tunnel error")
    }

    private fun probeSingleHttp204ViaSocks5(
        socksHost: String,
        socksPort: Int,
        targetHost: String,
        targetPort: Int,
        path: String,
        timeoutMs: Int,
        onSocketOpened: ((Socket) -> Unit)? = null,
        extraCaCertFile: File? = null,
    ): Int? {
        val res = probeHttpsViaSocks5(
            socksHost = socksHost,
            socksPort = socksPort,
            targetHost = targetHost,
            targetPort = targetPort,
            path = path,
            timeoutMs = timeoutMs,
            method = "GET",
            onSocketOpened = onSocketOpened,
            extraCaCertFile = extraCaCertFile,
        )
        val status = res.httpStatus ?: return null
        return if (status in 200..299) res.rttMs else null
    }

    private fun buildSslSocketFactoryWithExtraCa(extraCaCertFile: File?): SSLSocketFactory {
        if (extraCaCertFile == null || !extraCaCertFile.isFile || extraCaCertFile.length() <= 0L) {
            return SSLSocketFactory.getDefault() as SSLSocketFactory
        }
        return runCatching {
            val sysTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(null as KeyStore?)
            }
            val sysTm = sysTmf.trustManagers.filterIsInstance<X509TrustManager>().first()

            val extraKs = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
            val cf = CertificateFactory.getInstance("X.509")
            extraCaCertFile.inputStream().buffered().use { input ->
                val certs = cf.generateCertificates(input)
                certs.forEachIndexed { idx, cert ->
                    extraKs.setCertificateEntry("extra_ca_$idx", cert)
                }
            }
            val extraTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
                init(extraKs)
            }
            val extraTm = extraTmf.trustManagers.filterIsInstance<X509TrustManager>().first()

            val combinedTm = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    sysTm.checkClientTrusted(chain, authType)
                }
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                    try {
                        sysTm.checkServerTrusted(chain, authType)
                    } catch (_: Throwable) {
                        extraTm.checkServerTrusted(chain, authType)
                    }
                }
                override fun getAcceptedIssuers(): Array<X509Certificate> =
                    sysTm.acceptedIssuers + extraTm.acceptedIssuers
            }
            val ctx = SSLContext.getInstance("TLS")
            ctx.init(null, arrayOf(combinedTm), null)
            ctx.socketFactory
        }.getOrElse { SSLSocketFactory.getDefault() as SSLSocketFactory }
    }

    fun measureDnsResolverLatencyMs(dns: DnsTunnelSettings, timeoutMs: Int = 3500): Int? = runCatching {
        val raw = dns.resolverAddress.trim()
        if (dns.mode == DnsTunnelMode.DOH || raw.startsWith("https://", ignoreCase = true) || raw.startsWith("http://", ignoreCase = true)) {
            val url = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw/dns-query"
            val res = DnsWireCodec.probeDohWire(dohUrl = url, domain = "google.com", timeoutMs = timeoutMs)
            return@runCatching if (res.isCleanResolved) res.latencyMs else null
        }
        val isTls = raw.startsWith("tls://", ignoreCase = true) || raw.endsWith(":853") || dns.mode == DnsTunnelMode.DOT
        val isQuic = raw.startsWith("quic://", ignoreCase = true)
        val cleaned = raw.removePrefix("quic://").removePrefix("tls://").substringBefore('/')
        val host = cleaned.substringBefore(':')
        val port = cleaned.substringAfter(':', "").toIntOrNull()?.coerceIn(1, 65535)
            ?: if (isTls || isQuic) 853 else 53
        if (isTls || isQuic) {
            val query = DnsWireCodec.buildDnsQuery("google.com", DnsWireCodec.QTYPE_A)
            val expectedTxId = ((query[0].toInt() and 0xFF) shl 8) or (query[1].toInt() and 0xFF)
            val sock = Socket()
            val ssl = try {
                sock.soTimeout = timeoutMs
                sock.connect(InetSocketAddress(host, port), timeoutMs)
                (SSLSocketFactory.getDefault() as SSLSocketFactory)
                    .createSocket(sock, host, port, true) as SSLSocket
            } catch (t: Throwable) {
                runCatching { sock.close() }
                throw t
            }
            return@runCatching ssl.use { tlsSock ->
                tlsSock.soTimeout = timeoutMs
                tlsSock.sslParameters = tlsSock.sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                }
                tlsSock.startHandshake()
                val frame = ByteArray(2 + query.size)
                frame[0] = ((query.size shr 8) and 0xFF).toByte()
                frame[1] = (query.size and 0xFF).toByte()
                System.arraycopy(query, 0, frame, 2, query.size)
                // Measure pure 1x DoT query RTT after TLS handshake is established
                val tStart = System.nanoTime()
                tlsSock.outputStream.write(frame)
                tlsSock.outputStream.flush()
                val lenHdr = ByteArray(2)
                readExact(tlsSock.inputStream, lenHdr)
                val respLen = ((lenHdr[0].toInt() and 0xFF) shl 8) or (lenHdr[1].toInt() and 0xFF)
                check(respLen in 12..4096) { "Invalid DoT DNS frame len=$respLen" }
                val body = ByteArray(respLen)
                readExact(tlsSock.inputStream, body)
                val rttMs = ((System.nanoTime() - tStart) / 1_000_000L).toInt().coerceAtLeast(1)
                val decoded = DnsWireCodec.decodeDnsResponse(body, respLen)
                    ?: error("Unparseable DoT DNS response")
                check(decoded.id == expectedTxId) {
                    "DoT DNS TX ID mismatch: expected=$expectedTxId got=${decoded.id}"
                }
                check(decoded.isSuccessNoError && decoded.anCount > 0) {
                    "DoT error ${DnsWireCodec.rcodeLabel(decoded.rcode)}"
                }
                val firstIp = decoded.firstIpv4
                check(firstIp == null || !DnsWireCodec.isPoisonedOrSinkholeIp(firstIp)) { "Poisoned DoT IP $firstIp" }
                rttMs
            }
        }
        val udpRes = DnsWireCodec.sendUdpDnsQuery(resolverIp = host, domain = "google.com", port = port, timeoutMs = timeoutMs)
        if (udpRes.isCleanResolved) udpRes.latencyMs else null
    }.getOrNull()

    private fun readExact(ins: InputStream, buf: ByteArray) {
        var offset = 0
        while (offset < buf.size) {
            val n = ins.read(buf, offset, buf.size - offset)
            if (n < 0) error("Unexpected EOF")
            offset += n
        }
    }
}
