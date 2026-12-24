## pnifox v3.3.1 — TunnelBear (OpenVPN), Proton VPN & Psiphon Fixes, Android UX & Stability Audit

### تغییرات نسخه ۳.۳.۱ (فارسی)

#### موتور جدید TunnelBear / OpenVPN (اندروید)
- افزودن پشتیبانی کامل از **TunnelBear (OpenVPN)** در اندروید همراه با **راهنمای قدم‌به‌قدم فارسی** داخل اپ، واردسازی امن فایل `.ovpn`/`.zip` و دانلودر کانفیگ.
- پشتیبانی از مسیرهای **OpenRung**، **WARP** و **Direct**، شناسایی سریع خطای **`AUTH_FAILED`** (بدون حلقه تلاش مجدد ۶ برابری)، بررسی اتصال واقعی `HTTP` پیش از اعلام «متصل»، افزودن `bootstrap-dns` (`udp://8.8.8.8:53`) در حالت Direct و حذف گواهی ناقص کلاینت.
- توجه: رابط کاربری و موتور کامل TunnelBear در نسخه `3.3.1` فقط روی **اندروید** فعال است.

#### اصلاحات اساسی Proton VPN
- رفع انتخاب آی‌پی و پورت اختصاصی WireGuard UDP (`WGIP`/`WGPort`)، تنظیم صحیح SNI، واچ‌داگ قطع دریافت در حالت Stealth (۱۰ ثانیه) و محدود کردن کاندیداهای همزمان OpenRung.
- کاهش MTU داخلی WireGuard به **`1080` (WARP UDP)** و **`1200` (Stealth/Direct)**، تنظیم `udp_fragment: true`، تغییر DNS داخلی به **`tcp://8.8.8.8:53`** (مسیر `8.8.8.8/32`)، مسدودسازی نشت IPv6 و حفظ **MTU بیرونی TUN حداقل `1280`** روی اندروید ۱۳ به بالا.

#### اصلاح سایفون (Psiphon)، Aether و تجربه کاربری (اندروید)
- فیلتر کشورهایی که واقعاً در سایفون پشتیبانی می‌شوند (`psiphonOnly()`) تا انتخاب کشور ناموجود (مثل ترکیه) باعث خطا نشود، به‌همراه **Fallback خودکار به `AUTO`** در صورت ناموجود بودن لوکیشن.
- باز شدن مستقیم تب موتور فعال با لمس نوتیفیکیشن، انتظار برای دریافت مشخصات سرور واقعی Mozilla پیش از نمایش وضعیت «متصل» در **Firefox VPN**، افزودن آیکن **Monochrome** برای اندروید ۱۳/۱۴+، منوی کشویی تلگرامی، انتقال **تنظیمات** به نوار پایین و تبدیل اسکنر به پنل بازشو.

#### ایمنی، پایداری و بهبودهای چندپلتفرمی
- رفع باگ‌های بحرانی و امنیتی مراحل ۱ تا ۳ در هسته‌های Go، بخش مشترک، اندروید، ویندوز و لینوکس؛ Fallback خودکار IPv6 به IPv4 در Aether، پین کردن گواهی ریشه IODA، بهبود واچ‌داگ‌ها، به‌روزرسانی امن‌تر و اصلاحات لاگ دستگاه.

---

### What's New in v3.3.1 (English)
- **TunnelBear / OpenVPN Engine (Android):** Added OpenVPN support (`with_openvpn`) with an in-app Persian setup guide, safe `.ovpn`/`.zip` importer, `OpenRung`/`WARP`/`Direct` modes, `udp://8.8.8.8:53` Direct bootstrap DNS, real `HTTP` readiness probe, and fast `AUTH_FAILED` abort without 6x retry loops. *(UI/engine is Android-only in v3.3.1.)*
- **Proton VPN Reliability Fixes:** Proper `WGIP`/`WGPort` endpoint selection for WireGuard UDP, SNI preservation with dial proxy, 10s Stealth rx-stall watchdog, inner WG MTU `1080` (`warp-wg`) / `1200` (`stealth`/`direct`), `udp_fragment: true`, `tcp://8.8.8.8:53` tunnel DNS (`8.8.8.8/32`), IPv6 leak rejection, and Android TUN outer MTU `>= 1280` enforcement.
- **Psiphon & Region Catalog Fix:** Wired `psiphonOnly()` region filtering into Android and Desktop pickers, plus `ErrRegionUnavailable` and automatic `AUTO` fallback in `pnifox-core` / Android Aether.
- **Android UX & Adaptive Icon:** Notification tap routes directly to the active VPN tab, Firefox VPN waits for real Mozilla server metadata before marking Connected, Android 13/14+ monochrome adaptive icon, Telegram-style navigation drawer, bottom-bar Settings, and slide-in Scanner overlay.
- **Stage 1–3 Hardening:** Cross-platform fixes across Go cores, shared configs, Android, Windows, and Linux (Aether IPv6→v4 fallback, OpenRung `fallbackTag`, IODA root CA pinning, updater/backup safety, and improved diagnostics).

---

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
