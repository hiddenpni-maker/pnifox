package ir.pnifox.core.network

import ir.pnifox.core.model.AppUpdateInfo
import ir.pnifox.core.model.UpdateCheckState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

object VersionComparator {

    fun parseNumericSegments(version: String): List<Int> {
        val cleaned = version.trim()
            .removePrefix("v")
            .removePrefix("V")
            .substringBefore('-')
            .substringBefore('+')
        return cleaned.split('.').map { it.toIntOrNull() ?: 0 }
    }

    fun parseNumericParts(version: String): Triple<Int, Int, Int> {
        val parts = parseNumericSegments(version)
        val major = parts.getOrNull(0) ?: 0
        val minor = parts.getOrNull(1) ?: 0
        val patch = parts.getOrNull(2) ?: 0
        return Triple(major, minor, patch)
    }

    fun isRemoteNewer(currentVersion: String, remoteTag: String): Boolean {
        val cur = parseNumericSegments(currentVersion)
        val rem = parseNumericSegments(remoteTag)
        val maxLen = maxOf(cur.size, rem.size, 3)
        for (i in 0 until maxLen) {
            val c = cur.getOrElse(i) { 0 }
            val r = rem.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        val curPre = currentVersion.substringAfter('-', "").trim()
        val remPre = remoteTag.substringAfter('-', "").trim()
        if (curPre.equals("debug", ignoreCase = true)) return false
        // Stable release (no pre-release suffix) supersedes same numeric pre-release (e.g. 2.0.0 > 2.0.0-phase1)
        return curPre.isNotBlank() && remPre.isBlank()
    }

    /**
     * Returns true when a cached installer artifact (`pnifox-2.9.0.apk`, `pnifox-update-2.9.0.deb.part`, etc.)
     * belongs to [currentVersion] or an older version and can be safely deleted without losing a newer pending download.
     */
    fun isStaleCachedInstaller(fileName: String, currentVersion: String): Boolean {
        val base = fileName.trim().removeSuffix(".part")
        val versionRegex = Regex("""(\d+\.\d+\.\d+(?:-[A-Za-z0-9.]+)?)""")
        val matched = versionRegex.find(base)?.groupValues?.getOrNull(1) ?: return false
        return !isRemoteNewer(currentVersion, matched)
    }
}

class AppUpdateChecker {

    private val client: OkHttpClient
        get() = sharedClient

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkLatestRelease(
        currentVersionName: String,
        ownerRepo: String = DEFAULT_REPO,
        supportedAbis: List<String> = emptyList(),
        socksPort: Int? = null,
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("https://api.github.com/repos/$ownerRepo/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "pnifox-android/$currentVersionName")
            .build()

        val transientSocksClient = if (socksPort != null && socksPort > 0) {
            buildDownloadClient(socksPort, readTimeoutSec = 15L)
        } else {
            null
        }
        val clientsToTry = listOfNotNull(transientSocksClient, client)
        var lastErr: Throwable? = null
        try {
            for (httpClient in clientsToTry) {
                val attempt = runCatching {
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            if (resp.code == 404) {
                                return@withContext UpdateCheckState.UpToDate(currentVersionName)
                            }
                            if (resp.code == 403 || resp.code == 429 || resp.code >= 500) {
                                error("HTTP ${resp.code}: ${resp.message}")
                            }
                            return@withContext UpdateCheckState.Error("HTTP ${resp.code}: ${resp.message}")
                        }
                        val body = resp.peekBody(2L * 1024L * 1024L).string()
                        parseReleaseJson(
                            body = body,
                            currentVersionName = currentVersionName,
                            ownerRepo = ownerRepo,
                            supportedAbis = supportedAbis,
                        )
                    }
                }
                if (attempt.isSuccess) return@withContext attempt.getOrThrow()
                val err = attempt.exceptionOrNull()
                if (err is CancellationException) throw err
                lastErr = err
            }
        } finally {
            transientSocksClient?.let {
                runCatching { it.dispatcher.executorService.shutdown() }
                runCatching { it.connectionPool.evictAll() }
            }
        }
        UpdateCheckState.Error(lastErr?.message ?: lastErr?.javaClass?.simpleName ?: "Network error")
    }

    fun parseReleaseJson(
        body: String,
        currentVersionName: String,
        ownerRepo: String = DEFAULT_REPO,
        supportedAbis: List<String> = emptyList(),
    ): UpdateCheckState {
        val obj = json.parseToJsonElement(body) as? JsonObject
            ?: return UpdateCheckState.Error("Invalid GitHub release JSON")

        val tagName = obj["tag_name"]?.jsonPrimitive?.content.orEmpty()
        if (tagName.isBlank() || !VersionComparator.isRemoteNewer(currentVersionName, tagName)) {
            return UpdateCheckState.UpToDate(currentVersionName)
        }

        val assets = obj["assets"] as? JsonArray
        val apkAssets = mutableListOf<Triple<String, String, Long>>()
        var apkSumsUrl: String? = null
        var winSumsUrl: String? = null
        var winExeUrl: String? = null
        var winExeName = ""
        var winExeSize = 0L
        var winZipUrl: String? = null
        var winZipName = ""
        var winZipSize = 0L
        var linuxSumsUrl: String? = null
        var linuxDebUrl: String? = null
        var linuxDebName = ""
        var linuxDebSize = 0L
        var linuxTarUrl: String? = null
        var linuxTarName = ""
        var linuxTarSize = 0L

        assets?.forEach { el ->
            val asset = el as? JsonObject ?: return@forEach
            val name = asset["name"]?.jsonPrimitive?.content.orEmpty()
            val dlUrl = asset["browser_download_url"]?.jsonPrimitive?.content
            val sz = asset["size"]?.jsonPrimitive?.longOrNull ?: 0L
            when {
                name.endsWith(".apk", ignoreCase = true) && !dlUrl.isNullOrBlank() -> {
                    apkAssets += Triple(name, dlUrl, sz)
                }
                name.equals("SHA256SUMS.txt", ignoreCase = true) && !dlUrl.isNullOrBlank() -> {
                    apkSumsUrl = dlUrl
                }
                name.equals("SHA256SUMS-windows.txt", ignoreCase = true) && !dlUrl.isNullOrBlank() -> {
                    winSumsUrl = dlUrl
                }
                winExeUrl == null && name.endsWith(".exe", ignoreCase = true) -> {
                    winExeUrl = dlUrl
                    winExeName = name
                    winExeSize = sz
                }
                winZipUrl == null && name.endsWith(".zip", ignoreCase = true) && name.contains("windows", ignoreCase = true) -> {
                    winZipUrl = dlUrl
                    winZipName = name
                    winZipSize = sz
                }
                name.equals("SHA256SUMS-linux.txt", ignoreCase = true) && !dlUrl.isNullOrBlank() -> {
                    linuxSumsUrl = dlUrl
                }
                linuxDebUrl == null && name.endsWith(".deb", ignoreCase = true) -> {
                    linuxDebUrl = dlUrl
                    linuxDebName = name
                    linuxDebSize = sz
                }
                linuxTarUrl == null && (name.endsWith(".tar.gz", ignoreCase = true) || name.endsWith(".tgz", ignoreCase = true)) && name.contains("linux", ignoreCase = true) -> {
                    linuxTarUrl = dlUrl
                    linuxTarName = name
                    linuxTarSize = sz
                }
            }
        }

        val chosenApk = selectBestApkAsset(apkAssets, supportedAbis)
        val info = AppUpdateInfo(
            latestTag = tagName,
            versionName = tagName.removePrefix("v").removePrefix("V"),
            releaseName = obj["name"]?.jsonPrimitive?.content.orEmpty().ifBlank { tagName },
            changelog = sanitizeReleaseNotes(obj["body"]?.jsonPrimitive?.content.orEmpty()),
            releaseUrl = obj["html_url"]?.jsonPrimitive?.content
                .orEmpty()
                .ifBlank { "https://github.com/$ownerRepo/releases/latest" },
            apkDownloadUrl = chosenApk?.second,
            apkSizeBytes = chosenApk?.third ?: 0L,
            windowsExeDownloadUrl = winExeUrl,
            windowsExeSizeBytes = winExeSize,
            windowsZipDownloadUrl = winZipUrl,
            windowsZipSizeBytes = winZipSize,
            publishedAt = obj["published_at"]?.jsonPrimitive?.content.orEmpty().take(10),
            apkAssetName = chosenApk?.first.orEmpty(),
            apkSha256SumsUrl = apkSumsUrl,
            windowsExeAssetName = winExeName,
            windowsZipAssetName = winZipName,
            windowsSha256SumsUrl = winSumsUrl,
            linuxDebDownloadUrl = linuxDebUrl,
            linuxDebSizeBytes = linuxDebSize,
            linuxDebAssetName = linuxDebName,
            linuxTarDownloadUrl = linuxTarUrl,
            linuxTarSizeBytes = linuxTarSize,
            linuxTarAssetName = linuxTarName,
            linuxSha256SumsUrl = linuxSumsUrl,
        )
        return UpdateCheckState.UpdateAvailable(info = info, currentVersion = currentVersionName)
    }

    suspend fun fetchExpectedSha256(
        sumsUrl: String?,
        assetName: String,
        socksPort: Int? = null,
    ): String? = withContext(Dispatchers.IO) {
        if (sumsUrl.isNullOrBlank() || assetName.isBlank()) return@withContext null
        runCatching {
            val dlClient = buildDownloadClient(socksPort, readTimeoutSec = 15L)
            try {
                val req = Request.Builder()
                    .url(sumsUrl)
                    .header("User-Agent", "pnifox-updater/2.7")
                    .build()
                dlClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    parseSha256ForAsset(resp.peekBody(512L * 1024L).string(), assetName)
                }
            } finally {
                runCatching { dlClient.dispatcher.executorService.shutdown() }
                runCatching { dlClient.connectionPool.evictAll() }
            }
        }.onFailure { if (it is CancellationException) throw it }.getOrNull()
    }

    suspend fun downloadAsset(
        url: String,
        destFile: java.io.File,
        socksPort: Int? = null,
        expectedSha256: String? = null,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<java.io.File> = withContext(Dispatchers.IO) {
        runCatching {
            destFile.parentFile?.mkdirs()
            val tmpFile = java.io.File(destFile.parentFile, "${destFile.name}.part")
            val metaFile = java.io.File(destFile.parentFile, "${destFile.name}.part.url")

            // 1. Fast-path: if final file already exists and matches expected SHA-256, reuse it immediately!
            if (destFile.exists() && destFile.isFile && destFile.length() > 0L) {
                if (expectedSha256.isNullOrBlank()) {
                    error("SHA-256 checksum unavailable — refusing to reuse unverified file ${destFile.name}")
                }
                val existingHash = runCatching { sha256Hex(destFile) }.getOrNull()
                if (existingHash.equals(expectedSha256.trim(), ignoreCase = true)) {
                    val sz = destFile.length()
                    onProgress(sz, sz)
                    runCatching { tmpFile.delete() }
                    runCatching { metaFile.delete() }
                    return@runCatching destFile
                } else {
                    runCatching { destFile.delete() }
                }
            }
            if (expectedSha256.isNullOrBlank()) {
                error("SHA-256 checksum unavailable — refusing unverified download for ${destFile.name}")
            }

            // 2. Check existing partial download (.part) and verify it belongs to the same URL
            var existingBytes = if (tmpFile.exists() && tmpFile.isFile) tmpFile.length() else 0L
            if (existingBytes > 0L) {
                val prevUrl = if (metaFile.exists()) {
                    runCatching { metaFile.readText(Charsets.UTF_8).trim() }.getOrNull()
                } else {
                    null
                }
                if (prevUrl != null && prevUrl != url.trim()) {
                    runCatching { tmpFile.delete() }
                    existingBytes = 0L
                }
            }
            runCatching { metaFile.writeText(url.trim(), Charsets.UTF_8) }

            val dlClient = buildDownloadClient(socksPort, readTimeoutSec = 60L)
            try {
            var attempt = 0
            while (true) {
                attempt++
                if (existingBytes > 0L) {
                    onProgress(existingBytes, -1L)
                }
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "pnifox-updater/2.9")
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }
                dlClient.newCall(reqBuilder.build()).execute().use { resp ->
                    if (resp.code == 416 && existingBytes > 0L) {
                        // Range Not Satisfiable: partial file may already be complete or remote size changed
                        if (!expectedSha256.isNullOrBlank()) {
                            val actual = runCatching { sha256Hex(tmpFile) }.getOrNull()
                            if (actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                                if (destFile.exists()) destFile.delete()
                                if (!tmpFile.renameTo(destFile)) {
                                    tmpFile.copyTo(destFile, overwrite = true)
                                    tmpFile.delete()
                                }
                                runCatching { metaFile.delete() }
                                onProgress(destFile.length(), destFile.length())
                                return@runCatching destFile
                            }
                        }
                        if (attempt < 2) {
                            runCatching { tmpFile.delete() }
                            existingBytes = 0L
                            return@use
                        }
                        error("HTTP 416: Range Not Satisfiable")
                    }
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.message}")
                    val body = resp.body ?: error("Empty download response")
                    val contentRangeHeader = resp.header("Content-Range")
                    val contentRangeStart = contentRangeHeader
                        ?.substringAfter("bytes ", "")
                        ?.substringBefore('-', "")
                        ?.trim()
                        ?.toLongOrNull()
                    val isPartial = resp.code == 206 && existingBytes > 0L && contentRangeStart == existingBytes
                    if (resp.code == 206 && existingBytes > 0L && contentRangeStart != existingBytes) {
                        if (attempt < 2) {
                            runCatching { tmpFile.delete() }
                            existingBytes = 0L
                            return@use
                        }
                        error("Invalid HTTP 206 Content-Range start ($contentRangeHeader != $existingBytes)")
                    }
                    val contentRangeTotal = contentRangeHeader
                        ?.substringAfter('/', "")
                        ?.trim()
                        ?.toLongOrNull()
                    val bodyLen = body.contentLength()
                    val total = when {
                        contentRangeTotal != null && contentRangeTotal > 0L -> contentRangeTotal
                        isPartial && bodyLen > 0L -> existingBytes + bodyLen
                        bodyLen > 0L -> bodyLen
                        else -> -1L
                    }
                    var downloaded = if (isPartial) existingBytes else 0L
                    var lastEmit = 0L
                    if (downloaded > 0L && total > 0L) {
                        onProgress(downloaded, total)
                    }
                    body.byteStream().use { input ->
                        java.io.FileOutputStream(tmpFile, isPartial).use { output ->
                            val buf = ByteArray(32 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                downloaded += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit >= 120L || (total > 0L && downloaded >= total)) {
                                    lastEmit = now
                                    onProgress(downloaded, total)
                                }
                            }
                        }
                    }
                    if (total > 0L && downloaded < total) {
                        error("Incomplete download ($downloaded/$total bytes); partial file kept for resume")
                    }
                    val actual = sha256Hex(tmpFile)
                    if (!actual.equals(expectedSha256.trim(), ignoreCase = true)) {
                        runCatching { tmpFile.delete() }
                        if (isPartial && attempt < 2) {
                            existingBytes = 0L
                            return@use
                        }
                        runCatching { metaFile.delete() }
                        error("SHA-256 verification failed for ${destFile.name}")
                    }
                    if (destFile.exists()) destFile.delete()
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                    runCatching { metaFile.delete() }
                    onProgress(downloaded, if (total > 0L) total else downloaded)
                    return@runCatching destFile
                }
            }
            destFile
            } finally {
                runCatching { dlClient.dispatcher.executorService.shutdown() }
                runCatching { dlClient.connectionPool.evictAll() }
            }
        }.onFailure { if (it is CancellationException) throw it }
    }

    private fun buildDownloadClient(socksPort: Int?, readTimeoutSec: Long): OkHttpClient {
        val builder = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
        if (socksPort != null && socksPort > 0) {
            builder.proxy(java.net.Proxy(java.net.Proxy.Type.SOCKS, java.net.InetSocketAddress("127.0.0.1", socksPort)))
        }
        return builder.build()
    }

    companion object {
        const val DEFAULT_REPO = "hiddenpni-maker/pnifox"

        private val sharedClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(12, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()
        }

        fun selectBestApkAsset(
            apkAssets: List<Triple<String, String, Long>>,
            supportedAbis: List<String>,
        ): Triple<String, String, Long>? {
            if (apkAssets.isEmpty()) return null
            for (abi in supportedAbis) {
                val needle = abi.trim().lowercase()
                if (needle.isEmpty()) continue
                val abiRegex = Regex("(^|[-_.])${Regex.escape(needle)}([-_.]|\\.apk$)")
                apkAssets.firstOrNull { (name, _, _) ->
                    abiRegex.containsMatchIn(name.lowercase())
                }?.let { return it }
            }
            return apkAssets.firstOrNull { (name, _, _) ->
                name.contains("universal", ignoreCase = true)
            } ?: apkAssets.singleOrNull()
        }

        fun parseSha256ForAsset(sumsContent: String, assetName: String): String? {
            if (sumsContent.isBlank() || assetName.isBlank()) return null
            val targetBase = assetName.substringAfterLast('/').substringAfterLast('\\')
            sumsContent.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isBlank() || line.startsWith("#")) return@forEach
                val parts = line.split(Regex("\\s+"), limit = 2)
                if (parts.size == 2) {
                    val hash = parts[0].trim()
                    val filePart = parts[1].trim().removePrefix("*").substringAfterLast('/').substringAfterLast('\\')
                    if (filePart.equals(targetBase, ignoreCase = true) && hash.length == 64 && hash.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
                        return hash.lowercase()
                    }
                }
            }
            return null
        }

        fun sha256Hex(file: java.io.File): String {
            val md = java.security.MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    md.update(buf, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }

    private fun sanitizeReleaseNotes(raw: String): String {
        if (raw.isBlank()) return ""
        val noHtml = raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</(p|div|h[1-6]|li|tr)>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
        return noHtml
            .lineSequence()
            .map { it.trim() }
            .filter { line ->
                line.isNotBlank() &&
                    !line.startsWith("---") &&
                    !line.startsWith("|") &&
                    !line.startsWith("<!--")
            }
            .map { line ->
                line.replace(Regex("^#{1,6}\\s*"), "")
                    .replace("**", "")
                    .replace("`", "")
            }
            .joinToString("\n")
            .trim()
    }
}
