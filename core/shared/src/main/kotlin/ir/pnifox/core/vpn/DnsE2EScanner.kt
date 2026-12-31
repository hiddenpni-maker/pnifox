package ir.pnifox.core.vpn

import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.IranPresetsCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

data class DnsResolverCandidate(
    val label: String,
    val ip: String,
    val category: String,
)

enum class DnsRangePresetId(
    val labelEn: String,
    val labelFa: String,
    val hintEn: String,
    val hintFa: String,
) {
    RECOMMENDED_ALL(
        labelEn = "Smart Mix",
        labelFa = "گلچین هوشمند",
        hintEn = "Iran ISPs + Anti-Sanction + Global resolvers",
        hintFa = "ترکیب منتخب اپراتورهای ایران + ضدتحریم + جهانی",
    ),
    IRAN_ISP_LEAK(
        labelEn = "Iran ISPs (Leak)",
        labelFa = "اپراتور ایران (نشتی)",
        hintEn = "TCI, Shatel, Asiatech, ParsOnline, Mobinnet CIDRs for Port-53 blackout leak",
        hintFa = "رنج مخابرات، شاتل، آسیاتک، پارس‌آنلاین و مبین‌نت برای کشف نشتی پورت ۵۳",
    ),
    ANTI_SANCTION_GAMING(
        labelEn = "Anti-Sanction",
        labelFa = "ضدتحریم و گیم",
        hintEn = "Shecan, Electro, Radar, 403, Begzar & Shelter ranges",
        hintFa = "رنج شکن، الکترو، رادار، ۴۰۳، بگذر و شلتر",
    ),
    GLOBAL_ANYCAST(
        labelEn = "Global Anycast",
        labelFa = "جهانی Anycast",
        hintEn = "Cloudflare, Google, Quad9, OpenDNS, Level3, Yandex & AdGuard",
        hintFa = "کلودفلر، گوگل، کواد۹، اوپن‌دی‌ان‌اس، لول۳، یاندکس و ادگارد",
    ),
    CLOUDFLARE_SUBNET(
        labelEn = "CF /24 Sweep",
        labelFa = "رنج کلودفلر /24",
        hintEn = "Sweeps 1.1.1.0/26 & 1.0.0.0/26 SlipNet-style for responsive Anycast edges",
        hintFa = "اسکن رنج 1.1.1.0/26 و 1.0.0.0/26 مشابه SlipNet برای یافتن IP پاسخ‌گو",
    ),
    CUSTOM_ONLY(
        labelEn = "Custom CIDR",
        labelFa = "فقط رنج دلخواه",
        hintEn = "Scans ONLY your pasted IPs, ranges (a-b), or CIDR (x.x.x.0/24)",
        hintFa = "فقط IP، بازه (a-b) یا ساب‌نت CIDR واردشده توسط خودتان را اسکن می‌کند",
    ),
}

enum class DnsScanProtocol(
    val labelEn: String,
    val labelFa: String,
) {
    UDP_53("UDP :53", "UDP پورت ۵۳"),
    DOH_HTTPS("DoH :443", "DoH (HTTPS)"),
    DOT_853("DoT :853", "DoT (TLS)"),
}

enum class DnsScanGoal(
    val labelEn: String,
    val labelFa: String,
    val defaultDomain: String,
) {
    BLACKOUT_NS_LEAK("Blackout Leak (NS/TXT)", "نشتی نت ملی (NS/TXT)", "youtube.com"),
    ANTI_SANCTION_UNBLOCK("Gaming / Anti-Sanction", "رفع تحریم و گیم", "auth.riotgames.com"),
    CLEAN_E2E("General Clean DNS", "تست سلامت و مسمومیت", "cloudflare.com"),
}

enum class DnsLeakStatus {
    EXTERNAL_LEAK_OPEN,
    NOT_CHECKED,
    DOMESTIC_ONLY_OR_BLOCKED,
    POISONED,
    TIMEOUT,
}

enum class BlackoutDiagnosisLevel {
    READY_LEAK_OPEN,
    LIMITED_RETRY_OR_RELAY,
    BLOCKED_NEED_RELAY,
}

data class BlackoutDiagnosisSummary(
    val level: BlackoutDiagnosisLevel,
    val titleEn: String,
    val titleFa: String,
    val detailEn: String,
    val detailFa: String,
    val bestLeakIp: String?,
)

data class DnsE2EResult(
    val label: String,
    val ip: String,
    val category: String,
    val latencyMs: Long,
    val isReachable: Boolean,
    val isPoisoned: Boolean,
    val resolvedSampleIp: String?,
    val statusNoteEn: String,
    val statusNoteFa: String,
    val nsLeakVerified: Boolean = false,
    val leakStatus: DnsLeakStatus = if (isPoisoned) DnsLeakStatus.POISONED else if (isReachable) DnsLeakStatus.EXTERNAL_LEAK_OPEN else DnsLeakStatus.TIMEOUT,
)

/**
 * Zero-ICMP Port-53 End-to-End & Blackout Leak DNS Scanner.
 * Because many Iranian ISPs block ICMP echo (`ping`), this scanner tests real DNS wire
 * resolution over UDP Port 53, verifies A records against ISP sinkholes (`10.10.34.x`),
 * and optionally probes external NS/TXT delegation leaks for DNSTT / Slipstream blackouts.
 */
object DnsE2EScanner {

    val builtInCandidates: List<DnsResolverCandidate> = listOf(
        // Iranian ISP / Domestic Resolvers (priority candidates for UDP/53 blackout leaks)
        DnsResolverCandidate("TCI (مخابرات ۱)", "217.218.127.127", "Iran-ISP"),
        DnsResolverCandidate("TCI Alt (مخابرات ۲)", "217.218.155.155", "Iran-ISP"),
        DnsResolverCandidate("Shatel (شاتل)", "85.15.1.14", "Iran-ISP"),
        DnsResolverCandidate("Asiatech (آسیاتک)", "94.232.174.194", "Iran-ISP"),
        DnsResolverCandidate("ParsOnline (پارس‌آنلاین)", "91.98.128.2", "Iran-ISP"),
        DnsResolverCandidate("Mobinnet (مبین‌نت)", "46.224.1.221", "Iran-ISP"),
        // Iranian Anti-Sanction / Gaming Resolvers
        DnsResolverCandidate("Radar Game (رادار)", "10.202.10.10", "Gaming"),
        DnsResolverCandidate("Radar Alt", "10.202.10.11", "Gaming"),
        DnsResolverCandidate("403 Online", "10.202.10.202", "Gaming"),
        DnsResolverCandidate("403 Alt", "10.202.10.102", "Gaming"),
        DnsResolverCandidate("Shecan DNS (شکن)", "178.22.122.100", "Gaming"),
        DnsResolverCandidate("Shecan Alt", "185.51.200.2", "Gaming"),
        DnsResolverCandidate("Electro DNS (الکترو)", "78.157.42.100", "Gaming"),
        DnsResolverCandidate("Electro Alt", "78.157.42.101", "Gaming"),
        DnsResolverCandidate("Begzar DNS (بگذر)", "185.55.226.26", "Gaming"),
        DnsResolverCandidate("Shelter DNS", "94.103.125.157", "Gaming"),
        // Global Resolvers
        DnsResolverCandidate("Cloudflare Primary", "1.1.1.1", "Global"),
        DnsResolverCandidate("Cloudflare Alt", "1.0.0.1", "Global"),
        DnsResolverCandidate("Google DNS", "8.8.8.8", "Global"),
        DnsResolverCandidate("Google Alt", "8.8.4.4", "Global"),
        DnsResolverCandidate("Quad9 Unfiltered", "9.9.9.10", "DNSTT"),
        DnsResolverCandidate("Quad9 Secure", "9.9.9.9", "Global"),
        DnsResolverCandidate("OpenDNS", "208.67.222.222", "DNSTT"),
        DnsResolverCandidate("OpenDNS Alt", "208.67.220.220", "DNSTT"),
        DnsResolverCandidate("AdGuard DNS", "94.140.14.14", "Global"),
        DnsResolverCandidate("CleanBrowsing", "185.228.168.9", "Global"),
        DnsResolverCandidate("Verisign DNS", "64.6.64.6", "DNSTT"),
    )

    val dohScanCandidates: List<DnsResolverCandidate> = listOf(
        DnsResolverCandidate("Cloudflare DoH", "https://cloudflare-dns.com/dns-query", "DoH"),
        DnsResolverCandidate("Cloudflare IP DoH", "https://1.1.1.1/dns-query", "DoH"),
        DnsResolverCandidate("Cloudflare Alt IP DoH", "https://1.0.0.1/dns-query", "DoH"),
        DnsResolverCandidate("Google IP DoH", "https://8.8.8.8/dns-query", "DoH"),
        DnsResolverCandidate("Google DoH", "https://dns.google/dns-query", "DoH"),
        DnsResolverCandidate("AdGuard DoH", "https://dns.adguard-dns.com/dns-query", "DoH"),
        DnsResolverCandidate("Quad9 DoH", "https://dns.quad9.net/dns-query", "DoH"),
        DnsResolverCandidate("ControlD Unfiltered DoH", "https://freedns.controld.com/p0", "DoH"),
        DnsResolverCandidate("Shecan Anti-Sanction DoH", "https://free.shecan.ir/dns-query", "DoH"),
    )

    val dotScanCandidates: List<DnsResolverCandidate> = listOf(
        DnsResolverCandidate("Cloudflare DoT", "1.1.1.1:853", "DoT"),
        DnsResolverCandidate("Cloudflare Alt DoT", "1.0.0.1:853", "DoT"),
        DnsResolverCandidate("Google IP DoT", "8.8.8.8:853", "DoT"),
        DnsResolverCandidate("Google DoT", "dns.google:853", "DoT"),
        DnsResolverCandidate("Quad9 DoT", "dns.quad9.net:853", "DoT"),
        DnsResolverCandidate("AdGuard DoT", "dns.adguard-dns.com:853", "DoT"),
    )

    private val ispLeakSeeds: List<Pair<String, String>> = listOf(
        "TCI Subnet" to "217.218.127.124-131",
        "TCI Alt Subnet" to "217.218.155.150-158",
        "Shatel Range" to "85.15.1.10-18",
        "Asiatech Range" to "94.232.174.190-198",
        "ParsOnline" to "91.98.128.1-6",
        "Afranet" to "195.146.39.1-6",
        "Mobinnet" to "46.224.1.218-224",
    )

    private val gamingSanctionSeeds: List<Pair<String, String>> = listOf(
        "Radar Range" to "10.202.10.9-14",
        "403 Online" to "10.202.10.102,10.202.10.202",
        "Shecan Primary" to "178.22.122.98-103",
        "Shecan Secondary" to "185.51.200.1-5",
        "Electro Range" to "78.157.42.98-103",
        "Begzar Range" to "185.55.226.24-28,185.55.225.24-26",
        "Shelter Range" to "94.103.125.156-160",
    )

    private val globalAnycastSeeds: List<Pair<String, String>> = listOf(
        "Cloudflare" to "1.1.1.1,1.0.0.1",
        "Google" to "8.8.8.8,8.8.4.4",
        "Quad9" to "9.9.9.9,9.9.9.10,149.112.112.112",
        "OpenDNS" to "208.67.222.222,208.67.220.220",
        "Level3" to "4.2.2.1-6",
        "AdGuard" to "94.140.14.14,94.140.15.15",
        "Verisign" to "64.6.64.6,64.6.65.6",
        "Yandex" to "77.88.8.8,77.88.8.1",
    )

    /**
     * Expands comma/space/newline-separated IPv4s, `ip:port`, CIDR (`x.x.x.0/24`),
     * and dash ranges (`10.202.10.1-50` or `10.202.10.1-10.202.10.50`) safely capped at [maxHosts].
     */
    fun expandIpInputs(rawInput: String, maxHosts: Int = 192): List<String> {
        val out = LinkedHashSet<String>()
        val tokens = rawInput.split(',', '\n', ';', ' ', '\t')
            .map { it.trim() }
            .filter { it.isNotBlank() }

        for (token in tokens) {
            if (out.size >= maxHosts) break
            if (token.startsWith("https://", ignoreCase = true) || token.startsWith("tls://", ignoreCase = true)) {
                out.add(token)
                continue
            }
            if (token.contains('/')) {
                expandCidr(token, maxHosts - out.size).forEach { ip ->
                    if (out.size < maxHosts) out.add(ip)
                }
                continue
            }
            if (token.contains('-')) {
                expandDashRange(token, maxHosts - out.size).forEach { ip ->
                    if (out.size < maxHosts) out.add(ip)
                }
                continue
            }
            val cleanHost = token.substringBefore(':').trim()
            val portSuffix = token.substringAfter(':', "").toIntOrNull()?.let { ":$it" }.orEmpty()
            if (IranPresetsCatalog.isValidIpv4(cleanHost)) {
                out.add("$cleanHost$portSuffix")
            }
        }
        return out.toList()
    }

    private fun ipv4ToLong(ip: String): Long? {
        if (!IranPresetsCatalog.isValidIpv4(ip)) return null
        val parts = ip.trim().split('.').map { it.toLong() }
        return (parts[0] shl 24) or (parts[1] shl 16) or (parts[2] shl 8) or parts[3]
    }

    private fun longToIpv4(v: Long): String =
        "${(v ushr 24) and 0xFF}.${(v ushr 16) and 0xFF}.${(v ushr 8) and 0xFF}.${v and 0xFF}"

    private fun expandCidr(cidr: String, limit: Int): List<String> {
        if (limit <= 0) return emptyList()
        val ipStr = cidr.substringBefore('/').trim()
        val prefix = cidr.substringAfter('/', "").toIntOrNull() ?: return emptyList()
        if (prefix !in 16..32) return emptyList()
        val base = ipv4ToLong(ipStr) ?: return emptyList()
        if (prefix == 32) return listOf(longToIpv4(base))

        val hostBits = 32 - prefix
        val mask = (-1L shl hostBits) and 0xFFFF_FFFFL
        val netStart = base and mask
        val netEnd = netStart or ((1L shl hostBits) - 1L)
        val firstUsable = if (prefix <= 30) netStart + 1L else netStart
        val lastUsable = if (prefix <= 30) netEnd - 1L else netEnd
        val count = (lastUsable - firstUsable + 1L).coerceAtLeast(1L)
        val target = minOf(count, limit.toLong()).toInt()
        val res = ArrayList<String>(target)
        if (count <= limit.toLong()) {
            var cur = firstUsable
            while (cur <= lastUsable) {
                res += longToIpv4(cur)
                cur++
            }
        } else {
            for (i in 0 until target) {
                val addr = if (target == 1) firstUsable else firstUsable + (i.toLong() * (count - 1L)) / (target - 1L)
                res += longToIpv4(addr)
            }
        }
        return res
    }

    private fun expandDashRange(expr: String, limit: Int): List<String> {
        if (limit <= 0) return emptyList()
        val left = expr.substringBefore('-').trim()
        val right = expr.substringAfter('-').trim()
        val startLong = ipv4ToLong(left) ?: return emptyList()
        val endIp = if (right.contains('.')) {
            right
        } else {
            val endLast = right.toIntOrNull() ?: return emptyList()
            if (endLast !in 0..255) return emptyList()
            "${left.substringBeforeLast('.')}.$endLast"
        }
        val endLong = ipv4ToLong(endIp) ?: return emptyList()
        val lo = minOf(startLong, endLong)
        val hi = maxOf(startLong, endLong)
        val count = (hi - lo + 1L).coerceAtLeast(1L)
        val target = minOf(count, limit.toLong()).toInt()
        val res = ArrayList<String>(target)
        if (count <= limit.toLong()) {
            var cur = lo
            while (cur <= hi) {
                res += longToIpv4(cur)
                cur++
            }
        } else {
            for (i in 0 until target) {
                val addr = if (target == 1) lo else lo + (i.toLong() * (count - 1L)) / (target - 1L)
                res += longToIpv4(addr)
            }
        }
        return res
    }

    fun candidatesForPreset(
        preset: DnsRangePresetId,
        extraInput: String = "",
        protocol: DnsScanProtocol = DnsScanProtocol.UDP_53,
    ): List<DnsResolverCandidate> {
        val customEntries = expandIpInputs(extraInput).map { ip ->
            DnsResolverCandidate("Custom ($ip)", ip, "Custom")
        }
        if (protocol == DnsScanProtocol.DOH_HTTPS) {
            val urls = extraInput.split(',', ';', '\n', '\t', ' ')
                .map { it.trim() }
                .filter { it.startsWith("https://", ignoreCase = true) }
                .map { DnsResolverCandidate("Custom DoH", it, "DoH") }
            return if (preset == DnsRangePresetId.CUSTOM_ONLY && urls.isNotEmpty()) {
                urls.distinctBy { it.ip }
            } else {
                (dohScanCandidates + urls).distinctBy { it.ip }
            }
        }
        if (protocol == DnsScanProtocol.DOT_853) {
            return if (preset == DnsRangePresetId.CUSTOM_ONLY && customEntries.isNotEmpty()) {
                customEntries.distinctBy { it.ip }
            } else {
                (dotScanCandidates + customEntries).distinctBy { it.ip }
            }
        }
        val base = when (preset) {
            DnsRangePresetId.RECOMMENDED_ALL -> builtInCandidates
            DnsRangePresetId.IRAN_ISP_LEAK -> ispLeakSeeds.flatMap { (label, expr) ->
                expandIpInputs(expr, maxHosts = 24).map { ip -> DnsResolverCandidate(label, ip, "Iran-ISP") }
            }
            DnsRangePresetId.ANTI_SANCTION_GAMING -> gamingSanctionSeeds.flatMap { (label, expr) ->
                expandIpInputs(expr, maxHosts = 24).map { ip -> DnsResolverCandidate(label, ip, "Gaming") }
            }
            DnsRangePresetId.GLOBAL_ANYCAST -> globalAnycastSeeds.flatMap { (label, expr) ->
                expandIpInputs(expr, maxHosts = 24).map { ip -> DnsResolverCandidate(label, ip, "Global") }
            }
            DnsRangePresetId.CLOUDFLARE_SUBNET -> (
                expandIpInputs("1.1.1.1/26", maxHosts = 48).map { DnsResolverCandidate("CF 1.1.1.x", it, "Global") } +
                    expandIpInputs("1.0.0.1/26", maxHosts = 48).map { DnsResolverCandidate("CF 1.0.0.x", it, "Global") }
                )
            DnsRangePresetId.CUSTOM_ONLY -> emptyList()
        }
        return (base + customEntries).distinctBy { it.ip }
    }

    fun pairedSecondaryFor(primaryAddress: String): String {
        val cleanIp = primaryAddress.trim()
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("tls://").removePrefix("quic://")
            .substringBefore('/').substringBefore(':')
        return when (cleanIp) {
            "178.22.122.100" -> "185.51.200.2:53"
            "185.51.200.2" -> "178.22.122.100:53"
            "78.157.42.100" -> "78.157.42.101:53"
            "78.157.42.101" -> "78.157.42.100:53"
            "10.202.10.202" -> "10.202.10.102:53"
            "10.202.10.102" -> "10.202.10.202:53"
            "10.202.10.10" -> "10.202.10.11:53"
            "10.202.10.11" -> "10.202.10.10:53"
            "185.55.226.26" -> "185.55.225.25:53"
            "94.103.125.157" -> "94.103.125.158:53"
            "1.1.1.1" -> "1.0.0.1:53"
            "1.0.0.1" -> "1.1.1.1:53"
            "8.8.8.8" -> "8.8.4.4:53"
            "8.8.4.4" -> "8.8.8.8:53"
            "9.9.9.9" -> "149.112.112.112:53"
            "208.67.222.222" -> "208.67.220.220:53"
            "94.140.14.14" -> "94.140.15.15:53"
            else -> ""
        }
    }

    suspend fun scanResolvers(
        extraIpsCsv: String = "",
        probeDomain: String = "youtube.com",
        concurrency: Int = 8,
        timeoutMs: Int = 1_800,
        blackoutLeakCheck: Boolean = false,
        tunnelNameserver: String = "",
        candidates: List<DnsResolverCandidate> = builtInCandidates,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): List<DnsE2EResult> = coroutineScope {
        val extras = expandIpInputs(extraIpsCsv).map { DnsResolverCandidate("Custom ($it)", it, "Custom") }
        val allCandidates = (candidates + extras).distinctBy { it.ip }
        val total = allCandidates.size.coerceAtLeast(1)
        val doneCount = AtomicInteger(0)
        val sem = Semaphore(concurrency.coerceIn(1, 20))

        allCandidates.map { candidate ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val res = probeSingle(
                        candidate = candidate,
                        probeDomain = probeDomain,
                        timeoutMs = timeoutMs,
                        blackoutLeakCheck = blackoutLeakCheck,
                        tunnelNameserver = tunnelNameserver,
                    )
                    val cur = doneCount.incrementAndGet()
                    onProgress?.invoke(cur, total)
                    res
                }
            }
        }.awaitAll().sortedWith(
            compareBy<DnsE2EResult>(
                { !(it.isReachable && !it.isPoisoned) },
                { !it.nsLeakVerified },
                { it.latencyMs },
            ),
        )
    }

    /**
     * SlipNet-grade Pro Scanner supporting ready CIDR/ISP presets, custom CIDR & dash ranges,
     * multi-protocol probes (`UDP :53`, `DoH :443`, `DoT :853`), and goal-specific ranking.
     */
    suspend fun scanPro(
        rangePreset: DnsRangePresetId = DnsRangePresetId.RECOMMENDED_ALL,
        scanGoal: DnsScanGoal = DnsScanGoal.BLACKOUT_NS_LEAK,
        protocol: DnsScanProtocol = DnsScanProtocol.UDP_53,
        extraInput: String = "",
        customProbeDomain: String = "",
        tunnelNameserver: String = "",
        timeoutMs: Int = 1_600,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): List<DnsE2EResult> = coroutineScope {
        val candidates = candidatesForPreset(rangePreset, extraInput, protocol)
        if (candidates.isEmpty()) return@coroutineScope emptyList()
        val domain = customProbeDomain.trim().ifBlank { scanGoal.defaultDomain }
        val checkLeak = scanGoal == DnsScanGoal.BLACKOUT_NS_LEAK && protocol == DnsScanProtocol.UDP_53
        val total = candidates.size
        val doneCount = AtomicInteger(0)
        val sem = Semaphore(if (candidates.size > 40) 16 else 10)

        val raw = candidates.map { candidate ->
            async(Dispatchers.IO) {
                sem.withPermit {
                    val res = probeSingleWithProtocol(
                        candidate = candidate,
                        protocol = protocol,
                        probeDomain = domain,
                        timeoutMs = timeoutMs,
                        blackoutLeakCheck = checkLeak,
                        tunnelNameserver = tunnelNameserver,
                    )
                    val cur = doneCount.incrementAndGet()
                    onProgress?.invoke(cur, total)
                    res
                }
            }
        }.awaitAll()

        if (scanGoal == DnsScanGoal.ANTI_SANCTION_UNBLOCK) {
            raw.sortedWith(
                compareBy<DnsE2EResult>(
                    { !(it.isReachable && !it.isPoisoned) },
                    { it.category != "Gaming" && it.category != "Custom" },
                    { it.latencyMs },
                ),
            )
        } else {
            raw.sortedWith(
                compareBy<DnsE2EResult>(
                    { !(it.isReachable && !it.isPoisoned) },
                    { !it.nsLeakVerified },
                    { it.latencyMs },
                ),
            )
        }
    }

    /** Anti-sanction + clean global resolvers (excludes domestic ISP resolvers that censor games/apps). */
    fun antiSanctionScanCandidates(): List<DnsResolverCandidate> =
        builtInCandidates.filter { it.category != "Iran-ISP" }

    /**
     * Runs Port-53 scan tuned to the selected [engineType]:
     * - `DNS_CHANGER`: scans anti-sanction/global resolvers against `auth.riotgames.com` without NS-leak check.
     * - Tunnel modes (`CUSTOM_DNSTT` / `AUTO_TUNNEL`): scans domestic ISP & global resolvers for external NS/TXT leak.
     */
    suspend fun scanResolversForEngine(
        engineType: DnsEngineType,
        extraIpsCsv: String = "",
        tunnelNameserver: String = "",
        blackoutLeakCheck: Boolean = true,
        timeoutMs: Int = 1_800,
        onProgress: ((done: Int, total: Int) -> Unit)? = null,
    ): List<DnsE2EResult> {
        val isChanger = engineType == DnsEngineType.DNS_CHANGER
        val probeHost = if (isChanger) "auth.riotgames.com" else "youtube.com"
        val checkLeak = blackoutLeakCheck && !isChanger
        val results = scanResolvers(
            extraIpsCsv = extraIpsCsv,
            probeDomain = probeHost,
            timeoutMs = timeoutMs,
            blackoutLeakCheck = checkLeak,
            tunnelNameserver = tunnelNameserver,
            candidates = if (isChanger) antiSanctionScanCandidates() else builtInCandidates,
            onProgress = onProgress,
        )
        if (!isChanger) return results
        return results.sortedWith(
            compareBy<DnsE2EResult>(
                { !(it.isReachable && !it.isPoisoned) },
                { it.category != "Gaming" && it.category != "Custom" },
                { it.latencyMs },
            ),
        )
    }

    fun probeSingle(
        candidate: DnsResolverCandidate,
        probeDomain: String = "youtube.com",
        timeoutMs: Int = 1_800,
        blackoutLeakCheck: Boolean = false,
        tunnelNameserver: String = "",
        port: Int = 53,
    ): DnsE2EResult {
        val (cleanIp, effectivePort) = parseHostPort(candidate.ip, port)
        val aOutcome = DnsWireCodec.sendUdpDnsQuery(
            resolverIp = cleanIp,
            domain = probeDomain,
            qType = DnsWireCodec.QTYPE_A,
            port = effectivePort,
            timeoutMs = timeoutMs,
        )
        return buildResultFromOutcome(
            candidate = candidate,
            protoTag = "UDP/53",
            aOutcome = aOutcome,
            leakProbe = if (blackoutLeakCheck) {
                { targetNs, qType ->
                    DnsWireCodec.sendUdpDnsQuery(
                        resolverIp = cleanIp,
                        domain = targetNs,
                        qType = qType,
                        port = effectivePort,
                        timeoutMs = timeoutMs,
                    )
                }
            } else {
                null
            },
            tunnelNameserver = tunnelNameserver,
        )
    }

    fun probeSingleWithProtocol(
        candidate: DnsResolverCandidate,
        protocol: DnsScanProtocol,
        probeDomain: String = "youtube.com",
        timeoutMs: Int = 1_800,
        blackoutLeakCheck: Boolean = false,
        tunnelNameserver: String = "",
    ): DnsE2EResult = when (protocol) {
        DnsScanProtocol.UDP_53 -> probeSingle(
            candidate = candidate,
            probeDomain = probeDomain,
            timeoutMs = timeoutMs,
            blackoutLeakCheck = blackoutLeakCheck,
            tunnelNameserver = tunnelNameserver,
        )
        DnsScanProtocol.DOH_HTTPS -> {
            if (candidate.ip.startsWith("tls://", ignoreCase = true) || candidate.ip.startsWith("quic://", ignoreCase = true)) {
                DnsE2EResult(
                    label = candidate.label,
                    ip = candidate.ip,
                    category = candidate.category,
                    latencyMs = 9999L,
                    isReachable = false,
                    isPoisoned = false,
                    resolvedSampleIp = "",
                    statusNoteEn = "Invalid DoH URL scheme (expected https://)",
                    statusNoteFa = "آدرس DoH نامعتبر (باید با https:// شروع شود)",
                )
            } else {
                val url = if (candidate.ip.startsWith("http", ignoreCase = true)) candidate.ip else "https://${candidate.ip}/dns-query"
                val outcome = DnsWireCodec.probeDohWire(url, probeDomain, DnsWireCodec.QTYPE_A, timeoutMs = timeoutMs.coerceAtLeast(2500))
                buildResultFromOutcome(candidate, "DoH", outcome, leakProbe = null, tunnelNameserver = tunnelNameserver)
            }
        }
        DnsScanProtocol.DOT_853 -> {
            val (cleanHost, dotPort) = parseHostPort(candidate.ip.removePrefix("tls://"), 853)
            val outcome = DnsWireCodec.probeDotWire(cleanHost, probeDomain, DnsWireCodec.QTYPE_A, port = dotPort, timeoutMs = timeoutMs.coerceAtLeast(2500))
            buildResultFromOutcome(candidate, "DoT", outcome, leakProbe = null, tunnelNameserver = tunnelNameserver)
        }
    }

    private fun parseHostPort(raw: String, defaultPort: Int): Pair<String, Int> {
        val trimmed = raw.trim()
        if (trimmed.startsWith("[")) {
            val closeIdx = trimmed.indexOf(']')
            if (closeIdx > 1) {
                val host = trimmed.substring(1, closeIdx).trim()
                val rest = trimmed.substring(closeIdx + 1)
                val p = if (rest.startsWith(":")) rest.substring(1).toIntOrNull()?.coerceIn(1, 65535) else null
                return host to (p ?: defaultPort)
            }
        }
        val colonCount = trimmed.count { it == ':' }
        if (colonCount > 1) return trimmed to defaultPort
        val host = trimmed.substringBefore(':').trim()
        val p = trimmed.substringAfter(':', "").toIntOrNull()?.coerceIn(1, 65535) ?: defaultPort
        return host to p
    }

    private fun buildResultFromOutcome(
        candidate: DnsResolverCandidate,
        protoTag: String,
        aOutcome: DnsWireCodec.DnsProbeOutcome,
        leakProbe: ((domain: String, qType: Int) -> DnsWireCodec.DnsProbeOutcome)?,
        tunnelNameserver: String,
    ): DnsE2EResult {
        val decoded = aOutcome.decoded
        if (decoded == null) {
            return DnsE2EResult(
                label = candidate.label,
                ip = candidate.ip,
                category = candidate.category,
                latencyMs = 9999L,
                isReachable = false,
                isPoisoned = false,
                resolvedSampleIp = null,
                statusNoteEn = "$protoTag timed out",
                statusNoteFa = "عدم پاسخ $protoTag",
                nsLeakVerified = false,
                leakStatus = DnsLeakStatus.TIMEOUT,
            )
        }
        val rtt = (aOutcome.latencyMs ?: 1).toLong().coerceAtLeast(1L)
        if (!decoded.isSuccessNoError) {
            val rcodeName = DnsWireCodec.rcodeLabel(decoded.rcode)
            return DnsE2EResult(
                label = candidate.label,
                ip = candidate.ip,
                category = candidate.category,
                latencyMs = 9999L,
                isReachable = false,
                isPoisoned = false,
                resolvedSampleIp = null,
                statusNoteEn = "DNS rejected ($rcodeName)",
                statusNoteFa = "رد کوئری توسط رِزالور ($rcodeName)",
                nsLeakVerified = false,
                leakStatus = DnsLeakStatus.TIMEOUT,
            )
        }

        val answerIp = aOutcome.firstIpv4
        if (answerIp.isNullOrBlank()) {
            return DnsE2EResult(
                label = candidate.label,
                ip = candidate.ip,
                category = candidate.category,
                latencyMs = 9999L,
                isReachable = false,
                isPoisoned = false,
                resolvedSampleIp = null,
                statusNoteEn = "Empty A record returned (NOERROR without IP)",
                statusNoteFa = "پاسخ خالی بدون آی‌پی (غیرقابل استفاده)",
                nsLeakVerified = false,
                leakStatus = DnsLeakStatus.DOMESTIC_ONLY_OR_BLOCKED,
            )
        }

        val poisoned = aOutcome.isPoisoned || LocalDpiDesyncServer.isPoisonedIp(answerIp)
        if (poisoned) {
            return DnsE2EResult(
                label = candidate.label,
                ip = candidate.ip,
                category = candidate.category,
                latencyMs = rtt,
                isReachable = true,
                isPoisoned = true,
                resolvedSampleIp = answerIp,
                statusNoteEn = "Poisoned ($answerIp sinkhole)",
                statusNoteFa = "مسموم‌سازی شده ($answerIp)",
                nsLeakVerified = false,
                leakStatus = DnsLeakStatus.POISONED,
            )
        }

        if (leakProbe != null) {
            val targetNs = tunnelNameserver.trim().ifBlank { "cloudflare.com" }
            val qType = if (tunnelNameserver.isNotBlank()) DnsWireCodec.QTYPE_TXT else DnsWireCodec.QTYPE_NS
            val leakOutcome = leakProbe(targetNs, qType)
            val leakDecoded = leakOutcome.decoded
            val forwarded = leakDecoded != null &&
                leakDecoded.isSuccessNoError &&
                (leakDecoded.hasAuthorityOrTxtRecord || leakDecoded.nsCount > 0)
            if (forwarded) {
                val totalRtt = (leakOutcome.latencyMs?.toLong() ?: rtt).coerceAtLeast(1L)
                return DnsE2EResult(
                    label = candidate.label,
                    ip = candidate.ip,
                    category = candidate.category,
                    latencyMs = totalRtt,
                    isReachable = true,
                    isPoisoned = false,
                    resolvedSampleIp = answerIp,
                    statusNoteEn = "Port-53 Leak Open (${totalRtt}ms) — Ready for DNSTT/Slipstream",
                    statusNoteFa = "نشتی پورت ۵۳ باز است ✓ (${totalRtt}ms) — آماده DNSTT",
                    nsLeakVerified = true,
                    leakStatus = DnsLeakStatus.EXTERNAL_LEAK_OPEN,
                )
            }
            val leakErrNote = when {
                leakDecoded == null -> "NS/TXT timed out"
                !leakDecoded.isSuccessNoError -> DnsWireCodec.rcodeLabel(leakDecoded.rcode)
                else -> "empty NS/TXT"
            }
            return DnsE2EResult(
                label = candidate.label,
                ip = candidate.ip,
                category = candidate.category,
                latencyMs = rtt,
                isReachable = true,
                isPoisoned = false,
                resolvedSampleIp = answerIp,
                statusNoteEn = "Domestic A OK ($answerIp), external NS blocked ($leakErrNote)",
                statusNoteFa = "پاسخ A باز است ($answerIp)، اما نشتی خارجی NS بسته ($leakErrNote)",
                nsLeakVerified = false,
                leakStatus = DnsLeakStatus.DOMESTIC_ONLY_OR_BLOCKED,
            )
        }

        return DnsE2EResult(
            label = candidate.label,
            ip = candidate.ip,
            category = candidate.category,
            latencyMs = rtt,
            isReachable = true,
            isPoisoned = false,
            resolvedSampleIp = answerIp,
            statusNoteEn = "Clean $protoTag ($answerIp)",
            statusNoteFa = "پاسخ سالم $protoTag ($answerIp)",
            nsLeakVerified = false,
            leakStatus = DnsLeakStatus.NOT_CHECKED,
        )
    }

    fun diagnoseBlackout(
        results: List<DnsE2EResult>,
        hasCustomTunnel: Boolean,
        protocol: DnsScanProtocol? = null,
    ): BlackoutDiagnosisSummary {
        val inferredProto = protocol ?: when {
            results.any { it.ip.startsWith("https://", ignoreCase = true) || it.statusNoteEn.contains("DoH", ignoreCase = true) } -> DnsScanProtocol.DOH_HTTPS
            results.any { it.ip.endsWith(":853") || it.statusNoteEn.contains("DoT", ignoreCase = true) } -> DnsScanProtocol.DOT_853
            else -> DnsScanProtocol.UDP_53
        }
        val leakOpen = results.filter { !it.isPoisoned && (it.nsLeakVerified || it.leakStatus == DnsLeakStatus.EXTERNAL_LEAK_OPEN && it.isReachable) }
        val domesticOrGaming = results.filter { it.isReachable && !it.isPoisoned }
        val poisonedCount = results.count { it.isPoisoned }

        if (inferredProto == DnsScanProtocol.DOH_HTTPS || inferredProto == DnsScanProtocol.DOT_853) {
            val protoLabel = if (inferredProto == DnsScanProtocol.DOH_HTTPS) "DoH (HTTPS/443)" else "DoT (TLS/853)"
            val cleanEnc = domesticOrGaming.firstOrNull()
            return if (cleanEnc != null) {
                BlackoutDiagnosisSummary(
                    level = BlackoutDiagnosisLevel.READY_LEAK_OPEN,
                    titleEn = "Clean $protoLabel Ready: ${cleanEnc.label} (${cleanEnc.latencyMs}ms)",
                    titleFa = "رزولور سالم $protoLabel پیدا شد: ${cleanEnc.label} (${cleanEnc.latencyMs}ms)",
                    detailEn = "Encrypted $protoLabel works cleanly on this network ($poisonedCount poisoned). Tap 'Apply Best' to use it in DNS Tunnel or DNS Changer.",
                    detailFa = "مسیر رمزنگاری‌شده $protoLabel روی این اینترنت سالم است ($poisonedCount مورد مسموم). می‌توانید مستقیم برای تونل DNS یا تغییر DNS اعمالش کنید.",
                    bestLeakIp = cleanEnc.ip,
                )
            } else {
                BlackoutDiagnosisSummary(
                    level = BlackoutDiagnosisLevel.BLOCKED_NEED_RELAY,
                    titleEn = "All Tested $protoLabel Resolvers Blocked/Unreachable",
                    titleFa = "مسیر $protoLabel بسته است — هیچ رزولوری پاسخ نداد",
                    detailEn = if (inferredProto == DnsScanProtocol.DOT_853) {
                        "Port 853 (DoT) is blocked or dropped on this network. Switch to DoH (HTTPS/443) or UDP Port 53 scan."
                    } else {
                        "Direct DoH endpoints did not respond. Try UDP Port 53 scan, MHR, or Unblock (MASQUE / Firefox VPN)."
                    },
                    detailFa = if (inferredProto == DnsScanProtocol.DOT_853) {
                        "پورت ۸۵۳ (DoT) روی این شبکه بسته است. از «DoH (HTTPS)» یا «اسکن UDP پورت ۵۳» استفاده کنید."
                    } else {
                        "هیچ سرور DoH مستقیمی پاسخ نداد. «اسکن UDP پورت ۵۳»، «MHR» یا تب «رفع فیلتر» را امتحان کنید."
                    },
                    bestLeakIp = null,
                )
            }
        }

        return when {
            leakOpen.any { it.nsLeakVerified } -> {
                val b = leakOpen.first { it.nsLeakVerified }
                BlackoutDiagnosisSummary(
                    level = BlackoutDiagnosisLevel.READY_LEAK_OPEN,
                    titleEn = "Port-53 Leak Found: ${b.label} (${b.ip}) • ${b.latencyMs}ms",
                    titleFa = "نشتی پورت ۵۳ باز پیدا شد: ${b.label} (${b.ip}) • ${b.latencyMs}ms",
                    detailEn = if (hasCustomTunnel) {
                        "Tap 'Apply' on ${b.ip} and tap Connect on DNSTT. Once connected, tap 'Open in Telegram' (tg://socks)."
                    } else {
                        "Port-53 external leak works on your network! Import a slipnet:// or DNSTT config (or try Auto DNS Tunnel), apply ${b.ip}, and connect."
                    },
                    detailFa = if (hasCustomTunnel) {
                        "این DNS روی اینترنت فعلی شما نشتی پورت ۵۳ به خارج دارد. روی «اعمال» بزنید و دکمه اتصال DNSTT را بزنید؛ سپس با دکمه tg://socks تلگرام را باز کنید."
                    } else {
                        "پورت ۵۳ روی نت شما به خارج نشتی دارد! برای استفاده، یک لینک slipnet:// یا مشخصات سرور DNSTT وارد کنید یا از «اتصال خودکار» استفاده کنید."
                    },
                    bestLeakIp = b.ip,
                )
            }
            domesticOrGaming.isNotEmpty() -> {
                val b = domesticOrGaming.first()
                BlackoutDiagnosisSummary(
                    level = BlackoutDiagnosisLevel.LIMITED_RETRY_OR_RELAY,
                    titleEn = "DNS Reachable (${b.ip}), but External NS Leak Blocked ($poisonedCount poisoned)",
                    titleFa = "فقط DNS داخلی/تحریم (${b.ip}) پاسخ داد — نشتی پورت ۵۳ بسته به نظر می‌رسد",
                    detailEn = "DNSTT/Slipstream over Port 53 is blocked on tested resolvers. Try MHR (Google Fronting), Akamai CDN in Unblock, or a Telegram 'ee' proxy hosted on an Iranian whitelist relay.",
                    detailFa = "رِزالورهای تست‌شده اجازه کوئری خارجی DNSTT ندادند ($poisonedCount مورد مسموم). از «MHR (رله گوگل)»، «اکامای CDN» در تب رفع فیلتر، یا پروکسی تلگرام ee با سرور واسط داخلی وایت‌لیست استفاده کنید.",
                    bestLeakIp = b.ip,
                )
            }
            else -> BlackoutDiagnosisSummary(
                level = BlackoutDiagnosisLevel.BLOCKED_NEED_RELAY,
                titleEn = "Total UDP/53 Cut — Complete Blackout Detected",
                titleFa = "خاموشی کامل پورت ۵۳ — هیچ رِزالور فعالی پاسخ نداد",
                detailEn = "Your ISP appears to block all external Port-53 DNS forwarding. Use a Telegram 'ee' FakeTLS proxy running on a whitelisted domestic Iran relay server, or MHR if Google is reachable.",
                detailFa = "در حال حاضر کل خروجی پورت ۵۳ روی اینترنت شما بسته است. در این حالت فقط «پروکسی تلگرام ee روی سرور واسط داخل ایران (وایت‌لیست)» یا در صورت باز بودن گوگل تب «MHR» و یا اشتراک هات‌اسپات از یک خط متصل دیگر جواب می‌دهد.",
                bestLeakIp = null,
            )
        }
    }
}
