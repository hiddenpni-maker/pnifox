package ir.pnifox.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.SecureRandom
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

enum class RadarOverallStatus(val labelFa: String, val labelEn: String) {
    IDLE("آماده بررسی", "Ready"),
    SCANNING("در حال پایش زنده...", "Scanning live..."),
    NORMAL("پایدار", "Normal"),
    DEGRADED("اختلال نسبی / فیلترینگ", "Degraded / Throttled"),
    SEVERE_DISRUPTION("اختلال شدید بین‌الملل", "Severe Disruption"),
    NATIONAL_INTERNET("حالت اینترنت ملی", "National Internet Mode"),
    OFFLINE("بدون اتصال شبکه", "Offline"),
}

enum class ProbeVerdict(val labelFa: String, val labelEn: String) {
    OK("باز", "OK"),
    DNS_POISONED("جعل DNS", "DNS Poisoned"),
    DPI_TLS_RESET("فیلتر DPI", "DPI Reset"),
    BLOCKED_OR_TIMEOUT("تایم‌اوت", "Timeout"),
}

data class LocalSiteProbeResult(
    val nameFa: String,
    val nameEn: String,
    val host: String,
    val isDomestic: Boolean,
    val verdict: ProbeVerdict,
    val resolvedIp: String? = null,
    val latencyMs: Int? = null,
    val detail: String = "",
)

data class OperatorBgpSnapshot(
    val asn: Int,
    val nameFa: String,
    val nameEn: String,
    val currentPrefixes: Int? = null,
    val maxPrefixes6h: Int? = null,
    val healthPercent: Int? = null,
    val available: Boolean = false,
)

data class OoniServiceSnapshot(
    val testName: String,
    val labelFa: String,
    val labelEn: String,
    val okCount: Int,
    val anomalyCount: Int,
    val confirmedCount: Int,
    val failureCount: Int,
    val totalCount: Int,
) {
    val disruptedPercent: Int
        get() = if (totalCount <= 0) 0 else (((anomalyCount + confirmedCount) * 100.0) / totalCount).toInt().coerceIn(0, 100)
}

data class IranRadarSnapshot(
    val isScanning: Boolean = false,
    val lastUpdatedEpochMs: Long = 0L,
    val usedSocksProxyForGlobalApis: Boolean = false,
    val overallStatus: RadarOverallStatus = RadarOverallStatus.IDLE,
    val recommendationFa: String = "",
    val recommendationEn: String = "",
    // Layer 1: Global infrastructure (IODA + OONI) — null means unavailable, NEVER fake
    val iodaMeritNtPercent: Double? = null,
    val iodaMeritNtSeries: List<Double> = emptyList(),
    val iodaBgpPrefixes: Int? = null,
    val iodaActivePingBlocks: Int? = null,
    val iodaActiveAlertCount: Int? = null,
    val iodaAvailable: Boolean = false,
    val iodaError: String? = null,
    val operators: List<OperatorBgpSnapshot> = emptyList(),
    val ooniServices: List<OoniServiceSnapshot> = emptyList(),
    val ooniAvailable: Boolean = false,
    val ooniError: String? = null,
    // Layer 2: Live on-device local ISP probes
    val domesticProbes: List<LocalSiteProbeResult> = emptyList(),
    val internationalProbes: List<LocalSiteProbeResult> = emptyList(),
    val dnsPoisoningDetected: Boolean? = null,
    val dohReachable: Boolean? = null,
    val udpReachable: Boolean? = null,
)

object IranInternetRadarEngine {

    private val json = Json { ignoreUnknownKeys = true }

    private data class OperatorSpec(val asn: Int, val nameFa: String, val nameEn: String)
    private data class ProbeTarget(val nameFa: String, val nameEn: String, val host: String, val isDomestic: Boolean)

    private val IRAN_OPERATORS = listOf(
        OperatorSpec(197207, "همراه اول", "MCI"),
        OperatorSpec(44244, "ایرانسل", "Irancell"),
        OperatorSpec(58224, "مخابرات", "TCI"),
        OperatorSpec(31549, "شاتل", "Shatel"),
        OperatorSpec(57218, "رایتل", "Rightel"),
        OperatorSpec(43754, "آسیاتک", "Asiatech"),
        OperatorSpec(50810, "مبین‌نت", "MobinNet"),
        OperatorSpec(42337, "رسپینا", "Respina"),
    )

    private val LOCAL_TARGETS = listOf(
        ProbeTarget("دیجی‌کالا", "Digikala", "digikala.com", isDomestic = true),
        ProbeTarget("آپارات", "Aparat", "aparat.com", isDomestic = true),
        ProbeTarget("ورزش۳", "Varzesh3", "varzesh3.com", isDomestic = true),
        ProbeTarget("گوگل", "Google", "google.com", isDomestic = false),
        ProbeTarget("گیت‌هاب", "GitHub", "github.com", isDomestic = false),
        ProbeTarget("کلودفلر", "Cloudflare", "cloudflare.com", isDomestic = false),
        ProbeTarget("ویکی‌پدیا", "Wikipedia", "wikipedia.org", isDomestic = false),
    )

    private val OONI_LABELS = mapOf(
        "web_connectivity" to ("وب‌سایت‌ها" to "Websites"),
        "telegram" to ("تلگرام" to "Telegram"),
        "whatsapp" to ("واتساپ" to "WhatsApp"),
        "signal" to ("سیگنال" to "Signal"),
        "facebook_messenger" to ("مسنجر" to "Messenger"),
        "psiphon" to ("سایفون" to "Psiphon"),
        "tor" to ("تور (Tor)" to "Tor"),
        "stunreachability" to ("تماس صوتی" to "VoIP / STUN"),
    )

    private val OONI_ORDER = listOf(
        "web_connectivity",
        "telegram",
        "whatsapp",
        "signal",
        "psiphon",
        "tor",
        "stunreachability",
        "facebook_messenger",
    )

    suspend fun runFullScan(
        activeSocksPort: Int? = null,
        onPartialUpdate: (IranRadarSnapshot) -> Unit = {},
    ): IranRadarSnapshot = withContext(Dispatchers.IO) {
        val initial = IranRadarSnapshot(
            isScanning = true,
            overallStatus = RadarOverallStatus.SCANNING,
            usedSocksProxyForGlobalApis = activeSocksPort != null && activeSocksPort > 0,
        )
        onPartialUpdate(initial)

        val nowSec = System.currentTimeMillis() / 1000L
        val from6h = nowSec - 6 * 3600L
        val from24h = nowSec - 24 * 3600L

        val directClient = buildHttpClient(socksPort = null, timeoutSec = 9L)
        val proxyClient = activeSocksPort?.takeIf { it > 0 }?.let { buildHttpClient(socksPort = it, timeoutSec = 9L) }

        val cancelHandle = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                runCatching { directClient.dispatcher.cancelAll() }
                runCatching { proxyClient?.dispatcher?.cancelAll() }
            }
        }

        try {
            coroutineScope {
            // Layer 2: Live on-device local probes (always direct on device network)
            val siteProbesDeferred = LOCAL_TARGETS.map { target ->
                async { probeLocalSite(target) }
            }
            val dnsPoisonDeferred = async { checkSystemDnsPoisoning() }
            val dohDeferred = async { checkDohReachable(directClient) }
            val udpDeferred = async { checkUdpDnsReachable() }

            // Layer 1: Global infrastructure APIs (prefer active SOCKS5 proxy, fallback to direct)
            val meritDeferred = async {
                fetchJsonWithFallback(
                    url = "https://api.ioda.inetintel.cc.gatech.edu/v2/signals/raw/country/IR?from=$from6h&until=$nowSec&datasource=merit-nt",
                    proxyClient = proxyClient,
                    directClient = directClient,
                )
            }
            val bgpDeferred = async {
                fetchJsonWithFallback(
                    url = "https://api.ioda.inetintel.cc.gatech.edu/v2/signals/raw/country/IR?from=$from6h&until=$nowSec&datasource=bgp",
                    proxyClient = proxyClient,
                    directClient = directClient,
                )
            }
            val ping24Deferred = async {
                fetchJsonWithFallback(
                    url = "https://api.ioda.inetintel.cc.gatech.edu/v2/signals/raw/country/IR?from=$from6h&until=$nowSec&datasource=ping-slash24",
                    proxyClient = proxyClient,
                    directClient = directClient,
                )
            }
            val alertsDeferred = async {
                fetchJsonWithFallback(
                    url = "https://api.ioda.inetintel.cc.gatech.edu/v2/outages/alerts?entityType=country&entityCode=IR&from=$from24h&until=$nowSec",
                    proxyClient = proxyClient,
                    directClient = directClient,
                )
            }
            val ooniSince = formatUtcDate(System.currentTimeMillis() - 24 * 3600_000L)
            val ooniDeferred = async {
                fetchJsonWithFallback(
                    url = "https://api.ooni.io/api/v1/aggregation?probe_cc=IR&since=$ooniSince&axis_x=test_name",
                    proxyClient = proxyClient,
                    directClient = directClient,
                )
            }
            val operatorDeferreds = IRAN_OPERATORS.map { op ->
                async {
                    val res = fetchJsonWithFallback(
                        url = "https://api.ioda.inetintel.cc.gatech.edu/v2/signals/raw/asn/${op.asn}?from=$from6h&until=$nowSec&datasource=bgp",
                        proxyClient = proxyClient,
                        directClient = directClient,
                    )
                    val series = res.body?.let { parseIodaNumericSeries(it, "bgp") }.orEmpty()
                    if (series.isNotEmpty()) {
                        val latest = series.last().toInt()
                        val peak = series.max().toInt().coerceAtLeast(1)
                        val pct = ((latest * 100.0) / peak).toInt().coerceIn(0, 100)
                        OperatorBgpSnapshot(
                            asn = op.asn,
                            nameFa = op.nameFa,
                            nameEn = op.nameEn,
                            currentPrefixes = latest,
                            maxPrefixes6h = peak,
                            healthPercent = pct,
                            available = true,
                        )
                    } else {
                        OperatorBgpSnapshot(
                            asn = op.asn,
                            nameFa = op.nameFa,
                            nameEn = op.nameEn,
                            available = false,
                        )
                    }
                }
            }

            // Collect Layer 2 first and emit partial update so user sees live local results immediately
            val siteProbes = siteProbesDeferred.awaitAll()
            val domestic = siteProbes.filter { it.isDomestic }
            val international = siteProbes.filter { !it.isDomestic }
            val dnsPoison = dnsPoisonDeferred.await()
            val dohOk = dohDeferred.await()
            val udpOk = udpDeferred.await()

            onPartialUpdate(
                initial.copy(
                    domesticProbes = domestic,
                    internationalProbes = international,
                    dnsPoisoningDetected = dnsPoison,
                    dohReachable = dohOk,
                    udpReachable = udpOk,
                ),
            )

            // Collect Layer 1 results
            val meritRes = meritDeferred.await()
            val bgpRes = bgpDeferred.await()
            val ping24Res = ping24Deferred.await()
            val alertsRes = alertsDeferred.await()
            val ooniRes = ooniDeferred.await()
            val operators = operatorDeferreds.awaitAll()

            val meritSeries = meritRes.body?.let { parseIodaNumericSeries(it, "merit-nt") }.orEmpty()
            val bgpSeries = bgpRes.body?.let { parseIodaNumericSeries(it, "bgp") }.orEmpty()
            val ping24Series = ping24Res.body?.let { parseIodaNumericSeries(it, "ping-slash24") }.orEmpty()
            val alertCount = alertsRes.body?.let { parseIodaAlertCount(it) }

            val iodaAvailable = meritSeries.isNotEmpty() || bgpSeries.isNotEmpty() || ping24Series.isNotEmpty()
            val iodaError = if (iodaAvailable) null else (meritRes.error ?: bgpRes.error ?: "No response")

            val ooniServices = ooniRes.body?.let { parseOoniAggregation(it) }.orEmpty()
            val ooniAvailable = ooniServices.isNotEmpty()
            val ooniError = if (ooniAvailable) null else (ooniRes.error ?: "No response")

            val usedProxy = listOf(meritRes, bgpRes, ping24Res, alertsRes, ooniRes).any { it.usedProxy } ||
                (proxyClient != null && operators.any { it.available })
            val meritLatest = meritSeries.lastOrNull()
            val bgpLatest = bgpSeries.lastOrNull()?.toInt()
            val ping24Latest = ping24Series.lastOrNull()?.toInt()

            val (status, recFa, recEn) = classifyOverallStatus(
                domesticProbes = domestic,
                internationalProbes = international,
                meritNtPercent = meritLatest,
                dnsPoisoned = dnsPoison,
                udpReachable = udpOk,
                dohReachable = dohOk,
            )

            IranRadarSnapshot(
                isScanning = false,
                lastUpdatedEpochMs = System.currentTimeMillis(),
                usedSocksProxyForGlobalApis = usedProxy,
                overallStatus = status,
                recommendationFa = recFa,
                recommendationEn = recEn,
                iodaMeritNtPercent = meritLatest,
                iodaMeritNtSeries = meritSeries.takeLast(36),
                iodaBgpPrefixes = bgpLatest,
                iodaActivePingBlocks = ping24Latest,
                iodaActiveAlertCount = alertCount,
                iodaAvailable = iodaAvailable,
                iodaError = iodaError,
                operators = operators,
                ooniServices = ooniServices,
                ooniAvailable = ooniAvailable,
                ooniError = ooniError,
                domesticProbes = domestic,
                internationalProbes = international,
                dnsPoisoningDetected = dnsPoison,
                dohReachable = dohOk,
                udpReachable = udpOk,
            )
            }
        } finally {
            cancelHandle?.dispose()
            runCatching { directClient.dispatcher.cancelAll() }
            runCatching { directClient.dispatcher.executorService.shutdown() }
            runCatching { directClient.connectionPool.evictAll() }
            proxyClient?.let { pc ->
                runCatching { pc.dispatcher.executorService.shutdown() }
                runCatching { pc.connectionPool.evictAll() }
            }
        }
    }

    private data class FetchResult(
        val body: String? = null,
        val usedProxy: Boolean = false,
        val error: String? = null,
    )

    private fun fetchJsonWithFallback(
        url: String,
        proxyClient: OkHttpClient?,
        directClient: OkHttpClient,
    ): FetchResult {
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "pnifox-radar/3.3")
            .build()
        val attempts = buildList {
            if (proxyClient != null) add(proxyClient to true)
            add(directClient to false)
        }
        var lastError: String? = null
        val isIodaHost = url.startsWith("https://api.ioda.inetintel.cc.gatech.edu/")
        var sawTlsTrustFailure = false
        for ((client, isProxy) in attempts) {
            val res = runCatching {
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    resp.peekBody(1024L * 1024L).string()
                }
            }
            if (res.isSuccess && res.getOrNull()?.isNotBlank() == true) {
                return FetchResult(body = res.getOrNull(), usedProxy = isProxy)
            }
            val ex = res.exceptionOrNull()
            if (isIodaHost && isTlsTrustFailure(ex)) {
                sawTlsTrustFailure = true
            }
            lastError = ex?.message ?: "Request failed"
        }
        if (isIodaHost && sawTlsTrustFailure) {
            // Some older Android trust stores lack "SSL.com TLS ECC Root CA 2022" (issuer of api.ioda.inetintel.cc.gatech.edu).
            // Retry with system roots + the pinned official SSL.com root CA certificate (never disables TLS validation).
            val fallbackAttempts = buildList {
                if (proxyClient != null) add(buildIodaTlsFallbackClient(proxyClient) to true)
                add(buildIodaTlsFallbackClient(directClient) to false)
            }
            for ((fbClient, isProxy) in fallbackAttempts) {
                val res = runCatching {
                    fbClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        resp.peekBody(1024L * 1024L).string()
                    }
                }
                if (res.isSuccess && res.getOrNull()?.isNotBlank() == true) {
                    return FetchResult(body = res.getOrNull(), usedProxy = isProxy)
                }
                lastError = res.exceptionOrNull()?.message ?: lastError
            }
        }
        return FetchResult(body = null, usedProxy = false, error = lastError)
    }

    private fun isTlsTrustFailure(ex: Throwable?): Boolean {
        var cur = ex
        while (cur != null) {
            if (cur is CertPathValidatorException) return true
            val msg = cur.message.orEmpty()
            if (msg.contains("CertPathValidatorException", ignoreCase = true) ||
                msg.contains("Trust anchor", ignoreCase = true) ||
                msg.contains("PKIX path building failed", ignoreCase = true)
            ) {
                return true
            }
            cur = cur.cause
        }
        return false
    }

    private fun buildIodaTlsFallbackClient(base: OkHttpClient): OkHttpClient {
        val sysTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(null as KeyStore?)
        }
        val sysTm = sysTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        val extraCert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(SSL_COM_TLS_ECC_ROOT_CA_2022_PEM.toByteArray(Charsets.US_ASCII))) as X509Certificate
        val extraKs = KeyStore.getInstance(KeyStore.getDefaultType()).apply {
            load(null, null)
            setCertificateEntry("sslcom_tls_ecc_root_ca_2022", extraCert)
        }
        val extraTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply {
            init(extraKs)
        }
        val extraTm = extraTmf.trustManagers.filterIsInstance<X509TrustManager>().first()
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                sysTm.checkClientTrusted(chain, authType)
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                try {
                    sysTm.checkServerTrusted(chain, authType)
                } catch (_: CertificateException) {
                    extraTm.checkServerTrusted(chain, authType)
                }
            }

            override fun getAcceptedIssuers(): Array<X509Certificate> =
                sysTm.acceptedIssuers + extraTm.acceptedIssuers
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }
        return base.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { hostname, session ->
                hostname.equals("api.ioda.inetintel.cc.gatech.edu", ignoreCase = true) &&
                    HttpsURLConnection.getDefaultHostnameVerifier().verify(hostname, session)
            }
            .build()
    }

    private val radarDohBootstrapClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .callTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private fun antiPoisonDirectDns(): Dns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            val sys = runCatching { Dns.SYSTEM.lookup(hostname) }.getOrDefault(emptyList())
            val cleanSys = sys.filterNot { isPoisonedIranDnsIp(it.hostAddress) }
            if (cleanSys.isNotEmpty()) return cleanSys

            val encodedHost = java.net.URLEncoder.encode(hostname, "UTF-8")
            for (dohUrl in listOf(
                "https://1.1.1.1/dns-query?name=$encodedHost&type=A",
                "https://1.0.0.1/dns-query?name=$encodedHost&type=A",
                "https://8.8.8.8/resolve?name=$encodedHost&type=A",
            )) {
                val resolved = runCatching {
                    val req = Request.Builder()
                        .url(dohUrl)
                        .header("Accept", "application/dns-json")
                        .build()
                    radarDohBootstrapClient.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) return@use emptyList()
                        val obj = json.parseToJsonElement(r.peekBody(64L * 1024L).string()) as? JsonObject ?: return@use emptyList()
                        val answers = obj["Answer"] as? JsonArray ?: return@use emptyList()
                        answers.mapNotNull { el ->
                            val ans = el as? JsonObject ?: return@mapNotNull null
                            val type = ans["type"]?.jsonPrimitive?.intOrNull
                            val data = ans["data"]?.jsonPrimitive?.content?.trim()
                            if (type == 1 && !data.isNullOrBlank() && !isPoisonedIranDnsIp(data)) {
                                InetAddress.getByName(data)
                            } else {
                                null
                            }
                        }
                    }
                }.getOrDefault(emptyList())
                if (resolved.isNotEmpty()) return resolved
            }
            return sys
        }
    }

    private fun buildHttpClient(socksPort: Int?, timeoutSec: Long): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(timeoutSec, TimeUnit.SECONDS)
            .readTimeout(timeoutSec, TimeUnit.SECONDS)
            .callTimeout(timeoutSec + 2L, TimeUnit.SECONDS)
            .followRedirects(true)
        if (socksPort != null && socksPort > 0) {
            ir.pnifox.core.vpn.LocalSocksSessionAuth.applySocks5RemoteDns(builder, socksPort)
        } else {
            builder.proxy(Proxy.NO_PROXY)
            builder.dns(antiPoisonDirectDns())
        }
        return builder.build()
    }

    private fun probeLocalSite(target: ProbeTarget): LocalSiteProbeResult {
        val t0 = System.nanoTime()
        val resolvedIp = runCatching {
            val addrs = InetAddress.getAllByName(target.host)
            addrs.firstOrNull { it is Inet4Address }?.hostAddress ?: addrs.firstOrNull()?.hostAddress
        }.getOrNull()

        if (resolvedIp == null) {
            return LocalSiteProbeResult(
                nameFa = target.nameFa,
                nameEn = target.nameEn,
                host = target.host,
                isDomestic = target.isDomestic,
                verdict = ProbeVerdict.BLOCKED_OR_TIMEOUT,
                detail = "DNS resolution failed",
            )
        }
        if (isPoisonedIranDnsIp(resolvedIp)) {
            return LocalSiteProbeResult(
                nameFa = target.nameFa,
                nameEn = target.nameEn,
                host = target.host,
                isDomestic = target.isDomestic,
                verdict = ProbeVerdict.DNS_POISONED,
                resolvedIp = resolvedIp,
                latencyMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1),
                detail = "Poisoned IP ($resolvedIp)",
            )
        }

        // Step 1: Raw TCP connect on 443
        val tcpOk = runCatching {
            Socket(Proxy.NO_PROXY).use { sock ->
                sock.connect(InetSocketAddress(resolvedIp, 443), 3_500)
            }
            true
        }.getOrDefault(false)

        if (!tcpOk) {
            return LocalSiteProbeResult(
                nameFa = target.nameFa,
                nameEn = target.nameEn,
                host = target.host,
                isDomestic = target.isDomestic,
                verdict = ProbeVerdict.BLOCKED_OR_TIMEOUT,
                resolvedIp = resolvedIp,
                detail = "TCP 443 timeout",
            )
        }

        // Step 2: TLS + SNI handshake (detects DPI/SNI RST/drop when TCP succeeds)
        val tlsResult = runCatching {
            Socket(Proxy.NO_PROXY).use { raw ->
                raw.connect(InetSocketAddress(resolvedIp, 443), 3_500)
                raw.soTimeout = 3_500
                val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                (sslFactory.createSocket(raw, target.host, 443, true) as SSLSocket).use { ssl ->
                    val params = ssl.sslParameters
                    params.serverNames = listOf(SNIHostName(target.host))
                    params.endpointIdentificationAlgorithm = "HTTPS"
                    ssl.sslParameters = params
                    ssl.startHandshake()
                }
            }
            true
        }
        val elapsedMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
        return if (tlsResult.getOrDefault(false)) {
            LocalSiteProbeResult(
                nameFa = target.nameFa,
                nameEn = target.nameEn,
                host = target.host,
                isDomestic = target.isDomestic,
                verdict = ProbeVerdict.OK,
                resolvedIp = resolvedIp,
                latencyMs = elapsedMs,
                detail = "TLS OK",
            )
        } else {
            LocalSiteProbeResult(
                nameFa = target.nameFa,
                nameEn = target.nameEn,
                host = target.host,
                isDomestic = target.isDomestic,
                verdict = ProbeVerdict.DPI_TLS_RESET,
                resolvedIp = resolvedIp,
                latencyMs = elapsedMs,
                detail = tlsResult.exceptionOrNull()?.javaClass?.simpleName ?: "TLS reset",
            )
        }
    }

    private fun checkSystemDnsPoisoning(): Boolean? {
        val testHosts = listOf("twitter.com", "telegram.org")
        var anyResolved = false
        for (h in testHosts) {
            val ips = runCatching { InetAddress.getAllByName(h).mapNotNull { it.hostAddress } }.getOrNull()
            if (!ips.isNullOrEmpty()) {
                anyResolved = true
                if (ips.any { isPoisonedIranDnsIp(it) }) return true
            }
        }
        return if (anyResolved) false else null
    }

    private fun checkDohReachable(directClient: OkHttpClient): Boolean {
        val urls = listOf(
            "https://1.1.1.1/dns-query?name=example.com&type=A",
            "https://1.0.0.1/dns-query?name=example.com&type=A",
            "https://8.8.8.8/resolve?name=example.com&type=A",
        )
        for (u in urls) {
            val ok = runCatching {
                val req = Request.Builder()
                    .url(u)
                    .header("Accept", "application/dns-json")
                    .build()
                directClient.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun checkUdpDnsReachable(): Boolean {
        // Standard minimal DNS A-query for "example.com" to 1.1.1.1:53 over UDP
        val query = byteArrayOf(
            0x12, 0x34, 0x01, 0x00, 0x00, 0x01, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
            0x07, 'e'.code.toByte(), 'x'.code.toByte(), 'a'.code.toByte(), 'm'.code.toByte(),
            'p'.code.toByte(), 'l'.code.toByte(), 'e'.code.toByte(),
            0x03, 'c'.code.toByte(), 'o'.code.toByte(), 'm'.code.toByte(),
            0x00, 0x00, 0x01, 0x00, 0x01,
        )
        for (resolver in listOf("1.1.1.1", "8.8.8.8")) {
            val ok = runCatching {
                DatagramSocket().use { sock ->
                    sock.soTimeout = 2_200
                    val dest = InetAddress.getByName(resolver)
                    sock.send(DatagramPacket(query, query.size, dest, 53))
                    val resp = ByteArray(512)
                    val packet = DatagramPacket(resp, resp.size)
                    sock.receive(packet)
                    packet.length >= 12 &&
                        resp[0] == 0x12.toByte() &&
                        resp[1] == 0x34.toByte() &&
                        (resp[2].toInt() and 0x80) != 0 &&
                        (resp[3].toInt() and 0x0F) == 0
                }
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    fun isPoisonedIranDnsIp(ip: String?): Boolean {
        val clean = ip?.trim().orEmpty()
        if (clean.isEmpty()) return false
        return clean == "0.0.0.0" ||
            clean == "::" ||
            clean.startsWith("10.10.34.") ||
            clean.startsWith("10.10.35.") ||
            clean.startsWith("10.10.36.")
    }

    fun parseIodaNumericSeries(rawJson: String, targetDatasource: String): List<Double> {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return emptyList()
        val outerData = root["data"] as? JsonArray ?: return emptyList()
        val seriesList = outerData.firstOrNull() as? JsonArray ?: return emptyList()
        for (item in seriesList) {
            val obj = item as? JsonObject ?: continue
            val ds = obj["datasource"]?.jsonPrimitive?.content.orEmpty()
            if (!ds.equals(targetDatasource, ignoreCase = true)) continue
            val values = obj["values"] as? JsonArray ?: continue
            val out = ArrayList<Double>(values.size)
            for (v in values) {
                val prim = v as? JsonPrimitive ?: continue
                val num = prim.doubleOrNull ?: continue
                if (!num.isNaN() && !num.isInfinite()) out += num
            }
            return out
        }
        return emptyList()
    }

    fun parseIodaAlertCount(rawJson: String): Int? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val data = root["data"] as? JsonArray ?: return null
        return data.size
    }

    fun parseOoniAggregation(rawJson: String): List<OoniServiceSnapshot> {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return emptyList()
        val results = root["result"] as? JsonArray ?: return emptyList()
        val byName = mutableMapOf<String, OoniServiceSnapshot>()
        for (el in results) {
            val obj = el as? JsonObject ?: continue
            val name = obj["test_name"]?.jsonPrimitive?.content.orEmpty()
            val labels = OONI_LABELS[name] ?: continue
            val ok = obj["ok_count"]?.jsonPrimitive?.intOrNull ?: 0
            val anom = obj["anomaly_count"]?.jsonPrimitive?.intOrNull ?: 0
            val conf = obj["confirmed_count"]?.jsonPrimitive?.intOrNull ?: 0
            val fail = obj["failure_count"]?.jsonPrimitive?.intOrNull ?: 0
            val total = obj["measurement_count"]?.jsonPrimitive?.intOrNull ?: (ok + anom + conf + fail)
            if (total <= 0) continue
            byName[name] = OoniServiceSnapshot(
                testName = name,
                labelFa = labels.first,
                labelEn = labels.second,
                okCount = ok,
                anomalyCount = anom,
                confirmedCount = conf,
                failureCount = fail,
                totalCount = total,
            )
        }
        return OONI_ORDER.mapNotNull { byName[it] }
    }

    fun classifyOverallStatus(
        domesticProbes: List<LocalSiteProbeResult>,
        internationalProbes: List<LocalSiteProbeResult>,
        meritNtPercent: Double?,
        dnsPoisoned: Boolean?,
        udpReachable: Boolean?,
        dohReachable: Boolean?,
    ): Triple<RadarOverallStatus, String, String> {
        val domOk = domesticProbes.count { it.verdict == ProbeVerdict.OK }
        val intlOk = internationalProbes.count { it.verdict == ProbeVerdict.OK }
        val intlDpi = internationalProbes.count { it.verdict == ProbeVerdict.DPI_TLS_RESET }

        if (domesticProbes.isNotEmpty() && domOk == 0 && intlOk == 0 && meritNtPercent == null) {
            return Triple(
                RadarOverallStatus.OFFLINE,
                "اتصال اینترنت برقرار نیست؛ وای‌فای یا دیتای موبایل را بررسی کنید.",
                "No internet connectivity detected. Check Wi-Fi or mobile data.",
            )
        }
        if (domesticProbes.isNotEmpty() && domOk > 0 && internationalProbes.isNotEmpty() && intlOk == 0) {
            return Triple(
                RadarOverallStatus.NATIONAL_INTERNET,
                "سایت‌های داخلی باز هستند ولی مسیر بین‌الملل قطع است؛ از حالت اضطراری (DNSTT یا MHR Relay) استفاده کنید.",
                "Domestic sites work but international paths are blocked. Try Emergency mode (DNSTT or MHR Relay).",
            )
        }
        if (meritNtPercent != null && meritNtPercent < 30.0) {
            return Triple(
                RadarOverallStatus.SEVERE_DISRUPTION,
                "اختلال شدید زیرساختی در دسترسی بین‌الملل ایران ثبت شده؛ PNIFOX Core (H2/TCP) یا MHR Relay پیشنهاد می‌شود.",
                "Severe international disruption reported by IODA. Prefer PNIFOX Core (H2/TCP) or MHR Relay.",
            )
        }
        if (intlOk < internationalProbes.size || (meritNtPercent != null && meritNtPercent < 70.0) || udpReachable == false) {
            val hintFa = when {
                udpReachable == false -> "UDP روی خط شما محدود/بسته است؛ برای اتصال پایدارتر از PNIFOX Core (حالت H2/TCP) یا OpenRung/VLESS استفاده کنید."
                intlDpi > 0 -> "فیلترینگ فعال DPI/TLS روی خط شما دیده شد؛ PNIFOX Core، Aether یا سرورهای Reality بهترین گزینه هستند."
                dnsPoisoned == true && dohReachable == true -> "مسمومیت DNS فعال است ولی DoH باز است؛ بخش DNS یا PNIFOX Core به‌خوبی کار می‌کند."
                else -> "اختلال نسبی در مسیر بین‌الملل دیده می‌شود؛ در صورت افت سرعت بین PNIFOX Core و Aether سوییچ کنید."
            }
            val hintEn = when {
                udpReachable == false -> "Outbound UDP appears blocked/throttled; prefer TCP/H2 engines (PNIFOX Core H2, OpenRung, VLESS)."
                intlDpi > 0 -> "Active DPI/TLS resets detected; PNIFOX Core, Aether, or Reality servers are recommended."
                dnsPoisoned == true && dohReachable == true -> "DNS poisoning is active while DoH is reachable; PNIFOX DNS or Core should work well."
                else -> "Partial international degradation detected; switch between PNIFOX Core and Aether if needed."
            }
            return Triple(RadarOverallStatus.DEGRADED, hintFa, hintEn)
        }
        return Triple(
            RadarOverallStatus.NORMAL,
            "مسیرهای داخلی و بین‌الملل روی خط شما پایدارند؛ همه موتورهای PNIFOX قابل استفاده‌اند.",
            "Domestic and international paths look healthy on your line; all PNIFOX engines are ready.",
        )
    }

    fun formatReport(snap: IranRadarSnapshot, isFa: Boolean): String = buildString {
        val timeStr = if (snap.lastUpdatedEpochMs > 0L) {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(snap.lastUpdatedEpochMs))
        } else {
            "-"
        }
        appendLine(if (isFa) "رادار اینترنت ایران (PNIFOX)" else "PNIFOX Iran Internet Radar")
        appendLine(if (isFa) "وضعیت کلی: ${snap.overallStatus.labelFa} ($timeStr)" else "Status: ${snap.overallStatus.labelEn} ($timeStr)")
        if (snap.iodaAvailable) {
            val merit = snap.iodaMeritNtPercent?.let { "%.1f%%".format(Locale.US, it) } ?: "-"
            val bgp = snap.iodaBgpPrefixes?.toString() ?: "-"
            val ping24 = snap.iodaActivePingBlocks?.toString() ?: "-"
            appendLine("IODA: Merit-NT=$merit | BGP=$bgp | Ping/24=$ping24 | Alerts=${snap.iodaActiveAlertCount ?: 0}")
        }
        val domOk = snap.domesticProbes.count { it.verdict == ProbeVerdict.OK }
        val intlOk = snap.internationalProbes.count { it.verdict == ProbeVerdict.OK }
        appendLine(
            if (isFa) {
                "تست زنده خط شما: داخلی $domOk/${snap.domesticProbes.size} | خارجی $intlOk/${snap.internationalProbes.size} | UDP=${snap.udpReachable} | DoH=${snap.dohReachable} | مسمومیت DNS=${snap.dnsPoisoningDetected}"
            } else {
                "Local Probe: Domestic $domOk/${snap.domesticProbes.size} | Intl $intlOk/${snap.internationalProbes.size} | UDP=${snap.udpReachable} | DoH=${snap.dohReachable} | DNS Poison=${snap.dnsPoisoningDetected}"
            },
        )
        if (snap.recommendationFa.isNotBlank()) {
            appendLine(if (isFa) "پیشنهاد: ${snap.recommendationFa}" else "Hint: ${snap.recommendationEn}")
        }
    }.trim()

    private fun formatUtcDate(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }

    // Official "SSL.com TLS ECC Root CA 2022" (O=SSL Corporation, C=US, SHA-1: 9F5FD91A546DF50C71F0EE7ABD1749988473E239, valid to 2046-08-19)
    private const val SSL_COM_TLS_ECC_ROOT_CA_2022_PEM: String = """-----BEGIN CERTIFICATE-----
MIICOjCCAcCgAwIBAgIQFAP1q/s3ixdAW+JDsqXRxDAKBggqhkjOPQQDAzBOMQsw
CQYDVQQGEwJVUzEYMBYGA1UECgwPU1NMIENvcnBvcmF0aW9uMSUwIwYDVQQDDBxT
U0wuY29tIFRMUyBFQ0MgUm9vdCBDQSAyMDIyMB4XDTIyMDgyNTE2MzM0OFoXDTQ2
MDgxOTE2MzM0N1owTjELMAkGA1UEBhMCVVMxGDAWBgNVBAoMD1NTTCBDb3Jwb3Jh
dGlvbjElMCMGA1UEAwwcU1NMLmNvbSBUTFMgRUNDIFJvb3QgQ0EgMjAyMjB2MBAG
ByqGSM49AgEGBSuBBAAiA2IABEUpNXP6wrgjzhR9qLFNoFs27iosU8NgCTWyJGYm
acCzldZdkkAZDsalE3D07xJRKF3nzL35PIXBz5SQySvOkkJYWWf9lCcQZIxPBLFN
SeR7T5v15wj4A4j3p8OSSxlUgaNjMGEwDwYDVR0TAQH/BAUwAwEB/zAfBgNVHSME
GDAWgBSJjy+j6CugFFR781a4Jl9nOAuc0DAdBgNVHQ4EFgQUiY8vo+groBRUe/NW
uCZfZzgLnNAwDgYDVR0PAQH/BAQDAgGGMAoGCCqGSM49BAMDA2gAMGUCMFXjIlbp
15IkWE8elDIPDAI2wv2sdDJO4fscgIijzPvX6yv/N33w7deedWo1dlJF4AIxAMeN
b0Igj762TVntd00pxCAgRWSGOlDGxK0tk/UYfXLtqc/ErFc2KAhl3zx5Zn6g6g==
-----END CERTIFICATE-----"""
}
