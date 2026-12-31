package ir.pnifox.core.vpn

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Connection
import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.Handshake
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketAddress
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.net.SocketFactory
import kotlin.math.abs
import kotlin.math.ceil

enum class SpeedTestServer(
    val labelEn: String,
    val labelFa: String,
    val flag: String,
) {
    INTERNATIONAL(
        labelEn = "International (Cloudflare)",
        labelFa = "بین‌الملل (Cloudflare)",
        flag = "🌍",
    ),
    IRAN_DOMESTIC(
        labelEn = "Iran Domestic (Tehran)",
        labelFa = "داخل ایران (تهران)",
        flag = "🇮🇷",
    ),
}

enum class SpeedTestMode(
    val labelEn: String,
    val labelFa: String,
    val streams: Int,
    val downloadDurationMs: Long,
    val uploadDurationMs: Long,
    val includeThroughput: Boolean = true,
) {
    MULTI("Multi (4x Streams)", "چندکانکشن (۴ استریم - استاندارد)", 4, 9_000L, 8_000L, true),
    SINGLE("Single (1x Stream)", "تک‌کانکشن (۱ استریم)", 1, 9_000L, 8_000L, true),
    HEAVY("Stress (6x Streams)", "تست سنگین (۶ استریم)", 6, 12_000L, 10_000L, true),
    GAMING("Gaming (Ping & Jitter)", "گیمینگ (پینگ، جیتر و پکت‌لاس)", 1, 0L, 0L, false),
}

enum class SpeedTestPhase(val labelEn: String, val labelFa: String) {
    IDLE("Ready to measure real speed", "آماده تست واقعی شبکه"),
    PING("Measuring Idle Ping & Jitter...", "اندازه‌گیری پینگ پایه و جیتر..."),
    DOWNLOAD("Downloading (Multi-Stream)...", "تست واقعی دانلود (موازی)..."),
    UPLOAD("Uploading (Multi-Stream)...", "تست واقعی آپلود (موازی)..."),
    DONE("Speed Test Complete", "تست واقعی شبکه کامل شد"),
    ERROR("Test Failed / No Response", "خطا در ارتباط با سرور تست"),
}

enum class SpeedTestRouteMode(val labelEn: String, val labelFa: String, val isTunneled: Boolean) {
    DIRECT_ISP("DIRECT ISP", "اینترنت مستقیم", false),
    DIRECT_BYPASS_IRAN("DIRECT (IR BYPASS)", "مستقیم (عبور ایران)", false),
    DNS_ONLY("DIRECT (DNS ONLY)", "مستقیم (فقط DNS)", false),
    TUNNEL_SOCKS5("VPN TUNNEL", "از داخل تانل VPN", true),
    SYSTEM_VPN("SYSTEM VPN", "از داخل VPN سیستم", true),
}

enum class BufferbloatGrade(
    val grade: String,
    val labelEn: String,
    val labelFa: String,
) {
    A_PLUS("A+", "Minimal Bloat", "عالی (بدون تاخیر زیر بار)"),
    A("A", "Low Bloat", "خوب (بافربلوت ناچیز)"),
    B("B", "Moderate Bloat", "متوسط (تاخیر جزئی زیر بار)"),
    C("C", "Noticeable Lag", "افت پینگ زیر بار"),
    D("D", "Heavy Bloat", "بافربلوت سنگین"),
    F("F", "Severe Lag", "تاخیر بحرانی زیر بار"),
}

enum class NetworkQualityTier(val labelEn: String, val labelFa: String) {
    GREAT("Great", "عالی"),
    GOOD("Good", "خوب"),
    FAIR("Fair", "متوسط"),
    POOR("Poor", "ضعیف"),
}

data class SpeedTestQualityVerdict(
    val streaming: NetworkQualityTier? = null,
    val gaming: NetworkQualityTier? = null,
    val videoCalls: NetworkQualityTier? = null,
)

data class SpeedTestSnapshot(
    val isRunning: Boolean = false,
    val server: SpeedTestServer = SpeedTestServer.INTERNATIONAL,
    val mode: SpeedTestMode = SpeedTestMode.MULTI,
    val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
    val progress: Float = 0f,
    val liveMbps: Double = 0.0,
    val pingMs: Int? = null,
    val jitterMs: Int? = null,
    val downloadLoadedPingMs: Int? = null,
    val uploadLoadedPingMs: Int? = null,
    val packetLossPct: Int = 0,
    val downloadMbps: Double? = null,
    val uploadMbps: Double? = null,
    val downloadSamples: List<Float> = emptyList(),
    val uploadSamples: List<Float> = emptyList(),
    val exitIp: String = "",
    val exitLocation: String = "",
    val activeServerLabel: String = "",
    val routedViaTunnel: Boolean = false,
    val errorMessage: String? = null,
    // Cloudflare & Ookla real extended telemetry
    val routeMode: SpeedTestRouteMode = SpeedTestRouteMode.DIRECT_ISP,
    val pingMinMs: Int? = null,
    val pingMedianMs: Int? = null,
    val pingMaxMs: Int? = null,
    val probesSent: Int = 0,
    val probesSucceeded: Int = 0,
    val coloCode: String = "",
    val ispName: String = "",
    val exitCity: String = "",
    val protocolLabel: String = "",
    val downloadPeakMbps: Double? = null,
    val downloadP90Mbps: Double? = null,
    val uploadPeakMbps: Double? = null,
    val uploadP90Mbps: Double? = null,
    val downloadedBytes: Long = 0L,
    val uploadedBytes: Long = 0L,
    val testDurationMs: Long = 0L,
    val uploadSupported: Boolean = true,
    val uploadNote: String? = null,
    val bufferbloatGrade: BufferbloatGrade? = null,
    val qualityVerdict: SpeedTestQualityVerdict? = null,
    val completedAtEpochMs: Long = 0L,
) {
    fun toShareReport(isFa: Boolean = false): String = buildString {
        val srvName = activeServerLabel.ifBlank { if (isFa) server.labelFa else server.labelEn }
        val fmtMb: (Long) -> String = { b -> String.format(Locale.US, "%.2f MB", b / 1_048_576.0) }
        val fmtSpeed: (Double?) -> String = { s -> s?.let { String.format(Locale.US, "%.2f Mbps", it) } ?: "—" }
        appendLine("pnifox Real Speed Test Report")
        if (completedAtEpochMs > 0L) {
            appendLine("Time: ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(completedAtEpochMs))}")
        }
        appendLine("Server: $srvName" + if (coloCode.isNotBlank()) " [POP: $coloCode]" else "")
        appendLine("Route: ${routeMode.labelEn} | Mode: ${mode.name}")
        if (exitIp.isNotBlank() || ispName.isNotBlank() || exitLocation.isNotBlank()) {
            val parts = listOfNotNull(
                exitIp.takeIf { it.isNotBlank() },
                listOf(exitCity, exitLocation).filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotBlank() },
                ispName.takeIf { it.isNotBlank() },
            )
            appendLine("Endpoint: ${parts.joinToString(" | ")}")
        }
        if (protocolLabel.isNotBlank()) appendLine("Protocol: $protocolLabel")
        appendLine("Ping: min=${pingMinMs ?: pingMs ?: "—"}ms  median=${pingMedianMs ?: "—"}ms  max=${pingMaxMs ?: "—"}ms  jitter=${jitterMs ?: "—"}ms  loss=$packetLossPct% ($probesSucceeded/$probesSent)")
        if (mode.includeThroughput) {
            appendLine("Download: avg=${fmtSpeed(downloadMbps)}  p90=${fmtSpeed(downloadP90Mbps)}  peak=${fmtSpeed(downloadPeakMbps)}  loadedPing=${downloadLoadedPingMs?.let { "${it}ms" } ?: "—"}  data=${fmtMb(downloadedBytes)}")
            if (uploadSupported) {
                appendLine("Upload:   avg=${fmtSpeed(uploadMbps)}  p90=${fmtSpeed(uploadP90Mbps)}  peak=${fmtSpeed(uploadPeakMbps)}  loadedPing=${uploadLoadedPingMs?.let { "${it}ms" } ?: "—"}  data=${fmtMb(uploadedBytes)}")
            } else {
                appendLine("Upload:   N/A (${uploadNote ?: "Not supported by domestic endpoint"})")
            }
            bufferbloatGrade?.let { appendLine("Bufferbloat: ${it.grade} (${it.labelEn})") }
        }
        qualityVerdict?.let { q ->
            val labels = listOfNotNull(
                q.streaming?.let { "Streaming=${it.labelEn}" },
                q.gaming?.let { "Gaming=${it.labelEn}" },
                q.videoCalls?.let { "VideoCalls=${it.labelEn}" },
            )
            if (labels.isNotEmpty()) appendLine("Quality: ${labels.joinToString(" | ")}")
        }
    }.trimEnd()
}

@Serializable
internal data class CloudflareMetaResponse(
    val clientIp: String = "",
    val country: String = "",
    val city: String = "",
    val asn: Long = 0L,
    val asOrganization: String = "",
    val colo: String = "",
    val httpProtocol: String = "",
)

internal data class CloudflareEdgeInfo(
    val ip: String = "",
    val loc: String = "",
    val city: String = "",
    val colo: String = "",
    val isp: String = "",
    val protocol: String = "",
)

private data class ResolvedSpeedEndpoint(
    val displayName: String,
    val pingUrl: String,
    val pingMethod: String,
    val downloadUrl: String,
    val uploadUrl: String?,
)

private data class ProbeSampleResult(
    val rttMs: Int,
    val protocol: String = "",
    val coloHeader: String = "",
)

/**
 * Genuine Ookla Speedtest & Cloudflare Speedtest (`speed.cloudflare.com`) network benchmark.
 *
 * Truthfulness & Accuracy Guarantees (zero fake, smoothed, or proxy-bypassed lies):
 * 1. When routing over a local VPN SOCKS5 tunnel, all DNS hostnames are forwarded directly via
 *    RFC-1928 SOCKS5 `ATYP=0x03` DOMAINNAME so ISP DNS cannot poison `speed.cloudflare.com` or `1.1.1.1`.
 * 2. Idle & Loaded Latency measure true 1x wire HTTP round-trip (`responseHeadersStart - requestHeadersStart`)
 *    via OkHttp `EventListener`, excluding cold TCP/SOCKS5/TLS setup inflation.
 * 3. `Accept-Encoding: identity` is enforced and `Content-Encoding: gzip` is never decompressed transparently.
 * 4. Upload counts ONLY bytes acknowledged after remote `HTTP 200..299` responses, using adaptive chunk sizes
 *    so both slow tunnels (`< 200 Kbps`) and gigabit fiber links report honest real upload speed without `SO_SNDBUF` lying.
 * 5. Iran Domestic NEVER silently falls back to international Cloudflare upload servers if domestic upload is unavailable.
 */
object RealSpeedTestEngine {

    private val json = Json { ignoreUnknownKeys = true }

    private val iranMirrors = listOf(
        ResolvedSpeedEndpoint(
            displayName = "IranServer (Tehran)",
            pingUrl = "https://mirror.iranserver.com/ubuntu/",
            pingMethod = "HEAD",
            downloadUrl = "https://mirror.iranserver.com/ubuntu/ls-lR.gz",
            uploadUrl = "https://speedtest.pishgaman.net/backend/empty.php",
        ),
        ResolvedSpeedEndpoint(
            displayName = "ArvanCloud (Tehran)",
            pingUrl = "https://mirror.arvancloud.ir/ubuntu/",
            pingMethod = "HEAD",
            downloadUrl = "https://mirror.arvancloud.ir/ubuntu/ls-lR.gz",
            uploadUrl = "https://speedtest.pishgaman.net/backend/empty.php",
        ),
        ResolvedSpeedEndpoint(
            displayName = "Shatel (Tehran)",
            pingUrl = "https://mirror.shatel.ir/debian/",
            pingMethod = "HEAD",
            downloadUrl = "https://mirror.shatel.ir/debian/ls-lR.gz",
            uploadUrl = "https://speedtest.pishgaman.net/backend/empty.php",
        ),
    )

    private val cloudflareEndpoint = ResolvedSpeedEndpoint(
        displayName = "Cloudflare Global Edge",
        pingUrl = "https://speed.cloudflare.com/__down?bytes=0",
        pingMethod = "GET",
        downloadUrl = "https://speed.cloudflare.com/__down?bytes=25000000",
        uploadUrl = "https://speed.cloudflare.com/__up",
    )

    private class Socks5RemoteDnsBridge(private val socksPort: Int) {
        private val seq = AtomicInteger(1)
        private val hostToSynthetic = ConcurrentHashMap<String, InetAddress>()
        private val syntheticToHost = ConcurrentHashMap<String, String>()

        val dns: Dns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val addr = hostToSynthetic.computeIfAbsent(hostname) { host ->
                    val idx = (seq.getAndIncrement() - 1) and 0xFFFF
                    val third = (idx / 254) and 0xFF
                    val fourth = (idx % 254) + 1
                    val synthetic = InetAddress.getByAddress(host, byteArrayOf(127, 18, third.toByte(), fourth.toByte()))
                    syntheticToHost[synthetic.hostAddress] = host
                    synthetic
                }
                return listOf(addr)
            }
        }

        val socketFactory: SocketFactory = object : SocketFactory() {
            override fun createSocket(): Socket = Socks5HostnameSocket(socksPort, syntheticToHost)
            override fun createSocket(host: String, port: Int): Socket =
                createSocket().apply { connect(InetSocketAddress.createUnresolved(host, port)) }
            override fun createSocket(host: String, port: Int, localHost: InetAddress?, localPort: Int): Socket =
                createSocket().apply {
                    if (localHost != null) bind(InetSocketAddress(localHost, localPort))
                    connect(InetSocketAddress.createUnresolved(host, port))
                }
            override fun createSocket(address: InetAddress, port: Int): Socket =
                createSocket().apply { connect(InetSocketAddress(address, port)) }
            override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
                createSocket().apply {
                    if (localAddress != null) bind(InetSocketAddress(localAddress, localPort))
                    connect(InetSocketAddress(address, port))
                }
        }
    }

    private class Socks5HostnameSocket(
        private val socksPort: Int,
        private val syntheticToHost: Map<String, String>,
    ) : Socket() {
        override fun connect(endpoint: SocketAddress, timeout: Int) {
            val isa = endpoint as? InetSocketAddress ?: error("Expected InetSocketAddress")
            val rawHost = isa.address?.hostAddress?.let { syntheticToHost[it] } ?: isa.hostString
            val targetPort = isa.port
            val effectiveTimeout = if (timeout > 0) timeout else 6_000
            val savedSoTimeout = runCatching { super.getSoTimeout() }.getOrDefault(0)
            super.connect(InetSocketAddress("127.0.0.1", socksPort), effectiveTimeout)
            super.setSoTimeout(effectiveTimeout.coerceAtLeast(3_000))

            val out = super.getOutputStream()
            val ins = super.getInputStream()
            // SOCKS5 Greeting (auto-negotiates RFC 1929 per-session auth when enabled)
            if (!LocalSocksSessionAuth.performClientGreetingAndAuth(ins, out)) {
                throw IOException("SOCKS5 auth/greeting rejected")
            }

            // SOCKS5 CONNECT with ATYP=0x03 (remote DNS resolution on VPN exit)
            val hostBytes = rawHost.toByteArray(Charsets.US_ASCII)
            if (hostBytes.size > 255) throw IOException("Hostname exceeds SOCKS5 limit")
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
            readExactBytes(ins, repHead)
            if (repHead[0] != 0x05.toByte() || repHead[1] != 0x00.toByte()) {
                throw IOException("SOCKS5 CONNECT rejected (reply=${repHead[1].toInt() and 0xFF})")
            }
            when (repHead[3].toInt() and 0xFF) {
                0x01 -> readExactBytes(ins, ByteArray(6))
                0x04 -> readExactBytes(ins, ByteArray(18))
                0x03 -> {
                    val len = ins.read()
                    if (len <= 0) throw IOException("Invalid SOCKS5 domain reply len")
                    readExactBytes(ins, ByteArray(len + 2))
                }
                else -> throw IOException("Unsupported SOCKS5 ATYP: ${repHead[3].toInt() and 0xFF}")
            }
            super.setSoTimeout(savedSoTimeout)
        }
    }

    internal fun buildSpeedOkHttpClient(
        socksPort: Int?,
        connectTimeoutMs: Long = 5_000L,
        readTimeoutMs: Long = 10_000L,
        writeTimeoutMs: Long = 12_000L,
        maxIdleConnections: Int = 6,
    ): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(connectTimeoutMs, TimeUnit.MILLISECONDS)
            .readTimeout(readTimeoutMs, TimeUnit.MILLISECONDS)
            .writeTimeout(writeTimeoutMs, TimeUnit.MILLISECONDS)
            .retryOnConnectionFailure(true)
            .connectionPool(ConnectionPool(maxIdleConnections, 90, TimeUnit.SECONDS))
            .followRedirects(true)
            .followSslRedirects(true)
        if (socksPort != null && socksPort > 0) {
            val bridge = Socks5RemoteDnsBridge(socksPort)
            builder.dns(bridge.dns)
            builder.socketFactory(bridge.socketFactory)
        }
        return builder.build()
    }

    private fun baseSpeedRequestBuilder(url: String): Request.Builder = Request.Builder()
        .url(url)
        .header("User-Agent", "pnifox-speedtest/2.9.27")
        .header("Accept-Encoding", "identity")
        .header("Cache-Control", "no-cache, no-store")

    private fun appendCacheBuster(baseUrl: String, tag: String): String {
        val sep = if (baseUrl.contains('?')) '&' else '?'
        return "$baseUrl${sep}$tag=${System.nanoTime()}"
    }

    private class StreamingRandomPayloadBody(
        private val byteCount: Long,
        private val pattern: ByteArray,
        private val stopFlag: AtomicBoolean,
    ) : RequestBody() {
        override fun contentType() = "application/octet-stream".toMediaType()
        override fun contentLength(): Long = byteCount
        override fun writeTo(sink: BufferedSink) {
            var remaining = byteCount
            while (remaining > 0L) {
                if (stopFlag.get() || Thread.currentThread().isInterrupted) {
                    throw InterruptedIOException("Speed test stopped")
                }
                val chunk = minOf(remaining, pattern.size.toLong()).toInt()
                sink.write(pattern, 0, chunk)
                remaining -= chunk
            }
            sink.flush()
        }
    }

    private fun probeEndpointHttpRtt(
        client: OkHttpClient,
        endpoint: ResolvedSpeedEndpoint,
        timeoutMs: Long = 3_500L,
    ): ProbeSampleResult? = runCatching {
        val reqStartNs = AtomicLong(0L)
        val respHeadersNs = AtomicLong(0L)
        val protoRef = AtomicReference("")
        val tlsRef = AtomicReference("")

        val listener = object : EventListener() {
            override fun connectionAcquired(call: Call, connection: Connection) {
                protoRef.compareAndSet("", formatProtocolName(connection.protocol()))
                connection.handshake()?.let { hs: Handshake ->
                    tlsRef.compareAndSet("", hs.tlsVersion.javaName)
                }
            }
            override fun requestHeadersStart(call: Call) {
                reqStartNs.compareAndSet(0L, System.nanoTime())
            }
            override fun responseHeadersStart(call: Call) {
                respHeadersNs.compareAndSet(0L, System.nanoTime())
            }
        }

        val perCallClient = client.newBuilder()
            .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
            .eventListener(listener)
            .build()

        val req = baseSpeedRequestBuilder(appendCacheBuster(endpoint.pingUrl, "r"))
            .method(endpoint.pingMethod, null)
            .build()

        val tFallbackStart = System.nanoTime()
        perCallClient.newCall(req).execute().use { resp ->
            val code = resp.code
            val colo = resp.header("cf-meta-colo")?.trim().orEmpty()
                .ifBlank { resp.header("cf-ray")?.substringAfterLast('-', "")?.trim().orEmpty() }
            if (endpoint.pingMethod == "GET") {
                resp.body?.bytes()
            } else {
                resp.body?.close()
            }
            check(code in 200..399) { "HTTP $code" }
            val tStart = reqStartNs.get().takeIf { it > 0L } ?: tFallbackStart
            val tEnd = respHeadersNs.get().takeIf { it >= tStart } ?: System.nanoTime()
            val rttMs = ((tEnd - tStart) / 1_000_000L).toInt().coerceAtLeast(1)
            val proto = listOf(protoRef.get(), tlsRef.get()).filter { it.isNotBlank() }.joinToString(" / ")
            ProbeSampleResult(rttMs = rttMs, protocol = proto, coloHeader = colo)
        }
    }.getOrNull()

    private fun verifyDownloadEndpointReadable(
        client: OkHttpClient,
        downloadUrl: String,
    ): Boolean = runCatching {
        val perCallClient = client.newBuilder()
            .callTimeout(3_500L, TimeUnit.MILLISECONDS)
            .build()
        val req = baseSpeedRequestBuilder(appendCacheBuster(downloadUrl, "chk"))
            .get()
            .header("Range", "bytes=0-1023")
            .build()
        perCallClient.newCall(req).execute().use { resp ->
            val code = resp.code
            val bytes = resp.body?.source()?.use { src ->
                val buf = ByteArray(1024)
                src.read(buf)
            } ?: 0
            (code == 200 || code == 206) && bytes > 0
        }
    }.getOrDefault(false)

    private suspend fun selectBestEndpoint(
        probeClient: OkHttpClient,
        server: SpeedTestServer,
    ): ResolvedSpeedEndpoint = coroutineScope {
        if (server == SpeedTestServer.INTERNATIONAL) return@coroutineScope cloudflareEndpoint
        val results = iranMirrors.map { candidate ->
            async(Dispatchers.IO) {
                val sample = probeEndpointHttpRtt(probeClient, candidate, timeoutMs = 3_500L)
                val dlOk = if (sample != null) verifyDownloadEndpointReadable(probeClient, candidate.downloadUrl) else false
                Triple(candidate, sample?.rttMs, dlOk)
            }
        }.awaitAll()
        results
            .filter { it.second != null && it.third }
            .minByOrNull { it.second!! }
            ?.first
            ?: results.filter { it.second != null }.minByOrNull { it.second!! }?.first
            ?: iranMirrors.first()
    }

    private fun probeUploadAcceptsPost(
        client: OkHttpClient,
        urlStr: String,
    ): Boolean = runCatching {
        val perCallClient = client.newBuilder()
            .callTimeout(4_500L, TimeUnit.MILLISECONDS)
            .build()
        val body = StreamingRandomPayloadBody(
            byteCount = 16L * 1024L,
            pattern = ByteArray(16 * 1024) { 0x41 },
            stopFlag = AtomicBoolean(false),
        )
        val req = baseSpeedRequestBuilder(appendCacheBuster(urlStr, "u"))
            .post(body)
            .build()
        perCallClient.newCall(req).execute().use { resp ->
            resp.body?.close()
            resp.code in 200..299
        }
    }.getOrDefault(false)

    private fun fetchCloudflareEdgeInfo(probeClient: OkHttpClient): CloudflareEdgeInfo? = runCatching {
        val shortClient = probeClient.newBuilder()
            .callTimeout(4_000L, TimeUnit.MILLISECONDS)
            .build()
        // 1. Primary: Cloudflare Speedtest /meta JSON (city, ASN, ISP, colo, httpProtocol)
        val metaInfo = runCatching {
            val req = baseSpeedRequestBuilder("https://speed.cloudflare.com/meta").get().build()
            shortClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val body = resp.peekBody(64L * 1024L).string()
                parseCloudflareMetaJson(body)
            }
        }.getOrNull()
        if (metaInfo != null && metaInfo.ip.isNotBlank()) return@runCatching metaInfo

        // 2. Fallback: Cloudflare /cdn-cgi/trace (guaranteed lightweight text)
        val traceReq = baseSpeedRequestBuilder("https://speed.cloudflare.com/cdn-cgi/trace").get().build()
        shortClient.newCall(traceReq).execute().use { resp ->
            if (!resp.isSuccessful) return@use null
            parseCloudflareTraceText(resp.peekBody(64L * 1024L).string())
        }
    }.getOrNull()

    suspend fun runSpeedTest(
        mode: SpeedTestMode,
        activeSocksPort: Int?,
        server: SpeedTestServer = SpeedTestServer.INTERNATIONAL,
        viaSystemVpn: Boolean = false,
        routeMode: SpeedTestRouteMode? = null,
        onProgress: (SpeedTestSnapshot) -> Unit,
    ): SpeedTestSnapshot = withContext(Dispatchers.IO) {
        val resolvedRoute = routeMode ?: when {
            activeSocksPort != null && activeSocksPort > 0 -> SpeedTestRouteMode.TUNNEL_SOCKS5
            viaSystemVpn -> SpeedTestRouteMode.SYSTEM_VPN
            else -> SpeedTestRouteMode.DIRECT_ISP
        }
        val viaTunnel = resolvedRoute.isTunneled
        val effectiveSocksPort = activeSocksPort?.takeIf { it > 0 }
        val testStartMs = System.currentTimeMillis()

        var snap = SpeedTestSnapshot(
            isRunning = true,
            server = server,
            mode = mode,
            phase = SpeedTestPhase.PING,
            progress = 0.03f,
            routedViaTunnel = viaTunnel,
            routeMode = resolvedRoute,
        )
        onProgress(snap)

        val probeClient = buildSpeedOkHttpClient(
            socksPort = effectiveSocksPort,
            connectTimeoutMs = 4_500L,
            readTimeoutMs = 5_000L,
            writeTimeoutMs = 5_000L,
            maxIdleConnections = 4,
        )
        val dataClient = buildSpeedOkHttpClient(
            socksPort = effectiveSocksPort,
            connectTimeoutMs = 6_000L,
            readTimeoutMs = 15_000L,
            writeTimeoutMs = 15_000L,
            maxIdleConnections = (mode.streams + 2).coerceAtLeast(4),
        )

        val cancelHandle = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching {
                    dataClient.dispatcher.cancelAll()
                    probeClient.dispatcher.cancelAll()
                }
            }
        }

        try {
            // 0. Select best live endpoint
            val endpoint = selectBestEndpoint(probeClient, server)
            snap = snap.copy(
                activeServerLabel = endpoint.displayName,
                exitLocation = if (server == SpeedTestServer.IRAN_DOMESTIC) "IR" else "",
            )
            onProgress(snap)

            // 0b. Edge Metadata: fetch Cloudflare /meta when testing International OR when verifying tunnel identity
            if (server == SpeedTestServer.INTERNATIONAL || viaTunnel) {
                fetchCloudflareEdgeInfo(probeClient)?.let { edge ->
                    snap = snap.copy(
                        exitIp = edge.ip,
                        exitLocation = if (server == SpeedTestServer.IRAN_DOMESTIC && !viaTunnel) "IR" else edge.loc,
                        exitCity = edge.city,
                        coloCode = if (server == SpeedTestServer.INTERNATIONAL) edge.colo else "",
                        ispName = edge.isp,
                        protocolLabel = edge.protocol.ifBlank { snap.protocolLabel },
                    )
                    onProgress(snap)
                }
            }

            // 1. Warm up TCP/SOCKS5/TLS keep-alive pool, then collect Idle Ping, Median, Max, Jitter & Packet Loss
            val warmup = probeEndpointHttpRtt(probeClient, endpoint, timeoutMs = 4_500L)
            if (warmup != null) {
                snap = snap.copy(
                    coloCode = snap.coloCode.ifBlank { if (server == SpeedTestServer.INTERNATIONAL) warmup.coloHeader else "" },
                    protocolLabel = snap.protocolLabel.ifBlank { warmup.protocol },
                )
            }

            val probeCount = if (mode == SpeedTestMode.GAMING) 16 else 10
            val latencies = mutableListOf<Int>()
            for (i in 0 until probeCount) {
                if (!currentCoroutineContext().isActive) {
                    return@withContext snap.copy(isRunning = false, phase = SpeedTestPhase.IDLE)
                }
                val res = probeEndpointHttpRtt(probeClient, endpoint, timeoutMs = 3_500L)
                if (res != null) {
                    latencies += res.rttMs
                    if (snap.protocolLabel.isBlank() && res.protocol.isNotBlank()) {
                        snap = snap.copy(protocolLabel = res.protocol)
                    }
                    if (server == SpeedTestServer.INTERNATIONAL && snap.coloCode.isBlank() && res.coloHeader.isNotBlank()) {
                        snap = snap.copy(coloCode = res.coloHeader)
                    }
                }
                val sorted = latencies.sorted()
                val minClean = sorted.firstOrNull()
                val medRtt = percentileInt(sorted, 0.50)
                val maxRtt = sorted.lastOrNull()
                val jitter = computeJitterMs(latencies)
                val sent = i + 1
                val loss = (((sent - latencies.size) * 100) / sent).coerceIn(0, 100)
                snap = snap.copy(
                    pingMs = minClean,
                    pingMinMs = minClean,
                    pingMedianMs = medRtt,
                    pingMaxMs = maxRtt,
                    probesSent = sent,
                    probesSucceeded = latencies.size,
                    jitterMs = jitter,
                    packetLossPct = loss,
                    progress = if (mode.includeThroughput) 0.04f + 0.14f * (sent.toFloat() / probeCount) else (sent.toFloat() / probeCount),
                )
                onProgress(snap)
                delay(75L)
            }

            if (latencies.isEmpty()) {
                val errSnap = snap.copy(
                    isRunning = false,
                    phase = SpeedTestPhase.ERROR,
                    testDurationMs = System.currentTimeMillis() - testStartMs,
                    errorMessage = "Could not reach ${endpoint.displayName}. Check your tunnel or internet connection.",
                )
                onProgress(errSnap)
                return@withContext errSnap
            }

            if (!mode.includeThroughput) {
                val verdict = computeQualityVerdict(
                    pingMs = snap.pingMs,
                    jitterMs = snap.jitterMs,
                    lossPct = snap.packetLossPct,
                    dlMbps = null,
                    ulMbps = null,
                    dlLoadedPingMs = null,
                    ulLoadedPingMs = null,
                )
                val done = snap.copy(
                    isRunning = false,
                    phase = SpeedTestPhase.DONE,
                    progress = 1f,
                    liveMbps = 0.0,
                    testDurationMs = System.currentTimeMillis() - testStartMs,
                    qualityVerdict = verdict,
                    completedAtEpochMs = System.currentTimeMillis(),
                )
                onProgress(done)
                return@withContext done
            }

            // 2. Multi-Stream Download Test + Download Loaded Latency (Bufferbloat)
            snap = snap.copy(phase = SpeedTestPhase.DOWNLOAD, progress = 0.20f, liveMbps = 0.0)
            onProgress(snap)

            val dlBytesTotal = AtomicLong(0L)
            val dlWarmupBytes = AtomicLong(0L)
            val dlWarmupMsActual = AtomicLong(0L)
            val dlWarmupCaptured = AtomicBoolean(false)
            val dlStop = AtomicBoolean(false)
            val dlLoadedSamples = mutableListOf<Int>()
            val dlIntervalBuckets = mutableListOf<Double>()

            val dlDownloadUrl = if (server == SpeedTestServer.INTERNATIONAL && mode.streams >= 6) {
                "https://speed.cloudflare.com/__down?bytes=50000000"
            } else {
                endpoint.downloadUrl
            }

            val dlStartMs = System.currentTimeMillis()
            val warmupMs = 1_500L

            coroutineScope {
                val workers = (0 until mode.streams).map { streamIdx ->
                    async(Dispatchers.IO) {
                        val buf = ByteArray(64 * 1024)
                        while (isActive && !dlStop.get()) {
                            val ok = runCatching {
                                val req = baseSpeedRequestBuilder(appendCacheBuster(dlDownloadUrl, "s$streamIdx"))
                                    .get()
                                    .build()
                                dataClient.newCall(req).execute().use { resp ->
                                    check(resp.isSuccessful)
                                    val encoding = resp.header("Content-Encoding")?.lowercase(Locale.US).orEmpty()
                                    check(encoding != "gzip" && encoding != "deflate" && encoding != "br") {
                                        "Compressed response blocked for byte accuracy"
                                    }
                                    val ins: InputStream = resp.body?.byteStream() ?: error("Empty body")
                                    ins.use { stream ->
                                        while (isActive && !dlStop.get()) {
                                            val n = stream.read(buf)
                                            if (n <= 0) break
                                            dlBytesTotal.addAndGet(n.toLong())
                                        }
                                    }
                                }
                                true
                            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(false)
                            if (!ok) delay(250L)
                        }
                    }
                }

                val loadedProbeJob = launch(Dispatchers.IO) {
                    delay(1_600L)
                    while (isActive && !dlStop.get()) {
                        probeEndpointHttpRtt(probeClient, endpoint, timeoutMs = 3_000L)?.let { sample ->
                            synchronized(dlLoadedSamples) { dlLoadedSamples += sample.rttMs }
                        }
                        delay(1_000L)
                    }
                }

                // Sliding 1.0s history + 500ms measurement buckets for artifact-free live dial & percentile stats
                val tickWindow = ArrayDeque<Pair<Long, Long>>() // Pair(elapsedNs, totalBytes)
                var bucketStartNs = System.nanoTime()
                var bucketStartBytes = 0L

                while (isActive) {
                    delay(250L)
                    val nowMs = System.currentTimeMillis()
                    val nowNs = System.nanoTime()
                    val elapsedMs = nowMs - dlStartMs
                    val curBytes = dlBytesTotal.get()

                    if (!dlWarmupCaptured.get() && elapsedMs >= warmupMs && curBytes > 0L) {
                        dlWarmupBytes.set(curBytes)
                        dlWarmupMsActual.set(elapsedMs)
                        dlWarmupCaptured.set(true)
                        bucketStartNs = nowNs
                        bucketStartBytes = curBytes
                    }

                    tickWindow.addLast(nowNs to curBytes)
                    while (tickWindow.size > 5 && (nowNs - tickWindow.first().first) > 1_050_000_000L) {
                        tickWindow.removeFirst()
                    }
                    val rollingMbps = if (tickWindow.size >= 2) {
                        val oldest = tickWindow.first()
                        val dtSec = ((nowNs - oldest.first).coerceAtLeast(250_000_000L)) / 1_000_000_000.0
                        ((curBytes - oldest.second).coerceAtLeast(0L) * 8.0) / dtSec / 1_000_000.0
                    } else 0.0

                    if (dlWarmupCaptured.get() && (nowNs - bucketStartNs) >= 500_000_000L) {
                        val bSec = (nowNs - bucketStartNs) / 1_000_000_000.0
                        val bMbps = ((curBytes - bucketStartBytes).coerceAtLeast(0L) * 8.0) / bSec / 1_000_000.0
                        if (bMbps > 0.0) dlIntervalBuckets += bMbps
                        bucketStartNs = nowNs
                        bucketStartBytes = curBytes
                    }

                    val sustainedMbps = if (dlWarmupCaptured.get() && elapsedMs > dlWarmupMsActual.get() + 450L) {
                        val activeSec = (elapsedMs - dlWarmupMsActual.get()) / 1_000.0
                        ((curBytes - dlWarmupBytes.get()).coerceAtLeast(0L) * 8.0) / activeSec / 1_000_000.0
                    } else if (curBytes > 0L && elapsedMs > 500L) {
                        rollingMbps
                    } else {
                        0.0
                    }

                    val loadedAvg = synchronized(dlLoadedSamples) {
                        if (dlLoadedSamples.isNotEmpty()) dlLoadedSamples.average().toInt() else null
                    }
                    val frac = (elapsedMs.toFloat() / mode.downloadDurationMs.toFloat()).coerceIn(0f, 1f)
                    snap = snap.copy(
                        liveMbps = if (rollingMbps > 0.0) rollingMbps else sustainedMbps,
                        downloadMbps = sustainedMbps.takeIf { it > 0.0 },
                        downloadedBytes = curBytes,
                        downloadLoadedPingMs = loadedAvg,
                        downloadSamples = (snap.downloadSamples + rollingMbps.toFloat()).takeLast(48),
                        progress = 0.20f + frac * 0.40f,
                    )
                    onProgress(snap)
                    if (elapsedMs >= mode.downloadDurationMs) break
                }
                dlStop.set(true)
                runCatching { dataClient.dispatcher.cancelAll() }
                loadedProbeJob.cancel()
                workers.forEach { it.cancel() }
            }

            val totalDlBytes = dlBytesTotal.get()
            val totalDlSec = ((System.currentTimeMillis() - dlStartMs).coerceAtLeast(250L)) / 1_000.0
            val fallbackTotalDl = if (totalDlBytes > 0L) (totalDlBytes * 8.0) / totalDlSec / 1_000_000.0 else null
            val finalDlMbps = trimmedMean(dlIntervalBuckets) ?: snap.downloadMbps?.takeIf { it > 0.0 } ?: fallbackTotalDl
            val sortedDlBuckets = dlIntervalBuckets.sorted()
            val dlP90 = percentileDouble(sortedDlBuckets, 0.90) ?: finalDlMbps
            val dlPeak = sortedDlBuckets.lastOrNull() ?: finalDlMbps

            snap = snap.copy(
                downloadMbps = finalDlMbps,
                downloadP90Mbps = dlP90,
                downloadPeakMbps = dlPeak,
                downloadedBytes = totalDlBytes,
                liveMbps = finalDlMbps ?: 0.0,
                progress = 0.60f,
            )
            onProgress(snap)

            // 3. Adaptive Multi-Stream Upload Test + Upload Loaded Latency
            // STRICT POLICY: Iran Domestic ONLY tests domestic upload endpoints; never silently substitutes Cloudflare!
            snap = snap.copy(phase = SpeedTestPhase.UPLOAD, progress = 0.62f, liveMbps = 0.0)
            onProgress(snap)

            val uploadUrlToUse: String? = when (server) {
                SpeedTestServer.INTERNATIONAL -> cloudflareEndpoint.uploadUrl
                SpeedTestServer.IRAN_DOMESTIC -> endpoint.uploadUrl?.takeIf { url ->
                    probeUploadAcceptsPost(probeClient, url)
                }
            }

            if (uploadUrlToUse == null) {
                val note = "Domestic upload endpoint did not accept HTTP POST; international fallback skipped for accuracy."
                val bloat = computeBufferbloatGrade(snap.pingMs, snap.downloadLoadedPingMs, null)
                val verdict = computeQualityVerdict(
                    pingMs = snap.pingMs,
                    jitterMs = snap.jitterMs,
                    lossPct = snap.packetLossPct,
                    dlMbps = finalDlMbps,
                    ulMbps = null,
                    dlLoadedPingMs = snap.downloadLoadedPingMs,
                    ulLoadedPingMs = null,
                )
                val finalSnap = snap.copy(
                    isRunning = false,
                    phase = if (finalDlMbps == null) SpeedTestPhase.ERROR else SpeedTestPhase.DONE,
                    uploadMbps = null,
                    uploadSupported = false,
                    uploadNote = note,
                    liveMbps = finalDlMbps ?: 0.0,
                    testDurationMs = System.currentTimeMillis() - testStartMs,
                    bufferbloatGrade = bloat,
                    qualityVerdict = verdict,
                    progress = 1f,
                    completedAtEpochMs = System.currentTimeMillis(),
                )
                onProgress(finalSnap)
                return@withContext finalSnap
            }

            val ulAckedBytes = AtomicLong(0L)
            val ulWarmupBytes = AtomicLong(0L)
            val ulWarmupActualMs = AtomicLong(0L)
            val ulWarmupCaptured = AtomicBoolean(false)
            val ulStop = AtomicBoolean(false)
            val ulLoadedSamples = mutableListOf<Int>()
            val ulBucketRates = mutableListOf<Double>()
            val ulAckCount = AtomicInteger(0)

            val initialChunkBytes = if ((snap.pingMs ?: 0) >= 220) 32L * 1024L else 64L * 1024L
            val patternBuf = ByteArray(32 * 1024) { ((it * 31) and 0x7F).toByte() }
            val ulStartMs = System.currentTimeMillis()

            coroutineScope {
                val workers = (0 until mode.streams).map { streamIdx ->
                    async(Dispatchers.IO) {
                        var chunkBytes = initialChunkBytes
                        while (isActive && !ulStop.get()) {
                            val reqStartNs = System.nanoTime()
                            val ok = runCatching {
                                val body = StreamingRandomPayloadBody(chunkBytes, patternBuf, ulStop)
                                val req = baseSpeedRequestBuilder(appendCacheBuster(uploadUrlToUse, "s$streamIdx"))
                                    .post(body)
                                    .build()
                                dataClient.newCall(req).execute().use { resp ->
                                    resp.body?.close()
                                    check(resp.isSuccessful)
                                }
                                true
                            }.onFailure { if (it is CancellationException) throw it }.getOrDefault(false)

                            if (ok) {
                                ulAckedBytes.addAndGet(chunkBytes)
                                ulAckCount.incrementAndGet()
                                val chunkMs = (System.nanoTime() - reqStartNs) / 1_000_000L
                                // Adaptive step: keep each POST chunk near ~0.45s - 1.2s
                                chunkBytes = when {
                                    chunkMs < 240L -> (chunkBytes * 2L).coerceAtMost(4L * 1024L * 1024L)
                                    chunkMs > 1_800L -> (chunkBytes / 2L).coerceAtLeast(16L * 1024L)
                                    else -> chunkBytes
                                }
                            } else {
                                // Back off chunk size if POST failed or timed out
                                chunkBytes = (chunkBytes / 2L).coerceAtLeast(16L * 1024L)
                                delay(250L)
                            }
                        }
                    }
                }

                val loadedProbeJob = launch(Dispatchers.IO) {
                    delay(1_600L)
                    while (isActive && !ulStop.get()) {
                        probeEndpointHttpRtt(probeClient, endpoint, timeoutMs = 3_000L)?.let { sample ->
                            synchronized(ulLoadedSamples) { ulLoadedSamples += sample.rttMs }
                        }
                        delay(1_000L)
                    }
                }

                var ulBucketStartNs = System.nanoTime()
                var ulBucketStartBytes = 0L

                while (isActive) {
                    delay(250L)
                    val nowMs = System.currentTimeMillis()
                    val nowNs = System.nanoTime()
                    val elapsedMs = nowMs - ulStartMs
                    val curBytes = ulAckedBytes.get()

                    if (!ulWarmupCaptured.get() && elapsedMs >= warmupMs && curBytes > 0L) {
                        ulWarmupBytes.set(curBytes)
                        ulWarmupActualMs.set(elapsedMs)
                        ulWarmupCaptured.set(true)
                        ulBucketStartNs = nowNs
                        ulBucketStartBytes = curBytes
                    }

                    // 1.0s non-overlapping aggregate ACK buckets prevent discrete-chunk arrival spikes
                    if (ulWarmupCaptured.get() && (nowNs - ulBucketStartNs) >= 1_000_000_000L) {
                        val bSec = (nowNs - ulBucketStartNs) / 1_000_000_000.0
                        val bBytes = (curBytes - ulBucketStartBytes).coerceAtLeast(0L)
                        if (bBytes > 0L) {
                            ulBucketRates += (bBytes * 8.0) / bSec / 1_000_000.0
                            ulBucketStartNs = nowNs
                            ulBucketStartBytes = curBytes
                        }
                    }

                    val sustainedMbps = when {
                        ulWarmupCaptured.get() && elapsedMs > ulWarmupActualMs.get() + 400L -> {
                            val activeSec = (elapsedMs - ulWarmupActualMs.get()) / 1_000.0
                            ((curBytes - ulWarmupBytes.get()).coerceAtLeast(0L) * 8.0) / activeSec / 1_000_000.0
                        }
                        curBytes > 0L && elapsedMs > 300L -> {
                            (curBytes * 8.0) / (elapsedMs / 1_000.0) / 1_000_000.0
                        }
                        else -> 0.0
                    }

                    val loadedAvg = synchronized(ulLoadedSamples) {
                        if (ulLoadedSamples.isNotEmpty()) ulLoadedSamples.average().toInt() else null
                    }
                    val frac = (elapsedMs.toFloat() / mode.uploadDurationMs.toFloat()).coerceIn(0f, 1f)
                    snap = snap.copy(
                        liveMbps = sustainedMbps,
                        uploadMbps = sustainedMbps.takeIf { it > 0.0 },
                        uploadedBytes = curBytes,
                        uploadLoadedPingMs = loadedAvg,
                        uploadSamples = (snap.uploadSamples + sustainedMbps.toFloat()).takeLast(48),
                        progress = 0.62f + frac * 0.36f,
                    )
                    onProgress(snap)
                    if (elapsedMs >= mode.uploadDurationMs) break
                }
                ulStop.set(true)
                runCatching { dataClient.dispatcher.cancelAll() }
                loadedProbeJob.cancel()
                workers.forEach { it.cancel() }
            }

            val totalUlBytes = ulAckedBytes.get()
            val totalUlSec = ((System.currentTimeMillis() - ulStartMs).coerceAtLeast(300L)) / 1_000.0
            val overallUlMbps = if (totalUlBytes > 0L) (totalUlBytes * 8.0) / totalUlSec / 1_000_000.0 else null
            val finalUlMbps = if (ulBucketRates.size >= 4) {
                trimmedMean(ulBucketRates) ?: overallUlMbps
            } else {
                overallUlMbps
            }
            val sortedUlBuckets = ulBucketRates.sorted()
            val ulP90 = if (ulBucketRates.size >= 4) (percentileDouble(sortedUlBuckets, 0.90) ?: finalUlMbps) else finalUlMbps
            val ulPeak = if (ulBucketRates.size >= 4) (sortedUlBuckets.lastOrNull() ?: finalUlMbps) else finalUlMbps

            val bloat = computeBufferbloatGrade(snap.pingMs, snap.downloadLoadedPingMs, snap.uploadLoadedPingMs)
            val verdict = computeQualityVerdict(
                pingMs = snap.pingMs,
                jitterMs = snap.jitterMs,
                lossPct = snap.packetLossPct,
                dlMbps = finalDlMbps,
                ulMbps = finalUlMbps,
                dlLoadedPingMs = snap.downloadLoadedPingMs,
                ulLoadedPingMs = snap.uploadLoadedPingMs,
            )

            val finalSnap = snap.copy(
                isRunning = false,
                phase = if (finalDlMbps == null && finalUlMbps == null) SpeedTestPhase.ERROR else SpeedTestPhase.DONE,
                downloadMbps = finalDlMbps,
                uploadMbps = finalUlMbps,
                uploadP90Mbps = ulP90,
                uploadPeakMbps = ulPeak,
                uploadedBytes = totalUlBytes,
                uploadNote = if (finalUlMbps == null) "Upload did not complete within test window" else snap.uploadNote,
                liveMbps = finalDlMbps ?: finalUlMbps ?: 0.0,
                testDurationMs = System.currentTimeMillis() - testStartMs,
                bufferbloatGrade = bloat,
                qualityVerdict = verdict,
                progress = 1f,
                completedAtEpochMs = System.currentTimeMillis(),
            )
            onProgress(finalSnap)
            finalSnap
        } finally {
            cancelHandle?.dispose()
            runCatching {
                dataClient.dispatcher.cancelAll()
                probeClient.dispatcher.cancelAll()
                dataClient.connectionPool.evictAll()
                probeClient.connectionPool.evictAll()
                dataClient.dispatcher.executorService.shutdown()
                probeClient.dispatcher.executorService.shutdown()
            }
        }
    }

    internal fun parseCloudflareMetaJson(jsonText: String): CloudflareEdgeInfo? {
        if (jsonText.isBlank() || !jsonText.trimStart().startsWith("{")) return null
        return runCatching {
            val meta = json.decodeFromString<CloudflareMetaResponse>(jsonText)
            if (meta.clientIp.isBlank()) return@runCatching null
            val ispLabel = listOfNotNull(
                meta.asn.takeIf { it > 0L }?.let { "AS$it" },
                meta.asOrganization.takeIf { it.isNotBlank() },
            ).joinToString(" ")
            CloudflareEdgeInfo(
                ip = meta.clientIp.trim(),
                loc = meta.country.trim().uppercase(Locale.US),
                city = meta.city.trim(),
                colo = meta.colo.trim().uppercase(Locale.US),
                isp = ispLabel,
                protocol = meta.httpProtocol.trim(),
            )
        }.getOrNull()
    }

    internal fun parseCloudflareTraceText(traceText: String): CloudflareEdgeInfo? {
        val map = traceText.lineSequence().mapNotNull { line ->
            val idx = line.indexOf('=')
            if (idx > 0) line.substring(0, idx).trim() to line.substring(idx + 1).trim() else null
        }.toMap()
        val ip = map["ip"].orEmpty()
        if (ip.isBlank()) return null
        val proto = listOfNotNull(
            map["http"]?.takeIf { it.isNotBlank() },
            map["tls"]?.takeIf { it.isNotBlank() },
        ).joinToString(" / ")
        return CloudflareEdgeInfo(
            ip = ip,
            loc = map["loc"].orEmpty().uppercase(Locale.US),
            colo = map["colo"].orEmpty().uppercase(Locale.US),
            protocol = proto,
        )
    }

    /** Ookla-style trimmed mean: drops top 10% and bottom 20% outlier samples for true sustained bandwidth. */
    internal fun trimmedMean(samples: List<Double>): Double? {
        if (samples.isEmpty()) return null
        if (samples.size < 4) return samples.average()
        val sorted = samples.sorted()
        val low = (sorted.size * 0.20).toInt()
        val high = (sorted.size * 0.90).toInt().coerceAtLeast(low + 1)
        return sorted.subList(low, high).average()
    }

    internal fun percentileDouble(sorted: List<Double>, p: Double): Double? {
        if (sorted.isEmpty()) return null
        val idx = (ceil(sorted.size * p).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    internal fun percentileInt(sorted: List<Int>, p: Double): Int? {
        if (sorted.isEmpty()) return null
        val idx = (ceil(sorted.size * p).toInt() - 1).coerceIn(0, sorted.lastIndex)
        return sorted[idx]
    }

    internal fun computeJitterMs(samples: List<Int>): Int {
        if (samples.size < 2) return 0
        var sumDiff = 0
        for (i in 1 until samples.size) {
            sumDiff += abs(samples[i] - samples[i - 1])
        }
        return sumDiff / (samples.size - 1)
    }

    internal fun computeBufferbloatGrade(
        idlePingMs: Int?,
        dlLoadedPingMs: Int?,
        ulLoadedPingMs: Int?,
    ): BufferbloatGrade? {
        val idle = idlePingMs ?: return null
        val maxLoaded = listOfNotNull(dlLoadedPingMs, ulLoadedPingMs).maxOrNull() ?: return null
        val delta = (maxLoaded - idle).coerceAtLeast(0)
        return when {
            delta <= 5 -> BufferbloatGrade.A_PLUS
            delta <= 30 -> BufferbloatGrade.A
            delta <= 60 -> BufferbloatGrade.B
            delta <= 200 -> BufferbloatGrade.C
            delta <= 400 -> BufferbloatGrade.D
            else -> BufferbloatGrade.F
        }
    }

    internal fun computeQualityVerdict(
        pingMs: Int?,
        jitterMs: Int?,
        lossPct: Int,
        dlMbps: Double?,
        ulMbps: Double?,
        dlLoadedPingMs: Int?,
        ulLoadedPingMs: Int?,
    ): SpeedTestQualityVerdict {
        val streaming = dlMbps?.let { dl ->
            when {
                dl >= 25.0 && lossPct <= 2 -> NetworkQualityTier.GREAT
                dl >= 8.0 && lossPct <= 4 -> NetworkQualityTier.GOOD
                dl >= 3.0 && lossPct <= 8 -> NetworkQualityTier.FAIR
                else -> NetworkQualityTier.POOR
            }
        }
        val gaming = pingMs?.let { ping ->
            val jit = jitterMs ?: 0
            val bloatDelta = listOfNotNull(dlLoadedPingMs, ulLoadedPingMs).maxOfOrNull { (it - ping).coerceAtLeast(0) } ?: 0
            when {
                lossPct == 0 && ping <= 65 && jit <= 15 && bloatDelta <= 35 -> NetworkQualityTier.GREAT
                lossPct <= 1 && ping <= 120 && jit <= 35 && bloatDelta <= 90 -> NetworkQualityTier.GOOD
                lossPct <= 3 && ping <= 190 && jit <= 65 -> NetworkQualityTier.FAIR
                else -> NetworkQualityTier.POOR
            }
        }
        val videoCalls = if (pingMs != null && dlMbps != null) {
            val ul = ulMbps ?: 0.0
            val jit = jitterMs ?: 0
            when {
                lossPct <= 1 && dlMbps >= 8.0 && ul >= 4.0 && pingMs <= 120 && jit <= 30 -> NetworkQualityTier.GREAT
                lossPct <= 2 && dlMbps >= 3.0 && ul >= 1.5 && pingMs <= 180 && jit <= 50 -> NetworkQualityTier.GOOD
                lossPct <= 5 && dlMbps >= 1.0 && ul >= 0.5 -> NetworkQualityTier.FAIR
                else -> NetworkQualityTier.POOR
            }
        } else null

        return SpeedTestQualityVerdict(
            streaming = streaming,
            gaming = gaming,
            videoCalls = videoCalls,
        )
    }

    private fun formatProtocolName(protocol: Protocol): String = when (protocol) {
        Protocol.HTTP_2 -> "h2"
        Protocol.HTTP_1_1 -> "http/1.1"
        Protocol.QUIC -> "h3"
        else -> protocol.toString()
    }

    private fun readExactBytes(ins: InputStream, buf: ByteArray) {
        var offset = 0
        while (offset < buf.size) {
            val n = ins.read(buf, offset, buf.size - offset)
            if (n < 0) throw IOException("Unexpected EOF during SOCKS5 handshake")
            offset += n
        }
    }
}
