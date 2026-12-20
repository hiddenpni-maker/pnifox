package ir.pnifox.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AetherProtocol(val cliFlag: String, val label: String, val descriptionEn: String, val descriptionFa: String) {
    MASQUE("--masque", "MASQUE", "Fast HTTPS/QUIC or HTTP/2 WARP tunnel", "تونل HTTPS سریع روی HTTP/2 یا HTTP/3"),
    WIREGUARD("--wg", "WireGuard", "Classic UDP WireGuard WARP tunnel", "پروتکل کلاسیک UDP با رمزنگاری سبک"),
    WARP_IN_WARP("--gool-classic", "WARP-in-WARP", "Dual WireGuard nested hops", "دو لایه تونل تو در تو روی کلاینت"),
    MASQUE_IN_MASQUE("--mim", "MASQUE-in-MASQUE", "Dual MASQUE hops for new exit IP", "دو لایه MASQUE برای تغییر IP"),
    WIREGUARD_OVER_MASQUE("--gool", "WG over MASQUE", "WireGuard inner hop carried inside MASQUE", "عبور وایرگارد از داخل MASQUE"),
}

@Serializable
enum class AetherIdentityTarget(val cliValue: String, val label: String) {
    ALL("all", "All (MASQUE + WG + Gool)"),
    MASQUE("masque", "MASQUE only"),
    WIREGUARD("wg", "WireGuard only"),
    GOOL("gool", "WG over MASQUE (--gool)"),
    MIM("mim", "MASQUE-in-MASQUE (--mim)"),
}

@Serializable
enum class MasqueTransport(val cliFlag: String, val label: String) {
    HTTP2("--h2", "HTTP/2 (TCP)"),
    HTTP3("--h3", "HTTP/3 (QUIC)"),
}

@Serializable
enum class AetherScanMode(val cliValue: String, val label: String) {
    TURBO("turbo", "Turbo"),
    BALANCED("balanced", "Balanced"),
    THOROUGH("thorough", "Thorough"),
    STEALTH("stealth", "Stealth"),
    IRONCLAD("ironclad", "Ironclad"),
}

@Serializable
enum class AetherNoizeProfile(val cliValue: String, val label: String) {
    OFF("off", "Off"),
    LIGHT("light", "Light"),
    FIREWALL("firewall", "Firewall"),
    BALANCED("balanced", "Balanced"),
    GFW("gfw", "GFW"),
    AGGRESSIVE("aggressive", "Aggressive"),
}

@Serializable
enum class TlsFingerprint(val cliValue: String, val label: String) {
    CHROME("chrome", "Chrome"),
    FIREFOX("firefox", "Firefox"),
    SAFARI("safari", "Safari"),
    IOS("ios", "iOS"),
    ANDROID("android", "Android"),
    RANDOM("random", "Randomized"),
}

@Serializable
enum class IpVersionMode(val cliValue: String, val label: String) {
    V4("v4", "IPv4 (-4)"),
    V6("v6", "IPv6 (-6)"),
    BOTH("both", "Dual-Stack"),
}

@Serializable
enum class ExitDialMode(val cliValue: String, val label: String) {
    FREEDOM("freedom", "freedom"),
    DIRECT("direct", "direct"),
    SOCKS("socks", "socks"),
}

@Serializable
enum class PsiphonChainMode(
    val cliMode: String,
    val labelEn: String,
    val labelFa: String,
    val isStandalone: Boolean = false,
    val isReverse: Boolean = false,
) {
    WARP_TO_PSIPHON("auto", "WARP → Psiphon", "WARP → سایفون (خودکار)"),
    CDN_FRONTING("cdn", "WARP → Psiphon CDN", "WARP → فرانتینگ CDN"),
    STANDALONE("auto", "Psiphon Auto (Standalone)", "سایفون خودکار (مستقل)", isStandalone = true),
    STANDALONE_CDN("cdn", "Akamai / CDN Fronting", "فرانتینگ Akamai / CDN", isStandalone = true),
    STANDALONE_DIRECT("direct", "Psiphon Direct (Standalone)", "اتصال مستقیم سایفون (Direct)", isStandalone = true),
    PSIPHON_TO_WARP("cdn", "Psiphon CDN → WARP (Reverse)", "سایفون CDN ← WARP", isReverse = true),
}

object PsiphonCdnCatalog {
    val availableCdnSets: List<Pair<String, String>> = listOf(
        "psiphon-akamai" to "Akamai Edge",
        "cloudflare" to "Cloudflare",
        "fastly" to "Fastly",
        "cloudfront" to "CloudFront",
        "psiphon-bunny" to "BunnyCDN",
        "vercel" to "Vercel",
        "github" to "GitHub",
        "curated-fronting" to "Curated Fronting",
    )
}

@Serializable
data class AetherSettings(
    val protocol: AetherProtocol = AetherProtocol.MASQUE,
    val masqueTransport: MasqueTransport = MasqueTransport.HTTP3,
    val endpointIp: String = "",
    val endpointPort: Int = 443,
    val lastScannedEndpointIp: String = "",
    val lastScannedEndpointPort: Int = 443,
    val innerEndpointPeer: String = "",
    val sni: String = "",
    val ipVersion: IpVersionMode = IpVersionMode.V4,
    val scanMode: AetherScanMode = AetherScanMode.TURBO,
    val scanForEndpoint: Boolean = true,
    val noizeProfile: AetherNoizeProfile = AetherNoizeProfile.FIREWALL,
    val tlsFingerprint: TlsFingerprint = TlsFingerprint.CHROME,
    val fragmentEnabled: Boolean = false,
    val fragmentSizeBytes: String = "8-16",
    val fragmentDelayMs: String = "2-10",
    val echEnabled: Boolean = false,
    val smartEchBootstrap: Boolean = false,
    val echBase64Override: String = "",
    val echDns: String = "udp://1.1.1.1",
    val echDomain: String = "cloudflare-ech.com",
    val quicV2Enabled: Boolean = false,
    val exitDialMode: ExitDialMode = ExitDialMode.FREEDOM,
    val finalMaskRawJson: String = "",
    val psiphonEnabled: Boolean = true,
    val psiphonMode: PsiphonChainMode = PsiphonChainMode.WARP_TO_PSIPHON,
    val psiphonCdnFrontingIps: String = "",
    val psiphonCdnSniHostnames: String = "",
    val psiphonCdnSets: String = "",
    val lastWorkingCdnIps: String = "",
    val lastWorkingCdnSni: String = "",
    val lastWorkingCdnSet: String = "",
    val psiphonExitCountry: String = "AUTO",
    val psiphonUseBundledServersDat: Boolean = true,
    val torEnabled: Boolean = false,
    val torUseBridgesImmediately: Boolean = false,
    val customTorBridges: String = "",
    val warpApiPrimaryHost: String = "api.devices.cloudflare.com",
    val warpApiFallbackHost: String = "api.cloudflareclient.com",
    val warpApiCustomAddress: String = "",
    val warpApiSni: String = "",
    val warpApiUseFragment: Boolean = false,
    val warpApiUseEch: Boolean = false,
    val masqueAccountRegistered: Boolean = false,
    val wgAccountRegistered: Boolean = false,
    val goolAccountRegistered: Boolean = false,
    val h3HandshakeVia: String = "",
    val goolNat64Country: String = "",
    val localSocksPort: Int = 10820,
    val innerAetherBindPort: Int = 10822,
)

@Serializable
enum class GamingMode(
    val titleEn: String,
    val titleFa: String,
    val subtitleEn: String,
    val subtitleFa: String,
) {
    DNS_ANTI_SANCTION(
        titleEn = "Anti-Sanction Gaming DNS (0ms Extra Ping)",
        titleFa = "تغییر DNS گیمینگ ضدتحریم (بدون افت پینگ)",
        subtitleEn = "Uses Radar/Electro/403/Shecan/DoQ DNS to unlock Valorant, CoD, Fortnite & EA without proxying UDP packets.",
        subtitleFa = "رفع تحریم بازی‌های آنلاین (وارزون، ولورانت، EA، سوپرسل) بدون عبور ترافیک از پروکسی و بدون افزایش پینگ.",
    ),
    LOCAL_DPI_DESYNC(
        titleEn = "Local DPI Desync (Zero Server / Original Ping)",
        titleFa = "دورزدن محلی DPI (بدون سرور، پینگ اصلی)",
        subtitleEn = "Splits TLS ClientHello & uses clean DoH locally on device with zero remote hop — original ISP ping preserved.",
        subtitleFa = "خرد کردن بسته‌های فیلترینگ روی خود دستگاه بدون سرور واسط + DNS ضدتحریم (پینگ و سرعت مستقیم).",
    ),
    AETHER_UDP_QUIC(
        titleEn = "AETHER Gaming UDP (WARP WG / MASQUE H3 + QUIC v2)",
        titleFa = "تونل گیمینگ WARP (WireGuard / MASQUE QUIC v2)",
        subtitleEn = "Full UDP tunneling over scanned low-jitter Cloudflare endpoint with MTU tuning & Iran game-relay bypass.",
        subtitleFa = "عبور کامل ترافیک بازی روی UDP (مناسب زمانی که پورت بازی یا لابی کاملاً فیلتر است).",
    ),
    CUSTOM_SERVER(
        titleEn = "Low-Ping Gaming Server (WG / Hysteria2 / VLESS)",
        titleFa = "سرور گیمینگ اختصاصی (WireGuard / Hy2 / VLESS)",
        subtitleEn = "Connects your lowest-latency personal WireGuard, Hysteria2, TUIC v5, or VLESS Reality server.",
        subtitleFa = "اتصال به کم‌پینگ‌ترین سرور شخصی واردشده از بخش سرورها (مناسب WireGuard و Hysteria2).",
    ),
}

@Serializable
data class GamingSettings(
    val mode: GamingMode = GamingMode.DNS_ANTI_SANCTION,
    val selectedDnsIp: String = "10.202.10.10",
    val blockQuicUdp443: Boolean = false,
    val desyncChunkLen: Int = 6,
    val fakeSniHost: String = "www.cloudflare.com",
    val udpMtu: Int = 1280,
    val preferQuicV2H3: Boolean = true,
    val bypassIranGameTraffic: Boolean = true,
    val enableDnsSpyOptimizer: Boolean = true,
    val usePrivateDnsNoReg: Boolean = true,
)

data class GamingSetupStep(
    val stepNumber: Int,
    val titleEn: String,
    val titleFa: String,
    val bodyEn: String,
    val bodyFa: String,
)

object GamingGuideCatalog {
    val steps: List<GamingSetupStep> = listOf(
        GamingSetupStep(
            stepNumber = 1,
            titleEn = "1. Scan & Understand Your DNS",
            titleFa = "۱. اسکن و فهمیدن وضعیت DNS",
            bodyEn = "Run 'DNS Spy' or 'Auto Best DNS' first. Green ('Sanction Unlock ✓' such as Electro, Radar, Shecan, Begzar) unblocks sanctioned game logins. Amber ('Healthy Global DNS' like 1.1.1.1 / 8.8.8.8) gives raw ping only and does NOT bypass game sanctions.",
            bodyFa = "ابتدا روی «اسکن DNS Spy» یا «بهترین DNS خودکار» بزنید. سبز (بازگشایی تحریم ✓ مثل Electro، Radar، Shecan، Begzar) آی‌پی تحریمی لاگین و سرور بازی را باز می‌کند. زرد (DNS سالم جهانی مثل 1.1.1.1 و 8.8.8.8) فقط پینگ خام را نشان می‌دهد و تحریم را دور نمی‌زند (مثل خطای Battle.net روی 1.1.1.1).",
        ),
        GamingSetupStep(
            stepNumber = 2,
            titleEn = "2. Pick the Right Gaming Method",
            titleFa = "۲. انتخاب روش اتصال درست",
            bodyEn = "In 'Method': choose 'Anti-Sanction DNS' for zero-overhead sanction unlock, 'Local DPI Desync' if your ISP drops TLS connections, or 'AETHER Gaming UDP' (WARP) / 'Low-Ping Gaming Server' (WireGuard/Hysteria2) when UDP matchmaking or voice chat is filtered.",
            bodyFa = "در «روش اتصال گیم»: اگر فقط لاگین یا استور تحریم است «DNS ضدتحریم» را بگذارید (۰ میلی‌ثانیه اضافه پینگ). اگر اپراتور بسته‌های TLS را قطع می‌کند «دورزدن محلی DPI» را بزنید. اگر کل ترافیک UDP/مچ/ویس‌چت فیلتر است «تونل گیمینگ WARP» (یا سرور شخصی از تب سرورها) را انتخاب کنید.",
        ),
        GamingSetupStep(
            stepNumber = 3,
            titleEn = "3. Connect Above & Test Real Ping",
            titleFa = "۳. اتصال بالا و تست واقعی بازی‌ها",
            bodyEn = "Tap the red Connect button at the top until status turns green. Then tap 'Test Games & Regions' and 'Verify Active DNS' to measure real 1x RTT, jitter (±ms), and packet loss through your active route.",
            bodyFa = "دکمه قرمز اتصال در بالای صفحه را بزنید تا وضعیت سبز شود. سپس «تست بازی‌ها و سرورها» و «تست DNS فعلی» را بزنید تا پینگ واقعی ۱x، جیتر (±ms) و Packet Loss دقیقاً از داخل تونل یا DNS فعال سنجیده شود.",
        ),
        GamingSetupStep(
            stepNumber = 4,
            titleEn = "4. Custom IP Ping & Console Share",
            titleFa = "۴. تنظیم دلخواه، پینگ اختصاصی و کنسول",
            bodyEn = "Keep 'Bypass Iranian Game Servers' enabled for domestic games. You can probe any custom game server IP:port below, or expand the 'PS5 / Xbox' guide at the bottom to share VPN/DNS to consoles.",
            bodyFa = "تیک «عبور مستقیم سرورهای گیم داخلی» را برای بازی‌های داخلی روشن بگذارید. برای سرور خاص می‌توانید IP:پورت را در کادر پایین پینگ بگیرید، یا از کارت آموزش «PS5 و Xbox» پایین تنظیمات را روی کنسول اعمال کنید.",
        ),
    )
}
