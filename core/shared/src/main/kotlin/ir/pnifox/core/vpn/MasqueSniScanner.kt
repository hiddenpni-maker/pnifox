package ir.pnifox.core.vpn

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

enum class MasqueProbeTransport {
    HTTP2,
    HTTP3,
}

data class MasqueSniProbeResult(
    val sni: String,
    val reachable: Boolean,
    val latencyMs: Int?,
    val endpointUsed: String = "",
    val error: String? = null,
    val tlsOnlyReachable: Boolean = false,
    val supportsConnectProtocol: Boolean = false,
    val postHandshakeStable: Boolean = false,
    val statusLabelEn: String = if (reachable) "MASQUE OK" else "Blocked",
    val statusLabelFa: String = if (reachable) "تایید واقعی MASQUE" else "مسدود",
    val transport: MasqueProbeTransport = MasqueProbeTransport.HTTP2,
    val connectStatusCode: Int? = null,
)

/**
 * Live Transport-Aware MASQUE SNI Probe (HTTP/2 Extended CONNECT + HTTP/3 QUIC v1 Initial).
 *
 * Static H2/H3 SNI lists are inherently unreliable because:
 * 1) Iranian ISP DPI rules differ per operator AND per transport (TCP/443 vs UDP/QUIC) and change over time.
 * 2) On HTTP/2, an SNI can pass TLS 1.3 + H2 PING yet still fail actual MASQUE Extended CONNECT
 *    (`:method=CONNECT, :protocol=connect-ip`) with HTTP 500/502/503 or 421 at Cloudflare's edge.
 *
 * Therefore this scanner probes the EXACT active transport live:
 * - HTTP/2 (TCP/443):
 *   1) TCP + TLS 1.3 + ALPN=h2 with candidate SNI
 *   2) HTTP/2 Client Preface + SETTINGS + PING #1
 *   3) Server SETTINGS (RFC 8441 SETTINGS_ENABLE_CONNECT_PROTOCOL 0x0008 == 1) + PING #1 ACK
 *   4) 120ms anti-DPI delay + PING #2 + PING #2 ACK
 *   5) Real RFC 8441 Extended CONNECT (`connect-ip`) HEADERS probe on Stream 1 -> verifies `:status`
 *      is handled by MASQUE (200/400/401/403) and rejects 5xx / 421 / RST_STREAM edge failures.
 * - HTTP/3 (QUIC/UDP):
 *   Sends a real RFC 9000 / RFC 9001 encrypted QUIC v1 Initial UDP datagram (1200 bytes) carrying
 *   a TLS 1.3 ClientHello with the candidate SNI and ALPN="h3" to Cloudflare MASQUE UDP endpoints
 *   (IPv4 & IPv6) and verifies a real QUIC Long Header server response (Initial / Retry / VN).
 */
object MasqueSniScanner {
    const val DEFAULT_SNI: String = "grok.com"

    private val H2_CLIENT_PREFACE = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray(Charsets.US_ASCII)
    private val H2_EMPTY_SETTINGS = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00)
    private val H2_SETTINGS_ACK = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x01, 0x00, 0x00, 0x00, 0x00)
    private val PING_PAYLOAD_1 = "PNIFOX01".toByteArray(Charsets.US_ASCII)
    private val PING_PAYLOAD_2 = "PNIFOX02".toByteArray(Charsets.US_ASCII)

    private const val FRAME_HEADERS = 0x01
    private const val FRAME_RST_STREAM = 0x03
    private const val FRAME_SETTINGS = 0x04
    private const val FRAME_PING = 0x06
    private const val FRAME_GOAWAY = 0x07
    private const val FLAG_ACK = 0x01
    private const val FLAG_END_STREAM = 0x01
    private const val FLAG_END_HEADERS = 0x04
    private const val FLAG_PADDED = 0x08
    private const val FLAG_PRIORITY = 0x20
    private const val SETTING_ENABLE_CONNECT_PROTOCOL = 0x0008

    // RFC 9001 Section 5.2 QUIC v1 Initial Salt
    private val QUIC_V1_INITIAL_SALT = byteArrayOf(
        0x38.toByte(), 0x76.toByte(), 0x2c.toByte(), 0xf7.toByte(),
        0xf5.toByte(), 0x59.toByte(), 0x34.toByte(), 0xb3.toByte(),
        0x4d.toByte(), 0x17.toByte(), 0x9a.toByte(), 0xe6.toByte(),
        0xa4.toByte(), 0xc8.toByte(), 0x0c.toByte(), 0xad.toByte(),
        0xcc.toByte(), 0xbb.toByte(), 0x7f.toByte(), 0x0a.toByte(),
    )

    private val secureRandom = SecureRandom()

    val defaultSniCandidates: List<String> = listOf(
        "grok.com",
        "chess.com",
        "chatgpt.com",
        "hcaptcha.com",
        "challenges.cloudflare.com",
        "cdnjs.cloudflare.com",
        "speed.cloudflare.com",
        "speedtest.net",
        "npmjs.com",
        "github.com",
        "sciencedirect.com",
        "elsevier.com",
        "researchgate.net",
        "sourceforge.net",
        "scopus.com",
        "tandfonline.com",
        "hyundai.com",
        "verizon.com",
        "yahoo.com",
        "tgju.org",
        "speedtest.org",
        "qaraati.ir",
        "iranva.ir",
    )

    /** Quick-select SNI pool shown before live scanning (transport-agnostic; verified live via Auto-Test). */
    val quickSniSuggestions: List<String> = listOf(
        "chess.com",
        "chatgpt.com",
        "sciencedirect.com",
        "hcaptcha.com",
        "challenges.cloudflare.com",
        "cdnjs.cloudflare.com",
        "speed.cloudflare.com",
        "elsevier.com",
        "researchgate.net",
        "github.com",
        "grok.com",
    )

    val defaultMasqueEndpoints: List<String> = listOf(
        "162.159.198.2",
        "162.159.199.2",
        "162.159.198.1",
        "162.159.197.1",
        "162.159.193.1",
    )

    val defaultMasqueQuicEndpoints: List<Pair<String, Int>> = listOf(
        "162.159.199.1" to 443,
        "162.159.199.2" to 4500,
        "162.159.199.2" to 500,
        "162.159.198.2" to 1701,
        "162.159.198.2" to 443,
        "162.159.198.2" to 4500,
        "162.159.199.2" to 443,
        "162.159.198.1" to 500,
        "162.159.197.1" to 443,
        "2606:4700:103::1" to 443,
        "2606:4700:103::1" to 500,
    )

    private val diagnosticSslFactory: SSLSocketFactory by lazy {
        val trustAll = arrayOf<TrustManager>(
            object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>?, authType: String?) = Unit
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            },
        )
        runCatching {
            SSLContext.getInstance("TLS").apply {
                init(null, trustAll, SecureRandom())
            }.socketFactory
        }.getOrElse {
            SSLSocketFactory.getDefault() as SSLSocketFactory
        }
    }

    fun normalizeSni(raw: String): String {
        var host = raw.trim()
        val schemeIdx = host.indexOf("://")
        if (schemeIdx >= 0) {
            host = host.substring(schemeIdx + 3)
        }
        host = host.substringBefore('/').substringBefore('?').substringBefore('#')
        host = host.substringAfterLast('@').trim()
        // Reject bracketed IPv6 or literal IPv6 addresses as SNI hostnames (RFC 6066 disallows IP literals)
        if (host.startsWith('[') || host.count { it == ':' } > 1) return ""
        host = host.substringBefore(':').trim().trimEnd('.').lowercase()
        if (host.isBlank() || host.length > 253 || !host.contains('.')) return ""
        val labels = host.split('.')
        if (labels.any { label ->
                label.isEmpty() || label.length > 63 ||
                    label.startsWith('-') || label.endsWith('-') ||
                    label.any { c -> !((c in 'a'..'z') || (c in '0'..'9') || c == '-') }
            }
        ) {
            return ""
        }
        return host
    }

    fun buildCandidates(
        currentSni: String = "",
        extraSnis: List<String> = emptyList(),
    ): List<String> {
        val combined = buildList {
            val cur = normalizeSni(currentSni)
            if (cur.isNotBlank()) add(cur)
            extraSnis.map(::normalizeSni).filter { it.isNotBlank() }.forEach(::add)
            addAll(defaultSniCandidates)
        }
        return combined.distinct()
    }

    /**
     * Parses an RFC 9113 HTTP/2 SETTINGS frame payload (6-byte entries: 16-bit ID + 32-bit value)
     * and returns true if RFC 8441 SETTINGS_ENABLE_CONNECT_PROTOCOL (0x0008) is set to 1.
     */
    fun parseSettingsEnableConnectProtocol(payload: ByteArray): Boolean {
        if (payload.size < 6 || payload.size % 6 != 0) return false
        var offset = 0
        while (offset + 6 <= payload.size) {
            val id = ((payload[offset].toInt() and 0xFF) shl 8) or
                (payload[offset + 1].toInt() and 0xFF)
            val value = ((payload[offset + 2].toLong() and 0xFF) shl 24) or
                ((payload[offset + 3].toLong() and 0xFF) shl 16) or
                ((payload[offset + 4].toLong() and 0xFF) shl 8) or
                (payload[offset + 5].toLong() and 0xFF)
            if (id == SETTING_ENABLE_CONNECT_PROTOCOL && value == 1L) {
                return true
            }
            offset += 6
        }
        return false
    }

    /**
     * Builds an RFC 8441 Extended CONNECT (`connect-ip`) HTTP/2 HEADERS frame on Stream 1.
     * Uses literal without indexing (no dynamic table mutation) and END_HEADERS only (never END_STREAM).
     */
    internal fun buildConnectIpHeadersFrame(authority: String = "cloudflareaccess.com"): ByteArray {
        val hpack = ByteArrayOutputStream()
        fun writeAsciiString(s: String) {
            val bytes = s.toByteArray(Charsets.US_ASCII)
            require(bytes.size < 127) { "HPACK short literal exceeded" }
            hpack.write(bytes.size)
            hpack.write(bytes)
        }
        // :method = CONNECT (static index 2, literal without indexing: 0x02)
        hpack.write(0x02)
        writeAsciiString("CONNECT")
        // :protocol = connect-ip (literal without indexing, new name: 0x00)
        hpack.write(0x00)
        writeAsciiString(":protocol")
        writeAsciiString("connect-ip")
        // :scheme = https (static index 7, indexed: 0x87)
        hpack.write(0x87)
        // :authority = <authority> (static index 1, literal without indexing: 0x01)
        hpack.write(0x01)
        writeAsciiString(authority)
        // :path = / (static index 4, indexed: 0x84)
        hpack.write(0x84)

        val payload = hpack.toByteArray()
        val frame = ByteArray(9 + payload.size)
        frame[0] = ((payload.size ushr 16) and 0xFF).toByte()
        frame[1] = ((payload.size ushr 8) and 0xFF).toByte()
        frame[2] = (payload.size and 0xFF).toByte()
        frame[3] = FRAME_HEADERS.toByte()
        frame[4] = FLAG_END_HEADERS.toByte()
        // Stream ID = 1
        frame[8] = 0x01
        System.arraycopy(payload, 0, frame, 9, payload.size)
        return frame
    }

    /**
     * Builds a standard HTTP/2 GET / HEADERS frame on Stream 1 (END_STREAM | END_HEADERS).
     * Used when Cloudflare MASQUE edge advertises SETTINGS_ENABLE_CONNECT_PROTOCOL=0 to anonymous
     * (non-mTLS) probe connections, avoiding an RFC 8441 Section 3 PROTOCOL_ERROR disconnect while
     * still verifying full post-handshake HTTP/2 stream round-trip health.
     */
    internal fun buildH2GetProbeHeadersFrame(authority: String = "cloudflareaccess.com"): ByteArray {
        val hpack = ByteArrayOutputStream()
        fun writeAsciiString(s: String) {
            val bytes = s.toByteArray(Charsets.US_ASCII)
            require(bytes.size < 127) { "HPACK short literal exceeded" }
            hpack.write(bytes.size)
            hpack.write(bytes)
        }
        // :method = GET (static index 2, indexed: 0x82)
        hpack.write(0x82)
        // :scheme = https (static index 7, indexed: 0x87)
        hpack.write(0x87)
        // :authority = <authority> (static index 1, literal without indexing: 0x01)
        hpack.write(0x01)
        writeAsciiString(authority)
        // :path = / (static index 4, indexed: 0x84)
        hpack.write(0x84)

        val payload = hpack.toByteArray()
        val frame = ByteArray(9 + payload.size)
        frame[0] = ((payload.size ushr 16) and 0xFF).toByte()
        frame[1] = ((payload.size ushr 8) and 0xFF).toByte()
        frame[2] = (payload.size and 0xFF).toByte()
        frame[3] = FRAME_HEADERS.toByte()
        frame[4] = (FLAG_END_STREAM or FLAG_END_HEADERS).toByte()
        // Stream ID = 1
        frame[8] = 0x01
        System.arraycopy(payload, 0, frame, 9, payload.size)
        return frame
    }

    /**
     * Decodes the `:status` HTTP status code from the start of an HTTP/2 HEADERS frame payload.
     * Supports RFC 7541 indexed static table entries, raw ASCII literals, and Huffman-encoded digits.
     */
    internal fun parseH2ResponseStatusCode(flags: Int, payload: ByteArray): Int? {
        if (payload.isEmpty()) return null
        var offset = 0
        var end = payload.size
        if ((flags and FLAG_PADDED) != 0) {
            val padLen = payload[offset].toInt() and 0xFF
            offset += 1
            end -= padLen
        }
        if ((flags and FLAG_PRIORITY) != 0) {
            offset += 5
        }
        if (offset >= end) return null

        val first = payload[offset].toInt() and 0xFF
        // Case 1: Indexed Header Field (1xxxxxxx)
        if ((first and 0x80) != 0) {
            val index = first and 0x7F
            return when (index) {
                8 -> 200
                9 -> 204
                10 -> 206
                11 -> 304
                12 -> 400
                13 -> 404
                14 -> 500
                else -> null
            }
        }

        // Case 2: Literal Header Field with Indexed Name (:status is static index 8..14)
        val nameIndex = when {
            (first and 0xC0) == 0x40 -> first and 0x3F // Incremental indexing
            (first and 0xF0) == 0x00 -> first and 0x0F // Without indexing
            (first and 0xF0) == 0x10 -> first and 0x0F // Never indexed
            else -> return null
        }
        offset += 1
        if (nameIndex == 0) {
            // New name literal: read name string and ensure it equals ":status"
            if (offset >= end) return null
            val nameLenByte = payload[offset].toInt() and 0xFF
            val nameHuffman = (nameLenByte and 0x80) != 0
            val nameLen = nameLenByte and 0x7F
            offset += 1
            if (offset + nameLen > end || nameHuffman) return null
            val name = String(payload, offset, nameLen, Charsets.US_ASCII)
            offset += nameLen
            if (name != ":status") return null
        } else if (nameIndex !in 8..14) {
            return null
        }

        if (offset >= end) return null
        val valLenByte = payload[offset].toInt() and 0xFF
        val isHuffman = (valLenByte and 0x80) != 0
        val valLen = valLenByte and 0x7F
        offset += 1
        if (valLen == 0 || offset + valLen > end) return null

        val valueBytes = payload.copyOfRange(offset, offset + valLen)
        val statusStr = if (isHuffman) {
            decodeHpackHuffmanDigits(valueBytes) ?: return null
        } else {
            String(valueBytes, Charsets.US_ASCII)
        }
        return statusStr.toIntOrNull()?.takeIf { it in 100..599 }
    }

    /**
     * Decodes RFC 7541 Appendix B Huffman-encoded ASCII digits ('0'..'9') for HTTP `:status` values.
     * Codes: '0'=00000(5), '1'=00001(5), '2'=00010(5), '3'=011000(6) .. '9'=011110(6).
     */
    internal fun decodeHpackHuffmanDigits(bytes: ByteArray): String? {
        val sb = StringBuilder(4)
        var acc = 0
        var bits = 0
        for (b in bytes) {
            acc = (acc shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                val top5 = (acc ushr (bits - 5)) and 0x1F
                if (top5 <= 2) {
                    sb.append(('0'.code + top5).toChar())
                    bits -= 5
                    acc = acc and ((1 shl bits) - 1)
                } else if (bits >= 6) {
                    val top6 = (acc ushr (bits - 6)) and 0x3F
                    if (top6 in 0x18..0x1E) {
                        sb.append(('3'.code + (top6 - 0x18)).toChar())
                        bits -= 6
                        acc = acc and ((1 shl bits) - 1)
                    } else {
                        // Must be EOS padding (all 1s)
                        val mask = (1 shl bits) - 1
                        return if (bits <= 7 && (acc and mask) == mask) sb.toString() else null
                    }
                } else {
                    break
                }
            }
        }
        if (bits > 0) {
            val mask = (1 shl bits) - 1
            if (bits > 7 || (acc and mask) != mask) return null
        }
        return sb.toString().takeIf { it.isNotEmpty() }
    }

    /**
     * Returns true if the HTTP `:status` returned to an unauthenticated Extended CONNECT (`connect-ip`)
     * request proves the SNI reached Cloudflare's real MASQUE handler (200/400/401/403) rather than
     * getting rejected by the edge with 5xx / 421.
     */
    internal fun isMasqueConnectStatusAccepted(statusCode: Int): Boolean =
        statusCode == 200 || statusCode == 400 || statusCode == 401 || statusCode == 403

    /**
     * Returns true if the Stream 1 HTTP `:status` proves the SNI reached Cloudflare's real MASQUE
     * HTTP/2 edge cleanly. When Extended CONNECT was sent (server advertised ENABLE_CONNECT_PROTOCOL=1),
     * accepts 200/400/401/403; when an anonymous GET probe was sent (server advertised 0 without mTLS),
     * also accepts 404/405 while still rejecting 421 Misdirected Request and 5xx edge errors.
     */
    internal fun isMasqueH2ProbeStatusAccepted(statusCode: Int, usedConnectIp: Boolean): Boolean =
        if (usedConnectIp) {
            isMasqueConnectStatusAccepted(statusCode)
        } else {
            statusCode == 200 || statusCode == 400 || statusCode == 401 ||
                statusCode == 403 || statusCode == 404 || statusCode == 405
        }

    suspend fun scanBestSnis(
        endpointIp: String = "",
        endpointPort: Int = 443,
        currentSni: String = "",
        extraSnis: List<String> = emptyList(),
        timeoutMs: Int = 2600,
        transport: MasqueProbeTransport = MasqueProbeTransport.HTTP2,
    ): List<MasqueSniProbeResult> = withContext(Dispatchers.IO) {
        val candidates = buildCandidates(currentSni = currentSni, extraSnis = extraSnis)
        val sem = Semaphore(6)

        if (transport == MasqueProbeTransport.HTTP3) {
            val probeSni = normalizeSni(currentSni).ifBlank { DEFAULT_SNI }
            val (targetIp, targetPort) = resolveQuicTarget(
                endpointIp = endpointIp,
                endpointPort = endpointPort,
                probeSni = probeSni,
                timeoutMs = minOf(1200, timeoutMs),
            )
            val rawResults = coroutineScope {
                candidates.map { sni ->
                    async {
                        sem.withPermit {
                            probeSingleSniQuic(
                                endpointIp = targetIp,
                                endpointPort = targetPort,
                                sni = sni,
                                timeoutMs = timeoutMs,
                            )
                        }
                    }
                }.awaitAll()
            }
            return@withContext rawResults.sortedWith(
                compareByDescending<MasqueSniProbeResult> { it.reachable }
                    .thenBy { if (it.reachable) (it.latencyMs ?: Int.MAX_VALUE) else Int.MAX_VALUE }
                    .thenBy { it.sni },
            )
        }

        // Cloudflare MASQUE HTTP/2 over TCP listens on 443/8443/8095; UDP-only ports (500/4500/1701/2408/4443) must use 443.
        val requestedPort = endpointPort.takeIf { it in setOf(443, 8443, 8095) } ?: 443
        val cleanEndpoint = endpointIp.trim().removePrefix("[").removeSuffix("]")
        val resolvedCandidateIp = if (cleanEndpoint.isNotBlank()) {
            val isLiteralIp = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""").matches(cleanEndpoint) ||
                cleanEndpoint.count { it == ':' } >= 2
            if (isLiteralIp) {
                cleanEndpoint
            } else {
                runCatching { InetAddress.getByName(cleanEndpoint).hostAddress }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
        } else {
            null
        }
        val (targetIp, port) = if (resolvedCandidateIp != null) {
            val tcpCheckTimeout = minOf(1200, timeoutMs)
            val requestedOk = runCatching {
                Socket().use { s -> s.connect(InetSocketAddress(resolvedCandidateIp, requestedPort), tcpCheckTimeout) }
                true
            }.getOrDefault(false)
            when {
                requestedOk -> resolvedCandidateIp to requestedPort
                requestedPort != 443 && runCatching {
                    Socket().use { s -> s.connect(InetSocketAddress(resolvedCandidateIp, 443), tcpCheckTimeout) }
                    true
                }.getOrDefault(false) -> resolvedCandidateIp to 443
                else -> (pickReachableMasqueEndpoint(port = 443, timeoutMs = tcpCheckTimeout) ?: resolvedCandidateIp) to 443
            }
        } else {
            val picked = pickReachableMasqueEndpoint(port = requestedPort, timeoutMs = minOf(1200, timeoutMs))
                ?: defaultMasqueEndpoints.first()
            picked to requestedPort
        }

        val rawResults = coroutineScope {
            candidates.map { sni ->
                async {
                    sem.withPermit {
                        probeSingleSniH2(
                            endpointIp = targetIp,
                            endpointPort = port,
                            sni = sni,
                            timeoutMs = timeoutMs,
                        )
                    }
                }
            }.awaitAll()
        }

        rawResults.sortedWith(
            compareByDescending<MasqueSniProbeResult> { it.reachable }
                .thenByDescending { if (it.reachable) it.supportsConnectProtocol else false }
                .thenBy { if (it.reachable) (it.latencyMs ?: Int.MAX_VALUE) else Int.MAX_VALUE }
                .thenByDescending { it.tlsOnlyReachable }
                .thenBy { it.latencyMs ?: Int.MAX_VALUE },
        )
    }

    private suspend fun pickReachableMasqueEndpoint(
        port: Int,
        timeoutMs: Int,
    ): String? = coroutineScope {
        defaultMasqueEndpoints.map { ip ->
            async(Dispatchers.IO) {
                val ms = runCatching {
                    val t0 = System.nanoTime()
                    Socket().use { s -> s.connect(InetSocketAddress(ip, port), timeoutMs) }
                    ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                }.getOrNull()
                if (ms != null) ip to ms else null
            }
        }.awaitAll().filterNotNull().minByOrNull { it.second }?.first
    }

    private suspend fun resolveQuicTarget(
        endpointIp: String,
        endpointPort: Int,
        probeSni: String = DEFAULT_SNI,
        timeoutMs: Int,
    ): Pair<String, Int> {
        val cleanEndpoint = endpointIp.trim().removePrefix("[").removeSuffix("]")
        val port = endpointPort.takeIf { it in 1..65535 } ?: 443
        val savedIp = if (cleanEndpoint.isNotBlank()) {
            val isLiteralIp = Regex("""^\d{1,3}(?:\.\d{1,3}){3}$""").matches(cleanEndpoint) ||
                cleanEndpoint.count { it == ':' } >= 2
            if (isLiteralIp) {
                cleanEndpoint
            } else {
                runCatching { InetAddress.getByName(cleanEndpoint).hostAddress }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }
        } else {
            null
        }
        val fallbackProbeSni = if (probeSni.equals("speedtest.org", ignoreCase = true)) "scopus.com" else "speedtest.org"
        // If user has a saved endpoint IP/port, verify it actually responds to QUIC first;
        // if that specific port (e.g. 8095) is blocked on the current ISP, auto-fallback to 443/4500/500/1701 or default live edges.
        if (savedIp != null) {
            val savedCandidates = buildList {
                add(savedIp to port)
                for (altPort in listOf(443, 4500, 500, 1701)) {
                    if (altPort != port) add(savedIp to altPort)
                }
            }
            for (candidateSni in listOf(probeSni, fallbackProbeSni)) {
                val savedMatches = coroutineScope {
                    savedCandidates.map { (ip, p) ->
                        async(Dispatchers.IO) {
                            val res = probeSingleSniQuic(ip, p, candidateSni, timeoutMs = timeoutMs)
                            if (res.reachable && res.latencyMs != null) (ip to p) to res.latencyMs else null
                        }
                    }.awaitAll().filterNotNull()
                }
                // Prefer exact saved (ip, port) when reachable; otherwise fastest reachable port on saved IP.
                savedMatches.firstOrNull { it.first == (savedIp to port) }?.let { return it.first }
                savedMatches.minByOrNull { it.second }?.let { return it.first }
            }
        }
        // Probe default IPv4 & IPv6 MASQUE QUIC endpoints in parallel to find a live UDP path on this ISP.
        // Try both the user's current/default SNI and a clean fallback SNI so a single blocked SNI doesn't hide a working edge.
        for (candidateSni in listOf(probeSni, fallbackProbeSni)) {
            val best = coroutineScope {
                defaultMasqueQuicEndpoints.map { (ip, p) ->
                    async(Dispatchers.IO) {
                        val res = probeSingleSniQuic(ip, p, candidateSni, timeoutMs = timeoutMs)
                        if (res.reachable && res.latencyMs != null) (ip to p) to res.latencyMs else null
                    }
                }.awaitAll().filterNotNull().minByOrNull { it.second }?.first
            }
            if (best != null) return best
        }
        return savedIp?.let { it to port } ?: defaultMasqueQuicEndpoints.first()
    }

    private fun buildPingFrame(payload: ByteArray, isAck: Boolean = false): ByteArray {
        val frame = ByteArray(9 + 8)
        frame[2] = 0x08 // length = 8
        frame[3] = FRAME_PING.toByte()
        frame[4] = if (isAck) FLAG_ACK.toByte() else 0x00
        System.arraycopy(payload, 0, frame, 9, 8)
        return frame
    }

    private fun writeH2(out: OutputStream, vararg chunks: ByteArray) {
        for (c in chunks) out.write(c)
        out.flush()
    }

    private data class H2Frame(val type: Int, val flags: Int, val streamId: Int, val payload: ByteArray)

    private fun readH2Frame(input: DataInputStream): H2Frame {
        val hdr = ByteArray(9)
        input.readFully(hdr)
        val len = ((hdr[0].toInt() and 0xFF) shl 16) or
            ((hdr[1].toInt() and 0xFF) shl 8) or
            (hdr[2].toInt() and 0xFF)
        val type = hdr[3].toInt() and 0xFF
        val flags = hdr[4].toInt() and 0xFF
        val streamId = ((hdr[5].toInt() and 0x7F) shl 24) or
            ((hdr[6].toInt() and 0xFF) shl 16) or
            ((hdr[7].toInt() and 0xFF) shl 8) or
            (hdr[8].toInt() and 0xFF)
        if (len > 65536) {
            throw IllegalStateException("Oversized H2 frame: $len")
        }
        val payload = ByteArray(len)
        if (len > 0) input.readFully(payload)
        return H2Frame(type, flags, streamId, payload)
    }

    private suspend fun probeSingleSniH2(
        endpointIp: String,
        endpointPort: Int,
        sni: String,
        timeoutMs: Int,
    ): MasqueSniProbeResult {
        val rawSocket = Socket()
        val formattedEndpoint = if (endpointIp.contains(':')) "[$endpointIp]:$endpointPort" else "$endpointIp:$endpointPort"
        var tlsPassed = false
        var tlsRttMs: Int? = null
        val probeStartNs = System.nanoTime()
        return try {
            rawSocket.tcpNoDelay = true
            rawSocket.soTimeout = timeoutMs
            rawSocket.connect(InetSocketAddress(endpointIp, endpointPort), minOf(1200, timeoutMs))
            val sslSocket = diagnosticSslFactory.createSocket(rawSocket, sni, endpointPort, true) as SSLSocket
            sslSocket.use { sock ->
                sock.soTimeout = timeoutMs
                // Stage 1: Enforce TLSv1.3 (required by Cloudflare MASQUE) when supported by platform
                val supported = sock.supportedProtocols.toSet()
                if ("TLSv1.3" in supported) {
                    sock.enabledProtocols = arrayOf("TLSv1.3")
                }
                val params = sock.sslParameters
                params.serverNames = listOf(SNIHostName(sni))
                // Set ALPN=h2 safely via reflection (compatible with Android API 24-28 and JVM)
                runCatching {
                    params.javaClass
                        .getMethod("setApplicationProtocols", Array<String>::class.java)
                        .invoke(params, arrayOf("h2"))
                }
                sock.sslParameters = params

                val tTls0 = System.nanoTime()
                sock.startHandshake()
                tlsRttMs = ((System.nanoTime() - tTls0) / 1_000_000L).toInt().coerceAtLeast(1)
                tlsPassed = true

                // Verify ALPN negotiated to h2 (if API available)
                val negotiatedAlpn = runCatching {
                    sock.javaClass.getMethod("getApplicationProtocol").invoke(sock) as? String
                }.getOrNull()
                if (!negotiatedAlpn.isNullOrBlank() && negotiatedAlpn != "h2") {
                    return MasqueSniProbeResult(
                        sni = sni,
                        reachable = false,
                        latencyMs = tlsRttMs,
                        endpointUsed = formattedEndpoint,
                        error = "ALPN=$negotiatedAlpn",
                        tlsOnlyReachable = true,
                        statusLabelEn = "TLS only (no h2)",
                        statusLabelFa = "فقط TLS (بدون H2)",
                        transport = MasqueProbeTransport.HTTP2,
                    )
                }

                // Stage 2: Send real HTTP/2 Client Preface + SETTINGS + PING #1 with hard wall-clock deadline
                val deadlineNs = maxOf(
                    probeStartNs + (timeoutMs.toLong() * 1_600_000L),
                    System.nanoTime() + minOf(timeoutMs.toLong(), 1800L) * 1_000_000L,
                )
                fun applyRemainingTimeout() {
                    val remMs = ((deadlineNs - System.nanoTime()) / 1_000_000L).toInt()
                    if (remMs <= 20) throw java.net.SocketTimeoutException("MASQUE H2 probe deadline exceeded")
                    sock.soTimeout = remMs
                }

                val out = sock.outputStream
                val input = DataInputStream(sock.inputStream)
                val tPing1 = System.nanoTime()
                writeH2(out, H2_CLIENT_PREFACE, H2_EMPTY_SETTINGS, buildPingFrame(PING_PAYLOAD_1))

                // Stage 3: Read server SETTINGS (check RFC 8441 ENABLE_CONNECT_PROTOCOL) + PING #1 ACK
                var gotServerSettings = false
                var supportsConnectProtocol = false
                var gotPing1Ack = false
                var ping1Ms = tlsRttMs ?: 1

                for (i in 0 until 10) {
                    applyRemainingTimeout()
                    val frame = readH2Frame(input)
                    when (frame.type) {
                        FRAME_SETTINGS -> {
                            if ((frame.flags and FLAG_ACK) == 0) {
                                gotServerSettings = true
                                if (parseSettingsEnableConnectProtocol(frame.payload)) {
                                    supportsConnectProtocol = true
                                }
                                writeH2(out, H2_SETTINGS_ACK)
                            }
                        }
                        FRAME_PING -> {
                            if ((frame.flags and FLAG_ACK) == 0 && frame.payload.size == 8) {
                                writeH2(out, buildPingFrame(frame.payload, isAck = true))
                            } else if ((frame.flags and FLAG_ACK) != 0 && frame.payload.contentEquals(PING_PAYLOAD_1)) {
                                gotPing1Ack = true
                                ping1Ms = ((System.nanoTime() - tPing1) / 1_000_000L).toInt().coerceAtLeast(1)
                            }
                        }
                        FRAME_GOAWAY -> {
                            return MasqueSniProbeResult(
                                sni = sni,
                                reachable = false,
                                latencyMs = tlsRttMs,
                                endpointUsed = formattedEndpoint,
                                error = "H2_GOAWAY",
                                tlsOnlyReachable = true,
                                statusLabelEn = "TLS only (H2 rejected)",
                                statusLabelFa = "فقط پینگ TLS (رد روی H2)",
                                transport = MasqueProbeTransport.HTTP2,
                            )
                        }
                    }
                    if (gotServerSettings && gotPing1Ack) break
                }

                if (!gotServerSettings || !gotPing1Ack) {
                    return MasqueSniProbeResult(
                        sni = sni,
                        reachable = false,
                        latencyMs = tlsRttMs,
                        endpointUsed = formattedEndpoint,
                        error = "H2_INCOMPLETE",
                        tlsOnlyReachable = true,
                        supportsConnectProtocol = supportsConnectProtocol,
                        statusLabelEn = "TLS only (H2 dropped)",
                        statusLabelFa = "فقط پینگ TLS (قطعی H2)",
                        transport = MasqueProbeTransport.HTTP2,
                    )
                }

                // Stage 4: Anti-DPI Post-Handshake Stability Check (120ms wait + PING #2)
                currentCoroutineContext().ensureActive()
                val remBeforeWait = ((deadlineNs - System.nanoTime()) / 1_000_000L).coerceAtMost(120L)
                if (remBeforeWait > 20L) {
                    delay(remBeforeWait)
                }
                applyRemainingTimeout()
                val tPing2 = System.nanoTime()
                writeH2(out, buildPingFrame(PING_PAYLOAD_2))
                var gotPing2Ack = false
                var gotStage4Goaway = false
                var ping2Ms = ping1Ms
                for (i in 0 until 8) {
                    applyRemainingTimeout()
                    val frame = readH2Frame(input)
                    if (frame.type == FRAME_PING) {
                        if ((frame.flags and FLAG_ACK) == 0 && frame.payload.size == 8) {
                            writeH2(out, buildPingFrame(frame.payload, isAck = true))
                        } else if ((frame.flags and FLAG_ACK) != 0 && frame.payload.contentEquals(PING_PAYLOAD_2)) {
                            gotPing2Ack = true
                            ping2Ms = ((System.nanoTime() - tPing2) / 1_000_000L).toInt().coerceAtLeast(1)
                            break
                        }
                    }
                    if (frame.type == FRAME_GOAWAY) {
                        gotStage4Goaway = true
                        break
                    }
                }

                if (!gotPing2Ack) {
                    return MasqueSniProbeResult(
                        sni = sni,
                        reachable = false,
                        latencyMs = ping1Ms,
                        endpointUsed = formattedEndpoint,
                        error = if (gotStage4Goaway) "H2_GOAWAY" else "DPI_POST_HANDSHAKE_DROP",
                        tlsOnlyReachable = true,
                        supportsConnectProtocol = supportsConnectProtocol,
                        postHandshakeStable = false,
                        statusLabelEn = if (gotStage4Goaway) "TLS only (H2 rejected)" else "DPI drop after handshake",
                        statusLabelFa = if (gotStage4Goaway) "فقط پینگ TLS (رد روی H2)" else "قطعی DPI بعد از اتصال",
                        transport = MasqueProbeTransport.HTTP2,
                    )
                }

                val avgH2Rtt = ((ping1Ms + ping2Ms) / 2).coerceAtLeast(1)

                // Stage 5: Real HTTP/2 Stream 1 round-trip probe.
                // - When server advertised RFC 8441 SETTINGS_ENABLE_CONNECT_PROTOCOL=1, send Extended CONNECT (`connect-ip`).
                // - When server advertised 0 (Cloudflare MASQUE's standard behavior for anonymous non-mTLS probes),
                //   send a standard HTTP/2 GET / request instead of violating RFC 8441 Section 3 (which triggers immediate EOF).
                val useConnectIpProbe = supportsConnectProtocol
                applyRemainingTimeout()
                writeH2(out, if (useConnectIpProbe) buildConnectIpHeadersFrame() else buildH2GetProbeHeadersFrame())
                var connectStatus: Int? = null
                var connectRejectedReason: String? = null
                for (i in 0 until 12) {
                    applyRemainingTimeout()
                    val frame = readH2Frame(input)
                    when (frame.type) {
                        FRAME_HEADERS -> {
                            if (frame.streamId == 1) {
                                connectStatus = parseH2ResponseStatusCode(frame.flags, frame.payload)
                                break
                            }
                        }
                        FRAME_RST_STREAM -> {
                            if (frame.streamId == 1) {
                                connectRejectedReason = if (useConnectIpProbe) "CONNECT_RST_STREAM" else "H2_STREAM_RST"
                                break
                            }
                        }
                        FRAME_GOAWAY -> {
                            connectRejectedReason = if (useConnectIpProbe) "CONNECT_GOAWAY" else "H2_STREAM_GOAWAY"
                            break
                        }
                        FRAME_PING -> {
                            if ((frame.flags and FLAG_ACK) == 0 && frame.payload.size == 8) {
                                writeH2(out, buildPingFrame(frame.payload, isAck = true))
                            }
                        }
                        FRAME_SETTINGS -> {
                            if ((frame.flags and FLAG_ACK) == 0) {
                                writeH2(out, H2_SETTINGS_ACK)
                            }
                        }
                    }
                }

                if (connectRejectedReason != null) {
                    return MasqueSniProbeResult(
                        sni = sni,
                        reachable = false,
                        latencyMs = avgH2Rtt,
                        endpointUsed = formattedEndpoint,
                        error = connectRejectedReason,
                        tlsOnlyReachable = true,
                        supportsConnectProtocol = supportsConnectProtocol,
                        postHandshakeStable = true,
                        statusLabelEn = "H2 stream rejected",
                        statusLabelFa = "رد روی استریم H2",
                        transport = MasqueProbeTransport.HTTP2,
                    )
                }

                if (connectStatus != null && !isMasqueH2ProbeStatusAccepted(connectStatus, usedConnectIp = useConnectIpProbe)) {
                    return MasqueSniProbeResult(
                        sni = sni,
                        reachable = false,
                        latencyMs = avgH2Rtt,
                        endpointUsed = formattedEndpoint,
                        error = "CONNECT_HTTP_$connectStatus",
                        tlsOnlyReachable = true,
                        supportsConnectProtocol = supportsConnectProtocol,
                        postHandshakeStable = true,
                        statusLabelEn = "H2 probe failed (HTTP $connectStatus)",
                        statusLabelFa = "رد روی H2 (کد $connectStatus)",
                        transport = MasqueProbeTransport.HTTP2,
                        connectStatusCode = connectStatus,
                    )
                }

                if (connectStatus == null) {
                    return MasqueSniProbeResult(
                        sni = sni,
                        reachable = false,
                        latencyMs = avgH2Rtt,
                        endpointUsed = formattedEndpoint,
                        error = "H2_NO_RESPONSE",
                        tlsOnlyReachable = true,
                        supportsConnectProtocol = supportsConnectProtocol,
                        postHandshakeStable = true,
                        statusLabelEn = "No H2 stream response",
                        statusLabelFa = "عدم پاسخ استریم H2",
                        transport = MasqueProbeTransport.HTTP2,
                    )
                }

                MasqueSniProbeResult(
                    sni = sni,
                    reachable = true,
                    latencyMs = avgH2Rtt,
                    endpointUsed = formattedEndpoint,
                    tlsOnlyReachable = false,
                    supportsConnectProtocol = supportsConnectProtocol || connectStatus != null,
                    postHandshakeStable = true,
                    statusLabelEn = "MASQUE H2 Verified",
                    statusLabelFa = "تایید واقعی H2",
                    transport = MasqueProbeTransport.HTTP2,
                    connectStatusCode = connectStatus,
                )
            }
        } catch (ce: CancellationException) {
            runCatching { rawSocket.close() }
            throw ce
        } catch (t: Throwable) {
            runCatching { rawSocket.close() }
            MasqueSniProbeResult(
                sni = sni,
                reachable = false,
                latencyMs = tlsRttMs,
                endpointUsed = formattedEndpoint,
                error = t.javaClass.simpleName,
                tlsOnlyReachable = tlsPassed,
                statusLabelEn = if (tlsPassed) "TLS only (H2 dropped)" else "Blocked on H2",
                statusLabelFa = if (tlsPassed) "فقط پینگ TLS (قطعی DPI)" else "مسدود روی H2",
                transport = MasqueProbeTransport.HTTP2,
            )
        }
    }

    /**
     * Real QUIC v1 (RFC 9000 / RFC 9001) Initial UDP Probe with embedded TLS 1.3 ClientHello SNI & ALPN="h3".
     * Verifies live on the user's current ISP whether UDP/QUIC with this SNI bypasses DPI and receives
     * a QUIC Long Header response from Cloudflare's MASQUE QUIC edge.
     */
    private suspend fun probeSingleSniQuic(
        endpointIp: String,
        endpointPort: Int,
        sni: String,
        timeoutMs: Int,
    ): MasqueSniProbeResult {
        val formattedEndpoint = if (endpointIp.contains(':')) "[$endpointIp]:$endpointPort" else "$endpointIp:$endpointPort"
        val socket = DatagramSocket()
        return try {
            val addr = InetAddress.getByName(endpointIp)
            val recvBuf = ByteArray(2048)
            val recvPkt = DatagramPacket(recvBuf, recvBuf.size)

            val halfTimeout = (timeoutMs / 2).coerceIn(500, 1300)
            var t0 = System.nanoTime()
            var gotQuicReply = false
            for (attempt in 0..1) {
                currentCoroutineContext().ensureActive()
                if (attempt == 0) {
                    // Warm the 5-tuple with 2x RFC 5389 STUN Binding Requests (mirrors pnifox-core stun_preamble.go)
                    // so ISP stateful QUIC DPI classifies the UDP flow as STUN/WebRTC instead of dropping bare QUIC Initials.
                    repeat(2) { idx ->
                        val stun = buildStunBindingRequest()
                        socket.send(DatagramPacket(stun, stun.size, addr, endpointPort))
                        if (idx == 0) delay(8L)
                    }
                } else {
                    // Escalate on retry: 3x randomized UDP noise decoys + 1x STUN preamble (mirrors aether --noize gfw).
                    repeat(3) {
                        val noise = buildUdpNoisePacket()
                        socket.send(DatagramPacket(noise, noise.size, addr, endpointPort))
                        delay(4L)
                    }
                    val stun = buildStunBindingRequest()
                    socket.send(DatagramPacket(stun, stun.size, addr, endpointPort))
                    delay(8L)
                }

                val dcid = ByteArray(8).also { secureRandom.nextBytes(it) }
                val packetBytes = buildQuicV1InitialPacket(sni = sni, dcid = dcid)
                val sendPkt = DatagramPacket(packetBytes, packetBytes.size, addr, endpointPort)
                val attemptBudgetMs = if (attempt == 0) halfTimeout else (timeoutMs - halfTimeout).coerceAtLeast(500)
                t0 = System.nanoTime()
                socket.send(sendPkt)

                val attemptDeadlineMs = System.currentTimeMillis() + attemptBudgetMs
                while (true) {
                    val remainingMs = (attemptDeadlineMs - System.currentTimeMillis()).toInt()
                    if (remainingMs <= 0) break
                    socket.soTimeout = remainingMs
                    try {
                        recvPkt.length = recvBuf.size
                        socket.receive(recvPkt)
                        if (recvPkt.length >= 16 && (recvBuf[0].toInt() and 0x80) != 0) {
                            gotQuicReply = true
                            break
                        }
                        // Ignore non-QUIC responses (e.g. STUN replies where bit 7 == 0) and keep waiting until deadline.
                    } catch (_: java.net.SocketTimeoutException) {
                        break
                    }
                }
                if (gotQuicReply) break
            }

            if (gotQuicReply) {
                val rttMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                MasqueSniProbeResult(
                    sni = sni,
                    reachable = true,
                    latencyMs = rttMs,
                    endpointUsed = formattedEndpoint,
                    tlsOnlyReachable = false,
                    supportsConnectProtocol = true,
                    postHandshakeStable = true,
                    statusLabelEn = "MASQUE H3 (QUIC) Verified",
                    statusLabelFa = "تایید واقعی H3 (QUIC)",
                    transport = MasqueProbeTransport.HTTP3,
                )
            } else {
                MasqueSniProbeResult(
                    sni = sni,
                    reachable = false,
                    latencyMs = null,
                    endpointUsed = formattedEndpoint,
                    error = "QUIC_TIMEOUT",
                    statusLabelEn = "Blocked on H3 (QUIC)",
                    statusLabelFa = "مسدود روی H3 (QUIC)",
                    transport = MasqueProbeTransport.HTTP3,
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            MasqueSniProbeResult(
                sni = sni,
                reachable = false,
                latencyMs = null,
                endpointUsed = formattedEndpoint,
                error = t.javaClass.simpleName,
                statusLabelEn = "Blocked on H3 (QUIC)",
                statusLabelFa = "مسدود روی H3 (QUIC)",
                transport = MasqueProbeTransport.HTTP3,
            )
        } finally {
            runCatching { socket.close() }
        }
    }

    /**
     * Builds a 20-byte RFC 5389 STUN Binding Request with a cryptographically random 96-bit transaction ID.
     * Matches pnifox-core's `internal/antidpi/stun_preamble.go` to warm UDP 5-tuples against ISP QUIC DPI.
     */
    internal fun buildStunBindingRequest(): ByteArray {
        val pkt = ByteArray(20)
        pkt[0] = 0x00; pkt[1] = 0x01 // Binding Request (0x0001)
        pkt[2] = 0x00; pkt[3] = 0x00 // Message Length = 0
        pkt[4] = 0x21; pkt[5] = 0x12; pkt[6] = 0xA4.toByte(); pkt[7] = 0x42 // RFC 5389 Magic Cookie
        val txId = ByteArray(12).also { secureRandom.nextBytes(it) }
        System.arraycopy(txId, 0, pkt, 8, 12)
        return pkt
    }

    /**
     * Builds a randomized decoy UDP noise packet (48..96 bytes) whose first byte avoids QUIC Long Header (0x80)
     * and WireGuard handshake types (1..4), matching `internal/antidpi/udp_noise.go`.
     */
    internal fun buildUdpNoisePacket(): ByteArray {
        val size = 48 + secureRandom.nextInt(49) // 48..96
        val pkt = ByteArray(size).also { secureRandom.nextBytes(it) }
        var b0 = pkt[0].toInt() and 0x7F // Clear QUIC Long Header bit
        if (b0 in 0..4) b0 = b0 xor 0x3A
        pkt[0] = b0.toByte()
        return pkt
    }

    // ---- RFC 9000 / RFC 9001 QUIC v1 Initial Packet Builder ----

    internal fun hkdfExtractSha256(salt: ByteArray, ikm: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        return mac.doFinal(ikm)
    }

    internal fun hkdfExpandLabelSha256(secret: ByteArray, label: String, length: Int): ByteArray {
        val fullLabel = ("tls13 $label").toByteArray(Charsets.US_ASCII)
        val info = ByteArrayOutputStream()
        info.write((length ushr 8) and 0xFF)
        info.write(length and 0xFF)
        info.write(fullLabel.size and 0xFF)
        info.write(fullLabel)
        info.write(0) // empty context
        info.write(0x01) // HKDF counter = 1 (sufficient for length <= 32)
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret, "HmacSHA256"))
        return mac.doFinal(info.toByteArray()).copyOf(length)
    }

    private fun buildQuicTlsClientHello(sni: String): ByteArray {
        val sniBytes = sni.toByteArray(Charsets.US_ASCII)
        val ext = ByteArrayOutputStream()
        fun writeU16(out: ByteArrayOutputStream, v: Int) {
            out.write((v ushr 8) and 0xFF)
            out.write(v and 0xFF)
        }

        // 1) server_name (0x0000)
        writeU16(ext, 0x0000)
        writeU16(ext, sniBytes.size + 5)
        writeU16(ext, sniBytes.size + 3)
        ext.write(0x00) // host_name
        writeU16(ext, sniBytes.size)
        ext.write(sniBytes)

        // 2) supported_groups (0x000a): x25519 (0x001d), secp256r1 (0x0017)
        writeU16(ext, 0x000a)
        writeU16(ext, 6)
        writeU16(ext, 4)
        writeU16(ext, 0x001d)
        writeU16(ext, 0x0017)

        // 3) signature_algorithms (0x000d): ecdsa_secp256r1_sha256, rsa_pss_rsae_sha256, ecdsa_secp384r1_sha384, rsa_pkcs1_sha256
        writeU16(ext, 0x000d)
        writeU16(ext, 10)
        writeU16(ext, 8)
        writeU16(ext, 0x0403)
        writeU16(ext, 0x0804)
        writeU16(ext, 0x0503)
        writeU16(ext, 0x0401)

        // 4) ALPN (0x0010): "h3"
        writeU16(ext, 0x0010)
        writeU16(ext, 5)
        writeU16(ext, 3)
        ext.write(2)
        ext.write('h'.code)
        ext.write('3'.code)

        // 5) supported_versions (0x002b): TLS 1.3 (0x0304)
        writeU16(ext, 0x002b)
        writeU16(ext, 3)
        ext.write(2)
        writeU16(ext, 0x0304)

        // 6) key_share (0x0033): x25519 (32 random bytes)
        val x25519Key = ByteArray(32).also { secureRandom.nextBytes(it) }
        writeU16(ext, 0x0033)
        writeU16(ext, 38)
        writeU16(ext, 36)
        writeU16(ext, 0x001d)
        writeU16(ext, 32)
        ext.write(x25519Key)

        // 7) quic_transport_parameters (0x0039): full HTTP/3-compliant RFC 9000 transport parameters
        val qtp = byteArrayOf(
            0x01, 0x02, 0x67, 0x10, // max_idle_timeout = 10000ms (2-byte varint)
            0x04, 0x02, 0x44, 0x00, // initial_max_data = 1024
            0x05, 0x02, 0x44, 0x00, // initial_max_stream_data_bidi_local = 1024
            0x06, 0x02, 0x44, 0x00, // initial_max_stream_data_bidi_remote = 1024
            0x07, 0x02, 0x44, 0x00, // initial_max_stream_data_uni = 1024
            0x08, 0x01, 0x04,       // initial_max_streams_bidi = 4
            0x09, 0x01, 0x04,       // initial_max_streams_uni = 4 (HTTP/3 requires >= 3)
            0x0f, 0x00,             // initial_source_connection_id = empty (matches SCID len 0)
        )
        writeU16(ext, 0x0039)
        writeU16(ext, qtp.size)
        ext.write(qtp)

        val extBytes = ext.toByteArray()
        val body = ByteArrayOutputStream()
        writeU16(body, 0x0303) // legacy_version = TLS 1.2
        val clientRandom = ByteArray(32).also { secureRandom.nextBytes(it) }
        body.write(clientRandom)
        body.write(0) // legacy_session_id len = 0
        writeU16(body, 4) // cipher_suites len = 4
        writeU16(body, 0x1301) // TLS_AES_128_GCM_SHA256
        writeU16(body, 0x1302) // TLS_AES_256_GCM_SHA384
        body.write(1) // compression methods len
        body.write(0) // null compression
        writeU16(body, extBytes.size)
        body.write(extBytes)

        val bodyBytes = body.toByteArray()
        val hs = ByteArray(4 + bodyBytes.size)
        hs[0] = 0x01 // ClientHello
        hs[1] = ((bodyBytes.size ushr 16) and 0xFF).toByte()
        hs[2] = ((bodyBytes.size ushr 8) and 0xFF).toByte()
        hs[3] = (bodyBytes.size and 0xFF).toByte()
        System.arraycopy(bodyBytes, 0, hs, 4, bodyBytes.size)
        return hs
    }

    private fun writeQuicVarInt2(out: ByteArrayOutputStream, value: Int) {
        require(value in 0..16383)
        out.write(0x40 or ((value ushr 8) and 0x3F))
        out.write(value and 0xFF)
    }

    /**
     * Builds a spec-compliant 1200-byte RFC 9000 / RFC 9001 QUIC v1 Initial packet with encrypted
     * TLS 1.3 ClientHello (SNI + ALPN="h3") and AES-128-ECB header protection.
     */
    internal fun buildQuicV1InitialPacket(sni: String, dcid: ByteArray): ByteArray {
        val initialSecret = hkdfExtractSha256(QUIC_V1_INITIAL_SALT, dcid)
        val clientInitialSecret = hkdfExpandLabelSha256(initialSecret, "client in", 32)
        val key = hkdfExpandLabelSha256(clientInitialSecret, "quic key", 16)
        val iv = hkdfExpandLabelSha256(clientInitialSecret, "quic iv", 12)
        val hpKey = hkdfExpandLabelSha256(clientInitialSecret, "quic hp", 16)

        val clientHello = buildQuicTlsClientHello(sni)
        val cryptoFrame = ByteArrayOutputStream()
        cryptoFrame.write(0x06) // CRYPTO frame
        cryptoFrame.write(0x00) // offset = 0
        writeQuicVarInt2(cryptoFrame, clientHello.size)
        cryptoFrame.write(clientHello)
        val cryptoBytes = cryptoFrame.toByteArray()

        // Unprotected header prefix (before Length + 2-byte Packet Number):
        // 1 (first byte) + 4 (version) + 1 (dcid len) + dcid.size + 1 (scid len=0) + 1 (token len=0) + 2 (length varint) + 2 (pn)
        val headerSize = 1 + 4 + 1 + dcid.size + 1 + 1 + 2 + 2
        val targetTotalSize = 1200
        val authTagSize = 16
        val plaintextSize = maxOf(cryptoBytes.size, targetTotalSize - headerSize - authTagSize)
        val plaintext = ByteArray(plaintextSize)
        System.arraycopy(cryptoBytes, 0, plaintext, 0, cryptoBytes.size) // remaining bytes are 0x00 PADDING frames

        val quicPayloadLen = 2 + plaintextSize + authTagSize // 2-byte PN + ciphertext + 16-byte GCM tag
        val hdr = ByteArrayOutputStream()
        // Long Header (0x80) | Fixed Bit (0x40) | Initial (0x00) | PN length = 2 bytes (0x01) => 0xC1
        hdr.write(0xC1)
        // QUIC v1 = 0x00000001
        hdr.write(0x00); hdr.write(0x00); hdr.write(0x00); hdr.write(0x01)
        hdr.write(dcid.size and 0xFF)
        hdr.write(dcid)
        hdr.write(0x00) // SCID len = 0
        hdr.write(0x00) // Token len = 0
        writeQuicVarInt2(hdr, quicPayloadLen)
        val pnOffset = hdr.size()
        // Packet Number = 0x0000 (2 bytes)
        hdr.write(0x00); hdr.write(0x00)
        val aad = hdr.toByteArray()

        // AES-128-GCM encrypt payload (nonce = iv XOR PN=0 => iv)
        val gcm = Cipher.getInstance("AES/GCM/NoPadding")
        gcm.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        gcm.updateAAD(aad)
        val encrypted = gcm.doFinal(plaintext)

        val packet = ByteArray(aad.size + encrypted.size)
        System.arraycopy(aad, 0, packet, 0, aad.size)
        System.arraycopy(encrypted, 0, packet, aad.size, encrypted.size)

        // Header protection (RFC 9001 Section 5.4.1): sample starts at pnOffset + 4 (16 bytes)
        val sample = packet.copyOfRange(pnOffset + 4, pnOffset + 20)
        val ecb = Cipher.getInstance("AES/ECB/NoPadding")
        ecb.init(Cipher.ENCRYPT_MODE, SecretKeySpec(hpKey, "AES"))
        val mask = ecb.doFinal(sample)

        packet[0] = (packet[0].toInt() xor (mask[0].toInt() and 0x0F)).toByte()
        packet[pnOffset] = (packet[pnOffset].toInt() xor mask[1].toInt()).toByte()
        packet[pnOffset + 1] = (packet[pnOffset + 1].toInt() xor mask[2].toInt()).toByte()

        return packet
    }
}