package ir.pnifox.core.model

enum class NativeBinaryId(
    val fileName: String,
    val displayTitle: String,
    val requiredFor: String,
) {
    HEV_SOCKS5_TUNNEL(
        fileName = "libhev-socks5-tunnel.so",
        displayTitle = "tun2socks (libhev-socks5-tunnel.so)",
        requiredFor = "VPN Mode TUN → 127.0.0.1:10820 bridge",
    ),
    XRAY(
        fileName = "libxray.so",
        displayTitle = "Xray-core (pni-core.aar / libxray.so)",
        requiredFor = "VLESS / VMess / Trojan / Shadowsocks / Fragment / SNI Spoof",
    ),
    SING_BOX(
        fileName = "libpnisingbox.so",
        displayTitle = "Sing-box (libpnisingbox.so)",
        requiredFor = "Hysteria2 / TUIC / WireGuard custom servers",
    ),
    AETHER(
        fileName = "libaether.so",
        displayTitle = "AETHER Core (libaether.so)",
        requiredFor = "MASQUE / WARP / WG over MASQUE / ECH / WARP → Psiphon",
    ),
    PSIPHON(
        fileName = "libpsiphon.so",
        displayTitle = "Psiphon Core (libpsiphon.so)",
        requiredFor = "Psiphon chained & CDN-fronted exit",
    ),
    TOR(
        fileName = "libtor.so",
        displayTitle = "Tor Expert Bundle (libtor.so)",
        requiredFor = "Tor Onion routing",
    ),
    LYREBIRD(
        fileName = "liblyrebird.so",
        displayTitle = "Lyrebird obfs4 (liblyrebird.so)",
        requiredFor = "Tor obfs4 / Snowflake pluggable transports",
    ),
    DNSTT(
        fileName = "libdnstt.so",
        displayTitle = "DNSTT Client (libdnstt.so)",
        requiredFor = "DNS Tunneling (UDP / DoH / DoT → 127.0.0.1:10820)",
    ),
    MHR(
        fileName = "libmhrv_rs.so",
        displayTitle = "MasterHttpRelay (libmhrv_rs.so)",
        requiredFor = "Google Apps Script / SNI Front HTTP Relay → 127.0.0.1:10820",
    ),
    MHR_TUNNEL(
        fileName = "libmhrtunnel.so",
        displayTitle = "MHR-Tunnel (libmhrtunnel.so)",
        requiredFor = "Zero-CA Encrypted TCP Mux over Google Apps Script / Worker → 127.0.0.1:10820",
    ),
    FIREFOX_VPN(
        fileName = "libfirefoxvpn.so",
        displayTitle = "Firefox VPN Core (libfirefoxvpn.so)",
        requiredFor = "Mozilla IP Protection (50GB/mo free over Fastly HTTP/2 & HTTP/3)",
    ),
    PNIFOX_CORE(
        fileName = "libpnifoxcore.so",
        displayTitle = "PNIFOX Core v1.0.1 (libpnifoxcore.so)",
        requiredFor = "Proprietary Auto-Pilot Anti-DPI + Multi-Record TLS Split + Pre-Freeze Pool",
    ),
    OPENRUNG(
        fileName = "libopenrung.so",
        displayTitle = "OpenRung Bridge (libopenrung.so)",
        requiredFor = "Free Zero-Account VLESS Reality + WSS/CDN Relay Discovery",
    ),
    PROTON(
        fileName = "libprotonbridge.so",
        displayTitle = "Proton VPN Bridge (libprotonbridge.so)",
        requiredFor = "Proton VPN Free Account SRP Auth & WARP-UDP WireGuard Tunnel",
    ),
}

data class NativeBinaryStatus(
    val binary: NativeBinaryId,
    val isAvailable: Boolean,
    val resolvedPath: String,
    val sizeBytes: Long,
)

data class GuideTopic(
    val id: String,
    val carrierTag: String,
    val titleEn: String,
    val titleFa: String,
    val summaryEn: String,
    val summaryFa: String,
    val stepsEn: List<String>,
    val stepsFa: List<String>,
)

object IranPresetsCatalog {
    val dnsPresets: List<DnsResolverPreset> = listOf(
        DnsResolverPreset("cf_udp_1", "Cloudflare UDP 1", "کلودفلر UDP ۱", "1.1.1.1:53", DnsTunnelMode.UDP, "Best on Wi-Fi / ADSL", "مناسب وای‌فای و ADSL", "UDP"),
        DnsResolverPreset("cf_udp_2", "Cloudflare UDP 2", "کلودفلر UDP ۲", "1.0.0.1:53", DnsTunnelMode.UDP, "Cloudflare secondary", "پشتیبان کلودفلر", "UDP"),
        DnsResolverPreset("google_udp_1", "Google UDP 1", "گوگل UDP ۱", "8.8.8.8:53", DnsTunnelMode.UDP, "Stable on most carriers", "پایدار روی بیشتر خطوط", "UDP"),
        DnsResolverPreset("google_udp_2", "Google UDP 2", "گوگل UDP ۲", "8.8.4.4:53", DnsTunnelMode.UDP, "Google secondary", "پشتیبان گوگل", "UDP"),
        DnsResolverPreset("iran_ap_v4", "Iran Access Point IPv4", "دسترسی ایران IPv4", "178.22.122.100:53", DnsTunnelMode.SUPER_DNS, "Shecan • MCI / Irancell", "شکن / همراه اول و ایرانسل", "IR IPv4"),
        DnsResolverPreset("electro_v4", "Electro / 403 Bypass", "الکترو / ۴۰۳ ضدتحریم", "78.157.42.100:53", DnsTunnelMode.FAST_DNS, "Gaming & sanctions unlock", "رفع تحریم گیمینگ و ابزارها", "Anti-Sanction"),
        DnsResolverPreset("google_doh", "Google DoH", "گوگل DoH امن", "https://dns.google/dns-query", DnsTunnelMode.DOH, "HTTPS encrypted DNS", "ضد شنود DNS", "DoH"),
        DnsResolverPreset("cf_doh", "Cloudflare DoH", "کلودفلر DoH امن", "https://cloudflare-dns.com/dns-query", DnsTunnelMode.DOH, "Encrypted HTTPS port 443", "رمزنگاری HTTPS پورت ۴۴۳", "DoH"),
        DnsResolverPreset("cf_pdoq", "Cloudflare PDoQ", "کلودفلر PDoQ", "quic://dns.cloudflare.com", DnsTunnelMode.PDOQ, "QUIC low-latency DNS", "پاسخ سریع روی QUIC", "PDoQ"),
        DnsResolverPreset("adguard_doh", "AdGuard DoH (AdBlock)", "ادگارد DoH (تبلیغ‌گیر)", "https://dns.adguard-dns.com/dns-query", DnsTunnelMode.DOH, "HTTPS + built-in AdBlock", "HTTPS + مسدودساز تبلیغات", "DoH"),
        DnsResolverPreset("quad9_doh", "Quad9 DoH", "کواد۹ DoH امن", "https://dns.quad9.net/dns-query", DnsTunnelMode.DOH, "Malware-protected HTTPS DNS", "DNS امن ضدبدافزار HTTPS", "DoH"),
        DnsResolverPreset("shecan_doh", "Shecan DoH", "شکن DoH ضدتحریم", "https://free.shecan.ir/dns-query", DnsTunnelMode.DOH, "Encrypted Iranian anti-sanction DoH", "شکن رمزنگاری‌شده روی HTTPS", "DoH"),
        DnsResolverPreset("cf_dot", "Cloudflare DoT (:853)", "کلودفلر DoT امن", "tls://one.one.one.one:853", DnsTunnelMode.DOT, "TLS :853 encrypted DNS", "رمزنگاری TLS روی پورت ۸۵۳", "DoT"),
        DnsResolverPreset("google_dot", "Google DoT (:853)", "گوگل DoT امن", "tls://dns.google:853", DnsTunnelMode.DOT, "Google TLS :853 DNS", "گوگل TLS پورت ۸۵۳", "DoT"),
        DnsResolverPreset("adguard_dot", "AdGuard DoT (:853)", "ادگارد DoT امن", "tls://dns.adguard-dns.com:853", DnsTunnelMode.DOT, "AdBlock over TLS :853", "تبلیغ‌گیر روی TLS ۸۵۳", "DoT"),
        DnsResolverPreset("quad9_unfiltered", "Quad9 Unfiltered", "کواد۹ بدون فیلتر", "9.9.9.10:53", DnsTunnelMode.UDP, "Global fast UDP resolver (DNSTT & Gaming)", "DNS سریع جهانی بدون سانسور داخلی", "Global"),
        // Gaming & Anti-Sanction low-ping DNS presets
        DnsResolverPreset("radar_game", "Radar Game Anti-Sanction", "رادار گیم (ضدتحریم)", "10.202.10.10:53", DnsTunnelMode.UDP, "Lowest ping for sanctioned games (COD/Valorant/FIFA)", "کمترین پینگ برای بازی‌های تحریمی (کالاف/ولورانت/فیفا)", "Game"),
        DnsResolverPreset("begzar_game", "Begzar Anti-Sanction", "بگذر (ضدتحریم)", "185.55.226.26:53", DnsTunnelMode.UDP, "Stable anti-sanction routing without VPN tunnel", "عبور از تحریم بازی‌ها بدون افت سرعت", "Game"),
        DnsResolverPreset("dns_403", "403 Online DNS", "DNS ضدتحریم ۴۰۳", "10.202.10.202:53", DnsTunnelMode.UDP, "Developer & gaming anti-sanction resolver", "مناسب بازی آنلاین و رفع تحریم سرویس‌ها", "Game"),
        DnsResolverPreset("shecan_game", "Shecan Pro DNS", "شکن (ضدتحریم)", "178.22.122.100:53", DnsTunnelMode.UDP, "Classic Iranian anti-sanction resolver", "ضدتحریم پایدار بدون افزایش پینگ", "Game"),
        DnsResolverPreset("electro_game", "Electro Team DNS", "الکترو گیم", "78.157.42.100:53", DnsTunnelMode.UDP, "Fast anti-sanction DNS for PC & mobile games", "مناسب گیم و استیم/اپیک با پینگ پایین", "Game"),
    )

    private val ipv4Regex = Regex("""^((25[0-5]|2[0-4]\d|1?\d\d?)\.){3}(25[0-5]|2[0-4]\d|1?\d\d?)$""")

    fun isValidIpv4(value: String): Boolean = ipv4Regex.matches(value.trim())

    private val dnsSchemeRegex = Regex("^(?i)(?:https|http|quic|tls|udp|tcp)://")

    /** Extracts clean hostname or IPv4 without URL scheme (`quic://`, `https://`, etc.) or `:port`. */
    fun extractDnsHostOrIp(raw: String): String {
        val stripped = raw.trim()
            .replaceFirst(dnsSchemeRegex, "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .trim()
        if (stripped.startsWith("[")) {
            val end = stripped.indexOf(']')
            if (end > 0) return stripped.substring(1, end).trim()
        }
        return stripped.substringBefore(':').trim()
    }

    /** Returns a guaranteed valid IPv4 resolver host for Gaming DNS (`quic://` / malformed inputs fall back safely). */
    fun sanitizeGamingDnsIp(raw: String, fallback: String = "10.202.10.10"): String {
        val host = extractDnsHostOrIp(raw)
        return if (isValidIpv4(host)) host else fallback
    }

    /** Valid UDP IPv4 DNS presets safe for the Gaming DNS selector (excludes PDoQ/DoH URLs that break IPv4 binding). */
    val gameDnsPresets: List<DnsResolverPreset> by lazy {
        dnsPresets.filter {
            it.mode == DnsTunnelMode.UDP &&
                isValidIpv4(extractDnsHostOrIp(it.address)) &&
                (it.badge == "Game" || it.id in setOf("cf_udp_1", "google_udp_1", "quad9_unfiltered"))
        }
    }

    /** Matches a DNS preset by actual resolver address first (disambiguating shared IPs via [selectedPresetId]). */
    fun findMatchingDnsPreset(resolverAddress: String, selectedPresetId: String = ""): DnsResolverPreset? {
        val targetAddr = resolverAddress.trim().lowercase()
        val targetHost = extractDnsHostOrIp(resolverAddress).lowercase()
        if (targetHost.isBlank()) return null
        val preferred = selectedPresetId.takeIf { it.isNotBlank() }?.let { id ->
            dnsPresets.firstOrNull { it.id == id && extractDnsHostOrIp(it.address).lowercase() == targetHost }
        }
        return preferred
            ?: dnsPresets.firstOrNull { it.address.trim().lowercase() == targetAddr }
            ?: dnsPresets.firstOrNull { extractDnsHostOrIp(it.address).lowercase() == targetHost }
    }

    /** True when the active engine switches DNS only (no VPN SOCKS tunnel). */
    fun isDnsOnlyTunnel(
        section: ActiveSectionEngine,
        dnsSettings: DnsTunnelSettings,
        gamingSettings: GamingSettings,
    ): Boolean = (section == ActiveSectionEngine.DNS && dnsSettings.engineType == DnsEngineType.DNS_CHANGER) ||
        (section == ActiveSectionEngine.GAMING && gamingSettings.mode == GamingMode.DNS_ANTI_SANCTION)

    val carrierGuides: List<GuideTopic> = listOf(
        GuideTopic(
            id = "irancell",
            carrierTag = "Irancell 4G/5G / TD-LTE",
            titleEn = "Recommended Profile for Irancell",
            titleFa = "بهترین تنظیمات برای اینترنت ایرانسل",
            summaryEn = "Irancell handles MASQUE HTTP/2 + short TLS ClientHello Fragment well; lower latency comes from Pro Scanner Cloudflare IPs.",
            summaryFa = "روی ایرانسل معمولاً Fragment کوتاه یا Masque HTTP/2 بهترین پایداری را دارد.",
            stepsEn = listOf(
                "In AETHER Studio: generate WARP keys first, scan for a MASQUE endpoint, then use Fast WARP (MASQUE H2).",
                "Enable ClientHello Fragment (size 8-16 bytes, delay 2-10ms) if handshakes drop.",
                "Pick a Sub-120ms 0%-loss IP in the Pro Scanner and tap 'Apply to AETHER'.",
            ),
            stepsFa = listOf(
                "در تب AETHER ابتدا کلید WARP بسازید و اندپوینت را اسکن کنید.",
                "در صورت قطعی دست‌دهی، Fragment با سایز 8-16 بایت را فعال کنید.",
                "از اسکنر حرفه‌ای یک IP با پینگ زیر ۱۲۰ میلی‌ثانیه و Loss صفر انتخاب و اعمال کنید.",
            ),
        ),
        GuideTopic(
            id = "mci",
            carrierTag = "MCI (Hamrah-e Avval)",
            titleEn = "Recommended Profile for MCI",
            titleFa = "بهترین تنظیمات برای سیم‌کارت همراه اول",
            summaryEn = "MCI inspects plaintext SNI aggressively; chain WARP → Psiphon or try TLS Fragment.",
            summaryFa = "همراه اول حساسیت بالایی روی SNI دارد؛ زنجیره WARP → Psiphon یا Fragment توصیه می‌شود.",
            stepsEn = listOf(
                "Try WG over MASQUE (--gool) or WARP → Psiphon if direct WARP IPs are throttled.",
                "ECH is OFF by default due to network incompatibilities; only enable ECH manually if needed.",
                "Keep IPv4 enabled unless your SIM assigns a routable native IPv6 address.",
            ),
            stepsFa = listOf(
                "در صورت محدودیت، پیش‌تنظیم WARP → Psiphon یا WG over MASQUE را انتخاب کنید.",
                "گزینه ECH به‌صورت پیش‌فرض خاموش است (آزمایشی)؛ در صورت نیاز می‌توانید به‌صورت دستی تست کنید.",
                "نسخه IP را روی IPv4 بگذارید مگر اینکه شبکه IPv6 بومی بدهد.",
            ),
        ),
        GuideTopic(
            id = "adsl_wifi",
            carrierTag = "ADSL / VDSL / FTTH Wi-Fi",
            titleEn = "Fixed Broadband & Modem Tuning",
            titleFa = "تنظیمات ADSL، VDSL و فیبر نوری",
            summaryEn = "Fixed lines usually allow HTTP/3 QUIC MASQUE and custom VLESS Reality servers at full throughput.",
            summaryFa = "روی خطوط ثابت معمولاً HTTP/3 و سرورهای VLESS Reality سرعت کامل می‌دهند.",
            stepsEn = listOf(
                "Benchmark candidate CDN IPs with Download Throughput enabled in the Scanner tab.",
                "Use the DNS tab in SuperDNS or DoH mode if ISP DNS resolvers hijack domains.",
            ),
            stepsFa = listOf(
                "در تب اسکنر، تست سرعت دانلود را فعال کرده و پرسرعت‌ترین IP را انتخاب کنید.",
                "هنگام اختلال DNS مخابرات از تب DNS استفاده کنید.",
            ),
        ),
    )
}
