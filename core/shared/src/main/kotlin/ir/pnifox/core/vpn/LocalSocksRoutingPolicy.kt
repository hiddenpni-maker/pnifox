package ir.pnifox.core.vpn

import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ParsedRuleKind
import ir.pnifox.core.model.PnifoxRulesetsCatalog
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

enum class LocalSocksDecision {
    PROXY,
    DIRECT,
    BLOCK,
}

/**
 * Unified, engine-agnostic SOCKS5 routing policy used on Android across ALL engines
 * (TunnelBear, Firefox VPN, Proton VPN, OpenRung, Aether/Unblock, PNIFOX Core, and Servers).
 *
 * Evaluates Block rules first, then Direct/Bypass Iran/Private LAN/Custom Direct rules,
 * falling back to PROXY (the active VPN core).
 */
class LocalSocksRoutingPolicy(
    private val bypassIran: Boolean,
    private val bypassPrivateLan: Boolean,
    private val blockAds: Boolean,
    private val directExact: Set<String>,
    private val directSuffixes: List<String>,
    private val directKeywords: List<String>,
    private val directRegexes: List<Regex>,
    private val directCidrs: List<CidrRule>,
    private val blockExact: Set<String>,
    private val blockSuffixes: List<String>,
    private val blockKeywords: List<String>,
    private val blockRegexes: List<Regex>,
    private val blockCidrs: List<CidrRule>,
) {
    val isActive: Boolean
        get() = bypassIran || bypassPrivateLan || blockAds ||
            directExact.isNotEmpty() || directSuffixes.isNotEmpty() || directKeywords.isNotEmpty() ||
            directRegexes.isNotEmpty() || directCidrs.isNotEmpty() ||
            blockExact.isNotEmpty() || blockSuffixes.isNotEmpty() || blockKeywords.isNotEmpty() ||
            blockRegexes.isNotEmpty() || blockCidrs.isNotEmpty()

    fun decide(rawHost: String): LocalSocksDecision {
        val host = normalizeHost(rawHost)
        if (host.isEmpty()) return LocalSocksDecision.PROXY

        val parsedIp = parseLiteralIp(host)

        // 1. Block rules (AdBlock + Custom Block)
        if (parsedIp != null) {
            if (blockCidrs.any { it.matches(parsedIp) }) return LocalSocksDecision.BLOCK
        } else {
            if (host in blockExact) return LocalSocksDecision.BLOCK
            if (blockSuffixes.any { matchesSuffix(host, it) }) return LocalSocksDecision.BLOCK
            if (blockKeywords.any { host.contains(it) }) return LocalSocksDecision.BLOCK
            if (blockRegexes.any { it.containsMatchIn(host) }) return LocalSocksDecision.BLOCK
        }

        // 2. Direct / Bypass rules (Private LAN + Bypass Iran + Custom Direct)
        if (parsedIp != null) {
            if (parsedIp.isLoopbackAddress) return LocalSocksDecision.DIRECT
            if (bypassPrivateLan && isPrivateOrLocal(parsedIp)) return LocalSocksDecision.DIRECT
            if (directCidrs.any { it.matches(parsedIp) }) return LocalSocksDecision.DIRECT
            return LocalSocksDecision.PROXY
        }

        if (bypassPrivateLan && (host == "localhost" || host.endsWith(".local") || host.endsWith(".lan"))) {
            return LocalSocksDecision.DIRECT
        }
        if (host in directExact) return LocalSocksDecision.DIRECT
        if (directSuffixes.any { matchesSuffix(host, it) }) return LocalSocksDecision.DIRECT
        if (directKeywords.any { host.contains(it) }) return LocalSocksDecision.DIRECT
        if (directRegexes.any { it.containsMatchIn(host) }) return LocalSocksDecision.DIRECT

        return LocalSocksDecision.PROXY
    }

    private fun matchesSuffix(host: String, suffix: String): Boolean {
        val clean = suffix.removePrefix(".")
        if (clean.isEmpty()) return false
        return host == clean || host.endsWith(".$clean")
    }

    private fun parseLiteralIp(host: String): InetAddress? = parseStrictLiteralIp(host)

    private fun isPrivateOrLocal(ip: InetAddress): Boolean {
        if (ip.isLoopbackAddress || ip.isSiteLocalAddress || ip.isLinkLocalAddress || ip.isAnyLocalAddress) {
            return true
        }
        val b = ip.address
        if (b.size == 4) {
            val b0 = b[0].toInt() and 0xFF
            val b1 = b[1].toInt() and 0xFF
            // 100.64.0.0/10 (CGNAT)
            if (b0 == 100 && (b1 and 0xC0) == 64) return true
        } else if (b.size == 16) {
            // fc00::/7 (Unique Local IPv6)
            val b0 = b[0].toInt() and 0xFF
            if ((b0 and 0xFE) == 0xFC) return true
        }
        return false
    }

    data class CidrRule(val network: ByteArray, val prefixLen: Int) {
        fun matches(ip: InetAddress): Boolean {
            val addr = ip.address
            if (addr.size != network.size) return false
            val fullBytes = prefixLen / 8
            val remBits = prefixLen % 8
            for (i in 0 until fullBytes) {
                if (addr[i] != network[i]) return false
            }
            if (remBits > 0) {
                val mask = (0xFF shl (8 - remBits)) and 0xFF
                if ((addr[fullBytes].toInt() and mask) != (network[fullBytes].toInt() and mask)) {
                    return false
                }
            }
            return true
        }

        companion object {
            fun parse(raw: String): CidrRule? = runCatching {
                val parts = raw.trim().split('/', limit = 2)
                val inet = parseStrictLiteralIp(parts[0]) ?: return null
                val maxPrefix = if (inet is Inet6Address) 128 else if (inet is Inet4Address) 32 else return null
                val prefix = if (parts.size == 2) {
                    val parsed = parts[1].trim().toIntOrNull() ?: return null
                    if (parsed !in 0..maxPrefix) return null
                    parsed
                } else {
                    maxPrefix
                }
                CidrRule(inet.address, prefix)
            }.getOrNull()
        }
    }

    companion object {
        internal fun normalizeHost(rawHost: String): String {
            var h = rawHost.trim()
            if (h.startsWith("[")) {
                val closeIdx = h.indexOf(']')
                if (closeIdx > 1) {
                    h = h.substring(1, closeIdx)
                }
            } else {
                val firstColon = h.indexOf(':')
                val lastColon = h.lastIndexOf(':')
                if (firstColon > 0 && firstColon == lastColon) {
                    val portPart = h.substring(lastColon + 1)
                    if (portPart.isNotEmpty() && portPart.all { it in '0'..'9' }) {
                        h = h.substring(0, lastColon)
                    }
                }
            }
            return h.trim().trimEnd('.').lowercase()
        }

        internal fun parseStrictLiteralIp(raw: String): InetAddress? {
            val s = normalizeHost(raw)
            if (s.isEmpty()) return null
            // Strict IPv4 literal (zero OS DNS lookup)
            if (s.indexOf(':') < 0) {
                val octets = s.split('.')
                if (octets.size != 4) return null
                val bytes = ByteArray(4)
                for (i in 0 until 4) {
                    val part = octets[i]
                    if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return null
                    val v = part.toIntOrNull() ?: return null
                    if (v !in 0..255) return null
                    bytes[i] = v.toByte()
                }
                return runCatching { InetAddress.getByAddress(bytes) }.getOrNull()
            }
            // Strict IPv6 literal (must contain at least 2 colons and only hex/colon/dot, never host:port)
            val withoutZone = s.substringBefore('%')
            if (withoutZone.count { it == ':' } < 2) return null
            if (!withoutZone.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }) {
                return null
            }
            // Java's InetAddress.getByName("::ffff:127.0.0.1") returns an Inet4Address; keep it so IPv4-mapped IPv6 cannot bypass CIDR/private rules.
            return runCatching { InetAddress.getByName(withoutZone) }.getOrNull()
        }

        fun fromAppSettings(app: AppSettings): LocalSocksRoutingPolicy {
            val directExact = linkedSetOf<String>()
            val directSuffixes = mutableListOf<String>()
            val directKeywords = mutableListOf<String>()
            val directRegexes = mutableListOf<Regex>()
            val directCidrs = mutableListOf<CidrRule>()

            if (app.bypassIranEnabled) {
                directSuffixes += "ir"
                directSuffixes += PnifoxRulesetsCatalog.iranPopularNonIrDomains
            }
            PnifoxRulesetsCatalog.parseCustomRules(app.customDirectRules).forEach { e ->
                when (e.kind) {
                    ParsedRuleKind.DOMAIN_EXACT -> directExact += e.value
                    ParsedRuleKind.DOMAIN_SUFFIX -> directSuffixes += e.value
                    ParsedRuleKind.DOMAIN_KEYWORD -> directKeywords += e.value
                    ParsedRuleKind.DOMAIN_REGEX -> runCatching { Regex(e.value, RegexOption.IGNORE_CASE) }.getOrNull()?.let { directRegexes += it }
                    ParsedRuleKind.IP_OR_CIDR -> CidrRule.parse(e.value)?.let { directCidrs += it }
                }
            }

            val blockExact = linkedSetOf<String>()
            val blockSuffixes = mutableListOf<String>()
            val blockKeywords = mutableListOf<String>()
            val blockRegexes = mutableListOf<Regex>()
            val blockCidrs = mutableListOf<CidrRule>()

            if (app.blockAdsEnabled) {
                blockSuffixes += PnifoxRulesetsCatalog.adBlockDomains
                blockKeywords += PnifoxRulesetsCatalog.adBlockKeywords
            }
            PnifoxRulesetsCatalog.parseCustomRules(app.customBlockRules).forEach { e ->
                when (e.kind) {
                    ParsedRuleKind.DOMAIN_EXACT -> blockExact += e.value
                    ParsedRuleKind.DOMAIN_SUFFIX -> blockSuffixes += e.value
                    ParsedRuleKind.DOMAIN_KEYWORD -> blockKeywords += e.value
                    ParsedRuleKind.DOMAIN_REGEX -> runCatching { Regex(e.value, RegexOption.IGNORE_CASE) }.getOrNull()?.let { blockRegexes += it }
                    ParsedRuleKind.IP_OR_CIDR -> CidrRule.parse(e.value)?.let { blockCidrs += it }
                }
            }

            return LocalSocksRoutingPolicy(
                bypassIran = app.bypassIranEnabled,
                bypassPrivateLan = app.bypassPrivateLanEnabled,
                blockAds = app.blockAdsEnabled,
                directExact = directExact,
                directSuffixes = directSuffixes.distinct(),
                directKeywords = directKeywords.distinct(),
                directRegexes = directRegexes,
                directCidrs = directCidrs,
                blockExact = blockExact,
                blockSuffixes = blockSuffixes.distinct(),
                blockKeywords = blockKeywords.distinct(),
                blockRegexes = blockRegexes,
                blockCidrs = blockCidrs,
            )
        }
    }
}
