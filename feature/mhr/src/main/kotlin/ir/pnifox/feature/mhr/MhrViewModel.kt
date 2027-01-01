package ir.pnifox.feature.mhr

import ir.pnifox.core.vpn.MhrConfigBuilder
import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.MhrDefaultSniPool
import ir.pnifox.core.model.MhrMode
import ir.pnifox.core.model.MhrSettings
import ir.pnifox.core.model.MhrSniTestResult
import ir.pnifox.core.model.MhrStatsSnapshot
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.network.MhrShareCodec
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.MhrCaInstaller
import ir.pnifox.core.vpn.MhrCaStatus
import ir.pnifox.core.vpn.MhrEngineManager
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

private data class MhrRuntimeFlags(
    val isTestingPing: Boolean = false,
    val isDetectingIp: Boolean = false,
    val isTestingSnis: Boolean = false,
    val testingSniHost: String? = null,
    val sniResults: Map<String, MhrSniTestResult> = emptyMap(),
    val caStatus: MhrCaStatus = MhrCaStatus(),
    val statusMessage: String? = null,
)

private data class MhrTrafficTuple(
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val stats: MhrStatsSnapshot? = null,
)

data class MhrUiState(
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val appSettings: AppSettings = AppSettings(),
    val settings: MhrSettings = MhrSettings(),
    val localSocksPort: Int = 10820,
    val mhrVersion: String = "1.9.38",
    val isTestingPing: Boolean = false,
    val isDetectingIp: Boolean = false,
    val isTestingSnis: Boolean = false,
    val testingSniHost: String? = null,
    val sniResults: Map<String, MhrSniTestResult> = emptyMap(),
    val caStatus: MhrCaStatus = MhrCaStatus(),
    val statusMessage: String? = null,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val mhrStats: MhrStatsSnapshot? = null,
    val logs: List<LogEntry> = emptyList(),
)

@HiltViewModel
class MhrViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepo: PreferencesRepository,
    private val vpnController: VpnController,
    private val mhrEngineManager: MhrEngineManager,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {

    private val runtimeFlags = MutableStateFlow(MhrRuntimeFlags())
    private val coreVersion = mhrEngineManager.coreVersion()

    init {
        refreshCaStatus()
    }

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
        mhrEngineManager.statsFlow,
    ) { rx, tx, sRx, sTx, stats ->
        MhrTrafficTuple(rx, tx, sRx, sTx, stats)
    }

    val uiState: StateFlow<MhrUiState> = combine(
        vpnController.tunnelState,
        preferencesRepo.appSettingsFlow,
        preferencesRepo.mhrSettingsFlow,
        preferencesRepo.aetherSettingsFlow,
        runtimeFlags,
        trafficFlow,
        logRingBuffer.logsFlow,
    ) { values ->
        val tunnel = values[0] as TunnelState
        val app = values[1] as AppSettings
        val mhr = values[2] as MhrSettings
        val aether = values[3] as AetherSettings
        val flags = values[4] as MhrRuntimeFlags
        val traffic = values[5] as MhrTrafficTuple
        @Suppress("UNCHECKED_CAST")
        val logList = values[6] as List<LogEntry>

        MhrUiState(
            tunnelState = tunnel,
            appSettings = app,
            settings = mhr,
            localSocksPort = aether.localSocksPort.coerceIn(1024, 65535),
            mhrVersion = coreVersion,
            isTestingPing = flags.isTestingPing,
            isDetectingIp = flags.isDetectingIp,
            isTestingSnis = flags.isTestingSnis,
            testingSniHost = flags.testingSniHost,
            sniResults = flags.sniResults,
            caStatus = flags.caStatus,
            statusMessage = flags.statusMessage,
            rxSpeedBps = traffic.rxSpeedBps,
            txSpeedBps = traffic.txSpeedBps,
            sessionRxBytes = traffic.sessionRxBytes,
            sessionTxBytes = traffic.sessionTxBytes,
            mhrStats = traffic.stats,
            logs = logList,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MhrUiState(mhrVersion = coreVersion),
    )

    fun prepareVpnIntent(): Intent? = vpnController.prepareVpnPermissionIntent()

    fun toggleMhrConnection() {
        viewModelScope.launch {
            vpnController.connectOrToggle(ActiveSectionEngine.MHR)
        }
    }

    fun startMhrAfterPermission() {
        viewModelScope.launch {
            vpnController.startConnection(ActiveSectionEngine.MHR)
        }
    }

    fun reconnectMhr() {
        viewModelScope.launch {
            val st = vpnController.tunnelState.value
            if (st is TunnelState.Connected || st is TunnelState.Connecting) {
                vpnController.disconnect()
                delay(400L)
            }
            vpnController.startConnection(ActiveSectionEngine.MHR)
        }
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) = viewModelScope.launch {
        preferencesRepo.updateAppSettings(transform)
    }

    fun updateMhr(transform: (MhrSettings) -> MhrSettings) = viewModelScope.launch {
        preferencesRepo.updateMhrSettings(transform)
    }

    fun setMode(mode: MhrMode) = updateMhr { it.copy(mode = mode) }

    fun addScriptIds(rawInput: String): Boolean {
        val tokens = rawInput
            .split('\n', '\r', ' ', '\t', ',', ';')
            .map { MhrDefaultSniPool.extractDeploymentId(it) }
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) {
            runtimeFlags.update {
                it.copy(statusMessage = "Paste a valid Apps Script Web App URL or Deployment ID.")
            }
            return false
        }
        viewModelScope.launch {
            var addedCount = 0
            preferencesRepo.updateMhrSettings { cur ->
                val merged = (cur.scriptIds + tokens).distinct()
                addedCount = merged.size - cur.scriptIds.size
                cur.copy(scriptIds = merged)
            }
            runtimeFlags.update {
                it.copy(statusMessage = "Added $addedCount Deployment ID(s).")
            }
        }
        return true
    }

    fun removeScriptId(id: String) = updateMhr { cur ->
        cur.copy(scriptIds = cur.scriptIds.filterNot { it == id })
    }

    fun setAuthKey(v: String) = updateMhr { it.copy(authKey = v) }
    fun setTunnelAppKey(v: String) = updateMhr { it.copy(tunnelAppKey = v) }
    fun setTunnelDirectWorker(v: String) = updateMhr { it.copy(tunnelDirectWorker = v) }
    fun setGoogleIp(v: String) = updateMhr { it.copy(googleIp = v) }
    fun setFrontDomain(v: String) = updateMhr { it.copy(frontDomain = v) }

    fun autoDetectGoogleIp() {
        if (runtimeFlags.value.isDetectingIp) return
        val domain = uiState.value.settings.frontDomain.trim().ifBlank { "www.google.com" }
        viewModelScope.launch {
            runtimeFlags.update { it.copy(isDetectingIp = true, statusMessage = "Resolving $domain edge IP...") }
            try {
                val resolved = mhrEngineManager.autoDetectGoogleIp(domain)
                if (resolved != null) {
                    preferencesRepo.updateMhrSettings { it.copy(googleIp = resolved) }
                    runtimeFlags.update { it.copy(statusMessage = "Detected google_ip = $resolved") }
                } else {
                    runtimeFlags.update { it.copy(statusMessage = "Failed to auto-detect IPv4 for $domain") }
                }
            } finally {
                runtimeFlags.update { it.copy(isDetectingIp = false) }
            }
        }
    }

    fun addSniHost(host: String) {
        val clean = host.trim()
        if (clean.isBlank()) return
        updateMhr { cur ->
            cur.copy(sniHosts = (cur.sniHosts + clean).distinct())
        }
    }

    fun removeSniHost(host: String) = updateMhr { cur ->
        cur.copy(sniHosts = cur.sniHosts.filterNot { it == host })
    }

    fun resetSniPool() = updateMhr { it.copy(sniHosts = MhrDefaultSniPool.defaults) }

    fun testSingleSni(host: String) {
        if (runtimeFlags.value.testingSniHost != null) return
        val ip = uiState.value.settings.googleIp.trim().ifBlank { "216.239.38.120" }
        viewModelScope.launch {
            runtimeFlags.update { it.copy(testingSniHost = host) }
            try {
                val res = mhrEngineManager.testSni(ip, host)
                runtimeFlags.update {
                    it.copy(
                        sniResults = it.sniResults + (host to res),
                        statusMessage = if (res.ok) "$host -> ${res.latencyMs}ms OK" else "$host failed: ${res.error}",
                    )
                }
            } finally {
                runtimeFlags.update { it.copy(testingSniHost = null) }
            }
        }
    }

    fun testAllSnis() {
        if (runtimeFlags.value.isTestingSnis || runtimeFlags.value.testingSniHost != null) return
        val ip = uiState.value.settings.googleIp.trim().ifBlank { "216.239.38.120" }
        val pool = uiState.value.settings.sniHosts
        if (pool.isEmpty()) return
        viewModelScope.launch {
            runtimeFlags.update { it.copy(isTestingSnis = true, statusMessage = "Testing ${pool.size} SNIs via $ip...") }
            try {
                var okCount = 0
                for (sni in pool) {
                    runtimeFlags.update { it.copy(testingSniHost = sni) }
                    val res = mhrEngineManager.testSni(ip, sni)
                    if (res.ok) okCount++
                    runtimeFlags.update {
                        it.copy(sniResults = it.sniResults + (sni to res))
                    }
                }
                runtimeFlags.update {
                    it.copy(statusMessage = "SNI Probe finished: $okCount/${pool.size} reachable on $ip")
                }
            } finally {
                runtimeFlags.update { it.copy(isTestingSnis = false, testingSniHost = null) }
            }
        }
    }

    fun refreshCaStatus() {
        viewModelScope.launch {
            val status = withContext(Dispatchers.IO) { MhrCaInstaller.exportAndInspect(context) }
            runtimeFlags.update { it.copy(caStatus = status) }
        }
    }

    fun exportCaAndGetSettingsIntent(onReady: (Intent, MhrCaStatus) -> Unit) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { MhrCaInstaller.exportAndSaveToDownloads(context) }
            res.onSuccess { status ->
                runtimeFlags.update {
                    it.copy(
                        caStatus = status,
                        statusMessage = "Saved CA certificate to ${status.savedLocationLabel}",
                    )
                }
                logRingBuffer.append("MHR-CA", LogLevel.INFO, "Exported MITM CA PEM -> ${status.savedLocationLabel} (SHA-256 ${status.fingerprintHex})")
                onReady(MhrCaInstaller.buildOpenSettingsForCaIntent(), status)
            }.onFailure { err ->
                runtimeFlags.update {
                    it.copy(statusMessage = "CA export failed: ${err.message}")
                }
            }
        }
    }

    fun importShareUri(raw: String) {
        val decoded = MhrShareCodec.decode(raw, uiState.value.settings)
        decoded.onSuccess { imported ->
            viewModelScope.launch {
                preferencesRepo.updateMhrSettings { imported }
                runtimeFlags.update {
                    it.copy(statusMessage = "Imported mhrv-rs:// config (${imported.scriptIds.size} IDs, mode=${imported.mode.labelEn})")
                }
            }
        }.onFailure { err ->
            runtimeFlags.update {
                it.copy(statusMessage = err.message ?: "Invalid mhrv-rs:// config")
            }
        }
    }

    fun exportShareUri(): String = MhrShareCodec.encode(uiState.value.settings)

    fun generateNewAuthKey(): String {
        val key = ir.pnifox.core.vpn.MhrConfigBuilder.generateRandomAuthKey()
        updateMhr { it.copy(authKey = key) }
        return key
    }

    private val keyGenLock = Any()
    @Volatile
    private var cachedTunnelAppKey: String? = null

    private fun ensureTunnelAppKeySync(): String = synchronized(keyGenLock) {
        val current = uiState.value.settings.tunnelAppKey.trim()
        if (current.isNotBlank()) {
            cachedTunnelAppKey = current
            return current
        }
        val cached = cachedTunnelAppKey?.trim()
        if (!cached.isNullOrBlank()) {
            return cached
        }
        val fresh = ir.pnifox.core.vpn.MhrConfigBuilder.generateRandomAuthKey()
        cachedTunnelAppKey = fresh
        updateMhr { it.copy(tunnelAppKey = fresh) }
        fresh
    }

    fun generateAndPrepareCodeGs(fullTunnel: Boolean): Pair<String, String> {
        val existing = uiState.value.settings.authKey.trim()
        val key = if (existing.isNotBlank() && existing != "CHANGE_ME_TO_A_STRONG_SECRET") {
            existing
        } else {
            generateNewAuthKey()
        }
        val raw = readCodeGs(fullTunnel)
        val injected = ir.pnifox.core.vpn.MhrConfigBuilder.injectAuthKeyIntoScript(raw, key)
        return key to injected
    }

    fun generateAndPrepareCodeGsAsync(fullTunnel: Boolean, onReady: (String, String) -> Unit) {
        viewModelScope.launch {
            val pair = withContext(Dispatchers.IO) { generateAndPrepareCodeGs(fullTunnel) }
            onReady(pair.first, pair.second)
        }
    }

    fun readCodeGs(fullTunnel: Boolean): String = mhrEngineManager.readBundledScript(fullTunnel)

    fun generateAndPrepareTunnelCodeGsAsync(onReady: (appKey: String, gateKey: String, code: String) -> Unit) {
        viewModelScope.launch {
            val cur = uiState.value.settings
            val appKey = ensureTunnelAppKeySync()
            val gateKey = ir.pnifox.core.vpn.MhrConfigBuilder.deriveTunnelGateKey(appKey)
            val code = withContext(Dispatchers.IO) {
                val raw = mhrEngineManager.readBundledMhrAsset("MhrTunnelCode.gs")
                ir.pnifox.core.vpn.MhrConfigBuilder.injectTunnelCodeGs(raw, gateKey, cur.tunnelDirectWorker)
            }
            onReady(appKey, gateKey, code)
        }
    }

    fun readTunnelAssetAsync(fileName: String, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) { mhrEngineManager.readBundledMhrAsset(fileName) }
            onReady(text)
        }
    }

    fun exportReadyMhrWorkerZipAsync(
        context: android.content.Context,
        onResult: (Result<String>) -> Unit,
    ) {
        viewModelScope.launch {
            val appKey = ensureTunnelAppKeySync()
            val res = withContext(Dispatchers.IO) {
                runCatching {
                    val rawToml = mhrEngineManager.readBundledMhrAsset("MhrTunnelWrangler.toml")
                    val readyToml = ir.pnifox.core.vpn.MhrConfigBuilder.injectTunnelWranglerToml(rawToml, appKey)
                    val workerJs = mhrEngineManager.readBundledMhrAsset("MhrTunnelWorker.js")
                    val deployBat = ir.pnifox.core.vpn.MhrConfigBuilder.buildWorkerDeployBat()
                    val deploySh = ir.pnifox.core.vpn.MhrConfigBuilder.buildWorkerDeploySh()

                    val baos = java.io.ByteArrayOutputStream()
                    java.util.zip.ZipOutputStream(baos).use { zos ->
                        fun addEntry(name: String, content: String) {
                            zos.putNextEntry(java.util.zip.ZipEntry(name))
                            zos.write(content.toByteArray(Charsets.UTF_8))
                            zos.closeEntry()
                        }
                        addEntry("pnifox-mhr-worker/wrangler.toml", readyToml)
                        addEntry("pnifox-mhr-worker/src/index.js", workerJs)
                        addEntry("pnifox-mhr-worker/DEPLOY.bat", deployBat)
                        addEntry("pnifox-mhr-worker/deploy.sh", deploySh)
                    }
                    val zipBytes = baos.toByteArray()
                    val fileName = "pnifox-mhr-worker.zip"
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                        val resolver = context.contentResolver
                        runCatching {
                            resolver.delete(
                                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                                "${android.provider.MediaStore.Downloads.DISPLAY_NAME} = ? AND ${android.provider.MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                                arrayOf(fileName, "${android.os.Environment.DIRECTORY_DOWNLOADS}%"),
                            )
                        }
                        val values = android.content.ContentValues().apply {
                            put(android.provider.MediaStore.Downloads.DISPLAY_NAME, fileName)
                            put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/zip")
                            put(android.provider.MediaStore.Downloads.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS)
                        }
                        val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                            ?: error("Could not create Downloads entry")
                        try {
                            resolver.openOutputStream(uri)?.use { it.write(zipBytes) }
                                ?: error("Could not write ZIP to Downloads")
                        } catch (writeErr: Throwable) {
                            runCatching { resolver.delete(uri, null, null) }
                            throw writeErr
                        }
                        "Downloads/$fileName"
                    } else {
                        val dlDir = context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS)
                            ?: context.filesDir
                        dlDir.mkdirs()
                        val outFile = java.io.File(dlDir, fileName)
                        outFile.writeBytes(zipBytes)
                        outFile.absolutePath
                    }
                }
            }
            onResult(res)
        }
    }

    fun testActiveRealPing() {
        if (runtimeFlags.value.isTestingPing) return
        viewModelScope.launch {
            runtimeFlags.update { it.copy(isTestingPing = true) }
            try {
                vpnController.refreshActiveRealDelay()
            } finally {
                runtimeFlags.update { it.copy(isTestingPing = false) }
            }
        }
    }

    fun dismissBanner() {
        runtimeFlags.update { it.copy(statusMessage = null) }
    }

    fun clearLogs() = logRingBuffer.clear()
    fun exportLogs(): String = logRingBuffer.exportPlainText()
}
