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
    val scanMode: AetherScanMode = AetherScanMode.BALANCED,
    val scanForEndpoint: Boolean = true,
    val noizeProfile: AetherNoizeProfile = AetherNoizeProfile.GFW,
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
        titleEn = "Anti-Sanction Gaming DNS (Sanction Unlock • Same ISP Ping)",
        titleFa = "تغییر DNS ضدتحریم گیم (رفع تحریم • حفظ پینگ اصلی)",
        subtitleEn = "Unlocks sanctioned logins, launchers & stores (EA, Warzone, Valorant, Steam, PSN/Xbox). Honest note: DNS does NOT lower in-match ping; it simply avoids VPN overhead.",
        subtitleFa = "رفع تحریم لاگین، لانچر و استور (EA، وارزون، ولورانت، استیم، PSN/Xbox). نکته صادقانه: DNS پینگ وسط مچ را کم نمی‌کند؛ فقط بدون سربار VPN پینگ اصلی نت خودتان را حفظ می‌کند.",
    ),
    LOCAL_DPI_DESYNC(
        titleEn = "Local DPI Desync (Bypass Launcher DPI • No Server)",
        titleFa = "دورزدن محلی DPI (باز کردن لانچر بدون سرور واسط)",
        subtitleEn = "Splits TLS packets locally on your device to bypass ISP DPI on game launchers/lobbies without adding a VPN hop. Does not unblock full UDP blocks.",
        subtitleFa = "بسته‌های TLS را روی خود دستگاه خرد می‌کند تا اگر اپراتور لانچر یا لابی را با DPI بسته، بدون افزایش پینگ باز شود (برای فیلتر کامل پورت UDP کافی نیست).",
    ),
    AETHER_UDP_QUIC(
        titleEn = "AETHER Gaming UDP (WARP Tunnel for Blocked Matches)",
        titleFa = "تونل گیمینگ WARP (وقتی خود مچ یا ویس‌چت فیلتر است)",
        subtitleEn = "Routes full game UDP traffic through Cloudflare WARP. Use when matchmaking, game ports, or voice chat are blocked by your ISP (adds a hop, so ping may rise slightly).",
        subtitleFa = "کل ترافیک UDP بازی را از تونل WARP رد می‌کند؛ مناسب وقتی که مچ‌میکینگ، سرور بازی یا ویس‌چت روی نت شما کاملاً فیلتر است (کمی پینگ اضافه می‌کند ولی اتصال را ممکن می‌سازد).",
    ),
    CUSTOM_SERVER(
        titleEn = "Personal Gaming Server (WireGuard / Hysteria2 / VLESS)",
        titleFa = "سرور گیمینگ اختصاصی (WireGuard / Hy2 / VLESS)",
        subtitleEn = "Connects your own low-latency server. A private server with a cleaner route than your ISP is the only option that can sometimes improve actual in-match ping.",
        subtitleFa = "اتصال به سرور شخصی از تب سرورها. تنها روشی که گاهی می‌تواند پینگ واقعی وسط مچ را بهتر کند، سرور اختصاصی با مسیر روتینگ بهتر از اپراتور شماست (نه تغییر DNS).",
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
            titleEn = "1. The Honest Truth About DNS & Ping",
            titleFa = "۱. حقیقت صادقانه درباره DNS و پینگ (گول تبلیغات را نخورید!)",
            bodyEn = "DNS will NOT lower your in-match ping! DNS only translates domain names to IPs. What IS it actually useful for in gaming? (1) Bypassing region/sanction blocks on logins, launchers, stores, and lobbies (e.g. EA App, Valorant/Riot, Call of Duty/Battle.net, Steam, Epic, PSN/Xbox) where Iranian IPs get blocked; (2) Downloading game updates at full speed without VPN throttling; (3) Sometimes picking a closer CDN for updates. Once you enter a live match, packets go directly over your ISP's route — DNS cannot change your ISP's physical latency.",
            bodyFa = "صادقانه بگوییم: تغییر DNS قرار نیست پینگ وسط مچ شما را از ۹۰ بیاورد روی ۴۰! کار DNS فقط تبدیل اسم دامنه به آی‌پی است. پس در گیم دقیقاً به چه دردی می‌خورد؟\n• دور زدن تحریم لاگین، لانچر، استور و لابی (مثلاً باز شدن EA App، ولورانت، کالاف/وارزون، استیم، اپیک، سوپرسل، PSN و Xbox که روی آی‌پی ایران خطای تحریم می‌دهند).\n• دانلود آپدیت بازی‌ها با سرعت کامل نت (برخلاف VPN که سرعت را نصف می‌کند).\n• گاهی انتخاب سرور دانلود (CDN) نزدیک‌تر.\nاما وقتی وارد خود مچ شدید، پکت‌های بازی مستقیم از مسیر اینترنت خودتان می‌روند و پینگ وسط مچ دست DNS نیست.",
        ),
        GamingSetupStep(
            stepNumber = 2,
            titleEn = "2. What Every Gaming Section Actually Does (Real Examples)",
            titleFa = "۲. هر بخش صفحه گیم دقیقاً برای چیست؟ (با مثال واقعی)",
            bodyEn = "• Anti-Sanction DNS (Electro / Radar / Shecan / 403 / Begzar): Use when a game launcher or login fails with a region-block error (e.g. Battle.net, EA, Valorant, Supercell). Keeps your exact ISP ping.\n• Local DPI Desync: Use when your ISP drops TLS handshakes to a launcher/lobby without blocking UDP.\n• AETHER WARP / Personal Server: Use when matchmaking, game UDP ports, or in-game voice chat are completely blocked.\n• DNS Spy & Hijack Guard: Checks whether your ISP is poisoning DNS (e.g. 10.10.34.x) and separates green anti-sanction DNSes from amber global DNSes (1.1.1.1 / 8.8.8.8 do NOT unlock sanctions!).\n• NAT Type (STUN): Shows if your line allows P2P lobbies & voice chat (GTA Online, FIFA, CoD) — Type 1/2 is good, Type 3/Strict causes party/voice drops.",
            bodyFa = "• DNS ضدتحریم (Electro / Radar / Shecan / 403 / Begzar): وقتی لانچر یا لاگین بازی خطای تحریم می‌دهد (مثلاً ارور EA App، گیر کردن لابی وارزون یا باز نشدن بازی‌های سوپرسل). پینگ شما همان پینگ اصلی اینترنتتان می‌ماند.\n• دورزدن محلی DPI: وقتی اپراتور ارتباط TLS لانچر را قطع می‌کند ولی خود سرور مچ باز است.\n• تونل WARP یا سرور اختصاصی: وقتی پورت UDP مچ یا ویس‌چت داخل بازی کلاً فیلتر است و با DNS تنها وارد بازی نمی‌شوید.\n• اسکن DNS Spy: چک می‌کند اپراتور پاسخ DNS را جعل نکرده باشد (مثل 10.10.34.x) و DNSهای سبز (ضدتحریم) را از زرد (جهانی مثل 1.1.1.1 که تحریم را باز نمی‌کند) جدا می‌کند.\n• تست NAT Type (STUN): مشخص می‌کند نت شما برای پارتی، ویس‌چت و لابی‌های P2P (مثل FIFA، GTA، CoD) سالم است یا نه (Type 1/2 عالی، Type 3/Strict مشکل‌دار).",
        ),
        GamingSetupStep(
            stepNumber = 3,
            titleEn = "3. Important: 'Test Games & Regions' Is NOT In-Match Ping!",
            titleFa = "۳. نکته مهم: «تست بازی‌ها» تست پینگ وسط مچ نیست!",
            bodyEn = "Don't mistake the 'Test Games & Regions' numbers for live in-match UDP ping! That tool checks whether the game's login/auth/lobby endpoints resolve cleanly without sanctions and measures TCP handshake RTT & jitter along your active route. A green result means login/lobby sanctions are likely bypassed — your real in-match ping is only determined by the actual match server inside the game.",
            bodyFa = "دچار اشتباه نشوید: عددهایی که در بخش «تست بازی‌ها و سرورها» می‌بینید، پینگ واقعی داخل مچ بازی نیست! این ابزار فقط بررسی می‌کند آیا سرورهای لاگین، احراز هویت و لابی آن بازی از مسیر فعلی شما بدون تحریم باز می‌شوند یا نه و تاخیر TCP/Jitter آن مسیر را می‌سنجد. سبز شدن یعنی تحریم لاگین و لابی به احتمال زیاد رد شده؛ اما پینگ واقعی وسط مچ را فقط خود بازی بعد از ورود به مچ مشخص می‌کند.",
        ),
        GamingSetupStep(
            stepNumber = 4,
            titleEn = "4. Quick FAQ (Avoid Common Mistakes)",
            titleFa = "۴. سوالات پرتکرار (برای اینکه دچار اشتباه نشوید)",
            bodyEn = "Q: Why didn't changing DNS drop my Warzone/Valorant ping from 90ms to 40ms?\nA: Because DNS never changes your ISP's physical routing to Europe/Middle East servers. Only better ISP routing or a dedicated gaming VPN server with a shorter route can sometimes lower match ping.\n\nQ: Why did 1.1.1.1 show lower ping than Electro/Radar, yet my game still gave a sanction error?\nA: 1.1.1.1 and 8.8.8.8 are standard global DNSes — they do NOT bypass Iran sanctions. Pick a green Anti-Sanction DNS instead.\n\nQ: I set an Anti-Sanction DNS, why is Telegram/YouTube still blocked?\nA: DNS mode only bypasses sanctions, not national DPI filtering. For Telegram/YouTube use the Unblock, OpenRung, or MHR tabs.\n\nQ: What if the game opens with DNS, but matchmaking or voice chat fails?\nA: Your ISP is filtering UDP game ports — switch Method to 'AETHER Gaming UDP (WARP)' or a personal WireGuard/Hysteria2 server.",
            bodyFa = "• سوال: چرا با تغییر DNS پینگ من در کالاف یا ولورانت کم نشد؟\nپاسخ: چون DNS مسیر فیزیکی اینترنت شما تا سرور اروپا/خاورمیانه را عوض نمی‌کند! تنها چیزی که گاهی پینگ مچ را بهتر می‌کند، مسیر بهتر اپراتور یا سرور شخصی گیمینگ با روتینگ تمیزتر است.\n\n• سوال: چرا 1.1.1.1 پینگ کمتری از الکترو/رادار نشان داد ولی بازی باز هم خطای تحریم داد؟\nپاسخ: 1.1.1.1 و 8.8.8.8 فقط DNS سریع جهانی هستند و تحریم را دور نمی‌زنند. برای رفع تحریم حتماً یکی از DNSهای سبز (الکترو، رادار، شکن، ۴۰۳، بگذر) را بزنید.\n\n• سوال: چرا با DNS ضدتحریم، تلگرام و یوتیوب باز نمی‌شود؟\nپاسخ: چون حالت DNS فقط برای رفع تحریم است، نه رفع فیلتر! برای تلگرام و یوتیوب از تب‌های رفع فیلتر، OpenRung یا MHR استفاده کنید.\n\n• سوال: بازی با DNS باز می‌شود ولی مچ پیدا نمی‌کند یا ویس‌چت قطع است؛ چیکار کنم؟\nپاسخ: یعنی پورت UDP بازی روی نت شما محدود شده؛ روش اتصال را روی «تونل گیمینگ WARP» یا «سرور شخصی (WireGuard / Hysteria2)» بگذارید.",
        ),
    )
}
