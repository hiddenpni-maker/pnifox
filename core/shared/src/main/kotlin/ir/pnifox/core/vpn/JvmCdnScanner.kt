package ir.pnifox.core.vpn

import ir.pnifox.core.model.ScanStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.math.BigInteger
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.math.abs
import kotlin.random.Random

data class JvmScanCandidateResult(
    val ip: String,
    val port: Int,
    val provider: String,
    val latencyMs: Int,
    val minLatencyMs: Int = latencyMs,
    val lossPct: Double,
    val jitterMs: Int,
    val tlsHandshakeMs: Int? = null,
    val downloadSpeedKbps: Int = 0,
    val colo: String = "",
    val grade: String,
    val score: Double,
)

data class JvmScanProgress(
    val tested: Int,
    val total: Int,
    val healthy: Int,
    val phase: String = "quick",
)

data class RealEndpointProbeResult(
    val target: String,
    val resolvedIp: String,
    val port: Int,
    val sni: String,
    val tcpAvgMs: Int?,
    val tcpMinMs: Int?,
    val tcpMaxMs: Int?,
    val tcpJitterMs: Int,
    val tcpLossPct: Int,
    val tlsMs: Int?,
    val tlsProtocol: String,
    val tlsError: String,
    val quicUdpMs: Int?,
    val httpStatus: Int?,
    val colo: String,
    val localTunSuspected: Boolean,
    val isGenuinelyHealthy: Boolean,
    val summaryEn: String,
    val summaryFa: String,
)

object JvmCdnScanner {

    /**
     * Expands diverse random IPv4 samples across ALL supplied CIDR blocks instead of reading
     * linearly from the top of the list, using full 32-bit bitmask arithmetic for any /0../32 prefix.
     */
    fun expandCidrs(
        cidrs: List<String>,
        maxSamples: Int,
        excludeIps: Set<String> = emptySet(),
    ): List<String> {
        val cleaned = cidrs
            .flatMap { it.split(',', ';', '\n', '\r', '\t', ' ') }
            .map { it.trim().removePrefix("[").removeSuffix("]") }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .distinct()
        if (cleaned.isEmpty()) return emptyList()

        val singles = mutableListOf<String>()
        val cidrEntries = mutableListOf<Triple<Long, Int, Long>>()
        val ipv6Cidrs = mutableListOf<Pair<BigInteger, Int>>()
        for (token in cleaned.shuffled(Random)) {
            if (token.contains(':')) {
                if (token.contains('/')) {
                    val netIp = token.substringBefore('/')
                    val prefix = token.substringAfter('/').toIntOrNull()?.takeIf { it in 0..128 } ?: continue
                    val base = ipv6ToBigInt(netIp) ?: continue
                    val hostBits = 128 - prefix
                    val masked = if (hostBits == 128) BigInteger.ZERO else base.shiftRight(hostBits).shiftLeft(hostBits)
                    ipv6Cidrs += (masked to hostBits)
                } else {
                    val canonical = ipv6ToBigInt(token)?.let { bigIntToIpv6(it) }
                    if (canonical != null && canonical !in excludeIps) singles += canonical
                }
                continue
            }
            if (token.contains('-') && !token.contains('/')) {
                val startLong = ipToLong(token.substringBefore('-').trim())
                val endLong = ipToLong(token.substringAfter('-').trim())
                if (startLong != null && endLong != null && endLong >= startLong) {
                    val count = (endLong - startLong + 1L).coerceAtMost(maxSamples.toLong() * 2L)
                    val step = ((endLong - startLong + 1L) / count.coerceAtLeast(1L)).coerceAtLeast(1L)
                    var cur = startLong
                    while (cur <= endLong && singles.size < maxSamples * 2) {
                        val ipStr = longToIp(cur)
                        if (ipStr !in excludeIps) singles += ipStr
                        cur += step
                    }
                }
                continue
            }
            if (!token.contains('/')) {
                if (isIpv4(token) && token !in excludeIps) singles += token
                continue
            }
            val netIp = token.substringBefore('/')
            val prefix = token.substringAfter('/').toIntOrNull()?.takeIf { it in 0..32 } ?: continue
            val base = ipToLong(netIp) ?: continue
            val hostBits = 32 - prefix
            val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl hostBits) and 0xFFFFFFFFL
            val netAddr = base and mask
            val totalHosts = if (hostBits >= 32) 0xFFFFFFFFL else 1L shl hostBits
            cidrEntries += Triple(netAddr, hostBits, totalHosts)
        }

        val picked = linkedSetOf<String>()
        singles.forEach { if (picked.size < maxSamples) picked += it }
        if (ipv6Cidrs.isNotEmpty()) {
            val v6Target = if (cidrEntries.isEmpty()) maxSamples else (maxSamples - picked.size) / 2
            var v6Guard = 0
            val v6Order = ipv6Cidrs.indices.shuffled(Random).toMutableList()
            var v6Idx = 0
            while (picked.size < maxSamples && picked.size < singles.size + v6Target && v6Guard < maxSamples * 6) {
                v6Guard++
                if (v6Idx >= v6Order.size) {
                    v6Order.shuffle(Random)
                    v6Idx = 0
                }
                val (netAddr, hostBits) = ipv6Cidrs[v6Order[v6Idx++]]
                val candidate = if (hostBits <= 0) {
                    bigIntToIpv6(netAddr)
                } else {
                    val randBytes = ByteArray(16).also { Random.nextBytes(it) }
                    val randBig = BigInteger(1, randBytes)
                    val hostMask = BigInteger.ONE.shiftLeft(hostBits).subtract(BigInteger.ONE)
                    bigIntToIpv6(netAddr.or(randBig.and(hostMask)))
                }
                if (candidate !in excludeIps) picked += candidate
            }
        }
        if (cidrEntries.isEmpty()) return picked.take(maxSamples)

        // Round-robin across ALL shuffled prefixes first so 100 samples span up to 100 distinct subnets
        var guard = 0
        val maxGuard = maxSamples * 6
        var idx = 0
        val order = cidrEntries.indices.shuffled(Random).toMutableList()
        while (picked.size < maxSamples && guard < maxGuard) {
            guard++
            if (idx >= order.size) {
                order.shuffle(Random)
                idx = 0
            }
            val (netAddr, hostBits, totalHosts) = cidrEntries[order[idx++]]
            val ipLong = when {
                totalHosts <= 2L -> netAddr
                hostBits <= 24 -> {
                    val off = Random.nextLong(1L, totalHosts - 1L)
                    (netAddr + off) and 0xFFFFFFFFL
                }
                else -> {
                    // For /8../7 large supernets, randomize both /24 subnet index and host bits
                    val span = totalHosts - 2L
                    val off = 1L + (Random.nextLong() and 0x7FFFFFFFFFFFFFFFL) % span
                    (netAddr + off) and 0xFFFFFFFFL
                }
            }
            val ip = longToIp(ipLong)
            if (ip !in excludeIps) picked += ip
        }
        return picked.take(maxSamples)
    }

    /**
     * Two-phase high-throughput scanner:
     * 1) High-concurrency quick TCP sieve (64x default) drops unreachable/blocked IPs in ~1.1s.
     * 2) Deep probe verifies RTT stability, jitter, loss, TLS + SNI handshake, and optional HTTP trace/speed.
     */
    suspend fun scanCandidates(
        ips: List<String>,
        ports: List<Int> = listOf(443),
        provider: String = "cloudflare",
        sni: String = "speed.cloudflare.com",
        style: ScanStyle = ScanStyle.TURBO_FAST,
        testTls: Boolean = true,
        measureColoAndSpeed: Boolean = false,
        gentleMode: Boolean = false,
        excludeIps: Set<String> = emptySet(),
        concurrencyOverride: Int? = null,
        timeoutMsOverride: Int? = null,
        onProgress: (JvmScanProgress) -> Unit = {},
        onResult: (JvmScanCandidateResult) -> Unit = {},
    ): List<JvmScanCandidateResult> = withContext(Dispatchers.IO) {
        val cleanPorts = ports.filter { it in 1..65535 }.distinct().ifEmpty { listOf(443) }
        val candidates = buildList {
            for (ip in ips) {
                if (ip in excludeIps) continue
                for (p in cleanPorts) add(ip to p)
            }
        }.shuffled(Random)
        if (candidates.isEmpty()) return@withContext emptyList()

        val total = candidates.size
        val phase1Tested = AtomicInteger(0)
        val healthyCount = AtomicInteger(0)
        val phase1Workers = if (gentleMode) 6 else (concurrencyOverride ?: style.concurrency).coerceIn(4, 96)
        val quickTimeout = (timeoutMsOverride?.div(2) ?: style.quickTimeoutMs).coerceIn(500, 5000)
        val deepTimeout = (timeoutMsOverride ?: (style.quickTimeoutMs * 2)).coerceIn(1000, 8000)
        val quickSem = Semaphore(phase1Workers)

        // Phase 1: Ultra-fast parallel reachability screen (tracks actual responding port)
        val alive = coroutineScope {
            candidates.map { (ip, port) ->
                async {
                    quickSem.withPermit {
                        val hit = measureQuickProbe(ip, port, provider, quickTimeout)
                        val t = phase1Tested.incrementAndGet()
                        onProgress(JvmScanProgress(tested = t, total = total, healthy = healthyCount.get(), phase = "quick"))
                        if (hit != null) Triple(ip, hit.first, hit.second) else null
                    }
                }
            }.awaitAll().filterNotNull().distinctBy { it.first to it.second }
        }

        if (alive.isEmpty()) {
            onProgress(JvmScanProgress(tested = total, total = total, healthy = 0, phase = "done"))
            return@withContext emptyList()
        }

        // Phase 2: Deep multi-sample RTT + real TLS/SNI + speed/colo on surviving live candidates
        val deepSem = Semaphore(if (gentleMode) 4 else 24)
        val phase2Done = AtomicInteger(0)
        val results = coroutineScope {
            alive.sortedBy { it.third }.map { (ip, actualPort, firstRtt) ->
                async {
                    deepSem.withPermit {
                        val isPureUdpPort = actualPort in setOf(2408, 500, 4500, 1701)
                        val res = deepVerifyCandidate(
                            ip = ip,
                            port = actualPort,
                            firstRttMs = firstRtt,
                            provider = provider,
                            sni = sni,
                            attempts = style.deepAttempts,
                            timeoutMs = deepTimeout,
                            testTls = testTls && !isPureUdpPort && actualPort != 80,
                            measureColoAndSpeed = measureColoAndSpeed && !isPureUdpPort && actualPort != 80 && !provider.equals("warp", ignoreCase = true),
                        )
                        val done2 = phase2Done.incrementAndGet()
                        if (res.lossPct < 100.0) {
                            healthyCount.incrementAndGet()
                            onResult(res)
                            onProgress(JvmScanProgress(tested = done2, total = alive.size, healthy = healthyCount.get(), phase = "deep"))
                            res
                        } else {
                            onProgress(JvmScanProgress(tested = done2, total = alive.size, healthy = healthyCount.get(), phase = "deep"))
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull()
        }
        results.sortedByDescending { it.score }
    }

    suspend fun scanIps(
        ips: List<String>,
        port: Int = 443,
        provider: String = "cloudflare",
        sni: String = "speed.cloudflare.com",
        attempts: Int = 2,
        timeoutMs: Int = 2500,
        concurrency: Int = 48,
        onProgress: (JvmScanProgress) -> Unit = {},
        onResult: (JvmScanCandidateResult) -> Unit = {},
    ): List<JvmScanCandidateResult> = scanCandidates(
        ips = ips,
        ports = listOf(port),
        provider = provider,
        sni = sni,
        style = ScanStyle.TURBO_FAST.let {
            if (attempts >= 3) ScanStyle.BALANCED_TLS else it
        },
        testTls = port != 2408 && port != 80,
        measureColoAndSpeed = false,
        concurrencyOverride = concurrency,
        timeoutMsOverride = timeoutMs,
        onProgress = onProgress,
        onResult = onResult,
    )

    private fun isLocalOrPrivateIp(ip: String): Boolean {
        val clean = ip.trim().removePrefix("[").removeSuffix("]").lowercase()
        if (clean == "::" || clean == "::1" || clean.startsWith("fc") || clean.startsWith("fd") || clean.startsWith("fe80:") || clean.startsWith("ff")) return true
        val v4Part = if (clean.startsWith("::ffff:")) clean.removePrefix("::ffff:") else clean
        val parts = v4Part.split('.')
        if (parts.size != 4) return false
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        return a == 0 || a == 127 || a == 10 || a >= 224 || (a == 192 && b == 168) ||
            (a == 172 && b in 16..31) || (a == 100 && b in 64..127) ||
            (a == 169 && b == 254) || (a == 198 && b in 18..19)
    }

    private fun deepVerifyCandidate(
        ip: String,
        port: Int,
        firstRttMs: Int,
        provider: String,
        sni: String,
        attempts: Int,
        timeoutMs: Int,
        testTls: Boolean,
        measureColoAndSpeed: Boolean,
    ): JvmScanCandidateResult {
        val latencies = mutableListOf(firstRttMs)
        repeat((attempts - 1).coerceIn(0, 4)) {
            val ms = measureQuickProbeMs(ip, port, provider, timeoutMs)
            if (ms != null) latencies += ms
        }

        val rawAvg = latencies.average().toInt().coerceAtLeast(1)
        val isPrivateIp = isLocalOrPrivateIp(ip)
        val likelyLocalTunTcp = !isPrivateIp && rawAvg <= 5 && port !in setOf(2408, 500, 4500, 1701, 80)

        var tlsMs: Int? = null
        var speedKbps = 0
        var colo = ""
        if (testTls || likelyLocalTunTcp) {
            runCatching {
                val isWarpMasqueEdge = provider.equals("warp", ignoreCase = true) || isCloudflareWarpMasqueIp(ip)
                val factory = if (isWarpMasqueEdge) {
                    warpDiagnosticSslFactory
                } else {
                    SSLSocketFactory.getDefault() as SSLSocketFactory
                }
                Socket().use { raw ->
                    raw.connect(InetSocketAddress(ip, port), timeoutMs)
                    raw.soTimeout = timeoutMs
                    val tStart = System.nanoTime()
                    (factory.createSocket(raw, ip, port, true) as SSLSocket).use { tls ->
                        tls.soTimeout = timeoutMs
                        val cleanSni = MasqueSniScanner.normalizeSni(sni)
                        if (cleanSni.isNotBlank()) {
                            val params = tls.sslParameters
                            params.serverNames = listOf(SNIHostName(cleanSni))
                            tls.sslParameters = params
                        }
                        tls.startHandshake()
                        if (!tls.session.isValid || tls.session.cipherSuite.contains("NULL", ignoreCase = true)) {
                            error("Invalid TLS session")
                        }
                        tlsMs = ((System.nanoTime() - tStart) / 1_000_000L).toInt().coerceAtLeast(1)

                        if (measureColoAndSpeed) {
                            val reqHost = cleanSni.ifBlank { "speed.cloudflare.com" }
                            val path = if (provider.equals("cloudflare", true)) "/__down?bytes=32768" else "/"
                            val req = "GET $path HTTP/1.1\r\nHost: $reqHost\r\nConnection: close\r\n\r\n"
                            val dlStart = System.nanoTime()
                            tls.outputStream.write(req.toByteArray(Charsets.US_ASCII))
                            tls.outputStream.flush()
                            val buf = ByteArray(4096)
                            var totalRead = 0
                            val preview = StringBuilder()
                            while (totalRead < 65_536 && !Thread.currentThread().isInterrupted) {
                                val n = tls.inputStream.read(buf)
                                if (n <= 0) break
                                totalRead += n
                                if (preview.length < 512) {
                                    preview.append(String(buf, 0, n.coerceAtMost(512), Charsets.US_ASCII))
                                }
                            }
                            val elapsedMs = ((System.nanoTime() - dlStart) / 1_000_000L).coerceAtLeast(1L)
                            if (totalRead > 0) {
                                speedKbps = (((totalRead * 8.0) / 1000.0) / (elapsedMs / 1000.0)).toInt().coerceAtLeast(1)
                            }
                            val hdr = preview.toString()
                            CF_RAY_COLO_REGEX
                                .find(hdr)
                                ?.let { colo = it.groupValues[1] }
                            if (colo.isBlank() && (hdr.contains("AkamaiGHost", true) || hdr.contains("x-akamai", true))) {
                                colo = "Akamai"
                            } else if (colo.isBlank() && hdr.contains("fastly", true)) {
                                colo = "Fastly"
                            }
                        }
                    }
                }
            }
        }

        val avg = if (likelyLocalTunTcp && tlsMs != null) tlsMs!! else rawAvg
        val min = if (likelyLocalTunTcp && tlsMs != null) tlsMs!! else latencies.min()
        val jitter = if (likelyLocalTunTcp) 0 else if (latencies.size >= 2) abs(latencies.max() - latencies.min()) else 1
        val tlsFailedWhenRequested = testTls && tlsMs == null
        val lossPct = if ((likelyLocalTunTcp && tlsMs == null) || tlsFailedWhenRequested) {
            100.0
        } else {
            (((attempts - latencies.size).coerceAtLeast(0).toDouble()) / attempts.toDouble()) * 100.0
        }
        var score = (1000.0 / avg.toDouble()) * (1.0 - (lossPct / 100.0)) - (jitter * 0.15)
        if (tlsMs != null) score += 1.5
        if (tlsFailedWhenRequested) score *= 0.25
        if (speedKbps >= 500) score += 2.0 else if (speedKbps >= 150) score += 1.0
        val grade = when {
            tlsFailedWhenRequested -> "C"
            lossPct == 0.0 && avg <= 160 && (!testTls || tlsMs != null) -> "S+"
            lossPct <= 10.0 && avg <= 260 -> "A"
            lossPct <= 25.0 && avg <= 420 -> "B"
            else -> "C"
        }
        return JvmScanCandidateResult(
            ip = ip,
            port = port,
            provider = provider,
            latencyMs = avg,
            minLatencyMs = min,
            lossPct = lossPct,
            jitterMs = jitter,
            tlsHandshakeMs = tlsMs,
            downloadSpeedKbps = speedKbps,
            colo = colo,
            grade = grade,
            score = score,
        )
    }

    private val warpDiagnosticSslFactory: SSLSocketFactory by lazy {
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
        }.getOrElse { SSLSocketFactory.getDefault() as SSLSocketFactory }
    }

    private fun isCloudflareWarpMasqueIp(ip: String): Boolean {
        val c = ip.trim()
        return c.startsWith("162.159.192.") ||
            c.startsWith("162.159.193.") ||
            c.startsWith("162.159.197.") ||
            c.startsWith("162.159.198.") ||
            c.startsWith("162.159.199.") ||
            c.startsWith("2606:4700:103:")
    }

    fun parseTargetHostPort(raw: String, defaultPort: Int = 443): Pair<String, Int>? {
        val clean = raw.trim()
            .removePrefix("https://")
            .removePrefix("http://")
            .substringBefore('/')
            .trim()
        if (clean.isBlank()) return null
        if (clean.startsWith("[")) {
            val closeIdx = clean.indexOf(']')
            if (closeIdx <= 1) return null
            val host = clean.substring(1, closeIdx).trim()
            val after = clean.substring(closeIdx + 1)
            val port = if (after.startsWith(":")) {
                after.removePrefix(":").toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            } else defaultPort
            return host to port
        }
        val colonCount = clean.count { it == ':' }
        if (colonCount > 1) {
            // Bare IPv6 address without port
            return clean to defaultPort
        }
        if (colonCount == 1) {
            val host = clean.substringBefore(':').trim()
            val port = clean.substringAfter(':').trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: return null
            if (host.isBlank()) return null
            return host to port
        }
        return clean to defaultPort
    }

    /**
     * Real, zero-fake live endpoint & IP ping tester.
     * Runs 4 real TCP connects, a real TLS+SNI handshake, a real UDP QUIC Version-Negotiation probe,
     * and an HTTP trace check over TLS. Never marks a bare DPI-spoofed TCP SYN-ACK as healthy.
     */
    suspend fun probeRealEndpoint(
        rawTarget: String,
        sni: String = "chess.com",
        sampleCount: Int = 4,
        timeoutMs: Int = 3000,
    ): RealEndpointProbeResult = withContext(Dispatchers.IO) {
        val parsed = parseTargetHostPort(rawTarget)
            ?: return@withContext RealEndpointProbeResult(
                target = rawTarget.trim(),
                resolvedIp = "",
                port = 443,
                sni = sni.trim(),
                tcpAvgMs = null,
                tcpMinMs = null,
                tcpMaxMs = null,
                tcpJitterMs = 0,
                tcpLossPct = 100,
                tlsMs = null,
                tlsProtocol = "",
                tlsError = "Invalid IP / host format",
                quicUdpMs = null,
                httpStatus = null,
                colo = "",
                localTunSuspected = false,
                isGenuinelyHealthy = false,
                summaryEn = "Invalid IP or host:port format.",
                summaryFa = "فرمت آی‌پی یا دامنه نامعتبر است.",
            )

        val (host, port) = parsed
        val resolvedIp = runCatching { InetAddress.getByName(host).hostAddress.orEmpty() }.getOrDefault("")
        if (resolvedIp.isBlank()) {
            return@withContext RealEndpointProbeResult(
                target = rawTarget.trim(),
                resolvedIp = "",
                port = port,
                sni = sni.trim(),
                tcpAvgMs = null,
                tcpMinMs = null,
                tcpMaxMs = null,
                tcpJitterMs = 0,
                tcpLossPct = 100,
                tlsMs = null,
                tlsProtocol = "",
                tlsError = "DNS resolution failed",
                quicUdpMs = null,
                httpStatus = null,
                colo = "",
                localTunSuspected = false,
                isGenuinelyHealthy = false,
                summaryEn = "DNS lookup failed for $host.",
                summaryFa = "دامنه $host قابل تبدیل به آی‌پی نیست (خطای DNS).",
            )
        }

        val samples = sampleCount.coerceIn(2, 6)
        val tcpTimes = mutableListOf<Int>()
        val tcpPort = if (port in setOf(2408, 500, 4500, 1701)) 443 else port
        repeat(samples) {
            val ms = measureTcpConnectMs(resolvedIp, tcpPort, timeoutMs)
            if (ms != null) tcpTimes += ms
        }
        val tcpLossPct = (((samples - tcpTimes.size).coerceAtLeast(0) * 100) / samples)
        val tcpMin = tcpTimes.minOrNull()
        val tcpMax = tcpTimes.maxOrNull()
        val tcpAvg = if (tcpTimes.isNotEmpty()) tcpTimes.average().toInt().coerceAtLeast(1) else null
        val tcpJitter = if (tcpTimes.size >= 2) (tcpMax!! - tcpMin!!) else 0
        val localTunSuspected = !isLocalOrPrivateIp(resolvedIp) && tcpAvg != null && tcpAvg <= 5

        // Real UDP QUIC Version-Negotiation probe
        val quicPort = if (port == 2408) 500 else port
        val quicUdpMs = measureUdpQuicVersionNegMs(resolvedIp, quicPort, timeoutMs)
            ?: if (quicPort != 443) measureUdpQuicVersionNegMs(resolvedIp, 443, timeoutMs) else null

        // Real TLS + SNI handshake + optional HTTP trace
        var tlsMs: Int? = null
        var tlsProto = ""
        var tlsErr = ""
        var httpStatus: Int? = null
        var colo = ""
        val cleanSni = MasqueSniScanner.normalizeSni(sni).ifBlank { if (!isIpv4(host) && !host.contains(':')) host else "chess.com" }
        val isWarpEdge = isCloudflareWarpMasqueIp(resolvedIp)
        runCatching {
            val factory = if (isWarpEdge) warpDiagnosticSslFactory else (SSLSocketFactory.getDefault() as SSLSocketFactory)
            Socket().use { raw ->
                raw.connect(InetSocketAddress(resolvedIp, tcpPort), timeoutMs)
                raw.soTimeout = timeoutMs
                val t0 = System.nanoTime()
                (factory.createSocket(raw, resolvedIp, tcpPort, true) as SSLSocket).use { tls ->
                    tls.soTimeout = timeoutMs
                    if (cleanSni.isNotBlank()) {
                        val params = tls.sslParameters
                        params.serverNames = listOf(SNIHostName(cleanSni))
                        tls.sslParameters = params
                    }
                    tls.startHandshake()
                    if (!tls.session.isValid || tls.session.cipherSuite.contains("NULL", ignoreCase = true)) {
                        error("Invalid TLS session")
                    }
                    tlsMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                    tlsProto = tls.session.protocol.orEmpty()

                    // Attempt lightweight HTTP probe over the real TLS connection
                    runCatching {
                        val req = "HEAD /cdn-cgi/trace HTTP/1.1\r\nHost: $cleanSni\r\nConnection: close\r\n\r\n"
                        tls.outputStream.write(req.toByteArray(Charsets.US_ASCII))
                        tls.outputStream.flush()
                        val buf = ByteArray(1024)
                        val n = tls.inputStream.read(buf)
                        if (n > 0) {
                            val hdr = String(buf, 0, n, Charsets.US_ASCII)
                            Regex("""HTTP/\d\.\d\s+(\d{3})""").find(hdr)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let {
                                httpStatus = it
                            }
                            CF_RAY_COLO_REGEX.find(hdr)?.let { colo = it.groupValues[1] }
                        }
                    }
                }
            }
        }.onFailure { err ->
            tlsErr = err.message?.take(80) ?: err.javaClass.simpleName
        }

        val healthy = (tlsMs != null && !localTunSuspected) || quicUdpMs != null || (tlsMs != null && localTunSuspected && httpStatus != null)
        val summaryEn = when {
            healthy && localTunSuspected ->
                "Reachable via active VPN/TUN (TLS ${tlsMs}ms). Disconnect VPN for raw ISP latency."
            healthy ->
                buildString {
                    append("Healthy endpoint! ")
                    if (tlsMs != null) append("TLS($cleanSni) ${tlsMs}ms ($tlsProto) ")
                    if (quicUdpMs != null) append("• UDP/QUIC ${quicUdpMs}ms ")
                    if (colo.isNotBlank()) append("• Colo $colo")
                }.trim()
            tcpAvg != null && tlsMs == null && quicUdpMs == null ->
                "TCP answered (${tcpAvg}ms) BUT TLS & QUIC both FAILED — likely DPI SNI block or fake SYN-ACK."
            else ->
                "Unreachable (100% loss on TCP, TLS, and QUIC UDP)."
        }
        val summaryFa = when {
            healthy && localTunSuspected ->
                "پاسخ از داخل VPN فعال دریافت شد (TLS ${tlsMs}ms). برای پینگ واقعی اپراتور، VPN را موقتاً قطع کنید."
            healthy ->
                buildString {
                    append("اندپوینت سالم و واقعی است! ")
                    if (tlsMs != null) append("TLS($cleanSni): ${tlsMs}ms ($tlsProto) ")
                    if (quicUdpMs != null) append("• UDP/QUIC: ${quicUdpMs}ms ")
                    if (colo.isNotBlank()) append("• دیتاسنتر: $colo")
                }.trim()
            tcpAvg != null && tlsMs == null && quicUdpMs == null ->
                "فقط TCP جواب داد (${tcpAvg}ms) ولی هم TLS و هم QUIC رد شدند — احتمال فیلتر SNI یا پاسخ فیک DPI!"
            else ->
                "غیرقابل دسترس (۱۰۰٪ پکت‌لاس روی TCP، TLS و QUIC)."
        }

        RealEndpointProbeResult(
            target = rawTarget.trim(),
            resolvedIp = resolvedIp,
            port = port,
            sni = cleanSni,
            tcpAvgMs = tcpAvg,
            tcpMinMs = tcpMin,
            tcpMaxMs = tcpMax,
            tcpJitterMs = tcpJitter,
            tcpLossPct = tcpLossPct,
            tlsMs = tlsMs,
            tlsProtocol = tlsProto,
            tlsError = tlsErr,
            quicUdpMs = quicUdpMs,
            httpStatus = httpStatus,
            colo = colo,
            localTunSuspected = localTunSuspected,
            isGenuinelyHealthy = healthy,
            summaryEn = summaryEn,
            summaryFa = summaryFa,
        )
    }

    private fun measureQuickProbeMs(ip: String, port: Int, provider: String, timeoutMs: Int): Int? =
        measureQuickProbe(ip, port, provider, timeoutMs)?.second

    /**
     * Returns (actualRespondingPort to rttMs) so fallback ports (e.g. TCP/UDP 443 when 2408 is blocked)
     * are reported accurately instead of returning a misleading port number.
     */
    private fun measureQuickProbe(ip: String, port: Int, provider: String, timeoutMs: Int): Pair<Int, Int>? {
        val isUdpWarpPort = port in setOf(2408, 500, 4500, 1701)
        if (isUdpWarpPort) {
            val udpPort = if (port == 2408) 500 else port
            measureUdpQuicVersionNegMs(ip, udpPort, timeoutMs)?.let { return udpPort to it }
            measureUdpQuicVersionNegMs(ip, 443, timeoutMs)?.let { return 443 to it }
            measureTcpConnectMs(ip, 443, timeoutMs)?.let { return 443 to it }
            return null
        }
        if (provider.equals("warp", ignoreCase = true) && port in setOf(443, 4443, 8443, 8095)) {
            measureUdpQuicVersionNegMs(ip, port, timeoutMs)?.let { return port to it }
            measureTcpConnectMs(ip, port, timeoutMs)?.let { return port to it }
            return null
        }
        return measureTcpConnectMs(ip, port, timeoutMs)?.let { port to it }
    }

    /**
     * Sends an RFC-9000 1200-byte QUIC Initial packet with a GREASE version (0x1a2a3a4a).
     * Active QUIC/MASQUE endpoints reply immediately with a QUIC Version Negotiation packet,
     * giving real 1x UDP RTT and confirming UDP is not blocked by the ISP.
     */
    private fun measureUdpQuicVersionNegMs(ip: String, port: Int, timeoutMs: Int): Int? = try {
        val pkt = ByteArray(1200)
        pkt[0] = 0xC0.toByte() // Long header + Fixed bit + Initial
        pkt[1] = 0x1A; pkt[2] = 0x2A; pkt[3] = 0x3A; pkt[4] = 0x4A // GREASE version
        pkt[5] = 8 // DCID len
        for (i in 0 until 8) pkt[6 + i] = Random.nextInt(256).toByte()
        pkt[14] = 8 // SCID len
        for (i in 0 until 8) pkt[15 + i] = Random.nextInt(256).toByte()
        DatagramSocket().use { sock ->
            sock.soTimeout = timeoutMs.coerceIn(600, 3500)
            val addr = InetAddress.getByName(ip)
            val t0 = System.nanoTime()
            sock.send(DatagramPacket(pkt, pkt.size, addr, port))
            val rx = ByteArray(512)
            val resp = DatagramPacket(rx, rx.size)
            sock.receive(resp)
            val isQuicLongHeader = resp.length >= 7 && (rx[0].toInt() and 0x80) != 0
            val isQuicVersionNeg = isQuicLongHeader && rx[1] == 0.toByte() && rx[2] == 0.toByte() && rx[3] == 0.toByte() && rx[4] == 0.toByte()
            if (isQuicVersionNeg || (isQuicLongHeader && resp.length >= 16)) {
                ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
            } else {
                null
            }
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private fun measureTcpConnectMs(ip: String, port: Int, timeoutMs: Int): Int? = try {
        val start = System.nanoTime()
        Socket().use { s -> s.connect(InetSocketAddress(ip, port), timeoutMs) }
        ((System.nanoTime() - start) / 1_000_000L).toInt().coerceAtLeast(1)
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Throwable) {
        null
    }

    private val CF_RAY_COLO_REGEX = Regex("cf-ray:\\s*[0-9a-fA-F]+-([A-Z]{3})", RegexOption.IGNORE_CASE)
    private val IPV4_LITERAL_REGEX = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    private fun isIpv4(s: String): Boolean =
        IPV4_LITERAL_REGEX.matches(s)

    private fun ipv6ToBigInt(raw: String): BigInteger? = runCatching {
        val clean = raw.trim().removePrefix("[").removeSuffix("]")
        if (!clean.contains(':')) return null
        val bytes = InetAddress.getByName(clean).address
        if (bytes.size != 16) return null
        BigInteger(1, bytes)
    }.getOrNull()

    private fun bigIntToIpv6(value: BigInteger): String {
        val raw = value.toByteArray()
        val buf = ByteArray(16)
        val srcStart = if (raw.size > 16) raw.size - 16 else 0
        val copyLen = minOf(raw.size, 16)
        System.arraycopy(raw, srcStart, buf, 16 - copyLen, copyLen)
        return InetAddress.getByAddress(buf).hostAddress ?: "::1"
    }

    private fun ipToLong(ip: String): Long? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        var acc = 0L
        for (p in parts) {
            val v = p.toIntOrNull() ?: return null
            if (v !in 0..255) return null
            acc = (acc shl 8) or v.toLong()
        }
        return acc
    }

    private fun longToIp(v: Long): String =
        "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"

    fun exportResultsTxt(results: List<JvmScanCandidateResult>): String =
        results.joinToString("\n") { it.ip }

    private fun csvEscape(raw: String): String {
        val safe = raw.replace("\r", "").replace("\n", " ")
        return if (safe.contains(',') || safe.contains('"')) "\"${safe.replace("\"", "\"\"")}\"" else safe
    }

    fun exportResultsCsv(results: List<JvmScanCandidateResult>): String = buildString {
        appendLine("IP,Port,LatencyMs,JitterMs,LossPct,TlsMs,DownloadKbps,Colo,Grade")
        results.forEach { r ->
            appendLine("${csvEscape(r.ip)},${r.port},${r.latencyMs},${r.jitterMs},${r.lossPct.toInt()},${r.tlsHandshakeMs ?: ""},${r.downloadSpeedKbps},${csvEscape(r.colo)},${csvEscape(r.grade)}")
        }
    }
}
