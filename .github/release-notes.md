## pnifox v3.3.4 — Real H2/H3 MASQUE SNI Scanners, TunnelBear WARP TCP-443 Fix, Live Firefox Reconnect & Full UI/RTL Polish

### تغییرات نسخه ۳.۳.۴ (فارسی)

#### اسکنر واقعی SNI برای MASQUE HTTP/2 و HTTP/3 (اندروید و دسکتاپ)
- **رفع کامل خطای اسکنر HTTP/2 (TCP):** انطباق با رفتار واقعی Cloudflare MASQUE در حالت بدون mTLS (`SETTINGS_ENABLE_CONNECT_PROTOCOL = 0`) و ارسال درخواست استاندارد `GET /` به‌جای نقض RFC 8441، همراه با انتخاب خودکار پورت TCP سالم (`443`/`8443`/`8095`) و فالبک خودکار Endpoint.
- **اسکنر واقعی HTTP/3 (QUIC) با دور زدن DPI:** تزریق خودکار **RFC 5389 STUN Binding Request** و **UDP Noise** پیش از ارسال پکت QUIC v1 Initial (مشابه `pnifox-core` و `aether --noize gfw`)، افزودن پورت‌های زنده (`443`، `4500`، `500`، `1701`) و کشف هوشمند Endpoint با دو SNI کمکی.

#### TunnelBear، Firefox VPN و OpenRung (اندروید و دسکتاپ)
- **TunnelBear روی پل WARP:** انتخاب خودکار **TCP 443** در حالت `auto` برای جلوگیری از بلک‌هول شدن UDP در `MTU=1280` و استفاده از `ovpn-dns` سریع (`udp/53`) داخل تونل؛ دانلود خودکار بسته سرورهای TunnelBear در دسکتاپ از طریق پورت SOCKS5 تونل فعال (مثلاً Firefox VPN).
- **Firefox VPN:** اعمال زنده تنظیمات و اتصال مجدد خودکار هنگام تغییر لوکیشن یا پارامترها در دسکتاپ، بهبود کنتراست هدر و پایداری نشست‌ها.
- **OpenRung و DNS:** نمایش تمیز نام رله‌ها، بهبود پایداری اسکنر DNS و تونل تک‌کلیک DNS (DNSTT/MASQUE).

#### سازگاری ویندوز ۱۰ و ۱۱، نام‌گذاری نسخه‌دار فایل‌ها و اصلاحات رابط کاربری (RTL)
- **فایل‌های دانلودی با نام برنامه و نسخه:** تمام فایل‌های ریلیز اکنون شامل نام `pnifox` و شماره نسخه (`v3.3.4`) هستند و نسخه ویندوز به‌صورت صریح با برچسب **Windows 10 & 11 (64-bit)** منتشر می‌شود (`pnifox-v3.3.4-windows-10-11-x64-setup.exe` و `pnifox-v3.3.4-windows-10-11-x64-portable.zip`).
- اصلاح واحدهای فارسی و جهت‌دهی صحیح آدرس‌های IPv6 (Bidi)، رفع بریدگی متن در منوهای بازشو (`Dropdown`)، پیام خطای دقیق بر اساس پروتکل (`H3` در برابر `H2`) و پایدارسازی کامل بخش‌های اندروید و ویندوز/لینوکس.

---

### What's New in v3.3.4 (English)
- **Real MASQUE H2 & H3 SNI Scanners (Android & Desktop):** Fixed RFC 8441 `EOF` on anonymous Cloudflare MASQUE HTTP/2 probes (`SETTINGS_ENABLE_CONNECT_PROTOCOL=0` -> clean `GET /` verification + TCP port guard/fallback), and upgraded the HTTP/3 (QUIC) SNI scanner with **RFC 5389 STUN Binding Request** preambles, **UDP noise** retry escalation, live-verified ports (`443`/`4500`/`500`/`1701`), and dual-SNI endpoint discovery.
- **TunnelBear & Firefox VPN Upgrades:** TunnelBear over WARP now defaults to **TCP 443** in `auto` mode (eliminating `MTU=1280` UDP blackholing) with fast in-tunnel UDP/53 DNS; Desktop TunnelBear bundle downloads automatically route through the active tunnel's local SOCKS5 port; Firefox VPN auto-reconnects when live settings are applied on Desktop.
- **Windows 10 & 11 Labeling & Versioned Release Assets:** All release downloads now carry the app name and version (`pnifox-v3.3.4-...`), with Windows 64-bit installer and portable builds explicitly labeled for **Windows 10 & 11** (`pnifox-v3.3.4-windows-10-11-x64-setup.exe` / `pnifox-v3.3.4-windows-10-11-x64-portable.zip`).
- **UI, RTL & Stability Polish:** Polished Persian RTL units, IPv6 bidi rendering, dropdown wrapping, Firefox header contrast, OpenRung relay titles, and transport-aware H2/H3 scanner status messages across Android and Desktop.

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
