package ir.pnifox.core.vpn

import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.RecoveryAction
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Analyzes core failure logs and active connection mode to produce clear, human-readable
 * Persian/English root-cause explanations, 1-tap recovery suggestions, and a full copyable
 * diagnostic report including the exact connection process logs.
 */
object ConnectionErrorAdvisor {

    private val ANSI_ESCAPE_REGEX = Regex("\u001B\\[[0-9;]*[A-Za-z]")

    fun stripAnsi(text: String): String = ANSI_ESCAPE_REGEX.replace(text, "")

    fun diagnose(
        rawError: ConnectionError,
        lastLogLine: String,
        usePsiphon: Boolean,
        isAkamaiCdn: Boolean,
        isMasqueHttp2: Boolean,
        isDnsSection: Boolean = false,
    ): ConnectionError {
        if (rawError is ConnectionError.MissingBinary || rawError is ConnectionError.PermissionDenied) {
            return rawError
        }
        val cleanLastLog = stripAnsi(lastLogLine).trim()
        val cleanRawReason = stripAnsi(rawError.reasonEn).trim()
        val combined = buildString {
            append(cleanLastLog)
            append(' ')
            append(cleanRawReason)
        }.lowercase()

        return when {
            combined.contains("authentication failed") ||
                combined.contains("auth-retry none") ||
                combined.contains("auth_failed") ||
                combined.contains("invalid credentials") ||
                combined.contains("bad credentials") -> {
                ConnectionError.ProcessExited(
                    exitCode = (rawError as? ConnectionError.ProcessExited)?.exitCode ?: -1,
                    lastLogLine = cleanLastLog.ifBlank { cleanRawReason },
                    reasonEn = "Account authentication failed. Please double-check your email and password (for TunnelBear, make sure you verified your email address).",
                    reasonFa = "احراز هویت اکانت توسط سرور رد شد. ایمیل و رمز عبور را با دقت بررسی کنید (برای تانل‌بیر حتماً لینک تایید ایمیل را باز کرده باشید).",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }

            combined.contains("address already in use") || combined.contains("only one usage of each socket address") -> {
                ConnectionError.ProcessExited(
                    exitCode = (rawError as? ConnectionError.ProcessExited)?.exitCode ?: -1,
                    lastLogLine = cleanLastLog.ifBlank { cleanRawReason },
                    reasonEn = "Local proxy port is already in use by another app or stuck VPN process. Close conflicting VPN apps or change local SOCKS port in Settings.",
                    reasonFa = "پورت محلی پراکسی توسط یک برنامه دیگر یا فرآیند قبلی اشغال شده است. سایر VPNها را ببندید یا یک‌بار Disconnect و دوباره تلاش کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }

            combined.contains("parse sing-box") ||
                combined.contains("legacy dns server") ||
                combined.contains("invalid config") ||
                combined.contains("decode config") -> {
                ConnectionError.ProcessExited(
                    exitCode = (rawError as? ConnectionError.ProcessExited)?.exitCode ?: -1,
                    lastLogLine = cleanLastLog.ifBlank { cleanRawReason },
                    reasonEn = "Core configuration error detected (${cleanLastLog.take(90)}). Check custom server config or copy the full error report below.",
                    reasonFa = "خطا در خواندن تنظیمات هسته رخ داد (${cleanLastLog.take(90)}). تنظیمات سرور/DNS را بررسی کنید یا گزارش خطا را کپی کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }

            combined.contains("network is unreachable") ||
                combined.contains("no route to host") ||
                combined.contains("enetunreach") -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "No active internet route or IPv6/IPv4 interface is unreachable. Check your Wi-Fi / mobile data or switch IP version.",
                    reasonFa = "مسیر شبکه در دسترس نیست (اینترنت قطع است یا IPv6 روی این سیم‌کارت/مودم پشتیبانی نمی‌شود). اتصال اینترنت را چک کنید یا روی IPv4 بگذارید.",
                    suggestions = listOf(
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            combined.contains("peer public key pin mismatch") -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "Peer public key pin mismatch detected (stale WARP identity or possible MITM interception). Renew WARP keys and inspect the logs before retrying.",
                    reasonFa = "عدم تطابق کلید عمومی سرور (احتمال منقضی شدن هویت WARP یا شنود MITM). کلیدهای WARP را تازه‌سازی کنید و پیش از تلاش مجدد لاگ‌ها را بررسی کنید.",
                    suggestions = listOf(
                        RecoveryAction.RENEW_WARP_KEYS,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            isDnsSection ||
                combined.contains("port 53") ||
                combined.contains("no such host") ||
                (combined.contains("dns") && (combined.contains("timeout") || combined.contains("refused") || combined.contains("blocked"))) -> {
                ConnectionError.DnsBlocked(
                    reasonEn = "DNS resolution or UDP/53 looks blocked or hijacked on this ISP. Try Emergency DNS Tunnel (DoH/DoT) or Akamai CDN Fronting.",
                    reasonFa = "اختلال در DNS یا مسدود شدن پورت ۵۳ روی این اپراتور شناسایی شد. از DNS امن (DoH) در تنظیمات، تانل DNS یا فرانتینگ Akamai CDN استفاده کنید.",
                    suggestions = listOf(
                        RecoveryAction.TRY_DNS_TUNNEL,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            !combined.contains("openrung") && !isAkamaiCdn && !combined.contains("akamai") && (
                combined.contains("register") ||
                    combined.contains("identity") ||
                    combined.contains("unauthorized") ||
                    combined.contains("status 403") ||
                    combined.contains("status 429") ||
                    combined.contains("aether-masque.toml") ||
                    combined.contains("aether-wg.toml")
                ) -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "WARP key registration or identity verification failed on this network. Renew WARP keys, enable Fragment, or switch to Akamai CDN.",
                    reasonFa = "ثبت یا اعتبارسنجی کلید WARP روی این شبکه با خطا مواجه شد. ساخت کلید جدید WARP، فعال‌سازی Fragment یا سوییچ به فرانتینگ Akamai CDN را امتحان کنید.",
                    suggestions = listOf(
                        RecoveryAction.RENEW_WARP_KEYS,
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            combined.contains("obfs4") ||
                combined.contains("lyrebird") ||
                (combined.contains("tor") && (combined.contains("bootstrap") || combined.contains("bridge") || combined.contains("circuit") || combined.contains("pluggable"))) -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "Tor / obfs4 bridge bootstrap did not complete on this network. Add fresh obfs4 bridges, switch to Direct WARP, or use Akamai CDN.",
                    reasonFa = "بوت‌استرپ Tor / پل obfs4 روی این شبکه کامل نشد. پل obfs4 جدید اضافه کنید، به WARP مستقیم برگردید یا Akamai CDN را امتحان کنید.",
                    suggestions = listOf(
                        RecoveryAction.SWITCH_DIRECT_WARP,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            combined.contains("proxy connect failed") ||
                combined.contains("connect_http_5") ||
                (combined.contains("connect") && (combined.contains("status 500") || combined.contains("status 502") || combined.contains("status 503") || combined.contains("status 504") || combined.contains("status 421"))) -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "Cloudflare MASQUE edge rejected the CONNECT tunnel on the current SNI (HTTP 50x/421). Run 'Auto-Test SNI' to find an SNI that passes real CONNECT on your active transport, or leave SNI blank.",
                    reasonFa = "سرور کلودفلر درخواست CONNECT تونل MASQUE را روی SNI فعلی رد کرد (خطای 50x/421). «تست خودکار SNI» را بزنید تا SNI سازگار با پروتکل فعلی (H2 یا H3) پیدا شود یا SNI را خالی بگذارید.",
                    suggestions = listOf(
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            combined.contains("connect-ip") ||
                combined.contains("goaway") ||
                combined.contains("rst_stream") ||
                combined.contains("unexpected alpn") ||
                (combined.contains("masque") && (combined.contains("eof") || combined.contains("reset") || combined.contains("timeout"))) -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "MASQUE SNI or endpoint was dropped by ISP DPI after handshake. Run 'Auto-Test SNI' (e.g. grok.com), enable TLS Fragment, or re-scan a fresh IP.",
                    reasonFa = "اتصال MASQUE روی SNI یا آی‌پی فعلی توسط DPI اپراتور بعد از Handshake قطع شد. «تست خودکار SNI» (مثل grok.com) را بزنید، Fragment را روشن کنید یا آی‌پی تازه اسکن کنید.",
                    suggestions = listOf(
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            combined.contains("tls:") ||
                combined.contains("x509") ||
                combined.contains("certificate") ||
                combined.contains("bad record") ||
                combined.contains("handshake failure") ||
                combined.contains("remote error") -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "TLS/SNI filtering or certificate interference (MITM) detected on this ISP. Enable TLS Fragment, switch SNI (e.g. grok.com), or use Akamai CDN.",
                    reasonFa = "فیلترینگ روی TLS/SNI یا دستکاری گواهی (MITM) در این اپراتور شناسایی شد. تکه‌سازی TLS (Fragment) را روشن کنید، SNI را به grok.com تغییر دهید یا Akamai CDN را امتحان کنید.",
                    suggestions = listOf(
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            combined.contains("quic") ||
                combined.contains("no recent network activity") ||
                combined.contains("handshake_timeout") -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "UDP/QUIC traffic appears blocked or throttled on this network. Switch transport to HTTP/2 (TCP) with Fragment enabled, or try Akamai CDN.",
                    reasonFa = "ترافیک UDP/QUIC روی این اپراتور مسدود یا محدود شده است. پروتکل را روی HTTP/2 (TCP) همراه با Fragment بگذارید یا Akamai CDN را امتحان کنید.",
                    suggestions = listOf(
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            isAkamaiCdn || combined.contains("akamai") || combined.contains("cdn-front") -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "All Akamai / CDN cascade batches timed out on this modem or blackout route. Run 'Deep Modem Scan', switch CDN Set to 'All Sets (Auto)', or use Emergency DNS Tunnel (DoH/DNSTT).",
                    reasonFa = "تلاش‌های پی‌درپی اکامای و CDN روی این مودم یا شبکه نت‌ملی متصل نشد. «اسکن عمیق مودم» را بزنید، پکیج را روی حالت خودکار (همه پکیج‌ها) بگذارید یا از تانل اضطراری DNS / DNSTT استفاده کنید.",
                    suggestions = listOf(
                        RecoveryAction.OPEN_CLOUDFLARE_SCANNER,
                        RecoveryAction.TRY_DNS_TUNNEL,
                        RecoveryAction.SWITCH_WARP_PSIPHON,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            usePsiphon && (
                combined.contains("psiphon") ||
                    combined.contains("trydatastoreopendb") ||
                    combined.contains("tunnel exit")
                ) -> {
                ConnectionError.HandshakeTimeout(
                    reasonEn = "Psiphon layer did not finish connecting in time. Try Direct WARP (faster without Psiphon), switch to Akamai CDN, or re-scan a fresh IP.",
                    reasonFa = "لایه سایفون در زمان مقرر متصل نشد. می‌توانید با WARP مستقیم (بدون سایفون) وصل شوید، به فرانتینگ Akamai CDN سوییچ کنید یا آی‌پی تازه اسکن کنید.",
                    suggestions = listOf(
                        RecoveryAction.SWITCH_DIRECT_WARP,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }

            combined.contains("tunnel startup timed out") ||
                combined.contains("data-plane validation timed out") ||
                combined.contains("handshake") ||
                combined.contains("timed out") ||
                combined.contains("i/o timeout") ||
                combined.contains("eof") ||
                combined.contains("connection reset") -> {
                val extraFa = if (isMasqueHttp2) " (آی‌پی یا SNI فعلی روی پورت ۴۴۳ این اپراتور محدود شده)" else " (احتمالاً آی‌پی یا پورت فعلی فیلتر است)"
                val extraEn = if (isMasqueHttp2) " (current edge IP or SNI on TCP/443 may be throttled on this ISP)" else " (current edge IP or port may be filtered)"
                ConnectionError.HandshakeTimeout(
                    reasonEn = "Tunnel handshake timed out$extraEn. Re-scan a fresh IP, test SNI (grok.com), enable Fragment, or try Akamai CDN Fronting.",
                    reasonFa = "تایم‌اوت در برقراری تانل$extraFa. اسکن مجدد آی‌پی تازه، تست SNI (مثل grok.com)، روشن کردن Fragment یا سوییچ به فرانتینگ Akamai CDN پیشنهاد می‌شود.",
                    suggestions = listOf(
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.OPEN_CLOUDFLARE_SCANNER,
                    ),
                )
            }

            else -> {
                val snippet = cleanLastLog.take(100)
                val suffixEn = if (snippet.isNotBlank()) " ($snippet)" else ""
                val suffixFa = if (snippet.isNotBlank()) " ($snippet)" else ""
                ConnectionError.HandshakeTimeout(
                    reasonEn = "Connection did not complete$suffixEn. Try re-scanning a fresh IP, enabling Fragment, or switching to an alternative method (Akamai CDN / DNS Tunnel).",
                    reasonFa = "اتصال کامل نشد$suffixFa. اسکن مجدد آی‌پی تازه، فعال‌سازی Fragment یا امتحان روش اتصال جایگزین (Akamai CDN یا تونل DNS) را بزنید.",
                    suggestions = listOf(
                        RecoveryAction.RESCAN_FRESH_ENDPOINT,
                        RecoveryAction.ENABLE_FRAGMENT,
                        RecoveryAction.SWITCH_AKAMAI_CDN,
                        RecoveryAction.TRY_DNS_TUNNEL,
                        RecoveryAction.OPEN_LOGS,
                    ),
                )
            }
        }
    }

    /**
     * Section-aware, multi-line log analyzer used whenever any engine turns red.
     * Examines the recent connection process logs (not just the last line) to pinpoint
     * the true failure cause for MHR, Firefox VPN, Proton VPN, PNIFOX Core, Aether, Servers, and DNS.
     */
    fun diagnoseFromLogs(
        rawError: ConnectionError,
        section: ActiveSectionEngine,
        recentLogs: List<String>,
        usePsiphon: Boolean = false,
        isAkamaiCdn: Boolean = false,
        isMasqueHttp2: Boolean = false,
    ): ConnectionError {
        if (rawError is ConnectionError.MissingBinary || rawError is ConnectionError.PermissionDenied) {
            return rawError
        }
        val tail = recentLogs.takeLast(35).map { stripAnsi(it) }
        val joined = tail.joinToString("\n").lowercase()
        val bestErrorLine = tail.lastOrNull { line ->
            val l = line.lowercase()
            l.contains("error") || l.contains("failed") || l.contains("fatal") ||
                l.contains("timeout") || l.contains("timed out") || l.contains("refused") ||
                l.contains("reset") || l.contains("eof") || l.contains("403") || l.contains("401")
        }?.substringAfter(": ")?.trim().orEmpty()
            .ifBlank { (rawError as? ConnectionError.ProcessExited)?.lastLogLine.orEmpty() }
            .ifBlank { tail.lastOrNull()?.substringAfter(": ")?.trim().orEmpty() }

        // Section-specific exact root-cause rules
        if (section == ActiveSectionEngine.MHR) {
            if (joined.contains("401") || joined.contains("403") || joined.contains("unauthorized") ||
                joined.contains("auth_key") || joined.contains("302") || joined.contains("accounts.google.com")
            ) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Google Apps Script rejected the MHR request (401/403/Redirect). Verify that AUTH_KEY matches the deployed Code.gs and Web App access is set to 'Anyone'.",
                    reasonFa = "اسکریپت گوگل درخواست MHR را رد کرد (خطای 401/403 یا ریدایرکت ورود). مطمئن شوید AUTH_KEY دقیقاً با کد دیپلوی‌شده یکی است و دسترسی Web App روی «Anyone» قرار دارد.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("script.google.com") || joined.contains("mhr")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "MHR Relay could not reach your Google Apps Script URL (${bestErrorLine.take(80)}). Check the Script URL/ID and try another Google clean IP.",
                    reasonFa = "رله MHR نتوانست به لینک اسکریپت گوگل متصل شود (${bestErrorLine.take(80)}). صحت Script URL/ID و آی‌پی سالم گوگل را بررسی کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
        }

        val rawReasonLower = rawError.reasonEn.lowercase()
        if (rawReasonLower.contains("select or import") && rawReasonLower.contains("profile")) {
            return ConnectionError.ProcessExited(
                exitCode = -1,
                lastLogLine = rawError.reasonEn,
                reasonEn = rawError.reasonEn,
                reasonFa = "ابتدا یک سرور در بخش «سرورها» اضافه یا انتخاب کنید و دوباره متصل شوید.",
                suggestions = emptyList(),
            )
        }

        if (section == ActiveSectionEngine.PROTON) {
            if (joined.contains("wireguard certificate expired") || joined.contains("no wireguard cert cached")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Your Proton VPN WireGuard certificate is missing or expired. Sign in again in the Proton VPN tab to renew it.",
                    reasonFa = "گواهی WireGuard اکانت پروتون وی‌پی‌ان منقضی شده یا وجود ندارد. در تب Proton VPN دوباره وارد حساب خود شوید تا تمدید شود.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("2fa required") || joined.contains("proton server proof mismatch") || joined.contains("incorrect login credentials")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Proton VPN authentication failed (${bestErrorLine.take(90)}). Check your username, password, and 6-digit 2FA code.",
                    reasonFa = "احراز هویت Proton VPN ناموفق بود (${bestErrorLine.take(90)}). نام کاربری، رمز عبور و کد ۶ رقمی ۲FA را بررسی کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("stealth candidates failed") || joined.contains("[stealth-watchdog]") || joined.contains("proton api")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Proton VPN Stealth/API handshake failed (${bestErrorLine.take(90)}). Switch transport chain (OpenRung ↔ WARP) or change country/server.",
                    reasonFa = "اتصال به سرور یا API پروتون وی‌پی‌ان ناموفق بود (${bestErrorLine.take(90)}). زنجیره اتصال (OpenRung ↔ WARP) یا کشور/سرور را عوض کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
        }

        if (section == ActiveSectionEngine.TUNNELBEAR) {
            if (joined.contains("auth_failed") || joined.contains("authentication failed") || joined.contains("bad credentials")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "TunnelBear rejected your email or password (AUTH_FAILED). Re-enter your TunnelBear credentials in the TunnelBear tab.",
                    reasonFa = "سرور TunnelBear ایمیل یا رمز عبور شما را رد کرد (AUTH_FAILED). اطلاعات اکانت تانل‌بیر را دوباره بررسی و ذخیره کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("certificate verify failed") || joined.contains("x509") || joined.contains("tls error") ||
                joined.contains("control_wrap") || joined.contains("tls-auth") || joined.contains("client_certificate")
            ) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "TunnelBear OpenVPN TLS/certificate handshake failed (${bestErrorLine.take(90)}). Re-import the official openvpn.zip bundle or switch server/protocol.",
                    reasonFa = "خطای گواهی یا TLS در اتصال OpenVPN تانل‌بیر (${bestErrorLine.take(90)}). فایل رسمی openvpn.zip را دوباره ایمپورت کنید یا سرور/پروتکل را عوض کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("openrung hop 1 failed") || joined.contains("openrung xray")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "OpenRung Hop-1 relay failed before reaching TunnelBear. Switch TunnelBear transport to WARP or retry.",
                    reasonFa = "رله لایه اول OpenRung قبل از رسیدن به TunnelBear قطع شد. حالت انتقال تانل‌بیر را روی WARP بگذارید یا دوباره تلاش کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
        }

        if (section == ActiveSectionEngine.FIREFOX_VPN) {
            if (joined.contains("token_blocked") || Regex("""\b406\b""").containsMatchIn(joined)) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Mozilla/Fastly anti-bot check rejected direct sign-in (HTTP 406). Use Browser Panel sign-in or switch Firefox bridge mode to WARP/OpenRung.",
                    reasonFa = "بررسی ضدربات موزیلا/Fastly درخواست را رد کرد (406). از ورود مرورگر استفاده کنید یا حالت پل فایرفاکس را روی WARP یا OpenRung بگذارید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("need_totp") || joined.contains("wrong_totp") || joined.contains("need_captcha") || joined.contains("captcha_required")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Mozilla account sign-in requires additional verification (TOTP or CAPTCHA). Complete verification inside the Firefox VPN tab.",
                    reasonFa = "ورود به حساب موزیلا نیاز به تایید اضافی (کد Authenticator یا کپچا) دارد. از داخل تب Firefox VPN تایید را تکمیل کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("local-api.token") || (joined.contains("10820") && (joined.contains("bind") || joined.contains("in use") || joined.contains("occupied")))) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Firefox VPN local control panel (127.0.0.1:10820) is busy or missing its local token. Disconnect other VPN engines and retry.",
                    reasonFa = "پنل محلی فایرفاکس (127.0.0.1:10820) اشغال است یا توکن محلی آن ساخته نشده. ابتدا سایر موتورهای VPN را قطع کنید و دوباره تلاش کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("accounts=0") || joined.contains("no account") || joined.contains("not logged in") || joined.contains("login required") || joined.contains("signed_out")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Firefox VPN has no active account or token yet. Open the Firefox VPN panel and add/sign in an account first.",
                    reasonFa = "هیچ حساب فعالی در بخش Firefox VPN ثبت نشده است. ابتدا از پنل فایرفاکس یک حساب اضافه کنید و دوباره متصل شوید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
        }

        if (section == ActiveSectionEngine.OPENRUNG) {
            if (joined.contains("broker discovery failed") || joined.contains("no openrung relays") || joined.contains("no matching openrung relays")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "OpenRung broker discovery failed or no relays matched the selected country (${bestErrorLine.take(90)}). Switch country to AUTO or retry.",
                    reasonFa = "ارتباط با بروکر OpenRung برقرار نشد یا رله‌ای برای کشور انتخابی پیدا نشد (${bestErrorLine.take(90)}). کشور را روی خودکار (AUTO) بگذارید یا دوباره تلاش کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("relay access auth failed") || joined.contains("device key")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "OpenRung anonymous device authentication failed (${bestErrorLine.take(90)}). Retry or check your internet connection.",
                    reasonFa = "احراز هویت ناشناس دستگاه در OpenRung ناموفق بود (${bestErrorLine.take(90)}). دوباره تلاش کنید یا اتصال اینترنت را بررسی کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
            if (joined.contains("direct and wss fallback both failed") || joined.contains("no openrung relay reachable") || joined.contains("no direct relay reachable")) {
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Both OpenRung direct (VLESS Reality) and WSS/CDN fallback failed on this ISP (${bestErrorLine.take(90)}). Try WSS mode, change country to AUTO, or switch to another engine.",
                    reasonFa = "هم اتصال مستقیم OpenRung (VLESS Reality) و هم مسیر جایگزین WSS/CDN روی این اپراتور متصل نشد (${bestErrorLine.take(90)}). حالت WSS یا کشور خودکار را امتحان کنید.",
                    suggestions = listOf(RecoveryAction.OPEN_LOGS),
                )
            }
        }

        if ((section == ActiveSectionEngine.PROTON || section == ActiveSectionEngine.FIREFOX_VPN) &&
            (joined.contains("openrung hop 1 failed") || joined.contains("openrung xray") || joined.contains("openrung bridge"))
        ) {
            return ConnectionError.HandshakeTimeout(
                reasonEn = "OpenRung Hop-1 relay failed before reaching ${section.titleEn} (${bestErrorLine.take(90)}). Switch the chain bridge mode to WARP or retry.",
                reasonFa = "رله لایه اول OpenRung قبل از رسیدن به ${section.titleFa} قطع شد (${bestErrorLine.take(90)}). حالت پل زنجیره‌ای را روی WARP بگذارید یا دوباره تلاش کنید.",
                suggestions = listOf(RecoveryAction.OPEN_LOGS),
            )
        }

        // If rawError already has a rich Persian diagnosis (e.g., already passed through diagnose()),
        // preserve it unless recent logs reveal a more specific MASQUE/TLS/Config/Port failure.
        val isGenericRaw = rawError is ConnectionError.ProcessExited ||
            rawError.reasonFa == ConnectionError.HandshakeTimeout().reasonFa ||
            rawError.reasonFa.isBlank()

        val hasSpecificLogSignal = joined.contains("authentication failed") ||
            joined.contains("auth-retry none") ||
            joined.contains("auth_failed") ||
            joined.contains("certificate verify failed") ||
            joined.contains("control_wrap") ||
            joined.contains("tls-auth") ||
            joined.contains("openvpn") ||
            joined.contains("address already in use") ||
            joined.contains("parse sing-box") ||
            joined.contains("legacy dns server") ||
            joined.contains("connect-ip") ||
            joined.contains("goaway") ||
            joined.contains("rst_stream") ||
            joined.contains("unexpected alpn") ||
            joined.contains("status 429") ||
            joined.contains("aether-masque.toml") ||
            joined.contains("obfs4") ||
            joined.contains("lyrebird") ||
            joined.contains("peer public key pin mismatch") ||
            joined.contains("tls:") ||
            joined.contains("x509") ||
            joined.contains("no recent network activity") ||
            joined.contains("network is unreachable")

        if (!isGenericRaw && !hasSpecificLogSignal) {
            return rawError
        }

        val combinedLine = if (bestErrorLine.isNotBlank()) bestErrorLine else tail.takeLast(4).joinToString(" | ")
        val errLower = combinedLine.lowercase()
        return diagnose(
            rawError = rawError,
            lastLogLine = combinedLine,
            usePsiphon = usePsiphon || errLower.contains("psiphon"),
            isAkamaiCdn = isAkamaiCdn || errLower.contains("akamai") || errLower.contains("cdn-front"),
            isMasqueHttp2 = isMasqueHttp2 || errLower.contains("masque/h2") || errLower.contains("h2-peer"),
            isDnsSection = section == ActiveSectionEngine.DNS,
        )
    }

    /**
     * Builds a complete, structured, copy-ready error report containing the diagnosis,
     * the exact connection stage where failure happened, and the recent connection process logs.
     */
    fun buildDiagnosticReport(
        section: ActiveSectionEngine,
        error: ConnectionError,
        stageLabelFa: String = "",
        stageLabelEn: String = "",
        recentLogs: List<String> = emptyList(),
        platformLabel: String = "",
    ): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        return buildString {
            appendLine("=== PNIFOX Connection Error Report ===")
            appendLine("Time: $ts")
            if (platformLabel.isNotBlank()) appendLine("Platform: $platformLabel")
            appendLine("Section: ${section.titleEn} (${section.titleFa})")
            if (stageLabelFa.isNotBlank() || stageLabelEn.isNotBlank()) {
                val stage = listOf(stageLabelEn, stageLabelFa).filter { it.isNotBlank() }.joinToString(" / ")
                appendLine("Failed At Stage: $stage")
            }
            appendLine("Error Type: ${error.titleEn} (${error.titleFa})")
            appendLine("Diagnosis (FA): ${DiagnosticReportBuilder.sanitizeText(error.reasonFa)}")
            appendLine("Diagnosis (EN): ${DiagnosticReportBuilder.sanitizeText(error.reasonEn)}")
            appendLine()
            appendLine("--- Connection Process Logs (Last ${recentLogs.size} lines) ---")
            if (recentLogs.isEmpty()) {
                appendLine("(No log lines captured)")
            } else {
                recentLogs.forEach { appendLine(DiagnosticReportBuilder.sanitizeText(it)) }
            }
            append("=== End of Report ===")
        }
    }
}