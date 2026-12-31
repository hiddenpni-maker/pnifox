(() => {
  const APPS = {
    pnifox: {
      ids: ["aether", "firefox", "gaming", "personal", "dnstt", "mhr", "desktop", "utils"],
      defaultId: "aether",
    },
    foxplanner: {
      ids: ["fp-planner", "fp-focus", "fp-ai", "fp-notes", "fp-gamify"],
      defaultId: "fp-planner",
    },
    bebineem: {
      ids: ["bb-sync", "bb-live", "bb-social", "bb-privacy"],
      defaultId: "bb-sync",
    },
  };

  const MODULES = {
    aether: {
      app: "pnifox",
      pillFa: "هاب AETHER",
      pillEn: "AETHER Hub",
      titleFa: "هاب AETHER — مقایسه صادقانه همه پروتکل‌ها، IP ایران یا خارج و زنجیره‌ها",
      titleEn: "AETHER Hub — Honest Comparison of Every Protocol, IP Location & Chains",
      tagFa: "رایگان • بدون خرید کانفیگ",
      tagEn: "Free • Zero-Config",
      bestForFa:
        "نکته کلیدی قبل از شروع: حالت‌های تکی AETHER (مثل MASQUE و WireGuard) سرعت بالایی دارند ولی آی‌پی آن‌ها معمولاً ایران می‌ماند (برای تلگرام و اینستاگرام عالی‌اند، اما Gemini و ChatGPT را باز نمی‌کنند!). برای IP خارجی باید از تونل دوتایی (WG over MASQUE)، زنجیره Psiphon یا Firefox VPN استفاده کنید.",
      bestForEn:
        "Key fact: Single-hop AETHER modes (MASQUE / WireGuard) are fast for Instagram, Telegram & YouTube, but often exit with an Iran-geo Cloudflare IP (won't unlock Gemini/ChatGPT). For a foreign IP, use Double-Hop (--gool), Psiphon Chain, or Firefox VPN.",
      descFa:
        "AETHER موتور چندکاره و رایگان داخل pnifox است که از زیرساخت جهانی کلودفلر، سایفون و تور استفاده می‌کند. چون هر اپراتور (ایرانسل، همراه‌اول، شاتل، مخابرات) رفتار متفاوتی دارد، AETHER چندین پروتکل مختلف دارد تا دقیقاً همان چیزی را انتخاب کنید که هم روی خط شما وصل می‌شود و هم نیازتان را (فقط رفع فیلتر یا تغییر کامل کشور برای هوش مصنوعی) حل می‌کند.",
      descEn:
        "AETHER is pnifox's built-in multi-protocol free engine combining Cloudflare MASQUE/WARP, Psiphon chains, and Tor obfs4 so you can match the exact transport your ISP allows and choose between raw speed or a true foreign exit IP.",
      whenFa:
        "خلاصه انتخاب سریع: فقط تلگرام/اینستاگرام/یوتیوب می‌خواهید؟ ← MASQUE HTTP/2 (موبایل) یا HTTP/3 (وای‌فای). می‌خواهید جمنای، ChatGPT یا اسپاتیفای باز شود؟ ← یا بروید سراغ Firefox VPN (سریع‌تر است!) یا در AETHER حالت WG over MASQUE (--gool) یا زنجیره Psiphon را روشن کنید.",
      whenEn:
        "Quick pick: Need fast Telegram/YouTube/Instagram only? Use MASQUE HTTP/2 (mobile) or HTTP/3 (Wi-Fi). Need Gemini/ChatGPT/Spotify? Use Firefox VPN (faster) or enable WG over MASQUE (--gool) / Psiphon Chain.",
      meters: [
        { fa: "سرعت (حالت‌های تکی MASQUE/WG)", en: "Speed (Single-Hop)", val: 90 },
        { fa: "مقاومت در اختلال اپراتور", en: "ISP Resilience", val: 94 },
        { fa: "تنوع پروتکل و تغییر کشور", en: "Protocol Flexibility", val: 98 },
      ],
      flowSteps: [
        {
          icon: "📱",
          titleFa: "درخواست از گوشی یا PC",
          titleEn: "Your Device",
          subFa: "انتخاب پروتکل در AETHER",
          subEn: "Pick AETHER mode",
          captionFa: "شما تعیین می‌کنید فقط رفع فیلتر سریع می‌خواهید (MASQUE/WG) یا تغییر کامل کشور (تونل دوتایی یا Psiphon).",
          captionEn: "Choose raw unblock speed (single-hop MASQUE/WG) or a foreign exit IP (Double-Hop / Psiphon).",
        },
        {
          icon: "🎭",
          titleFa: "استتار ضدDPI (Noize/Fragment)",
          titleEn: "Anti-DPI Camouflage",
          subFa: "عبور از فیلترینگ اپراتور",
          subEn: "Noize, Fragment & TLS",
          captionFa: "ترافیک با Noize، Fragment و شبیه‌سازی مرورگر (TLS Fingerprint) از بازرسی اپراتور (DPI) پنهان می‌شود.",
          captionEn: "Noize, Fragment, and browser TLS fingerprinting hide your handshake from ISP inspection.",
        },
        {
          icon: "🔀",
          titleFa: "یک‌لایه (ایران) یا دولایه (خارج)",
          titleEn: "1-Hop (Fast) vs 2-Hop (Foreign IP)",
          subFa: "تفاوت اصلی اینجاست!",
          subEn: "Where the IP changes",
          captionFa: "در حالت تکی، خروجی سریع ولی معمولاً با IP ایران است؛ در حالت دوتایی (--gool) یا Psiphon، ترافیک به سرور خارجی می‌رود و IP عوض می‌شود.",
          captionEn: "Single-hop exits fast via nearest Cloudflare edge; Double-hop or Psiphon forwards to a real foreign country IP.",
        },
        {
          icon: "🌍",
          titleFa: "مقصد نهایی شما",
          titleEn: "Open Destination",
          subFa: "وب، تلگرام یا ابزارهای AI",
          subEn: "Social, Web, or AI tools",
          captionFa: "بسته به حالتی که انتخاب کرده‌اید، با سرعت بالا وارد تلگرام/یوتیوب می‌شوید یا تحریم جمنای و ChatGPT را رد می‌کنید.",
          captionEn: "Access blocked apps at top speed or unlock geo-restricted AI services.",
        },
      ],
      submodes: [
        {
          nameFa: "۱. MASQUE روی HTTP/2 (TCP) — پایدارترین روی موبایل",
          nameEn: "1. MASQUE over HTTP/2 (TCP)",
          tagFa: "IP ایران • بسیار پایدار",
          tagEn: "Iran IP • High Stability",
          descFa:
            "• چیه؟ ترافیک را روی بستر TCP دقیقاً شبیه باز کردن یک سایت HTTPS معمولی رد می‌کند.\n• مزیت: روی ایرانسل و همراه‌اول (که UDP را شدیداً محدود می‌کنند) خیلی راحت‌تر و پایدارتر وصل می‌شود و سرعت عالی برای اینستاگرام، تلگرام و یوتیوب دارد.\n• عیب واقعی: چون خروجی روی لبه کلودفلر است، سایت‌ها معمولاً آی‌پی شما را «ایران» تشخیص می‌دهند؛ بنابراین Gemini، ChatGPT، Claude و سرویس‌های تحریمی را باز نمی‌کند!",
          descEn:
            "Disguises traffic as standard HTTPS over TCP. Very stable on strict mobile carriers (great for Instagram/Telegram/YouTube), but exit IP usually geolocates to Iran—so it does NOT unlock Gemini, ChatGPT, or Spotify.",
          whenFa: "بهترین انتخاب روزمره روی ایرانسل و همراه‌اول برای تلگرام، اینستاگرام و یوتیوب.",
          whenEn: "Best daily mobile mode for Telegram, Instagram & YouTube.",
        },
        {
          nameFa: "۲. MASQUE روی HTTP/3 (QUIC / UDP) — سریع‌تر روی وای‌فای",
          nameEn: "2. MASQUE over HTTP/3 (QUIC / UDP)",
          tagFa: "IP ایران • سرعت بیشتر",
          tagEn: "Iran IP • Faster on Wi-Fi",
          descFa:
            "• چه فرقی با HTTP/2 دارد؟ به جای TCP از UDP (پروتکل QUIC) استفاده می‌کند؛ پس روی اینترنت خانگی، فیبر و وای‌فای سرعت دانلود بیشتر و تأخیر (پینگ) کمتری نسبت به HTTP/2 دارد.\n• عیب واقعی: اولاً مثل HTTP/2 آی‌پی معمولاً ایران می‌ماند (جمنای و ChatGPT باز نمی‌شوند)؛ دوماً در زمان اختلال، اپراتورهای موبایل UDP را زودتر از TCP می‌بندند.",
          descEn:
            "Uses UDP/QUIC instead of TCP for higher speed and lower latency on clean Wi-Fi/broadband. Same Iran-geo IP limitation as HTTP/2, and mobile carriers throttle UDP more aggressively.",
          whenFa: "روی وای‌فای و اینترنت خانگی اول HTTP/3 را تست کنید؛ اگر قطع شد بروید روی HTTP/2.",
          whenEn: "Try HTTP/3 on home Wi-Fi first; drop to HTTP/2 if UDP is throttled.",
        },
        {
          nameFa: "۳. WireGuard (WARP مستقیم) — سبک‌ترین پروتکل",
          nameEn: "3. WireGuard (Direct WARP)",
          tagFa: "IP ایران • فوق‌العاده سبک",
          tagEn: "Iran IP • Ultra-Light",
          descFa:
            "• چیه؟ پروتکل فوق‌العاده سبک روی UDP با کمترین مصرف باتری و بالاترین سرعت خام.\n• عیب واقعی: در شرایط اختلال شدید خیلی زودتر از MASQUE توسط فایروال شناسایی و مسدود می‌شود و مثل دو حالت بالا معمولاً آی‌پی ایران می‌دهد (برای رفع تحریم AI نیست).",
          descEn:
            "Lightest UDP tunnel with lowest battery usage and high raw throughput, but easiest for strict ISPs to block and still exits with an Iran-geo Cloudflare IP.",
          whenFa: "وقتی روی وای‌فای آزاد هستید و دنبال بیشترین سرعت و کمترین مصرف باتری برای یوتیوب/تلگرامید.",
          whenEn: "Great on unthrottled Wi-Fi for battery efficiency and raw speed.",
        },
        {
          nameFa: "۴. تونل‌های دوتایی: WG over MASQUE (--gool)، --mim و --gool-classic",
          nameEn: "4. Double-Hop: WG over MASQUE (--gool), --mim & --gool-classic",
          tagFa: "IP خارجی واقعی! • رفع تحریم",
          tagEn: "Real Foreign IP • Unlocks AI",
          descFa:
            "• چه فرقی با حالت تکی دارد؟ یک تونل دوم داخل تونل اول می‌سازد تا خروجی شما از لبه ایران رد شود و یک **آی‌پی واقعی خارجی** بگیرید!\n• مزیت: برخلاف MASQUE تکی، این حالت سایت‌های تحریمی و هوش مصنوعی را هم باز می‌کند و مقاومت بالایی در اختلال دارد.\n• عیب واقعی: چون مسیر دو مرحله‌ای می‌شود، پینگ کمی بالاتر و حداکثر سرعت کمی پایین‌تر از MASQUE تکی است.",
          descEn:
            "Nests a second tunnel inside the first (WG over MASQUE --gool, MASQUE-in-MASQUE --mim, WARP-in-WARP --gool-classic) to give you a real non-Iran exit IP. Unlocks sanctioned sites at the cost of slightly higher ping.",
          whenFa: "وقتی می‌خواهید داخل AETHER بدون سایفون، آی‌پی غیرایرانی بگیرید و سرعت بهتری نسبت به سایفون داشته باشید.",
          whenEn: "Best AETHER mode when you need a foreign IP faster than Psiphon.",
        },
        {
          nameFa: "۵. MASQUE (HTTP/2 یا HTTP/3) + زنجیره سایفون (Psiphon Chain)",
          nameEn: "5. MASQUE (H2/H3) + Psiphon Chain (6 Modes + 8 CDNs)",
          tagFa: "انتخاب کشور • بازکننده Gemini",
          tagEn: "Pick Country • Unlocks Gemini",
          descFa:
            "• دقیقاً چیکار می‌کند؟ اگر آخر MASQUE HTTP/2 زنجیره سایفون را وصل کنید، لایه اول (MASQUE HTTP/2) فیلترینگ سخت ایرانسل/همراه‌اول را سوراخ می‌کند و لایه دوم (Psiphon با ۶ حالت و ۸ مجموعه CDN مثل Akamai، Fastly، Cloudflare، CloudFront و...) آی‌پی شما را به **کشور دلخواه** (آلمان، هلند، آمریکا، انگلیس...) تغییر می‌دهد!\n• مزیت: حتی وقتی سایفون تکی وصل نمی‌شود این ترکیب وصل می‌شود و Gemini، ChatGPT، اسپاتیفای و سایت‌های حساس به کشور را باز می‌کند.\n• عیب واقعی: سرعت آن به خاطر محدودیت سرورهای رایگان سایفون از MASQUE تکی و مخصوصاً از Firefox VPN پایین‌تر است و برای بازی آنلاین مناسب نیست.",
          descEn:
            "MASQUE HTTP/2 punches through strict ISP blocks while Psiphon (6 modes + 8 CDN sets) changes your exit IP to your chosen country (DE/NL/US/UK), unlocking Gemini, ChatGPT & Spotify. Trade-off: lower speed and higher ping than Firefox VPN.",
          whenFa: "وقتی به IP یک کشور خاص نیاز دارید یا Firefox VPN در دسترس نیست.",
          whenEn: "Use when you need a specific country exit IP or backup for AI sites.",
        },
        {
          nameFa: "۶. شبکه Tor (با پل obfs4) و تنظیمات ضدDPI (Noize / Fragment / ECH)",
          nameEn: "6. Tor (obfs4 Bridges) & Anti-DPI (Noize, Fragment, ECH)",
          tagFa: "ناشناسی + سلاح ضد اختلال",
          tagEn: "Privacy & Anti-DPI",
          descFa:
            "• Tor + obfs4: ترافیک را از ۳ کشور مختلف رد می‌کند (بالاترین ناشناسی؛ اما سرعت خیلی کم، فقط برای وب متنی و کارهای امنیتی).\n• Noize (از Light تا Aggressive): بسته‌های فریبنده می‌فرستد تا بازرس شبکه (DPI) گیج شود.\n• Fragment و ECH: نام سایت (SNI) را خرد یا رمزنگاری می‌کند تا فیلترینگ نتواند آن را بخواند.\n• TLS Fingerprint: ظاهر اتصال را شبیه Chrome/Firefox/Safari/iOS می‌کند.\n• Scan Mode (Turbo تا Ironclad): عمق جستجوی آی‌پی تمیز را تنظیم می‌کند.",
          descEn:
            "Tor (3 encrypted hops, very slow, max privacy) + Anti-DPI switches: Noize injects decoy packets, Fragment/ECH hide SNI headers, TLS Fingerprint mimics real browsers, and Scan Mode (Turbo to Ironclad) controls IP scan depth.",
          whenFa: "اگر MASQUE وصل نشد، Noize را روی Balanced یا GFW و Fragment را روشن کنید.",
          whenEn: "If MASQUE stalls, set Noize to Balanced/GFW and enable Fragment.",
        },
      ],
      prosFa: [
        "۱۰۰٪ رایگان و بدون نیاز به ساخت اکانت یا خرید سرور",
        "حالت‌های تکی (MASQUE H2/H3) سرعت بالا برای تلگرام، اینستاگرام و یوتیوب دارند",
        "با تونل دوتایی (--gool) یا زنجیره Psiphon می‌توانید آی‌پی خارجی و کشور دلخواه بگیرید",
      ],
      consFa: [
        "حالت‌های تکی (MASQUE و WireGuard) معمولاً IP ایران می‌دهند و Gemini / ChatGPT / Spotify را باز نمی‌کنند!",
        "در حالت زنجیره سایفون، سرعت نسبت به Firefox VPN و سرور شخصی کمتر است",
      ],
      stepsFa: [
        "وارد تب AETHER شوید. برای تلگرام و اینستاگرام روی موبایل، پروتکل را روی MASQUE (HTTP/2) بگذارید.",
        "اگر روی وای‌فای هستید، MASQUE (HTTP/3) یا WireGuard را برای سرعت بیشتر امتحان کنید.",
        "اگر نیاز به IP خارجی (برای Gemini یا ChatGPT) دارید، یا بروید تب Firefox VPN، یا اینجا WG over MASQUE (--gool) / زنجیره Psiphon را روشن کنید.",
        "اگر اتصال گیر کرد، در تنظیمات پیشرفته AETHER گزینه Noize (Balanced/GFW) و Fragment را فعال کنید.",
      ],
      tipFa:
        "حقیقت ساده: اگر هدفتان هم سرعت بالا و هم باز کردن Gemini و ChatGPT است، تب «Firefox VPN» تقریباً همیشه از زنجیره سایفون خیلی سریع‌تر و بهتر جواب می‌دهد!",
      tipEn:
        "Honest tip: If you want BOTH high speed and unlocked Gemini/ChatGPT/Claude, Firefox VPN is almost always much faster than Psiphon Chain.",
    },

    firefox: {
      app: "pnifox",
      pillFa: "Firefox VPN",
      pillEn: "Firefox VPN",
      titleFa: "Firefox VPN (موزیلا) — فعلاً نامحدود، بسیار سریع و بازکننده Gemini/ChatGPT",
      titleEn: "Firefox VPN (Mozilla) — Currently Unlimited, Blazing Fast & Clean Foreign IP",
      tagFa: "سطح ۱ • فعلاً نامحدود و رایگان!",
      tagEn: "Tier 1 • Currently Unlimited!",
      bestForFa:
        "مناسب برای: سریع‌ترین اینترنت آزاد رایگان با IP تمیز خارجی — Gemini، ChatGPT، Claude، YouTube 4K، تلگرام، اینستاگرام و Spotify بدون کپچای آزاردهنده!",
      bestForEn:
        "Best for: Fastest free VPN speed with a clean foreign Fastly IP — unlocks Gemini, ChatGPT, Claude, YouTube 4K, Telegram & Spotify with minimal captchas.",
      descFa:
        "این یکی از بهترین و سریع‌ترین موتورهای pnifox است! از سرورهای فوق‌العاده پرسرعت شرکت Fastly (زیرساخت سرویس VPN رایگان مرورگر فایرفاکس) استفاده می‌کند. موزیلا به تازگی سقف ۵۰ گیگابایت ماهانه را برداشته و تا ۳۱ ژانویه ۲۰۲۷ کاملاً **نامحدود و رایگان** کرده است (و حتی اگر بعداً سقف ۵۰ گیگ برگردد، در pnifox می‌توانید چند حساب موزیلا اضافه کنید تا خودکار بینشان بچرخد).",
      descEn:
        "One of the fastest free engines in pnifox, powered by Mozilla's Fastly HTTP/2 & HTTP/3 network. Mozilla recently lifted the 50 GB monthly cap completely through January 31, 2027 (unlimited free data!), and pnifox also supports multi-account rotation.",
      whenFa:
        "چه زمانی بهترین انتخاب است؟ تقریباً همیشه برای وب‌گردی، یوتیوب 4K، هوش مصنوعی (جمنای، ChatGPT، کلود)، اسپاتیفای و تلگرام! سرعتش به‌مراتب از سایفون و بسیاری از حالت‌های AETHER بالاتر است. فقط یادتان باشد برای پورت‌های وب (80/443/8080/8443) است و برای بازی آنلاین با پورت خاص یا SSH (پورت 22) ساخته نشده.",
      whenEn:
        "Best everyday choice for 4K YouTube, Gemini/ChatGPT/Claude, Telegram, and Spotify—far faster than Psiphon. Just note its port limit: web/app ports (80/443/8080/8443), not SSH/22 or custom-port gaming.",
      meters: [
        { fa: "سرعت (خیلی سریع‌تر از سایفون)", en: "Speed (Fastly Edge)", val: 96 },
        { fa: "باز کردن Gemini / ChatGPT", en: "Unlocks AI & Sanctions", val: 98 },
        { fa: "حجم فعلی (نامحدود تا ژانویه ۲۰۲۷)", en: "Current Data (Unlimited)", val: 100 },
      ],
      flowSteps: [
        {
          icon: "📧",
          titleFa: "ساخت حساب رایگان موزیلا",
          titleEn: "Create Free Mozilla Account",
          subFa: "نکته مهم برای ثبت‌نام با Gmail",
          subEn: "Set a password if using Gmail",
          captionFa: "با یک ایمیل رایگان در accounts.firefox.com حساب می‌سازید (اگر با گوگل/جیمیل وارد شدید، حتماً در Settings یک رمز عبور بسازید).",
          captionEn: "Sign up free at accounts.firefox.com (if you use Continue with Google, create a password under Security -> Password).",
        },
        {
          icon: "🌉",
          titleFa: "حالت ایرانسل (پل خودکار Aether)",
          titleEn: "Irancell Auto Aether Bridge",
          subFa: "بدون نیاز به سایت یا رله خارجی",
          subEn: "Zero external relay needed",
          captionFa: "اگر روی ایرانسل هستید و مستقیم وصل نمی‌شود، فقط این کلید را روشن کنید تا pnifox خودکار از پل داخلی Aether ردش کند!",
          captionEn: "If Irancell blocks Fastly directly, toggle this ON so pnifox tunnels it automatically through its built-in Aether bridge.",
        },
        {
          icon: "⚡",
          titleFa: "سرورهای پرسرعت Fastly",
          titleEn: "Fastly Global Edge (H3/H2)",
          subFa: "تست پینگ زنده کشورها",
          subEn: "Live country ping selector",
          captionFa: "تست پینگ زنده می‌گیرید و سریع‌ترین کشور (مثلاً آلمان، هلند، فرانسه یا آمریکا) را روی HTTP/2 یا HTTP/3 انتخاب می‌کنید.",
          captionEn: "Ping all available countries live and connect via HTTP/2 or HTTP/3.",
        },
        {
          icon: "🚀",
          titleFa: "اینترنت فوق‌سریع + IP تمیز خارجی",
          titleEn: "Fast Web + Clean Foreign IP",
          subFa: "جمنای، ChatGPT، یوتیوب 4K",
          subEn: "Gemini, ChatGPT & 4K Video",
          captionFa: "با سرعت بالا و آی‌پی خارجی تمیز (حتی در حالت پل ایرانسل!) همه ابزارهای AI و سایت‌ها باز می‌شوند.",
          captionEn: "Enjoy high-speed 4K streaming and unlocked AI platforms—even when using the Irancell bridge.",
        },
      ],
      submodes: [
        {
          nameFa: "چطور حساب موزیلا بسازیم و وارد pnifox شویم؟ (نکته حیاتی جیمیل!)",
          nameEn: "How to Create a Mozilla Account & Sign In (Crucial Gmail Tip!)",
          tagFa: "آموزش قدم‌به‌قدم",
          tagEn: "Step-by-Step",
          descFa:
            "۱) داخل تب Firefox VPN روی دکمه «ساخت حساب / Create Account» بزنید تا صفحه accounts.firefox.com باز شود (اگر فیلتر بود ۳۰ ثانیه AETHER را روشن کنید).\n۲) نکته بسیار مهم: اگر با دکمه «Continue with Google (جیمیل)» ثبت‌نام کردید، حسابتان هنوز رمز اختصاصی موزیلا ندارد! حتماً در مرورگر وارد accounts.firefox.com/settings شوید، در بخش Security یک رمز عبور (Password) بسازید.\n۳) برگردید داخل pnifox و ایمیل + رمز را بزنید (کد تایید ایمیل، Unblock Code یا کپچا داخل خود برنامه پشتیبانی می‌شود).\n۴) اگر سیستم ضدربات Fastly به ورود مستقیم گیر داد، دکمه «ورود جایگزین از طریق پنل مرورگر / Browser Fallback» را بزنید تا در مرورگر لاگین کنید و خودکار تحویل pnifox بدهد.",
          descEn:
            "1) Tap 'Create Account' (accounts.firefox.com).\n2) Crucial: If you sign up with Google/Gmail, open accounts.firefox.com/settings -> Security and set a Mozilla password first!\n3) Sign in inside pnifox (handles email codes, Unblock codes, TOTP & CAPTCHA).\n4) If Fastly bot-check blocks direct login, tap 'Fallback: Sign In via Local Browser Panel'.",
          whenFa: "فقط یک بار انجام می‌دهید و بعدش همیشه با یک کلیک وصل می‌شوید.",
          whenEn: "One-time setup; connects with one tap afterward.",
        },
        {
          nameFa: "حالت ایرانسل و خطوط محدود (پل خودکار Aether Bridge)",
          nameEn: "Irancell & Restricted ISP Mode (Auto Aether Bridge)",
          tagFa: "راه‌حل قطعی ایرانسل",
          tagEn: "Irancell Fix",
          descFa:
            "• مشکل چیه؟ اپراتور ایرانسل (و بعضی خطوط دیگر) دسترسی مستقیم به سرورهای Fastly را می‌بندند؛ پس وقتی تست پینگ کشورها را می‌زنید هیچ کشوری جواب نمی‌دهد.\n• راه‌حل داخل pnifox: بدون نیاز به ساخت سایت، Cloudflare Worker یا رله خارجی، فقط کلید «حالت ایرانسل و خطوط محدود (پل خودکار Aether)» را روشن کنید! pnifox خودکار ترافیک فایرفاکس را از تونل داخلی Aether رد می‌کند و با **همان IP تمیز خارجی موزیلا** بیرون می‌آید (پس جمنای و ChatGPT همچنان کامل باز می‌شوند!).",
          descEn:
            "Irancell blocks direct Fastly connections (country pings time out). Turning ON 'Irancell & Restricted ISP Mode (Auto Aether Bridge)' needs NO external relay: pnifox tunnels Firefox VPN through its built-in Aether bridge while keeping Mozilla's clean foreign IP so Gemini & ChatGPT stay unlocked!",
          whenFa: "هر وقت روی ایرانسل یا نت محدود دیدید پینگ کشورها جواب نمی‌دهد، این کلید را روشن کنید.",
          whenEn: "Flip this ON immediately if country pings fail on Irancell or restricted lines.",
        },
        {
          nameFa: "حجم واقعی و شفاف (نامحدود فعلی + چرخش چنداکانته)",
          nameEn: "Honest Data Quota (Currently Unlimited + Multi-Account)",
          tagFa: "بدون دروغ!",
          tagEn: "Up-to-Date",
          descFa:
            "• قبلاً محدودیت هر حساب رایگان ۵۰ گیگ در ماه بود؛ اما موزیلا از ۱۰ نوامبر ۲۰۲۶ تا ۳۱ ژانویه ۲۰۲۷ سقف حجم را کاملاً برداشته و فعلاً **نامحدود** است!\n• در pnifox می‌توانید چند حساب موزیلا هم اضافه کنید تا اگر بعد از ژانویه ۲۰۲۷ دوباره سقف ۵۰ گیگ برگشت، به محض پر شدن یکی خودکار روی حساب بعدی برود.",
          descEn:
            "Mozilla originally capped it at 50 GB/mo, then uncapped it to UNLIMITED from Nov 10, 2026 through Jan 31, 2027. pnifox also lets you add multiple accounts for automatic rotation if the cap returns later.",
          whenFa: "همین الان بدون نگرانی از حجم، از سرعت بالایش لذت ببرید.",
          whenEn: "Enjoy unlimited high-speed data right now.",
        },
        {
          nameFa: "پروتکل‌ها (HTTP/3 vs HTTP/2 vs HTTP/1.1) + آی‌پی تمیز Fastly",
          nameEn: "Transports (H3 / H2 / H1.1) & Optional Clean Fastly Edge IP",
          tagFa: "تنظیم سرعت و پورت‌ها",
          tagEn: "Fine-Tuning",
          descFa:
            "• HTTP/3 (UDP): سریع‌ترین حالت روی وای‌فای و اینترنت بدون محدودیت UDP.\n• HTTP/2 (TCP): پایدارترین حالت روی اینترنت همراه و خطوط حساس.\n• HTTP/1.1: حالت ساده پشتیبان.\n• Clean Fastly Edge IP: در حالت عادی خالی بگذارید؛ فقط اگر خودتان IP تمیز Fastly پیدا کرده‌اید وارد کنید.\n• محدودیت واقعی پورت‌ها: فقط پورت‌های وب و اپ‌ها (80، 443، 8080، 8443)؛ برای SSH (پورت 22) یا بازی‌های با پورت اختصاصی از سرور شخصی یا بهینه‌ساز گیمینگ استفاده کنید.",
          descEn:
            "HTTP/3 (fastest on open Wi-Fi), HTTP/2 (most stable on mobile), HTTP/1.1 (fallback). Optional Clean Fastly Edge IP overrides default servers. Real limitation: web/app ports (80/443/8080/8443) only—not for SSH/22 or custom-port gaming.",
          whenFa: "بهترین پیش‌فرض HTTP/2 است؛ روی وای‌فای خوب حتماً HTTP/3 را برای سرعت انفجاری تست کنید.",
          whenEn: "Use HTTP/2 by default, or HTTP/3 on clean Wi-Fi for max speed.",
        },
      ],
      prosFa: [
        "سرعت بسیار بالا (روی زیرساخت جهانی Fastly — خیلی سریع‌تر از سایفون و اکثر VPNهای رایگان)",
        "فعلاً کاملاً نامحدود و رایگان (حداقل تا ۳۱ ژانویه ۲۰۲۷) بدون تبلیغات و فروش دیتا",
        "آی‌پی خارجی بسیار تمیز: Gemini، ChatGPT، Claude، Spotify، تلگرام و یوتیوب 4K را بی‌دردسر باز می‌کند",
        "دارای «حالت ایرانسل (پل خودکار Aether)» داخلی بدون نیاز به ساخت رله خارجی",
      ],
      consFa: [
        "محدودیت پورت: مخصوص وب، استریم و اپ‌ها (پورت‌های 80/443/8080/8443) است و برای SSH/22 یا بازی‌های با پورت غیرمعمول نیست",
        "بار اول نیاز به ساخت یک حساب رایگان موزیلا دارد (و اگر با جیمیل ساختید باید در تنظیماتش رمز بسازید)",
      ],
      stepsFa: [
        "وارد تب Firefox VPN شوید. اگر حساب ندارید روی «ساخت حساب» بزنید (برای ثبت‌نام با جیمیل، از accounts.firefox.com/settings رمز عبور بسازید).",
        "ایمیل و رمز موزیلا را وارد کنید (اگر Fastly گیر داد، از دکمه «ورود جایگزین از طریق پنل مرورگر» استفاده کنید).",
        "اگر روی ایرانسل هستید یا تست پینگ کشورها جواب نداد، کلید «حالت ایرانسل (پل خودکار Aether)» را روشن کنید.",
        "پینگ کشورها را بگیرید، کشوری با کمترین پینگ را انتخاب کنید، روی HTTP/2 یا HTTP/3 بگذارید و متصل شوید!",
      ],
      tipFa:
        "نکته طلایی: اگر دنبال یک فیلترشکن رایگان برای کار روزانه، یوتیوب 4K و هوش مصنوعی (Gemini / ChatGPT) هستید، ۵ دقیقه وقت بگذارید و حساب موزیلا را بسازید—سرعت و کیفیتش واقعاً با بقیه روش‌های رایگان قابل مقایسه نیست!",
      tipEn:
        "Pro Tip: Taking 2 minutes to sign in with a free Mozilla account unlocks by far the fastest, cleanest free AI & 4K streaming mode in pnifox.",
    },

    gaming: {
      app: "pnifox",
      pillFa: "بهینه‌ساز گیمینگ",
      pillEn: "Gaming Optimizer",
      titleFa: "بهینه‌ساز گیمینگ — رفع تحریم بازی‌ها (PC، موبایل، PS5 و Xbox) با کمترین پینگ",
      titleEn: "Gaming Optimizer — Unlock Games (PC, Mobile, PS5 & Xbox) with Minimal Ping",
      tagFa: "مخصوص گیمرها • پینگ واقعی",
      tagEn: "For Gamers • Real Ping",
      bestForFa: "مناسب برای: ولورانت، کالاف دیوتی/وارزون، EA FC، فورتنایت، پابجی، استیم، PS5 و Xbox بدون بالا رفتن پینگ.",
      bestForEn: "Best for: Valorant, Warzone, EA FC, Fortnite, PUBG, Steam, PS5, and Xbox with minimal latency.",
      descFa:
        "فیلترشکن‌های معمولی چون کل اینترنت بازی را از سرور خارجی رد می‌کنند، پینگ را خراب می‌کنند. بهینه‌ساز گیمینگ pnifox چهار روش تخصصی دارد (از DNS ضدتحریم با ۰ میلی‌ثانیه افزایش پینگ تا WARP مخصوص بازی) و پینگ واقعی (1x RTT)، جیتر (نوسان) و پکت‌لاس را بدون عددسازی دروغین نشان می‌دهد.",
      descEn:
        "Regular VPNs add extra latency to online games. pnifox Gaming Optimizer gives you 4 specialized modes—from 0ms Anti-Sanction DNS to low-MTU Gaming WARP—plus honest 1x RTT, jitter, and packet-loss telemetry.",
      whenFa:
        "قانون طلایی گیمرها: اگر بازی فقط «تحریم» است (مثل EA FC، وارزون یا Battle.net)، همیشه اول حالت DNS ضدتحریم را بزنید چون ۰ میلی‌ثانیه پینگ اضافه می‌کند. اگر بازی «فیلتر» است یا پکت‌لاس دارید، سراغ Local DPI یا AETHER UDP بروید.",
      whenEn:
        "Rule of thumb: Start with Anti-Sanction DNS for geo-blocked games (0ms extra ping). Use Local DPI Desync or AETHER UDP QUIC if your ISP throttles the game servers directly.",
      meters: [
        { fa: "کاهش پینگ", en: "Low Ping", val: 97 },
        { fa: "رفع تحریم بازی", en: "Anti-Sanction", val: 95 },
        { fa: "ثبات (بدون پکت‌لاس)", en: "Stability", val: 91 },
      ],
      flowSteps: [
        {
          icon: "🎮",
          titleFa: "اجرای بازی (PC / موبایل / PS5)",
          titleEn: "Launch Game (PC/Mobile/Console)",
          subFa: "شروع اتصال به سرور بازی",
          subEn: "Game connects to match server",
          captionFa: "بازی شما می‌خواهد به سرورهای EA، Riot یا Activision وصل شود که معمولاً با خطای تحریم یا تایم‌اوت مواجه می‌شود.",
          captionEn: "Your game attempts to authenticate with Riot, EA, or Activision servers.",
        },
        {
          icon: "🕵️",
          titleFa: "تشخیص هوشمند DNS Spy",
          titleEn: "DNS Spy Verification",
          subFa: "تفاوت سبز (ضدتحریم) و زرد",
          subEn: "Green (Unlock) vs Amber (Raw)",
          captionFa: "ابزار DNS Spy چک می‌کند آیا DNS انتخابی واقعاً تحریم را باز می‌کند (نشان سبز ✓) یا فقط پینگ خام دارد (نشان زرد).",
          captionEn: "DNS Spy verifies whether a resolver actually unlocks sanctions (Green ✓) vs raw ping only (Amber).",
        },
        {
          icon: "🚀",
          titleFa: "مسیر مستقیم یا تونل سبک",
          titleEn: "0ms DNS or Gaming Tunnel",
          subFa: "عبور بدون افت سرعت",
          subEn: "Lowest-latency route",
          captionFa: "ترافیک بازی با کمترین تأخیر ممکن (با MTU بهینه ۱۳۸۰ در حالت WARP) به سرور بازی می‌رسد.",
          captionEn: "Game packets travel via direct 0ms DNS routing or optimized MTU 1380 gaming tunnel.",
        },
        {
          icon: "🏆",
          titleFa: "لابی باز + پینگ پایدار",
          titleEn: "Smooth Match & Real Telemetry",
          subFa: "نمایش زنده Ping / Jitter / Loss",
          subEn: "Live Ping / Jitter / Loss",
          captionFa: "وارد بازی می‌شوید و روی صفحه عدد واقعی پینگ، جیتر و پکت‌لاس را بدون عددسازی دروغین می‌بینید!",
          captionEn: "Play with live honest RTT, jitter, and packet-loss stats.",
        },
      ],
      submodes: [
        {
          nameFa: "۱. حالت DNS ضدتحریم (DNS_ANTI_SANCTION)",
          nameEn: "1. Anti-Sanction DNS (0ms Extra Ping)",
          tagFa: "۰ میلی‌ثانیه تأخیر اضافه",
          tagEn: "0ms Overhead",
          descFa:
            "شامل DNSهای معتبر الکترو، رادار گیم، ۴۰۳، شکن و بگذر. ترافیک بازی اصلاً از فیلترشکن رد نمی‌شود و فقط مرحله ورود و تحریم را باز می‌کند؛ پس پینگ دقیقاً همان پینگ اصلی اینترنت شما می‌ماند.",
          descEn:
            "Uses Electro, Radar, 403, Shecan, or Begzar to bypass geo-sanctions without proxying game packets, adding 0ms extra ping.",
          whenFa: "اولین انتخاب برای وارزون، ولورانت، EA FC، استیم و کنسول‌ها.",
          whenEn: "First choice for Warzone, Valorant, EA FC, Steam & consoles.",
        },
        {
          nameFa: "۲. حالت ضدDPI محلی (LOCAL_DPI_DESYNC)",
          nameEn: "2. Local DPI Desync (TCP SNI Split)",
          tagFa: "بدون سرور خارجی",
          tagEn: "No Remote Server",
          descFa:
            "روی خود دستگاه شما، بسته‌های اولیه اتصال (SNI) را طوری تکه‌تکه می‌کند که فایروال اپراتور نتواند اتصال بازی یا دیسکورد را قطع کند؛ آن هم بدون اینکه ترافیک از کشور دیگری رد شود!",
          descEn:
            "Splits initial TCP SNI handshakes locally on your device so ISP DPI cannot drop game or Discord connections, with zero remote proxy hop.",
          whenFa: "وقتی بازی یا دیسکورد به خاطر اختلال DPI وسط لود گیر می‌کند ولی پینگ اصلی‌تان خوب است.",
          whenEn: "Use when games or Discord stall on handshake due to ISP DPI.",
        },
        {
          nameFa: "۳. حالت WARP گیمینگ (AETHER_UDP_QUIC)",
          nameEn: "3. Gaming WARP (AETHER UDP QUIC)",
          tagFa: "سوییچ خودکار H3→H2",
          tagEn: "Auto H3→H2 Failover",
          descFa:
            "تونل اختصاصی گیمینگ با اندازه بسته بهینه (MTU 1380) برای جلوگیری از تکه‌شدن بسته‌های بازی. اگر اپراتور وسط بازی UDP را مختل کند، بعد از ۱۵ ثانیه خودکار از HTTP/3 به HTTP/2 سوییچ می‌کند تا دیسکانکت نشوید.",
          descEn:
            "Tuned MTU 1380 gaming tunnel with automatic 15-second HTTP/3 to HTTP/2 failover if your carrier throttles UDP mid-session.",
          whenFa: "وقتی DNS تنها جواب نمی‌دهد و بازی حتماً به تغییر IP کامل نیاز دارد.",
          whenEn: "Use when a game requires full IP tunneling instead of DNS only.",
        },
        {
          nameFa: "۴. حالت سرور گیمینگ شخصی (CUSTOM_SERVER)",
          nameEn: "4. Custom Gaming Server",
          tagFa: "WG / Hy2 / TUIC / VLESS",
          tagEn: "Pro Gamers",
          descFa:
            "اگر سرور گیمینگ شخصی (WireGuard، Hysteria2، TUIC یا VLESS) دارید، اینجا مستقیم با تنظیمات بهینه گیمینگ و عبور مستقیم بازی‌های ایرانی اجرا می‌شود.",
          descEn: "Run your own WireGuard, Hysteria2, TUIC, or VLESS gaming server with optimized UDP routing.",
          whenFa: "برای گیمرهای حرفه‌ای که سرور اختصاصی کم‌پینگ (مثل آلمان یا ترکیه) دارند.",
          whenEn: "Best if you own a dedicated low-ping gaming server.",
        },
        {
          nameFa: "تشخیص هوشمند DNS Spy (فرق رنگ سبز ✓ و زرد چیه؟)",
          nameEn: "DNS Spy: Green ✓ vs Amber Indicator",
          tagFa: "مهم! بخوانید",
          tagEn: "Important",
          descFa:
            "• رنگ سبز ✓: یعنی این DNS واقعاً تحریم بازی‌ها (مثل EA و Battle.net) را باز می‌کند.\n• رنگ زرد (مثل 1.1.1.1 یا 8.8.8.8): یعنی فقط سرعت پاسخگویی سریع دارد اما تحریم بازی‌ها را باز نمی‌کند!",
          descEn:
            "• Green ✓: Verified to unlock game sanctions (Battle.net, EA, etc.).\n• Amber (e.g. 1.1.1.1): Fast raw ping only—does NOT bypass sanctions.",
          whenFa: "برای رفع تحریم بازی حتماً DNSهایی را انتخاب کنید که نشان سبز دارند.",
          whenEn: "Always pick a Green ✓ resolver when unlocking sanctioned games.",
        },
        {
          nameFa: "اتصال روی PS5 و Xbox (دو روش: DNS مستقیم یا Allow LAN)",
          nameEn: "PS5 & Xbox Setup (Direct DNS or Allow LAN Proxy)",
          tagFa: "مخصوص کنسول",
          tagEn: "Consoles",
          descFa:
            "• روش ۱ (آنلاین بازی کردن با پینگ ۰): بهترین DNS سبز را که در pnifox تست کردید مستقیم در تنظیمات Network کنسول (Primary/Secondary DNS) وارد کنید.\n• روش ۲ (دانلود بازی تحریمی و رفع فیلتر کامل): در pnifox گزینه Allow LAN را بزنید و IP/Port را در بخش Proxy Server کنسول وارد کنید (آموزش دقیقش در تب «اتصال PS5 و آیفون» هست!).",
          descEn:
            "Method 1 (0ms online play): Enter the winning Green DNS directly in PS5/Xbox Network DNS settings. Method 2 (full unblock/downloads): Enable Allow LAN in pnifox and set Proxy Server on your console.",
          whenFa: "برای جزئیات کامل مسیر منوی PS5 و Xbox، تب «اتصال PS5، آیفون و ابزارها» را ببینید.",
          whenEn: "See the 'PS5, iPhone & Tools' tab for exact console menu paths.",
        },
      ],
      prosFa: [
        "نمایش پینگ واقعی (1x RTT)، جیتر و پکت‌لاس بدون عددهای نمایشی دروغین",
        "حالت DNS ضدتحریم بدون ذره‌ای افزایش پینگ",
        "سوییچ خودکار HTTP/3 به HTTP/2 در صورت اختلال ناگهانی UDP",
      ],
      consFa: [
        "حالت DNS ضدتحریم فقط تحریم بازی را باز می‌کند و برای سایت‌های فیلترشده مثل یوتیوب/تلگرام باید از حالت VPN استفاده کنید",
      ],
      stepsFa: [
        "وارد بخش «بهینه‌ساز گیمینگ» در pnifox شوید.",
        "اگر بازی فقط تحریم است، حالت DNS ضدتحریم را بزنید و یک DNS با تیک سبز (مثل الکترو یا رادار) انتخاب کنید.",
        "اگر بازی فیلتر است یا لاگین نمی‌شود، حالت AETHER UDP یا Local DPI را تست کنید.",
        "روی تست پینگ بزنید تا عدد واقعی Ping، Jitter و Packet Loss را ببینید و وارد بازی شوید.",
      ],
      tipFa:
        "نکته طلایی: روی ویندوز و لینوکس، برای اینکه کل بازی (نه فقط مرورگر) از بهینه‌ساز استفاده کند، حتماً حالت WinTUN / Linux TUN را روشن نگه دارید.",
      tipEn:
        "Pro Tip: On Windows and Linux, keep TUN mode enabled so full game executables (not just browsers) route through the optimizer.",
    },

    personal: {
      app: "pnifox",
      pillFa: "سرور شخصی",
      pillEn: "Personal Servers",
      titleFa: "سرورهای شخصی (Xray-core و Sing-box) — حداکثر سرعت",
      titleEn: "Personal Servers (Xray-core & Sing-box) — Max Speed",
      tagFa: "پرسرعت‌ترین • VLESS / Hy2",
      tagEn: "Fastest • VLESS / Hy2",
      bestForFa: "مناسب برای: یوتیوب 4K، دانلود فایل‌های حجیم، بازی با سرور اختصاصی، SSH/برنامه‌نویسی و زمانی که لینک کانفیگ یا سابسکریپشن خودتان را دارید.",
      bestForEn: "Best for: 4K streaming, heavy downloads, SSH/coding, and maximum speed using your own config links or subscriptions.",
      descFa:
        "اگر خودتان کانفیگ (مثل VLESS Reality، VMess، Trojan، Hysteria2، WireGuard یا SSH) یا لینک سابسکریپشن دارید، دیگر نیازی به نصب اپلیکیشن‌های جانبی جداگانه نیست! pnifox هر دو هسته محبوب Xray-core و Sing-box را داخلی دارد و با یک اسکن QR یا کپی از کلیپ‌بورد وصل می‌شود.",
      descEn:
        "If you already have configs (VLESS Reality, VMess, Trojan, Hysteria2, WireGuard, SSH) or subscription links, pnifox bundles both Xray-core and Sing-box natively so you don't need separate V2Ray apps.",
      whenFa:
        "چه زمانی از سرور شخصی استفاده کنیم؟ هر وقت سرعت دانلود بالا، پینگ ثابت، باز بودن همه پورت‌ها (مثل SSH) و پایداری ۱۰۰٪ می‌خواهید و لینک سرور یا سابسکریپشن دارید.",
      whenEn:
        "When to use it: Whenever you have a personal config/subscription and want full port access, max throughput, and stability.",
      meters: [
        { fa: "سرعت دانلود", en: "Download Speed", val: 99 },
        { fa: "تنوع پروتکل", en: "Protocol Support", val: 98 },
        { fa: "مقاومت در اختلال", en: "Resilience", val: 95 },
      ],
      flowSteps: [
        {
          icon: "📋",
          titleFa: "ورود لینک یا QR کد",
          titleEn: "Import Link / QR / Sub",
          subFa: "کپی از کلیپ‌بورد یا اسکن",
          subEn: "Clipboard or QR scan",
          captionFa: "لینک کانفیگ یا سابسکریپشن را کپی کنید و در pnifox روی «افزودن» بزنید؛ همه سرورها خودکار اضافه می‌شوند.",
          captionEn: "Paste a config URI, subscription URL, or scan a QR code to import all servers instantly.",
        },
        {
          icon: "⚙️",
          titleFa: "انتخاب خودکار هسته",
          titleEn: "Auto Core Routing",
          subFa: "Xray-core یا Sing-box",
          subEn: "Xray-core or Sing-box",
          captionFa: "pnifox خودش تشخیص می‌دهد این کانفیگ با Xray بهتر اجرا می‌شود یا Sing-box (مثلاً Hysteria2 و TUIC با Sing-box).",
          captionEn: "pnifox automatically dispatches your profile to Xray-core or Sing-box as needed.",
        },
        {
          icon: "🇮🇷",
          titleFa: "تفکیک سایت‌های ایرانی",
          titleEn: "Smart Iran Bypass",
          subFa: "سایت بانکی و داخلی مستقیم",
          subEn: "Domestic sites go direct",
          captionFa: "سایت‌های ایرانی و بانکی مستقیم با اینترنت خودتان باز می‌شوند و فقط سایت‌های خارجی از سرور عبور می‌کنند.",
          captionEn: "Domestic and banking websites bypass the tunnel automatically without disconnecting.",
        },
        {
          icon: "🚀",
          titleFa: "اتصال با نهایت سرعت",
          titleEn: "Full-Speed Open Web",
          subFa: "پشتیبانی از Reality و Hy2",
          subEn: "Reality & Hysteria2 speed",
          captionFa: "با بالاترین سرعت ممکن و بدون محدودیت پورت به کل اینترنت آزاد متصل می‌شوید.",
          captionEn: "Enjoy full line speed for 4K video, coding, SSH, and downloads.",
        },
      ],
      submodes: [
        {
          nameFa: "VLESS + Reality (پیشنهادی برای ایران)",
          nameEn: "VLESS + Reality",
          tagFa: "ضدفیلترترین",
          tagEn: "Most Stealthy",
          descFa:
            "جدیدترین روش ضد‌فیلترینگ که اتصال شما را دقیقاً شبیه اتصال به سایت‌های معتبر جهانی (مثل مایکروسافت یا اپل) جلوه می‌دهد؛ تشخیص آن برای فایروال تقریباً غیرممکن است.",
          descEn: "Impersonates real TLS handshakes of major global websites, making DPI detection extremely difficult.",
          whenFa: "بهترین انتخاب برای اکثر سرورهای شخصی در شرایط اختلال.",
          whenEn: "Top choice for personal servers under strict filtering.",
        },
        {
          nameFa: "Hysteria2 و TUIC (پروتکل‌های فوق‌سریع UDP)",
          nameEn: "Hysteria2 & TUIC (Sing-box)",
          tagFa: "سرعت انفجاری",
          tagEn: "Blazing Speed",
          descFa:
            "این دو پروتکل روی UDP کار می‌کنند و حتی روی اینترنت‌هایی که پکت‌لاس بالا دارند، سرعت دانلود را چندین برابر می‌کنند.",
          descEn: "Modern QUIC/UDP protocols built to maintain huge download speeds even on lossy mobile links.",
          whenFa: "برای دانلود سریع و استریم وقتی UDP روی اینترنت شما باز است.",
          whenEn: "Ideal for fast downloads when UDP is not throttled.",
        },
        {
          nameFa: "VMess، Trojan، WireGuard و SSH",
          nameEn: "VMess, Trojan, WireGuard & SSH",
          tagFa: "سازگاری کامل",
          tagEn: "Full Compatibility",
          descFa:
            "پشتیبانی کامل از تمام کانفیگ‌های رایج قدیمی و جدید همراه با تست پینگ واقعی گروهی (Real Delay) تا سریع‌ترین سرور داخل سابسکریپشن را پیدا کنید.",
          descEn: "Full support for classic and modern protocols with batch real-delay testing.",
          whenFa: "هر نوع لینک سابسکریپشن یا کانفیگ تکی که از دوستان یا سرویس‌ها گرفته‌اید.",
          whenEn: "Works with any standard subscription or single server URI.",
        },
        {
          nameFa: "انتقال سریع کانفیگ بین گوشی و لپ‌تاپ با QR",
          nameEn: "Instant QR Sync Across Devices",
          tagFa: "راحت و سریع",
          tagEn: "Quick Share",
          descFa:
            "می‌توانید از هر کانفیگ در pnifox کد QR بگیرید و با گوشی یا کامپیوتر دیگر اسکن کنید تا بدون تایپ کردن منتقل شود.",
          descEn: "Generate a QR code for any profile to share instantly between Android, Windows, and Linux.",
          whenFa: "وقتی می‌خواهید همان سرور گوشی را سریع روی ویندوز یا لینوکس هم بیاورید.",
          whenEn: "Handy for syncing configs between phone and PC.",
        },
      ],
      prosFa: [
        "نهایت سرعت دانلود و آپلود بدون محدودیت پورت (پشتیبانی کامل از SSH و بازی)",
        "پشتیبانی همزمان از دو هسته Xray-core و Sing-box در یکجا",
        "تست پینگ واقعی و آپدیت خودکار لینک‌های سابسکریپشن",
      ],
      consFa: [
        "نیاز به داشتن لینک کانفیگ یا سابسکریپشن (برخلاف AETHER و Firefox VPN که داخلی و رایگان‌اند)",
      ],
      stepsFa: [
        "لینک کانفیگ یا سابسکریپشن خود را کپی کنید.",
        "وارد تب «سرور شخصی» در pnifox شوید و دکمه + (افزودن از کلیپ‌بورد یا QR) را بزنید.",
        "دکمه تست پینگ را بزنید تا سریع‌ترین سرور با عدد سبز مشخص شود.",
        "روی سرور دلخواه بزنید و دکمه اتصال را فشار دهید.",
      ],
      tipFa:
        "نکته طلایی: اگر لینک سابسکریپشن دارید، بعد از اضافه کردن یک بار «آپدیت ساب» و «تست پینگ واقعی» بزنید تا سرورهای ازکارافتاده کنار بروند.",
      tipEn:
        "Pro Tip: Run Real Delay ping test after updating a subscription so you always pick the fastest healthy server.",
    },

    dnstt: {
      app: "pnifox",
      pillFa: "DNSTT (نت ملی)",
      pillEn: "DNSTT Rescue",
      titleFa: "تونل DNS (DNSTT) — راه نجات در قطعی شدید و نت ملی",
      titleEn: "DNSTT (Port 53) — Emergency Blackout Rescue",
      tagFa: "حالت اضطراری • پورت ۵۳",
      tagEn: "Emergency Mode • Port 53",
      bestForFa: "مناسب برای: شرایط قطعی شدید اینترنت، ارسال و دریافت پیام در تلگرام، خواندن خبر و ایمیل در حالت اضطراری.",
      bestForEn: "Best for: Severe network blackouts, sending Telegram messages, reading news, and emergency connectivity.",
      descFa:
        "وقتی اینترنت تقریباً کامل قطع یا ملی می‌شود، تقریباً تمام پورت‌ها بسته می‌شوند به‌جز پورت ۵۳ (که وظیفه ترجمه اسم سایت‌ها یا همان DNS را دارد). موتور DNSTT پیام‌های شما را داخل بسته‌های کوچک DNS مخفی می‌کند و از همین تنها روزنه باقی‌مانده بیرون می‌برد!",
      descEn:
        "During extreme shutdowns, almost every port is blocked except Port 53 (DNS). DNSTT hides your encrypted data inside tiny standard DNS queries to keep messaging alive when nothing else works.",
      whenFa:
        "چه زمانی از DNSTT استفاده کنیم؟ فقط وقتی هیچ فیلترشکن دیگری (نه AETHER، نه سرور شخصی و نه Firefox VPN) وصل نمی‌شود. به خاطر ماهیت DNS، سرعتش کم است اما برای پیام‌رسانی و خبر مثل طلا ارزشمند است.",
      whenEn:
        "When to use it: Only when standard VPNs fail completely. Speed is intentionally modest, built for chat and text rescue.",
      meters: [
        { fa: "سرعت", en: "Speed", val: 28 },
        { fa: "مقاومت در نت ملی", en: "Blackout Survival", val: 99 },
        { fa: "نجات پیام‌رسانی", en: "Messaging Rescue", val: 94 },
      ],
      flowSteps: [
        {
          icon: "💬",
          titleFa: "پیام تلگرام یا متن",
          titleEn: "Chat / Text Request",
          subFa: "در شرایط اختلال شدید",
          subEn: "During severe restrictions",
          captionFa: "در شرایطی که هیچ VPN معمولی باز نمی‌شود، می‌خواهید پیام ارسال کنید یا خبر بخوانید.",
          captionEn: "Standard VPN ports are blocked and you need to send a message or load text.",
        },
        {
          icon: "🔍",
          titleFa: "اسکن رزالور پورت ۵۳",
          titleEn: "Port-53 Resolver Scan",
          subFa: "پیدا کردن روزنه باز",
          subEn: "Finds working DNS paths",
          captionFa: "اسکنر داخلی pnifox بررسی می‌کند کدام سرورهای DNS روی اینترنت فعلی شما باز و بدون مسموم‌سازی هستند.",
          captionEn: "The built-in scanner tests which Port-53 DNS resolvers are open and unpoisoned on your carrier.",
        },
        {
          icon: "📡",
          titleFa: "تونل چندکاناله DNS",
          titleEn: "Multi-Channel DNSTT",
          subFa: "ارسال همزمان روی چند رزالور",
          subEn: "Parallel DNS channels",
          captionFa: "داده‌های رمزنگاری‌شده شما به‌صورت موازی از طریق چند کانال DNS عبور می‌کنند تا سرعت و پایداری بهتر شود.",
          captionEn: "Encrypted packets travel across multiple parallel DNS channels for better stability.",
        },
        {
          icon: "✅",
          titleFa: "اتصال تلگرام و وب متنی",
          titleEn: "Rescue Connectivity",
          subFa: "ارتباط برقرار می‌ماند",
          subEn: "Stay connected",
          captionFa: "تلگرام و پیام‌رسان‌ها وصل می‌شوند و می‌توانید با دنیای بیرون در ارتباط بمانید.",
          captionEn: "Messaging and essential text sites come back online.",
        },
      ],
      submodes: [
        {
          nameFa: "اسکنر رزالورهای تمیز پورت ۵۳",
          nameEn: "Clean Port-53 Resolver Scanner",
          tagFa: "پیدا کردن مسیر باز",
          tagEn: "Auto-Finder",
          descFa:
            "به جای اینکه دستی دنبال آی‌پی DNS بگردید، اسکنر داخلی لیست رزالورها را روی سیم‌کارت یا مودم فعلی تست می‌کند و آن‌هایی که سالم و بدون مسموم‌سازی هستند را جدا می‌کند.",
          descEn: "Automatically scans and filters working, unpoisoned Port-53 DNS resolvers on your current ISP.",
          whenFa: "قبل از هر بار اتصال به DNSTT یک بار اسکنر را بزنید.",
          whenEn: "Run the scanner before connecting whenever you switch networks.",
        },
        {
          nameFa: "حالت چندکاناله (Multi-Channel DNSTT)",
          nameEn: "Multi-Channel DNSTT",
          tagFa: "افزایش سرعت و ثبات",
          tagEn: "Speed Boost",
          descFa:
            "به جای ارسال همه اطلاعات از یک رزالور، ترافیک را بین چند رزالور سالم پخش می‌کند تا سرعت باز شدن پیام‌ها محسوس‌تر و قطعی کمتر شود.",
          descEn: "Distributes DNS tunnel traffic across multiple healthy resolvers simultaneously.",
          whenFa: "همیشه هنگام استفاده از DNSTT روشن بگذارید.",
          whenEn: "Keep enabled for noticeably smoother chat.",
        },
        {
          nameFa: "ابزار مدیریت پروکسی‌های تلگرام (MTProto)",
          nameEn: "Telegram Proxy Toolkit",
          tagFa: "مکمل سریع تلگرام",
          tagEn: "Telegram Helper",
          descFa:
            "در کنار DNSTT، ابزار تست و مدیریت پروکسی‌های تلگرام هم در این بخش قرار دارد تا در شرایط اضطراری سریع‌ترین راه وصل شدن به تلگرام را داشته باشید.",
          descEn: "Includes Telegram proxy management and testing right alongside DNSTT.",
          whenFa: "وقتی فقط می‌خواهید سریع پیام‌های تلگرام را چک کنید.",
          whenEn: "Quickest way to get Telegram messages flowing.",
        },
      ],
      prosFa: [
        "حتی وقتی تقریباً همه پروتکل‌های VPN مسدود شده‌اند، از پورت ۵۳ عبور می‌کند",
        "دارای اسکنر هوشمند رزالور تمیز و حالت چندکاناله برای پایداری بیشتر",
        "ابزار نجات عالی که همیشه باید روی گوشی داشته باشید",
      ],
      consFa: [
        "سرعت بسیار پایین (فقط برای پیام، تلگرام متنی و وب ساده؛ نه برای فیلم و دانلود)",
        "در شرایط عادی اینترنت اصلاً نیازی به استفاده از آن نیست",
      ],
      stepsFa: [
        "وارد بخش DNSTT در pnifox شوید.",
        "ابتدا دکمه «اسکن رزالور» را بزنید تا آی‌پی‌های DNS باز روی اینترنت شما پیدا شوند.",
        "بهترین رزالورها را انتخاب کنید (یا حالت چندکاناله را روشن بگذارید).",
        "دکمه اتصال را بزنید و پس از سبز شدن، تلگرام یا پیام‌رسان را باز کنید.",
      ],
      tipFa:
        "نکته طلایی: در حالت DNSTT، دانلود خودکار عکس و ویدیوی تلگرام را خاموش کنید تا تمام پهنای باند کمِ DNS صرف ارسال سریع پیام‌های متنی شود.",
      tipEn:
        "Pro Tip: Disable auto-media download in Telegram while on DNSTT so text messages fly through immediately.",
    },

    mhr: {
      app: "pnifox",
      pillFa: "رله MHR (گوگل)",
      pillEn: "MHR Relay",
      titleFa: "رله MHR — عبور رایگان از فایروال با زیرساخت گوگل",
      titleEn: "MHR Relay — Free Firewall Bypass via Google Apps Script",
      tagFa: "مقاوم در فایروال سخت",
      tagEn: "Strict Firewall Bypass",
      bestForFa: "مناسب برای: عبور از فایروال‌های سخت‌گیر (مثل شبکه دانشگاه، شرکت یا اختلال‌های شدید) با استفاده از دامنه گوگل.",
      bestForEn: "Best for: Bypassing strict corporate/campus firewalls or heavy filtering using Google's own infrastructure.",
      descFa:
        "فایروال‌ها معمولاً نمی‌توانند کل سرویس‌های گوگل را ببندند. رله MHR در pnifox به شما اجازه می‌دهد از یک اسکریپت رایگان روی اکانت گوگل خودتان (Google Apps Script — ۲۰ هزار درخواست رایگان در روز!) یا از تکنیک SNI Fronting استفاده کنید تا ترافیک شما دقیقاً شبیه ارتباط با گوگل به نظر برسد.",
      descEn:
        "Firewalls rarely block all Google domains. MHR Relay lets you route traffic through a free Google Apps Script (20,000 calls/day per script) or Google SNI Fronting so your connection blends in with regular Google traffic.",
      whenFa:
        "چه زمانی از MHR استفاده کنیم؟ وقتی پروتکل‌های عادی بسته هستند و می‌خواهید یک مسیر رایگان و شخصی روی زیرساخت گوگل بسازید.",
      whenEn:
        "When to use it: When standard VPNs are blocked and you want a resilient personal relay hosted free on Google.",
      meters: [
        { fa: "سرعت", en: "Speed", val: 68 },
        { fa: "مقاومت در فایروال", en: "Firewall Bypass", val: 95 },
        { fa: "هزینه", en: "Free Tier", val: 100 },
      ],
      flowSteps: [
        {
          icon: "💻",
          titleFa: "درخواست از pnifox",
          titleEn: "pnifox Local Proxy",
          subFa: "انتخاب یکی از ۳ حالت MHR",
          subEn: "Direct / Full / Apps Script",
          captionFa: "شما یکی از ۳ حالت (Direct، Full بدون گواهی، یا Apps Script) را در بخش MHR انتخاب می‌کنید.",
          captionEn: "Choose between Direct SNI Front, Full Tunnel (no CA cert), or Apps Script MITM mode.",
        },
        {
          icon: "🌐",
          titleFa: "پوشش دامنه گوگل (SNI)",
          titleEn: "Google SNI Pool (13 Domains)",
          subFa: "تست خودکار ۱۳ دامنه تمیز",
          subEn: "13-domain Google SNI tester",
          captionFa: "تستر داخلی ۱۳ دامنه گوگل، سریع‌ترین و بازترین دامنه گوگل را روی اینترنت شما پیدا می‌کند.",
          captionEn: "The built-in 13-domain Google SNI Pool tester picks the cleanest reachable Google front.",
        },
        {
          icon: "📜",
          titleFa: "اسکریپت رایگان گوگل",
          titleEn: "Google Apps Script Relay",
          subFa: "۲۰,۰۰۰ درخواست رایگان روزانه",
          subEn: "20,000 free calls/day",
          captionFa: "رله اختصاصی شما روی Google Apps Script درخواست را می‌گیرد و با Parallel Relay به مقصد می‌فرستد.",
          captionEn: "Your free Apps Script (or parallel multi-script pool) forwards the request cleanly.",
        },
        {
          icon: "🔓",
          titleFa: "باز شدن سایت‌ها",
          titleEn: "Unblocked Access",
          subFa: "عبور از فایروال‌های سخت",
          subEn: "Strict firewall bypassed",
          captionFa: "محتوای سایت‌ها بدون اینکه فایروال متوجه ابزار VPN شود، به دستگاه شما برمی‌گردد.",
          captionEn: "Web pages load smoothly right through strict network firewalls.",
        },
      ],
      submodes: [
        {
          nameFa: "۱. حالت DIRECT (SNI Fronting مستقیم)",
          nameEn: "1. DIRECT Mode (SNI Front)",
          tagFa: "سریع‌ترین تنظیم",
          tagEn: "Quickest",
          descFa:
            "برای باز کردن مستقیم آدرس script.google.com و دامنه‌های گوگل در شبکه‌هایی که دسترسی به آن را محدود کرده‌اند، بدون نیاز به ساخت اسکریپت پیچیده.",
          descEn: "Uses Google SNI fronting directly to open script.google.com and Google endpoints.",
          whenFa: "برای دسترسی سریع به خود گوگل اسکریپت یا تست باز بودن مسیر گوگل.",
          whenEn: "Use to reach Google Script endpoints when directly filtered.",
        },
        {
          nameFa: "۲. حالت FULL Tunnel (با فایل CodeFull.gs — بدون گواهی CA)",
          nameEn: "2. FULL Tunnel Mode (No CA Certificate Needed)",
          tagFa: "پیشنهادی و امن",
          tagEn: "Recommended • No Cert",
          descFa:
            "بهترین حالت MHR! با کپی کردن کد CodeFull.gs در Google Apps Script یک تونل کامل می‌سازید و اصلاً نیازی به نصب گواهی امنیتی (CA Certificate) روی گوشی یا کامپیوتر نیست.",
          descEn: "Creates a full tunnel via CodeFull.gs with zero CA certificate installation required on your device.",
          whenFa: "بهترین انتخاب برای اکثر کاربران MHR چون هم امن‌تر است هم نصب گواهی نمی‌خواهد.",
          whenEn: "Best everyday MHR mode — clean, safe, and no certificate prompts.",
        },
        {
          nameFa: "۳. حالت APPS_SCRIPT (رله کامل + Parallel Relay)",
          nameEn: "3. APPS_SCRIPT Mode + Parallel Relay",
          tagFa: "۲۰ هزار درخواست/روز",
          tagEn: "20k Calls/Day",
          descFa:
            "از رله HTTP روی Google Apps Script (با نصب گواهی محلی CA) استفاده می‌کند. هر اسکریپت رایگان ۲۰,۰۰۰ درخواست روزانه دارد و با قابلیت Parallel Relay می‌توانید چند اسکریپت را همزمان وصل کنید تا سرعت و ظرفیت چند برابر شود.",
          descEn:
            "Uses local CA cert with 20,000 free calls/day per Apps Script. Parallel Relay combines multiple scripts for higher speed and quota.",
          whenFa: "برای وب‌گردی در فایروال‌های فوق‌سخت که هیچ تونل دیگری اجازه عبور ندارد.",
          whenEn: "Use on ultra-strict firewalls where only HTTPS to Google works.",
        },
        {
          nameFa: "تستر استخر ۱۳ دامنه گوگل (Google SNI Pool)",
          nameEn: "13-Domain Google SNI Pool Tester",
          tagFa: "انتخاب خودکار",
          tagEn: "Auto-Tester",
          descFa:
            "۱۳ دامنه مختلف گوگل را با یک کلیک روی اینترنت شما تست می‌کند و بهترین دامنه بدون اختلال را انتخاب می‌کند.",
          descEn: "Tests 13 different Google SNI domains on your ISP to pick the fastest reachable front.",
          whenFa: "هر وقت سرعت MHR افت کرد یا ارور داد، یک بار تستر SNI را بزنید.",
          whenEn: "Run whenever MHR feels slow or drops.",
        },
      ],
      prosFa: [
        "کاملاً رایگان روی زیرساخت گوگل (۲۰,۰۰۰ درخواست روزانه به ازای هر اسکریپت)",
        "حالت FULL اصلاً نیازی به نصب گواهی امنیتی (CA) ندارد",
        "عبور عالی از فایروال‌های سخت شرکتی و اختلال‌های سنگین",
      ],
      consFa: [
        "برای بازی آنلاین یا دانلود فایل‌های چند گیگابایتی ساخته نشده (بیشتر برای وب و پیام‌رسانی عالی است)",
        "راه‌اندازی بار اول حدود ۲ دقیقه وقت برای ساخت لینک Google Apps Script می‌گیرد",
      ],
      stepsFa: [
        "وارد بخش MHR Relay در pnifox شوید و ابتدا «تست استخر ۱۳ دامنه گوگل» را بزنید.",
        "حالت پیشنهادی FULL (بدون گواهی) را انتخاب کنید و کد آماده CodeFull.gs را داخل script.google.com به شکل Web App منتشر کنید.",
        "لینک ساخته‌شده را در pnifox وارد کنید (می‌توانید چند لینک برای Parallel Relay بدهید).",
        "دکمه اتصال را بزنید تا ترافیک از رله شخصی گوگل شما عبور کند.",
      ],
      tipFa:
        "نکته طلایی: اگر مصرف وب‌گردی‌تان زیاد است، ۲ یا ۳ اسکریپت رایگان بسازید و همه را در Parallel Relay وارد کنید تا سقف روزانه به ۶۰ هزار درخواست برسد.",
      tipEn:
        "Pro Tip: Add 2–3 free Apps Scripts into Parallel Relay to multiply both speed and daily quota.",
    },

    desktop: {
      app: "pnifox",
      pillFa: "ویندوز و لینوکس",
      pillEn: "Desktop (Proxy/TUN)",
      titleFa: "تفاوت System Proxy و TUN روی ویندوز و لینوکس",
      titleEn: "System Proxy vs WinTUN / Linux TUN on Desktop",
      tagFa: "مخصوص کامپیوتر و لپ‌تاپ",
      tagEn: "Windows & Linux Guide",
      bestForFa: "مناسب برای: فهمیدن اینکه چرا بعضی برنامه‌ها (مثل بازی‌ها، تلگرام دسکتاپ یا ترمینال) فقط در حالت TUN وصل می‌شوند.",
      bestForEn: "Best for: Understanding when to use System Proxy (browsers) vs full TUN mode (games, Telegram, terminal).",
      descFa:
        "روی کامپیوتر دو مدل اتصال داریم که خیلی‌ها فرقش را نمی‌دانند: «System Proxy» فقط به مرورگرها (مثل کروم و فایرفاکس) می‌گوید از فیلترشکن رد شوند؛ اما «TUN» یک کارت شبکه مجازی می‌سازد و کل اینترنت کامپیوتر (بازی‌ها، دیسکورد، تلگرام، VS Code و ترمینال) را هم یکجا عبور می‌دهد.",
      descEn:
        "Desktop pnifox offers two routing layers: System Proxy only routes apps that respect OS proxy settings (like browsers), whereas TUN creates a virtual network adapter that captures every app, game, and CLI tool.",
      whenFa:
        "چه زمانی کدام را انتخاب کنیم؟ برای وب‌گردی معمولی System Proxy خیلی سبک است و دسترسی Admin نمی‌خواهد. برای بازی آنلاین، دیسکورد، تلگرام یا دانلود از ترمینال حتماً TUN را روشن کنید.",
      whenEn:
        "Use System Proxy for lightweight browser-only use; enable WinTUN / Linux TUN for games, Discord, Telegram, and developer tools.",
      meters: [
        { fa: "پوشش برنامه‌ها (TUN)", en: "App Coverage (TUN)", val: 100 },
        { fa: "سبکی (System Proxy)", en: "Lightweight (Proxy)", val: 95 },
        { fa: "سازگاری بازی و گیت", en: "Games & Dev Tools", val: 98 },
      ],
      flowSteps: [
        {
          icon: "🖥️",
          titleFa: "انتخاب حالت در دسکتاپ",
          titleEn: "Pick Routing Mode",
          subFa: "System Proxy یا TUN",
          subEn: "System Proxy or TUN",
          captionFa: "در بالای صفحه pnifox دسکتاپ انتخاب می‌کنید فقط مرورگر وصل شود (Proxy) یا کل سیستم (TUN).",
          captionEn: "Toggle between System Proxy and full TUN mode right from the desktop bar.",
        },
        {
          icon: "🔐",
          titleFa: "دسترسی سیستمی (برای TUN)",
          titleEn: "Admin / sudo -E (for TUN)",
          subFa: "خودکار در ویندوز • sudo در لینوکس",
          subEn: "Auto-UAC on Win • sudo on Linux",
          captionFa: "در ویندوز فایل نصبی خودش با دسترسی Admin باز می‌شود؛ در لینوکس برای TUN با دستور sudo -E /opt/pnifox/bin/pnifox اجرا کنید.",
          captionEn: "Windows Setup auto-elevates UAC for WinTUN; on Linux launch with sudo -E /opt/pnifox/bin/pnifox.",
        },
        {
          icon: "🔀",
          titleFa: "مسیر‌یابی هوشمند",
          titleEn: "Smart Split Routing",
          subFa: "بایپس سایت‌های ایرانی",
          subEn: "Iran sites stay direct",
          captionFa: "حتی در حالت TUN کامل، سایت‌های ایرانی و بانکی مستقیم باز می‌شوند و بازی‌ها و برنامه‌های خارجی از تونل می‌روند.",
          captionEn: "Even in full TUN mode, domestic sites bypass the tunnel while global apps route cleanly.",
        },
        {
          icon: "⚡",
          titleFa: "کل سیستم آزاد و آماده",
          titleEn: "All Apps Connected",
          subFa: "مرورگر، بازی، دیسکورد، ترمینال",
          subEn: "Browsers, games & CLI",
          captionFa: "دیگر هیچ برنامه‌ای در کامپیوتر پیام «بدون اینترنت» نمی‌دهد!",
          captionEn: "Every app on your PC or laptop works seamlessly.",
        },
      ],
      submodes: [
        {
          nameFa: "حالت System Proxy (پروکسی سیستم)",
          nameEn: "System Proxy Mode",
          tagFa: "مخصوص مرورگرها",
          tagEn: "Browsers Only",
          descFa:
            "بدون نیاز به دسترسی Administrator یا sudo کار می‌کند. مرورگرهای Chrome، Firefox، Edge و برنامه‌هایی که پروکسی سیستم (GNOME/KDE/Windows) را می‌خوانند از فیلترشکن رد می‌شوند.",
          descEn: "Needs no Admin/root privileges. Routes browsers and proxy-aware desktop apps cleanly.",
          whenFa: "وقتی فقط می‌خواهید با مرورگر وب‌گردی یا یوتیوب ببینید.",
          whenEn: "Best for everyday browser-only usage.",
        },
        {
          nameFa: "حالت WinTUN در ویندوز ۱۰ و ۱۱",
          nameEn: "WinTUN Mode (Windows 10/11)",
          tagFa: "کل سیستم + بازی",
          tagEn: "Full System + Games",
          descFa:
            "درایور رسمی WinTUN را فعال می‌کند تا تمام برنامه‌ها، بازی‌های آنلاین، دیسکورد، تلگرام، استیم و Git/npm همگی بدون تنظیم دستی پروکسی وصل شوند.",
          descEn: "Uses the official WinTUN virtual adapter so games, Discord, Steam, Telegram, and CLI tools all tunnel automatically.",
          whenFa: "برای گیمینگ، دیسکورد، برنامه‌نویسی و دسترسی کامل کل ویندوز.",
          whenEn: "Recommended for gaming, Discord, and full-PC tunneling.",
        },
        {
          nameFa: "حالت Linux TUN در اوبونتو، دبیان و آرچ",
          nameEn: "Linux TUN Mode (Ubuntu/Debian/Arch)",
          tagFa: "دستور sudo -E",
          tagEn: "sudo -E Command",
          descFa:
            "برای ساخت کارت شبکه مجازی TUN در لینوکس، برنامه را با دستور sudo -E /opt/pnifox/bin/pnifox اجرا کنید (فلگ -E ظاهر گرافیکی محیط کاربری شما را حفظ می‌کند).",
          descEn: "Run sudo -E /opt/pnifox/bin/pnifox to enable full Linux TUN while preserving your desktop GUI environment.",
          whenFa: "وقتی روی لینوکس می‌خواهید ترمینال، داکر و بازی‌ها هم از VPN رد شوند.",
          whenEn: "Use on Linux whenever terminal, Docker, or games need VPN access.",
        },
      ],
      prosFa: [
        "نصب‌کننده ویندوز خودش درایور WinTUN و جاوا را همراه دارد (نیاز به نصب چیزی جدا نیست)",
        "بسته رسمی .deb برای اوبونتو/دبیان و پرتابل .tar.gz برای آرچ/فدورا",
        "سوییچ یک‌کلیکی بین Proxy سبک و TUN کامل",
      ],
      consFa: [
        "در حالت System Proxy برنامه‌هایی مثل بازی‌ها یا دیسکورد معمولاً از فیلترشکن رد نمی‌شوند (باید TUN بزنید)",
      ],
      stepsFa: [
        "در ویندوز فایل setup.exe را نصب کنید تا دسترسی Admin و WinTUN آماده باشد.",
        "در لینوکس بسته .deb را نصب کنید و برای TUN دستور sudo -E /opt/pnifox/bin/pnifox را بزنید.",
        "اگر فقط مرورگر می‌خواهید روی System Proxy و برای کل سیستم و بازی روی TUN بگذارید.",
        "یکی از موتورها (AETHER، Firefox VPN یا سرور شخصی) را انتخاب و متصل کنید.",
      ],
      tipFa:
        "نکته طلایی: اگر روی ویندوز پیام Windows SmartScreen آمد، روی More info و سپس Run anyway بزنید؛ تمام فایل‌ها مستقیم از سورس عمومی در GitHub Actions ساخته شده‌اند.",
      tipEn:
        "Pro Tip: If Windows SmartScreen prompts on first launch, click More info -> Run anyway (all binaries are built publicly on GitHub Actions).",
    },

    utils: {
      app: "pnifox",
      pillFa: "اتصال PS5، آیفون و ابزارها",
      pillEn: "PS5, iPhone & Tools",
      titleFa: "آموزش کامل اتصال PS5، Xbox، آیفون و تلویزیون هوشمند + ابزارهای pnifox",
      titleEn: "Complete PS5, Xbox, iPhone & Smart TV Sharing + pnifox Utilities",
      tagFa: "اشتراک Allow LAN • بایپس ایران",
      tagEn: "Allow LAN • Iran Bypass",
      bestForFa:
        "مناسب برای: وصل کردن PS5، Xbox، آیفون (iOS) و تلویزیون هوشمند به اینترنت آزاد pnifox بدون نصب هیچ برنامه‌ای روی آن‌ها + اسپیدتست واقعی و بایپس سایت‌های بانکی.",
      bestForEn:
        "Best for: Sharing pnifox over Wi-Fi to PS5, Xbox, iPhone/iPad & Smart TVs with zero app install, plus multi-stream speedtests and domestic banking bypass.",
      descFa:
        "با قابلیت «اشتراک شبکه محلی (Allow LAN)»، گوشی اندرویدی یا کامپیوتر شما تبدیل به پل فیلترشکن برای بقیه دستگاه‌های خانه می‌شود! هر دو دستگاه کافی است به یک وای‌فای (یا هات‌اسپات گوشی) وصل باشند تا PS5، آیفون و تلویزیون هوشمند با سرعت کامل از اینترنت آزاد استفاده کنند.",
      descEn:
        "Allow LAN turns your Android phone or PC into a local Wi-Fi proxy bridge for PS5, Xbox, iPhone, and Smart TVs on the same Wi-Fi/hotspot—plus pnifox bundles a real multi-stream speedtest, Clean IP scanner, Iran banking bypass, and resumable updates.",
      whenFa:
        "چه زمانی استفاده کنیم؟ برای دانلود بازی و آپدیت روی PS5/Xbox، وصل کردن آیفون بدون فیلترشکن، یا باز کردن یوتیوب روی تلویزیون هوشمند!",
      whenEn:
        "Use for downloading PS5/Xbox updates, sharing VPN to an iPhone, or watching YouTube on a Smart TV.",
      meters: [
        { fa: "اتصال PS5 / Xbox", en: "PS5 & Xbox Share", val: 98 },
        { fa: "اتصال آیفون و Smart TV", en: "iPhone & Smart TV", val: 96 },
        { fa: "بایپس سایت‌های ایرانی", en: "Iran Banking Bypass", val: 99 },
      ],
      flowSteps: [
        {
          icon: "📡",
          titleFa: "روشن کردن Allow LAN",
          titleEn: "Enable Allow LAN",
          subFa: "گرفتن IP و پورت محلی",
          subEn: "Get local IP & Port",
          captionFa: "در تنظیمات pnifox گزینه Allow LAN را روشن و VPN را وصل کنید؛ آدرس محلی (مثلاً 192.168.1.5 و پورت پروکسی) را یادداشت کنید.",
          captionEn: "Turn ON Allow LAN in pnifox settings and connect; note the displayed local Wi-Fi IP and HTTP proxy port.",
        },
        {
          icon: "🎮",
          titleFa: "تنظیم پروکسی در PS5 / آیفون",
          titleEn: "Set Proxy on PS5 / iPhone",
          subFa: "روی همان وای‌فای مشترک",
          subEn: "Same Wi-Fi or Hotspot",
          captionFa: "روی PS5 (بخش Advanced Settings > Proxy Server) یا آیفون (Wi-Fi > Configure Proxy > Manual) همان IP و پورت را وارد کنید.",
          captionEn: "Enter that exact IP & port in PS5 Proxy Server or iPhone Manual Wi-Fi Proxy.",
        },
        {
          icon: "📊",
          titleFa: "اسپیدتست واقعی و IP تمیز",
          titleEn: "Speedtest & Clean IP",
          subFa: "سنجش دقیق داخل تونل",
          subEn: "Multi-stream test",
          captionFa: "با اسپیدتست چنداستریمه داخلی، سرعت واقعی دانلود و آپلود داخل تونل را چک کنید.",
          captionEn: "Measure true multi-stream throughput inside the active VPN tunnel.",
        },
        {
          icon: "🔄",
          titleFa: "بایپس ایران و آپدیت قابل ادامه",
          titleEn: "Iran Bypass & HTTP 206 Updates",
          subFa: "تأیید اصالت SHA-256",
          subEn: "Resumable & verified",
          captionFa: "سایت‌های بانکی ایران مستقیم باز می‌شوند و آپدیت‌های خود برنامه حتی بعد از قطع نت از ادامه دانلود می‌شوند!",
          captionEn: "Domestic banking sites stay direct and app updates resume seamlessly after drops.",
        },
      ],
      submodes: [
        {
          nameFa: "آموزش قدم‌به‌قدم اتصال پلی‌استیشن ۵ (PS5) و PS4",
          nameEn: "Step-by-Step PlayStation 5 (PS5) & PS4 Setup",
          tagFa: "مخصوص کنسول سونی",
          tagEn: "PS5 / PS4",
          descFa:
            "۱) گوشی اندرویدی (یا لپ‌تاپ) و PS5 را به **یک وای‌فای مشترک** وصل کنید (یا هات‌اسپات گوشی را روشن کنید).\n۲) در pnifox گزینه **Allow LAN** را روشن کنید و یکی از موتورها (مثل Firefox VPN یا AETHER) را وصل کنید. عدد IP (مثلاً `192.168.1.8`) و Port (مثلاً `10809` یا هر پورتی که در اپ نمایش داده شد) را ببینید.\n۳) در PS5 بروید به: `Settings → Network → Settings → Set Up Internet Connection`.\n۴) روی نام وای‌فای خود دکمه **Options** دسته را بزنید و `Advanced Settings` را باز کنید.\n۵) گزینه `Proxy Server` را روی **Use** بگذارید و همان IP و Port را وارد کرده و OK بزنید!\n• نکته بازی آنلاین: برای بازی آنلاین بدون افزایش پینگ، Proxy Server را روی Do Not Use بگذارید و فقط در بخش `DNS Settings → Manual` بهترین DNS سبزِ بهینه‌ساز گیمینگ (مثل الکترو یا رادار) را وارد کنید.",
          descEn:
            "1) Connect phone/PC and PS5 to the same Wi-Fi.\n2) Enable Allow LAN in pnifox, connect, and note the local IP & proxy port.\n3) On PS5: Settings -> Network -> Settings -> Set Up Internet Connection -> press Options on your Wi-Fi -> Advanced Settings -> Proxy Server -> Use -> enter IP & Port.\n• For 0ms online gaming, leave Proxy OFF and enter a Green Anti-Sanction DNS in DNS Settings -> Manual.",
          whenFa: "برای دانلود بازی‌ها، باز کردن PS Store و آپدیت کنسول بدون خطای تحریم عالی است.",
          whenEn: "Ideal for PS Store, game downloads, and console updates.",
        },
        {
          nameFa: "آموزش اتصال آیفون (iPhone / iPad) و تلویزیون هوشمند (Smart TV)",
          nameEn: "Step-by-Step iPhone / iPad & Smart TV Setup",
          tagFa: "بدون نیاز به نسخه iOS!",
          tagEn: "iPhone & TV",
          descFa:
            "• روی آیفون/آیپد: به همان وای‌فای وصل شوید ← `Settings → Wi-Fi` ← روی آیکون آبی `(i)` کنار وای‌فای بزنید ← پایین صفحه `Configure Proxy` را روی **Manual** بگذارید ← در `Server` آی‌پی محلی و در `Port` پورت pnifox را بزنید و Save کنید.\n• روی تلویزیون هوشمند (Android TV / LG / Samsung): وارد تنظیمات شبکه Wi-Fi تلویزیون شوید، بخش Proxy را روی Manual بگذارید و همان IP و پورت را وارد کنید تا یوتیوب مستقیم روی تلویزیون باز شود!",
          descEn:
            "• iPhone/iPad: Settings -> Wi-Fi -> tap (i) -> Configure Proxy -> Manual -> enter pnifox IP & Port -> Save.\n• Smart TV: Wi-Fi settings -> Proxy -> Manual -> enter IP & Port to unlock YouTube on your TV.",
          whenFa: "بهترین راه رایگان برای دادن فیلترشکن به آیفون و تلویزیون خانه (وقتی کارتان تمام شد، Proxy را دوباره روی Off بگذارید!).",
          whenEn: "Switch Proxy back to Off when you leave that Wi-Fi network.",
        },
        {
          nameFa: "عبور مستقیم سایت‌های ایرانی و بانکی (Iran Bypass)",
          nameEn: "Iran Domestic & Banking Bypass",
          tagFa: "پیش‌فرض روشن ✓",
          tagEn: "ON by Default",
          descFa:
            "دامنه‌های `.ir` و سایت‌ها و اپلیکیشن‌های بانکی و داخلی را به‌طور هوشمند مستقیم باز می‌کند تا موقع خرید اینترنتی یا کارت‌به‌کارت مجبور به قطع VPN نشوید.",
          descEn: "Automatically routes .ir domains and major domestic banking apps directly outside the VPN tunnel.",
          whenFa: "به‌طور پیش‌فرض روشن است و خیال شما را از بابت سایت‌های بانکی راحت می‌کند.",
          whenEn: "Enabled by default so banking and local apps never break.",
        },
        {
          nameFa: "اسپیدتست چنداستریمه، اسکنر IP تمیز و آپدیت قابل ادامه (HTTP 206)",
          nameEn: "Speedtest, Clean IP Scanner & Resumable Updates",
          tagFa: "تأیید SHA-256",
          tagEn: "Power Tools",
          descFa:
            "اسپیدتست داخلی سرعت واقعی دانلود و آپلود را دقیقاً از داخل تونل فعال می‌سنجد. آپدیت‌های خود برنامه هم با HTTP Range 206 حتی اگر وسط دانلود نت قطع شود از ادامه می‌روند و قبل از نصب با SHA-256 چک می‌شوند.",
          descEn: "Real multi-stream in-tunnel speedtest, Cloudflare Clean IP finder, and SHA-256 verified resumable updates.",
          whenFa: "برای بررسی سرعت واقعی هر موتور و آپدیت بی‌دردسر.",
          whenEn: "Benchmark any engine or update safely inside the app.",
        },
      ],
      prosFa: [
        "راه‌حل کاملاً رایگان برای وصل کردن PS5، Xbox، آیفون و تلویزیون هوشمند روی وای‌فای خانه",
        "عدم نیاز به قطع فیلترشکن برای سایت‌های بانکی و ایرانی",
        "آپدیت امن با تأیید اصالت SHA-256 و قابلیت ادامه دانلود",
      ],
      consFa: [
        "یادتان باشد وقتی از خانه بیرون رفتید یا pnifox را خاموش کردید، در آیفون/PS5 گزینه Proxy را دوباره روی Off بگذارید تا اینترنت عادی‌شان قطع نشود!",
      ],
      stepsFa: [
        "در تنظیمات pnifox گزینه Allow LAN را روشن کنید و VPN (مثلاً Firefox VPN یا AETHER) را وصل کنید.",
        "روی ویندوز اگر Windows Firewall پیام داد، دسترسی Private Network را Allow کنید.",
        "در PS5، آیفون یا تلویزیون هوشمند که به همان وای‌فای وصل است، IP و پورت نمایش‌داده‌شده در pnifox را در بخش Manual Proxy وارد کنید.",
        "پس از اتمام کار، برای بازگشت به اینترنت عادی، Proxy را در دستگاه دوم روی Off بگذارید.",
      ],
      tipFa:
        "نکته طلایی برای PS5: برای «دانلود بازی» از Allow LAN + Proxy (روی Firefox VPN) استفاده کنید تا نهایت سرعت دانلود را بگیرید؛ اما برای «بازی آنلاین» Proxy را خاموش کنید و فقط DNS سبز ضدتحریم بزنید تا پینگتان اصلاً بالا نرود!",
      tipEn:
        "PS5 Pro Tip: Use Allow LAN + Firefox VPN for fast game downloads, then switch Proxy OFF and use a Green Anti-Sanction DNS for 0ms online matches.",
    },

    /* ==================== FOX PLANNER (5 MODULES) ==================== */
    "fp-planner": {
      app: "foxplanner",
      pillFa: "برنامه‌ریزی و تقویم شمسی",
      pillEn: "Planner & Jalali",
      titleFa: "Fox Planner — داشبورد برنامه‌ریزی، تقویم شمسی و خط زمان روزانه",
      titleEn: "Fox Planner — Smart Planner, Jalali Calendar & Daily Timeline",
      tagFa: "Fox Planner v2.5.0",
      tagEn: "Fox Planner v2.5.0",
      bestForFa: "مناسب برای: دانش‌آموزان، کنکوری‌ها، دانشجویان و هر کسی که می‌خواهد روزش را دقیق و بدون سردرگمی بچیند.",
      bestForEn: "Best for: Students and learners organizing daily tasks, routines, and study goals with a native Jalali calendar.",
      descFa:
        "Fox Planner با یک صفحه کاملاً تمیز (بدون تسک‌های نمونه آزاردهنده) شروع می‌شود. تقویم کامل شمسی با مناسبت‌های دانش‌آموزی دارد، ساعت‌به‌ساعت روزتان را در خط زمان (Daily Timeline) نشان می‌دهد و حتی می‌توانید لحن پیام‌ها و یادآورهایش را بین «رسمی» و «شوخ و تیکه‌دار» عوض کنید!",
      descEn:
        "Fox Planner starts completely clean (zero cluttered sample tasks) with a full Jalali calendar, student occasions, hourly Daily Timeline, and switchable Standard vs Witty/Roast Persian tone (426 custom phrases).",
      whenFa:
        "چطور بیشترین نتیجه را بگیریم؟ هر شب ۳ تا ۵ کار مهم فردا را با ساعت مشخص وارد خط زمان کنید و یادآور را روشن بگذارید.",
      whenEn:
        "Best habit: Schedule 3–5 top priorities into your Daily Timeline each evening with smart reminders turned on.",
      meters: [
        { fa: "تقویم شمسی کامل", en: "Jalali Calendar", val: 100 },
        { fa: "نظم خط زمان", en: "Timeline Clarity", val: 96 },
        { fa: "شخصی‌سازی لحن", en: "Tone Personalization", val: 95 },
      ],
      flowSteps: [
        {
          icon: "📅",
          titleFa: "تقویم شمسی و مناسبت‌ها",
          titleEn: "Jalali Calendar",
          subFa: "تبدیل دقیق + روزهای مهم",
          subEn: "Native Persian dates",
          captionFa: "روز موردنظر را روی تقویم شمسی انتخاب کنید و مناسبت‌های تحصیلی و امتحان‌ها را ببینید.",
          captionEn: "Pick any day on the Jalali calendar with built-in student occasions.",
        },
        {
          icon: "⏰",
          titleFa: "چیدمان خط زمان ساعتی",
          titleEn: "Hourly Daily Timeline",
          subFa: "دیدن کل روز در یک نگاه",
          subEn: "Hour-by-hour blocks",
          captionFa: "کارها، درس‌ها و روتین‌ها را با ساعت شروع و پایان بچینید تا هیچ دو کاری با هم تداخل نکند.",
          captionEn: "Place tasks, study blocks, and routines on the visual timeline to spot overlaps.",
        },
        {
          icon: "🔔",
          titleFa: "یادآور هوشمند (رسمی یا شوخ)",
          titleEn: "Smart Reminders",
          subFa: "۴۲۶ جمله اختصاصی فارسی",
          subEn: "Standard or Witty tone",
          captionFa: "سر ساعت نوتیفیکیشن می‌گیرد؛ با لحن شوخ، روباه با تیکه‌های بامزه تنبلی‌تان را می‌پراند!",
          captionEn: "Receive punctual alerts — switch to Witty mode for playful motivational nudges.",
        },
        {
          icon: "✅",
          titleFa: "تیک زدن و گرفتن XP",
          titleEn: "Check Off & Earn XP",
          subFa: "ثبت در آمار و رشد روباه",
          subEn: "Feeds streak & Fox XP",
          captionFa: "با تیک زدن هر کار، افکت جشن پخش می‌شود و امتیاز تجربه (XP) برای تکامل روباه می‌گیرید.",
          captionEn: "Every completed task plays a celebration effect and earns XP toward Fox Evolution.",
        },
      ],
      submodes: [
        {
          nameFa: "لحن نوشته: استاندارد در برابر شوخ و تیکه‌دار",
          nameEn: "Writing Tone: Standard vs Witty/Roast",
          tagFa: "۴۲۶ عبارت اختصاصی",
          tagEn: "426 Mappings",
          descFa:
            "در تنظیمات می‌توانید لحن کل برنامه و یادآورها را عوض کنید؛ در حالت شوخ، روباه مثل یک رفیق صمیمی و بامزه تشویقتان می‌کند یا به تنبلی‌تان تیکه می‌اندازد!",
          descEn: "Switch the entire UI and reminder copy between polite Standard Persian and a fun Witty friend persona.",
          whenFa: "اگر از یادآورهای خشک و تکراری خسته شده‌اید، حتماً لحن شوخ را تست کنید.",
          whenEn: "Try Witty mode if standard reminders feel boring.",
        },
        {
          nameFa: "خط زمان روزانه (DailyTimelineView) و روتین‌ها",
          nameEn: "Daily Timeline & Recurring Routines",
          tagFa: "نمای ساعتی",
          tagEn: "Hourly View",
          descFa:
            "کارهای روزمره تکراری (مثل مطالعه زبان یا ورزش) را یک بار به عنوان «روتین» بسازید تا هر روز خودکار در برنامه شما ظاهر شوند.",
          descEn: "Create recurring habits once so they appear automatically alongside your hourly timeline.",
          whenFa: "برای ساخت عادت‌های روزانه بدون نوشتن تکراری هر شب.",
          whenEn: "Ideal for daily habits like vocabulary review or workouts.",
        },
        {
          nameFa: "جستجوی سریع (Command Palette) و ثبت حال روزانه",
          nameEn: "Command Palette & Daily Mood Prompt",
          tagFa: "دسترسی سریع",
          tagEn: "Quick Jump",
          descFa:
            "با پالت فرمان سریع بین بخش‌ها بپرید و هر روز حال روحی‌تان را ثبت کنید تا ببینید کدام روزها و ساعت‌ها بیشترین بازدهی را دارید.",
          descEn: "Jump anywhere via Command Palette and log your daily mood to correlate energy with productivity.",
          whenFa: "هر صبح با باز کردن برنامه در ۲ ثانیه حال‌وهوای روز را ثبت کنید.",
          whenEn: "Takes 2 seconds each morning.",
        },
      ],
      prosFa: [
        "شروع کاملاً تمیز و رایگان روی اندروید، iOS و نسخه وب بدون نیاز به ساخت اکانت",
        "تقویم شمسی واقعی همراه با مناسبت‌ها و پشتیبانی دو زبانه (فارسی RTL / انگلیسی LTR)",
        "تغییر لحن پیام‌ها و یادآورها به حالت شوخ و انگیزشی",
      ],
      consFa: [
        "اطلاعات برای حریم خصوصی فقط روی دستگاه خودتان ذخیره می‌شود (برای انتقال بین گوشی‌ها از بکاپ JSON استفاده کنید)",
      ],
      stepsFa: [
        "نسخه وب Fox Planner را باز کنید یا APK اندروید را از گیت‌هاب نصب کنید.",
        "در تب اول (برنامه‌ریز)، دکمه + را بزنید و درس‌ها یا کارهای امروز را با ساعت ثبت کنید.",
        "در تنظیمات، لحن مورد علاقه (رسمی یا شوخ) و تم دلخواه را انتخاب کنید.",
        "یادآورها را روشن بگذارید تا سر وقت باخبر شوید.",
      ],
      tipFa:
        "نکته طلایی: با یک کلیک در تنظیمات می‌توانید از کل برنامه، نوت‌ها و آمارتان فایل بکاپ JSON بگیرید و هر وقت خواستید روی دستگاه جدید برگردانید.",
      tipEn:
        "Pro Tip: Export a validated JSON backup anytime from Settings to safely transfer your planner to a new device.",
    },

    "fp-focus": {
      app: "foxplanner",
      pillFa: "پومودورو، موزیک و تنفس",
      pillEn: "Pomodoro & Breathing",
      titleFa: "Fox Planner — تایمر پومودورو، حالت Zen، موزیک مطالعه و استودیوی تنفس",
      titleEn: "Fox Planner — Pomodoro Timer, Zen Mode, Study Radio & Breathing Studio",
      tagFa: "تمرکز عمیق • آفلاین",
      tagEn: "Deep Focus • Offline Audio",
      bestForFa: "مناسب برای: درس خواندن بدون حواس‌پرتی، کاهش استرس قبل امتحان و ساختن فضای صوتی آرامش‌بخش.",
      bestForEn: "Best for: Distraction-free study blocks, pre-exam stress relief, and cozy offline ambient soundscapes.",
      descFa:
        "در تب پومودورو می‌توانید تایمر کلاسیک ۲۵ دقیقه مطالعه + ۵ دقیقه استراحت (یا زمان دلخواه) بگذارید، با حالت Zen کل صفحه را خلوت کنید و همزمان صدای باران یا نویز قهوه‌ای را کاملاً آفلاین گوش دهید. اگر استرس داشتید، استودیوی تنفس با گل ۶ گلبرگی نورانی در ۲ دقیقه آرامش را برمی‌گرداند!",
      descEn:
        "Run customizable Pomodoro timers with distraction-free Zen Mode, offline ambient WAV sounds (Rain, Brown Noise, Wind), online Lo-Fi/Classical radio or local MP3s, plus a glowing 6-petal SVG Breathing Studio.",
      whenFa:
        "چه زمانی استفاده کنیم؟ قبل از شروع هر درس، گوشی را روی حالت Zen و صدای باران بگذارید؛ و در زمان استراحت ۵ دقیقه‌ای یک دور تنفس مربعی (Box Breathing) انجام دهید.",
      whenEn:
        "Use Pomodoro + Rain/Brown Noise during study sprints, and run a 2-minute Box Breathing session between blocks.",
      meters: [
        { fa: "افزایش تمرکز", en: "Focus Boost", val: 97 },
        { fa: "کارکرد آفلاین صدا", en: "Offline Audio", val: 100 },
        { fa: "کاهش استرس", en: "Stress Relief", val: 95 },
      ],
      flowSteps: [
        {
          icon: "🍅",
          titleFa: "تنظیم تایمر پومودورو",
          titleEn: "Start Pomodoro Block",
          subFa: "۲۵ دقیقه تمرکز + ۵ دقیقه استراحت",
          subEn: "25m Focus + 5m Break",
          captionFa: "درس موردنظر را انتخاب می‌کنید تا دقیقه‌های مطالعه‌تان دقیقاً به اسم همان درس ثبت شود.",
          captionEn: "Attach the timer to a specific subject so your study analytics stay accurate.",
        },
        {
          icon: "🌧️",
          titleFa: "صدای محیطی یا رادیو Lo-Fi",
          titleEn: "Ambient Sound / Study Radio",
          subFa: "باران و نویز قهوه‌ای آفلاین",
          subEn: "Offline Rain/Wind + Online Lo-Fi",
          captionFa: "صدای باران، باد یا نویز قهوه‌ای (آفلاین)، رادیو Lo-Fi آنلاین یا آهنگ MP3 خود گوشی را پخش کنید.",
          captionEn: "Layer offline Rain/Brown Noise/Wind, stream Lo-Fi/Classical radio, or play local MP3s.",
        },
        {
          icon: "🧘",
          titleFa: "حالت Zen (بدون حواس‌پرتی)",
          titleEn: "Zen Distraction-Free Mode",
          subFa: "صفحه خلوت و آرامش‌بخش",
          subEn: "Minimal calm screen",
          captionFa: "دکمه‌های اضافه مخفی می‌شوند و فقط تایمر تمیز روی صفحه می‌ماند تا ذهنتان منحرف نشود.",
          captionEn: "Hides visual clutter so your full attention stays on the task.",
        },
        {
          icon: "🪷",
          titleFa: "استودیوی تنفس عمیق",
          titleEn: "6-Petal Breathing Studio",
          subFa: "تنفس مربعی و ۴-۷-۸",
          subEn: "Box, 4-7-8 & Equal audio",
          captionFa: "در استراحت‌ها با گل نورانی ۶ گلبرگی و راهنمای صوتی آفلاین، استرس و خستگی را تخلیه کنید.",
          captionEn: "Follow the animated glowing flower and offline harmonic audio cues to reset your mind.",
        },
      ],
      submodes: [
        {
          nameFa: "۳ صدای محیطی کاملاً آفلاین (بدون اینترنت)",
          nameEn: "3 Offline Ambient Sounds",
          tagFa: "باران / نویز قهوه‌ای / باد",
          tagEn: "100% Offline",
          descFa:
            "صدای باران، نویز قهوه‌ای (فوق‌العاده برای پوشاندن سر و صدای اطراف و تمرکز ADHD) و صدای باد بدون نیاز به اینترنت روی موبایل و وب پخش می‌شوند.",
          descEn: "Built-in Rain, Brown Noise (great for blocking room noise), and Wind WAVs work completely offline.",
          whenFa: "در کتابخانه، خوابگاه یا محیط شلوغ برای ساخت حباب سکوت.",
          whenEn: "Ideal in noisy rooms or libraries.",
        },
        {
          nameFa: "رادیو مطالعه آنلاین و پخش MP3 شخصی",
          nameEn: "Online Study Radio & Local MP3 Player",
          tagFa: "Lo-Fi / Chill / Classical",
          tagEn: "Music Player",
          descFa:
            "متصل به Radio Browser برای پخش ایستگاه‌های بی‌کلام Lo-Fi، Chill و کلاسیک؛ یا می‌توانید فایل‌های موسیقی داخل گوشی خودتان را انتخاب کنید.",
          descEn: "Stream curated Lo-Fi, Chill, and Classical radio stations or load your own MP3 files.",
          whenFa: "وقتی با موسیقی بی‌کلام راحت‌تر درس می‌خوانید یا کد می‌زنید.",
          whenEn: "Great for long study or coding sessions.",
        },
        {
          nameFa: "۳ الگوی تنفس در استودیوی آرامش",
          nameEn: "Breathing Studio (Box, 4-7-8, Equal)",
          tagFa: "گل ۶ گلبرگی نورانی",
          tagEn: "Stress Reset",
          descFa:
            "• تنفس مربعی (Box): ۴ ثانیه دم، ۴ حبس، ۴ بازدم، ۴ حبس (عالی برای تمرکز).\n• تنفس ۴-۷-۸: فوق‌العاده برای کاهش فوری استرس امتحان و خواب بهتر.\n• تنفس برابر (Equal): آرام‌سازی ملایم بین دو پومودورو.",
          descEn: "Box Breathing for sharp focus, 4-7-8 for rapid anxiety/sleep relief, and Equal Breathing for gentle breaks.",
          whenFa: "قبل از آزمون، موقع استرس یا قبل از خواب.",
          whenEn: "Use before exams, during breaks, or before sleep.",
        },
      ],
      prosFa: [
        "پخش صداهای محیطی و راهنمای تنفس به‌صورت کاملاً آفلاین بدون مصرف اینترنت",
        "ثبت خودکار دقیقه‌های پومودورو در نمودار آمار و سهم هر درس",
        "آکادمی راهنمای مطالعه و سلامت ذهن داخل تب Wellness",
      ],
      consFa: [
        "برای استریم ایستگاه‌های رادیو آنلاین (Lo-Fi) نیاز به اتصال اینترنت است (صداهای محیطی و MP3 آفلاین هستند)",
      ],
      stepsFa: [
        "وارد تب «پومودورو» شوید و درس و مدت زمان (مثلاً ۲۵ دقیقه) را انتخاب کنید.",
        "روی آیکون موسیقی بزنید و صدای باران/نویز قهوه‌ای یا رادیو Lo-Fi را روشن کنید.",
        "حالت Zen را فعال کنید و استارت بزنید.",
        "در وقت استراحت، وارد تب Wellness > استودیوی تنفس شوید و یک چرخه ۲ دقیقه‌ای بروید.",
      ],
      tipFa:
        "نکته طلایی: اگر در محیط پر سر و صدا درس می‌خوانید، صدای «نویز قهوه‌ای» (Brown Noise) با هندزفری خیلی بهتر از سکوت مطلق ذهن را آرام نگه می‌دارد.",
      tipEn:
        "Pro Tip: Brown Noise with headphones masks sudden background chatter far better than silence.",
    },

    "fp-ai": {
      app: "foxplanner",
      pillFa: "دستیار Pni AI",
      pillEn: "Pni AI Assistant",
      titleFa: "Fox Planner — دستیار هوش مصنوعی Pni AI (برنامه‌ریز و مربی شخصی)",
      titleEn: "Fox Planner — Pni AI Built-In Study Coach & Smart Planner",
      tagFa: "۱۰ پیام رایگان روزانه",
      tagEn: "10 Free/Day or Unlimited",
      bestForFa: "مناسب برای: چیدن برنامه درسی، خلاصه‌سازی درس‌ها، رفع اشکال درسی و گرفتن مشاوره مطالعه به زبان فارسی.",
      bestForEn: "Best for: Building study schedules, summarizing topics, answering homework questions, and motivation.",
      descFa:
        "Fox Planner یک دستیار هوش مصنوعی داخلی به اسم Pni AI دارد که از مدل‌های Gemini، OpenRouter و OpenAI پشتیبانی می‌کند. هر کاربر روزانه ۱۰ پیام کاملاً رایگان (از طریق پروکسی کلودفلر) دارد و اگر کلید API شخصی خودتان را بدهید، کاملاً نامحدود می‌شود (کلید فقط روی گوشی خودتان می‌ماند).",
      descEn:
        "Pni AI connects to Gemini, OpenRouter, and OpenAI. Every user gets 10 free daily messages via Cloudflare proxy, or unlimited use with a personal API key stored strictly locally on your device.",
      whenFa:
        "چه زمانی از Pni AI استفاده کنیم؟ هر وقت نمی‌دانید چطور حجم زیاد یک کتاب را برای امتحان تقسیم کنید یا می‌خواهید یک مفهوم سخت را خیلی ساده بفهمید.",
      whenEn:
        "Ask Pni AI whenever you need to break down an exam syllabus into daily blocks or simplify a tough concept.",
      meters: [
        { fa: "پشتیبانی ۳ سرویس AI", en: "3 AI Providers", val: 96 },
        { fa: "حفظ حریم کلید API", en: "Local-Only Key", val: 100 },
        { fa: "سوییچ خودکار ۲۲ ثانیه‌ای", en: "22s Auto-Fallback", val: 94 },
      ],
      flowSteps: [
        {
          icon: "💬",
          titleFa: "سوال یا درخواست شما",
          titleEn: "Ask Pni AI",
          subFa: "برنامه‌ریزی یا رفع اشکال",
          subEn: "Study plan or Q&A",
          captionFa: "مثلاً می‌نویسید: «تا جمعه ۴ فصل فیزیک دارم، برام برنامه روزانه بچین».",
          captionEn: "Ask for a study schedule, concept breakdown, or flashcard quiz.",
        },
        {
          icon: "🔀",
          titleFa: "مسیر رایگان یا کلید شخصی",
          titleEn: "Free Proxy or Personal Key",
          subFa: "۱۰ پیام رایگان/روز یا نامحدود",
          subEn: "10 free/day or unlimited",
          captionFa: "بدون نیاز به ساخت اکانت، از سهمیه رایگان روزانه استفاده کنید یا کلید شخصی خودتان را بزنید.",
          captionEn: "Use the built-in 10/day free proxy or plug in your own Gemini/OpenRouter/OpenAI key.",
        },
        {
          icon: "🛡️",
          titleFa: "سوییچ خودکار ۲۲ ثانیه‌ای",
          titleEn: "22s Smart Fallback",
          subFa: "بدون گیر کردن روی خطا",
          subEn: "Automatic backup model",
          captionFa: "اگر یک مدل شلوغ باشد یا تا ۲۲ ثانیه جواب ندهد، سیستم خودکار سراغ مدل پشتیبان می‌رود.",
          captionEn: "If one model stalls past 22 seconds, Pni AI automatically falls back to a backup endpoint.",
        },
        {
          icon: "✨",
          titleFa: "پاسخ فارسی آماده اجرا",
          titleEn: "Actionable Study Answer",
          subFa: "ساده، دقیق و ساختاریافته",
          subEn: "Clear & structured",
          captionFa: "پاسخ منظم تحویل می‌گیرید و مستقیم در برنامه روزانه یا جزوه‌هایتان استفاده می‌کنید.",
          captionEn: "Apply the answer straight into your tasks or study notes.",
        },
      ],
      submodes: [
        {
          nameFa: "حالت رایگان روزانه (۱۰ پیام از طریق پروکسی کلودفلر)",
          nameEn: "Free Daily Tier (10 Messages/Day)",
          tagFa: "بدون نیاز به کلید",
          tagEn: "Zero Setup",
          descFa:
            "برای شروع اصلاً نیازی به خرید اشتراک یا گرفتن API Key ندارید؛ هر روز ۱۰ پیام رایگان مستقیم داخل برنامه آماده است.",
          descEn: "Start chatting immediately with 10 free daily messages routed via Cloudflare proxy.",
          whenFa: "برای استفاده روزمره، برنامه‌ریزی سریع و رفع اشکال.",
          whenEn: "Great for quick daily questions and planning.",
        },
        {
          nameFa: "حالت کلید شخصی (Gemini / OpenRouter / OpenAI)",
          nameEn: "Personal API Key (Unlimited)",
          tagFa: "ذخیره فقط روی گوشی",
          tagEn: "Local-Only Security",
          descFa:
            "کلید شما فقط در حافظه محلی دستگاه ذخیره می‌شود و حتی موقع گرفتن فایل بکاپ JSON عمداً از فایل حذف می‌شود تا هیچ‌وقت لو نرود!",
          descEn: "Your key stays strictly in local device storage and is intentionally excluded from JSON backups for safety.",
          whenFa: "اگر خیلی زیاد با هوش مصنوعی کار می‌کنید و کلید رایگان Gemini یا OpenRouter دارید.",
          whenEn: "Ideal for heavy daily AI users.",
        },
      ],
      prosFa: [
        "۱۰ پیام رایگان روزانه بدون نیاز به ثبت‌نام یا کلید API",
        "پشتیبانی از ۳ سرویس‌دهنده بزرگ (Gemini، OpenRouter و OpenAI)",
        "حذف خودکار کلید شخصی از فایل‌های بکاپ برای حفظ امنیت کامل",
      ],
      consFa: [
        "برای استفاده از Pni AI نیاز به اتصال اینترنت است (بقیه بخش‌های Fox Planner کاملاً آفلاین کار می‌کنند)",
      ],
      stepsFa: [
        "روی دکمه Pni AI در هدر یا منوی Fox Planner بزنید.",
        "سوال درسی یا درخواست برنامه‌ریزی خود را به فارسی تایپ کنید.",
        "اگر خواستید نامحدود شود، از تنظیمات Pni AI سرویس‌دهنده و کلید API شخصی را وارد کنید.",
      ],
      tipFa:
        "نکته طلایی: هرچقدر دقیق‌تر بگویید چند ساعت در روز وقت دارید و کدام درس برایتان سخت‌تر است، Pni AI برنامه واقعی‌تر و قابل‌اجراتری می‌چیند.",
      tipEn:
        "Pro Tip: Mention your available daily hours and hardest subjects so Pni AI builds a realistic schedule.",
    },

    "fp-notes": {
      app: "foxplanner",
      pillFa: "جزوه و فلش‌کارت",
      pillEn: "Notes & Flashcards",
      titleFa: "Fox Planner — جزوه چندرسانه‌ای و فلش‌کارت هوشمند (مرور فاصله‌دار)",
      titleEn: "Fox Planner — Multimedia Notes & Auto Spaced-Repetition Flashcards",
      tagFa: "متن، عکس، ویدیو + فلش‌کارت",
      tagEn: "Rich Notes + SRS Cards",
      bestForFa: "مناسب برای: نوشتن خلاصه درس با عکس تخته/کتاب، هایلایت کردن نکته‌های مهم و مرور هوشمند قبل از امتحان.",
      bestForEn: "Best for: Rich class notes with photos/videos, highlighting key points, and automated spaced-repetition review.",
      descFa:
        "در بخش یادداشت‌های Fox Planner فقط متن ساده نمی‌نویسید؛ می‌توانید از تخته کلاس عکس یا ویدیو پیوست کنید، نکته‌های مهم را هایلایت کنید و با یک کلیک از دل جزوه‌تان «فلش‌کارت» بسازید. سیستم مرور فاصله‌دار (Spaced Repetition) کارت‌های سخت‌تر را زودتر و کارت‌های بلد را دیرتر می‌آورد تا هیچ نکته‌ای از یادتان نرود!",
      descEn:
        "Create rich study notebooks with text, photos, videos, and color highlights, then auto-extract flashcards powered by a Spaced-Repetition algorithm that shows harder cards more often until you master them.",
      whenFa:
        "چه زمانی استفاده کنیم؟ سر کلاس یا موقع مطالعه کتاب، نکته‌های فرّار (فرمول، لغت زبان، تاریخ) را در نوت بنویسید و تبدیل به فلش‌کارت کنید تا در مسیر مدرسه/دانشگاه مرور کنید.",
      whenEn:
        "Turn formulas, vocabulary, and key facts into flashcards right from your notes for 5-minute reviews on the go.",
      meters: [
        { fa: "ماندگاری در حافظه", en: "Memory Retention", val: 98 },
        { fa: "پیوست عکس و ویدیو", en: "Multimedia Support", val: 95 },
        { fa: "سرعت مرور امتحان", en: "Exam Review Speed", val: 96 },
      ],
      flowSteps: [
        {
          icon: "📝",
          titleFa: "نوشتن جزوه و پیوست مدیا",
          titleEn: "Create Rich Note",
          subFa: "متن + عکس + ویدیو + هایلایت",
          subEn: "Text, Photo, Video, Highlights",
          captionFa: "جزوه درس را بنویسید و عکس صفحه کتاب یا ویدیوی توضیح استاد را مستقیم داخل همان نوت بگذارید.",
          captionEn: "Combine text, whiteboard photos, short video clips, and color highlights in one note.",
        },
        {
          icon: "🃏",
          titleFa: "ساخت خودکار فلش‌کارت",
          titleEn: "Extract Flashcards",
          subFa: "تبدیل نکات مهم به پرسش و پاسخ",
          subEn: "Turn highlights into Q&A",
          captionFa: "نکات مهم جزوه را به فلش‌کارت‌های دوطرفه (سوال و جواب) تبدیل کنید.",
          captionEn: "Convert key points straight into interactive question-and-answer flashcards.",
        },
        {
          icon: "🧠",
          titleFa: "مرور فاصله‌دار هوشمند",
          titleEn: "Spaced Repetition (SRS)",
          subFa: "تکرار بیشتر کارت‌های سخت",
          subEn: "Hard cards repeat sooner",
          captionFa: "بعد از هر کارت می‌گویید «آسان»، «متوسط» یا «سخت» بود؛ برنامه خودش زمان مرور بعدی را تنظیم می‌کند.",
          captionEn: "Rate each card's difficulty and the algorithm schedules the optimal next review date.",
        },
        {
          icon: "🎓",
          titleFa: "آماده برای امتحان!",
          titleEn: "Exam-Ready Mastery",
          subFa: "حافظه بلندمدت بدون فراموشی",
          subEn: "Long-term retention",
          captionFa: "بدون شب‌امتحانی شدن، همه فرمول‌ها و لغات در حافظه بلندمدت شما تثبیت شده‌اند.",
          captionEn: "Walk into exams confident without last-minute cramming.",
        },
      ],
      submodes: [
        {
          nameFa: "جزوه چندرسانه‌ای (MediaBlockViewer)",
          nameEn: "Multimedia Note Blocks",
          tagFa: "عکس + ویدیو + هایلایت",
          tagEn: "Rich Media",
          descFa:
            "پشتیبانی از دوربین و گالری گوشی برای چسباندن عکس جزوه و ویدیوی کوتاه در کنار متن‌های هایلایت‌شده.",
          descEn: "Attach photos and video blocks directly inside structured notes with an integrated media viewer.",
          whenFa: "عالی برای درس‌های شکل‌دار مثل زیست، هندسه و فیزیک.",
          whenEn: "Awesome for visual subjects like biology, geometry, and physics.",
        },
        {
          nameFa: "سیستم مرور فاصله‌دار (Spaced Repetition)",
          nameEn: "Spaced-Repetition Flashcards",
          tagFa: "الگوریتم حافظه",
          tagEn: "SRS Engine",
          descFa:
            "به جای اینکه همه کارت‌ها را هر روز الکی مرور کنید، دقیقاً همان کارت‌هایی را می‌آورد که نزدیک به فراموش شدن هستند.",
          descEn: "Focuses your limited time strictly on cards you are about to forget.",
          whenFa: "هر روز ۵ تا ۱۰ دقیقه برای لغات زبان، فرمول‌ها و تاریخ‌ها.",
          whenEn: "Spend 5–10 minutes daily for effortless memorization.",
        },
      ],
      prosFa: [
        "یکپارچه بودن جزوه، عکس/ویدیو و فلش‌کارت در یک برنامه (بی‌نیاز از Anki جداگانه)",
        "ذخیره‌سازی محلی و سریع بدون نیاز به اینترنت",
        "دسته‌بندی تمیز بر اساس هر درس",
      ],
      consFa: [
        "پیوست کردن ویدیوهای خیلی حجیم فضای حافظه گوشی را بیشتر مصرف می‌کند (برای ویدیوهای کوتاه و عکس عالی است)",
      ],
      stepsFa: [
        "وارد تب «جزوه‌ها / Notes» در Fox Planner شوید و یک یادداشت جدید برای درس بسازید.",
        "متن، هایلایت و در صورت نیاز عکس کتاب یا تخته را اضافه کنید.",
        "از بخش فلش‌کارت‌ها، نکات کلیدی را تبدیل به کارت مرور کنید.",
        "هر روز بخش مرور فلش‌کارت را باز کنید و کارت‌های سررسید شده را بزنید.",
      ],
      tipFa:
        "نکته طلایی: به جای نوشتن پاراگراف‌های طولانی در فلش‌کارت، هر کارت را فقط به یک فرمول یا یک نکته کوتاه اختصاص بدهید تا خیلی سریع‌تر حفظ شوید.",
      tipEn:
        "Pro Tip: Keep each flashcard focused on one single fact or formula for 2x faster recall.",
    },

    "fp-gamify": {
      app: "foxplanner",
      pillFa: "آمار، تکامل روباه و امنیت",
      pillEn: "Stats, Fox XP & Security",
      titleFa: "Fox Planner — آمار ۲۸ روزه، تکامل ۸ سطحی روباه، تم‌ها و قفل PIN امن",
      titleEn: "Fox Planner — 28-Day Streak, 8-Tier Fox Evolution, 8 Themes & PIN Lock",
      tagFa: "گیمیفیکیشن + ۸ تم و ۸ فونت",
      tagEn: "Gamification + 8 Themes",
      bestForFa: "مناسب برای: حفظ انگیزه بلندمدت، شناختن بهترین ساعت مطالعه خودتان و شخصی‌سازی کامل ظاهر و امنیت برنامه.",
      bestForEn: "Best for: Staying motivated with streaks and Fox Evolution, discovering your peak study hours, and securing your planner.",
      descFa:
        "Fox Planner درس خواندن را تبدیل به بازی می‌کند! با هر ساعت مطالعه و تسک، XP می‌گیرید و روباه شما در ۸ سطح از ۰ تا +۲۰۰۰ XP (روباه افسانه‌ای) تکامل پیدا می‌کند. همچنین تقویم استمرار ۲۸ روزه، تشخیص کرونوتایپ (شب‌خوان یا روزخوان بودن شما)، فریز استریک (با ۱۰۰ امتیاز)، ۸ تم Soft 3D، ۸ فونت فارسی و قفل PIN امن دارد.",
      descEn:
        "Turn consistency into a rewarding game: earn XP to evolve your Fox across 8 tiers (0 to 2000+ XP Mythic Fox Legend), track a 28-day streak calendar with Streak Freeze (100 pts), detect your Day/Night chronotype, and customize with 8 Soft 3D themes, 8 Persian fonts, and hashed PIN lock.",
      whenFa:
        "چه زمانی سر بزنیم؟ آخر هر هفته تب Progress را چک کنید تا ببینید کدام درس سهم کمتری داشته و در چه ساعت‌هایی بیشترین تمرکز را داشته‌اید.",
      whenEn:
        "Review the Progress tab every weekend to rebalance subjects and protect your streak.",
      meters: [
        { fa: "انگیزه و استمرار", en: "Motivation & Streaks", val: 99 },
        { fa: "زیبایی (۸ تم / ۸ فونت)", en: "8 Themes & 8 Fonts", val: 98 },
        { fa: "امنیت قفل PIN و بکاپ", en: "PIN & Backup Safety", val: 96 },
      ],
      flowSteps: [
        {
          icon: "🔥",
          titleFa: "تقویم استمرار ۲۸ روزه",
          titleEn: "28-Day Streak Calendar",
          subFa: "همراه با Streak Freeze",
          subEn: "With 100-pt Streak Freeze",
          captionFa: "هر روز که مطالعه کنید شعله استمرار روشن می‌ماند؛ اگر یک روز نرسیدید با ۱۰۰ امتیاز فریز استریک نجاتش می‌دهید!",
          captionEn: "Keep your daily study flame alive — or spend 100 points on a Streak Freeze for rest days.",
        },
        {
          icon: "🦊",
          titleFa: "تکامل ۸ سطحی روباه",
          titleEn: "8-Tier Fox Evolution",
          subFa: "از ۰ تا ۲۰۰۰+ XP افسانه‌ای",
          subEn: "0 -> 2000+ Mythic Legend",
          captionFa: "با جمع کردن XP، روباه کوچک شما مرحله‌به‌مرحله بزرگ‌تر می‌شود تا به سطح «روباه افسانه‌ای» برسد.",
          captionEn: "Watch your Fox mascot level up across 8 visual tiers as you accumulate study XP.",
        },
        {
          icon: "🌙",
          titleFa: "تشخیص شب‌خوان / روزخوان",
          titleEn: "Chronotype Analytics",
          subFa: "سهم درس‌ها و نمودارها",
          subEn: "Peak hours & subject share",
          captionFa: "برنامه خودش تحلیل می‌کند شب‌ها بهتر درس می‌خوانید یا صبح‌ها و سهم هر درس را با نمودار نشان می‌دهد.",
          captionEn: "Automatically identifies your peak focus window (Day vs Night) and subject balance.",
        },
        {
          icon: "🎨",
          titleFa: "۸ تم، ۸ فونت و قفل PIN",
          titleEn: "Themes, Fonts & PIN Lock",
          subFa: "تم Cosmic Calm + قفل امن",
          subEn: "Soft 3D UI + Hashed PIN",
          captionFa: "ظاهر برنامه را با ۸ تم و ۸ فونت فارسی شخصی‌سازی کنید و با قفل PIN از یادداشت‌ها محافظت کنید.",
          captionEn: "Pick from 8 Soft 3D themes, 8 Persian fonts, and lock your planner with a constant-time hashed PIN.",
        },
      ],
      submodes: [
        {
          nameFa: "تکامل ۸ سطحی روباه + فریز استریک (۱۰۰ امتیاز)",
          nameEn: "8-Tier Fox Evolution & Streak Freeze",
          tagFa: "۰ تا ۲۰۰۰+ XP",
          tagEn: "Gamification",
          descFa:
            "هر تسک و پومودورو XP می‌دهد تا به سطح ۸ (Mythic Fox Legend) برسید. اگر یک روز مریض یا گرفتار بودید، با ۱۰۰ امتیاز «Streak Freeze» می‌خرید تا زنجیره استمرارتان نشکند.",
          descEn: "Reach Mythic Fox Legend at 2000+ XP and protect busy days using a 100-point Streak Freeze.",
          whenFa: "برای حفظ انگیزه در ماه‌های طولانی کنکور یا ترم دانشگاه.",
          whenEn: "Keeps daily habits fun over long semesters.",
        },
        {
          nameFa: "۸ تم Soft 3D و ۸ فونت فارسی محبوب",
          nameEn: "8 Soft 3D Themes & 8 Persian Fonts",
          tagFa: "Cosmic Calm پیش‌فرض",
          tagEn: "Personalization",
          descFa:
            "شامل تم پیش‌فرض Cosmic Calm و فونت‌های IBM Plex Sans Arabic، وزیرمتن (Vazirmatn)، روبیک، نوتو، بالو، لاله‌زار و فونت سیستم + ۷ صدای جشن.",
          descEn: "Includes Cosmic Calm default theme, Vazirmatn/IBM Plex/Rubik/Lalezar fonts, and 7 celebration SFX.",
          whenFa: "از هاب تنظیمات هر وقت خواستید حال‌وهوای برنامه را عوض کنید.",
          whenEn: "Customize anytime inside Settings Hub.",
        },
        {
          nameFa: "قفل PIN امن، بکاپ JSON و آپدیتر مستقیم اندروید",
          nameEn: "Hashed PIN Lock, JSON Backup & APK Updater",
          tagFa: "امن و خصوصی",
          tagEn: "Privacy First",
          descFa:
            "رمز عبور با هش امن (Constant-Time) ذخیره می‌شود، بکاپ‌ها قبل از بازیابی اعتبارسنجی می‌شوند و در اندروید نسخه‌های جدید مستقیم از داخل برنامه آپدیت می‌شوند.",
          descEn: "Constant-time hashed PIN lock, schema-validated JSON backups, and one-tap Android in-app updates.",
          whenFa: "اگر گوشی را دست بقیه هم می‌دهید، قفل PIN را از تنظیمات روشن کنید.",
          whenEn: "Enable PIN lock if others borrow your phone.",
        },
      ],
      prosFa: [
        "تحلیل هوشمند سهم درس‌ها و تشخیص خودکار ساعت طلایی تمرکز (روزخوان/شب‌خوان)",
        "کاملاً رایگان و بدون تبلیغات مزاحم وسط درس خواندن",
        "قابل اجرا هم روی وب (بدون نصب) و هم به‌صورت اپلیکیشن اندروید و iOS",
      ],
      consFa: [
        "فراموش کردن کد PIN به خاطر ذخیره‌سازی کاملاً محلی قابل بازیابی از سرور نیست (پس رمز یادتان بماند!)",
      ],
      stepsFa: [
        "وارد تب «پیشرفت / Progress» شوید تا تقویم ۲۸ روزه و سطح فعلی روباه را ببینید.",
        "از آیکون تنظیمات (Settings Hub)، تم، فونت فارسی و صدای جشن دلخواه را انتخاب کنید.",
        "در بخش امنیت، در صورت نیاز قفل PIN بگذارید و ماهی یک بار بکاپ JSON بگیرید.",
      ],
      tipFa:
        "نکته طلایی: همیشه حداقل ۱۰۰ امتیاز ذخیره نگه دارید تا اگر یک روز غیرمنتظره نتوانستید درس بخوانید، با Streak Freeze زنجیره چند هفته‌ای‌تان از دست نرود!",
      tipEn:
        "Pro Tip: Keep 100 points banked as emergency insurance for a Streak Freeze.",
    },

    /* ==================== BEBINEEM (4 MODULES) ==================== */
    "bb-sync": {
      app: "bebineem",
      pillFa: "تماشای فایل محلی و وای‌فای",
      pillEn: "Local Sync & Wi-Fi",
      titleFa: "Bebineem — تماشای هم‌زمان با فایل محلی (مصرف نت ≈ ۰) و سرور وای‌فای",
      titleEn: "Bebineem — Local File Watch Party (~0 Data) & Home Wi-Fi Server",
      tagFa: "Bebineem v2.7.0 • کیفیت 4K",
      tagEn: "Bebineem v2.7.0 • Full 4K",
      bestForFa: "مناسب برای: دیدن فیلم و سریال هم‌زمان با پارتنر یا دوستان وقتی هر دو فایل فیلم را دارید (بدون مصرف حجم و بدون افت کیفیت 4K).",
      bestForEn: "Best for: Watching movies together at original 4K/MKV quality with near-zero internet usage.",
      descFa:
        "در حالت فایل محلی Bebineem، هیچ ویدیویی آپلود یا دانلود نمی‌شود! هر نفر فیلم را از حافظه گوشی یا لپ‌تاپ خودش انتخاب می‌کند و سرور Bebineem فقط فرمان Play، Pause و زمان دقیق را با الگوریتم NTP (تنظیم نرم سرعت پخش) همگام می‌کند. اگر هم در یک خانه هستید، سرور محلی وای‌فای فیلم را مستقیم روی وای‌فای پخش می‌کند!",
      descEn:
        "In Local File mode, zero video is uploaded! Everyone picks their own copy and Bebineem syncs playback via NTP soft rate adjustment, auto-pause on buffering, and a 3-2-1 countdown. On the same Wi-Fi, the built-in HTTP Range server streams directly with zero internet usage.",
      whenFa:
        "چه زمانی استفاده کنیم؟ بهترین و باکیفیت‌ترین روش برای دیدن فیلم‌های سنگین (1080p / 4K / MKV) روی اینترنت‌های ضعیف ایران، چون مصرف نت تقریباً صفر است!",
      whenEn:
        "Always use Local File mode when both viewers have the file — it works smoothly even on slow connections.",
      meters: [
        { fa: "صرفه‌جویی اینترنت", en: "Data Savings", val: 100 },
        { fa: "دقت همگام‌سازی NTP", en: "NTP Sync Accuracy", val: 98 },
        { fa: "کیفیت تصویر اصلی", en: "Original Quality", val: 100 },
      ],
      flowSteps: [
        {
          icon: "🎬",
          titleFa: "ساخت اتاق و انتخاب فایل",
          titleEn: "Create Room & Pick File",
          subFa: "بدون ثبت‌نام • کد کوتاه اتاق",
          subEn: "Zero sign-up • Instant code",
          captionFa: "میزبان در ۳ ثانیه اتاق می‌سازد و کد اتاق را برای دوستانش می‌فرستد؛ هرکس فایل فیلم خودش را انتخاب می‌کند.",
          captionEn: "Create a room in 3 seconds, share the code, and each person selects their local movie file.",
        },
        {
          icon: "⏱️",
          titleFa: "بررسی طول فیلم + شمارش ۳-۲-۱",
          titleEn: "Duration Check & 3-2-1",
          subFa: "تشخیص نسخه متفاوت فیلم",
          subEn: "Detects mismatched cuts",
          captionFa: "Bebineem چک می‌کند طول فیلم همه یکی باشد و با شمارش ۳-۲-۱ دقیقاً در یک لحظه پخش را شروع می‌کند!",
          captionEn: "Bebineem alerts you if someone loaded a different cut, then launches with a 3-2-1 countdown.",
        },
        {
          icon: "🔄",
          titleFa: "همگام‌سازی نرم NTP",
          titleEn: "Soft NTP Clock Sync",
          subFa: "بدون پرش آزاردهنده تصویر",
          subEn: "Smooth rate correction",
          captionFa: "اگر کسی زیر ۱ ثانیه عقب بیفتد، به جای پرش ناگهانی، سرعت پخش را خیلی نامحسوس تنظیم می‌کند تا دوباره هم‌زمان شوید.",
          captionEn: "Sub-second drift is fixed gently via subtle playback-rate nudges instead of jarring jumps.",
        },
        {
          icon: "📶",
          titleFa: "سرور وای‌فای خانه (در اپ)",
          titleEn: "Home Wi-Fi HTTP Server",
          subFa: "توکن یک‌بارمصرف امن",
          subEn: "One-time random token",
          captionFa: "اگر روی یک وای‌فای هستید، فقط یک نفر فایل را داشته باشد کافی است؛ اپ با لینک محلی و توکن امن برای بقیه پخش می‌کند!",
          captionEn: "On shared Wi-Fi, only one device needs the file — the app streams it locally with a one-time security token.",
        },
      ],
      submodes: [
        {
          nameFa: "حالت فایل محلی (مصرف نت ≈ ۰)",
          nameEn: "Local File Sync (~0 Internet Data)",
          tagFa: "باکیفیت‌ترین حالت",
          tagEn: "Zero Data",
          descFa:
            "هم روی نسخه وب و هم اپلیکیشن Flutter (اندروید و ویندوز) کار می‌کند. اگر اینترنت کسی لحظه‌ای کند شود، بافر هوشمند بقیه را خودکار متوقف می‌کند تا همه با هم ببینند.",
          descEn: "Works on Web, Android, and Windows with auto-pause buffering so nobody misses a scene.",
          whenFa: "برای دیدن فیلم‌های باکیفیت و طولانی با دوستان از راه دور.",
          whenEn: "Best for long movies and TV episodes.",
        },
        {
          nameFa: "سرور محلی وای‌فای (HTTP Range + توکن یک‌بارمصرف)",
          nameEn: "Home Wi-Fi Local Stream Server",
          tagFa: "فقط یک نفر فایل داشته باشد",
          tagEn: "Home Wi-Fi",
          descFa:
            "در اپلیکیشن اندروید و ویندوز Bebineem، یک سرور سبک روی وای‌فای خانه می‌سازد تا بقیه دستگاه‌ها فیلم را با قابلیت جلو/عقب زدن (HTTP Range) مستقیم از شما تماشا کنند.",
          descEn: "Built-in local HTTP Range server with a one-time random token lets devices on your Wi-Fi stream directly.",
          whenFa: "وقتی با خانواده یا هم‌اتاقی روی یک وای‌فای هستید و فایل فقط روی یک دستگاه است.",
          whenEn: "Perfect for roommates or family on the same Wi-Fi.",
        },
        {
          nameFa: "پخش‌کننده قدرتمند media_kit (در اپ اندروید و ویندوز)",
          nameEn: "Native media_kit Player (MKV / x265 / AC3)",
          tagFa: "پشتیبانی همه فرمت‌ها",
          tagEn: "All Codecs",
          descFa:
            "مرورگرها معمولاً فایل‌های MKV با کدک x265 یا صدای AC3/دوبله چندزبانه را پخش نمی‌کنند؛ اما اپلیکیشن Bebineem با موتور media_kit همه فرمت‌ها و ترک‌های صوتی را بی‌دردسر باز می‌کند.",
          descEn: "Unlike browsers, the Flutter app plays MKV, HEVC/x265, AC3 audio, and multiple audio tracks natively.",
          whenFa: "اگر فیلمتان MKV یا دوبله دوزبانه است، از اپلیکیشن اندروید/ویندوز Bebineem استفاده کنید.",
          whenEn: "Use the Android/Windows app for MKV, x265, or dual-audio files.",
        },
      ],
      prosFa: [
        "مصرف اینترنت نزدیک به صفر با حفظ ۱۰۰٪ کیفیت اصلی فیلم",
        "همگام‌سازی نرم NTP بدون لگ و پرش تصویر + بررسی تفاوت مدت‌زمان فیلم",
        "سرور داخلی وای‌فای و پشتیبانی کامل از فرمت‌های MKV/x265 در نسخه اپلیکیشن",
      ],
      consFa: [
        "در حالت فایل محلی از راه دور، هر دو نفر باید فایل فیلم را دانلود کرده باشند (اگر فقط یک نفر دارد، از «پخش زنده» استفاده کنید!)",
      ],
      stepsFa: [
        "نسخه وب Bebineem را باز کنید یا اپ اندروید/ویندوز را اجرا کنید.",
        "روی «ساخت اتاق» بزنید و لینک یا کد اتاق را برای دوستتان بفرستید.",
        "هر دو نفر فایل فیلم را انتخاب کنید (یا در یک وای‌فای، سرور محلی وای‌فای را روشن کنید).",
        "میزبان دکمه Play را می‌زند و بعد از شمارش ۳-۲-۱ با هم تماشا می‌کنید!",
      ],
      tipFa:
        "نکته طلایی: اگر در مرورگر فیلم MKV صدا نداشت، یا از اپلیکیشن ویندوز/اندروید Bebineem استفاده کنید یا از حالت «پخش زنده پنجره» استفاده کنید.",
      tipEn:
        "Pro Tip: If a browser drops audio on MKV/AC3 files, open the movie in the Bebineem Android/Windows app powered by media_kit.",
    },

    "bb-live": {
      app: "bebineem",
      pillFa: "پخش زنده بدون VPN",
      pillEn: "Live Broadcast (No VPN)",
      titleFa: "Bebineem — پخش زنده پنجره فیلم روی پورت ۴۴۳ بدون نیاز به VPN!",
      titleEn: "Bebineem — Port-443 Live Window Broadcast Without VPN",
      tagFa: "فقط میزبان فیلم داشته باشد",
      tagEn: "Only Host Needs Movie",
      bestForFa: "مناسب برای: وقتی فقط یک نفر فیلم یا سایت پخش آنلاین را دارد و می‌خواهد مستقیم برای بقیه استریم کند — آن هم بدون نیاز به VPN در ایران!",
      bestForEn: "Best for: Streaming a movie window or browser tab live to friends when only the host has it — over standard HTTPS Port 443.",
      descFa:
        "برنامه‌هایی مثل دیسکورد برای اشتراک صفحه از WebRTC و پورت‌های UDP استفاده می‌کنند که در ایران بدون فیلترشکن وصل نمی‌شوند. Bebineem این مشکل را هوشمندانه حل کرده: تصویر و صدا را با تکنولوژی MediaRecorder + MSE روی پورت معمولی وب (HTTPS/WSS پورت ۴۴۳) می‌فرستد تا بدون VPN و بدون اختلال کار کند!",
      descEn:
        "Unlike Discord/WebRTC (which breaks on restricted networks), Bebineem broadcasts your window via MediaRecorder + MSE WebM straight over standard Port-443 HTTPS/WSS so it works smoothly in Iran without a VPN.",
      whenFa:
        "چه زمانی استفاده کنیم؟ وقتی دوستتان حوصله دانلود فیلم را ندارد، یا می‌خواهید با هم یوتیوب، فوتبال آنلاین یا صفحه دسکتاپ را ببینید.",
      whenEn:
        "Use whenever guests don't have the file downloaded or you want to watch a live stream together.",
      meters: [
        { fa: "کارکرد بدون VPN در ایران", en: "Works Without VPN", val: 99 },
        { fa: "راحتی برای مهمان", en: "Guest Ease (1 Click)", val: 100 },
        { fa: "کیفیت پخش WebM", en: "WebM Stream Quality", val: 86 },
      ],
      flowSteps: [
        {
          icon: "🖥️",
          titleFa: "میزبان پنجره را انتخاب می‌کند",
          titleEn: "Host Picks Window/Tab",
          subFa: "پخش‌کننده فیلم یا تب مرورگر",
          subEn: "Player window or tab",
          captionFa: "میزبان دکمه «پخش زنده» را می‌زند و پنجره فیلم (مثلاً VLC یا تب سایت) را با تیک صدا انتخاب می‌کند.",
          captionEn: "The host clicks Live Broadcast and selects the video window or browser tab with audio.",
        },
        {
          icon: "📦",
          titleFa: "فشرده‌سازی زنده WebM",
          titleEn: "MediaRecorder WebM",
          subFa: "تبدیل لحظه‌ای تصویر و صدا",
          subEn: "Real-time chunk encoding",
          captionFa: "مرورگر تصویر و صدا را به تکه‌های سبک WebM تبدیل می‌کند تا روی اینترنت‌های خانگی ایران هم روان باشد.",
          captionEn: "Video and audio are encoded into lightweight WebM chunks optimized for everyday broadband.",
        },
        {
          icon: "🔒",
          titleFa: "عبور از پورت ۴۴۳ (WSS)",
          titleEn: "Port-443 HTTPS/WSS",
          subFa: "بدون WebRTC و بدون VPN",
          subEn: "No WebRTC • No VPN needed",
          captionFa: "بسته‌ها دقیقاً مثل ترافیک یک سایت HTTPS معمولی روی پورت ۴۴۳ رد می‌شوند؛ پس اصلاً نیازی به فیلترشکن نیست!",
          captionEn: "Chunks travel over standard encrypted Port-443 WebSockets, bypassing UDP/WebRTC blocks.",
        },
        {
          icon: "🍿",
          titleFa: "تماشای فوری مهمان‌ها",
          titleEn: "Instant Guest Playback",
          subFa: "بدون دانلود و بدون نصب",
          subEn: "Zero downloads needed",
          captionFa: "مهمان‌ها فقط لینک اتاق را باز می‌کنند و همان لحظه تصویر و صدای زنده را می‌بینند!",
          captionEn: "Guests simply open the room link and watch immediately via MSE playback.",
        },
      ],
      submodes: [
        {
          nameFa: "پخش زنده روی پورت ۴۴۳ (MediaRecorder + MSE)",
          nameEn: "Port-443 Live Broadcast (MediaRecorder + MSE)",
          tagFa: "مخصوص اینترنت ایران",
          tagEn: "VPN-Free",
          descFa:
            "چون اصلاً از WebRTC استفاده نمی‌کند، روی اینترنت همراه و خانگی ایران بدون نیاز به فیلترشکن یا سرور STUN/TURN وصل می‌شود.",
          descEn: "Avoids WebRTC completely so it connects reliably over standard HTTPS Port 443.",
          whenFa: "وقتی می‌خواهید بدون دردسر و بدون فیلترشکن صفحه فیلم را برای دوستان پخش کنید.",
          whenEn: "Best when guests don't want to download files or use a VPN.",
        },
        {
          nameFa: "حالت لینک مستقیم ویدیو (Direct URL)",
          nameEn: "Direct Video Link Mode",
          tagFa: "پخش از لینک سایت",
          tagEn: "URL Sync",
          descFa:
            "اگر لینک مستقیم دانلود فایل MP4 فیلم را دارید، کافی است لینک را در اتاق بگذارید تا برای همه هم‌زمان از همان لینک پخش شود.",
          descEn: "Paste a direct video URL so everyone streams and syncs from the same link.",
          whenFa: "وقتی لینک مستقیم دانلود فیلم در سایت‌های ایرانی یا خارجی دارید.",
          whenEn: "Handy when you have a direct MP4 link.",
        },
      ],
      prosFa: [
        "کارکرد کامل روی اینترنت ایران بدون نیاز به فیلترشکن (پورت ۴۴۳)",
        "مهمان‌ها هیچ فایلی دانلود نمی‌کنند و با یک لینک وارد می‌شوند",
        "قابل استفاده برای پخش فیلم، تب مرورگر و استریم‌های زنده",
      ],
      consFa: [
        "نسبت به حالت فایل محلی حجم اینترنت مصرف می‌کند و به سرعت آپلود میزبان بستگی دارد",
      ],
      stepsFa: [
        "وارد اتاق Bebineem شوید و گزینه «پخش زنده» را انتخاب کنید.",
        "پنجره فیلم یا تب مرورگر را انتخاب کرده و حتماً تیک «Share Audio / اشتراک صدا» را بزنید.",
        "کد اتاق را به دوستان بدهید تا مستقیم و بدون نیاز به VPN تماشا کنند.",
      ],
      tipFa:
        "نکته طلایی: برای پخش زنده، انتخاب یک «تب کروم» (Tab) نسبت به اشتراک کل صفحه دسکتاپ هم صدای تمیزتری می‌فرستد هم سرعت بهتری دارد.",
      tipEn:
        "Pro Tip: Sharing a specific Chrome Tab captures cleaner audio and smoother frame rates than sharing the full desktop.",
    },

    "bb-social": {
      app: "bebineem",
      pillFa: "ویس‌چت، چت و زیرنویس",
      pillEn: "Voice, Chat & Subtitles",
      titleFa: "Bebineem — ویس‌چت پورت ۴۴۳، چت تمام‌صفحه، زیرنویس فارسی و حالت سینما",
      titleEn: "Bebineem — Port-443 Voice Chat, Fullscreen Chat, Persian Subtitles & Cinema Mode",
      tagFa: "ویس بدون VPN + زیرنویس خودکار",
      tagEn: "VPN-Free Voice + Auto SRT",
      bestForFa: "مناسب برای: گپ زدن همزمان با فیلم، فرستادن ایموجی و نظرسنجی، و رفع خودکار مشکل زیرنویس فارسی به‌هم‌ریخته.",
      bestForEn: "Best for: Talking while watching, fullscreen side chat, floating reactions, polls, and fixing garbled Persian SRT subtitles.",
      descFa:
        "لذت فیلم دیدن دسته‌جمعی به حرف زدن و خندیدن وسطش است! Bebineem ویس‌چت زنده Opus روی پورت ۴۴۳ (بدون فیلترشکن)، چت کشویی کنار تصویر در حالت تمام‌صفحه (دقیقاً مثل Kick و YouTube Live)، حالت سینمای تاریک (🌙)، ایموجی شناور، نظرسنجی و اصلاح‌گر خودکار زیرنویس فارسی به‌هم‌ریخته دارد.",
      descEn:
        "Talk freely via Port-443 Opus voice chat (no VPN), chat inside fullscreen with a Kick/YouTube-Live style slide-out drawer, dim the lights with Cinema Mode, send floating emojis and polls, and auto-fix broken Windows-1256 Persian SRT subtitles.",
      whenFa:
        "چه زمانی به کار می‌آید؟ همیشه وسط فیلم! مخصوصاً اگر زیرنویس فارسی‌تان حروف عجیب‌غریب نشان می‌دهد، فقط فایل SRT را بکشید داخل Bebineem تا خودش خودکار درستش کند.",
      whenEn:
        "Drop any garbled Persian .srt file straight into Bebineem — it converts Windows-1256 to UTF-8 automatically.",
      meters: [
        { fa: "شفافیت ویس Opus", en: "Opus Voice Clarity", val: 95 },
        { fa: "اصلاح زیرنویس فارسی", en: "Persian SRT Fixer", val: 100 },
        { fa: "تجربه تمام‌صفحه", en: "Fullscreen UX", val: 97 },
      ],
      flowSteps: [
        {
          icon: "🎙️",
          titleFa: "ویس‌چت زنده پورت ۴۴۳",
          titleEn: "Port-443 Opus Voice",
          subFa: "با دکمه میوت سریع",
          subEn: "One-tap mute, no VPN",
          captionFa: "میکروفون را بزنید و بدون فیلترشکن با کیفیت شفاف Opus وسط فیلم با دوستانتان حرف بزنید.",
          captionEn: "Unmute to talk live over Port 443 with crisp Opus audio — zero VPN needed.",
        },
        {
          icon: "💬",
          titleFa: "چت کشویی تمام‌صفحه",
          titleEn: "Fullscreen Side Chat",
          subFa: "سبک Kick / YouTube Live",
          subEn: "Slide-out live drawer",
          captionFa: "در حالت Fullscreen، چت کنار تصویر باز و بسته می‌شود و ایموجی‌ها شناور روی صفحه می‌پرند!",
          captionEn: "Toggle side chat right inside fullscreen and send floating emoji reactions.",
        },
        {
          icon: "📝",
          titleFa: "اصلاح خودکار زیرنویس فارسی",
          titleEn: "Auto Persian SRT Fixer",
          subFa: "Windows-1256 → UTF-8 + ±0.5s",
          subEn: "Encoding & ±0.5s sync",
          captionFa: "زیرنویس‌های فارسی قدیمی به‌هم‌ریخته خودکار خوانا می‌شوند و با دکمه ±0.5 ثانیه دقیق تنظیم می‌شوند.",
          captionEn: "Automatically repairs garbled Persian encodings and lets you nudge timing by ±0.5s.",
        },
        {
          icon: "🌙",
          titleFa: "حالت سینما، صف پخش و نظرسنجی",
          titleEn: "Cinema Mode, Queue & Polls",
          subFa: "انتخاب فیلم بعدی با رأی جمع",
          subEn: "Vote on next movie",
          captionFa: "با دکمه 🌙 صفحه تاریک می‌شود و می‌توانید با نظرسنجی تصمیم بگیرید فیلم بعدی چی باشد.",
          captionEn: "Activate Cinema Mode, queue upcoming episodes, and run live room polls.",
        },
      ],
      submodes: [
        {
          nameFa: "ویس‌چت زنده Opus روی پورت ۴۴۳",
          nameEn: "Port-443 Opus Voice Chat",
          tagFa: "بدون فیلترشکن",
          tagEn: "No VPN Needed",
          descFa:
            "صدا را با کدک سبک Opus روی همان اتصال امن پورت ۴۴۳ می‌فرستد تا بدون قطعی و با مصرف حجم بسیار کم با هم صحبت کنید.",
          descEn: "Streams low-bandwidth Opus voice over Port 443 with quick mute controls.",
          whenFa: "عالی وقتی نمی‌خواهید جداگانه تماس تلفنی یا دیسکورد باز کنید.",
          whenEn: "Replaces separate phone calls or Discord during movie night.",
        },
        {
          nameFa: "اصلاح‌گر خودکار زیرنویس فارسی و تنظیم تأخیر",
          nameEn: "Automatic Persian SRT Fixer (±0.5s)",
          tagFa: "حل مشکل خرچنگ‌قورباغه!",
          tagEn: "Auto UTF-8",
          descFa:
            "خیلی از زیرنویس‌های فارسی با کدگذاری قدیمی Windows-1256 ذخیره شده‌اند و حروف نامفهوم نشان می‌دهند. Bebineem خودکار آن‌ها را به UTF-8 تبدیل می‌کند و دکمه جلو/عقب کردن زیرنویس (±0.5 ثانیه) دارد.",
          descEn: "Detects and converts legacy Windows-1256 Persian SRT files to clean UTF-8 on the fly with ±0.5s offset buttons.",
          whenFa: "برای هر فیلم خارجی با زیرنویس فارسی SRT.",
          whenEn: "Works automatically on any Persian subtitle file.",
        },
        {
          nameFa: "چت کشویی تمام‌صفحه، نظرسنجی و صف پخش",
          nameEn: "Fullscreen Side Chat, Polls & Watch Queue",
          tagFa: "سبک Kick / YouTube",
          tagEn: "Interactive Room",
          descFa:
            "در حالت تمام‌صفحه چت را مثل لایو یوتیوب کنار تصویر داشته باشید، ایموجی شناور بفرستید، برای فیلم بعدی نظرسنجی بسازید و قسمت‌های سریال را در صف پخش (Queue) بچینید.",
          descEn: "Slide-out fullscreen chat, floating emojis, live polls, Cinema Mode (🌙), and episode watch queue.",
          whenFa: "برای شب‌های فیلم و سریال دسته‌جمعی با دوستان.",
          whenEn: "Makes group movie nights interactive and fun.",
        },
      ],
      prosFa: [
        "ویس‌چت بدون نیاز به فیلترشکن داخل خود اتاق فیلم",
        "اصلاح خودکار زیرنویس‌های فارسی به‌هم‌ریخته بدون نیاز به نرم‌افزار جانبی",
        "تجربه چت و واکنش‌های زنده حتی در حالت تمام‌صفحه (Fullscreen)",
      ],
      consFa: [
        "برای استفاده از میکروفون در مرورگر، بار اول باید اجازه دسترسی به میکروفون را تأیید کنید",
      ],
      stepsFa: [
        "داخل اتاق روی آیکون زیرنویس بزنید و فایل SRT فارسی را انتخاب کنید (اگر عقب/جلو بود با ±0.5s تنظیم کنید).",
        "برای صحبت کردن، دکمه میکروفون ویس‌چت را بزنید و هر وقت خواستید میوت کنید.",
        "فیلم را تمام‌صفحه کنید و با آیکون چت، پنل کناری یا دکمه حالت سینما (🌙) را بزنید.",
      ],
      tipFa:
        "نکته طلایی: اگر وسط ویس‌چت صدای فیلم از میکروفونتان اکو می‌شد، استفاده از هندزفری باعث می‌شود صدا ۱۰ برابر شفاف‌تر و سینمایی‌تر شود!",
      tipEn:
        "Pro Tip: Wearing headphones while using voice chat eliminates movie echo completely.",
    },

    "bb-privacy": {
      app: "bebineem",
      pillFa: "حریم خصوصی و مدیریت اتاق",
      pillEn: "Privacy & Host Controls",
      titleFa: "Bebineem — ۱۰۰٪ خصوصی بدون دیتابیس، کنترل میزبان و آپدیتر سبک دیسکورد",
      titleEn: "Bebineem — 100% In-Memory Privacy, Host Controls & Animated Updater",
      tagFa: "بدون ثبت‌نام • بدون ذخیره",
      tagEn: "Zero Storage • No Sign-Up",
      bestForFa: "مناسب برای: خیال راحت از بابت حریم خصوصی، کنترل ورود مهمان‌ها و آپدیت راحت اپلیکیشن.",
      bestForEn: "Best for: Complete peace of mind — zero accounts, zero saved chats/movies, strict host controls, and resumable updates.",
      descFa:
        "سرور Bebineem اصلاً دیتابیس ندارد و ۱۰۰٪ در حافظه موقت (In-Memory) اجرا می‌شود! یعنی هیچ فیلم، پیام چت یا اطلاعات کاربری هیچ‌جا ذخیره نمی‌شود و اتاق‌های بی‌استفاده بعد از ۲ ساعت خودکار پاک می‌شوند. میزبان هم اختیار کامل دارد (تأیید ورود مهمان، کنترل اختصاصی پخش و اخراج).",
      descEn:
        "Bebineem runs 100% in-memory with zero database: no accounts, no stored movies or chat logs, a 2-minute mobile reconnect grace period, and automatic 2-hour idle room wipe — plus full host approval and anti-XSS/DoS protection.",
      whenFa:
        "چه زمانی مهم است؟ وقتی می‌خواهید یک اتاق کاملاً خصوصی با خانواده یا دوستان داشته باشید و مطمئن باشید هیچ غریبه‌ای وارد نمی‌شود و هیچ اثری باقی نمی‌ماند.",
      whenEn:
        "Turn on Host Approval when sharing a room so only invited guests can enter.",
      meters: [
        { fa: "حریم خصوصی (Zero-Log)", en: "Zero-Storage Privacy", val: 100 },
        { fa: "کنترل میزبان", en: "Host Controls", val: 97 },
        { fa: "پایداری موبایل", en: "2-Min Grace Period", val: 96 },
      ],
      flowSteps: [
        {
          icon: "🚪",
          titleFa: "اتاق بدون ثبت‌نام",
          titleEn: "No-Account Room",
          subFa: "تأیید ورود توسط میزبان",
          subEn: "Optional Host Approval",
          captionFa: "هیچ ایمیل یا شماره تلفنی نمی‌خواهد؛ میزبان می‌تواند گزینه «تأیید ورود مهمان» را روشن کند تا کسی سرزده نیاید.",
          captionEn: "Zero email or phone needed; enable Host Approval to vet everyone entering your room.",
        },
        {
          icon: "👑",
          titleFa: "کنترل‌های میزبان",
          titleEn: "Host-Only & Kick",
          subFa: "مدیریت Play/Pause و اعضا",
          subEn: "Full room moderation",
          captionFa: "میزبان می‌تواند حالت Host-Only را بزند تا فقط خودش فیلم را جلو/عقب بزند و در صورت نیاز کاربر مزاحم را اخراج کند.",
          captionEn: "Toggle Host-Only controls so guests can't accidentally pause or seek the movie.",
        },
        {
          icon: "📱",
          titleFa: "فرصت ۲ دقیقه‌ای موبایل",
          titleEn: "2-Min Mobile Grace",
          subFa: "حفظ اتاق هنگام تماس یا سوییچ اپ",
          subEn: "Survives app switches",
          captionFa: "اگر روی گوشی لحظه‌ای بین برنامه‌ها جابه‌جا شدید یا نت قطع شد، تا ۲ دقیقه جای شما و میزبانی‌تان حفظ می‌شود.",
          captionEn: "Switching apps or brief mobile drops keep your seat and host role alive for 2 full minutes.",
        },
        {
          icon: "🧹",
          titleFa: "پاک‌سازی کامل خودکار",
          titleEn: "Auto In-Memory Wipe",
          subFa: "بدون دیتابیس و بدون ردیابی",
          subEn: "Zero residual logs",
          captionFa: "پس از پایان فیلم و ۲ ساعت عدم فعالیت، کل اتاق و چت‌ها از حافظه موقت سرور کاملاً محو می‌شوند.",
          captionEn: "Idle rooms vanish completely from server memory after 2 hours with zero logs left behind.",
        },
      ],
      submodes: [
        {
          nameFa: "حافظه ۱۰۰٪ موقت (Zero-Storage) و امنیت XSS / DoS",
          nameEn: "Zero-Storage In-Memory Server + XSS/DoS Shield",
          tagFa: "حریم خصوصی کامل",
          tagEn: "Zero Logs",
          descFa:
            "هیچ دیتابیسی وجود ندارد؛ هیچ فیلم، زیرنویس یا پیامی روی سرور ذخیره نمی‌شود و لایه‌های محافظتی در برابر حملات XSS و DoS روی سرور فعال هستند.",
          descEn: "Zero database storage combined with strict input sanitization (XSS) and rate-limiting (DoS) guards.",
          whenFa: "به‌طور خودکار روی همه اتاق‌ها فعال است.",
          whenEn: "Always active on every room.",
        },
        {
          nameFa: "تأیید ورود مهمان، حالت Host-Only و اخراج",
          nameEn: "Host Approval, Host-Only & Kick",
          tagFa: "مدیریت اتاق",
          tagEn: "Moderation",
          descFa:
            "میزبان تعیین می‌کند آیا مهمان‌ها اجازه استپ/جلو زدن فیلم را داشته باشند یا خیر، و ورود هر فرد جدید می‌تواند نیازمند تأیید میزبان باشد.",
          descEn: "Keep movie night smooth by approving guests and locking playback controls to the host.",
          whenFa: "وقتی جمع شلوغ است (مثلاً ۴-۵ نفر به بالا).",
          whenEn: "Handy for larger watch parties.",
        },
        {
          nameFa: "آپدیتر درون‌برنامه‌ای سبک دیسکورد با انیمیشن روباه",
          nameEn: "Discord-Style Animated Fox Resumable Updater",
          tagFa: "اپ اندروید و ویندوز",
          tagEn: "Resumable Update",
          descFa:
            "نسخه‌های جدید اپلیکیشن اندروید و ویندوز با انیمیشن بامزه روباه و قابلیت ادامه دانلود (در صورت قطع اینترنت) مستقیم از داخل خود برنامه نصب می‌شوند.",
          descEn: "In-app updater with playful Fox animation and resumable downloads on Android and Windows.",
          whenFa: "هر وقت نسخه جدید Bebineem منتشر شود، خودکار خبرتان می‌کند.",
          whenEn: "Runs automatically when a new version drops.",
        },
      ],
      prosFa: [
        "بدون نیاز به ثبت‌نام، ایمیل، شماره موبایل یا ساخت اکانت",
        "هیچ فیلم یا پیام چتی هیچ‌جا ذخیره نمی‌شود (۱۰۰٪ In-Memory)",
        "فرصت ۲ دقیقه‌ای اتصال مجدد موبایل برای جلوگیری از بیرون افتادن ناگهانی",
      ],
      consFa: [
        "به خاطر نبود دیتابیس، پس از بسته شدن اتاق تاریخچه چت‌های قبلی نگه داشته نمی‌شود",
      ],
      stepsFa: [
        "هنگام ساخت اتاق، اگر اتاق خصوصی است گزینه «تأیید ورود میزبان» را فعال کنید.",
        "در صورت شلوغ بودن اتاق، گزینه Host-Only را بزنید تا فقط میزبان فیلم را کنترل کند.",
        "بعد از اتمام فیلم کافی است پنجره را ببندید تا همه چیز خودکار پاک شود.",
      ],
      tipFa:
        "نکته طلایی: کد اتاق را فقط برای کسانی بفرستید که می‌خواهید همراهتان باشند؛ اگر اشتباهی برای کسی رفت، با گزینه تأیید میزبان اصلاً نمی‌تواند وارد شود.",
      tipEn:
        "Pro Tip: Keep Host Approval enabled so nobody can enter even if a room code gets forwarded.",
    },
  };

  let currentApp = "pnifox";
  let currentId = "aether";
  let activeFlowIdx = 0;
  let simPlaying = true;
  let simTimer = null;

  function isEn() {
    return document.documentElement.lang === "en";
  }

  function renderAppSwitcher() {
    document.querySelectorAll("#app-switcher .app-switch-btn").forEach((btn) => {
      const app = btn.getAttribute("data-app");
      btn.classList.toggle("active", app === currentApp);
      btn.setAttribute("aria-selected", app === currentApp ? "true" : "false");
    });
  }

  function renderModuleNav() {
    const nav = document.getElementById("module-nav");
    if (!nav) return;
    const ids = APPS[currentApp].ids;
    const en = isEn();
    nav.innerHTML = ids
      .map((id) => {
        const m = MODULES[id];
        const label = en ? m.pillEn : m.pillFa;
        return `<button class="module-pill${id === currentId ? " active" : ""}" type="button" data-mod="${id}" role="tab" aria-selected="${id === currentId}"><span class="mod-dot"></span><span>${label}</span></button>`;
      })
      .join("");

    nav.querySelectorAll(".module-pill").forEach((btn) => {
      btn.addEventListener("click", () => {
        const id = btn.getAttribute("data-mod");
        selectModule(id, true);
      });
    });

    const activePill = nav.querySelector(".module-pill.active");
    if (activePill && window.innerWidth <= 760) {
      activePill.scrollIntoView({ behavior: "smooth", inline: "center", block: "nearest" });
    }
  }

  function updateFlowHighlight() {
    const mod = MODULES[currentId];
    if (!mod) return;
    const en = isEn();
    const nodes = document.querySelectorAll("#flow-track .flow-node");
    nodes.forEach((node, idx) => {
      node.classList.toggle("lit", idx === activeFlowIdx);
    });
    const cap = document.getElementById("flow-live-caption");
    const step = mod.flowSteps[activeFlowIdx];
    if (cap && step) {
      const prefix = en ? `Step ${activeFlowIdx + 1}:` : `مرحله ${activeFlowIdx + 1}:`;
      cap.innerHTML = `<strong>${prefix}</strong> <span>${en ? step.captionEn : step.captionFa}</span>`;
    }
  }

  function restartSimTimer() {
    clearInterval(simTimer);
    if (!simPlaying) return;
    simTimer = setInterval(() => {
      const mod = MODULES[currentId];
      if (!mod) return;
      activeFlowIdx = (activeFlowIdx + 1) % mod.flowSteps.length;
      updateFlowHighlight();
    }, 2600);
  }

  function updateSimButton() {
    const btn = document.getElementById("flow-sim-toggle");
    if (!btn) return;
    const en = isEn();
    if (simPlaying) {
      btn.textContent = en ? "Pause Animation" : "توقف انیمیشن";
    } else {
      btn.textContent = en ? "Play Animation" : "پخش انیمیشن";
    }
  }

  function renderStage() {
    const mod = MODULES[currentId];
    if (!mod) return;
    const en = isEn();

    const titleEl = document.getElementById("mg-title");
    const tagEl = document.getElementById("mg-tag");
    const bestEl = document.getElementById("mg-bestfor-badge");
    const descEl = document.getElementById("mg-desc");
    const whenEl = document.getElementById("mg-when");
    const metersEl = document.getElementById("mg-meters");
    const flowTrack = document.getElementById("flow-track");
    const subWrap = document.getElementById("mg-submodes-wrap");
    const subGrid = document.getElementById("mg-submodes-grid");
    const subCount = document.getElementById("mg-submodes-count");
    const prosEl = document.getElementById("mg-pros");
    const consEl = document.getElementById("mg-cons");
    const stepsEl = document.getElementById("mg-steps");
    const tipEl = document.getElementById("mg-tip");

    if (titleEl) titleEl.textContent = en ? mod.titleEn : mod.titleFa;
    if (tagEl) tagEl.textContent = en ? mod.tagEn : mod.tagFa;
    if (bestEl) bestEl.textContent = en ? mod.bestForEn : mod.bestForFa;
    if (descEl) descEl.textContent = en ? mod.descEn : mod.descFa;
    if (whenEl) whenEl.textContent = en ? mod.whenEn : mod.whenFa;

    if (flowTrack) {
      flowTrack.innerHTML = mod.flowSteps
        .map(
          (st, idx) => `
          <div class="flow-node${idx === activeFlowIdx ? " lit" : ""}" data-flow-idx="${idx}" tabindex="0" role="button">
            <span class="flow-step-num">0${idx + 1}</span>
            <div class="flow-icon-ring" aria-hidden="true">${st.icon}</div>
            <div class="flow-node-text">
              <div class="flow-node-title">${en ? st.titleEn : st.titleFa}</div>
              <div class="flow-node-sub">${en ? st.subEn : st.subFa}</div>
            </div>
          </div>`
        )
        .join("");

      flowTrack.querySelectorAll(".flow-node").forEach((node) => {
        const activate = () => {
          activeFlowIdx = Number(node.getAttribute("data-flow-idx")) || 0;
          updateFlowHighlight();
          restartSimTimer();
        };
        node.addEventListener("click", activate);
        node.addEventListener("keydown", (e) => {
          if (e.key === "Enter" || e.key === " ") {
            e.preventDefault();
            activate();
          }
        });
      });
    }

    updateFlowHighlight();
    updateSimButton();

    if (metersEl) {
      metersEl.innerHTML = mod.meters
        .map(
          (mt) => `
          <div class="meter-row">
            <div class="meter-head">
              <span>${en ? mt.en : mt.fa}</span>
              <span style="direction:ltr;">${mt.val}%</span>
            </div>
            <div class="meter-track"><div class="meter-fill" style="width:${mt.val}%"></div></div>
          </div>`
        )
        .join("");
    }

    if (subWrap && subGrid) {
      const list = mod.submodes || [];
      subWrap.style.display = list.length ? "" : "none";
      if (subCount) {
        subCount.textContent = en ? `${list.length} items` : `${list.length} بخش`;
      }
      subGrid.innerHTML = list
        .map(
          (sm) => `
          <div class="submode-card">
            <div class="submode-top">
              <span class="submode-name">${en ? sm.nameEn : sm.nameFa}</span>
              <span class="submode-tag">${en ? sm.tagEn : sm.tagFa}</span>
            </div>
            <p class="submode-desc">${(en ? sm.descEn : sm.descFa).replace(/\n/g, "<br />")}</p>
            <div class="submode-when">✦ ${en ? sm.whenEn : sm.whenFa}</div>
          </div>`
        )
        .join("");
    }

    if (prosEl) {
      prosEl.innerHTML = (en ? mod.prosEn : mod.prosFa).map((p) => `<li>${p}</li>`).join("");
    }
    if (consEl) {
      consEl.innerHTML = (en ? mod.consEn : mod.consFa).map((c) => `<li>${c}</li>`).join("");
    }
    if (stepsEl) {
      stepsEl.innerHTML = (en ? mod.stepsEn : mod.stepsFa)
        .map((st, idx) => `<li><span class="step-num">${idx + 1}</span><span>${st}</span></li>`)
        .join("");
    }
    if (tipEl) {
      tipEl.textContent = en ? mod.tipEn : mod.tipFa;
    }
  }

  function selectApp(appKey, updateHash) {
    if (!APPS[appKey]) return;
    currentApp = appKey;
    currentId = APPS[appKey].defaultId;
    activeFlowIdx = 0;
    renderAppSwitcher();
    renderModuleNav();
    renderStage();
    restartSimTimer();
    if (updateHash) {
      try {
        history.replaceState(null, "", `#${appKey === "pnifox" ? currentId : appKey}`);
      } catch (_) {}
    }
  }

  function selectModule(id, updateHash) {
    if (!MODULES[id]) return;
    currentId = id;
    currentApp = MODULES[id].app;
    activeFlowIdx = 0;
    renderAppSwitcher();
    renderModuleNav();
    renderStage();
    restartSimTimer();
    if (updateHash) {
      try {
        history.replaceState(null, "", `#${id}`);
      } catch (_) {}
    }
  }

  function applyHashRoute() {
    const raw = (window.location.hash || "").replace(/^#/, "").trim().toLowerCase();
    if (!raw) return;
    if (APPS[raw]) {
      selectApp(raw, false);
    } else if (MODULES[raw]) {
      selectModule(raw, false);
    }
  }

  function init() {
    if (!document.getElementById("module-nav")) return;

    document.querySelectorAll("#app-switcher .app-switch-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        selectApp(btn.getAttribute("data-app"), true);
      });
    });

    const simBtn = document.getElementById("flow-sim-toggle");
    if (simBtn) {
      simBtn.addEventListener("click", () => {
        simPlaying = !simPlaying;
        updateSimButton();
        if (simPlaying) {
          restartSimTimer();
        } else {
          clearInterval(simTimer);
        }
      });
    }

    const langBtn = document.getElementById("lang-toggle");
    if (langBtn) {
      langBtn.addEventListener("click", () => {
        setTimeout(() => {
          renderModuleNav();
          renderStage();
        }, 0);
      });
    }

    window.addEventListener("hashchange", applyHashRoute);

    applyHashRoute();
    renderAppSwitcher();
    renderModuleNav();
    renderStage();
    restartSimTimer();
  }

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", init);
  } else {
    init();
  }
})();
