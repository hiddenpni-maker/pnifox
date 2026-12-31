package ir.pnifox.core.model

/**
 * Plain-language educational guide explaining who each DNS option helps,
 * when it is NOT the right choice, and its practical pros and cons.
 */
data class DnsOptionGuide(
    val titleEn: String,
    val titleFa: String,
    val bestForEn: String,
    val bestForFa: String,
    val notForEn: String,
    val notForFa: String,
    val prosEn: String,
    val prosFa: String,
    val consEn: String,
    val consFa: String,
)

object DnsEducationCatalog {

    fun guideForEngine(type: DnsEngineType): DnsOptionGuide = when (type) {
        DnsEngineType.AUTO_TUNNEL -> DnsOptionGuide(
            titleEn = "1-Tap Auto DNS Tunnel",
            titleFa = "اتصال خودکار (بدون نیاز به سرور)",
            bestForEn = "Users who want one-tap censorship bypass without owning a VPS or DNSTT key, on normal to moderately filtered internet.",
            bestForFa = "کسانی که سرور شخصی یا کلید DNSTT ندارند و می‌خواهند فقط با یک کلیک کل اینترنتشان رفع فیلتر شود (مناسب اختلال عادی و متوسط).",
            notForEn = "Severe national blackouts where only UDP/53 leaks work (use Custom DNSTT instead), or gamers who only need zero-speed-drop sanctions unlock.",
            notForFa = "در قطعی شدید و نت ملی (وقتی فقط نشتی پورت ۵۳ باز است) یا برای گیمرهایی که افت پینگ نمی‌خواهند، گزینه ایده‌آلی نیست.",
            prosEn = "No credentials needed, bypasses web & apps, works out of the box.",
            prosFa = "نیاز به هیچ تنظیم یا کلید دستی ندارد؛ وب و همه اپ‌ها را عبور می‌دهد.",
            consEn = "Slower than pure DNS Changer for gaming; needs upstream WARP/proxy paths reachable.",
            consFa = "نسبت به تغییر DNS ساده کمی پینگ بالاتری دارد و به بسته بودن مسیر بالادستی حساس است.",
        )

        DnsEngineType.CUSTOM_DNSTT -> DnsOptionGuide(
            titleEn = "Custom DNSTT / SlipNet Tunnel",
            titleFa = "تونل اختصاصی DNSTT / لینک slipnet://",
            bestForEn = "Severe shutdowns & national blackouts when direct internet is cut but UDP Port 53 still leaks externally, plus users with a VPS or slipnet:// config.",
            bestForFa = "زمان قطعی شدید و نت ملی (وقتی اسکنر «نشتی پورت ۵۳ باز» نشان می‌دهد) و برای کاربرانی که لینک slipnet:// یا دامنه NS و کلید سرور دارند.",
            notForEn = "Normal filtered internet when Unblock (WARP/VLESS) works — DNSTT is noticeably slower and adds latency.",
            notForFa = "روی اینترنت عادی که تب «رفع فیلتر» یا VLESS وصل می‌شود به کارتان نمی‌آید؛ چون سرعت تونل DNS ذاتاً پایین است.",
            prosEn = "Survives heavy DPI & blackouts; supports Multi-Channel (1-8x), SSH/VLESS inner layer, and slipnet:// links.",
            prosFa = "در شدیدترین فیلترینگ‌ها هم کار می‌کند؛ از چندکاناله (۱ تا ۸)، لایه امن SSH/VLESS و لینک slipnet:// پشتیبانی می‌کند.",
            consEn = "Low bandwidth & higher ping (best for Telegram, text, light browsing); requires a server or slipnet:// config.",
            consFa = "سرعت پایین و پینگ بالا (مناسب تلگرام، پیام‌رسان و وب سبک)؛ بدون لینک یا کلید سرور کار نمی‌کند.",
        )

        DnsEngineType.DNS_CHANGER -> DnsOptionGuide(
            titleEn = "Anti-Sanction DNS Only (Gaming)",
            titleFa = "فقط تغییر DNS ضدتحریم (مناسب گیم و ابزارها)",
            bestForEn = "Gamers (COD, PUBG, Valorant, FIFA) and developers wanting Shecan/Electro/Radar/403 to open sanctioned services at full native speed.",
            bestForFa = "گیمرها (کالاف، پابجی، فیفا، ولورانت)، برنامه‌نویس‌ها و کاربرانی که سرویس‌های تحریمی را با کمترین پینگ و بدون افت سرعت می‌خواهند.",
            notForEn = "Does NOT open filtered sites/apps like Telegram, Instagram, or YouTube! Pick Auto Tunnel or Unblock for censorship bypass.",
            notForFa = "سایت‌ها و اپ‌های فیلترشده مثل تلگرام، اینستاگرام یا یوتیوب را باز نمی‌کند! برای رفع فیلتر باید یکی از دو حالت دیگر یا تب «رفع فیلتر» را بزنید.",
            prosEn = "Zero proxy overhead, lowest ping, preserves local Iranian speed.",
            prosFa = "هیچ افت سرعتی ندارد، پینگ بازی را پایین نگه می‌دارد و اینترنت داخلی دست‌نخورده می‌ماند.",
            consEn = "No encryption tunnel; useless against domestic ISP filtering/DPI.",
            consFa = "تونل رمزنگاری‌شده ندارد و در برابر فیلترینگ داخلی بی‌اثر است.",
        )
    }

    fun guideForProtocol(mode: DnsTunnelMode): DnsOptionGuide = when (mode) {
        DnsTunnelMode.UDP -> DnsOptionGuide(
            titleEn = "Standard UDP (:53)",
            titleFa = "UDP استاندارد (پورت ۵۳)",
            bestForEn = "Finding domestic Port-53 leaks during blackouts and low-latency anti-sanction DNS queries.",
            bestForFa = "پیدا کردن نشتی پورت ۵۳ روی اینترنت مخابرات/شاتل/همراه و تغییر DNS سریع ضدتحریم.",
            notForEn = "Wi-Fi networks that transparently hijack/poison UDP port 53 to 10.10.34.x.",
            notForFa = "شبکه‌هایی که پورت ۵۳ را مسموم (10.10.34.x) یا کامل قطع کرده‌اند.",
            prosEn = "Fastest handshake, zero TLS overhead, widest compatibility with open resolvers.",
            prosFa = "سریع‌ترین پاسخ‌دهی، بدون سربار رمزنگاری و سازگار با همه سرورهای DNSTT.",
            consEn = "Unencrypted DNS queries; easily inspected or throttled by aggressive DPI.",
            consFa = "کوئری‌ها رمزنگاری نمی‌شوند و توسط DPI به‌راحتی قابل شنود یا محدودسازی هستند.",
        )

        DnsTunnelMode.SUPER_DNS -> DnsOptionGuide(
            titleEn = "SuperDNS (Multi-Channel Parallel)",
            titleFa = "SuperDNS (چندکاناله موازی سریع)",
            bestForEn = "DNSTT / SlipNet tunnels on slow or lossy connections where 1 channel feels sluggish.",
            bestForFa = "تونل DNSTT روی خطوط کند یا دارای پکت‌لاس که با ۱ کانال کند است (چند کانال موازی باز می‌کند).",
            notForEn = "Simple Gaming DNS Changer (multi-channel adds unnecessary queries without boosting game ping).",
            notForFa = "در حالت «فقط تغییر DNS گیم» نیازی به کانال موازی نیست.",
            prosEn = "Noticeably boosts DNSTT page-load & Telegram speed (similar to SlipNet multi-tunnel).",
            prosFa = "سرعت بارگذاری تلگرام و وب روی تونل DNSTT را چند برابر پایدارتر و سریع‌تر می‌کند.",
            consEn = "Higher query rate can trigger strict ISP UDP rate-limits on weak resolvers.",
            consFa = "مصرف باتری کمی بیشتر و احتمال محدود شدن روی برخی رِزالورهای حساس به تعداد درخواست.",
        )

        DnsTunnelMode.FAST_DNS -> DnsOptionGuide(
            titleEn = "FastDNS (Low-Latency Framing)",
            titleFa = "FastDNS (فریم سبک و کم‌پینگ)",
            bestForEn = "Clean ADSL/FTTH/4G lines with low packet loss where minimal jitter matters.",
            bestForFa = "خطوط پایدار و بدون پکت‌لاس که کمترین تأخیر و سبک‌ترین بسته‌ها برایتان مهم است.",
            notForEn = "Congested mobile networks dropping packets heavily (SuperDNS handles drops better).",
            notForFa = "اینترنت شلوغ با پکت‌لاس بالا که SuperDNS یا DoH در آن پایدارتر است.",
            prosEn = "Lower latency & lighter battery usage than multi-channel bursts.",
            prosFa = "تأخیر کمتر و مصرف انرژی پایین‌تر نسبت به حالت‌های چندکاناله.",
            consEn = "Lower peak throughput on DNSTT file transfers than SuperDNS.",
            consFa = "سرعت دانلود فایل روی تونل DNS نسبت به SuperDNS کمتر است.",
        )

        DnsTunnelMode.PDOQ -> DnsOptionGuide(
            titleEn = "PDoQ (QUIC / Resilient DNS Profile)",
            titleFa = "PDoQ (پروفایل مقاوم مبتنی بر QUIC)",
            bestForEn = "Networks throttling plain UDP/53 DNS while still allowing encrypted QUIC/TLS resolvers.",
            bestForFa = "خطوطی که UDP ساده پورت ۵۳ را کند می‌کنند اما مسیر رمزنگاری‌شده پورت ۸۵۳ / QUIC باز است.",
            notForEn = "Networks that block all non-53 UDP & port 853 (use DoH on port 443 instead).",
            notForFa = "اگر اپراتور کل پورت ۸۵۳ و QUIC را بسته باشد، از DoH (پورت ۴۴۳) استفاده کنید.",
            prosEn = "Faster connection resumption and better resilience against UDP/53 spoofing.",
            prosFa = "پایداری بهتر در تغییر شبکه و مقاوم در برابر دستکاری کوئری‌های پورت ۵۳.",
            consEn = "Requires resolver support for DoT/DoQ (incompatible with most plain domestic ISP DNS IPs).",
            consFa = "روی DNSهای معمولی داخلی کار نمی‌کند و فقط با رِزالورهای پشتیبانی‌کننده DoT/DoQ سازگار است.",
        )

        DnsTunnelMode.DOH -> DnsOptionGuide(
            titleEn = "DoH (DNS over HTTPS :443)",
            titleFa = "DoH (DNS امن روی HTTPS پورت ۴۴۳)",
            bestForEn = "Public Wi-Fi, hotels, and ISPs that hijack port 53 to 10.10.34.x while HTTPS traffic is open.",
            bestForFa = "وای‌فای عمومی یا اپراتورهایی که پورت ۵۳ را مسموم می‌کنند اما HTTPS پورت ۴۴۳ باز است.",
            notForEn = "Pure Port-53 blackouts where port 443 HTTPS is blocked cleanly.",
            notForFa = "در قطعی کامل اینترنت (وقتی پورت ۴۴۳ به کل بسته است) کاربرد ندارد.",
            prosEn = "Encrypted inside standard HTTPS (port 443); zero ISP DNS snooping or 10.10.34.x poisoning.",
            prosFa = "کاملاً رمزنگاری‌شده روی پورت ۴۴۳؛ غیرقابل مسموم‌سازی روی پورت ۵۳.",
            consEn = "Higher overhead than UDP; most DoH servers rate-limit heavy DNSTT traffic.",
            consFa = "پینگ کمی بالاتر از UDP و محدودیت نرخ روی ترافیک سنگین DNSTT.",
        )

        DnsTunnelMode.DOT -> DnsOptionGuide(
            titleEn = "DoT (DNS over TLS :853)",
            titleFa = "DoT (DNS امن روی TLS پورت ۸۵۳)",
            bestForEn = "Encrypted DNS without HTTP overhead when port 853 is unblocked to Cloudflare/Google/AdGuard.",
            bestForFa = "وقتی DNS رمزنگاری‌شده بدون سربار HTTP می‌خواهید و پورت ۸۵۳ روی نت شما باز است.",
            notForEn = "Strict firewalls blocking port 853 directly (switch to DoH :443).",
            notForFa = "شبکه‌هایی که پورت ۸۵۳ را بسته‌اند (در این حالت DoH پورت ۴۴۳ بهتر است).",
            prosEn = "Full TLS encryption, cleaner TCP framing than DoH, lower overhead.",
            prosFa = "رمزنگاری کامل TLS و سربار کمتر نسبت به DoH.",
            consEn = "Dedicated port 853 is easier for firewalls to spot & block than port 443 HTTPS.",
            consFa = "شناسایی و بستن پورت ۸۵۳ توسط فایروال ساده‌تر از پورت ۴۴۳ است.",
        )
    }

    fun guideForInnerProtocol(proto: DnsInnerProtocol): DnsOptionGuide = when (proto) {
        DnsInnerProtocol.SOCKS5 -> DnsOptionGuide(
            titleEn = "Direct SOCKS5 inside DNSTT",
            titleFa = "SOCKS5 مستقیم پشت تونل DNS",
            bestForEn = "Standard DNSTT / SlipNet servers exposing direct SOCKS5 without SSH credentials.",
            bestForFa = "سرورهای DNSTT آماده یا اسلیپ‌نت که مستقیم خروجی SOCKS5 می‌دهند.",
            notForEn = "SSH-only SlowDNS accounts (e.g. OpenTunnel username/password servers).",
            notForFa = "اکانت‌هایی که یوزرنیم و پسورد SSH دارند (برای آن‌ها SSH را بزنید).",
            prosEn = "Fastest setup, lower latency (1 fewer handshake layer).",
            prosFa = "راه‌اندازی سریع‌تر و تاخیر کمتر (بدون هندشیک اضافه SSH).",
            consEn = "Relies purely on DNSTT Noise encryption without secondary SSH auth.",
            consFa = "احراز هویت کاربری جداگانه مثل SSH ندارد.",
        )

        DnsInnerProtocol.SSH -> DnsOptionGuide(
            titleEn = "SSH over DNSTT (SlipNet Style)",
            titleFa = "لایه SSH روی تونل DNS (الگوی SlipNet)",
            bestForEn = "Accounts with SSH username/password (VPS, OpenTunnel, FastSSH) & users wanting extra encryption.",
            bestForFa = "سرورهای شخصی یا سرویس‌های SlowDNS دارای یوزر/پسورد SSH که امنیت مضاعف و بدون نشتی می‌خواهند.",
            notForEn = "DNSTT servers without SSH access.",
            notForFa = "سرورهایی که فقط SOCKS یا VLESS دارند.",
            prosEn = "Strong double encryption (Noise + SSH) and zero DNS leak (like SlipNet DNSTT+SSH).",
            prosFa = "دو لایه رمزنگاری (Noise + SSH) و محافظت کامل در برابر نشتی DNS.",
            consEn = "Slightly slower initial handshake over noisy links.",
            consFa = "اتصال اولیه روی خطوط ضعیف چند ثانیه بیشتر زمان می‌برد.",
        )

        DnsInnerProtocol.VLESS -> DnsOptionGuide(
            titleEn = "VLESS Chain over DNSTT",
            titleFa = "زنجیره VLESS روی تونل DNS",
            bestForEn = "Chaining your existing VLESS config through an emergency DNSTT tunnel.",
            bestForFa = "عبور دادن کانفیگ VLESS خودتان از دل تونل DNS در شرایط فیلترینگ شدید.",
            notForEn = "Simple SlowDNS accounts (SOCKS5/SSH is lighter).",
            notForFa = "اگر سرور SlowDNS ساده دارید، SOCKS5 یا SSH سبک‌تر و سریع‌تر است.",
            prosEn = "Reuses VLESS routing/UUID inside DNS tunneling.",
            prosFa = "امکان استفاده از پروفایل‌های VLESS حتی وقتی مسیر مستقیم بسته است.",
            consEn = "Requires valid VLESS link pointing through tunnel localhost.",
            consFa = "نیازمند لینک معتبر VLESS و سربار هندشیک بیشتر.",
        )
    }
}
