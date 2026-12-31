package ir.pnifox.core.model

data class GlobalDnsPreset(
    val id: String,
    val labelEn: String,
    val labelFa: String,
    val endpoint: String,
    val fallbackIp: String,
    val isDomestic: Boolean = false,
)

object GlobalDnsCatalog {
    val foreignPresets: List<GlobalDnsPreset> = listOf(
        GlobalDnsPreset("cf_ip", "Cloudflare (1.1.1.1)", "کلادفلر (1.1.1.1)", "1.1.1.1", "1.1.1.1"),
        GlobalDnsPreset("cf_doh", "Cloudflare DoH", "کلادفلر DoH", "https://1.1.1.1/dns-query", "1.1.1.1"),
        GlobalDnsPreset("adguard_ip", "AdGuard AdBlock (IP)", "ادگارد ضدمزاحم (IP)", "94.140.14.14", "94.140.14.14"),
        GlobalDnsPreset("adguard_doh", "AdGuard DoH", "ادگارد DoH", "https://dns.adguard-dns.com/dns-query", "94.140.14.14"),
        GlobalDnsPreset("google_ip", "Google (8.8.8.8)", "گوگل (8.8.8.8)", "8.8.8.8", "8.8.8.8"),
        GlobalDnsPreset("google_doh", "Google DoH", "گوگل DoH", "https://dns.google/dns-query", "8.8.8.8"),
        GlobalDnsPreset("quad9_ip", "Quad9 (9.9.9.9)", "کواد۹ (9.9.9.9)", "9.9.9.9", "9.9.9.9"),
        GlobalDnsPreset("quad9_doh", "Quad9 DoH", "کواد۹ DoH", "https://dns.quad9.net/dns-query", "9.9.9.9"),
    )

    val domesticPresets: List<GlobalDnsPreset> = listOf(
        GlobalDnsPreset("shecan", "Shecan (178.22.122.100)", "شکن (178.22.122.100)", "178.22.122.100", "178.22.122.100", isDomestic = true),
        GlobalDnsPreset("radar", "Radar Game (10.202.10.10)", "رادار گیم (10.202.10.10)", "10.202.10.10", "10.202.10.10", isDomestic = true),
        GlobalDnsPreset("dns403", "403.online (10.202.10.202)", "۴۰۳ آنلاین (10.202.10.202)", "10.202.10.202", "10.202.10.202", isDomestic = true),
        GlobalDnsPreset("electro", "Electro (78.157.42.100)", "الکترو (78.157.42.100)", "78.157.42.100", "78.157.42.100", isDomestic = true),
        GlobalDnsPreset("begzar", "Begzar (185.55.226.26)", "بگذر (185.55.226.26)", "185.55.226.26", "185.55.226.26", isDomestic = true),
    )

    /**
     * Engines shown in per-engine DNS settings. Direct DNS configuration is consumed by AETHER
     * (`--dns`), SERVER (Xray/sing-box `dns`), and FIREFOX_VPN (`config.json` `dns.servers`);
     * other engines inherit system/tunnel-level DNS (`VpnService` / `MapDNS` / internal tunnel DNS).
     */
    val configurableEngines: List<ActiveSectionEngine> = listOf(
        ActiveSectionEngine.AETHER,
        ActiveSectionEngine.PNIFOX_CORE,
        ActiveSectionEngine.OPENRUNG,
        ActiveSectionEngine.FIREFOX_VPN,
        ActiveSectionEngine.PROTON,
        ActiveSectionEngine.TUNNELBEAR,
        ActiveSectionEngine.SERVER,
        ActiveSectionEngine.MHR,
    )

    private val ipv4Regex = Regex("^(\\d{1,3}\\.){3}\\d{1,3}$")

    private fun isValidIpv4(raw: String): Boolean {
        if (!ipv4Regex.matches(raw)) return false
        return raw.split('.').all { (it.toIntOrNull() ?: 999) in 0..255 }
    }

    private fun isValidIpv6(raw: String): Boolean {
        val s = raw.trim().removeSurrounding("[", "]")
        if (s.length < 2 || !s.contains(':')) return false
        if (s.indexOf("::") != s.lastIndexOf("::")) return false
        return s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }

    /**
     * Converts a DoH/DoT/host:port or plain IP into a plain IPv4/IPv6 literal for cores/APIs
     * (like Android VpnService.addDnsServer or aether --dns) that only accept IP literals.
     */
    fun toPlainIp(raw: String, fallback: String = "1.1.1.1"): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return fallback
        if (isValidIpv4(trimmed)) return trimmed
        if (isValidIpv6(trimmed)) return trimmed.removeSurrounding("[", "]")
        (foreignPresets + domesticPresets).firstOrNull { it.endpoint.equals(trimmed, ignoreCase = true) }?.let {
            return it.fallbackIp
        }
        val hostPart = trimmed.substringAfter("://").substringBefore('/').substringBefore('?').trim()
        val bareHost = if (hostPart.startsWith('[') && hostPart.contains(']')) {
            hostPart.substringAfter('[').substringBefore(']')
        } else if (hostPart.count { it == ':' } == 1) {
            hostPart.substringBefore(':')
        } else {
            hostPart
        }.lowercase()
        if (isValidIpv4(bareHost)) return bareHost
        if (isValidIpv6(bareHost)) return bareHost
        return when (bareHost) {
            "dns.adguard-dns.com", "dns.adguard.com" -> "94.140.14.14"
            "unfiltered.adguard-dns.com" -> "94.140.14.140"
            "family.adguard-dns.com" -> "94.140.14.15"
            "dns.google" -> "8.8.8.8"
            "dns.quad9.net" -> "9.9.9.9"
            "cloudflare-dns.com", "one.one.one.one" -> "1.1.1.1"
            "free.shecan.ir" -> "178.22.122.100"
            else -> fallback
        }
    }
}