package ir.pnifox.core.vpn

import ir.pnifox.core.model.IranPresetsCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetAddress
import kotlin.math.abs

data class DnsSpyResolverEntry(
    val id: String,
    val nameEn: String,
    val nameFa: String,
    val ip: String,
    val category: String, // "Gaming", "Anti-Sanction", "DoH", "Global", "Private", "Domestic"
    val dohUrl: String? = null,
    val requiresIpRegistration: Boolean = false,
    val secondaryIp: String = "",
)

data class DnsSpyProbeResult(
    val resolver: DnsSpyResolverEntry,
    val latencyMs: Int?,
    val hijacked: Boolean,
    val resolvedSampleIp: String,
    val statusNoteEn: String,
    val statusNoteFa: String,
    val jitterMs: Int? = null,
    val rcode: Int? = null,
    val unlockedAuth: Boolean = false,
    val transportLabel: String = if (resolver.dohUrl != null) "DoH RFC8484" else "UDP/53",
)

data class GameCatalogEntry(
    val id: String,
    val title: String,
    val genre: String,
    val region: String,
    val targetPingMs: Int,
    val probeHost: String,
    val probePort: Int = 443,
)

data class GameLivePingResult(
    val game: GameCatalogEntry,
    val latencyMs: Int?,
    val lossPct: Int,
    val isGoodForGaming: Boolean,
    val minPingMs: Int? = latencyMs,
    val jitterMs: Int? = null,
    val resolvedIp: String = "",
    val routeLabel: String = "Direct",
    val methodLabel: String = "TCP 1x RTT",
    val sanctionBlocked: Boolean = false,
    val statusNoteEn: String = "",
    val statusNoteFa: String = "",
)

data class ActiveGamingDnsCheckItem(
    val serviceName: String,
    val host: String,
    val resolvedIp: String,
    val latencyMs: Int?,
    val isHijacked: Boolean,
    val isReachable: Boolean,
    val tlsVerified: Boolean = isReachable,
    val detailNote: String = "",
)

data class ActiveGamingDnsReport(
    val items: List<ActiveGamingDnsCheckItem>,
    val cleanCount: Int,
    val hijackedCount: Int,
    val summaryEn: String,
    val summaryFa: String,
    val isEffective: Boolean,
    val routeSummaryEn: String = "",
    val routeSummaryFa: String = "",
)

/**
 * Multi-resolver WhiteGame-inspired DNS Spy, Sanction Unlocker Verification, & Honest Game Ping Engine:
 * - Probes sanctioned gaming domains (auth.riotgames.com, store.steampowered.com) over RFC-8484 POST DoH & UDP/53
 * - Validates RCODE == NOERROR and non-empty non-sinkhole IPv4 answers (rejecting 10.10.34.x, 0.0.0.0, SERVFAIL, REFUSED)
 * - Routes game pings & active DNS verification strictly through active VPN SOCKS5 tunnel OR selected Gaming DNS
 * - Separates true 1x TCP SYN-ACK RTT + Jitter + Loss from TLS+SNI sanction verification (no 3x TLS ping inflation!)
 */
object WhiteGameOptimizer {

    val dnsCatalog: List<DnsSpyResolverEntry> = listOf(
        // Iranian Gaming & Anti-Sanction DNS (No IP Registration)
        DnsSpyResolverEntry("radar_1", "Radar Game #1", "رادار گیم ۱", "10.202.10.10", "Gaming", secondaryIp = "10.202.10.11"),
        DnsSpyResolverEntry("radar_2", "Radar Game #2", "رادار گیم ۲", "10.202.10.11", "Gaming", secondaryIp = "10.202.10.10"),
        DnsSpyResolverEntry("electro_1", "Electro Gaming #1", "الکترو گیم ۱", "78.157.42.100", "Gaming", secondaryIp = "78.157.42.101"),
        DnsSpyResolverEntry("electro_2", "Electro Gaming #2", "الکترو گیم ۲", "78.157.42.101", "Gaming", secondaryIp = "78.157.42.100"),
        DnsSpyResolverEntry("403_1", "403.online #1", "۴۰۳ آنلاین ۱", "10.202.10.202", "Anti-Sanction", secondaryIp = "10.202.10.102"),
        DnsSpyResolverEntry("403_2", "403.online #2", "۴۰۳ آنلاین ۲", "10.202.10.102", "Anti-Sanction", secondaryIp = "10.202.10.202"),
        DnsSpyResolverEntry("shecan_1", "Shecan #1 (No-Reg)", "شکن ۱ (بدون ثبت IP)", "178.22.122.100", "Anti-Sanction", secondaryIp = "185.51.200.2"),
        DnsSpyResolverEntry("shecan_2", "Shecan #2", "شکن ۲", "185.51.200.2", "Anti-Sanction", secondaryIp = "178.22.122.100"),
        DnsSpyResolverEntry("begzar_1", "Begzar #1", "بگذر ۱", "185.55.226.26", "Anti-Sanction", secondaryIp = "185.55.225.25"),
        DnsSpyResolverEntry("begzar_2", "Begzar #2", "بگذر ۲", "185.55.225.25", "Anti-Sanction", secondaryIp = "185.55.226.26"),
        DnsSpyResolverEntry("shelter_1", "Shelter Gaming #1", "شلتر گیم ۱", "94.103.125.157", "Gaming", secondaryIp = "94.103.125.158"),
        DnsSpyResolverEntry("shelter_2", "Shelter Gaming #2", "شلتر گیم ۲", "94.103.125.158", "Gaming", secondaryIp = "94.103.125.157"),
        DnsSpyResolverEntry("pishgaman", "Pishgaman", "پیشگامان", "5.202.100.100", "Anti-Sanction", secondaryIp = "5.202.100.101"),
        DnsSpyResolverEntry("shatel_1", "Shatel DNS #1", "شاتل ۱", "85.15.1.14", "Anti-Sanction", secondaryIp = "85.15.1.15"),
        DnsSpyResolverEntry("shatel_2", "Shatel DNS #2", "شاتل ۲", "85.15.1.15", "Anti-Sanction", secondaryIp = "85.15.1.14"),
        DnsSpyResolverEntry("hostiran", "HostIran", "هاست ایران", "172.29.0.100", "Anti-Sanction", secondaryIp = "172.29.2.100"),
        DnsSpyResolverEntry("bepass_1", "Asiatech Gaming", "آسیاتک گیم", "194.225.62.80", "Gaming"),
        // Encrypted RFC-8484 Wire DoH (Immune to Port-53 ISP Hijacking)
        DnsSpyResolverEntry("cf_doh", "Cloudflare DoH", "کلودفلر رمزنگاری (DoH)", "1.1.1.1", "DoH", dohUrl = "https://1.1.1.1/dns-query", secondaryIp = "1.0.0.1"),
        DnsSpyResolverEntry("google_doh", "Google DoH", "گوگل رمزنگاری (DoH)", "8.8.8.8", "DoH", dohUrl = "https://8.8.8.8/dns-query", secondaryIp = "8.8.4.4"),
        DnsSpyResolverEntry("quad9_doh", "Quad9 Unfiltered DoH", "کواد۹ بدون فیلتر (DoH)", "9.9.9.10", "DoH", dohUrl = "https://dns10.quad9.net/dns-query", secondaryIp = "149.112.112.10"),
        DnsSpyResolverEntry("adguard_doh", "AdGuard Unfiltered DoH", "ادگارد بدون فیلتر (DoH)", "94.140.14.140", "DoH", dohUrl = "https://unfiltered.adguard-dns.com/dns-query", secondaryIp = "94.140.14.141"),
        DnsSpyResolverEntry("controld_doh", "ControlD DoH", "کنترل‌دی (DoH)", "76.76.2.0", "DoH", dohUrl = "https://freedns.controld.com/p0", secondaryIp = "76.76.10.0"),
        DnsSpyResolverEntry("mullvad_doh", "Mullvad DoH", "مولواد (DoH)", "194.242.2.2", "DoH", dohUrl = "https://dns.mullvad.net/dns-query", secondaryIp = "194.242.2.3"),
        DnsSpyResolverEntry("dnssb_doh", "DNS.SB DoH", "DNS.SB (DoH)", "185.222.222.222", "DoH", dohUrl = "https://doh.dns.sb/dns-query", secondaryIp = "45.11.45.11"),
        DnsSpyResolverEntry("nextdns_doh", "NextDNS DoH", "نکست‌دی‌ان‌اس (DoH)", "45.90.28.0", "DoH", dohUrl = "https://dns.nextdns.io/dns-query", secondaryIp = "45.90.30.0"),
        // Global Public UDP DNS
        DnsSpyResolverEntry("cf_1", "Cloudflare #1", "کلودفلر ۱", "1.1.1.1", "Global", secondaryIp = "1.0.0.1"),
        DnsSpyResolverEntry("cf_2", "Cloudflare #2", "کلودفلر ۲", "1.0.0.1", "Global", secondaryIp = "1.1.1.1"),
        DnsSpyResolverEntry("google_1", "Google #1", "گوگل ۱", "8.8.8.8", "Global", secondaryIp = "8.8.4.4"),
        DnsSpyResolverEntry("google_2", "Google #2", "گوگل ۲", "8.8.4.4", "Global", secondaryIp = "8.8.8.8"),
        DnsSpyResolverEntry("quad9_1", "Quad9 Unfiltered #1", "کواد۹ ۱", "9.9.9.10", "Global", secondaryIp = "149.112.112.10"),
        DnsSpyResolverEntry("adguard_1", "AdGuard Private", "ادگارد پرایوت", "94.140.14.14", "Private", secondaryIp = "94.140.15.15"),
        DnsSpyResolverEntry("opendns_1", "OpenDNS", "اوپن‌دی‌ان‌اس", "208.67.222.222", "Global", secondaryIp = "208.67.220.220"),
        DnsSpyResolverEntry("cleanbrowsing", "CleanBrowsing", "کلین‌بروزینگ", "185.228.168.9", "Global", secondaryIp = "185.228.169.9"),
        DnsSpyResolverEntry("verisign", "Verisign", "وری‌ساین", "64.6.64.6", "Global", secondaryIp = "64.6.65.6"),
        DnsSpyResolverEntry("level3", "Level3", "لول۳", "4.2.2.4", "Global", secondaryIp = "4.2.2.1"),
        DnsSpyResolverEntry("yandex", "Yandex DNS", "یاندکس", "77.88.8.8", "Global", secondaryIp = "77.88.8.1"),
    )

    /**
     * Real regional Cloud Game Datacenter nodes (exact AWS regions where Valorant, Fortnite, Warzone,
     * PUBG, Apex & CS2 run) + distinct Game Publisher Auth/API endpoints (zero marketing CDN duplicates).
     */
    val gameCatalog: List<GameCatalogEntry> = listOf(
        GameCatalogEntry("me_bahrain", "Middle East • Bahrain", "Region (Valo/FN/Apex)", "ME-BH", 75, "dynamodb.me-south-1.amazonaws.com", 443),
        GameCatalogEntry("me_uae", "Middle East • Dubai UAE", "Region (COD/PUBG/FN)", "ME-AE", 70, "dynamodb.me-central-1.amazonaws.com", 443),
        GameCatalogEntry("eu_frankfurt", "Europe • Frankfurt", "Region (CS2/Valo/FN)", "EU-DE", 85, "dynamodb.eu-central-1.amazonaws.com", 443),
        GameCatalogEntry("eu_london", "Europe • London", "Region (RL/EA FC)", "EU-UK", 95, "dynamodb.eu-west-2.amazonaws.com", 443),
        GameCatalogEntry("asia_sg", "Asia • Singapore", "Region (PUBG/MLBB)", "AS-SG", 145, "dynamodb.ap-southeast-1.amazonaws.com", 443),
        GameCatalogEntry("valorant_auth", "Valorant / LoL Auth", "Riot Anti-Sanction", "Auth/EU-ME", 100, "auth.riotgames.com", 443),
        GameCatalogEntry("steam_api", "Steam / CS2 API", "Valve Auth/API", "EU/Global", 110, "api.steampowered.com", 443),
        GameCatalogEntry("epic_api", "Fortnite / Epic API", "Epic Anti-Sanction", "EU/ME", 110, "api.epicgames.dev", 443),
        GameCatalogEntry("ea_accounts", "EA Sports FC / Apex Auth", "EA Anti-Sanction", "EU/ME", 115, "accounts.ea.com", 443),
        GameCatalogEntry("bnet_cod", "Call of Duty / Battle.net", "Activision/Blizzard", "EU/US", 130, "eu.actual.battle.net", 443),
        GameCatalogEntry("supercell_id", "Supercell / Clash", "Mobile Auth", "EU", 115, "id.supercell.com", 443),
    )

    private val sinkholePrefixes = listOf("10.10.34.", "10.10.35.", "10.10.36.", "127.0.0.")

    private val schemePrefixRegex = Regex("^(?i)(?:https|http|quic|tls|udp|tcp)://")

    private val dnsResolveExecutor = java.util.concurrent.ThreadPoolExecutor(
        0,
        4,
        30L,
        java.util.concurrent.TimeUnit.SECONDS,
        java.util.concurrent.LinkedBlockingQueue(16),
        { r -> Thread(r, "pnifox-dns-resolve").apply { isDaemon = true } },
        java.util.concurrent.ThreadPoolExecutor.AbortPolicy(),
    )

    private fun resolveHostWithTimeout(host: String, timeoutMs: Long): String {
        return try {
            val fut = dnsResolveExecutor.submit(java.util.concurrent.Callable {
                runCatching { InetAddress.getByName(host).hostAddress.orEmpty() }.getOrDefault("")
            })
            runCatching { fut.get(timeoutMs.coerceIn(500L, 4_000L), java.util.concurrent.TimeUnit.MILLISECONDS) }
                .getOrElse {
                    fut.cancel(true)
                    ""
                }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun parseHostAndPort(raw: String, defaultPort: Int): Pair<String, Int> {
        val authority = raw.trim()
            .replaceFirst(schemePrefixRegex, "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (authority.startsWith("[")) {
            val end = authority.indexOf(']')
            if (end > 0) {
                val host = authority.substring(1, end)
                val port = authority.substring(end + 1).removePrefix(":").toIntOrNull()?.coerceIn(1, 65535) ?: defaultPort
                return host to port
            }
        }
        val colonIdx = authority.lastIndexOf(':')
        if (colonIdx > 0 && authority.indexOf(':') == colonIdx) {
            val host = authority.substring(0, colonIdx).trim()
            val port = authority.substring(colonIdx + 1).trim().toIntOrNull()?.coerceIn(1, 65535) ?: defaultPort
            return host to port
        }
        return authority to defaultPort
    }

    private fun isLoopbackOrPrivateIpv4(ip: String): Boolean {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return ip == "::1" || ip.equals("localhost", ignoreCase = true)
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        return a == 127 || a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31) || (a == 100 && b in 64..127)
    }

    private fun isIpv4Literal(host: String): Boolean {
        val parts = host.trim().split('.')
        return parts.size == 4 && parts.all { p -> p.toIntOrNull()?.let { it in 0..255 } == true }
    }

    private fun isSinkholeIp(ip: String): Boolean {
        return DnsWireCodec.isPoisonedOrSinkholeIp(ip) || sinkholePrefixes.any { ip.startsWith(it) }
    }

    private fun computeJitterMs(samples: List<Int>): Int? {
        if (samples.size < 2) return null
        return samples.zipWithNext { a, b -> abs(b - a) }.average().toInt()
    }

    /**
     * Fast parallel UDP Port-53 ping scoped strictly to the provided preset [addresses]
     * (rejects sinkhole/poisoned `10.10.34.x` replies without scanning unrelated resolvers).
     */
    suspend fun pingPresetResolvers(
        addresses: List<String>,
        probeDomain: String = "auth.riotgames.com",
        timeoutMs: Int = 1800,
    ): Map<String, Int?> = withContext(Dispatchers.IO) {
        val targets = addresses
            .mapNotNull { raw ->
                val (host, port) = parseHostAndPort(raw, 53)
                if (IranPresetsCatalog.isValidIpv4(host)) host to port else null
            }
            .distinctBy { it.first }
        val sem = Semaphore(8)
        coroutineScope {
            targets.map { (ip, port) ->
                async {
                    sem.withPermit {
                        val out = DnsWireCodec.sendUdpDnsQuery(
                            resolverIp = ip,
                            domain = probeDomain,
                            qType = DnsWireCodec.QTYPE_A,
                            port = port,
                            timeoutMs = timeoutMs,
                        )
                        val clean = out.isCleanResolved && !isSinkholeIp(out.firstIpv4.orEmpty())
                        ip to if (clean) (out.latencyMs ?: 1).coerceAtLeast(1) else null
                    }
                }
            }.awaitAll().toMap()
        }
    }

    suspend fun runDnsSpyScan(
        resolvers: List<DnsSpyResolverEntry> = dnsCatalog,
        probeDomain: String = "auth.riotgames.com",
        timeoutMs: Int = 2200,
        activeSocksPort: Int? = null,
        verifySanctionTls: Boolean = true,
    ): List<DnsSpyProbeResult> = withContext(Dispatchers.IO) {
        val sem = Semaphore(10)
        coroutineScope {
            resolvers.map { entry ->
                async {
                    sem.withPermit {
                        if (!entry.dohUrl.isNullOrBlank()) {
                            probeDohResolver(entry, probeDomain, timeoutMs, activeSocksPort, verifySanctionTls)
                        } else if (activeSocksPort != null && activeSocksPort > 0) {
                            DnsSpyProbeResult(
                                resolver = entry,
                                latencyMs = null,
                                hijacked = false,
                                resolvedSampleIp = "",
                                statusNoteEn = "Skipped direct UDP/53 while VPN active",
                                statusNoteFa = "رد شدن از تست مستقیم UDP/53 هنگام فعال بودن VPN",
                                transportLabel = "UDP/53 skipped (VPN)",
                            )
                        } else {
                            probeSingleDnsSpy(entry, probeDomain, timeoutMs, verifySanctionTls)
                        }
                    }
                }
            }.awaitAll()
        }.sortedWith(
            compareBy<DnsSpyProbeResult> { it.latencyMs == null }
                .thenBy { it.hijacked }
                .thenByDescending { it.unlockedAuth }
                .thenBy { (it.latencyMs ?: Int.MAX_VALUE) + ((it.jitterMs ?: 0) / 2) },
        )
    }

    private fun probeDohResolver(
        entry: DnsSpyResolverEntry,
        probeDomain: String,
        timeoutMs: Int,
        activeSocksPort: Int? = null,
        verifySanctionTls: Boolean = true,
    ): DnsSpyProbeResult {
        val url = entry.dohUrl ?: return DnsSpyProbeResult(entry, null, false, "", "No DoH URL", "آدرس DoH نامعتبر")
        val r1 = DnsWireCodec.probeDohWire(url, probeDomain, timeoutMs = timeoutMs, socksProxyPort = activeSocksPort)
        val decoded = r1.decoded
        if (decoded == null) {
            val err = r1.errorMessage ?: "DoH blocked / timeout"
            return DnsSpyProbeResult(
                resolver = entry,
                latencyMs = null,
                hijacked = false,
                resolvedSampleIp = "",
                statusNoteEn = "DoH failed ($err)",
                statusNoteFa = "خطای DoH ($err)",
                rcode = null,
                transportLabel = if (activeSocksPort != null) "DoH via :$activeSocksPort" else "DoH RFC8484",
            )
        }
        val label = if (activeSocksPort != null) "DoH via :$activeSocksPort" else "DoH RFC8484"
        if (!decoded.isSuccessNoError) {
            val rcodeName = DnsWireCodec.rcodeLabel(decoded.rcode)
            return DnsSpyProbeResult(
                resolver = entry,
                latencyMs = null,
                hijacked = false,
                resolvedSampleIp = "",
                statusNoteEn = "DoH rejected ($rcodeName)",
                statusNoteFa = "رد کوئری DoH ($rcodeName)",
                rcode = decoded.rcode,
                transportLabel = label,
            )
        }
        val resolvedIp = r1.firstIpv4.orEmpty()
        if (resolvedIp.isBlank()) {
            return DnsSpyProbeResult(
                resolver = entry,
                latencyMs = null,
                hijacked = false,
                resolvedSampleIp = "",
                statusNoteEn = "DoH empty A record (NOERROR without IP)",
                statusNoteFa = "پاسخ DoH خالی بدون آی‌پی",
                rcode = decoded.rcode,
                transportLabel = label,
            )
        }
        val hijacked = isSinkholeIp(resolvedIp)
        // Second query measures warm keep-alive DoH RTT + genuine jitter
        val r2 = if (!hijacked) {
            DnsWireCodec.probeDohWire(url, "store.steampowered.com", timeoutMs = timeoutMs, socksProxyPort = activeSocksPort)
        } else null
        val samples = listOfNotNull(r1.latencyMs, r2?.takeIf { it.isCleanResolved }?.latencyMs)
        val avgMs = if (samples.isEmpty()) 1 else samples.average().toInt().coerceAtLeast(1)
        val jitterMs = computeJitterMs(samples)
        // Verify TLS against the actual DoH-resolved IP (never via VPN remote DNS, which would falsely pass every DoH resolver).
        val unlockedAuth = !hijacked && verifySanctionTls && activeSocksPort == null &&
            RealDelaySocketProber.probeTlsSniReachability(
                resolvedIp = resolvedIp,
                sniHost = probeDomain,
                port = 443,
                timeoutMs = 1800,
                checkHttpStatus = false,
            ).tlsOk
        val jitterNote = if (jitterMs != null) " ±${jitterMs}ms" else ""
        return DnsSpyProbeResult(
            resolver = entry,
            latencyMs = avgMs,
            hijacked = hijacked,
            resolvedSampleIp = resolvedIp,
            statusNoteEn = when {
                hijacked -> "DoH Sinkholed ($resolvedIp)"
                unlockedAuth -> "DoH Verified ✓ ($resolvedIp) • ${avgMs}ms$jitterNote"
                else -> "Encrypted DoH Clean ($resolvedIp) • ${avgMs}ms$jitterNote"
            },
            statusNoteFa = when {
                hijacked -> "جعل / مسموم DoH ($resolvedIp)"
                unlockedAuth -> "DoH سالم و باز ✓ ($resolvedIp) • ${avgMs}ms$jitterNote"
                else -> "DoH رمزنگاری سالم ($resolvedIp) • ${avgMs}ms$jitterNote"
            },
            jitterMs = jitterMs,
            rcode = decoded.rcode,
            unlockedAuth = unlockedAuth,
            transportLabel = if (activeSocksPort != null) "DoH via :$activeSocksPort" else "DoH RFC8484",
        )
    }

    private fun probeSingleDnsSpy(
        entry: DnsSpyResolverEntry,
        probeDomain: String,
        timeoutMs: Int,
        verifySanctionTls: Boolean = true,
    ): DnsSpyProbeResult {
        val (host, port) = parseHostAndPort(entry.ip, 53)
        val r1 = DnsWireCodec.sendUdpDnsQuery(host, probeDomain, DnsWireCodec.QTYPE_A, port = port, timeoutMs = timeoutMs)
        val decoded = r1.decoded
        if (decoded == null) {
            return DnsSpyProbeResult(
                resolver = entry,
                latencyMs = null,
                hijacked = false,
                resolvedSampleIp = "",
                statusNoteEn = "UDP/$port Timeout / Blocked",
                statusNoteFa = "تایم‌اوت / مسدود (پورت $port)",
            )
        }
        if (!decoded.isSuccessNoError) {
            val rcodeName = DnsWireCodec.rcodeLabel(decoded.rcode)
            return DnsSpyProbeResult(
                resolver = entry,
                latencyMs = null,
                hijacked = false,
                resolvedSampleIp = "",
                statusNoteEn = "DNS rejected ($rcodeName)",
                statusNoteFa = "رد کوئری توسط DNS ($rcodeName)",
                rcode = decoded.rcode,
            )
        }
        val resolvedIp = r1.firstIpv4.orEmpty()
        if (resolvedIp.isBlank()) {
            return DnsSpyProbeResult(
                resolver = entry,
                latencyMs = null,
                hijacked = false,
                resolvedSampleIp = "",
                statusNoteEn = "Empty A record (NOERROR without IP)",
                statusNoteFa = "پاسخ خالی بدون آی‌پی (نامعتبر)",
                rcode = decoded.rcode,
            )
        }
        val hijacked = isSinkholeIp(resolvedIp)
        if (hijacked) {
            return DnsSpyProbeResult(
                resolver = entry,
                latencyMs = r1.latencyMs,
                hijacked = true,
                resolvedSampleIp = resolvedIp,
                statusNoteEn = "DNS Hijacked ($resolvedIp sinkhole)",
                statusNoteFa = "جعل DNS روی پورت ۵۳ ($resolvedIp)",
                rcode = decoded.rcode,
            )
        }

        // Second query verifies consistency on another gaming store/API host & measures UDP RTT jitter
        val r2 = DnsWireCodec.sendUdpDnsQuery(host, "store.steampowered.com", DnsWireCodec.QTYPE_A, port = port, timeoutMs = timeoutMs)
        val samples = listOfNotNull(r1.latencyMs, r2.takeIf { it.isCleanResolved }?.latencyMs)
        val avgMs = samples.average().toInt().coerceAtLeast(1)
        val jitterMs = computeJitterMs(samples)
        val jitterNote = if (jitterMs != null) " ±${jitterMs}ms" else ""

        // WhiteGame sanction check: verify resolved IP for sanctioned gaming domain actually completes TLS+SNI
        val unlockedAuth = if (verifySanctionTls && entry.category in setOf("Gaming", "Anti-Sanction")) {
            RealDelaySocketProber.probeTlsSniReachability(
                resolvedIp = resolvedIp,
                sniHost = probeDomain,
                port = 443,
                timeoutMs = minOf(1700, timeoutMs),
                checkHttpStatus = false,
            ).tlsOk
        } else {
            false
        }

        val noteEn = when {
            unlockedAuth -> "Anti-Sanction Unlocked ✓ ($resolvedIp) • ${avgMs}ms$jitterNote"
            entry.category in setOf("Gaming", "Anti-Sanction") -> "DNS Replied ($resolvedIp), Relay TLS blocked • ${avgMs}ms$jitterNote"
            else -> "Unfiltered DNS ($resolvedIp) • ${avgMs}ms$jitterNote (needs VPN for sanctions)"
        }
        val noteFa = when {
            unlockedAuth -> "بازگشایی تحریم تایید شد ✓ ($resolvedIp) • ${avgMs}ms$jitterNote"
            entry.category in setOf("Gaming", "Anti-Sanction") -> "پاسخ DNS داد اما رله TLS باز نشد ($resolvedIp) • ${avgMs}ms$jitterNote"
            else -> "DNS سالم جهانی ($resolvedIp) • ${avgMs}ms$jitterNote (برای تحریم نیاز به تونل)"
        }
        return DnsSpyProbeResult(
            resolver = entry,
            latencyMs = avgMs,
            hijacked = false,
            resolvedSampleIp = resolvedIp,
            statusNoteEn = noteEn,
            statusNoteFa = noteFa,
            jitterMs = jitterMs,
            rcode = decoded.rcode,
            unlockedAuth = unlockedAuth,
        )
    }

    /**
     * Picks the best non-hijacked Gaming DNS from scan results (prioritizing verified sanction-unlocking resolvers).
     */
    fun findBestGamingDns(results: List<DnsSpyProbeResult>): DnsSpyProbeResult? {
        return results
            .filter { it.latencyMs != null && !it.hijacked && it.resolver.dohUrl.isNullOrBlank() }
            .sortedWith(
                compareByDescending<DnsSpyProbeResult> { it.unlockedAuth }
                    .thenByDescending { it.resolver.category in setOf("Gaming", "Anti-Sanction") }
                    .thenBy { (it.latencyMs ?: Int.MAX_VALUE) + ((it.jitterMs ?: 0) / 2) },
            )
            .firstOrNull()
    }

    suspend fun probeGameCatalog(
        games: List<GameCatalogEntry> = gameCatalog,
        timeoutMs: Int = 2400,
        activeSocksPort: Int? = null,
        selectedDnsIp: String? = null,
        sampleCount: Int = 3,
    ): List<GameLivePingResult> = withContext(Dispatchers.IO) {
        val sem = Semaphore(6)
        val normalizedSamples = sampleCount.coerceIn(2, 6)
        coroutineScope {
            games.map { game ->
                async {
                    sem.withPermit {
                        probeSingleGameEntry(
                            game = game,
                            timeoutMs = timeoutMs,
                            activeSocksPort = activeSocksPort,
                            selectedDnsIp = selectedDnsIp,
                            sampleCount = normalizedSamples,
                        )
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun probeCustomGameHost(
        rawHostPort: String,
        timeoutMs: Int = 2400,
        activeSocksPort: Int? = null,
        selectedDnsIp: String? = null,
        sampleCount: Int = 5,
    ): GameLivePingResult = withContext(Dispatchers.IO) {
        val (host, port) = parseHostAndPort(rawHostPort, 443)
        val entry = GameCatalogEntry(
            id = "custom_${host}_$port",
            title = if (port == 443) host else "$host:$port",
            genre = "Custom Ping",
            region = "Manual",
            targetPingMs = 110,
            probeHost = host,
            probePort = port,
        )
        probeSingleGameEntry(
            game = entry,
            timeoutMs = timeoutMs,
            activeSocksPort = activeSocksPort,
            selectedDnsIp = selectedDnsIp,
            sampleCount = sampleCount.coerceIn(2, 8),
        )
    }

    private suspend fun probeSingleGameEntry(
        game: GameCatalogEntry,
        timeoutMs: Int,
        activeSocksPort: Int?,
        selectedDnsIp: String?,
        sampleCount: Int,
    ): GameLivePingResult {
        val socksPort = activeSocksPort?.takeIf { it in 1..65535 }
        val trimmedSelectedDns = selectedDnsIp?.trim().orEmpty()
        val selectedDohUrl = trimmedSelectedDns.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        }
        val cleanSelectedDns = trimmedSelectedDns.takeIf { it.isNotBlank() && selectedDohUrl == null }

        if (socksPort != null) {
            val rtts = mutableListOf<Int>()
            var lastErr: String? = null
            repeat(sampleCount) { idx ->
                if (idx > 0) delay(25L)
                val res = RealDelaySocketProber.probeHttpsViaSocks5(
                    socksPort = socksPort,
                    targetHost = game.probeHost,
                    targetPort = game.probePort,
                    path = "/",
                    timeoutMs = timeoutMs,
                    method = "HEAD",
                )
                if (res.rttMs != null) {
                    rtts += res.rttMs
                } else {
                    lastErr = res.errorDetail
                }
            }
            val lossPct = (((sampleCount - rtts.size) * 100) / sampleCount).coerceIn(0, 100)
            val avg = if (rtts.isNotEmpty()) rtts.average().toInt().coerceAtLeast(1) else null
            val min = rtts.minOrNull()
            val jitter = computeJitterMs(rtts)
            val good = avg != null && lossPct == 0 && avg <= game.targetPingMs.coerceAtMost(145) && (jitter ?: 0) <= 35
            val noteEn = if (avg != null) {
                "Via VPN :$socksPort • min ${min}ms / avg ${avg}ms${jitter?.let { " ±${it}ms" } ?: ""}"
            } else {
                "Unreachable via VPN :$socksPort (${lastErr ?: "timeout"})"
            }
            val noteFa = if (avg != null) {
                "از طریق تونل :$socksPort • حداقل ${min}ms / میانگین ${avg}ms${jitter?.let { " ±${it}ms" } ?: ""}"
            } else {
                "عدم پاسخ از تونل :$socksPort (${lastErr ?: "تایم‌اوت"})"
            }
            return GameLivePingResult(
                game = game,
                latencyMs = avg,
                lossPct = lossPct,
                isGoodForGaming = good,
                minPingMs = min,
                jitterMs = jitter,
                resolvedIp = "Tunnel Remote",
                routeLabel = "VPN :$socksPort",
                methodLabel = "SOCKS5 1x RTT",
                sanctionBlocked = avg == null,
                statusNoteEn = noteEn,
                statusNoteFa = noteFa,
            )
        }

        // Direct path: resolve through explicit Gaming DNS (DoH or UDP) if configured (bypassing stale OS cache!), unless already IP literal
        val (dnsHost, dnsPort) = cleanSelectedDns?.let { parseHostAndPort(it, 53) } ?: ("" to 53)
        val routeLabel = when {
            selectedDohUrl != null -> "DoH ${parseHostAndPort(selectedDohUrl, 443).first}"
            dnsHost.isNotBlank() -> "DNS $dnsHost"
            else -> "Direct OS DNS"
        }
        val resolvedIp: String
        var dnsErrorNote: String? = null

        if (isIpv4Literal(game.probeHost)) {
            resolvedIp = game.probeHost
        } else if (selectedDohUrl != null) {
            val dohOut = DnsWireCodec.probeDohWire(selectedDohUrl, game.probeHost, timeoutMs = minOf(2200, timeoutMs))
            val dec = dohOut.decoded
            resolvedIp = when {
                dec == null -> {
                    dnsErrorNote = "DoH timed out"
                    ""
                }
                !dec.isSuccessNoError -> {
                    dnsErrorNote = "DoH ${DnsWireCodec.rcodeLabel(dec.rcode)}"
                    ""
                }
                dohOut.firstIpv4.isNullOrBlank() -> {
                    dnsErrorNote = "Empty DoH A record"
                    ""
                }
                else -> dohOut.firstIpv4
            }
        } else if (dnsHost.isNotBlank()) {
            val dnsOut = DnsWireCodec.sendUdpDnsQuery(dnsHost, game.probeHost, DnsWireCodec.QTYPE_A, port = dnsPort, timeoutMs = minOf(2000, timeoutMs))
            val dec = dnsOut.decoded
            resolvedIp = when {
                dec == null -> {
                    dnsErrorNote = "DNS $dnsHost timed out"
                    ""
                }
                !dec.isSuccessNoError -> {
                    dnsErrorNote = "DNS ${DnsWireCodec.rcodeLabel(dec.rcode)}"
                    ""
                }
                dnsOut.firstIpv4.isNullOrBlank() -> {
                    dnsErrorNote = "Empty DNS A record"
                    ""
                }
                else -> dnsOut.firstIpv4
            }
        } else {
            resolvedIp = resolveHostWithTimeout(game.probeHost, timeoutMs.toLong())
            if (resolvedIp.isBlank()) {
                dnsErrorNote = "OS DNS resolve failed"
            }
        }

        if (resolvedIp.isBlank()) {
            return GameLivePingResult(
                game = game,
                latencyMs = null,
                lossPct = 100,
                isGoodForGaming = false,
                minPingMs = null,
                jitterMs = null,
                resolvedIp = "",
                routeLabel = routeLabel,
                methodLabel = "TCP 1x RTT",
                sanctionBlocked = true,
                statusNoteEn = dnsErrorNote ?: "DNS resolve failed",
                statusNoteFa = dnsErrorNote ?: "خطا در ترجمه DNS",
            )
        }

        if (!isIpv4Literal(game.probeHost) && isSinkholeIp(resolvedIp)) {
            return GameLivePingResult(
                game = game,
                latencyMs = null,
                lossPct = 100,
                isGoodForGaming = false,
                minPingMs = null,
                jitterMs = null,
                resolvedIp = resolvedIp,
                routeLabel = routeLabel,
                methodLabel = "TCP 1x RTT",
                sanctionBlocked = true,
                statusNoteEn = "Hijacked DNS IP ($resolvedIp) — switch Gaming DNS or enable VPN",
                statusNoteFa = "آی‌پی جعل‌شده ($resolvedIp) — DNS گیم را تغییر دهید یا VPN بزنید",
            )
        }

        val tcpRtts = mutableListOf<Int>()
        repeat(sampleCount) { idx ->
            if (idx > 0) delay(25L)
            val rtt = RealDelaySocketProber.probeTcp1xRtt(resolvedIp, game.probePort, timeoutMs)
            if (rtt != null) tcpRtts += rtt
        }
        val rawAvg = if (tcpRtts.isNotEmpty()) tcpRtts.average().toInt().coerceAtLeast(1) else null

        // When a local TUN adapter (e.g. WinTUN sing-box in DNS-only mode) terminates TCP SYN locally,
        // Socket.connect() completes in 1-5ms even for international servers. Measure real TLS handshake RTT instead.
        val likelyLocalTunTcp = game.probePort == 443 &&
            !isLoopbackOrPrivateIpv4(resolvedIp) &&
            rawAvg != null &&
            rawAvg <= 5

        if (likelyLocalTunTcp) {
            val tlsRtts = mutableListOf<Int>()
            var lastTlsErr: String? = null
            repeat(sampleCount) { idx ->
                if (idx > 0) delay(25L)
                val tlsRes = RealDelaySocketProber.probeTlsSniReachability(
                    resolvedIp = resolvedIp,
                    sniHost = game.probeHost,
                    port = game.probePort,
                    timeoutMs = minOf(2500, timeoutMs),
                    checkHttpStatus = false,
                )
                if (tlsRes.tlsOk && tlsRes.handshakeRttMs != null) {
                    tlsRtts += tlsRes.handshakeRttMs
                } else {
                    lastTlsErr = tlsRes.errorDetail
                }
            }
            val tlsLossPct = (((sampleCount - tlsRtts.size) * 100) / sampleCount).coerceIn(0, 100)
            val tlsAvg = if (tlsRtts.isNotEmpty()) tlsRtts.average().toInt().coerceAtLeast(1) else null
            val tlsMin = tlsRtts.minOrNull()
            val tlsJitter = computeJitterMs(tlsRtts)
            val tlsGood = tlsAvg != null && tlsLossPct == 0 && tlsAvg <= game.targetPingMs.coerceAtMost(145) && (tlsJitter ?: 0) <= 35
            val noteEn = if (tlsAvg != null) {
                "$resolvedIp (TUN TLS) • min ${tlsMin}ms / avg ${tlsAvg}ms${tlsJitter?.let { " ±${it}ms" } ?: ""}"
            } else {
                "TLS/Sanction blocked via TUN ($resolvedIp${lastTlsErr?.let { " • $it" } ?: ""}) — need VPN/Relay"
            }
            val noteFa = if (tlsAvg != null) {
                "$resolvedIp (تایید واقعی TLS) • حداقل ${tlsMin}ms / میانگین ${tlsAvg}ms${tlsJitter?.let { " ±${it}ms" } ?: ""}"
            } else {
                "TLS/تحریم بسته است ($resolvedIp) — نیاز به تونل"
            }
            return GameLivePingResult(
                game = game,
                latencyMs = tlsAvg,
                lossPct = tlsLossPct,
                isGoodForGaming = tlsGood,
                minPingMs = tlsMin,
                jitterMs = tlsJitter,
                resolvedIp = resolvedIp,
                routeLabel = routeLabel,
                methodLabel = "TLS RTT (TUN)",
                sanctionBlocked = tlsAvg == null,
                statusNoteEn = noteEn,
                statusNoteFa = noteFa,
            )
        }

        val lossPct = (((sampleCount - tcpRtts.size) * 100) / sampleCount).coerceIn(0, 100)
        val avg = rawAvg
        val min = tcpRtts.minOrNull()
        val jitter = computeJitterMs(tcpRtts)

        val tlsBlocked = if (avg != null && game.probePort == 443) {
            !RealDelaySocketProber.probeTlsSniReachability(
                resolvedIp = resolvedIp,
                sniHost = game.probeHost,
                port = game.probePort,
                timeoutMs = minOf(2000, timeoutMs),
                checkHttpStatus = false,
            ).tlsOk
        } else {
            false
        }

        val good = avg != null && !tlsBlocked && lossPct == 0 && avg <= game.targetPingMs.coerceAtMost(135) && (jitter ?: 0) <= 30
        val noteEn = when {
            avg == null -> "TCP timeout to $resolvedIp ($routeLabel)"
            tlsBlocked -> "TCP ${avg}ms open ($resolvedIp), TLS/Sanction blocked — need VPN/Relay"
            else -> "$resolvedIp • min ${min}ms / avg ${avg}ms${jitter?.let { " ±${it}ms" } ?: ""}"
        }
        val noteFa = when {
            avg == null -> "عدم اتصال TCP به $resolvedIp ($routeLabel)"
            tlsBlocked -> "TCP باز (${avg}ms -> $resolvedIp)، اما TLS/تحریم بسته است — نیاز به تونل"
            else -> "$resolvedIp • حداقل ${min}ms / میانگین ${avg}ms${jitter?.let { " ±${it}ms" } ?: ""}"
        }
        return GameLivePingResult(
            game = game,
            latencyMs = avg,
            lossPct = lossPct,
            isGoodForGaming = good,
            minPingMs = min,
            jitterMs = jitter,
            resolvedIp = resolvedIp,
            routeLabel = routeLabel,
            methodLabel = "TCP 1x RTT",
            sanctionBlocked = avg == null || tlsBlocked,
            statusNoteEn = noteEn,
            statusNoteFa = noteFa,
        )
    }

    /**
     * Real post-connection verification: tests whether the active VPN tunnel (if [activeSocksPort] is given)
     * OR selected Gaming DNS ([selectedDnsIp]) cleanly resolves and opens TLS to major sanctioned gaming services.
     */
    suspend fun verifyActiveGamingDns(
        timeoutMs: Int = 3200,
        activeSocksPort: Int? = null,
        selectedDnsIp: String? = null,
    ): ActiveGamingDnsReport = withContext(Dispatchers.IO) {
        val targets = listOf(
            "Riot / Valorant Auth" to "auth.riotgames.com",
            "Steam / CS2 API" to "api.steampowered.com",
            "Epic / Fortnite API" to "api.epicgames.dev",
            "EA Sports / Apex Auth" to "accounts.ea.com",
            "Supercell / Clash" to "id.supercell.com",
        )
        val socksPort = activeSocksPort?.takeIf { it in 1..65535 }
        val trimmedDns = selectedDnsIp?.trim().orEmpty()
        val selectedDohUrl = trimmedDns.takeIf {
            it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
        }
        val cleanDns = trimmedDns.takeIf { it.isNotBlank() && selectedDohUrl == null }
        val (dnsHost, dnsPort) = cleanDns?.let { parseHostAndPort(it, 53) } ?: ("" to 53)

        val items = coroutineScope {
            targets.map { (name, host) ->
                async {
                    if (socksPort != null) {
                        val res = RealDelaySocketProber.probeHttpsViaSocks5(
                            socksPort = socksPort,
                            targetHost = host,
                            targetPort = 443,
                            path = "/",
                            timeoutMs = timeoutMs,
                            method = "HEAD",
                        )
                        ActiveGamingDnsCheckItem(
                            serviceName = name,
                            host = host,
                            resolvedIp = "Tunnel :$socksPort",
                            latencyMs = res.rttMs,
                            isHijacked = false,
                            isReachable = res.rttMs != null,
                            tlsVerified = res.rttMs != null,
                            detailNote = if (res.rttMs != null) "HTTP 1x RTT ${res.rttMs}ms" else (res.errorDetail ?: "Timeout"),
                        )
                    } else {
                        val resolvedIp = when {
                            selectedDohUrl != null -> {
                                DnsWireCodec.probeDohWire(selectedDohUrl, host, timeoutMs = minOf(2200, timeoutMs))
                                    .takeIf { it.decoded?.isSuccessNoError == true }
                                    ?.firstIpv4
                                    .orEmpty()
                            }
                            dnsHost.isNotBlank() -> {
                                DnsWireCodec.sendUdpDnsQuery(dnsHost, host, DnsWireCodec.QTYPE_A, port = dnsPort, timeoutMs = minOf(2200, timeoutMs))
                                    .takeIf { it.decoded?.isSuccessNoError == true }
                                    ?.firstIpv4
                                    .orEmpty()
                            }
                            else -> {
                                resolveHostWithTimeout(host, minOf(2200, timeoutMs).toLong())
                            }
                        }
                        val hijacked = resolvedIp.isNotBlank() && isSinkholeIp(resolvedIp)
                        val tcpMs = if (!hijacked && resolvedIp.isNotBlank()) {
                            RealDelaySocketProber.probeTcp1xRtt(resolvedIp, 443, timeoutMs)
                        } else null
                        val tlsRes = if (tcpMs != null) {
                            RealDelaySocketProber.probeTlsSniReachability(resolvedIp, host, 443, timeoutMs = timeoutMs, checkHttpStatus = false)
                        } else null
                        val tlsOk = tlsRes?.tlsOk == true
                        val effectiveLatencyMs = if (
                            tcpMs != null &&
                            tcpMs <= 5 &&
                            !isLoopbackOrPrivateIpv4(resolvedIp) &&
                            tlsRes?.handshakeRttMs != null
                        ) {
                            tlsRes.handshakeRttMs
                        } else {
                            tcpMs
                        }
                        ActiveGamingDnsCheckItem(
                            serviceName = name,
                            host = host,
                            resolvedIp = resolvedIp,
                            latencyMs = effectiveLatencyMs,
                            isHijacked = hijacked,
                            isReachable = !hijacked && effectiveLatencyMs != null && tlsOk,
                            tlsVerified = tlsOk,
                            detailNote = when {
                                resolvedIp.isBlank() -> "DNS failed"
                                hijacked -> "Sinkhole $resolvedIp"
                                effectiveLatencyMs == null -> "TCP timeout ($resolvedIp)"
                                !tlsOk -> "TLS/Sanction reset (${tlsRes?.errorDetail ?: "RST"})"
                                effectiveLatencyMs != tcpMs -> "TLS ${effectiveLatencyMs}ms (TUN) ✓"
                                else -> "TCP ${effectiveLatencyMs}ms + TLS ✓"
                            },
                        )
                    }
                }
            }.awaitAll()
        }

        val cleanCount = items.count { it.isReachable }
        val hijackedCount = items.count { it.isHijacked }
        val effective = cleanCount >= 3 && hijackedCount == 0
        val routeEn = when {
            socksPort != null -> "Verified through Active VPN Tunnel (SOCKS5 :$socksPort)"
            selectedDohUrl != null -> "Verified Direct via Selected Gaming DoH (${parseHostAndPort(selectedDohUrl, 443).first})"
            dnsHost.isNotBlank() -> "Verified Direct via Selected Gaming DNS ($dnsHost:$dnsPort)"
            else -> "Verified Direct via OS System DNS"
        }
        val routeFa = when {
            socksPort != null -> "مسیر تست: از داخل تونل VPN فعال (پورت :$socksPort)"
            selectedDohUrl != null -> "مسیر تست: مستقیم با DoH گیم انتخابی (${parseHostAndPort(selectedDohUrl, 443).first})"
            dnsHost.isNotBlank() -> "مسیر تست: مستقیم با DNS گیم انتخابی ($dnsHost)"
            else -> "مسیر تست: مستقیم با DNS سیستم (بدون تونل)"
        }
        val summaryEn = when {
            effective -> "$cleanCount/${items.size} game services unlocked & TLS verified with 0 hijacks."
            hijackedCount > 0 -> "ISP DNS hijacking detected on $hijackedCount service(s) (10.10.34.x). Switch Gaming DNS or connect VPN."
            else -> "Only $cleanCount/${items.size} game services opened TLS cleanly. Try another Gaming DNS, DPI Desync, or MASQUE UDP."
        }
        val summaryFa = when {
            effective -> "✅ عالی! $cleanCount از ${items.size} سرویس گیم بدون جعل و با تایید واقعی TLS در دسترس هستند."
            hijackedCount > 0 -> "⚠️ جعل DNS اپراتور روی $hijackedCount سرویس شناسایی شد (10.10.34.x). DNS گیم را عوض کنید یا اتصال را روشن کنید."
            else -> "⚠️ فقط $cleanCount از ${items.size} سرویس با TLS واقعی باز شد. DNS دیگر، ضدDPI محلی یا MASQUE UDP را امتحان کنید."
        }
        ActiveGamingDnsReport(
            items = items,
            cleanCount = cleanCount,
            hijackedCount = hijackedCount,
            summaryEn = summaryEn,
            summaryFa = summaryFa,
            isEffective = effective,
            routeSummaryEn = routeEn,
            routeSummaryFa = routeFa,
        )
    }

    /**
     * Parses a WhiteGame-compatible DNS catalog JSON array (optional dynamic override/merge).
     */
    fun parseCustomDnsCatalogJson(jsonText: String): List<DnsSpyResolverEntry> = runCatching {
        val arr = Json.parseToJsonElement(jsonText).jsonArray
        arr.mapIndexedNotNull { idx, elem ->
            val obj = elem.jsonObject
            val ip = obj["ip"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val doh = obj["dohUrl"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }
            if (ip.isBlank() && doh == null) return@mapIndexedNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { ip }
            DnsSpyResolverEntry(
                id = obj["id"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { "custom_$idx" },
                nameEn = obj["nameEn"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { name },
                nameFa = obj["nameFa"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { name },
                ip = ip.ifBlank { "1.1.1.1" },
                category = obj["category"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty().ifBlank { if (doh != null) "DoH" else "Gaming" },
                dohUrl = doh,
                secondaryIp = obj["secondaryIp"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty(),
            )
        }
    }.getOrDefault(emptyList())
}
