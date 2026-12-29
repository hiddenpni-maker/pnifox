package ir.pnifox.core.vpn

import okhttp3.Call
import okhttp3.EventListener
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlin.random.Random

/**
 * Shared RFC-1035 / RFC-8484 wire-format DNS codec and strict UDP/DoH probe helpers.
 * Eliminates duplicate packet builders and prevents false-positive DNS/ping passes on
 * SERVFAIL/REFUSED/NXDOMAIN, empty answers, or HTTP 4xx DoH errors.
 */
object DnsWireCodec {

    const val QTYPE_A = 1
    const val QTYPE_NS = 2
    const val QTYPE_TXT = 16

    const val OPERA_API_DOMAIN = "api2.sec-tunnel.com"
    const val OPERA_BOOTSTRAP_DNS_IP_ONLY =
        "https://1.1.1.1/dns-query,https://1.0.0.1/dns-query,https://8.8.8.8/dns-query,https://8.8.4.4/dns-query,https://9.9.9.9/dns-query,tls://1.1.1.1:853,tls://8.8.8.8:853"

    data class DecodedDnsResponse(
        val id: Int,
        val isResponse: Boolean,
        val rcode: Int,
        val qdCount: Int,
        val anCount: Int,
        val nsCount: Int,
        val arCount: Int,
        val answerIpv4s: List<String>,
        val hasAuthorityOrTxtRecord: Boolean,
    ) {
        val firstIpv4: String? get() = answerIpv4s.firstOrNull()
        val isSuccessNoError: Boolean get() = isResponse && rcode == 0
    }

    data class DnsProbeOutcome(
        val latencyMs: Int?,
        val decoded: DecodedDnsResponse?,
        val firstIpv4: String?,
        val isPoisoned: Boolean,
        val errorMessage: String? = null,
    ) {
        val isCleanResolved: Boolean
            get() = latencyMs != null &&
                decoded?.isSuccessNoError == true &&
                !firstIpv4.isNullOrBlank() &&
                !isPoisoned
    }

    fun isPoisonedOrSinkholeIp(ip: String): Boolean {
        val clean = ip.trim()
        if (clean.isEmpty()) return false
        return clean.startsWith("10.10.34.") ||
            clean.startsWith("10.10.35.") ||
            clean.startsWith("10.10.36.") ||
            clean == "0.0.0.0" ||
            clean == "127.0.0.1" ||
            clean == "127.0.0.53" ||
            clean == "::" ||
            clean == "::1"
    }

    fun rcodeLabel(rcode: Int): String = when (rcode) {
        0 -> "NOERROR"
        1 -> "FORMERR"
        2 -> "SERVFAIL"
        3 -> "NXDOMAIN"
        4 -> "NOTIMP"
        5 -> "REFUSED"
        else -> "RCODE=$rcode"
    }

    fun buildDnsQuery(
        domain: String,
        qType: Int = QTYPE_A,
        id: Int = Random.nextInt(1, 0xFFFE),
    ): ByteArray {
        val cleanDomain = domain.trim().trimEnd('.')
        val out = ByteArrayOutputStream(64)
        out.write((id ushr 8) and 0xFF)
        out.write(id and 0xFF)
        out.write(0x01) // Standard query + RD=1
        out.write(0x00)
        out.write(0x00); out.write(0x01) // QDCOUNT = 1
        out.write(0x00); out.write(0x00) // ANCOUNT = 0
        out.write(0x00); out.write(0x00) // NSCOUNT = 0
        out.write(0x00); out.write(0x00) // ARCOUNT = 0
        if (cleanDomain.isNotEmpty()) {
            cleanDomain.split('.').forEach { label ->
                val bytes = label.toByteArray(Charsets.US_ASCII)
                val bounded = bytes.size.coerceAtMost(63)
                out.write(bounded)
                out.write(bytes, 0, bounded)
            }
        }
        out.write(0x00)
        out.write((qType ushr 8) and 0xFF)
        out.write(qType and 0xFF)
        out.write(0x00); out.write(0x01) // QCLASS = IN
        return out.toByteArray()
    }

    fun decodeDnsResponse(buf: ByteArray, len: Int = buf.size): DecodedDnsResponse? {
        if (len < 12 || buf.size < len) return null
        val id = ((buf[0].toInt() and 0xFF) shl 8) or (buf[1].toInt() and 0xFF)
        val flagsHi = buf[2].toInt() and 0xFF
        val flagsLo = buf[3].toInt() and 0xFF
        val isResponse = (flagsHi and 0x80) != 0
        val rcode = flagsLo and 0x0F
        val qdCount = ((buf[4].toInt() and 0xFF) shl 8) or (buf[5].toInt() and 0xFF)
        val anCount = ((buf[6].toInt() and 0xFF) shl 8) or (buf[7].toInt() and 0xFF)
        val nsCount = ((buf[8].toInt() and 0xFF) shl 8) or (buf[9].toInt() and 0xFF)
        val arCount = ((buf[10].toInt() and 0xFF) shl 8) or (buf[11].toInt() and 0xFF)

        var idx = 12
        repeat(qdCount) {
            idx = skipDnsName(buf, len, idx) ?: return DecodedDnsResponse(
                id, isResponse, rcode, qdCount, anCount, nsCount, arCount, emptyList(), false,
            )
            if (idx + 4 > len) {
                return DecodedDnsResponse(
                    id, isResponse, rcode, qdCount, anCount, nsCount, arCount, emptyList(), false,
                )
            }
            idx += 4 // QTYPE + QCLASS
        }

        val ipv4s = mutableListOf<String>()
        var hasAuthorityOrTxt = false
        val totalRr = anCount + nsCount
        repeat(totalRr) { rrIndex ->
            idx = skipDnsName(buf, len, idx) ?: return@repeat
            if (idx + 10 > len) return@repeat
            val type = ((buf[idx].toInt() and 0xFF) shl 8) or (buf[idx + 1].toInt() and 0xFF)
            val clazz = ((buf[idx + 2].toInt() and 0xFF) shl 8) or (buf[idx + 3].toInt() and 0xFF)
            val rdLength = ((buf[idx + 8].toInt() and 0xFF) shl 8) or (buf[idx + 9].toInt() and 0xFF)
            idx += 10
            if (idx + rdLength > len) return@repeat
            val inAnswerSection = rrIndex < anCount
            if (inAnswerSection && type == QTYPE_A && clazz == 1 && rdLength == 4) {
                val ip = "${buf[idx].toInt() and 0xFF}.${buf[idx + 1].toInt() and 0xFF}.${buf[idx + 2].toInt() and 0xFF}.${buf[idx + 3].toInt() and 0xFF}"
                ipv4s += ip
            }
            if ((type == QTYPE_TXT || type == QTYPE_NS || type == 6 /* SOA */) && rdLength > 0) {
                hasAuthorityOrTxt = true
            }
            idx += rdLength
        }

        return DecodedDnsResponse(
            id = id,
            isResponse = isResponse,
            rcode = rcode,
            qdCount = qdCount,
            anCount = anCount,
            nsCount = nsCount,
            arCount = arCount,
            answerIpv4s = ipv4s,
            hasAuthorityOrTxtRecord = hasAuthorityOrTxt,
        )
    }

    private fun skipDnsName(buf: ByteArray, len: Int, startIdx: Int): Int? {
        var idx = startIdx
        var steps = 0
        while (idx < len && steps < 128) {
            steps++
            val b = buf[idx].toInt() and 0xFF
            when {
                b == 0 -> return idx + 1
                (b and 0xC0) == 0xC0 -> return if (idx + 1 < len) idx + 2 else null
                b > 63 -> return null
                else -> idx += b + 1
            }
        }
        return null
    }

    private val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .build()
    }

    fun sendUdpDnsQuery(
        resolverIp: String,
        domain: String,
        qType: Int = QTYPE_A,
        port: Int = 53,
        timeoutMs: Int = 2500,
    ): DnsProbeOutcome {
        val txId = Random.nextInt(1, 0xFFFE)
        val query = buildDnsQuery(domain, qType, txId)
        return runCatching {
            val addr = InetAddress.getByName(resolverIp.substringBefore(':').trim())
            val buf = ByteArray(1500)
            DatagramSocket().use { socket ->
                socket.soTimeout = timeoutMs
                val t0 = System.nanoTime()
                socket.send(DatagramPacket(query, query.size, addr, port))
                while (true) {
                    val rx = DatagramPacket(buf, buf.size)
                    socket.receive(rx)
                    val decodedCandidate = decodeDnsResponse(buf, rx.length)
                    if (decodedCandidate != null && decodedCandidate.id == txId) {
                        val rttMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                        val firstIp = decodedCandidate.firstIpv4
                        val poisoned = firstIp != null && isPoisonedOrSinkholeIp(firstIp)
                        return@use DnsProbeOutcome(
                            latencyMs = if (decodedCandidate.isSuccessNoError) rttMs else null,
                            decoded = decodedCandidate,
                            firstIpv4 = firstIp,
                            isPoisoned = poisoned,
                            errorMessage = if (!decodedCandidate.isSuccessNoError) rcodeLabel(decodedCandidate.rcode) else null,
                        )
                    }
                    if ((System.nanoTime() - t0) / 1_000_000L > timeoutMs) {
                        return@use DnsProbeOutcome(null, null, null, false, "Mismatched DNS TX ID")
                    }
                }
                @Suppress("UNREACHABLE_CODE")
                DnsProbeOutcome(null, null, null, false, "UDP loop exit")
            }
        }.getOrElse { err ->
            DnsProbeOutcome(
                latencyMs = null,
                decoded = null,
                firstIpv4 = null,
                isPoisoned = false,
                errorMessage = err.message ?: "UDP timeout",
            )
        }
    }

    /**
     * Genuine RFC 8484 Wire-Format DNS-over-HTTPS probe using POST application/dns-message.
     * Requires HTTP 2xx, matching TX ID, RCODE == 0 (NOERROR), and non-empty non-sinkhole A record.
     * Uses OkHttp EventListener to record pure 1x HTTP round-trip (requestHeadersStart -> responseHeadersStart)
     * instead of inflating latency with cold TLS handshake time.
     */
    fun probeDohWire(
        dohUrl: String,
        domain: String,
        qType: Int = QTYPE_A,
        timeoutMs: Int = 3500,
        socksProxyPort: Int? = null,
    ): DnsProbeOutcome {
        val txId = Random.nextInt(1, 0xFFFE)
        val wireQuery = buildDnsQuery(domain, qType, txId)
        val dnsMsgMediaType = "application/dns-message".toMediaType()
        var reqHeadersNs = 0L
        var respHeadersNs = 0L

        val clientBuilder = sharedHttpClient.newBuilder()
            .connectTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .writeTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS)
            .eventListener(object : EventListener() {
                override fun requestHeadersStart(call: Call) {
                    reqHeadersNs = System.nanoTime()
                }
                override fun responseHeadersStart(call: Call) {
                    respHeadersNs = System.nanoTime()
                }
            })

        if (socksProxyPort != null && socksProxyPort in 1..65535) {
            clientBuilder.proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksProxyPort)))
        }
        val client = clientBuilder.build()

        return runCatching {
            val wallStart = System.nanoTime()
            val req = Request.Builder()
                .url(dohUrl.trim())
                .post(wireQuery.toRequestBody(dnsMsgMediaType))
                .header("Accept", "application/dns-message")
                .header("Content-Type", "application/dns-message")
                .build()

            client.newCall(req).execute().use { resp ->
                val code = resp.code
                val body = resp.body?.bytes() ?: ByteArray(0)
                val pureHttpMs = if (reqHeadersNs > 0L && respHeadersNs > reqHeadersNs) {
                    ((respHeadersNs - reqHeadersNs) / 1_000_000L).toInt().coerceAtLeast(1)
                } else {
                    ((System.nanoTime() - wallStart) / 1_000_000L).toInt().coerceAtLeast(1)
                }
                if (code !in 200..299) {
                    return@use DnsProbeOutcome(
                        latencyMs = null,
                        decoded = null,
                        firstIpv4 = null,
                        isPoisoned = false,
                        errorMessage = "DoH HTTP $code",
                    )
                }
                val decoded = decodeDnsResponse(body, body.size)
                    ?: return@use DnsProbeOutcome(
                        latencyMs = null,
                        decoded = null,
                        firstIpv4 = null,
                        isPoisoned = false,
                        errorMessage = "Invalid DoH wire body (${body.size}B)",
                    )
                if (decoded.id != txId) {
                    return@use DnsProbeOutcome(
                        latencyMs = null,
                        decoded = decoded,
                        firstIpv4 = null,
                        isPoisoned = false,
                        errorMessage = "DoH DNS TX ID mismatch",
                    )
                }
                val firstIp = decoded.firstIpv4
                val poisoned = firstIp != null && isPoisonedOrSinkholeIp(firstIp)
                DnsProbeOutcome(
                    latencyMs = if (decoded.isSuccessNoError) pureHttpMs else null,
                    decoded = decoded,
                    firstIpv4 = firstIp,
                    isPoisoned = poisoned,
                    errorMessage = if (!decoded.isSuccessNoError) rcodeLabel(decoded.rcode) else null,
                )
            }
        }.getOrElse { err ->
            DnsProbeOutcome(
                latencyMs = null,
                decoded = null,
                firstIpv4 = null,
                isPoisoned = false,
                errorMessage = err.message ?: "DoH connection error",
            )
        }
    }

    /**
     * RFC 7858 DNS-over-TLS probe on TCP port 853 (or custom port) using 2-byte length framing.
     */
    fun probeDotWire(
        resolverHost: String,
        domain: String,
        qType: Int = QTYPE_A,
        port: Int = 853,
        timeoutMs: Int = 3500,
    ): DnsProbeOutcome {
        val cleanHost = resolverHost.trim()
            .removePrefix("tls://")
            .removePrefix("quic://")
            .substringBefore('/')
            .substringBefore(':')
        if (cleanHost.isBlank()) {
            return DnsProbeOutcome(null, null, null, false, "Empty DoT host")
        }
        val txId = Random.nextInt(1, 0xFFFE)
        val wireQuery = buildDnsQuery(domain, qType, txId)
        return runCatching {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            (factory.createSocket() as SSLSocket).use { sock ->
                sock.soTimeout = timeoutMs
                sock.sslParameters = sock.sslParameters.apply {
                    endpointIdentificationAlgorithm = "HTTPS"
                }
                sock.connect(InetSocketAddress(cleanHost, port), timeoutMs)
                sock.startHandshake()
                val out = sock.outputStream
                val framed = ByteArray(wireQuery.size + 2)
                framed[0] = ((wireQuery.size ushr 8) and 0xFF).toByte()
                framed[1] = (wireQuery.size and 0xFF).toByte()
                System.arraycopy(wireQuery, 0, framed, 2, wireQuery.size)
                val t0 = System.nanoTime()
                out.write(framed)
                out.flush()
                val inp = sock.inputStream
                val lenHi = inp.read()
                val lenLo = inp.read()
                if (lenHi < 0 || lenLo < 0) {
                    return@use DnsProbeOutcome(null, null, null, false, "DoT stream closed (EOF)")
                }
                val msgLen = (lenHi shl 8) or lenLo
                if (msgLen < 12 || msgLen > 4096) {
                    return@use DnsProbeOutcome(null, null, null, false, "Invalid DoT length $msgLen")
                }
                val buf = ByteArray(msgLen)
                var readTotal = 0
                while (readTotal < msgLen) {
                    val n = inp.read(buf, readTotal, msgLen - readTotal)
                    if (n <= 0) break
                    readTotal += n
                }
                val rttMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                val decoded = decodeDnsResponse(buf, readTotal)
                    ?: return@use DnsProbeOutcome(null, null, null, false, "Malformed DoT response")
                if (decoded.id != txId) {
                    return@use DnsProbeOutcome(null, decoded, null, false, "DoT DNS TX ID mismatch")
                }
                val firstIp = decoded.firstIpv4
                val poisoned = firstIp != null && isPoisonedOrSinkholeIp(firstIp)
                DnsProbeOutcome(
                    latencyMs = if (decoded.isSuccessNoError) rttMs else null,
                    decoded = decoded,
                    firstIpv4 = firstIp,
                    isPoisoned = poisoned,
                    errorMessage = if (!decoded.isSuccessNoError) rcodeLabel(decoded.rcode) else null,
                )
            }
        }.getOrElse { err ->
            DnsProbeOutcome(
                latencyMs = null,
                decoded = null,
                firstIpv4 = null,
                isPoisoned = false,
                errorMessage = err.message ?: "DoT connection error",
            )
        }
    }

    /**
     * RFC 1035 DNS-over-TCP query tunnelled directly over a local SOCKS5 proxy using a raw
     * RFC 1928 IPv4 handshake. Avoids Android Go/JVM local resolver ([::1]:53) and OEM
     * SocksSocketImpl quirks while bypassing ISP DoH/DNS filtering.
     */
    fun probeTcpDnsViaSocks(
        resolverIp: String,
        domain: String,
        socksProxyPort: Int,
        qType: Int = QTYPE_A,
        port: Int = 53,
        timeoutMs: Int = 2500,
    ): DnsProbeOutcome {
        if (socksProxyPort !in 1..65535) {
            return DnsProbeOutcome(null, null, null, false, "Invalid SOCKS5 port $socksProxyPort")
        }
        val octets = resolverIp.trim().split('.')
        if (octets.size != 4) {
            return DnsProbeOutcome(null, null, null, false, "Invalid IPv4 resolver $resolverIp")
        }
        val ipBytes = ByteArray(4)
        for (i in 0 until 4) {
            val v = octets[i].toIntOrNull() ?: return DnsProbeOutcome(null, null, null, false, "Invalid IPv4 octet")
            if (v !in 0..255) return DnsProbeOutcome(null, null, null, false, "IPv4 octet out of range")
            ipBytes[i] = v.toByte()
        }

        val txId = Random.nextInt(1, 0xFFFE)
        val wireQuery = buildDnsQuery(domain, qType, txId)
        return runCatching {
            Socket().use { sock ->
                sock.soTimeout = timeoutMs
                sock.connect(InetSocketAddress("127.0.0.1", socksProxyPort), minOf(timeoutMs, 1500))
                val out = sock.getOutputStream()
                val inp = sock.getInputStream()

                fun readExact(buf: ByteArray, offset: Int, count: Int): Boolean {
                    var read = 0
                    while (read < count) {
                        val n = inp.read(buf, offset + read, count - read)
                        if (n <= 0) return false
                        read += n
                    }
                    return true
                }

                // SOCKS5 greeting (supports both NO-AUTH and RFC 1929 per-session auth)
                if (!LocalSocksSessionAuth.performClientGreetingAndAuth(inp, out)) {
                    return@use DnsProbeOutcome(null, null, null, false, "SOCKS5 auth/greeting rejected")
                }

                // SOCKS5 CONNECT IPv4
                val connectReq = byteArrayOf(
                    0x05, 0x01, 0x00, 0x01,
                    ipBytes[0], ipBytes[1], ipBytes[2], ipBytes[3],
                    ((port ushr 8) and 0xFF).toByte(), (port and 0xFF).toByte(),
                )
                out.write(connectReq)
                out.flush()

                val repHdr = ByteArray(4)
                if (!readExact(repHdr, 0, 4) || repHdr[0] != 0x05.toByte() || repHdr[1] != 0x00.toByte()) {
                    val code = repHdr[1].toInt() and 0xFF
                    return@use DnsProbeOutcome(null, null, null, false, "SOCKS5 connect failed (rep=$code)")
                }
                val skipLen = when (repHdr[3].toInt() and 0xFF) {
                    1 -> 4 + 2
                    4 -> 16 + 2
                    3 -> {
                        val dLen = inp.read()
                        if (dLen < 0) return@use DnsProbeOutcome(null, null, null, false, "SOCKS5 truncated domain")
                        dLen + 2
                    }
                    else -> return@use DnsProbeOutcome(null, null, null, false, "SOCKS5 unknown ATYP")
                }
                val discard = ByteArray(skipLen)
                if (!readExact(discard, 0, skipLen)) {
                    return@use DnsProbeOutcome(null, null, null, false, "SOCKS5 truncated reply")
                }

                val framed = ByteArray(wireQuery.size + 2)
                framed[0] = ((wireQuery.size ushr 8) and 0xFF).toByte()
                framed[1] = (wireQuery.size and 0xFF).toByte()
                System.arraycopy(wireQuery, 0, framed, 2, wireQuery.size)

                val t0 = System.nanoTime()
                out.write(framed)
                out.flush()

                val lenHdr = ByteArray(2)
                if (!readExact(lenHdr, 0, 2)) {
                    return@use DnsProbeOutcome(null, null, null, false, "TCP DNS EOF")
                }
                val msgLen = ((lenHdr[0].toInt() and 0xFF) shl 8) or (lenHdr[1].toInt() and 0xFF)
                if (msgLen < 12 || msgLen > 4096) {
                    return@use DnsProbeOutcome(null, null, null, false, "Invalid TCP DNS length $msgLen")
                }
                val respBuf = ByteArray(msgLen)
                if (!readExact(respBuf, 0, msgLen)) {
                    return@use DnsProbeOutcome(null, null, null, false, "Truncated TCP DNS body")
                }
                val rttMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                val decoded = decodeDnsResponse(respBuf, msgLen)
                    ?: return@use DnsProbeOutcome(null, null, null, false, "Malformed TCP DNS response")
                if (decoded.id != txId) {
                    return@use DnsProbeOutcome(null, decoded, null, false, "Mismatched DNS TX ID")
                }
                val firstIp = decoded.firstIpv4
                val poisoned = firstIp != null && isPoisonedOrSinkholeIp(firstIp)
                DnsProbeOutcome(
                    latencyMs = if (decoded.isSuccessNoError) rttMs else null,
                    decoded = decoded,
                    firstIpv4 = firstIp,
                    isPoisoned = poisoned,
                    errorMessage = if (!decoded.isSuccessNoError) rcodeLabel(decoded.rcode) else null,
                )
            }
        }.getOrElse { err ->
            DnsProbeOutcome(
                latencyMs = null,
                decoded = null,
                firstIpv4 = null,
                isPoisoned = false,
                errorMessage = err.message ?: "TCP DNS over SOCKS5 failed",
            )
        }
    }

    /**
     * Resolves a clean (non-sinkhole) IPv4 for [domain] by tunnelling DNS-over-TCP and
     * IP-literal RFC 8484 DoH through already-running local SOCKS5 tunnels (e.g. WARP FastLane
     * then Psiphon CleanExit).
     */
    fun resolveCleanIpv4ViaTunnels(
        domain: String,
        socksPorts: List<Int>,
        timeoutMs: Int = 2500,
    ): String? {
        for (port in socksPorts.distinct()) {
            if (port !in 1..65535) continue
            val attempts = listOf(
                { probeTcpDnsViaSocks("1.1.1.1", domain, socksProxyPort = port, timeoutMs = timeoutMs) },
                { probeDohWire("https://1.1.1.1/dns-query", domain, timeoutMs = timeoutMs, socksProxyPort = port) },
                { probeDohWire("https://8.8.8.8/dns-query", domain, timeoutMs = timeoutMs, socksProxyPort = port) },
                { probeTcpDnsViaSocks("8.8.8.8", domain, socksProxyPort = port, timeoutMs = timeoutMs) },
            )
            for (attempt in attempts) {
                val outcome = runCatching { attempt() }.getOrNull()
                if (outcome != null && outcome.isCleanResolved && !outcome.firstIpv4.isNullOrBlank()) {
                    return outcome.firstIpv4
                }
            }
        }
        return null
    }

    /**
     * Resolves a clean (non-poisoned) IPv4 for [domain] directly over encrypted IP-literal
     * DoH / DoT providers (Cloudflare 1.1.1.1 / 1.0.0.1, Quad9 9.9.9.9, then Google 8.8.8.8)
     * so ISPs that reset Google DoH (8.8.8.8:443) or poison UDP/53 cannot block bootstrap lookups.
     */
    fun resolveCleanIpv4Direct(
        domain: String,
        timeoutMs: Int = 2500,
    ): String? {
        val trimmed = domain.trim()
        if (trimmed.isBlank()) return null
        if (Regex("^\\d{1,3}(\\.\\d{1,3}){3}$").matches(trimmed)) return trimmed
        val attempts = listOf(
            { probeDohWire("https://1.1.1.1/dns-query", trimmed, timeoutMs = timeoutMs) },
            { probeDohWire("https://1.0.0.1/dns-query", trimmed, timeoutMs = timeoutMs) },
            { probeDohWire("https://9.9.9.9/dns-query", trimmed, timeoutMs = timeoutMs) },
            { probeDotWire("1.1.1.1", trimmed, timeoutMs = timeoutMs) },
            { probeDohWire("https://8.8.8.8/dns-query", trimmed, timeoutMs = timeoutMs) },
        )
        for (attempt in attempts) {
            val outcome = runCatching { attempt() }.getOrNull()
            if (outcome != null && outcome.isCleanResolved && !outcome.firstIpv4.isNullOrBlank()) {
                return outcome.firstIpv4
            }
        }
        return null
    }
}
