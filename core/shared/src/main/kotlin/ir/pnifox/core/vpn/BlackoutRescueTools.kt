package ir.pnifox.core.vpn

import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.TelegramProxyEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.UUID
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

enum class SlipnetProtocolKind {
    DNSTT,
    DNSTT_SSH,
    NOIZDNS,
    SLIPSTREAM_QUIC,
}

data class SlipnetImportedConfig(
    val name: String,
    val protocolKind: SlipnetProtocolKind,
    val nameserver: String,
    val publicKeyHex: String,
    val resolverAddress: String,
    val tunnelMode: DnsTunnelMode,
    val innerProtocol: DnsInnerProtocol,
    val sshUsername: String = "",
    val sshPassword: String = "",
    val noteEn: String,
    val noteFa: String,
)

/**
 * Parses `slipnet://<BASE64_JSON>`, `dnstt://`, and `slipstream://` blackout links
 * into ready-to-apply `DnsTunnelSettings` fields with clear user compatibility notes.
 */
@OptIn(ExperimentalEncodingApi::class)
object SlipnetLinkParser {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(rawInput: String): Result<SlipnetImportedConfig> = runCatching {
        val text = rawInput.trim()
        require(text.isNotBlank()) { "Paste a slipnet://, dnstt://, or slipstream:// link first." }

        return@runCatching when {
            text.startsWith("slipnet://", ignoreCase = true) -> {
                val payload = text.substringAfter("://").trim()
                val decoded = decodeFlexibleBase64(payload)
                if (decoded.trimStart().startsWith("{")) {
                    parseJsonObject(json.parseToJsonElement(decoded).jsonObject)
                } else {
                    parseQueryStyle("slipnet://?$decoded")
                }
            }
            text.startsWith("dnstt://", ignoreCase = true) ||
                text.startsWith("slipstream://", ignoreCase = true) -> {
                val body = text.substringAfter("://").trim()
                val maybeDecoded = runCatching { decodeFlexibleBase64(body) }.getOrNull()
                if (maybeDecoded != null && maybeDecoded.trimStart().startsWith("{")) {
                    parseJsonObject(json.parseToJsonElement(maybeDecoded).jsonObject)
                } else {
                    parseQueryStyle(text)
                }
            }
            text.trimStart().startsWith("{") -> {
                parseJsonObject(json.parseToJsonElement(text).jsonObject)
            }
            else -> throw IllegalArgumentException("Unsupported format. Paste a slipnet://, dnstt://, or slipstream:// link.")
        }
    }

    private fun parseJsonObject(obj: JsonObject): SlipnetImportedConfig {
        fun field(vararg keys: String): String {
            for (k in keys) {
                val direct = obj[k]?.jsonPrimitive?.contentOrNull?.trim()
                if (!direct.isNullOrBlank()) return direct
            }
            return ""
        }

        val protoRaw = field("protocol", "type", "transport", "engine", "mode").lowercase()
        val ns = field("nameserver", "ns", "domain", "serverDomain", "nsDomain", "host")
        val pubKey = field("pubkey", "publicKey", "public_key", "key", "hexKey")
        val resolverRaw = field("resolver", "dns", "resolverIp", "dnsServer", "server")
        val name = field("name", "remark", "title", "label").ifBlank { ns.ifBlank { "Blackout DNS" } }

        val nestedSsh = obj["ssh"] as? JsonObject
        val sshUser = field("sshUsername", "sshUser", "username", "user")
            .ifBlank { nestedSsh?.get("username")?.jsonPrimitive?.contentOrNull.orEmpty() }
        val sshPass = field("sshPassword", "sshPass", "password", "pass")
            .ifBlank { nestedSsh?.get("password")?.jsonPrimitive?.contentOrNull.orEmpty() }

        require(ns.isNotBlank()) { "Missing nameserver / NS domain in config." }
        return buildResult(name, protoRaw, ns, pubKey, resolverRaw, sshUser, sshPass)
    }

    private fun parseQueryStyle(uri: String): SlipnetImportedConfig {
        val scheme = uri.substringBefore("://").lowercase()
        val afterScheme = uri.substringAfter("://")
        val withoutFragment = afterScheme.substringBefore('#')
        val authority = withoutFragment.substringBefore('?').trim()
        val query = withoutFragment.substringAfter('?', "")
        val params = parseQueryParams(query)

        val ns = (params["ns"] ?: params["domain"] ?: params["nameserver"] ?: authority).trim()
        val pubKey = (params["pubkey"] ?: params["publickey"] ?: params["key"] ?: "").trim()
        val resolverRaw = (params["dns"] ?: params["resolver"] ?: params["server"] ?: "").trim()
        val sshUser = (params["user"] ?: params["sshuser"] ?: "").trim()
        val sshPass = (params["pass"] ?: params["sshpass"] ?: "").trim()
        val protoRaw = (params["proto"] ?: params["type"] ?: params["transport"] ?: scheme).lowercase()
        val name = (params["name"] ?: params["remark"] ?: uri.substringAfter('#', "").ifBlank { ns }).trim()

        require(ns.isNotBlank()) { "Missing nameserver / NS domain in URI." }
        return buildResult(name, protoRaw, ns, pubKey, resolverRaw, sshUser, sshPass)
    }

    private fun buildResult(
        name: String,
        protoRaw: String,
        ns: String,
        pubKey: String,
        resolverRaw: String,
        sshUser: String,
        sshPass: String,
    ): SlipnetImportedConfig {
        val kind = when {
            "slipstream" in protoRaw -> SlipnetProtocolKind.SLIPSTREAM_QUIC
            "noiz" in protoRaw -> SlipnetProtocolKind.NOIZDNS
            sshUser.isNotBlank() || "ssh" in protoRaw -> SlipnetProtocolKind.DNSTT_SSH
            else -> SlipnetProtocolKind.DNSTT
        }
        val tunnelMode = when {
            resolverRaw.startsWith("https://", ignoreCase = true) -> DnsTunnelMode.DOH
            resolverRaw.startsWith("tls://", ignoreCase = true) -> DnsTunnelMode.DOT
            else -> DnsTunnelMode.UDP
        }
        val normalizedResolver = when {
            resolverRaw.isBlank() -> "1.1.1.1:53"
            tunnelMode == DnsTunnelMode.DOH || tunnelMode == DnsTunnelMode.DOT -> resolverRaw
            resolverRaw.contains(':') -> resolverRaw
            else -> "$resolverRaw:53"
        }
        val innerProto = if (sshUser.isNotBlank()) DnsInnerProtocol.SSH else DnsInnerProtocol.SOCKS5

        val (noteEn, noteFa) = when (kind) {
            SlipnetProtocolKind.SLIPSTREAM_QUIC ->
                "Slipstream (QUIC-DNS) fields imported. Note: bundled rescue engine uses DNSTT — if your server also accepts DNSTT on the same NS/resolver you can connect; pure Slipstream servers need a Slipstream client." to
                    "مشخصات Slipstream استخراج شد. نکته مهم: هسته داخلی فعلی pnifox روی DNSTT است؛ اگر سرور شما فقط Slipstream (QUIC) باشد مستقیم با DNSTT وصل نمی‌شود مگر اینکه DNSTT هم روی آن سرور فعال باشد."
            SlipnetProtocolKind.NOIZDNS ->
                "NoizDNS/DNSTT config ready! Tap 'Scan Port-53 Leak' to pick the fastest open resolver, then tap Connect." to
                    "کانفیگ آماده شد! حالا دکمه «اسکن نشتی پورت ۵۳» را بزنید تا سریع‌ترین رِزالور باز انتخاب شود و سپس دکمه اتصال را بزنید."
            SlipnetProtocolKind.DNSTT_SSH ->
                "DNSTT + SSH config imported cleanly. Pick a clean UDP/53 resolver and tap Connect." to
                    "کانفیگ DNSTT + SSH با موفقیت وارد شد. پس از انتخاب DNS سالم دکمه اتصال را بزنید."
            SlipnetProtocolKind.DNSTT ->
                "DNSTT config ready! Tap Connect or run 'Scan Port-53 Leak' first to test your ISP." to
                    "کانفیگ DNSTT آماده است! می‌توانید مستقیم وصل شوید یا ابتدا وضعیت نشتی پورت ۵۳ را اسکن کنید."
        }
        return SlipnetImportedConfig(
            name = name,
            protocolKind = kind,
            nameserver = ns,
            publicKeyHex = pubKey,
            resolverAddress = normalizedResolver,
            tunnelMode = tunnelMode,
            innerProtocol = innerProto,
            sshUsername = sshUser,
            sshPassword = sshPass,
            noteEn = noteEn,
            noteFa = noteFa,
        )
    }

    private fun decodeFlexibleBase64(input: String): String {
        val cleaned = input.trim().replace("\n", "").replace("\r", "").replace('-', '+').replace('_', '/')
        val padded = cleaned + "=".repeat((4 - cleaned.length % 4) % 4)
        return String(Base64.Default.decode(padded), StandardCharsets.UTF_8)
    }
}

/**
 * Parser, validator, FakeTLS SNI decoder, and real TCP/FakeTLS prober for
 * Telegram MTProto proxies (`ee...`, `dd...`, plain) and `tg://socks` launcher URIs.
 */
object TelegramProxyToolkit {

    private val proxyLinkRegex = Regex("""(?:tg://proxy|https?://t\.me/proxy)\?[^\s<>"']+""", RegexOption.IGNORE_CASE)

    fun parseProxies(rawText: String): List<TelegramProxyEntry> {
        val text = rawText.trim()
        if (text.isBlank()) return emptyList()

        val matches = proxyLinkRegex.findAll(text).map { it.value }.toList()
        val lines = if (matches.isEmpty()) listOf(text) else matches
        val results = mutableListOf<TelegramProxyEntry>()

        for (rawUrl in lines) {
            val query = rawUrl.substringAfter('?', "")
            if (query.isBlank()) continue
            val params = parseQueryParams(query)
            val server = (params["server"] ?: params["host"] ?: "").trim()
            val port = params["port"]?.toIntOrNull()?.takeIf { it in 1..65535 } ?: continue
            val secret = (params["secret"] ?: "").trim()
            if (server.isBlank() || secret.length < 16) continue

            val sni = extractFakeTlsDomain(secret)
            val isFakeTls = secret.startsWith("ee", ignoreCase = true) || sni.isNotBlank()
            val label = when {
                isFakeTls && sni.isNotBlank() -> "$server ($sni)"
                else -> server
            }
            results += TelegramProxyEntry(
                id = UUID.nameUUIDFromBytes("$server:$port:$secret".toByteArray()).toString().take(12),
                label = label,
                server = server,
                port = port,
                secret = secret,
                isFakeTls = isFakeTls,
                domainSni = sni,
            )
        }
        return results.distinctBy { "${it.server}:${it.port}:${it.secret}" }
    }

    fun extractFakeTlsDomain(secret: String): String {
        val clean = secret.trim().lowercase()
        if (!clean.startsWith("ee") || clean.length <= 36) return ""
        val domainHex = clean.substring(34)
        if (domainHex.length % 2 != 0 || !domainHex.all { it in '0'..'9' || it in 'a'..'f' }) return ""
        return runCatching {
            val bytes = ByteArray(domainHex.length / 2) { idx ->
                domainHex.substring(idx * 2, idx * 2 + 2).toInt(16).toByte()
            }
            val decoded = String(bytes, StandardCharsets.US_ASCII)
            if (decoded.all { it.code in 32..126 } && decoded.contains('.')) decoded else ""
        }.getOrDefault("")
    }

    fun buildTgSocksUri(host: String = "127.0.0.1", port: Int = 10820): String =
        "tg://socks?server=${urlEncode(host)}&port=$port"

    fun buildTgProxyUri(entry: TelegramProxyEntry): String =
        "tg://proxy?server=${urlEncode(entry.server)}&port=${entry.port}&secret=${urlEncode(entry.secret)}"

    fun probeProxy(entry: TelegramProxyEntry, timeoutMs: Int = 2_800): TelegramProxyEntry {
        val start = System.currentTimeMillis()
        val outcome = runCatching {
            Socket().use { sock ->
                sock.connect(InetSocketAddress(entry.server, entry.port), timeoutMs)
                sock.soTimeout = timeoutMs
                val tcpRtt = (System.currentTimeMillis() - start).coerceAtLeast(1L).toInt()
                if (entry.isFakeTls) {
                    val sniHost = entry.domainSni.ifBlank { "www.cloudflare.com" }
                    val hello = buildFakeTlsClientHello(sniHost)
                    sock.getOutputStream().write(hello)
                    sock.getOutputStream().flush()
                    // MTProto FakeTLS servers either return a TLS ServerHello (0x16) or hold quietly;
                    // ISP DPI RST triggers IOException immediately.
                    val buf = ByteArray(8)
                    val readOk = runCatching {
                        val n = sock.getInputStream().read(buf)
                        n >= 0
                    }.getOrElse { ex ->
                        // SocketTimeoutException means server held socket silently without RST (acceptable for FakeTLS)
                        ex is java.net.SocketTimeoutException
                    }
                    check(readOk) { "Connection reset by DPI during FakeTLS probe" }
                }
                tcpRtt
            }
        }
        return outcome.fold(
            onSuccess = { ms ->
                val domHint = if (entry.domainSni.isNotBlank()) " (${entry.domainSni})" else ""
                entry.copy(
                    lastPingMs = ms,
                    isReachable = true,
                    diagnosisEn = "Reachable (${ms}ms)$domHint — safe to tap Open in Telegram",
                    diagnosisFa = if (entry.isFakeTls) {
                        "قابل دسترس (${ms}ms)$domHint — اگر سرور واسط داخلی وایت‌لیست باشد در خاموشی هم باز می‌ماند"
                    } else {
                        "قابل دسترس (${ms}ms) — آماده اتصال در تلگرام"
                    },
                )
            },
            onFailure = { err ->
                entry.copy(
                    lastPingMs = -1,
                    isReachable = false,
                    diagnosisEn = "Unreachable / DPI Reset: ${err.message ?: "timeout"}",
                    diagnosisFa = "ناموفق یا مسدود (${err.message ?: "تایم‌اوت"}) — ممکن است IP بسته باشد یا خط وایت‌لیست نباشد",
                )
            },
        )
    }

    private fun buildFakeTlsClientHello(sniHost: String): ByteArray {
        val rng = SecureRandom()
        val randomBytes = ByteArray(32).also { rng.nextBytes(it) }
        val sessionId = ByteArray(32).also { rng.nextBytes(it) }
        val sniBytes = sniHost.toByteArray(StandardCharsets.US_ASCII)

        // Build SNI Extension (0x0000)
        val sniExt = ByteArrayOutputStream().apply {
            val listLen = sniBytes.size + 3
            val extLen = listLen + 2
            write(byteArrayOf(0x00, 0x00))
            write(byteArrayOf((extLen shr 8).toByte(), extLen.toByte()))
            write(byteArrayOf((listLen shr 8).toByte(), listLen.toByte()))
            write(0x00) // host_name
            write(byteArrayOf((sniBytes.size shr 8).toByte(), sniBytes.size.toByte()))
            write(sniBytes)
        }.toByteArray()

        val body = ByteArrayOutputStream().apply {
            write(byteArrayOf(0x03, 0x03)) // TLS 1.2 legacy version
            write(randomBytes)
            write(sessionId.size)
            write(sessionId)
            // Minimal cipher suites
            write(byteArrayOf(0x00, 0x04, 0x13, 0x01, 0x13, 0x02))
            // Compression methods: null
            write(byteArrayOf(0x01, 0x00))
            // Extensions length + SNI extension
            write(byteArrayOf((sniExt.size shr 8).toByte(), sniExt.size.toByte()))
            write(sniExt)
        }.toByteArray()

        return ByteArrayOutputStream().apply {
            val hsLen = body.size
            val recLen = hsLen + 4
            write(byteArrayOf(0x16, 0x03, 0x01, (recLen shr 8).toByte(), recLen.toByte()))
            write(byteArrayOf(0x01, (hsLen shr 16).toByte(), (hsLen shr 8).toByte(), hsLen.toByte()))
            write(body)
        }.toByteArray()
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())
}

private fun parseQueryParams(query: String): Map<String, String> =
    query.split('&').mapNotNull { pair ->
        val idx = pair.indexOf('=')
        if (idx <= 0) return@mapNotNull null
        val k = runCatching { URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name()) }.getOrElse { pair.substring(0, idx) }
        val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name()) }.getOrElse { pair.substring(idx + 1) }
        k.lowercase() to v
    }.toMap()
