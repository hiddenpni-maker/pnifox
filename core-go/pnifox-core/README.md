# pnifox-core

**A standalone, zero-server, pure-Go censorship-circumvention core combining Native Go Layer-3 TUN Mode (Wintun / Linux TUN), Native Cloudflare WARP MASQUE (HTTP/3 + STUN & Gateway Cache), Embedded Psiphon Clean Foreign-IP Exit, ISP DPI Auto-Pilot, Auto Windows System Proxy, and a 3-Lane Smart Router.**

[![Release](https://img.shields.io/github/v/release/hiddenpni-maker/pnifox-core?label=Release&color=brightgreen)](https://github.com/hiddenpni-maker/pnifox-core/releases/latest)
[![Build](https://github.com/hiddenpni-maker/pnifox-core/actions/workflows/release.yml/badge.svg)](https://github.com/hiddenpni-maker/pnifox-core/actions/workflows/release.yml)
[![Go](https://img.shields.io/badge/Go-1.26-00ADD8?logo=go&logoColor=white)](https://go.dev/)
[![License: AGPL v3](https://img.shields.io/badge/License-AGPL%20v3-blue.svg)](./LICENSE)
[![Platforms](https://img.shields.io/badge/Platforms-Windows%20%7C%20Linux%20%7C%20macOS%20%7C%20Android%20%7C%20OpenWrt-informational)](https://github.com/hiddenpni-maker/pnifox-core/releases/latest)

[English](#features-v100) | [راهنمای فارسی](#راهنمای-فارسی)

---

## Features (`v1.0.0`)

- **Native Go Layer-3 TUN Mode (`--tun`):** Pure-Go gVisor netstack + Wintun (Windows, bundled `wintun.dll`) / `/dev/net/tun` (Linux). Captures all system TCP & UDP traffic (games, Discord voice, Telegram, terminals, browsers) with automatic TLS SNI / HTTP Host sniffing, physical NIC binding (`IP_UNICAST_IF` / `SO_BINDTODEVICE`) for loop-free Iran bypass, and clean route restoration on `Ctrl+C`.
- **Native Go MASQUE Engine (`--native-masque=true`):** Zero external runtime dependencies. Connects over **HTTP/3 (QUIC) + RFC 5389 STUN preamble** with **Persistent Gateway Cache (`--gateway-cache`)** for sub-second reconnects (~0.45s–1.0s) and automatic 4-second fast-failover across ISPs.
- **Embedded Clean Foreign-IP Exit (`--foreign-ip`, `--country DE`):** Built-in `psiphon-tunnel-core` chained over Native MASQUE H3+STUN — unlocks ChatGPT, Gemini, Claude, and geo-sanctioned services with selectable country exit (`DE`, `NL`, `US`, `GB`, etc.) and **zero external binaries**.
- **3-Layer Anti-Censorship Resilience:**
  1. **Layer 1:** Native MASQUE HTTP/3 + STUN preamble + Gateway Cache.
  2. **Layer 2:** Native MASQUE HTTP/2 TCP + TLS ClientHello Fragmentation fallback.
  3. **Layer 3 (`--psiphon-fallback=true`):** Automatic Direct Psiphon CDN-Fronting fallback if an ISP blocks Cloudflare MASQUE edges.
- **3-Lane Smart Router + Full SOCKS5 UDP ASSOCIATE (RFC 1928):**
  - **Lane 1 (`DIRECT_IR`):** Bypasses `.ir` and local/private LAN traffic directly at full ISP speed (`--bypass-iran=true`).
  - **Lane 2 (`CLEAN_EXIT`):** Routes geo-sanctioned & AI services through the clean foreign-IP exit (`--foreign-ip`, `--global-clean-exit`, or external `--clean-exit-socks`).
  - **Lane 3 (`FAST_TUNNEL`):** High-bandwidth streaming, downloads, DNS, and UDP gaming/voice over Native MASQUE.
- **Interactive CLI & Zero-Admin Windows System Proxy (`--mode interactive`, `--system-proxy`):** Guided menu supporting both zero-admin System Proxy and full-system Admin TUN Mode, cleanly restoring OS settings on `Ctrl+C`.
- **Native MASQUE-in-MASQUE (`--mim`):** Optional double-hop `H3-over-H3` tunnel for Zero Trust / custom inner endpoints.
- **ISP DPI Auto-Pilot (`--autopilot=true`):** 3-second startup probe that adapts TLS Record Splitting and pre-freeze rotation automatically.
- **Cross-Platform Single Binary:** Windows (`amd64` + bundled `wintun.dll`), Linux (`amd64`, `arm64`, `armv7`), macOS (`amd64`, `arm64`), Android/Termux, and **OpenWrt routers** (`mipsle`, `mips`, `armv7`).

## Quick Start

### Interactive Mode (Recommended — Windows / Linux / macOS)
```bash
pnifox-core --mode interactive
```

### Windows
Download `pnifox-core-windows-amd64.zip` from [Releases](https://github.com/hiddenpni-maker/pnifox-core/releases) and extract it:
- **Full-System TUN Mode (Games, Discord, Telegram, All Apps):** Right-click `run-pnifox-core-tun.bat` → **Run as administrator** (official `wintun.dll` is already included).
- **Zero-Admin Browser/System Proxy:** Run `.\pnifox-core.exe --mode interactive` and choose Option 1, 2, or 3.

### Linux / macOS / Android (Termux)
```bash
curl -fsSL https://raw.githubusercontent.com/hiddenpni-maker/pnifox-core/main/scripts/pnifox-core.sh -o pnifox-core.sh
chmod +x pnifox-core.sh
./pnifox-core.sh install

# Interactive menu (or add --tun with sudo on Linux)
pnifox-core --mode interactive
```

### Build from Source (Go 1.26)
```bash
git clone https://github.com/hiddenpni-maker/pnifox-core.git
cd pnifox-core
GOTOOLCHAIN=go1.26.0 go test -tags PSIPHON_DISABLE_QUIC ./...
GOTOOLCHAIN=go1.26.0 go build -tags PSIPHON_DISABLE_QUIC -trimpath -ldflags="-s -w" -o pnifox-core ./cmd/pnifox-core
```

## Key CLI Flags

| Flag | Default | Description |
| :--- | :--- | :--- |
| `--mode` | `proxy` | `interactive`, `proxy`, `autopilot`, `register`, `scan`, `check`, `why`, `masque-test` |
| `--tun` | `false` | Enable native Go Layer-3 TUN Mode (all system TCP+UDP; requires Admin/root) |
| `--tun-name` | `pnifox-tun0` | Virtual TUN adapter name |
| `--tun-mtu` | `1400` | Virtual TUN interface MTU |
| `--bind` | `127.0.0.1:10820` | Local SOCKS5 listen address (TCP + UDP ASSOCIATE) |
| `--http-bind` | `""` | Optional local HTTP/CONNECT proxy address (e.g. `127.0.0.1:10821`) |
| `--system-proxy` | `false` | Auto-enable OS System Proxy (Windows, no Admin required) and restore on exit |
| `--native-masque` | `false` | Enable built-in Go MASQUE (H3+STUN / H2) engine |
| `--foreign-ip` | `false` | Enable embedded Psiphon clean foreign-IP exit over MASQUE |
| `--country` | `""` | Preferred foreign-IP country code (e.g. `DE`, `NL`, `US`, `GB`) |
| `--global-clean-exit` | `false` | Route all non-Iran traffic through clean foreign-IP exit |
| `--gateway-cache` | `pnifox-gateway-cache.json` | Persistent 7-day cache for sub-second MASQUE reconnects |
| `--psiphon-fallback` | `true` | Layer-3 direct Psiphon CDN-fronting fallback if all MASQUE edges are blocked |
| `--mim` | `false` | Enable native Go MASQUE-in-MASQUE (H3-over-H3) double-hop |
| `--autopilot` | `false` | Run 3-second ISP DPI probe before starting |
| `--bypass-iran` | `true` | Bypass `.ir` and private LAN traffic directly |
| `--control-bind` | `""` | Authenticated local HTTP control API (`127.0.0.1:10830`) |
| `--version` | `false` | Print version and exit |

## License & Attribution

`pnifox-core` is licensed under **AGPL-3.0-only**. See [`LICENSE`](./LICENSE), [`NOTICE`](./NOTICE), and [`TRADEMARK.md`](./TRADEMARK.md).  
Third-party GUI clients and services integrating `pnifox-core` must preserve `LICENSE` and `NOTICE`, credit **PNIFOX Core**, and follow AGPL-3.0 source-disclosure rules.

---

## راهنمای فارسی

**`pnifox-core v1.0.0`** هستهٔ مستقل، بدون نیاز به سرور و متن‌باز پروژهٔ **PNIFOX** نوشته‌شده با زبان **Go** است که در قالب یک باینری سبک، **TUN Mode بومی (کارت شبکهٔ مجازی برای کل سیستم، بازی‌ها، دیسکورد و تلگرام)**، تونل بومی **Cloudflare WARP MASQUE (HTTP/3 + STUN و کش گیت‌وی)**، **خروجی آی‌پی تمیز خارجی با Psiphon داخلی (برای ChatGPT، Gemini و سایت‌های تحریمی با انتخاب کشور)**، **پروکسی خودکار ویندوز بدون نیاز به ادمین**، **Auto-Pilot ضد DPI** و **روتر هوشمند ۳-مسیره (بایپس بدون لوپ ایران)** را یکجا ارائه می‌دهد.

### اجرای سریع در ویندوز (پیشنهادی)
فایل `pnifox-core-windows-amd64.zip` را از بخش **Releases** دانلود و اکسترکت کنید (فایل رسمی `wintun.dll` داخل زیپ موجود است):
- **حالت کل سیستم (TUN Mode برای بازی، دیسکورد، تلگرام و همه برنامه‌ها):** روی `run-pnifox-core-tun.bat` راست‌کلیک کنید و **Run as administrator** بزنید.
- **حالت منوی تعاملی (System Proxy بدون نیاز به ادمین یا TUN Mode):** در PowerShell بزنید:
```powershell
.\pnifox-core.exe --mode interactive
```
با زدن `Ctrl+C` تمام روت‌ها و تنظیمات پروکسی ویندوز به‌صورت خودکار به حالت اول برمی‌گردند.

### اجرای سریع در لینوکس، مک و اندروید (Termux)
```bash
curl -fsSL https://raw.githubusercontent.com/hiddenpni-maker/pnifox-core/main/scripts/pnifox-core.sh -o pnifox-core.sh
chmod +x pnifox-core.sh
./pnifox-core.sh install

pnifox-core --mode interactive
```

### لایسنس و استفاده در پروژه‌های دیگر
این هسته تحت لایسنس **AGPL-3.0** منتشر شده است. استفاده از آن در کلاینت‌های گرافیکی، روترهای OpenWrt، اسکریپت‌ها و پروژه‌های متن‌باز با **حفظ فایل‌های `LICENSE` و `NOTICE`** و **ذکر نام PNIFOX Core** کاملاً آزاد است (برای جزئیات برند و نام تجاری، [`TRADEMARK.md`](./TRADEMARK.md) را ببینید).
