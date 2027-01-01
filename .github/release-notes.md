## pnifox v3.3.5 — True Auto-Pilot SNI/Fragment Rotation, chess.com SNI, Persian RTL Typing Fix, MHR Tunnel Fixes & Proton Live Refresh

### تغییرات نسخه ۳.۳.۵ (فارسی)

- **Auto-Pilot واقعی در هسته `pnifox-core`:** هسته اختصاصی پنی‌فاکس دیگر روی یک SNI و یک حالت Fragment قفل نمی‌شود؛ در صورت تایم‌اوت یا فیلتر شدن `grok.com`، به‌صورت خودکار بین SNIهای تمیز (`chess.com`، `grok.com`، `sciencedirect.com`، `speedtest.org`، `scopus.com`، `chatgpt.com`، `challenges.cloudflare.com`، `elsevier.com`)، آی‌پی‌های لبه و روشن/خاموش کردن Fragment چرخش می‌کند تا سریع‌ترین مسیر سالم پیدا شود.
- **افزودن `chess.com` به لیست SNIها:** دامنه `chess.com` به بخش **رفع فیلتر (Aether)**، پیشنهادهای سریع SNI و چرخه خودکار **PNIFOX-Core** اضافه شد.
- **رفع کامل باگ تایپ در زبان فارسی (RTL/LTR و پرش مکان‌نما):** تمام فیلدهای فنی (ورودی SNI، آی‌پی و پورت اندپوینت، لینک‌های MHR Worker/Script، کلیدها و دامنه‌ها) در اندروید و دسکتاپ به جهت چپ‌به‌راست (LTR) با استیت محلی بدون پرش مکان‌نما مجهز شدند.
- **رفع دو باگ حیاتی MHR Tunnel + ارتقای `DEPLOY.bat` و سوالات متداول:**
  - رفع باگ جایگزینی `GATE_KEY` در خط ۲۵ `Code.gs` که باعث خطای `bridge not configured` می‌شد + پاکسازی خودکار `/` اضافی ابتدای لینک Worker.
  - رفع اولویت `Direct Worker`: زمانی که لینک Google Apps Script وارد شده باشد، ترافیک واقعاً از اسکریپت گوگل عبور می‌کند و دیگر توسط لینک Direct Worker خنثی نمی‌شود.
  - فایل `DEPLOY.bat` اکنون پس از دیپلو، لینک `https://...workers.dev` را به‌صورت خودکار در کلیپ‌بورد ویندوز کپی و در فایل `WORKER_URL.txt` ذخیره می‌کند.
  - افزودن بخش جامع «سوالات متداول MHR» به راهنمای داخل برنامه و صفحه راهنمای وب.
- **رفع واقعی دکمه «به‌روزرسانی» در تب Proton VPN:** دستور `refresh` به `proton-bridge` اضافه شد تا کلیک روی دکمه به‌روزرسانی، لیست سرورها و اعتبار گواهی WireGuard را واقعاً از API پروتون تازه کند (با نمایش اسپینر و حفظ لیست کش‌شده در صورت آفلاین بودن).
- **اصلاح کامل اسکنر + تستر پینگ واقعی اندپوینت و آی‌پی (بدون تست فیک):** رفع شکست TLS روی سرورهای WARP MASQUE، ثبت پورت واقعی پاسخ‌گو به جای پورت `2408` فیک، رفع فریز شدن نوار پیشرفت در فاز دوم، اصلاح تایپ فارسی (LTR) در اسکنر و افزودن بخش **تست پینگ واقعی اندپوینت (TCP + TLS/SNI + UDP/QUIC)** در اندروید و دسکتاپ که پاسخ جعلی DPI را تشخیص می‌دهد.
- **رفع دائمی کرش فونت و آپگرید تمیز نصاب ویندوز:** افزودن `[InstallDelete]` برای پاکسازی فایل‌های قدیمی `{app}\app` هنگام آپدیت روی نسخه‌های قبلی + اعتبارسنجی ایمن فونت فارسی Vazirmatn در Skia.

---

### What's New in v3.3.5 (English)

- **True Auto-Pilot in `pnifox-core`:** Native MASQUE now automatically rotates SNIs (`chess.com`, `grok.com`, `sciencedirect.com`, `speedtest.org`, `scopus.com`, `chatgpt.com`, `challenges.cloudflare.com`, `elsevier.com`), Cloudflare edge IPs, and TLS Fragmentation ON/OFF with crisp 5s per-attempt timeouts.
- **`chess.com` Added to SNI Pools:** Included in both Unblock/Aether (`MasqueSniScanner`) and `pnifox-core` Auto-Pilot.
- **Persian RTL Typing & Cursor-Jump Fix:** Wrapped SNI, Endpoint IP/Port, and MHR URL/key inputs on both Android and Desktop in `LayoutDirection.Ltr` with local draft state so typing and editing domains in Persian UI works smoothly.
- **MHR Tunnel Fixes & `DEPLOY.bat` Auto-Copy:** Fixed the line-25 `GATE_KEY` guard replacement bug (`bridge not configured`), fixed `-direct-worker` overriding configured Google Apps Script relays, upgraded `DEPLOY.bat` to auto-copy the deployed `workers.dev` URL to clipboard & `WORKER_URL.txt`, and added a bilingual MHR FAQ to in-app & web guides.
- **Live Proton VPN Refresh:** Added a real `refresh` subcommand to `proton-bridge` with loading indicator and offline cache preservation in the Desktop Proton tab.
- **Scanner Fixes & Real Live Endpoint Ping Tester:** Fixed WARP MASQUE TLS verification, accurate responding-port reporting (no stale `2408` when TCP `443` answered), smooth Phase 1/Phase 2 progress, LTR scanner inputs, and a real live **TCP + TLS(SNI) + UDP/QUIC** endpoint tester on both Android and Desktop that catches fake DPI TCP replies.
- **Clean Windows Upgrades & Safe Font Loading:** Added `[InstallDelete]` for `{app}\app` + `CloseApplications=force` in Inno Setup, and eager Skia typeface validation with full weight mapping in `DesktopTheme.kt`.
