package ir.pnifox.core.model

import kotlinx.serialization.Serializable

@Serializable
data class ProxyProfile(
    val id: String,
    val groupId: String = "manual",
    val name: String,
    val protocol: ProxyProtocol,
    val address: String,
    val port: Int,
    val secret: String = "",
    val sni: String = "",
    val transport: String = "tcp",
    val pathOrServiceName: String = "",
    val tlsFingerprint: String = "chrome",
    val realityPublicKey: String = "",
    val realityShortId: String = "",
    val fragmentEnabled: Boolean = false,
    val spoofLocalhost40443: Boolean = false,
    val spoofFakeSni: String = "",
    val rawUri: String = "",
    val lastPingMs: Int? = null,
    val isPinned: Boolean = false,
    val updatedAtEpochMs: Long = 0L,
)

@Serializable
data class SubscriptionGroup(
    val id: String,
    val name: String,
    val url: String,
    val autoUpdateHours: Int = 12,
    val lastUpdatedEpochMs: Long = 0L,
    val profileCount: Int = 0,
)

@Serializable
enum class DnsTunnelMode(val label: String, val subtitleEn: String, val subtitleFa: String) {
    UDP("UDP", "Direct Port 53 UDP query", "پورت ۵۳ مستقیم"),
    SUPER_DNS("SuperDNS", "High-frequency parallel resolver", "پرس‌وجوی موازی سریع"),
    FAST_DNS("FastDNS", "Lightweight low-latency framing", "بسته سبک و کم‌پینگ"),
    PDOQ("PDoQ", "DNS over QUIC / TLS resilience", "DNS روی QUIC مقاوم"),
    DOH("DoH", "Encrypted DNS over HTTPS", "DNS امن HTTPS"),
    DOT("DoT", "Encrypted DNS over TLS :853", "DNS روی TLS"),
}

@Serializable
enum class DnsInnerProtocol(val label: String) {
    SOCKS5("SOCKS5"),
    SSH("SSH"),
    VLESS("VLESS"),
}

@Serializable
enum class DnsEngineType(
    val labelEn: String,
    val labelFa: String,
    val subtitleEn: String,
    val subtitleFa: String,
) {
    AUTO_TUNNEL(
        labelEn = "DNS Censorship Bypass (1-Tap Auto)",
        labelFa = "عبور از فیلترینگ با DNS (اتصال خودکار بدون سرور)",
        subtitleEn = "Bypasses filtering automatically using built-in tunnel + selected DNS (no VPS needed)",
        subtitleFa = "رفع فیلتر کامل با هسته داخلی و DNS انتخابی بدون نیاز به سرور یا کلید دستی",
    ),
    CUSTOM_DNSTT(
        labelEn = "DNS Tunnel Bypass (DNSTT — Low Speed, Anti-Blackout)",
        labelFa = "تونل ضدقطعی DNS (DNSTT — عبور از فیلترینگ شدید با سرعت پایین)",
        subtitleEn = "Tunnels traffic through UDP Port 53 / DoH / DoT to bypass severe filtering (low speed)",
        subtitleFa = "عبور از فیلترینگ شدید از طریق پورت ۵۳ / DoH / DoT با سرعت پایین (نیازمند Nameserver و کلید سرور)",
    ),
    DNS_CHANGER(
        labelEn = "Anti-Sanction DNS Only (Gaming)",
        labelFa = "فقط تغییر DNS ضدتحریم (مناسب گیم، بدون رفع فیلتر)",
        subtitleEn = "Changes DNS only for sanctioned games/apps with zero proxy slowdown",
        subtitleFa = "فقط DNS را برای رفع تحریم بازی‌ها تغییر می‌دهد (بدون عبور از فیلترینگ وب)",
    ),
}

@Serializable
data class DnsResolverPreset(
    val id: String,
    val titleEn: String,
    val titleFa: String,
    val address: String,
    val mode: DnsTunnelMode,
    val ispHintEn: String,
    val ispHintFa: String,
    val badge: String,
)

@Serializable
data class TelegramProxyEntry(
    val id: String,
    val label: String = "",
    val server: String,
    val port: Int,
    val secret: String,
    val isFakeTls: Boolean = false,
    val domainSni: String = "",
    val lastPingMs: Int? = null,
    val isReachable: Boolean? = null,
    val diagnosisEn: String = "",
    val diagnosisFa: String = "",
)

@Serializable
data class DnsTunnelSettings(
    val engineType: DnsEngineType = DnsEngineType.AUTO_TUNNEL,
    val mode: DnsTunnelMode = DnsTunnelMode.UDP,
    val selectedPresetId: String = "cf_udp_1",
    val resolverAddress: String = "1.1.1.1:53",
    val secondaryResolverAddress: String = "",
    val tunnelFrequency: Int = 1,
    val timeoutMs: Int = 4000,
    val nameserver: String = "",
    val publicKeyHex: String = "",
    val innerProtocol: DnsInnerProtocol = DnsInnerProtocol.SOCKS5,
    val sshUsername: String = "",
    val sshPassword: String = "",
    val vlessUri: String = "",
    val probeDomain: String = "google.com",
    val telegramProxies: List<TelegramProxyEntry> = emptyList(),
)

@Serializable
enum class ScanProvider(val labelEn: String, val labelFa: String, val defaultSni: String) {
    CLOUDFLARE("Cloudflare", "کلودفلر", "speed.cloudflare.com"),
    AKAMAI("Akamai", "آکامای", "www.akamai.com"),
    FASTLY("Fastly", "فستلی", "www.fastly.com"),
    GCORE("GCore", "جی‌کور", "gcore.com"),
    WARP("WARP Endpoints", "اندپوینت WARP", "consumer-masque.cloudflareclient.com"),
    CLOUDFLARE_IPV6("IPv6 (Cloudflare / WARP)", "اسکن IPv6 (کلودفلر / WARP)", "consumer-masque.cloudflareclient.com"),
    SPOOF_SCANNER("Spoof Scanner", "اسکنر Spoof", "speed.cloudflare.com"),
    CUSTOM("Custom CIDRs", "رنج دلخواه", "speed.cloudflare.com"),
}

@Serializable
enum class ScanSpeedTier(val badge: String, val labelEn: String) {
    S_PLUS("S+", "Ultra Fast"),
    A("A", "Fast"),
    B("B", "Balanced"),
    C("C", "Fallback"),
}

@Serializable
enum class ScanStyle(
    val labelEn: String,
    val labelFa: String,
    val concurrency: Int,
    val quickTimeoutMs: Int,
    val deepAttempts: Int,
    val ports: List<Int>,
) {
    TURBO_FAST("Turbo Fast (64x)", "فوق‌سریع (۶۴ رشته)", concurrency = 64, quickTimeoutMs = 1100, deepAttempts = 2, ports = listOf(443)),
    BALANCED_TLS("Balanced TLS + Ping", "متعادل (TLS + پینگ)", concurrency = 40, quickTimeoutMs = 1500, deepAttempts = 3, ports = listOf(443)),
    DEEP_MULTIPORT("Deep Multi-Port (443/8443/2096)", "عمیق چندپورتی (۴۴۳/۸۴۴۳/۲۰۹۶)", concurrency = 48, quickTimeoutMs = 1400, deepAttempts = 2, ports = listOf(443, 8443, 2053, 2096)),
}

enum class ScanCategoryFilter(val labelEn: String, val labelFa: String) {
    ALL("All Ranked", "همه"),
    ULTRA_FAST("Ultra Fast (<130ms)", "پرسرعت (<130ms)"),
    ZERO_LOSS("0% Loss", "بدون قطعی (0%)"),
    HIGH_THROUGHPUT("Best Download Speed", "بالاترین سرعت دانلود"),
    TLS_OK("TLS & SNI Verified", "تاییدشده TLS"),
}

enum class ScanSortBy(val labelEn: String, val labelFa: String) {
    SCORE("Overall Score", "امتیاز کلی"),
    LATENCY("Lowest Ping (ms)", "کمترین پینگ"),
    SPEED("Download Speed (KB/s)", "سرعت دانلود"),
    JITTER("Lowest Jitter (ms)", "کمترین نوسان"),
    LOSS("Lowest Loss (%)", "کمترین Packet Loss"),
}

@Serializable
data class ScanResultItem(
    val id: String,
    val ip: String,
    val provider: ScanProvider,
    val port: Int,
    val latencyMs: Int,
    val minLatencyMs: Int = latencyMs,
    val jitterMs: Int = 0,
    val packetLossPct: Int = 0,
    val tlsHandshakeMs: Int? = null,
    val downloadSpeedKbps: Int = 0,
    val colo: String = "",
    val stabilityScore: Int = 0,
    val tier: ScanSpeedTier = ScanSpeedTier.B,
    val scannedAtEpochMs: Long = 0L,
)

enum class TrafficTimeframe(val labelEn: String, val labelFa: String) {
    SESSION("Session", "نشست فعلی"),
    DAILY("Today", "امروز"),
    WEEKLY("7 Days", "هفتگی"),
    MONTHLY("30 Days", "ماهانه"),
}

data class TrafficChartPoint(
    val label: String,
    val rxBytes: Long,
    val txBytes: Long,
)

data class TrafficSummary(
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val todayRxBytes: Long = 0L,
    val todayTxBytes: Long = 0L,
    val weekRxBytes: Long = 0L,
    val weekTxBytes: Long = 0L,
    val monthRxBytes: Long = 0L,
    val monthTxBytes: Long = 0L,
    val chartPoints: List<TrafficChartPoint> = emptyList(),
)

@Serializable
enum class ThemeModePref(val labelEn: String, val labelFa: String) {
    SYSTEM("System", "سیستم"),
    LIGHT("Light", "روشن"),
    DARK("Dark", "تیره"),
}

@Serializable
enum class AccentColorPref(val colorHex: Long, val labelEn: String, val labelFa: String) {
    SPATIAL_BLUE(0xFF278CFF, "Spatial Blue", "آبی فضایی"),
    TEAL(0xFF32D5EE, "Electric Cyan", "فیروزه‌ای نئون"),
    EMERALD(0xFF35C98A, "Emerald", "سبز زمردی"),
    COBALT(0xFF3B82F6, "Cobalt", "آبی کبالت"),
    VIOLET(0xFF8B5CF6, "Violet", "بنفش"),
    CRIMSON_MAKIMA(0xFFF06B76, "Coral Red", "سرخابی"),
    FOX_ORANGE(0xFFF4B65B, "Amber Gold", "کهربایی"),
}

@Serializable
enum class ThemePresetPref(
    val labelEn: String,
    val labelFa: String,
    val preferLight: Boolean,
    val bgHex: Long,
    val cardHex: Long,
    val drawerHex: Long,
    val borderHex: Long,
    val iconHex: Long,
    val defaultAccent: AccentColorPref,
) {
    MIDNIGHT_OCEAN(
        labelEn = "Midnight Ocean",
        labelFa = "آبی شب",
        preferLight = false,
        bgHex = 0xFF101319,
        cardHex = 0xFF1A212E,
        drawerHex = 0xFF131821,
        borderHex = 0xFF2C3545,
        iconHex = 0xFF32D5EE,
        defaultAccent = AccentColorPref.SPATIAL_BLUE,
    ),
    FOX_AMBER(
        labelEn = "Fox Amber",
        labelFa = "کهربایی روباه",
        preferLight = false,
        bgHex = 0xFF16110D,
        cardHex = 0xFF241B14,
        drawerHex = 0xFF1C140E,
        borderHex = 0xFF473323,
        iconHex = 0xFFF59E0B,
        defaultAccent = AccentColorPref.FOX_ORANGE,
    ),
    AMOLED_OBSIDIAN(
        labelEn = "AMOLED Black",
        labelFa = "مشکی OLED",
        preferLight = false,
        bgHex = 0xFF000000,
        cardHex = 0xFF101318,
        drawerHex = 0xFF080A0D,
        borderHex = 0xFF232833,
        iconHex = 0xFF38BDF8,
        defaultAccent = AccentColorPref.TEAL,
    ),
    EMERALD_MATRIX(
        labelEn = "Emerald Forest",
        labelFa = "سبز زمردی",
        preferLight = false,
        bgHex = 0xFF091410,
        cardHex = 0xFF11241D,
        drawerHex = 0xFF0C1A15,
        borderHex = 0xFF1F4235,
        iconHex = 0xFF34D399,
        defaultAccent = AccentColorPref.EMERALD,
    ),
    CYBER_VIOLET(
        labelEn = "Cyber Violet",
        labelFa = "بنفش سایبری",
        preferLight = false,
        bgHex = 0xFF120E1D,
        cardHex = 0xFF1E1733,
        drawerHex = 0xFF161026,
        borderHex = 0xFF382A5C,
        iconHex = 0xFFC084FC,
        defaultAccent = AccentColorPref.VIOLET,
    ),
    CRIMSON_NIGHT(
        labelEn = "Crimson Night",
        labelFa = "قرمز شب",
        preferLight = false,
        bgHex = 0xFF170D11,
        cardHex = 0xFF26151C,
        drawerHex = 0xFF1D1015,
        borderHex = 0xFF4A2533,
        iconHex = 0xFFFB7185,
        defaultAccent = AccentColorPref.CRIMSON_MAKIMA,
    ),
    SNOW_FROST(
        labelEn = "Snow Frost",
        labelFa = "سفید برفی",
        preferLight = true,
        bgHex = 0xFFF3F6FB,
        cardHex = 0xFFFFFFFF,
        drawerHex = 0xFFE9EFF8,
        borderHex = 0xFFD0DAE8,
        iconHex = 0xFF2563EB,
        defaultAccent = AccentColorPref.SPATIAL_BLUE,
    ),
    WARM_SAND(
        labelEn = "Warm Sand",
        labelFa = "شنی روشن",
        preferLight = true,
        bgHex = 0xFFF6F1E7,
        cardHex = 0xFFFFFDF9,
        drawerHex = 0xFFEDE4D5,
        borderHex = 0xFFD9CBB6,
        iconHex = 0xFFD97706,
        defaultAccent = AccentColorPref.FOX_ORANGE,
    ),
}

@Serializable
enum class BackgroundPatternPref(val labelEn: String, val labelFa: String) {
    SOLID("Solid", "ساده"),
    SOFT_GRADIENT("Aurora Glow", "گرادینت نوری"),
    SUBTLE_GRID("Tech Grid", "شبکه مدرن"),
    DOT_MATRIX("Dot Matrix", "نقطه‌ای"),
}

@Serializable
data class CustomThemePalette(
    val preset: ThemePresetPref = ThemePresetPref.MIDNIGHT_OCEAN,
    val pattern: BackgroundPatternPref = BackgroundPatternPref.SOFT_GRADIENT,
    val customBgHex: Long = 0L,
    val customCardHex: Long = 0L,
    val customDrawerHex: Long = 0L,
    val customIconHex: Long = 0L,
    val customBorderHex: Long = 0L,
) {
    val hasCustomOverrides: Boolean
        get() = customBgHex != 0L || customCardHex != 0L || customDrawerHex != 0L ||
            customIconHex != 0L || customBorderHex != 0L
}

object ThemeSwatchesCatalog {
    val backgroundSwatches = listOf(
        0xFF000000, 0xFF101319, 0xFF0B1220, 0xFF16110D, 0xFF091410,
        0xFF120E1D, 0xFF170D11, 0xFF18181B, 0xFFF3F6FB, 0xFFF6F1E7, 0xFFECFDF5,
    )
    val cardSwatches = listOf(
        0xFF101318, 0xFF1A212E, 0xFF162033, 0xFF241B14, 0xFF11241D,
        0xFF1E1733, 0xFF26151C, 0xFF27272A, 0xFFFFFFFF, 0xFFFFFDF9, 0xFFE2E8F0,
    )
    val drawerSwatches = listOf(
        0xFF080A0D, 0xFF131821, 0xFF0F172A, 0xFF1C140E, 0xFF0C1A15,
        0xFF161026, 0xFF1D1015, 0xFF1F1F23, 0xFFE9EFF8, 0xFFEDE4D5,
    )
    val iconSwatches = listOf(
        0xFF32D5EE, 0xFF278CFF, 0xFF34D399, 0xFFF59E0B, 0xFFC084FC,
        0xFFFB7185, 0xFFF4F6FA, 0xFF94A3B8, 0xFF0F172A, 0xFFEA580C,
    )
    val borderSwatches = listOf(
        0xFF232833, 0xFF2C3545, 0xFF3B82F6, 0xFF473323, 0xFF1F4235,
        0xFF382A5C, 0xFF4A2533, 0xFFF59E0B, 0xFF34D399, 0xFFD0DAE8,
    )
}

@Serializable
data class AppSettings(
    val language: AppLanguage = AppLanguage.ENGLISH,
    val activeSection: ActiveSectionEngine = ActiveSectionEngine.AETHER,
    val connectionMode: ConnectionMode = ConnectionMode.VPN,
    val transportMode: TransportMode = TransportMode.NORMAL,
    val exitNode: ExitNode = ExitNode.PSIPHON,
    val regionCode: String = "AUTO",
    val activePreset: OneTapPreset = OneTapPreset.WARP_TO_PSIPHON,
    val activeProfileId: String? = null,
    val themeMode: ThemeModePref = ThemeModePref.DARK,
    val accentColor: AccentColorPref = AccentColorPref.SPATIAL_BLUE,
    val themePalette: CustomThemePalette = CustomThemePalette(),
    val chainProxies: Boolean = false,
    val localDns: String = "1.1.1.1",
    val antiSanctionDns: String = "178.22.122.100",
    val perEngineDnsOverrides: Map<String, String> = emptyMap(),
    val fakeDnsEnabled: Boolean = true,
    val ipv6Enabled: Boolean = false,
    val allowLan: Boolean = false,
    val httpProxyPort: Int = 10821,
    val mtu: Int = 1280,
    val perAppProxyEnabled: Boolean = false,
    val perAppWhitelistMode: Boolean = false,
    val perAppPackages: Set<String> = emptySet(),
    val cleanIpsMultiline: String = "162.159.198.1\n162.159.192.1\n188.114.97.3",
    val bypassIranEnabled: Boolean = true,
    val bypassPrivateLanEnabled: Boolean = true,
    val blockAdsEnabled: Boolean = false,
    val customDirectRules: String = "",
    val customBlockRules: String = "",
    val pauseTelemetryOnScreenOff: Boolean = true,
    val telegramUrl: String = "https://t.me/otaqe_pni",
    val autoReconnectOnNetworkChange: Boolean = true,
    val hasSelectedLanguage: Boolean = false,
    val hasPromptedTelegramJoin: Boolean = false,
    val autoCheckUpdates: Boolean = true,
    val lastDismissedUpdateTag: String = "",
    val geoAssetsLastUpdatedLabel: String = "Chocolate4U Geo Assets ready",
    val firefoxIrancellBridgeEnabled: Boolean = false,
    val firefoxBridgeMode: String = "",
    val pnifoxCoreAutoPilot: Boolean = true,
    val pnifoxCoreTlsRecordSplit: Boolean = true,
    val pnifoxCorePrewarmTtlSec: Int = 9,
    val pnifoxCoreTurboDualExit: Boolean = false,
    val pnifoxCoreGlobalForeignIp: Boolean = false,
    val pnifoxCoreCleanExitEngine: String = "AUTO",
    val pnifoxCoreExitCountry: String = "AUTO",
    val openRungCountry: String = "AUTO",
    val openRungRelayId: String = "",
    val openRungTransportMode: String = "auto",
    val protonCountry: String = "NL",
    val protonServerName: String = "",
    val protonTransportMode: String = "stealth-openrung",
    val tunnelBearCountry: String = "AUTO",
    val tunnelBearServerId: String = "",
    val tunnelBearTransportMode: String = "openrung",
    val tunnelBearProtocolOverride: String = "auto",
    val chainBridgeSettings: ChainBridgeSettings = ChainBridgeSettings(),
) {
    fun effectiveDnsFor(section: ActiveSectionEngine): String {
        val override = perEngineDnsOverrides[section.name]?.trim().orEmpty()
        if (override.isNotEmpty()) return override
        return localDns.trim().ifBlank { "1.1.1.1" }
    }

    fun effectiveDnsIpFor(section: ActiveSectionEngine): String =
        GlobalDnsCatalog.toPlainIp(effectiveDnsFor(section), fallback = "1.1.1.1")

    fun effectiveFirefoxBridgeMode(): String = when (firefoxBridgeMode.trim().lowercase()) {
        "warp", "aether" -> "warp"
        "openrung" -> "openrung"
        "direct", "off", "none" -> "direct"
        else -> if (firefoxIrancellBridgeEnabled) "warp" else "direct"
    }

    fun effectiveProtonProtocol(): String = when (protonTransportMode.trim().lowercase()) {
        "warp-wg", "warp", "wg-openrung", "wg-direct", "wireguard", "direct" -> "wg"
        else -> "stealth"
    }

    fun effectiveProtonChain(): String = when (protonTransportMode.trim().lowercase()) {
        "warp-wg", "warp", "stealth-warp" -> "warp"
        "stealth", "wg-direct", "wireguard", "direct" -> "direct"
        else -> "openrung"
    }

    companion object {
        fun combineProtonTransportMode(protocol: String, chain: String): String {
            val proto = if (protocol.trim().lowercase() in setOf("wg", "wireguard")) "wg" else "stealth"
            val ch = when (chain.trim().lowercase()) {
                "warp" -> "warp"
                "direct" -> "direct"
                else -> "openrung"
            }
            return when {
                proto == "wg" && ch == "warp" -> "warp-wg"
                proto == "wg" && ch == "openrung" -> "wg-openrung"
                proto == "wg" && ch == "direct" -> "wg-direct"
                proto == "stealth" && ch == "warp" -> "stealth-warp"
                proto == "stealth" && ch == "direct" -> "stealth"
                else -> "stealth-openrung"
            }
        }

        fun normalizeProtonTransportMode(mode: String): String = when (mode.trim().lowercase()) {
            "warp-wg", "warp" -> "warp-wg"
            "wg-openrung" -> "wg-openrung"
            "wg-direct", "wireguard", "direct" -> "wg-direct"
            "stealth-warp" -> "stealth-warp"
            "stealth" -> "stealth"
            else -> "stealth-openrung"
        }
    }
}

@Serializable
data class ChainBridgeSettings(
    val warpManualMode: Boolean = false,
    val warpMasqueTransport: String = "auto",
    val warpEndpoint: String = "",
    val warpSni: String = "",
    val warpStunPreamble: Boolean = true,
    val warpAutopilot: Boolean = true,
    val warpTlsRecordSplit: Boolean = true,
    val warpFragment: Boolean = true,
    val warpFragMin: Int = 12,
    val warpFragMax: Int = 36,
    val warpFragDelayMs: Int = 8,
    val warpPsiphonFallback: Boolean = true,
    val warpMimEnabled: Boolean = false,
    val warpMimEndpoint: String = "",
    val warpSavedProfileId: String = "",
    val warpSavedProfileName: String = "",
    val openRungManualMode: Boolean = false,
    val openRungMode: String = "auto",
    val openRungCountry: String = "AUTO",
    val openRungRelayId: String = "",
    val openRungBrokerUrl: String = "",
)
