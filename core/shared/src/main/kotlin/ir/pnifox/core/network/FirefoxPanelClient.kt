package ir.pnifox.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

data class FirefoxStatusSnapshot(
    val phase: String = "",
    val stateCode: String = "",
    val stateMessage: String = "",
    val selection: String = "",
    val selectionName: String = "",
    val countryCode: String = "",
    val countryName: String = "",
    val cityName: String = "",
    val transport: String = "",
    val exitIpv4: String = "",
    val exitCountryCode: String = "",
    val exitCity: String = "",
    val wakeError: String = "",
    val wakeErrorCode: String = "",
)

data class FirefoxAccountInfo(
    val id: String,
    val email: String,
    val enabled: Boolean,
    val active: Boolean,
    val status: String,
    val reason: String,
    val unlimited: Boolean,
    val limitBytes: Long,
    val remainingBytes: Long,
    val usedPercent: Double,
    val hasPassword: Boolean,
) {
    val usedBytes: Long
        get() = if (unlimited || limitBytes <= 0L) 0L else (limitBytes - remainingBytes).coerceAtLeast(0L)
}

data class FirefoxLocationInfo(
    val code: String,
    val name: String,
    val city: String = "",
    val server: String = "",
    val recommended: Boolean = false,
    val pingMs: Long = 0L,
    val pingError: String = "",
) {
    val flagEmoji: String
        get() = FirefoxPanelClient.countryFlagEmoji(code)
}

data class FirefoxSignInState(
    val id: String = "",
    val email: String = "",
    val step: String = "",
    val message: String = "",
    val error: String = "",
    val errorCode: String = "",
    val captchaDataUrl: String = "",
    val accountId: String = "",
) {
    val isWaitingForInput: Boolean
        get() = step == "need_email_code" || step == "need_totp" || step == "need_unblock_code" || step == "need_captcha"

    val isTerminal: Boolean
        get() = step == "done" || step == "failed" || step == "cancelled"

    val isBotBlocked: Boolean
        get() = errorCode == "blocked" || errorCode == "token_blocked" ||
            BOT_406_REGEX.containsMatchIn(error) ||
            BOT_WORD_REGEX.containsMatchIn(error)

    companion object {
        private val BOT_406_REGEX = Regex("""\b406\b""")
        private val BOT_WORD_REGEX = Regex("""\bbot\b""", RegexOption.IGNORE_CASE)
    }
}

data class FirefoxCoreSettings(
    val transport: String = "h2",
    val ipVersion: String = "auto",
    val helloSplit: String = "off",
    val apiRelay: String = "",
    val apiRelayEnabled: Boolean = false,
    val sharedRelayEnabled: Boolean = true,
    val apiRelayEch: String = "on",
    val edge: String = "",
    val upstreamProxyEnabled: Boolean = false,
    val upstreamProxy: String = "",
)

/**
 * Native HTTP JSON client for the embedded Firefox VPN (Mozilla Fastly) local core API
 * on `http://127.0.0.1:10820/api`. Shared between Android and Windows Desktop so sign-in,
 * account quota management, country selection, real-delay ping testing, and protocol tuning
 * happen 100% natively inside pnifox without opening an external web panel.
 */
class FirefoxPanelClient(
    private val baseUrl: String = "http://127.0.0.1:10820/api",
    private val dataDirProvider: () -> File? = { null },
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val jsonMedia = "application/json; charset=utf-8".toMediaType()

    private val settingsMutex = Mutex()

    private val fastClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val pingClient = fastClient.newBuilder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(130, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(145, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun close() {
        runCatching { fastClient.dispatcher.cancelAll() }
        runCatching { fastClient.dispatcher.executorService.shutdown() }
        runCatching { fastClient.connectionPool.evictAll() }
        runCatching { pingClient.dispatcher.cancelAll() }
        runCatching { pingClient.dispatcher.executorService.shutdown() }
        runCatching { pingClient.connectionPool.evictAll() }
    }

    private fun encodePathSeg(raw: String): String =
        java.net.URLEncoder.encode(raw, "UTF-8")
            .replace("+", "%20")
            .replace("%7E", "~")

    private fun isLoopbackUrl(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return host == "127.0.0.1" || host == "localhost" || host == "::1" || host == "[::1]"
    }

    private fun localToken(): String? {
        val dir = dataDirProvider() ?: return null
        val f = File(dir, "local-api.token")
        return runCatching { if (f.exists()) f.readText().trim().ifBlank { null } else null }.getOrNull()
    }

    private fun Request.Builder.withLocalAuth(targetUrl: String): Request.Builder {
        if (isLoopbackUrl(targetUrl)) {
            localToken()?.let { header("X-Local-Token", it) }
        }
        return this
    }

    private fun readBoundedBody(body: okhttp3.ResponseBody?, maxBytes: Long = 4L * 1024L * 1024L): String {
        if (body == null) return ""
        val src = body.source()
        src.request(maxBytes + 1L)
        val buf = src.buffer
        val toRead = minOf(buf.size, maxBytes)
        return buf.clone().readUtf8(toRead)
    }

    private suspend fun executeJson(
        method: String,
        path: String,
        body: String? = null,
        longTimeout: Boolean = false,
    ): Result<JsonObject> = withContext(Dispatchers.IO) {
        runCatching {
            val fullUrl = "$baseUrl$path"
            require(isLoopbackUrl(fullUrl)) { "Refusing non-loopback Firefox panel URL" }
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .withLocalAuth(fullUrl)
            when (method) {
                "GET" -> reqBuilder.get()
                "POST" -> reqBuilder.post((body ?: "{}").toRequestBody(jsonMedia))
                "PUT" -> reqBuilder.put((body ?: "{}").toRequestBody(jsonMedia))
                "DELETE" -> {
                    if (body != null) reqBuilder.delete(body.toRequestBody(jsonMedia))
                    else reqBuilder.delete()
                }
            }
            val client = if (longTimeout) pingClient else fastClient
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val text = readBoundedBody(resp.body)
                if (!resp.isSuccessful) {
                    val parsedErr = runCatching {
                        if (text.isBlank()) JsonObject(emptyMap()) else json.parseToJsonElement(text).jsonObject
                    }.getOrDefault(JsonObject(emptyMap()))
                    val errMsg = parsedErr.str("error").ifBlank { "HTTP ${resp.code}" }
                    error(errMsg)
                }
                if (text.isBlank()) {
                    JsonObject(emptyMap())
                } else {
                    runCatching { json.parseToJsonElement(text).jsonObject }
                        .getOrElse { error("Invalid JSON response from Firefox panel (HTTP ${resp.code})") }
                }
            }
        }
    }

    suspend fun getStatus(): Result<FirefoxStatusSnapshot> = executeJson("GET", "/status").map { root ->
        val state = root.obj("state")
        val proxy = root.obj("proxy")
        val exit = root.obj("exit")
        FirefoxStatusSnapshot(
            phase = state?.str("phase").orEmpty(),
            stateCode = state?.str("code").orEmpty(),
            stateMessage = state?.str("message").orEmpty(),
            selection = root.str("selection"),
            selectionName = root.str("selection_name"),
            countryCode = proxy?.str("country_code").orEmpty(),
            countryName = proxy?.str("country_name").orEmpty(),
            cityName = proxy?.str("city_name").orEmpty(),
            transport = proxy?.str("transport").orEmpty(),
            exitIpv4 = exit?.str("ipv4").orEmpty(),
            exitCountryCode = exit?.str("country_code").orEmpty(),
            exitCity = exit?.str("city").orEmpty(),
            wakeError = proxy?.str("wake_error").orEmpty(),
            wakeErrorCode = proxy?.str("wake_error_code").orEmpty(),
        )
    }

    suspend fun getAccounts(): Result<List<FirefoxAccountInfo>> = executeJson("GET", "/accounts").map { root ->
        val arr = root.arr("accounts") ?: return@map emptyList()
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val usage = obj.obj("usage")
            FirefoxAccountInfo(
                id = obj.str("id"),
                email = obj.str("email"),
                enabled = obj.bool("enabled", true),
                active = obj.bool("active", false),
                status = obj.str("status"),
                reason = obj.str("reason"),
                unlimited = usage?.bool("unlimited", false) ?: false,
                limitBytes = (usage?.lng("limit_bytes") ?: 0L).coerceAtLeast(0L),
                remainingBytes = (usage?.lng("remaining_bytes") ?: 0L).coerceAtLeast(0L),
                usedPercent = obj.dbl("used_percent").coerceIn(0.0, 100.0),
                hasPassword = obj.bool("has_password", false),
            )
        }
    }

    suspend fun activateAccount(id: String): Result<Unit> =
        executeJson("POST", "/accounts/${encodePathSeg(id)}/activate", "{}").map { }

    suspend fun refreshAccount(id: String): Result<Unit> =
        executeJson("POST", "/accounts/${encodePathSeg(id)}/refresh", "{}").map { }

    suspend fun removeAccount(id: String): Result<Unit> =
        executeJson("DELETE", "/accounts/${encodePathSeg(id)}").map { }

    suspend fun startSignIn(email: String, password: String): Result<FirefoxSignInState> {
        val payload = buildJsonObject {
            put("email", email.trim())
            put("password", password)
        }.toString()
        return executeJson("POST", "/signin", payload).map { parseSignIn(it) }
    }

    suspend fun startBrowserSignIn(email: String, sessionToken: String): Result<FirefoxSignInState> {
        val payload = buildJsonObject {
            put("email", email.trim())
            put("session_token", sessionToken.trim())
        }.toString()
        return executeJson("POST", "/signin/browser", payload).map { parseSignIn(it) }
    }

    suspend fun getSignIn(id: String): Result<FirefoxSignInState> =
        executeJson("GET", "/signin/${encodePathSeg(id)}").map { parseSignIn(it) }

    suspend fun answerSignIn(id: String, value: String): Result<FirefoxSignInState> {
        val payload = buildJsonObject { put("value", value.trim()) }.toString()
        return executeJson("POST", "/signin/${encodePathSeg(id)}", payload).map { parseSignIn(it) }
    }

    suspend fun cancelSignIn(id: String): Result<Unit> =
        executeJson("DELETE", "/signin/${encodePathSeg(id)}").map { }

    suspend fun getLocations(): Result<List<FirefoxLocationInfo>> = executeJson("GET", "/locations").map { root ->
        val arr = root.arr("locations") ?: return@map emptyList()
        arr.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            FirefoxLocationInfo(
                code = obj.str("code").uppercase(),
                name = obj.str("name"),
                city = obj.str("city"),
                server = obj.str("server"),
                recommended = obj.bool("recommended", false),
                pingMs = obj.lng("ping_ms"),
                pingError = obj.str("ping_error"),
            )
        }
    }

    suspend fun pingAllLocations(fresh: Boolean = true): Result<List<FirefoxLocationInfo>> {
        val payload = buildJsonObject {
            put("fresh", fresh)
            put("stream", false)
        }.toString()
        return executeJson("POST", "/locations/ping", payload, longTimeout = true).fold(
            onSuccess = { root ->
                val arr = root.arr("locations")
                if (arr != null && arr.isNotEmpty()) {
                    Result.success(
                        arr.mapNotNull { el ->
                            val obj = el as? JsonObject ?: return@mapNotNull null
                            FirefoxLocationInfo(
                                code = obj.str("code").uppercase(),
                                name = obj.str("name"),
                                city = obj.str("city"),
                                server = obj.str("server"),
                                recommended = obj.bool("recommended", false),
                                pingMs = obj.lng("ping_ms"),
                                pingError = obj.str("ping_error"),
                            )
                        },
                    )
                } else {
                    getLocations()
                }
            },
            onFailure = { Result.failure(it) },
        )
    }

    suspend fun setLocation(countryCodeOrMode: String): Result<Unit> {
        val payload = buildJsonObject { put("country", countryCodeOrMode.trim()) }.toString()
        return executeJson("POST", "/location", payload).map { }
    }

    suspend fun getSettings(): Result<FirefoxCoreSettings> = executeJson("GET", "/settings").map { root ->
        val cfg = root.obj("config") ?: root
        val proxy = cfg.obj("proxy")
        val net = cfg.obj("network")
        FirefoxCoreSettings(
            transport = proxy?.str("transport").orEmpty().ifBlank { "h2" },
            ipVersion = proxy?.str("ip_version").orEmpty().ifBlank { "auto" },
            helloSplit = net?.str("hello_split").orEmpty().ifBlank { "off" },
            apiRelay = net?.str("api_relay").orEmpty(),
            apiRelayEnabled = net?.bool("api_relay_enabled", false) ?: false,
            sharedRelayEnabled = net?.bool("shared_relay_enabled", true) ?: true,
            apiRelayEch = net?.str("api_relay_ech").orEmpty().ifBlank { "on" },
            edge = net?.str("edge").orEmpty(),
            upstreamProxyEnabled = net?.bool("upstream_proxy_enabled", false) ?: false,
            upstreamProxy = net?.str("upstream_proxy").orEmpty(),
        )
    }

    suspend fun updateSettings(
        transport: String,
        ipVersion: String,
        helloSplit: String,
        apiRelay: String? = null,
        apiRelayEnabled: Boolean? = null,
        sharedRelayEnabled: Boolean? = null,
        apiRelayEch: String? = null,
        edge: String? = null,
    ): Result<Unit> = settingsMutex.withLock {
        val current = executeJson("GET", "/settings").getOrElse { return@withLock Result.failure(it) }
        val cfg = current.obj("config") ?: return@withLock Result.failure(IllegalStateException("Missing config in /api/settings"))
        val oldProxy = cfg.obj("proxy") ?: JsonObject(emptyMap())
        val oldNet = cfg.obj("network") ?: JsonObject(emptyMap())

        val newProxy = JsonObject(
            oldProxy.toMutableMap().apply {
                put("transport", JsonPrimitive(transport))
                put("ip_version", JsonPrimitive(ipVersion))
            },
        )
        val newNet = JsonObject(
            oldNet.toMutableMap().apply {
                put("hello_split", JsonPrimitive(helloSplit))
                if (apiRelay != null) put("api_relay", JsonPrimitive(apiRelay.trim()))
                if (apiRelayEnabled != null) put("api_relay_enabled", JsonPrimitive(apiRelayEnabled))
                if (sharedRelayEnabled != null) put("shared_relay_enabled", JsonPrimitive(sharedRelayEnabled))
                if (apiRelayEch != null) put("api_relay_ech", JsonPrimitive(apiRelayEch.trim().ifBlank { "on" }))
                if (edge != null) put("edge", JsonPrimitive(edge.trim()))
            },
        )
        val newCfg = JsonObject(
            cfg.toMutableMap().apply {
                put("proxy", newProxy)
                put("network", newNet)
            },
        )
        val payload = buildJsonObject { put("config", newCfg) }.toString()
        executeJson("PUT", "/settings", payload).map { }
    }


    suspend fun testRelay(url: String? = null): Result<String> {
        val payload = buildJsonObject {
            if (!url.isNullOrBlank()) put("url", url.trim())
            put("stream", false)
        }.toString()
        return executeJson("POST", "/relay/test", payload, longTimeout = true).map { root ->
            val ok = root.bool("ok", false)
            val ms = root.lng("total_ms", 0L)
            val host = root.str("host")
            if (ok) {
                "رله سالم و آماده است ($host • ${ms}ms)"
            } else {
                val steps = root.arr("steps")
                val errDetail = steps?.lastOrNull()?.let { (it as? JsonObject)?.str("detail") }.orEmpty()
                "تست رله ناموفق بود: ${errDetail.ifBlank { "عدم پاسخ از رله" }}"
            }
        }
    }

    private fun parseSignIn(obj: JsonObject): FirefoxSignInState = FirefoxSignInState(
        id = obj.str("id"),
        email = obj.str("email"),
        step = obj.str("step"),
        message = obj.str("message"),
        error = obj.str("error"),
        errorCode = obj.str("error_code"),
        captchaDataUrl = obj.str("captcha"),
        accountId = obj.str("account_id"),
    )

    companion object {
        private val configJson = Json { ignoreUnknownKeys = true; isLenient = true; prettyPrint = true }

        /**
         * Safely patches `config.json` inside the Firefox VPN data directory BEFORE daemon launch
         * to wire the built-in Aether/WARP upstream SOCKS5 bridge (`network.upstream_proxy*`) and
         * resilient DNS servers (eliminating Android `[::1]:53` fallback failures on Irancell).
         */
        private fun isValidIpv4Literal(raw: String): Boolean {
            val parts = raw.split('.')
            if (parts.size != 4) return false
            return parts.all { part ->
                val v = part.toIntOrNull()
                v != null && v in 0..255 && part.length <= 3
            }
        }

        private fun isValidIpv6Literal(raw: String): Boolean {
            val stripped = raw.removePrefix("[").removeSuffix("]")
            if (!stripped.contains(':') || stripped.any { !it.isDigit() && it !in 'a'..'f' && it !in 'A'..'F' && it != ':' && it != '.' }) {
                return false
            }
            return runCatching { java.net.InetAddress.getByName(stripped) is java.net.Inet6Address }.getOrDefault(false)
        }

        private fun setOwnerOnlyPermissions(file: File) {
            runCatching {
                file.setReadable(false, false)
                file.setWritable(false, false)
                file.setExecutable(false, false)
                file.setReadable(true, true)
                file.setWritable(true, true)
            }
        }

        fun patchConfigJson(
            dataDir: File,
            enableBridge: Boolean,
            bridgeSocksAddr: String = "127.0.0.1:10815",
            ensureResilientDns: Boolean = true,
            preferredDns: String? = null,
            ipVersion: String? = null,
        ): Result<Unit> = runCatching {
            dataDir.mkdirs()
            val cfgFile = File(dataDir, "config.json")
            val existing: JsonObject = if (cfgFile.exists() && cfgFile.length() > 2L) {
                runCatching { configJson.parseToJsonElement(cfgFile.readText(Charsets.UTF_8)).jsonObject }
                    .getOrDefault(JsonObject(emptyMap()))
            } else {
                JsonObject(emptyMap())
            }
            val oldNet = existing.obj("network") ?: JsonObject(emptyMap())
            val newNet = JsonObject(
                oldNet.toMutableMap().apply {
                    put("upstream_proxy_enabled", JsonPrimitive(enableBridge))
                    put("upstream_proxy", JsonPrimitive(if (enableBridge) bridgeSocksAddr else ""))
                },
            )
            val oldProxy = existing.obj("proxy") ?: JsonObject(emptyMap())
            val curCountry = oldProxy.str("country")
            val newProxy = JsonObject(
                oldProxy.toMutableMap().apply {
                    if (curCountry.isBlank()) put("country", JsonPrimitive("fastest"))
                    if (!ipVersion.isNullOrBlank()) put("ip_version", JsonPrimitive(ipVersion.trim()))
                },
            )
            val mergedMap = existing.toMutableMap().apply {
                put("proxy", newProxy)
                put("network", newNet)
            }
            val normalizedPreferred = preferredDns?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
                when {
                    raw.startsWith("https://", ignoreCase = true) ||
                        raw.startsWith("tls://", ignoreCase = true) ||
                        raw.startsWith("quic://", ignoreCase = true) -> raw
                    isValidIpv4Literal(raw) -> "$raw:53"
                    isValidIpv6Literal(raw) -> "[${raw.removePrefix("[").removeSuffix("]")}]:53"
                    else -> {
                        val hostPart = raw.substringBeforeLast(':')
                        val portPart = raw.substringAfterLast(':').toIntOrNull()
                        if (portPart != null && portPart in 1..65535 && (isValidIpv4Literal(hostPart) || isValidIpv6Literal(hostPart))) {
                            raw
                        } else {
                            null
                        }
                    }
                }
            }
            if (ensureResilientDns || normalizedPreferred != null) {
                val oldDns = existing.obj("dns") ?: JsonObject(emptyMap())
                val curServers = oldDns.arr("servers")
                    ?.mapNotNull { (it as? JsonPrimitive)?.content }
                    ?.filter { it.isNotBlank() }
                    .orEmpty()
                val desired = listOf(
                    "https://1.1.1.1/dns-query",
                    "https://8.8.8.8/dns-query",
                    "https://9.9.9.9/dns-query",
                    "https://dns.adguard-dns.com/dns-query",
                    "178.22.122.100:53",
                    "185.51.200.2:53",
                )
                if (normalizedPreferred != null || curServers.isEmpty() || curServers.size <= 3) {
                    val combined = buildList {
                        if (normalizedPreferred != null) add(normalizedPreferred)
                        addAll(curServers)
                        if (ensureResilientDns && (curServers.isEmpty() || curServers.size <= 3)) {
                            addAll(desired)
                        }
                    }.distinct()
                    val newDns = JsonObject(
                        oldDns.toMutableMap().apply {
                            put("servers", JsonArray(combined.map { JsonPrimitive(it) }))
                            if (!containsKey("fallback_to_system")) {
                                put("fallback_to_system", JsonPrimitive(true))
                            }
                        },
                    )
                    mergedMap["dns"] = newDns
                }
            }
            val serialized = configJson.encodeToString(JsonObject.serializer(), JsonObject(mergedMap))
            val tmpFile = File.createTempFile("config-", ".tmp", dataDir)
            try {
                setOwnerOnlyPermissions(tmpFile)
                tmpFile.writeText(serialized, Charsets.UTF_8)
                if (!tmpFile.renameTo(cfgFile)) {
                    // Safe fallback: overwrite in place without deleting cfgFile first
                    tmpFile.copyTo(cfgFile, overwrite = true)
                    runCatching { tmpFile.delete() }
                }
                setOwnerOnlyPermissions(cfgFile)
            } finally {
                if (tmpFile.exists()) runCatching { tmpFile.delete() }
            }
        }

        fun countryFlagEmoji(countryCode: String): String {
            val code = countryCode.trim().uppercase()
            if (code.length != 2 || code[0] !in 'A'..'Z' || code[1] !in 'A'..'Z') return "🌐"
            val first = Character.codePointAt(code, 0) - 0x41 + 0x1F1E6
            val second = Character.codePointAt(code, 1) - 0x41 + 0x1F1E6
            return String(Character.toChars(first)) + String(Character.toChars(second))
        }

        fun formatQuotaFa(acc: FirefoxAccountInfo): String {
            if (acc.unlimited) return "نامحدود (طرح ویژه موزیلا)"
            if (acc.limitBytes <= 0L) return "حجم نامشخص"
            val remGb = acc.remainingBytes / (1024.0 * 1024.0 * 1024.0)
            val limGb = acc.limitBytes / (1024.0 * 1024.0 * 1024.0)
            return String.format(java.util.Locale.US, "%.1f از %.0f گیگابایت باقی‌مانده", remGb, limGb)
        }

        fun translateSignInErrorFa(state: FirefoxSignInState): String = when (state.errorCode) {
            "no_account" -> "حساب موزیلا با این ایمیل پیدا نشد. اول روی «ساخت حساب جدید موزیلا» بزنید."
            "wrong_password" -> "رمز عبور اشتباه است."
            "no_password" -> "این حساب با گوگل یا اپل ساخته شده و رمز ندارد؛ از ورود جایگزین مرورگر استفاده کنید."
            "too_many_attempts" -> "تعداد تلاش‌های ناموفق زیاد بوده؛ چند دقیقه دیگر امتحان کنید."
            "wrong_code" -> "کد تایید ایمیل اشتباه یا منقضی است؛ دوباره وارد کنید."
            "wrong_totp" -> "کد احراز هویت (Authenticator) اشتباه است."
            "unblock_code_rejected" -> "کد Unblock اشتباه است؛ کد جدید داخل ایمیل را بزنید."
            "too_many_codes" -> "درخواست کد بیش از حد بوده؛ کمی صبر کنید."
            "timed_out", "session_expired" -> "مهلت ورود تمام شد؛ دوباره تلاش کنید."
            "captcha_required", "need_captcha" -> "تایید تصویر امنیتی (کپچا) لازم است؛ کد تصویر را وارد کنید یا از ورود مرورگر استفاده کنید."
            "network" -> "ارتباط با سرورهای موزیلا برقرار نشد (فیلترینگ یا قطعی اینترنت)."
            "blocked", "token_blocked" -> "بررسی ضدربات Fastly ورود مستقیم را رد کرد؛ از دکمه «ورود جایگزین از پنل مرورگر» استفاده کنید."
            else -> state.error.ifBlank { "خطا در ورود به حساب موزیلا" }
        }
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: (this[key] as? JsonPrimitive)?.content?.takeIf { it != "null" }.orEmpty()

private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
    (this[key] as? JsonPrimitive)?.booleanOrNull ?: default

private fun JsonObject.lng(key: String, default: Long = 0L): Long =
    (this[key] as? JsonPrimitive)?.longOrNull ?: default

private fun JsonObject.dbl(key: String, default: Double = 0.0): Double =
    (this[key] as? JsonPrimitive)?.doubleOrNull ?: default

private fun JsonObject.obj(key: String): JsonObject? =
    this[key] as? JsonObject

private fun JsonObject.arr(key: String): JsonArray? =
    this[key] as? JsonArray
