## pnifox v3.3.0 — Default HTTP/3 + Firewall Noise, MASQUE-in-MASQUE Voice Calls, Gaming QUIC v2 & IODA Radar Fix

### تغییرات نسخه ۳.۳.۰ (فارسی)

#### پیش‌فرض سراسری HTTP/3 + نویز Firewall (اندروید و دسکتاپ)
- **اتصال سریع، رفع تحریم AI (ChatGPT و پرچم)، آی‌پی ثابت و تمام سناریوها:** پروتکل پیش‌فرض MASQUE در کل اپ از HTTP/2 به **HTTP/3 (QUIC)** و پروفایل نویز از خاموش به **Firewall** ارتقا یافت تا در شبکه ایران اتصال سریع‌تر و پایدارتر برقرار شود (کاربران همچنان می‌توانند هر زمان از تنظیمات پیشرفته آن را تغییر دهند).
- **مایگریشن خودکار کاربران فعلی:** کاربرانی که از نسخه‌های قبلی آپدیت می‌کنند به‌صورت خودکار و یک‌باره روی `HTTP/3 + Firewall` منتقل می‌شوند بدون نیاز به پاک کردن دیتای اپ.

#### تماس صوتی پایدار تلگرام و واتساپ (MASQUE-in-MASQUE)
- دکمه تک‌کلیک **«تماس صوتی تلگرام (MASQUE-in-MASQUE)»** به‌جای WARP-in-WARP قدیمی (که به محدودیت ۱۰ ثانیه‌ای UDP وایرگارد می‌خورد)، اکنون روی دولایه تو در توی **`MASQUE-in-MASQUE (--mim)` + `HTTP/3` + نویز `Firewall` + `Fragment` + `MTU 1280`** (و Auto-TUN در دسکتاپ) اجرا می‌شود.

#### ارتقای بخش گیمینگ و رادار اینترنت ایران
- **گیمینگ (`AETHER_UDP_QUIC`):** پیش‌فرض روی **`HTTP/3 (QUIC v2)` + نویز `Firewall` + `MTU 1280`** تنظیم شد و در صورت مسدود بودن UDP بعد از ۱۵ ثانیه به‌طور خودکار روی HTTP/2 سوییچ می‌کند.
- **رادار اینترنت ایران (IODA):** رفع خطای گواهی SSL روی اندروید برای `api.ioda.inetintel.cc.gatech.edu` تا وضعیت BGP اپراتورهای ایران دوباره با دقت نمایش داده شود.
- **خوانایی رابط کاربری:** افزایش ظرفیت خطوط کارت‌های صفحه اصلی (اندروید و دسکتاپ) برای جلوگیری از بریده شدن متن دکمه‌ها.

---

### What's New in v3.3.0 (English)
- **Global HTTP/3 + Firewall Noise Default (Android & Desktop):** Switched default MASQUE transport from HTTP/2 to **HTTP/3** and default noise profile to **Firewall** across Fast Unblock, AI / Country Unblock, 2-hop IP, DNS auto-tunnel, and all scenarios, with automatic one-time migration for existing installs.
- **Stable Telegram & WhatsApp Voice Calls:** Migrated the 1-tap Voice Call preset from WireGuard WARP-in-WARP to dual nested **MASQUE-in-MASQUE (`--mim`) over HTTP/3 + Firewall noise + Fragment + MTU 1280** (with automatic TUN mode on Desktop).
- **Gaming Tunnel Upgrade:** Gaming WARP UDP/QUIC mode now defaults to **HTTP/3 (`quicV2Enabled = true`) + Firewall noise + `udpMtu = 1280`** with 15s automatic fallback to HTTP/2 when UDP is blocked.
- **Iran Internet Radar (IODA) Fix:** Added scoped TLS trust fallback strictly for `api.ioda.inetintel.cc.gatech.edu` on Android to resolve `CertPathValidatorException` on older trust stores.
- **UI Polish:** Expanded beginner goal tile line limits on Android and Desktop so titles and subtitles never clip or ellipsize.
