package ir.pnifox.core.model

import kotlinx.serialization.Serializable

@Serializable
data class AppUpdateInfo(
    val latestTag: String,
    val versionName: String,
    val releaseName: String,
    val changelog: String,
    val releaseUrl: String,
    val apkDownloadUrl: String? = null,
    val apkSizeBytes: Long = 0L,
    val windowsExeDownloadUrl: String? = null,
    val windowsExeSizeBytes: Long = 0L,
    val windowsZipDownloadUrl: String? = null,
    val windowsZipSizeBytes: Long = 0L,
    val publishedAt: String = "",
    val apkAssetName: String = "",
    val apkSha256SumsUrl: String? = null,
    val windowsExeAssetName: String = "",
    val windowsZipAssetName: String = "",
    val windowsSha256SumsUrl: String? = null,
    val linuxDebDownloadUrl: String? = null,
    val linuxDebSizeBytes: Long = 0L,
    val linuxDebAssetName: String = "",
    val linuxTarDownloadUrl: String? = null,
    val linuxTarSizeBytes: Long = 0L,
    val linuxTarAssetName: String = "",
    val linuxSha256SumsUrl: String? = null,
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class UpdateAvailable(
        val info: AppUpdateInfo,
        val currentVersion: String,
    ) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateDownloadState
    data class ReadyToInstall(val filePath: String) : UpdateDownloadState
    data class Error(val message: String) : UpdateDownloadState
}
