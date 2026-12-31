package ir.pnifox.core.vpn

import android.content.Context
import android.content.Intent
import android.net.Uri
import ir.pnifox.core.model.AppUpdateInfo
import ir.pnifox.core.network.VersionComparator
import java.io.File

/**
 * Browser-delegated Android release updater.
 * Opens the verified GitHub Release / ABI-matched APK download link in the user's browser
 * without requesting `REQUEST_INSTALL_PACKAGES` or invoking `FileProvider` APK installs,
 * preventing Play Protect false-positive dropper warnings on sideloaded builds.
 */
object AndroidInAppUpdater {

    private const val FALLBACK_RELEASES_URL = "https://github.com/hiddenpni-maker/pnifox/releases/latest"

    private fun isAllowedReleaseUrl(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        val uri = runCatching { Uri.parse(raw.trim()) }.getOrNull() ?: return false
        if (!"https".equals(uri.scheme, ignoreCase = true)) return false
        val host = uri.host?.lowercase() ?: return false
        val path = uri.path.orEmpty().lowercase()
        return (host == "github.com" && path.startsWith("/hiddenpni-maker/pnifox/")) ||
            host == "objects.githubusercontent.com" ||
            host == "release-assets.githubusercontent.com"
    }

    fun openUpdateInBrowser(
        context: Context,
        info: AppUpdateInfo,
    ): Boolean {
        val targetUrl = info.apkDownloadUrl?.trim()?.takeIf { isAllowedReleaseUrl(it) }
            ?: info.releaseUrl.trim().takeIf { isAllowedReleaseUrl(it) }
            ?: FALLBACK_RELEASES_URL
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    /**
     * Removes any leftover APK files in `cacheDir/updates` from older versions and orphaned `ping-*.json` temp configs
     * without touching connection caches (`psiphon-cache`, `tor-cache`, WARP keys, or geo routing files).
     */
    fun cleanupStaleCaches(context: Context, currentVersionName: String): Long {
        var reclaimedBytes = 0L
        val cutoffMs = System.currentTimeMillis() - 3_600_000L
        runCatching {
            val updatesDir = File(context.cacheDir, "updates")
            if (updatesDir.exists() && updatesDir.isDirectory) {
                updatesDir.listFiles()?.forEach { f ->
                    if (!f.isFile) return@forEach
                    val now = System.currentTimeMillis()
                    val hasVersion = Regex("\\d+\\.\\d+\\.\\d+").containsMatchIn(f.name)
                    val maxAgeMs = if (hasVersion) 7L * 86_400_000L else 86_400_000L
                    val shouldDelete = VersionComparator.isStaleCachedInstaller(f.name, currentVersionName) ||
                        f.lastModified() < now - maxAgeMs
                    if (shouldDelete) {
                        val len = f.length()
                        if (f.delete()) reclaimedBytes += len
                    }
                }
            }
        }
        runCatching {
            context.cacheDir.listFiles()?.forEach { f ->
                if (f.isFile && f.name.startsWith("ping-") && f.name.endsWith(".json") && f.lastModified() < cutoffMs) {
                    val len = f.length()
                    if (f.delete()) reclaimedBytes += len
                }
            }
        }
        return reclaimedBytes
    }
}
