package ir.pnifox.core.vpn

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL
import java.net.URLEncoder

data class ControlExitHealth(
    val name: String,
    val state: String,
    val slash24: String,
    val loc: String,
    val rttMs: Long,
)

data class ControlServiceRow(
    val id: String,
    val currentExit: String,
    val pinnedExit: String? = null,
    val pinRemainingSec: Long = 0L,
    val preferExits: List<String> = emptyList(),
    val autoSwitch: Boolean = true,
    val probeType: String = "",
)

data class ControlStatusSnapshot(
    val mode: String,
    val exits: List<ControlExitHealth>,
    val services: List<ControlServiceRow>,
)

data class ControlOverrideResult(
    val service: String,
    val pinnedExit: String,
    val ttlMin: Int,
)

/**
 * Authenticated loopback HTTP client for `pnifox-core --control-bind 127.0.0.1:10830`.
 *
 * Uses [Proxy.NO_PROXY] so requests never loop through system/VPN proxies, and sends
 * `Authorization: Bearer <token>` from [LocalSocksSessionAuth.activeControlToken].
 */
object PnifoxCoreControlClient {

    const val DEFAULT_PORT = 10830

    private val json = Json { ignoreUnknownKeys = true }

    private val exitDisplayOrder = mapOf("psiphon" to 0, "opera" to 1, "fast" to 2)

    fun serviceDisplayName(serviceId: String, persian: Boolean): String = when (serviceId) {
        "ai_google" -> if (persian) "جمینی و هوش مصنوعی گوگل" else "Gemini / Google AI"
        "ai_openai" -> if (persian) "ChatGPT و OpenAI" else "ChatGPT / OpenAI"
        "ai_anthropic" -> if (persian) "کلود (Claude)" else "Claude / Anthropic"
        "ai_other" -> if (persian) "xAI، پرپلکسیتی و سایر AI" else "xAI / Perplexity / AI"
        "dev_sanctioned" -> if (persian) "ابزارهای برنامه‌نویسی (Android/Docker)" else "Dev Tools (Android / Docker)"
        "media_gaming" -> if (persian) "اسپاتیفای، استیم و گیمینگ" else "Spotify / Steam / Gaming"
        "finance_strict" -> if (persian) "سرویس‌های مالی (قفل امن)" else "Finance (Strict No-Probe)"
        "telegram_raw" -> if (persian) "تلگرام" else "Telegram"
        else -> serviceId
    }

    fun exitDisplayName(exitName: String): String = when (exitName.lowercase()) {
        "psiphon" -> "Psiphon"
        "opera" -> "Opera VPN"
        "fast" -> "WARP Fast"
        else -> exitName
    }

    suspend fun fetchStatus(
        port: Int = DEFAULT_PORT,
        token: String? = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.activePass,
    ): Result<ControlStatusSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val body = request(
                url = "http://127.0.0.1:$port/status",
                method = "GET",
                token = token,
            )
            val root = json.parseToJsonElement(body).jsonObject
            val mode = root["mode"]?.jsonPrimitive?.contentOrNull.orEmpty()

            val exitsObj = root["exits"]?.jsonObject
            val exits = exitsObj?.entries?.map { (name, el) ->
                val obj = el.jsonObject
                ControlExitHealth(
                    name = name,
                    state = obj["state"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    slash24 = obj["slash24"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    loc = obj["loc"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    rttMs = obj["rtt_ms"]?.jsonPrimitive?.longOrNull ?: 0L,
                )
            }?.sortedWith(compareBy<ControlExitHealth> { exitDisplayOrder[it.name] ?: 99 }.thenBy { it.name })
                ?: emptyList()

            val servicesArr = root["services"]?.jsonArray
            val services = servicesArr?.map { el ->
                val obj = el.jsonObject
                ControlServiceRow(
                    id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    currentExit = obj["current_exit"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    pinnedExit = obj["pinned_exit"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() },
                    pinRemainingSec = obj["pin_remaining_sec"]?.jsonPrimitive?.longOrNull ?: 0L,
                    preferExits = obj["prefer_exits"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList(),
                    autoSwitch = obj["auto_switch"]?.jsonPrimitive?.booleanOrNull ?: true,
                    probeType = obj["probe_type"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            } ?: emptyList()

            ControlStatusSnapshot(mode = mode, exits = exits, services = services)
        }
    }

    suspend fun cycleNextExit(
        serviceId: String,
        ttlMin: Int = 120,
        port: Int = DEFAULT_PORT,
        token: String? = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.activePass,
    ): Result<ControlOverrideResult> = overrideExit(
        serviceId = serviceId,
        exitArg = "next",
        ttlMin = ttlMin,
        port = port,
        token = token,
    )

    suspend fun overrideExit(
        serviceId: String,
        exitArg: String,
        ttlMin: Int = 120,
        port: Int = DEFAULT_PORT,
        token: String? = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.activePass,
    ): Result<ControlOverrideResult> = withContext(Dispatchers.IO) {
        runCatching {
            val encSvc = URLEncoder.encode(serviceId, "UTF-8")
            val encExit = URLEncoder.encode(exitArg, "UTF-8")
            val clampedTtl = ttlMin.coerceIn(1, 24 * 60)
            val body = request(
                url = "http://127.0.0.1:$port/override?service=$encSvc&exit=$encExit&ttl_min=$clampedTtl",
                method = "POST",
                token = token,
            )
            val obj = json.parseToJsonElement(body).jsonObject
            ControlOverrideResult(
                service = obj["service"]?.jsonPrimitive?.contentOrNull ?: serviceId,
                pinnedExit = obj["pinned_exit"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                ttlMin = obj["ttl_min"]?.jsonPrimitive?.intOrNull ?: clampedTtl,
            )
        }
    }

    private fun request(url: String, method: String, token: String?): String {
        val conn = (URL(url).openConnection(Proxy.NO_PROXY) as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 2_000
            readTimeout = 2_500
            useCaches = false
            if (!token.isNullOrBlank()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
            if (method == "POST") {
                doOutput = true
                setFixedLengthStreamingMode(0)
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: ${text.trim().ifBlank { conn.responseMessage }}")
            }
            text
        } finally {
            conn.disconnect()
        }
    }
}
