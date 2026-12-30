## pnifox v3.3.4 — MHR-Tunnel, TunnelBear Desktop, Windows 10/11, Lighter Footprint, Battery/Data & RTL Fixes

> **سیستم‌عامل‌های پشتیبانی‌شده:**
> - **ویندوز:** مخصوص **Windows 10 و Windows 11 (۶۴ بیتی / x64)** — نصب مستقیم روی نسخه‌های قبلی (`pnifox-v3.3.4-windows-10-11-x64-setup.exe`) یا نسخه پورتابل (`pnifox-v3.3.4-windows-10-11-x64-portable.zip`)
> - **اندروید:** اندروید ۷.۰ به بالا (`arm64-v8a` برای اکثر گوشی‌های جدید، `armeabi-v7a` برای گوشی‌های قدیمی‌تر، `x86_64` برای شبیه‌سازها و `universal` همه‌منظوره) — آپدیت مستقیم روی `v3.3.3` با همان امضا
> - **لینوکس:** ۶۴ بیتی (`x64`) — پکیج `.deb` و نسخه پورتابل `.tar.gz`

### تغییرات نسخه ۳.۳.۴ (فارسی)

#### موتور جدید MHR-Tunnel، تانل‌بیر دسکتاپ و راهنمای بخش‌های اکانت‌دار
- افزودن موتور **`MHR-Tunnel`** (کانال رمزنگاری‌شده بدون نیاز به گواهی CA روی Cloudflare Worker و Google Apps Script) همراه با فایل‌های آماده `MhrTunnelWorker.js`، `MhrTunnelWrangler.toml` و `MhrTunnelCode.gs` و آموزش داخل برنامه در اندروید و دسکتاپ.
- افزودن پشتیبانی کامل **TunnelBear** در **ویندوز ۱۰/۱۱ و لینوکس** (`TunnelBearDesktopTab` + هسته‌ی `pnisingbox` با پشتیبانی OpenVPN).
- به‌روزرسانی راهنمای فارسی و انگلیسی در تمام ۶ صفحه‌ی اکانت‌دار (**Proton VPN**، **TunnelBear** و **Firefox VPN** روی اندروید و دسکتاپ): حذف اجبار به WARP برای ثبت‌نام/ورود و اضافه شدن توضیح واضح زنجیر کردن (Chain با WARP یا OpenRung در صورت محدودیت حالت Direct).

#### بهینه‌سازی مصرف اینترنت، باتری/CPU و سبک‌سازی حافظه
- غیرفعال شدن پیش‌فرض `pnifoxCoreTurboDualExit` (قابل روشن‌سازی دستی در UI)، کاهش پروب Observatory در OpenRung (`12s → 90s` و استخر `5 → 3`)، بهینه‌سازی اسکن و `KeepAlive` در MASQUE/Proton/STUN، افزودن ۲۰ دامنه‌ی ایرانی جدید به `smart_router.go` و اعمال سقف حافظه (`GOGC=50`, `GOMEMLIMIT`) و تنظیمات سبک‌تر JVM روی دسکتاپ.
- حذف `PARTIAL_WAKE_LOCK` شش‌ساعته‌ی بی‌قیدوشرط در `PniProxyService` (فقط وقتی `allowLan` روشن است)، توقف آمار و پولینگ با صفحه خاموش یا عدم فوکوس پنجره، تجمیع `LogRingBuffer` و `TrafficTelemetryBatcher`، نوشتن غیرهمگام `WindowsStore` (هر `5 MB` یا `60s` به‌جای `64 KB`) و بستن تمیز سوکت‌های معلق در `TcpOnlySocks5Sanitizer`، `LocalDpiDesyncServer` و `SniSpoofServer`.

#### اصلاح فونت، متن‌های فارسی/RTL، وایرگارد و کاهش حجم نصاب‌ها
- رفع بیرون‌زدگی و بریده‌شدن متن‌های فارسی در هدرها، داک آپدیت، دیالوگ‌ها، کارت‌ها، دراپ‌داون‌ها و ویجت اندروید؛ اصلاح جهت فیلدهای ورودی فارسی و بهبود بارگذاری فونت **Vazirmatn** روی دسکتاپ.
- پاک‌سازی خودکار اندپوینت‌های کش‌شده‌ی MASQUE هنگام سوییچ به **WireGuard / WARP-in-WARP** در Aether و اصلاحات نهایی **Proton VPN** و `OpenRung` WSS.
- فعال‌سازی R8 (`isMinifyEnabled` + `isShrinkResources`) با قواعد `-keep` کامل (شامل `ir.pni.**` و `ir.pnifox.**`)، محدودسازی ماژول‌های `jlink` دسکتاپ، فشرده‌سازی `lzma2/ultra64` در نصاب ویندوز ۱۰/۱۱، `7z -mx=9` و `GZIP=-9`.

---

### What's New in v3.3.4 (English)

> **Supported Platforms:**
> - **Windows:** **Windows 10 & Windows 11 (x64)** — in-place upgrade supported (`pnifox-v3.3.4-windows-10-11-x64-setup.exe`) and portable zip (`pnifox-v3.3.4-windows-10-11-x64-portable.zip`)
> - **Android:** Android 7.0+ (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `universal`) — seamless in-place update over `v3.3.3`
> - **Linux:** x64 (`.deb` and portable `.tar.gz`)

- **MHR-Tunnel & TunnelBear Desktop:** Added zero-CA encrypted TCP mux **`MHR-Tunnel`** (Cloudflare Worker + Apps Script assets and in-app guide) across Android & Desktop, plus full **TunnelBear Desktop** support (`TunnelBearDesktopTab` + `pnisingbox` with OpenVPN) on Windows 10/11 and Linux.
- **Updated Account Guides (6 Screens, EN/FA):** Removed mandatory WARP wording for **Proton VPN**, **TunnelBear**, and **Firefox VPN** signup/login and added clear Direct → Chain (WARP / OpenRung) troubleshooting notes on Android & Desktop.
- **Lower Data, Battery & Memory Usage:** Turned `pnifoxCoreTurboDualExit` off by default (toggleable), relaxed OpenRung Observatory (`12s → 90s`, pool `5 → 3`), tuned MASQUE/STUN/Proton retries & keepalives, added 20 Iranian direct-bypass domains in `smart_router.go`, scoped Android Proxy WakeLock to `allowLan`, paused screen-off/unfocused telemetry & loops, batched `LogRingBuffer` / `TrafficTelemetryBatcher`, debounced `WindowsStore` writes (`5 MB / 60s`), closed leaked local proxy sockets, and applied `GOGC=50` / `GOMEMLIMIT` + compact JVM heap flags.
- **Persian RTL UI, Font, WireGuard & Size Optimizations:** Fixed Persian/RTL clipping and overflow across Android screens & widget, bundled **Vazirmatn** byte-loading on Desktop, cleared auto-cached MASQUE endpoints when switching Aether to WireGuard/WARP-in-WARP, enabled Android R8 + resource shrinking with full keep rules, trimmed Desktop `jlink` modules, and upgraded Windows/Linux archive compression (`lzma2/ultra64`, `7z -mx=9`, `GZIP=-9`).

---

## pnifox v3.3.3 — No Fake-Connect, Saved WARP Hop-1, Compact Aether Links & TunnelBear mTLS

### تغییرات نسخه ۳.۳.۳ (فارسی)

#### حذف اتصال جعلی، اسکن عمیق‌تر و سوییچ خودکار HTTP/2
- افزودن بررسی واقعی عبور ترافیک (`HTTP/204`) پیش از اعلام وضعیت «متصل» در **Aether** و **Proton VPN** (اندروید و دسکتاپ) همراه با اسکن خودکار اندپوینت تازه و سوییچ مستقیم به **MASQUE HTTP/2 (TCP)** هنگام محدود بودن UDP/QUIC و تشدید مرحله‌ای `markAetherFreshScanNeeded`.
- ارتقای پیش‌فرض اسکن و نویز **MASQUE** به `BALANCED` و `GFW`، افزایش تایم‌اوت گیمینگ HTTP/3 به `28s` و محدود کردن MTU گیمینگ ویندوز به `1280..1420`.
- پاک‌سازی دقیق کش قدیمی `pnifox-gateway-cache.json` و اندپوینت Aether در صورت تایم‌اوت دیتا، بررسی null-safety قبل از ذخیره اندپوینت، و اضافه شدن `describeDeadDaemon()` برای نمایش دقیق هسته‌ی متوقف‌شده در واچ‌داگ اندروید.

#### انتخاب کانفیگ ذخیره شده WARP در لایه اول (Hop-1) و لینک فشرده Aether
- امکان انتخاب مستقیم کانفیگ‌های خالص **WARP/MASQUE** ذخیره شده از بخش سرورها در کارت **Chain Bridge** برای **Proton VPN**، **Firefox VPN** و **TunnelBear** (اندروید و دسکتاپ)، با فیلتر خودکار کانفیگ‌های دارای **Psiphon / Tor / Akamai CDN** جهت جلوگیری از باگ زنجیره.
- فشرده‌سازی لینک اشتراک **Aether v2** (`ShareLinkParser` با `AetherCompactV2` + `rawDeflate`) برای تولید لینک‌های بسیار کوتاه‌تر با حفظ سازگاری کامل با نسخه قبل.

#### بهبودهای TunnelBear، Proton VPN و راهنمای اکانت
- **TunnelBear:** دریافت و ذخیره خودکار `PrivateKey.key` رسمی برای احراز هویت **mTLS**، بررسی واقعی ایمیل و رمز با سرور قبل از ذخیره (`verifyTunnelBearCredentials`)، حفظ UDP روی پل WARP، افزودن `data_ciphers` پیش‌فرض و لاگ `debug` برای عیب‌یابی سریع‌تر.
- **Proton VPN و OpenRung:** کاهش MTU داخلی برای `stealth` در کنار `warp-wg`، دور زدن `entryIp` در حالت `wireguard` روی WinTUN، لاگ `SessionEnd` در `openrung-bridge` WSS و نمایش نکته راهنمای ثبت/ورود اکانت با VPN در تب‌های Proton، Firefox و TunnelBear.

---

### What's New in v3.3.3 (English)
- **Live Data-Plane Verification & Smart Escalation:** Pre-connect `HTTP/204` verification before entering `Connected` state in **Aether** and **Proton VPN** (Android & Desktop), automatic fresh-endpoint rescan, direct switch to **MASQUE HTTP/2 TCP** on UDP/QUIC throttling, upgraded default MASQUE `BALANCED` / `GFW` scan profile, Gaming H3 timeout `28s`, Windows Gaming MTU clamp `1280..1420`, stale gateway/endpoint cache eviction, null-safe verified endpoint caching, and `describeDeadDaemon()` watchdog reporting on Android.
- **Saved Pure-WARP Hop-1 Picker & Compact Aether v2 URIs:** Added saved **AETHER WARP** selector in **Chain Bridge** cards for **Proton VPN**, **Firefox VPN**, and **TunnelBear** (Android & Desktop) filtering out Psiphon/Tor/Akamai configs to prevent double-chain bugs, plus compact **Aether Share URI v2** (`AetherCompactV2` + `rawDeflate`).
- **TunnelBear mTLS, Proton & OpenRung Improvements:** Automatic fetch/bundling of official TunnelBear `PrivateKey.key.zip` for mTLS, real server-side credential verification before saving (`verifyTunnelBearCredentials`), UDP preservation over WARP Hop-1, fallback `data_ciphers`, `debug` logging, `stealth` MTU tuning + `wireguard` WinTUN bypass in Proton, WSS `SessionEnd` logging in `openrung-bridge`, and EN/FA VPN sign-in hint across Proton, Firefox, and TunnelBear screens.

---

## pnifox v3.3.2 — Theme Studio, Chain Bridge, Scanners, Widgets, Proton/DNS & Accounting

### تغییرات نسخه ۳.۳.۲ (فارسی)

#### استودیوی تم، رابط کاربری منظم‌تر و ویجت‌های اندروید
- افزودن **Theme Studio** کامل در تنظیمات اندروید و دسکتاپ (پریست‌ها، الگوهای پس‌زمینه و شخصی‌سازی رنگ هر لایه)، منوهای بازشو (`Dropdown`) خوانا به‌جای چیپ‌های شلوغ، جلوگیری از بیرون‌زدگی متن‌ها (`Ellipsis`) و کپی `ip:port` در اسکنر.
- افزودن **ویجت اختصاصی TunnelBear** در صفحه اصلی اندروید، همگام‌سازی زبان و وضعیت ویجت‌ها و **Quick Settings Tile** هنگام تغییر زبان/اتصال، و اصلاح جهت متن (`firstStrong`) در ویجت‌ها.

#### کنترل کامل پل زنجیره‌ای (WARP / OpenRung)، اسکنرها و رفع مسمومیت DNS
- افزودن کارت تنظیمات **Chain Bridge** (خودکار/دستی + اسکن داخلی IP تمیز و SNI) در بخش‌های Proton VPN، Firefox VPN و TunnelBear به‌همراه بررسی آماده شدن واقعی تونل لایه اول (`awaitWarpBridgeReady`)، پاک‌سازی کدهای ANSI و تشخیص دقیق خطای `AUTH_FAILED`.
- افزودن `ProtonConfigPatcher` (تنظیم `MTU 1160` در حالت زنجیره‌ای روی WARP، تغییر DNS داخلی به `udp://10.2.0.1:53` و فعال‌سازی `override_destination: true` روی `sniff`) و پاک‌سازی کش قدیمی `pnifox-gateway-cache.json` / اندپوینت Aether در صورت تایم‌اوت دیتا.
- افزودن `DnsWireCodec.resolveCleanIpv4Direct()` (DoH/DoT روی `1.1.1.1`/`1.0.0.1`/`9.9.9.9` قبل از `8.8.8.8`) و تغییر `bootstrap-dns` حالت Direct تانل‌بیر به `1.1.1.1:443`، مسدودسازی `10.10.35/36.x` و جلوگیری از استفاده از پورت UDP کش‌شده در حالت HTTP/2 MASQUE.

#### مصرف اینترنت هر اپ، مسیریابی داخلی و OpenRung WSS
- **اندروید:** تنظیم پویا و دقیق `setUnderlyingNetworks` در `PniVpnService` برای ثبت درست مصرف اینترنت هر اپلیکیشن و تشخیص صحیح شبکه محدود (Cellular/Wi-Fi).
- **مسیریابی داخلی و OpenRung WSS:** افزودن `LocalSocksRoutingPolicy`، گسترش لیست دامنه‌های ایرانی (`smart_router.go`) و حذف فرانت‌های بدون TLS دقیق از درخواست تیکت WSS در `openrung-bridge`.

---

### What's New in v3.3.2 (English)
- **Theme Studio, Cleaner UI & Android Widgets:** Full Theme Studio (presets, patterns, per-layer colors), clean dropdown pickers, `TextOverflow.Ellipsis` guards, `ip:port` Scanner copy, new **TunnelBear home-screen widget**, live language/section sync for widgets & **Quick Settings Tile**, and `firstStrong` widget text direction.
- **Chain Bridge Controls & Scanners:** Manual/auto **WARP MASQUE** & **OpenRung** cards in Proton VPN, Firefox VPN, and TunnelBear with inline clean IP/SNI scanners, real Hop-1 readiness checks (`awaitWarpBridgeReady`), ANSI stripping, and improved `AUTH_FAILED` diagnostics.
- **Proton, Aether & DNS Hardening:** Added `ProtonConfigPatcher` (WARP-chained WG MTU `1160`, `udp://10.2.0.1:53` DNS, `override_destination: true`), stale gateway/endpoint cache eviction after data-plane timeout, `DnsWireCodec.resolveCleanIpv4Direct()` (Cloudflare/Quad9/DoT before Google), Cloudflare `1.1.1.1:443` Direct bootstrap DoH for TunnelBear, `10.10.35/36.x` poisoning detection, and HTTP/2 MASQUE port guard (`443`/`8443`).
- **Per-App VPN Accounting, Routing & OpenRung WSS:** Dynamic `setUnderlyingNetworks` binding on Android, `LocalSocksRoutingPolicy`, expanded Iranian direct-bypass suffixes in `smart_router.go`, and strict exact-TLS broker filtering for `openrung-bridge` WSS tickets.

---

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
