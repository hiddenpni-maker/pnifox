<div align="center">

<img src="app/src/main/res/drawable-nodpi/pni_fox_logo.png" alt="pnifox Logo" width="136" />

<h1>pnifox — Persian Network Intelligence</h1>

<p>
<strong>کلاینت بومی و جعبه‌ابزار جامع اندروید، ویندوز و لینوکس برای عبور از محدودیت‌های شبکه، بهینه‌سازی گیمینگ و اسکن IP تمیز</strong><br/>
<em>All-in-One Native Android, Windows &amp; Linux Multi-Core Anti-Censorship Client, Pure-Go <code>pnifox-core</code>, Gaming DNS Optimizer &amp; Clean-IP Scanner</em>
</p>

<p>
<a href="#screenshots"><strong>🖥️ پیش‌نمایش برنامه</strong></a> •
<a href="#downloads"><strong>⬇️ دانلود (Android · Windows · Linux)</strong></a> •
<a href="#features-fa"><strong>🇮🇷 معرفی فارسی</strong></a> •
<a href="#features-en"><strong>🇬🇧 English Guide</strong></a> •
<a href="#architecture"><strong>🏗️ معماری</strong></a> •
<a href="https://hiddenpni-maker.github.io/pnifox/"><strong>🌐 وب‌سایت راهنما</strong></a> •
<a href="https://github.com/hiddenpni-maker/pnifox/issues/new/choose"><strong>🐛 گزارش باگ</strong></a> •
<a href="https://t.me/otaqe_pni"><strong>📢 تلگرام @otaqe_pni</strong></a> •
<a href="#donate"><strong>💛 حمایت مالی / Donate</strong></a>
</p>

<p>
<a href="https://github.com/hiddenpni-maker/pnifox/actions/workflows/build-pni.yml">
  <img alt="Build &amp; Release pnifox (Android + Windows + Linux)" src="https://github.com/hiddenpni-maker/pnifox/actions/workflows/build-pni.yml/badge.svg" />
</a>
<a href="https://github.com/hiddenpni-maker/pnifox/releases/latest">
  <img alt="Latest Release" src="https://img.shields.io/github/v/release/hiddenpni-maker/pnifox?style=flat-square&color=10b981&label=Release" />
</a>
<a href="https://github.com/hiddenpni-maker/pnifox/releases">
  <img alt="Total Downloads" src="https://img.shields.io/github/downloads/hiddenpni-maker/pnifox/total?style=flat-square&color=278CFF&label=Downloads" />
</a>
<a href="https://github.com/hiddenpni-maker/pnifox/stargazers">
  <img alt="GitHub Stars" src="https://img.shields.io/github/stars/hiddenpni-maker/pnifox?style=flat-square&color=eab308" />
</a>
<a href="LICENSE">
  <img alt="License: GPL-3.0" src="https://img.shields.io/github/license/hiddenpni-maker/pnifox?style=flat-square&color=6366f1" />
</a>
</p>

<p>
<img alt="Android 7.0+" src="https://img.shields.io/badge/Android-7.0%2B%20(API%2024%2B)-34d399?style=flat-square&logo=android&logoColor=white" />
<img alt="Windows 10/11" src="https://img.shields.io/badge/Windows-10%20%2F%2011%20(x64)-0078D6?style=flat-square&logo=windows&logoColor=white" />
<img alt="Linux x64" src="https://img.shields.io/badge/Linux-x64%20(.deb%20%2F%20tar.gz)-FCC624?style=flat-square&logo=linux&logoColor=black" />
<img alt="Kotlin & Compose" src="https://img.shields.io/badge/Kotlin%20%2B%20Compose-Material%203-7F52FF?style=flat-square&logo=kotlin&logoColor=white" />
<img alt="Go 1.26 pnifox-core" src="https://img.shields.io/badge/Go-1.26%20pnifox--core-00ADD8?style=flat-square&logo=go&logoColor=white" />
<a href="https://t.me/otaqe_pni">
  <img alt="Telegram Channel" src="https://img.shields.io/badge/Telegram-@otaqe__pni-26A5E4?style=flat-square&logo=telegram&logoColor=white" />
</a>
</p>

</div>

---

<a name="screenshots"></a>

## 🖥️ نمای برنامه / App Preview (Desktop & Android)

<div align="center">

### 💻 نمای دسکتاپ / Windows &amp; Linux Desktop

<img src="docs/assets/pnifox-desktop.png" alt="pnifox Windows Desktop Client — Spatial OS" width="920" />

<sub>نمای واقعی کلاینت دسکتاپ <strong>pnifox</strong> (رابط Spatial OS، حالت WinTUN کامل، Firefox VPN، انتخاب کشور با پرچم‌های وکتوری، کارت‌های اتصال سریع و بایپس سایت‌های ایرانی)</sub>

<br/><br/>

### 📱 نمای اندروید / Android Mobile UI

<img src="docs/assets/pnifox-android-showcase.png" alt="pnifox Android UI Showcase — Unblock Home, Speedtest GO &amp; Pro Multi-CDN IP Scanner" width="920" />

<sub>نمای نسخه اندروید <strong>pnifox</strong> — صفحه اصلی با کارت‌های هدف‌محور و روباه نارنجی · تست سرعت واقعی Ookla/Cloudflare و آمار مصرف · اسکنر حرفه‌ای چندمعیاره IP و TLS</sub>

</div>

---

<a name="downloads"></a>

## ⬇️ دانلود آخرین نسخه / Download Latest Release

تمام فایل‌های نصبی مستقیماً از طریق GitHub Actions بیلد و همراه با فایل‌های هش `SHA-256` منتشر می‌شوند (و از داخل خود برنامه نیز به‌صورت درون‌برنامه‌ای با دانلود قابل ادامه `HTTP Range 206` و بررسی خودکار ABI و SHA-256 قابل دریافت و نصب هستند):

| پلتفرم / Platform | معماری / Variant | فایل ریلیز / Release Asset (`v3.3.4`) | لینک دانلود مستقیم / Direct Download |
| :--- | :--- | :--- | :--- |
| **Android (پیشنهادی)** | `arm64-v8a` (گوشی‌های مدرن ۶۴ بیتی) | `pnifox-v3.3.4-arm64-v8a.apk` | [**⬇️ دانلود APK**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-arm64-v8a.apk) |
| **Android (۳۲ بیتی)** | `armeabi-v7a` (گوشی‌های قدیمی‌تر) | `pnifox-v3.3.4-armeabi-v7a.apk` | [**⬇️ دانلود APK**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-armeabi-v7a.apk) |
| **Android (همه‌کاره)** | `universal` (تمام معماری‌ها) | `pnifox-v3.3.4-universal.apk` | [**⬇️ دانلود Universal**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-universal.apk) |
| **Android (شبیه‌ساز / x64)** | `x86_64` | `pnifox-v3.3.4-x86_64.apk` | [**⬇️ دانلود APK**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-x86_64.apk) |
| **Windows 10 و 11 (نصاب ۶۴ بیتی)** | `Windows 10 / 11 x64 Installer` | `pnifox-v3.3.4-windows-10-11-x64-setup.exe` | [**⬇️ دانلود نصاب ویندوز ۱۰/۱۱**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-windows-10-11-x64-setup.exe) |
| **Windows 10 و 11 (پرتابل ۶۴ بیتی)** | `Windows 10 / 11 x64 Portable` | `pnifox-v3.3.4-windows-10-11-x64-portable.zip` | [**⬇️ دانلود پرتابل ویندوز ۱۰/۱۱**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-windows-10-11-x64-portable.zip) |
| **Linux x64 (نصاب)** | `Debian / Ubuntu (.deb)` | `pnifox-v3.3.4-linux-x64.deb` | [**⬇️ دانلود بسته DEB**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-linux-x64.deb) |
| **Linux x64 (پرتابل)** | `x64 Portable (.tar.gz)` | `pnifox-v3.3.4-linux-x64-portable.tar.gz` | [**⬇️ دانلود نسخه پرتابل**](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/pnifox-v3.3.4-linux-x64-portable.tar.gz) |

<details>
<summary><strong>🔐 بررسی صحت فایل‌ها با SHA-256 / Verify Release Checksums</strong></summary>

* Android checksums: [`SHA256SUMS.txt`](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/SHA256SUMS.txt)
* Windows checksums: [`SHA256SUMS-windows.txt`](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/SHA256SUMS-windows.txt)
* Linux checksums: [`SHA256SUMS-linux.txt`](https://github.com/hiddenpni-maker/pnifox/releases/latest/download/SHA256SUMS-linux.txt)

```powershell
# Windows PowerShell
Get-FileHash .\pnifox-v3.3.4-windows-10-11-x64-setup.exe -Algorithm SHA256
```

```bash
# Linux / macOS / Termux
sha256sum -c SHA256SUMS-linux.txt
```

</details>

---

## ⚡ مقایسه سریع هسته‌ها و حالت‌های اتصال / Core Engines Matrix

| بخش / Section | هسته زیرین / Backend Engine | بدون سرور؟ (Zero-Server) | پلتفرم‌ها / Platforms | توضیح کاربرد / Best Use Case |
| :--- | :--- | :---: | :---: | :--- |
| **PNIFOX Core (`v1.0.1`)** | Pure-Go MASQUE (H3+STUN / H2) · Gateway Cache · Opera VPN &amp; Psiphon CleanExit · Native TUN | ✅ بله | Android · Windows · Linux | روتر ۳مسیره (بایپس ایران، خروج خارجی AI/تحریمی، تانل پرسرعت) + تماس صوتی تلگرام (`UDP`) |
| **Unblock (Aether `v2.5`)** | MASQUE (HTTP/2 &amp; H3) · WARP · Psiphon CDN · Tor | ✅ بله | Android · Windows · Linux | رابط ساده هدف‌محور + پرچم ۳۶ کشور + Akamai TLS Cascade + ذخیره هوشمند Endpoint |
| **Firefox VPN** | Mozilla IP Protection (Fastly HTTP/2-3 + پل ایرانسل + ECH + اعمال زنده تنظیمات) | ✅ با اکانت رایگان موزیلا | Android · Windows 10/11 · Linux | IP تمیز خارجی برای AI و استریم + مدیریت چند اکانت + اتصال مجدد خودکار هنگام تغییر تنظیمات |
| **TunnelBear (OpenVPN)** | OpenVPN (`sing-box` + پل WARP TCP-443 / OpenRung / Direct + mTLS) | ✅ با اکانت رایگان تانل‌بر | Android · Windows 10/11 · Linux | ۴۴+ کشور + دانلود یک‌کلیکی سرورها از طریق تونل فعال + تشخیص سریع `AUTH_FAILED` + ویجت اندروید |
| **Proton VPN** | WireGuard &amp; Stealth روی پل زنجیره‌ای WARP / OpenRung (`ProtonConfigPatcher`) | ✅ با اکانت رایگان پروتون | Android · Windows 10/11 · Linux | دسترسی پایدار به سرورهای رایگان پروتون در ایران با تنظیم خودکار MTU و DNS داخلی |
| **OpenRung (VLESS Reality)** | رله مستقیم و بروکر WSS (`libopenrung` + Xray Reality) | ✅ بله (بدون نیاز به سرور) | Android · Windows 10/11 · Linux | اتصال مستقیم و سریع بدون کانفیگ + قابل استفاده به‌عنوان پل لایه اول (Chain Bridge) |
| **Custom Servers** | Xray-core &amp; `sing-box 1.14+` | ❌ کانفیگ شخصی/ساب | Android · Windows · Linux | `VLESS`، `Reality`، `Hy2`، `TUIC v5`، `AnyTLS`، `WG` + ورکر یک‌کلیکی + بکاپ QR + تست ۲۰۴ |
| **SlipNet DNS Pro** | اسکن نشتی ۵۳ (بدون ICMP) · `DoT (:853)` · `DoH` · اسکنر CIDR + `tg://socks` / پروکسی `ee` | ✅ / لینک `slipnet://` | Android · Windows · Linux | تشخیص مسمومیت DNS، تست رنج‌های آماده، تست FakeTLS پروکسی تلگرام و هات‌اسپات QR |
| **MasterHttpRelay** | `mhrv-rs` (Apps Script / SNI Front) | رله شخصی گوگل | Android · Windows · Linux | رله امن روی زیرساخت Google Apps Script و SNI Front |
| **Gaming &amp; DPI** | Local TLS Desync (Pure TCP SNI Split) + DNS Spy + STUN NAT | ✅ بله | Android · Windows · Linux | کاهش پینگ واقعی TLS، تشخیص جعل DNS (`10.10.34.x`) و رفع تحریم بازی |

---

<a name="features-fa"></a>

## 🇮🇷 معرفی امکانات کلیدی (فارسی)

**pnifox** یک کلاینت بومی و چندسکویی برای **اندروید** (Jetpack Compose Material 3)، **ویندوز** (`WinTUN` / System Proxy) و **لینوکس** (`.deb` / `.tar.gz` با `Linux TUN` و پروکسی GNOME/KDE) است که موتور اختصاصی Go (`pnifox-core`)، تونل‌های پرسرعت، اسکن IP/DNS و بهینه‌ساز گیمینگ را در یک رابط کاربری دوزبانه (فارسی/انگلیسی) گرد هم آورده است:

* **🦊 هسته اختصاصی Pure-Go `pnifox-core` (`v1.0.1`):**
  * **اتصال فوق‌سریع MASQUE + Gateway Cache:** پشتیبانی از Cloudflare WARP MASQUE روی `HTTP/3 (QUIC) + STUN` با اتصال مجدد زیر ۱ ثانیه، سوییچ خودکار **H3 به H2 + TLS Fragment** روی وای‌فای/شبکه‌های محدودکننده UDP، و **Layer-3 Psiphon Fallback** در صورت مسدودی رنج‌های MASQUE.
  * **روتر هوشمند ۳مسیره و انتخاب‌گر خروج سرویس (`Service Exit Switcher`):** تفکیک خودکار ترافیک ایران (`.ir` و بانک‌ها/سرویس‌های داخلی بدون `.ir`)، خروج خارجی تمیز (**Opera VPN over WARP** و **Embedded Psiphon**) ویژه سرویس‌های هوش مصنوعی (`ChatGPT`، `Gemini`، `Claude`) بدون نشت IP ایران، و تانل سریع برای دانلود و استریم.
  * **تماس صوتی/تصویری تلگرام و امنیت محلی:** پشتیبانی کامل از `RFC 1928 SOCKS5 UDP ASSOCIATE` برای تماس‌های تلگرام و VoIP، مسدودسازی هوشمند `UDP/443 (QUIC)` جهت جلوگیری از نشت آی‌پی در مرورگر، حالت بومی **Go Layer-3 TUN**، احراز هویت `RFC 1929` روی لوکال‌هاست، SPKI Pinning و اسنیف بومی TLS SNI / HTTP Host.
* **🛡️ رفع فیلتر ساده برای همه (`Spatial OS` + `Aether v2.5`):**
  * طراحی هدف‌محور (۴ کارت روشن)، مسکات روباه نارنجی انیمیشنی، نوار شیشه‌ای پایین و سوایپ نرم صفحات، پرچم‌های وکتوری ۳۶+ کشور، اسکن عمیق مودم (`Akamai TLS Cascade`) و کش خودکار Endpoint با نمایش Exit IP و پینگ ۲۰۴.
* **📡 اسکنر پیشرفته `SlipNet DNS Pro` و بسته نجات تلگرام:**
  * اسکنر CIDR و بازه IP برای `Iran ISP Leak`، `Gaming`، `Global Anycast` و `Cloudflare Subnet`، تست واقعی `DoT (:853)` و `DoH` با راهنمای ساده دوزبانه، واردکننده لینک `slipnet://`، دکمه یک‌کلیکی `tg://socks`، تستر FakeTLS پروکسی‌های `ee` و اشتراک هات‌اسپات `Allow LAN (0.0.0.0)` با QR (بدون وابستگی به `dnstt` منسوخ).
* **🦊 بخش‌های اختصاصی `Firefox VPN`، `TunnelBear (OpenVPN)`، `Proton VPN` و `OpenRung`:**
  * **Firefox VPN (موزیلا):** اتصال Fastly HTTP/2 و HTTP/3 با IP تمیز، مدیریت چند اکانت، اعمال زنده تنظیمات با اتصال مجدد خودکار و **پل زنجیره‌ای (Chain Bridge)** برای ایرانسل و وای‌فای.
  * **TunnelBear (OpenVPN):** پشتیبانی کامل روی **اندروید و ویندوز ۱۰/۱۱ و لینوکس** برای ۴۴+ کشور، انتخاب خودکار **TCP 443** روی پل WARP (بدون بلک‌هول شدن UDP در `MTU=1280`)، دانلود خودکار بسته سرورها از طریق تونل فعال، بررسی اعتبار اکانت و ویجت اختصاصی صفحه اصلی اندروید.
  * **Proton VPN و OpenRung (VLESS Reality):** اتصال پایدار WireGuard/Stealth پروتون روی پل WARP یا OpenRung با پچ خودکار MTU/DNS، به‌همراه رله‌های آماده و بدون نیاز به سرور OpenRung.
* **🔍 اسکنر واقعی SNI برای MASQUE (`HTTP/2` و `HTTP/3 QUIC`) و استودیوی تم (`Theme Studio`):**
  * اسکن واقعی `HTTP/2 (TCP)` و `HTTP/3 (QUIC)` با تزریق **STUN Binding Request + UDP Noise** جهت دور زدن DPI اپراتورها، انتخاب کانفیگ ذخیره شده WARP به‌عنوان لایه اول (`Saved WARP Hop-1`) و لینک اشتراک فشرده Aether v2.
  * **Theme Studio** کامل برای شخصی‌سازی رنگ‌ها و الگوهای پس‌زمینه، ویجت‌های صفحه اصلی اندروید و Quick Settings Tile همگام با زبان و وضعیت اتصال.
* **🎮 گیمینگ، ضدDPI محلی و تست سرعت واقعی (`Ookla + Cloudflare`):**
  * تشخیص مسموم‌سازی DNS (`10.10.34.x`)، تست واقعی `TLS Handshake` سرورهای بازی روی TUN (بدون اعداد فیک `1ms`)، ضدDPI محلی با **Pure TCP SNI Split**، تشخیص نوع NAT با STUN و تست سرعت حرفه‌ای همراه با **سنجش Bufferbloat (A+..F)**، پینگ ۱-RTT و مقایسه ۵ تست اخیر.
* **🌐 سرورهای شخصی، دیپلوی ورکر کلودفلر و انتقال بین دستگاه‌ها (`Servers`):**
  * پشتیبانی از `VLESS`، `VMess`، `Trojan`، `Shadowsocks`، `Hysteria2`، `TUIC v5`، `AnyTLS`، `WireGuard` (`endpoints` استاندارد `sing-box 1.14+`)، `Reality` و `XHTTP/SplitHTTP`.
  * **ساخت و دیپلوی یک‌کلیکی Cloudflare Worker**، بکاپ و اشتراک‌گذاری با **QR / JSON / URI** (`pnifox://backup/v1/...`) بین اندروید، ویندوز و لینوکس، تست گروهی Real HTTP Delay 204 و حذف یک‌کلیکی سرورهای خراب.
* **♿ دسترس‌پذیری (`TalkBack`)، پایداری پس‌زمینه و امنیت:**
  * بهینه‌سازی اختصاصی برای کاربران نابینا (**TalkBack** با دسته‌بندی آپدیت‌های ترافیک `TrafficTelemetryBatcher` بدون لگ پیمایش).
  * پایداری سرویس پروکسی در پس‌زمینه اندروید (`PARTIAL_WAKE_LOCK`)، بایپس خودکار Captive Portal، جلوگیری از نشت IPv6 (`strict_route` و سرکوب `AAAA`)، **آپدیت درون‌برنامه‌ای قابل ادامه (`HTTP Range 206` + `SHA-256`)** و خروجی گزارش عیب‌یابی سانسورشده.

---

<a name="features-en"></a>

## 🇬🇧 Key Features (English)

**pnifox** (`v3.3.4`) is a native cross-platform anti-censorship client for **Android**, **Windows 10 & 11 (x64)**, and **Linux x64** built with **Kotlin & Jetpack Compose (Material 3)** plus an embedded pure-Go engine (**`pnifox-core v1.0.1`**):

* **Pure-Go `pnifox-core` (`v1.0.1`) Engine:** Native Cloudflare WARP **MASQUE (`HTTP/3 + RFC 5389 STUN`)** with persistent **Gateway Cache** (sub-second reconnects), adaptive **H3 -> H2 TCP + TLS ClientHello Fragmentation** fallback, **Layer-3 Psiphon fallback**, **Opera VPN & Embedded Psiphon CleanExit**, native Go Layer-3 TUN, TLS SNI / HTTP Host sniffing, and a **3-Lane Smart Router** (`DIRECT_IR`, `CLEAN_EXIT`, `FAST_TUNNEL`).
* **Telegram Voice/Video Calls (`SOCKS5 UDP ASSOCIATE`) & Service Exit Switcher:** Full RFC 1928 UDP forwarding over MASQUE with `UDP/443` QUIC suppression for zero AI/browser WARP leaks, per-session localhost RFC 1929 auth, SPKI pinning, and 1-tap routing overrides for AI platforms (`ChatGPT`, `Gemini`, `Claude`) and messaging.
* **Official Linux x64 Support + Resumable Updates:** First-class `.deb` and portable `.tar.gz` Linux packages with `Linux TUN` (`pkexec`/`root`), GNOME & KDE Plasma proxy integration, and ABI-aware **resumable (`HTTP Range 206`) SHA-256 verified** in-app updates across Android, Windows, and Linux.
* **SlipNet DNS Pro & Blackout Toolkit:** CIDR & custom range scanning (`Iran ISP Leak`, `Gaming`, `Cloudflare Subnet`, `Global Anycast`), real `DoT (:853)` & `DoH` checks, zero-ICMP Port-53 poisoning scanner (`10.10.34.x`), `slipnet://` importer, 1-tap `tg://socks`, real MTProto `ee` FakeTLS prober, and QR Hotspot sharing (`0.0.0.0`).
* **TunnelBear (OpenVPN), Proton VPN, OpenRung & Firefox VPN:** Full cross-platform support on Android, Windows 10/11, and Linux — **TunnelBear** (44+ countries, auto TCP-443 over WARP, active-tunnel config downloader, Android widget), **Proton VPN** (WireGuard/Stealth over WARP/OpenRung Chain Bridge with auto MTU/DNS patching), **OpenRung** (zero-config VLESS Reality relays), and **Firefox VPN** (Fastly H2/H3 + live auto-reconnect + Irancell bridge).
* **Real MASQUE H2/H3 SNI Scanners, Chain Bridge & Theme Studio:** Live HTTP/2 (`GET /` RFC 8441-safe) and HTTP/3 QUIC (**RFC 5389 STUN + UDP Noise** anti-DPI) SNI scanners, Saved WARP Hop-1 Chain Bridge picker, compact Aether v2 share URIs, full **Theme Studio**, Android home-screen widgets & Quick Settings Tile, Local TCP SNI DPI Desync, STUN NAT Detector, real **Ookla + Cloudflare Bufferbloat Speedtest**, and 1-click **Cloudflare Worker Deployer**.
* **Modern Protocols, Cross-Device Sync & Accessibility:** `VLESS`, `VMess`, `Trojan`, `Shadowsocks`, `Hysteria2`, `TUIC v5`, `AnyTLS`, `WireGuard` (`sing-box 1.14+` `endpoints`), `Reality`, `XHTTP`, JSON/QR/URI export (`pnifox://backup/v1/...`), TalkBack accessibility telemetry batching, `PARTIAL_WAKE_LOCK` proxy hardening, automatic Android Captive Portal bypass, and strict leak-free `WinTUN` (`strict_route` + IPv6 suppression).

---

<a name="architecture"></a>

## 🏗️ معماری ماژول‌ها / Architecture

```mermaid
flowchart TB
    UI["app (Android Jetpack Compose)  |  desktop (Compose Multiplatform Win & Linux)"]
    Features["feature/*: home (pnifox-core / Aether) · servers · dns · mhr · scanner · stats · settings"]
    Shared["core:model & core:shared (ConfigBuilders, AetherArgBuilder, WorkerDeployer, Updater, Diagnostics)"]
    Platform["core:vpn / core:database / core:network (Android VpnService & PniProxyService)  |  desktop.core (WinTUN / Linux TUN & SysProxy)"]
    Cores["Native Engines: pnifox-core · Aether · Xray-core · sing-box 1.14+ (OpenVPN/WG) · OpenRung · Firefox VPN · Proton · TunnelBear · mhrv-rs · Psiphon · Tor"]

    UI --> Features
    Features --> Shared
    Features --> Platform
    Platform --> Shared
    Platform --> Cores
```

<details>
<summary><strong>📁 ساختار پوشه‌های مخزن / Repository Layout</strong></summary>

```text
pnifox/
├── app/                   # Android Jetpack Compose client, QS Tile, deep-link schemes, FileProvider updater
├── desktop/               # Windows & Linux Compose Desktop client, WinTUN/Linux TUN, GNOME/KDE & Win SysProxy
├── core/
│   ├── model/             # Shared Kotlin data models, SlipNet DNS presets & connection enums
│   ├── shared/            # Config builders, PnifoxCoreControlClient, CloudflareWorkerDeployer, Updater, Diagnostics
│   ├── database/          # Android Room DB + DataStore repositories
│   ├── network/           # Network utilities, ConfigShareExporter & tests
│   ├── ui/                # Shared Compose theme, Spatial OS components, Vazirmatn fonts, mascot, log & telemetry
│   └── vpn/               # Android VpnService, PniProxyService, TProxyService (hev-socks5-tunnel), NativeProcessManager
├── feature/               # Modular UI & ViewModels (home / PnifoxCoreScreen, servers, mhr, dns, scanner, stats, settings)
├── core-go/
│   ├── pnifox-core/       # Pure-Go v1.0.1 anti-censorship core (MASQUE H3/H2, Gateway Cache, CleanExit, Native TUN, UDP)
│   ├── singbox-lantern/   # sing-box sidecar wrapper
│   └── xray-scanner/      # Xray scanner & SNI spoof core
├── docs/                  # GitHub Pages website, interactive guides & assets
├── scripts/               # Core asset fetchers & cross-compile scripts (Android NDK, Windows & Linux x64)
└── .github/               # Issue/PR forms, bilingual release notes & CI/CD build workflows
```

</details>

---

<a name="build"></a>

## 🛠️ ساخت از سورس / Build from Source

<details>
<summary><strong>پیش‌نیازها و دستورات بیلد و تست / Prerequisites, Build &amp; Test Commands</strong></summary>

* **JDK 17** · **Android SDK (API 35)** + NDK (for native Android binaries) · **Go 1.26+** (for `core-go/pnifox-core` and sidecar cores)

```bash
# Run Go core tests (pnifox-core)
(cd core-go/pnifox-core && go test -tags PSIPHON_DISABLE_QUIC ./...)

# Run JVM shared & desktop unit tests
./gradlew :core:model:test :core:shared:test :desktop:test

# Run Android module unit tests & compile debug APK
./gradlew :core:network:testDebugUnitTest :core:vpn:testDebugUnitTest :app:compileDebugKotlin

# Linux x64: fetch native cores & package distributable
bash scripts/fetch-linux-cores.sh
./gradlew :desktop:packageReleaseDeb :desktop:createReleaseDistributable
```

```powershell
# Windows: fetch native core executables & run desktop tests
powershell -ExecutionPolicy Bypass -File scripts/fetch-windows-cores.ps1
.\gradlew.bat :desktop:test :desktop:packageReleaseExe
```

مشارکت در کدنویسی آزاد است! پیش از ارسال Pull Request لطفاً [CONTRIBUTING.md](CONTRIBUTING.md) و [SECURITY.md](SECURITY.md) را مطالعه کنید.

</details>

---

<a name="donate"></a>

## 💛 حمایت مالی / Support & Donate

توسعه، نگهداری سرورهای تست و زیرساخت آینه‌ها کاملاً رایگان و متن‌باز انجام می‌شود. در صورت تمایل می‌توانید از طریق شبکه‌های زیر از پروژه حمایت کنید *(هنگام ارسال حتماً شبکه انتخابی را دقیقاً مطابق جدول وارد کنید)*:

| ارز / Asset | شبکه / Network | آدرس کیف‌پول / Wallet Address | نکته / Note |
| :--- | :--- | :--- | :--- |
| **Tether (`USDT`)** | **`BNB Smart Chain (BEP-20)`** | `0x7e694537a9C4dD8BBC96595b565d01F0bB09dCc5` | کمترین کارمزد (~۵ سنت) / Lowest fee |
| **Tether (`USDT`) / `TRX`** | **`TRON (TRC-20)`** | `TCuD7E935AWL88gT1yq2J4mYWZF68B4dBr` | پشتیبانی در تمام صرافی‌های ایرانی و جهانی |
| **Monero (`XMR`)** | **`Monero Mainnet`** *(Subaddress)* | `86zNpdtxmsRDooZYp9DzANWUuQp3bYwY333fCVn5WXqMRH9xxCD7pfUaWsd9DBfu7uLLSn85RBZu6d8uGE3Fo6tEHcMXYUK` | کاملاً خصوصی و ضدردیابی / Private & untraceable |

---

## 📄 مجوز و جامعه کاربری / License & Community

* منتشرشده تحت مجوز [**GNU General Public License v3.0 (GPL-3.0)**](LICENSE) — مشاهده لیست کامپوننت‌های متن‌باز: [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md).
* ⚠️ استفاده مسئولانه و مطابق با قوانین محلی بر عهده کاربر است.

<div align="center">

📢 **کانال رسمی تلگرام / Official Telegram Channel:** [**`t.me/otaqe_pni`**](https://t.me/otaqe_pni)

اگر این پروژه برای شما مفید بود، با ثبت ستاره (⭐️ Star) در گیتهاب از توسعه آن حمایت کنید!

</div>
