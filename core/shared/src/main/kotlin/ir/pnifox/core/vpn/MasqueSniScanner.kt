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
import java.io.DataInputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class MasqueSniProbeResult(
    val sni: String,
    val reachable: Boolean,
    val latencyMs: Int?,
    val endpointUsed: String = "",
    val error: String? = null,
    val tlsOnlyReachable: Boolean = false,
    val supportsConnectProtocol: Boolean = false,
    val postHandshakeStable: Boolean = false,
    val statusLabelEn: String = if (reachable) "MASQUE H2 OK" else "Blocked",
    val statusLabelFa: String = if (reachable) "تایید واقعی MASQUE" else "مسدود",
)

/**
 * Real 5-Stage MASQUE-H2 E2E SNI Probe (TLS 1.3 + ALPN h2 + RFC 8441 ENABLE_CONNECT_PROTOCOL + Double H2 PING).
 *
 * Plain TLS handshake probes produce false positives on Iranian ISPs where DPI allows the initial
 * ClientHello/ServerHello through (giving a fast ping) and then drops or resets HTTP/2 frames.
 * This probe verifies the full MASQUE-H2 path end-to-end:
 * 1) TCP connect + TLS 1.3 + ALPN=h2 negotiation
 * 2) HTTP/2 Client Preface + client SETTINGS + PING #1
 * 3) Server SETTINGS frame with RFC 8441 SETTINGS_ENABLE_CONNECT_PROTOCOL (0x0008 == 1) + PING #1 ACK
 * 4) 120ms post-handshake delay + HTTP/2 PING #2 + PING #2 ACK (catches delayed DPI resets)
 */
object MasqueSniScanner {
    const val DEFAULT_SNI: String = "grok.com"

    private val H2_CLIENT_PREFACE = "PRI * HTTP/2.0\r\n\r\nSM\r\n\r\n".toByteArray(Charsets.US_ASCII)
    private val H2_EMPTY_SETTINGS = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x00, 0x00, 0x00, 0x00, 0x00)
    private val H2_SETTINGS_ACK = byteArrayOf(0x00, 0x00, 0x00, 0x04, 0x01, 0x00, 0x00, 0x00, 0x00)
    private val PING_PAYLOAD_1 = "PNIFOX01".toByteArray(Charsets.US_ASCII)
    private val PING_PAYLOAD_2 = "PNIFOX02".toByteArray(Charsets.US_ASCII)

    private const val FRAME_SETTINGS = 0x04
    private const val FRAME_PING = 0x06
    private const val FRAME_GOAWAY = 0x07
    private const val FLAG_ACK = 0x01
    private const val SETTING_ENABLE_CONNECT_PROTOCOL = 0x0008

    val defaultSniCandidates: List<String> = listOf(
        "grok.com",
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

    val defaultMasqueEndpoints: List<String> = listOf(
        "162.159.198.2",
        "162.159.198.1",
        "162.159.197.1",
        "162.159.193.1",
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

    suspend fun scanBestSnis(
        endpointIp: String = "",
        endpointPort: Int = 443,
        currentSni: String = "",
        extraSnis: List<String> = emptyList(),
        timeoutMs: Int = 2600,
    ): List<MasqueSniProbeResult> = withContext(Dispatchers.IO) {
        val port = endpointPort.takeIf { it in 1..65535 } ?: 443
        val cleanEndpoint = endpointIp.trim().removePrefix("[").removeSuffix("]")
        val targetIp = if (cleanEndpoint.isNotBlank()) {
            cleanEndpoint
        } else {
            pickReachableMasqueEndpoint(port = port, timeoutMs = minOf(1200, timeoutMs))
                ?: defaultMasqueEndpoints.first()
        }

        val candidates = buildCandidates(currentSni = currentSni, extraSnis = extraSnis)
        val sem = Semaphore(6)
        val rawResults = coroutineScope {
            candidates.map { sni ->
                async {
                    sem.withPermit {
                        probeSingleSni(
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

    private data class H2Frame(val type: Int, val flags: Int, val payload: ByteArray)

    private fun readH2Frame(input: DataInputStream): H2Frame {
        val hdr = ByteArray(9)
        input.readFully(hdr)
        val len = ((hdr[0].toInt() and 0xFF) shl 16) or
            ((hdr[1].toInt() and 0xFF) shl 8) or
            (hdr[2].toInt() and 0xFF)
        val type = hdr[3].toInt() and 0xFF
        val flags = hdr[4].toInt() and 0xFF
        if (len > 65536) {
            throw IllegalStateException("Oversized H2 frame: $len")
        }
        val payload = ByteArray(len)
        if (len > 0) input.readFully(payload)
        return H2Frame(type, flags, payload)
    }

    private suspend fun probeSingleSni(
        endpointIp: String,
        endpointPort: Int,
        sni: String,
        timeoutMs: Int,
    ): MasqueSniProbeResult {
        val rawSocket = Socket()
        val formattedEndpoint = if (endpointIp.contains(':')) "[$endpointIp]:$endpointPort" else "$endpointIp:$endpointPort"
        var tlsPassed = false
        var tlsRttMs: Int? = null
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
                    )
                }

                // Stage 2: Send real HTTP/2 Client Preface + SETTINGS + PING #1 with hard wall-clock deadline
                val deadlineNs = System.nanoTime() + timeoutMs.toLong() * 1_000_000L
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
                    if (frame.type == FRAME_GOAWAY) break
                }

                if (!gotPing2Ack) {
                    return MasqueSniProbeResult(
                        sni = sni,
                        reachable = false,
                        latencyMs = ping1Ms,
                        endpointUsed = formattedEndpoint,
                        error = "DPI_POST_HANDSHAKE_DROP",
                        tlsOnlyReachable = true,
                        supportsConnectProtocol = supportsConnectProtocol,
                        postHandshakeStable = false,
                        statusLabelEn = "DPI drop after handshake",
                        statusLabelFa = "قطعی DPI بعد از اتصال",
                    )
                }

                val avgH2Rtt = ((ping1Ms + ping2Ms) / 2).coerceAtLeast(1)
                MasqueSniProbeResult(
                    sni = sni,
                    reachable = true,
                    latencyMs = avgH2Rtt,
                    endpointUsed = formattedEndpoint,
                    tlsOnlyReachable = false,
                    supportsConnectProtocol = supportsConnectProtocol,
                    postHandshakeStable = true,
                    statusLabelEn = if (supportsConnectProtocol) "MASQUE H2 Verified" else "H2 Stable",
                    statusLabelFa = if (supportsConnectProtocol) "تایید واقعی MASQUE" else "پایدار روی H2",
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
                statusLabelEn = if (tlsPassed) "TLS only (H2 dropped)" else "Blocked",
                statusLabelFa = if (tlsPassed) "فقط پینگ TLS (قطعی DPI)" else "مسدود",
            )
        }
    }
}