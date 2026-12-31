package ir.pnifox.desktop.core

import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.network.ShareLinkParser
import ir.pnifox.core.network.SubscriptionClient
import ir.pnifox.core.vpn.LogRingBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit

data class SubscriptionFetchOutcome(
    val profiles: List<ProxyProfile>,
    val transportUsed: String,
)

class WindowsSubscriptionFetcher(
    httpClient: OkHttpClient,
    private val logs: LogRingBuffer,
) {
    private val sharedClient = SubscriptionClient(httpClient)

    suspend fun fetch(
        url: String,
        groupId: String,
        activeHttpPort: Int? = null,
        activeSocksPort: Int? = null,
    ): Result<SubscriptionFetchOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanUrl = validateSubscriptionUrl(url)
            var lastErr: Throwable? = null

            // 1. If an active local pnifox tunnel is running, prefer fetching through it
            val proxyCandidates = buildList {
                if (activeHttpPort != null) {
                    add("Active HTTP Tunnel :$activeHttpPort" to Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", activeHttpPort)))
                }
                if (activeSocksPort != null) {
                    add("Active SOCKS5 Tunnel :$activeSocksPort" to Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", activeSocksPort)))
                }
            }
            for ((label, proxy) in proxyCandidates) {
                val res = sharedClient.fetchSubscriptionProfiles(cleanUrl, groupId, proxy = proxy)
                val list = res.getOrNull()
                if (!list.isNullOrEmpty()) {
                    logs.append("Sub", LogLevel.INFO, "Fetched ${list.size} server(s) via $label")
                    return@runCatching SubscriptionFetchOutcome(list, label)
                }
                res.exceptionOrNull()?.let { lastErr = it }
            }

            // 2. Direct OkHttp with DoH DNS fallback
            val directRes = runCatching { sharedClient.fetchRawBody(cleanUrl, proxy = null) }
            if (directRes.isSuccess) {
                val parsed = parseOrExplainHtml(directRes.getOrThrow(), groupId)
                if (parsed.isNotEmpty()) {
                    logs.append("Sub", LogLevel.INFO, "Fetched ${parsed.size} server(s) directly (OkHttp)")
                    return@runCatching SubscriptionFetchOutcome(parsed, "Direct (OkHttp)")
                }
            } else {
                lastErr = directRes.exceptionOrNull()
                logs.append("Sub", LogLevel.WARN, "Direct OkHttp sub fetch failed (${lastErr?.message}), retrying via Windows TLS (Schannel)...")
            }

            // 3. Native TLS via system curl (defeats Java JSSE TLS access_denied fingerprints while keeping strict cert check)
            val curlLabelPrefix = if (WindowsPrivilegeHelper.isWindows()) "Windows TLS" else "Native TLS"
            val curlProxyArg = when {
                activeHttpPort != null -> "http://127.0.0.1:$activeHttpPort"
                activeSocksPort != null -> "socks5h://127.0.0.1:$activeSocksPort"
                else -> null
            }
            val curlAttempts = listOf(
                "$curlLabelPrefix (curl)" to listOf("--doh-url", "https://1.1.1.1/dns-query"),
                "$curlLabelPrefix (curl system DNS)" to emptyList(),
            )
            for ((label, extraArgs) in curlAttempts) {
                val curlBodyRes = fetchViaWindowsCurl(
                    cleanUrl = cleanUrl,
                    proxyArg = curlProxyArg,
                    extraArgs = extraArgs,
                )
                if (curlBodyRes.isSuccess) {
                    val body = curlBodyRes.getOrThrow()
                    val parsed = parseOrExplainHtml(body, groupId)
                    if (parsed.isNotEmpty()) {
                        logs.append("Sub", LogLevel.INFO, "Fetched ${parsed.size} server(s) via $label")
                        return@runCatching SubscriptionFetchOutcome(parsed, label)
                    }
                } else {
                    lastErr = curlBodyRes.exceptionOrNull() ?: lastErr
                }
            }

            throw lastErr ?: IllegalStateException("Subscription returned 0 valid servers.")
        }
    }

    private fun validateSubscriptionUrl(rawUrl: String): String {
        val s = rawUrl.trim()
        val uri = runCatching { URI(s) }.getOrNull() ?: error("Invalid subscription URL")
        val scheme = uri.scheme?.lowercase().orEmpty()
        require(scheme == "http" || scheme == "https") { "Subscription URL must start with http:// or https://" }
        require(!uri.host.isNullOrBlank()) { "Subscription URL must include a host" }
        return s
    }

    private fun parseOrExplainHtml(body: String, groupId: String): List<ProxyProfile> {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) error("Subscription returned an empty response")
        val parsed = ShareLinkParser.parseBatch(trimmed, groupId = groupId)
        if (parsed.isEmpty() && (trimmed.startsWith("<!DOCTYPE", ignoreCase = true) || trimmed.startsWith("<html", ignoreCase = true))) {
            error("Server returned an HTML page instead of configs (connect AETHER/MHR first and retry)")
        }
        if (parsed.isEmpty()) {
            error("No valid VLESS / VMess / Trojan / Hy2 / SS / YAML / JSON configs found in response")
        }
        return parsed
    }

    private fun fetchViaWindowsCurl(
        cleanUrl: String,
        proxyArg: String?,
        extraArgs: List<String>,
    ): Result<String> = runCatching {
        val curlPath = if (WindowsPrivilegeHelper.isWindows()) {
            val sysRoot = System.getenv("SystemRoot") ?: "C:\\Windows"
            val curlExe = File(sysRoot, "System32\\curl.exe")
            require(curlExe.exists()) { "Windows curl.exe not found" }
            curlExe.absolutePath
        } else {
            listOf("/usr/bin/curl", "/bin/curl").firstOrNull { File(it).exists() } ?: "curl"
        }

        val args = buildList {
            add(curlPath)
            add("-sSL")
            add("--fail")
            add("--max-time")
            add("18")
            add("-A")
            add("v2rayNG/1.9.34")
            add("-H")
            add("Accept: */*")
            if (!proxyArg.isNullOrBlank()) {
                add("--proxy")
                add(proxyArg)
            }
            addAll(extraArgs)
            add("--")
            add(cleanUrl)
        }
        val proc = ProcessBuilder(args).redirectErrorStream(true).start()
        val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
        val watchdog = Thread {
            try {
                Thread.sleep(23_000L)
                if (proc.isAlive) {
                    timedOut.set(true)
                    runCatching { proc.destroyForcibly() }
                }
            } catch (_: InterruptedException) {
            }
        }.apply { isDaemon = true; start() }
        val maxBytes = 16 * 1024 * 1024
        val output = try {
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            proc.inputStream.use { inp ->
                while (true) {
                    val n = inp.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) {
                        runCatching { proc.destroyForcibly() }
                        error("Subscription response exceeds 16 MiB limit")
                    }
                    out.write(buf, 0, n)
                }
            }
            out.toString(Charsets.UTF_8.name())
        } finally {
            watchdog.interrupt()
        }
        val finished = proc.waitFor(2, TimeUnit.SECONDS)
        if (timedOut.get() || !finished) {
            proc.destroyForcibly()
            error("curl timed out")
        }
        if (proc.exitValue() != 0) {
            error(output.trim().ifBlank { "curl exited with code ${proc.exitValue()}" })
        }
        output
    }
}
