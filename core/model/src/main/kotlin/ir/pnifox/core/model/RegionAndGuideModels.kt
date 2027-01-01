package ir.pnifox.core.model

data class RegionOption(
    val code: String,
    val flag: String,
    val nameEn: String,
    val nameFa: String,
    val psiphonSupported: Boolean = true,
)

data class UsageGuideCard(
    val badgeEn: String,
    val badgeFa: String,
    val titleEn: String,
    val titleFa: String,
    val whenToUseEn: String,
    val whenToUseFa: String,
    val howToUseEn: String,
    val howToUseFa: String,
)

object PnifoxRegionsCatalog {
    val regions: List<RegionOption> = listOf(
        RegionOption("AUTO", "⚡", "Fastest (Any Country)", "خودکار (سریع‌ترین)"),
        RegionOption("DE", "🇩🇪", "Germany (DE)", "آلمان (DE)"),
        RegionOption("NL", "🇳🇱", "Netherlands (NL)", "هلند (NL)"),
        RegionOption("GB", "🇬🇧", "United Kingdom (GB)", "انگلستان (GB)"),
        RegionOption("US", "🇺🇸", "United States (US)", "آمریکا (US)"),
        RegionOption("FR", "🇫🇷", "France (FR)", "فرانسه (FR)"),
        RegionOption("AT", "🇦🇹", "Austria (AT)", "اتریش (AT)"),
        RegionOption("CH", "🇨🇭", "Switzerland (CH)", "سوئیس (CH)"),
        RegionOption("FI", "🇫🇮", "Finland (FI)", "فنلاند (FI)"),
        RegionOption("SE", "🇸🇪", "Sweden (SE)", "سوئد (SE)"),
        RegionOption("NO", "🇳🇴", "Norway (NO)", "نروژ (NO)"),
        RegionOption("DK", "🇩🇰", "Denmark (DK)", "دانمارک (DK)"),
        RegionOption("BE", "🇧🇪", "Belgium (BE)", "بلژیک (BE)"),
        RegionOption("CA", "🇨🇦", "Canada (CA)", "کانادا (CA)"),
        RegionOption("AU", "🇦🇺", "Australia (AU)", "استرالیا (AU)", psiphonSupported = false),
        RegionOption("JP", "🇯🇵", "Japan (JP)", "ژاپن (JP)"),
        RegionOption("SG", "🇸🇬", "Singapore (SG)", "سنگاپور (SG)"),
        RegionOption("IT", "🇮🇹", "Italy (IT)", "ایتالیا (IT)"),
        RegionOption("ES", "🇪🇸", "Spain (ES)", "اسپانیا (ES)"),
        RegionOption("PL", "🇵🇱", "Poland (PL)", "لهستان (PL)"),
        RegionOption("CZ", "🇨🇿", "Czechia (CZ)", "جمهوری چک (CZ)"),
        RegionOption("RO", "🇷🇴", "Romania (RO)", "رومانی (RO)"),
        RegionOption("BG", "🇧🇬", "Bulgaria (BG)", "بلغارستان (BG)", psiphonSupported = false),
        RegionOption("EE", "🇪🇪", "Estonia (EE)", "استونی (EE)", psiphonSupported = false),
        RegionOption("LT", "🇱🇹", "Lithuania (LT)", "لیتوانی (LT)", psiphonSupported = false),
        RegionOption("IE", "🇮🇪", "Ireland (IE)", "ایرلند (IE)", psiphonSupported = false),
        RegionOption("BR", "🇧🇷", "Brazil (BR)", "برزیل (BR)", psiphonSupported = false),
        RegionOption("IN", "🇮🇳", "India (IN)", "هند (IN)"),
        RegionOption("ID", "🇮🇩", "Indonesia (ID)", "اندونزی (ID)", psiphonSupported = false),
        RegionOption("RS", "🇷🇸", "Serbia (RS)", "صربستان (RS)", psiphonSupported = false),
        RegionOption("TR", "🇹🇷", "Turkey (TR)", "ترکیه (TR)", psiphonSupported = false),
        RegionOption("AE", "🇦🇪", "UAE (AE)", "امارات (AE)", psiphonSupported = false),
        RegionOption("HU", "🇭🇺", "Hungary (HU)", "مجارستان (HU)", psiphonSupported = false),
        RegionOption("SK", "🇸🇰", "Slovakia (SK)", "اسلواکی (SK)", psiphonSupported = false),
        RegionOption("LV", "🇱🇻", "Latvia (LV)", "لتونی (LV)", psiphonSupported = false),
        RegionOption("HR", "🇭🇷", "Croatia (HR)", "کرواسی (HR)", psiphonSupported = false),
        RegionOption("PT", "🇵🇹", "Portugal (PT)", "پرتغال (PT)", psiphonSupported = false),
        RegionOption("UA", "🇺🇦", "Ukraine (UA)", "اوکراین (UA)", psiphonSupported = false),
        RegionOption("MX", "🇲🇽", "Mexico (MX)", "مکزیک (MX)", psiphonSupported = false),
        RegionOption("KR", "🇰🇷", "South Korea (KR)", "کره جنوبی (KR)", psiphonSupported = false),
        RegionOption("HK", "🇭🇰", "Hong Kong (HK)", "هنگ‌کنگ (HK)", psiphonSupported = false),
        RegionOption("NZ", "🇳🇿", "New Zealand (NZ)", "نیوزیلند (NZ)", psiphonSupported = false),
    )

    fun sortedForPsiphon(): List<RegionOption> =
        regions.sortedByDescending { if (it.code == "AUTO") 2 else if (it.psiphonSupported) 1 else 0 }

    fun psiphonOnly(): List<RegionOption> =
        regions.filter { it.code == "AUTO" || it.psiphonSupported }

    fun findByCode(code: String): RegionOption =
        regions.firstOrNull { it.code.equals(code.trim(), ignoreCase = true) } ?: regions.first()

    fun displayLabel(code: String, isFa: Boolean): String {
        val norm = code.trim().uppercase().let { if (it == "UK") "GB" else it }
        val match = regions.firstOrNull { it.code.equals(norm, ignoreCase = true) }
        return when {
            match != null -> if (isFa) match.nameFa else match.nameEn
            norm == "AUTO" -> if (isFa) "خودکار (سریع‌ترین)" else "Auto (Fastest)"
            else -> norm
        }
    }
}

object PnifoxUsageGuideCatalog {
    val cards: List<UsageGuideCard> = listOf(
        UsageGuideCard(
            badgeEn = "START HERE",
            badgeFa = "شروع سریع در ۳ قدم",
            titleEn = "How to Connect in 3 Easy Steps",
            titleFa = "چطور خیلی ساده به برنامه وصل شویم؟",
            whenToUseEn = "First time using pnifox on Wi-Fi or mobile data (Irancell / MCI).",
            whenToUseFa = "مناسب شروع کار روی اینترنت موبایل (ایرانسل / همراه اول) و وای‌فای.",
            howToUseEn = "1) In Step 1 tap 'Generate WARP Keys (all)' once until all badges turn green.\n" +
                "2) Tap the red Connect button: on the first connect it scans & saves the best Cloudflare IP automatically.\n" +
                "3) Every future connect reuses that saved endpoint in seconds without re-scanning unless you tap Re-scan.",
            howToUseFa = "۱) در مرحله ۱ فقط یک بار روی «ساخت کلید WARP (all)» بزنید تا وضعیت‌ها سبز شوند.\n" +
                "۲) دکمه قرمز اتصال را بزنید: بار اول بهترین اندپوینت کلودفلر پیدا و ذخیره می‌شود.\n" +
                "۳) از دفعات بعدی بدون اسکن مجدد در چند ثانیه وصل می‌شوید (فقط اگر خط عوض شد یا سرعت افت کرد، دکمه «اسکن مجدد» را بزنید).",
        ),
        UsageGuideCard(
            badgeEn = "GAMING & LOW PING",
            badgeFa = "بهترین حالت برای گیم و پینگ پایین",
            titleEn = "Fast WARP (MASQUE HTTP/2) / WireGuard",
            titleFa = "حالت گیم، استریم و وب‌گردی پرسرعت",
            whenToUseEn = "Best for online gaming (Call of Duty, PUBG, Valorant), Telegram, Instagram, and lowest latency.",
            whenToUseFa = "عالی برای بازی آنلاین (پابجی، کال‌آف، فیفا)، تلگرام، یوتیوب و پایین‌ترین پینگ.",
            howToUseEn = "Choose 'Fast WARP (MASQUE H2)' and keep Exit Node on Default (no Psiphon/Tor chain). For even lower ping, open Scanner -> run Cloudflare Scan -> tap Apply on a green S+/A IP with 0% Loss.",
            howToUseFa = "حالت «WARP سریع (Masque HTTP/2)» را انتخاب کنید و Psiphon/Tor را خاموش بگذارید تا پینگ بالا نرود. برای پینگ بهتر، در تب «اسکنر» یک آی‌پی سبز S+ یا A با Loss 0% پیدا کنید و روی Apply بزنید.",
        ),
        UsageGuideCard(
            badgeEn = "ANTI-SANCTION",
            badgeFa = "بهترین حالت برای رفع تحریم",
            titleEn = "WARP → Psiphon (Anti-Sanction) + Region Flag",
            titleFa = "حالت رفع تحریم سرویس‌ها و سایت‌های خارجی",
            whenToUseEn = "Best for ChatGPT, Gemini, Google Play, banking/developer tools, and blocked services where standard WARP shows an IR-tagged IP.",
            whenToUseFa = "عالی برای ChatGPT، هوش مصنوعی، گوگل‌پلی، اسپاتیفای، ابزارهای برنامه‌نویسی و سایت‌هایی که آی‌پی ایران را تحریم کرده‌اند.",
            howToUseEn = "Select 'WARP → Psiphon (Anti-Sanction)' and pick a country flag (e.g. Germany 🇩🇪, Netherlands 🇳🇱, United States 🇺🇸) in the Region selector. WARP bypasses local filtering while Psiphon gives you a clean foreign IP.",
            howToUseFa = "گزینه «WARP → Psiphon (ضدتحریم)» را بزنید و از بخش «ریجن / کشور خروجی» پرچم کشور دلخواه (مثل آلمان 🇩🇪، هلند 🇳🇱 یا آمریکا 🇺🇸) را انتخاب کنید. با این روش علاوه بر عبور از فیلترینگ، آی‌پی شما کاملاً خارجی می‌شود.",
        ),
        UsageGuideCard(
            badgeEn = "DOUBLE HOP",
            badgeFa = "تغییر IP بدون سایفون",
            titleEn = "WG over MASQUE (--gool) & MASQUE-in-MASQUE (--mim)",
            titleFa = "حالت دولایه وارپ (--gool و --mim)",
            whenToUseEn = "Use when you want a non-Iran Cloudflare exit IP faster than Psiphon/Tor.",
            whenToUseFa = "مناسب زمانی که می‌خواهید بدون کندی سایفون/تور، با سرعت بالای کلودفلر آی‌پی غیر از ایران داشته باشید.",
            howToUseEn = "One WARP hop tunnels inside another Cloudflare WARP hop so the outer edge sees clean foreign egress.",
            howToUseFa = "یک تونل وارپ از داخل تونل دوم عبور می‌کند تا هم سرعت کلودفلر حفظ شود و هم موقعیت آی‌پی تغییر کند.",
        ),
        UsageGuideCard(
            badgeEn = "CUSTOM & EMERGENCY",
            badgeFa = "سرور دلخواه و تونل اضطراری",
            titleEn = "Servers (Xray / Sing-box) & DNS Tunnel (DNSTT)",
            titleFa = "تب سرورها (VLESS/VMess) و تب DNS (شرایط بحرانی)",
            whenToUseEn = "For personal VPN servers/subscriptions OR strict firewall emergencies.",
            whenToUseFa = "مناسب کانفیگ‌های شخصی یا شرایط محدودیت شدید اینترنت.",
            howToUseEn = "• Servers Tab: Import your own VLESS/Reality/VMess/Trojan/Hysteria2 subscription for fixed-IP stability and heavy downloads.\n• DNS Tab: Emergency fallback using DNSTT when HTTPS/UDP protocols fail.",
            howToUseFa = "• تب سرورها: اگر کانفیگ شخصی VLESS / Reality / VMess / Trojan یا لینک ساب دارید از این تب وصل شوید (پایدارترین گزینه برای دانلود سنگین).\n• تب تونل DNS (DNSTT): فقط در شرایط اختلال شدید شبکه که هیچ روشی وصل نمی‌شود برای چت و پیام‌رسان استفاده کنید.",
        ),
        UsageGuideCard(
            badgeEn = "TROUBLESHOOTING",
            badgeFa = "نکات مهم رفع خطا",
            titleEn = "When to Use Fragment or Re-scan",
            titleFa = "چه زمانی Fragment روشن باشد یا اسکن مجدد بزنیم؟",
            whenToUseEn = "Quick fixes if handshakes drop or speed decreases on mobile/Wi-Fi.",
            whenToUseFa = "راه‌حل سریع در صورت خطای دست‌دهی TLS یا افت سرعت.",
            howToUseEn = "• Keep 'Fragment ClientHello' OFF if Cloudflare shows 'TLS unexpected EOF'. Turn it ON only on networks that drop normal SNIs.\n• On Servers tab port 8080/80 WS links without TLS, leave SNI Spoof OFF.\n• Switch from Wi-Fi to Irancell/MCI? Tap 'Re-scan Endpoint'.",
            howToUseFa = "• اگر در لاگ خطای «TLS handshake failed unexpected EOF» دیدید، حتماً گزینه Fragment را خاموش بگذارید (در برخی اینترنت‌ها پکت تکه شده بسته می‌شود).\n• در تب سرورها روی لینک‌های بدون TLS (مثل پورت 8080/80) تیک SNI Spoof را خاموش بگذارید.\n• هنگام تعویض وای‌فای به اینترنت سیم‌کارت، یک بار «اسکن مجدد» را بزنید.",
        ),
        UsageGuideCard(
            badgeEn = "BLACKOUT RESCUE",
            badgeFa = "نجات در قطعی کامل و تلگرام",
            titleEn = "Port-53 Leak Scanner, slipnet://, ee Proxies & tg://socks",
            titleFa = "اسکن نشتی پورت ۵۳، لینک slipnet:// و نجات تلگرام",
            whenToUseEn = "Use during severe international shutdowns or when only domestic/ISP DNS or whitelisted Iranian relays stay reachable.",
            whenToUseFa = "مخصوص زمان قطعی شدید بین‌الملل یا وقتی فقط پورت ۵۳ برخی DNSهای داخلی یا سرورهای واسط وایت‌لیست باز مانده‌اند.",
            howToUseEn = "1. Open DNS tab -> tap 'Scan Port-53 Leak' to see if ISP resolvers (TCI, Shatel, Electro...) forward external NS queries.\n" +
                "2. If Port-53 leak is Open: paste a slipnet:// / dnstt:// link (or Nameserver + PubKey from your VPS/OpenTunnel), apply the green resolver, tap Connect, then tap 'Open tg://socks'.\n" +
                "3. If Port-53 is fully cut: paste tg://proxy?... links with an 'ee' FakeTLS secret hosted on a whitelisted Iranian relay and tap 'Add & Test FakeTLS'.\n" +
                "4. To help family devices on Hotspot: turn ON Allow LAN (0.0.0.0) in the DNS Rescue card and share the QR code.",
            howToUseFa = "۱. به تب «تونل DNS» بروید و «اسکن نشتی پورت ۵۳» را بزنید تا ببینید آیا DNSهای مخابرات، شاتل، رادار یا الکترو خروج DNS را به خارج رد می‌کنند یا نه.\n" +
                "۲. اگر نشتی پورت ۵۳ باز بود: لینک آماده slipnet:// یا dnstt:// (یا دامنه NS + کلید سرور شخصی / OpenTunnel) را وارد کرده، بهترین DNS سبز را اعمال و متصل شوید؛ سپس دکمه «ست مستقیم روی تلگرام (tg://socks)» را بزنید.\n" +
                "۳. اگر پورت ۵۳ هم کامل بسته بود: لینک‌های پروکسی تلگرام tg://proxy با سکرت ee (ترجیحاً روی IP سرور واسط داخل ایران وایت‌لیست) را وارد و تست FakeTLS بگیرید تا سالم‌ها جدا شوند.\n" +
                "۴. برای گوشی‌های خانواده روی هات‌اسپات: سوییچ Allow LAN (0.0.0.0) را روشن و QR تلگرام را اسکن کنید.",
        ),
        UsageGuideCard(
            badgeEn = "HOTSPOT SHARE",
            badgeFa = "اشتراک به لپ‌تاپ/iOS",
            titleEn = "Share Phone VPN to Laptop & iOS (Hotspot / LAN)",
            titleFa = "اشتراک‌گذاری VPN گوشی روی لپ‌تاپ و آیفون (هات‌اسپات)",
            whenToUseEn = "Let Windows, macOS, Linux, or iOS bypass sanctions through your phone's active tunnel without installing extra VPN apps on them.",
            whenToUseFa = "بدون نصب وی‌پی‌ان روی لپ‌تاپ یا آیفون، اینترنت بدون تحریم گوشی را از طریق هات‌اسپات به اشتراک بگذارید.",
            howToUseEn = "1. Open Settings in Pnifox and turn ON 'Allow LAN'.\n" +
                "2. Turn ON Mobile Hotspot and connect your laptop or iPhone/iPad to it.\n" +
                "3. Connect VPN in Pnifox and note your Phone IP shown in Settings -> Hotspot Sharing (usually 192.168.43.1).\n" +
                "4. On iOS: Wi-Fi -> (i) -> Configure Proxy -> Manual -> Server = Phone IP, Port = 10821.\n" +
                "5. On Windows/macOS: Set HTTP Proxy to Phone IP : 10821 (or SOCKS5 to Phone IP : 10820).",
            howToUseFa = "۱. در بخش تنظیمات (Settings)، گزینه Allow LAN را روشن کنید.\n" +
                "۲. نقطه اتصال (Hotspot) گوشی را روشن کرده و لپ‌تاپ یا آیفون را به آن وصل کنید.\n" +
                "۳. VPN را در Pnifox وصل کنید و IP گوشی که در تنظیمات نمایش داده شده را ببینید (معمولاً 192.168.43.1).\n" +
                "۴. در آیفون (iOS): وارد Wi-Fi شوید <- آیکون (i) <- Configure Proxy <- حالت Manual <- آدرس سرور را آی‌پی گوشی و پورت را 10821 بزنید.\n" +
                "۵. در ویندوز یا مک: در تنظیمات Proxy، آدرس HTTP را روی آی‌پی گوشی و پورت 10821 (یا SOCKS5 روی پورت 10820) قرار دهید.",
        ),
        UsageGuideCard(
            badgeEn = "MHR RELAY",
            badgeFa = "روش MHR",
            titleEn = "MasterHttpRelay (Google Apps Script Tunnel)",
            titleFa = "آموزش راه‌اندازی روش MHR (مستر رله با گوگل اسکریپت)",
            whenToUseEn = "Disguises HTTPS traffic via Google fronting + your own Google Apps Script Web App to beat strict DPI filtering.",
            whenToUseFa = "عبور از فیلترینگ شدید با مخفی‌سازی SNI روی آی‌پی گوگل و رله شخصی Google Apps Script.",
            howToUseEn = "1. If script.google.com is blocked, connect MHR in Mode = 'Direct (SNI Front)' first as a bootstrap.\n" +
                "2. Open script.google.com -> New project -> paste Code.gs (or CodeFull.gs), set AUTH_KEY, Deploy -> Web app (Who has access: Anyone).\n" +
                "3. Paste the Web App URL / Deployment ID and AUTH_KEY in the MHR tab.\n" +
                "4. Tap 'MITM CA Cert' -> Export PEM -> open Android Settings -> search 'CA certificate' -> install from Downloads (not needed for Full Tunnel mode).\n" +
                "5. Switch Mode to 'Apps Script (MITM)', Auto-detect google_ip, and tap Connect!",
            howToUseFa = "۱. اگر سایت script.google.com فیلتر است، ابتدا در تب MHR حالت را روی Direct (بدون رله) بگذارید و وصل شوید.\n" +
                "۲. وارد script.google.com شوید <- New project بسازید <- کد Code.gs را جایگزین کنید، یک AUTH_KEY بگذارید و Deploy -> Web app (دسترسی Anyone) بزنید.\n" +
                "۳. لینک یا ID دیپلویمنت و AUTH_KEY را در تب MHR وارد و اضافه کنید.\n" +
                "۴. دکمه «نصب گواهی CA» را بزنید <- از تنظیمات گوشی عبارت CA certificate را جستجو و فایل را از Downloads نصب کنید (حالت Full بدون گواهی است).\n" +
                "۵. حالت را روی Apps Script (MITM) بگذارید و متصل شوید!\n" +
                "• اتصال اپلیکیشن‌ها به MHR:\n" +
                "  - حالت VPN/WinTUN کل سیستم: مرورگرها و اپ‌ها خودکار از MHR رد می‌شوند (نیازمند نصب گواهی CA در حالت MITM).\n" +
                "  - تلگرام (مستقیم بدون VPN سیستم): Settings -> Data & Storage -> Proxy Settings -> SOCKS5 -> 127.0.0.1 و پورت 10808 (یا پورت SOCKS5 تنظیم‌شده).\n" +
                "  - مرورگر فایرفاکس/کروم و دانلود منیجر: HTTP Proxy روی 127.0.0.1 و پورت 8080 (یا پورت HTTP تنظیم‌شده).\n" +
                "  - نکته: MHR مخصوص وب، تلگرام و پیام‌رسان‌هاست و برای بازی‌های UDP طراحی نشده.",
        ),
        UsageGuideCard(
            badgeEn = "MHR FAQ",
            badgeFa = "پرسش و پاسخ MHR",
            titleEn = "MHR FAQ & Common Troubleshooting (Cloudflare & Classic)",
            titleFa = "پرسش و پاسخ و رفع خطاهای پرتکرار MHR (با کلادفلر و بدون کلادفلر)",
            whenToUseEn = "Quick answers for slow MHR speeds, 0 B/s connected state, bridge not configured errors, multiple Google Scripts, and mobile editor issues.",
            whenToUseFa = "پاسخ سریع به سوالات سرعت MHR، وصل شدن با سرعت 0 B/s، خطای bridge not configured، ساخت چند اسکریپت روی یک کلودفلر و مشکل ادیتور گوگل در گوشی.",
            howToUseEn = "• Q1 — When should I use MHR?\n" +
                "  Best for severe censorship / disruption days when only Google is reachable (Telegram, WhatsApp, browsing). For high speed, downloads, or gaming, Aether (HTTP/3), Proton VPN, and TunnelBear are much faster.\n" +
                "• Q2 — Classic (No Cloudflare) vs Cloudflare (MHR-Tunnel)?\n" +
                "  Classic only needs Google Apps Script (simpler, mainly web/proxy). Cloudflare MHR-Tunnel builds a full SOCKS5 + system VPN tunnel for all apps (Telegram, Instagram, etc.) without installing a CA certificate.\n" +
                "• Q3 — Why is MHR slower & how do I speed it up?\n" +
                "  Google Apps Script does not support live WebSocket/TCP streams — data moves in short HTTP POST batches (Iran -> Google -> Cloudflare -> target). Add 3–4 Google Apps Script URLs (ideally on separate Gmail accounts) to parallelize traffic and boost speed 2x–4x.\n" +
                "• Q4 — Do I need multiple Cloudflare Workers for 3–4 Google Scripts?\n" +
                "  No! A single Cloudflare Worker is enough. Deploy the same Code.gs (with the same WORKER_URL and GATE_KEY) 2–3 more times on script.google.com and add all /exec links to PNIFOX.\n" +
                "• Q5 — Shows Connected but 0 B/s and nothing loads?\n" +
                "  1) Clear the 'Direct Worker URL' box if it is still filled (otherwise PNIFOX bypasses Google and dials filtered workers.dev directly). 2) Make sure Web App 'Who has access' is set to 'Anyone'.\n" +
                "• Q6 — Log shows 'bridge not configured' or 'invalid gate key'?\n" +
                "  Check WORKER_URL and GATE_KEY inside Code.gs. After any edit, Ctrl+S is not enough — click Deploy -> Manage deployments -> Edit (pencil) -> Version: New version -> Deploy.\n" +
                "• Q7 — Should I use my main Gmail?\n" +
                "  Prefer a secondary Gmail account; using separate Gmail accounts also multiplies your daily Google UrlFetchApp quota.\n" +
                "• Q8 — Mobile browser zooms/errors when pasting Code.gs on script.google.com?\n" +
                "  Google's Apps Script editor struggles with long pastes on mobile browsers (even in Desktop Site mode). Deploy once on a PC/laptop and copy only the short /exec URL to your phone.",
            howToUseFa = "• ۱. MHR کی به درد می‌خوره؟\n" +
                "  بهترین کاربردش روزهای فیلترینگ شدید و اختلال گسترده‌ست (وقتی فقط گوگل بازه) برای تلگرام، واتساپ و وب‌گردی. برای سرعت بالا، دانلود و بازی آنلاین، Aether (HTTP/3)، Proton و TunnelBear خیلی سریع‌ترن.\n" +
                "• ۲. فرق حالت «بدون کلادفلر» با «با کلادفلر (MHR-Tunnel)» چیه؟\n" +
                "  بدون کلادفلر فقط به گوگل اسکریپت نیاز داره و ساده‌تره (مناسب وب/پروکسی). با کلادفلر (MHR-Tunnel) تونل کامل (SOCKS5 + VPN سراسری) برای همه اپ‌ها مثل تلگرام و اینستاگرام بدون نیاز به نصب گواهی CA می‌سازه.\n" +
                "• ۳. چرا سرعت MHR کمتره و چطور سریع‌ترش کنم؟\n" +
                "  چون Google Apps Script استریم زنده (WebSocket/TCP) نداره و داده‌ها تیکه‌تیکه با درخواست HTTP از مسیر «ایران ← گوگل ← کلودفلر ← مقصد» رد میشن. با اضافه کردن ۳ تا ۴ لینک گوگل اسکریپت (ترجیحاً روی جیمیل‌های جدا) ترافیک موازی میشه و سرعت ۲ تا ۴ برابر بهتر میشه.\n" +
                "• ۴. برای ۳-۴ اسکریپت گوگل باید چند تا کلودفلر بسازم؟\n" +
                "  نه! همون یک Cloudflare Worker کافیه. همون Code.gs رو (با همون WORKER_URL و GATE_KEY قبلی) ۲-۳ بار دیگه تو script.google.com دیپلوی کن و همه لینک‌های /exec رو بذار تو PNIFOX.\n" +
                "• ۵. وصل نشون میده ولی سرعت 0 B/s هست و سایت باز نمیشه؟\n" +
                "  اول کادر «لینک مستقیم Worker» رو کامل خالی کن (اگه پر بمونه برنامه به جای گوگل مستقیم میره سمت workers.dev که فیلتره). دوم مطمئن شو موقع دیپلوی در گوگل، دسترسی Who has access روی Anyone باشه.\n" +
                "• ۶. خطای bridge not configured یا invalid gate key در لاگ؟\n" +
                "  مطمئن شو WORKER_URL و GATE_KEY داخل Code.gs درست ست شده باشن. بعد از هر ویرایش، فقط Ctrl+S کافی نیست؛ حتماً بزن Deploy ← Manage deployments ← آیکون مداد ← Version: New version ← Deploy.\n" +
                "• ۷. از جیمیل اصلیم استفاده کنم؟\n" +
                "  بهتره از جیمیل فرعی استفاده کنی؛ روی چند جیمیل جدا سهمیه روزانه UrlFetchApp هم چند برابر میشه.\n" +
                "• ۸. روی گوشی موقع پیست کردن Code.gs صفحه زوم میشه و ارور میده؟\n" +
                "  ادیتور سایت script.google.com روی مرورگر گوشی با کدهای طولانی مشکل داره (حتی در حالت Desktop Site هم فرقی نمی‌کنه). بهتره یک‌بار روی کامپیوتر/لپ‌تاپ دیپلوی کنی و فقط لینک کوتاه /execش رو بیاری تو گوشی.",
        ),
        UsageGuideCard(
            badgeEn = "TIER 1 • FIREFOX VPN",
            badgeFa = "سطح ۱ • فایرفاکس VPN",
            titleEn = "Firefox VPN (Mozilla Fastly) — Step-by-Step",
            titleFa = "آموزش کامل فایرفاکس VPN (آی‌پی تمیز ۵۰ گیگ رایگان)",
            whenToUseEn = "Top choice for IP-sensitive sites (Gemini, ChatGPT, Claude, Spotify, trade/cloud panels), Telegram & YouTube without buying a VPS.",
            whenToUseFa = "بهترین گزینه رایگان برای عبور از همه تحریم‌ها و سایت‌های حساس به آی‌پی (جمنای، ChatGPT، کلود، اسپاتیفای، تلگرام و یوتیوب) بدون خرید سرور.",
            howToUseEn = "1. Open the Firefox VPN tab inside pnifox.\n" +
                "2. If you don't have a Mozilla account yet, tap 'Create Account' (opens accounts.firefox.com), register for free, and return to pnifox.\n" +
                "3. Enter your Mozilla email & password directly inside pnifox (if Mozilla asks for an email code, TOTP, or CAPTCHA, enter it right inside the app).\n" +
                "4. Pick 'Auto (Recommended)', 'Auto (Fastest)', or any country from the list (you can run 'Test Ping' after signing in).\n" +
                "5. Tap Connect! Each account gives 50 GB/mo free (promo unlimited until Jan 31, 2027) and you can add multiple accounts.\n" +
                "• Note: Supports web & app ports (TCP 80/443/8080/8443 & UDP 80/443/3478/8080/8443/49152-65534); not for SSH/22 or custom-port games.",
            howToUseFa = "۱. وارد تب «فایرفاکس VPN» در خود pnifox شوید.\n" +
                "۲. اگر حساب موزیلا ندارید روی «ساخت حساب» بزنید. اگر با جیمیل گوگل وارد می‌شوید، در مرورگر به accounts.firefox.com/settings بروید، با گوگل لاگین کنید، در بخش Security -> Password یک رمز بسازید و سپس همان ایمیل و رمز را اینجا وارد کنید.\n" +
                "۳. ایمیل و رمز موزیلا را همین‌جا داخل pnifox وارد کنید (اگر موزیلا کد ایمیل، Authenticator یا کپچا خواست، همان‌جا داخل برنامه وارد کنید).\n" +
                "۴. از لیست کشورها، «خودکار (پیشنهادی)»، «خودکار (سریع‌ترین)» یا کشور دلخواهتان را بزنید (دکمه تست پینگ بعد از ورود به حساب کار می‌کند).\n" +
                "۵. دکمه اتصال را بزنید! هر حساب ۵۰ گیگ رایگان ماهانه دارد (تا ۳۱ ژانویه ۲۰۲۷ موقتاً نامحدود) و می‌توانید چند حساب اضافه کنید.\n" +
                "• نکته: برای وب، تلگرام، یوتیوب و هوش مصنوعی عالی است (پورت‌های 80/443/8080/8443)؛ برای SSH/22 یا بازی با پورت سفارشی نیست.",
        ),
        UsageGuideCard(
            badgeEn = "PS5 / XBOX SHARE",
            badgeFa = "اشتراک به PS5 / Xbox",
            titleEn = "Share VPN & Bypass Game Restrictions on PS5 / Xbox",
            titleFa = "آموزش اشتراک اینترنت و فیلترشکن برای پلی‌استیشن ۵ و ایکس‌باکس",
            whenToUseEn = "Let PlayStation 5 or Xbox bypass game sanctions & DPI filtering through your laptop or phone.",
            whenToUseFa = "وقتی می‌خواهید با اینترنت لپ‌تاپ یا گوشی خودتان، تحریم و فیلترینگ بازی‌ها و استور را روی PS5 یا Xbox رد کنید.",
            howToUseEn = "• Method 1 — Best for Online Matches (Full TCP + UDP & NAT Type 2) via Windows Laptop:\n" +
                "  1) Connect pnifox on Windows in WinTUN mode using a UDP-capable server (Personal VLESS/WG or Aether WARP).\n" +
                "  2) Turn ON Windows Mobile Hotspot (or connect PS5 with a LAN cable).\n" +
                "  3) Open ncpa.cpl -> right-click the pnifox/WinTUN adapter -> Properties -> Sharing -> check 'Allow other network users to connect' -> select the Hotspot/Ethernet adapter.\n" +
                "  4) Connect PS5 to the laptop Hotspot — all online matches & voice chat route through VPN automatically.\n" +
                "• Method 2 — Quick LAN Proxy (Phone or Laptop) for PSN Login, Store & Downloads:\n" +
                "  1) Enable 'Allow LAN' in pnifox Settings and connect both devices to the same Wi-Fi/Hotspot.\n" +
                "  2) On PS5: Settings -> Network -> Advanced Settings -> Proxy Server -> Use -> enter pnifox IP & HTTP port.\n" +
                "  (Note: PS5 HTTP Proxy is TCP-only — great for PSN, Store & updates, NOT UDP online matches.)\n" +
                "• Method 3 — Sanctioned-Only Games (No Filtering): Set an Anti-Sanction DNS (Electro/Radar/Shecan/403 from pnifox DNS tab) directly in PS5 Manual DNS settings for lowest ping.",
            howToUseFa = "• روش ۱ — بهترین روش برای خودِ مچ آنلاین (TCP + UDP کامل و NAT Type 2) با لپ‌تاپ ویندوز:\n" +
                "  ۱) روی لپ‌تاپ، pnifox را در حالت WinTUN با یک اتصال دارای UDP (سرور شخصی VLESS/WG یا Aether WARP) وصل کنید.\n" +
                "  ۲) Mobile Hotspot ویندوز را روشن کنید (یا PS5 را با کابل شبکه وصل کنید).\n" +
                "  ۳) در ویندوز ncpa.cpl را باز کنید -> روی کارت شبکه مجازی WinTUN کلیک راست -> Properties -> تب Sharing -> تیک Allow other network users to connect را بزنید و کارت شبکه Hotspot یا LAN را انتخاب کنید.\n" +
                "  ۴) PS5 را به هات‌اسپات لپ‌تاپ وصل کنید؛ کل بازی آنلاین و ویس‌چت بدون تنظیم اضافه از VPN رد می‌شود.\n" +
                "• روش ۲ — سریع‌ترین روش با گوشی یا لپ‌تاپ (مخصوص PSN، استور و دانلود بازی):\n" +
                "  ۱) در تنظیمات pnifox گزینه Allow LAN را روشن کنید و هر دو دستگاه را روی یک وای‌فای/هات‌اسپات بگذارید.\n" +
                "  ۲) در PS5 بروید به Settings -> Network -> Advanced Settings -> Proxy Server -> Use و IP و پورت HTTP را وارد کنید.\n" +
                "  (نکته: پراکسی PS5 فقط TCP است؛ برای استور و دانلود عالی است ولی مچ‌های UDP را رد نمی‌کند.)\n" +
                "• روش ۳ — بازی‌های فقط تحریمی (بدون فیلتر): اگر بازی فقط تحریم است، مستقیم یکی از DNSهای ضدتحریم (الکترو/رادار/شکن از تب DNS) را در تنظیمات DNS دستی PS5 وارد کنید تا کمترین پینگ را بگیرید.",
        ),
    )
}
