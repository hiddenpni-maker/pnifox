package ir.pnifox.core.vpn

import android.content.Context
import com.therealaleph.mhrv.Native
import dagger.hilt.android.qualifiers.ApplicationContext
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.MhrDefaultSniPool
import ir.pnifox.core.model.MhrMode
import ir.pnifox.core.model.MhrSettings
import ir.pnifox.core.model.MhrSniTestResult
import ir.pnifox.core.model.MhrStatsSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MhrEngineManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val logs: LogRingBuffer,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitorJob: Job? = null
    private var tunnelPumpJob: Job? = null

    private val lifecycleLock = Any()

    @Volatile
    private var activeHandle: Long = 0L

    @Volatile
    private var activeTunnelProcess: Process? = null

    private val _statsFlow = MutableStateFlow<MhrStatsSnapshot?>(null)
    val statsFlow: StateFlow<MhrStatsSnapshot?> = _statsFlow.asStateFlow()

    val isRunning: Boolean
        get() = activeHandle > 0L || (activeTunnelProcess?.let { runCatching { it.isAlive }.getOrDefault(false) } == true)

    fun mhrDataDir(): File = File(context.filesDir, "mhr").apply { mkdirs() }

    fun coreVersion(): String = if (Native.ensureLoaded()) {
        runCatching { Native.version() }.getOrDefault("1.9.38")
    } else {
        "unavailable"
    }

    fun start(
        appSettings: AppSettings,
        aetherSettings: AetherSettings,
        mhrSettings: MhrSettings,
    ): ConnectionError? {
        synchronized(lifecycleLock) {
        stopSync()

        if (mhrSettings.mode == MhrMode.TUNNEL) {
            return startTunnelEngineLocked(appSettings, aetherSettings, mhrSettings)
        }

        if (!Native.ensureLoaded()) {
            return ConnectionError.MissingBinary(
                binaryName = "libmhrv_rs.so",
                expectedAbiPath = "app/src/main/jniLibs/arm64-v8a/libmhrv_rs.so",
                buildHint = "Run scripts/build-binaries.sh to bundle libmhrv_rs.so.",
            )
        }

        val cleanIds = mhrSettings.scriptIds
            .map { MhrDefaultSniPool.extractDeploymentId(it) }
            .filter { it.isNotBlank() }

        if ((mhrSettings.mode == MhrMode.APPS_SCRIPT || mhrSettings.mode == MhrMode.FULL) && cleanIds.isEmpty()) {
            return ConnectionError.ProcessExited(
                -1,
                "Add at least one Google Apps Script Deployment ID (or switch MHR Mode to 'Direct (SNI Front)' first to open script.google.com).",
            )
        }

        val dir = mhrDataDir()
        Native.setDataDir(dir.absolutePath)

        val configJson = MhrConfigBuilder.buildConfigJson(
            appSettings = appSettings,
            aetherSettings = aetherSettings,
            mhr = mhrSettings,
            overrideSocks5Port = aetherSettings.localSocksPort,
            overrideListenPort = mhrSettings.listenPort,
            overrideListenHost = if (appSettings.allowLan || mhrSettings.shareOnLan) "0.0.0.0" else "127.0.0.1",
        )
        val cfgFile = File(dir, "config.json")
        cfgFile.writeText(configJson)
        runCatching {
            cfgFile.setReadable(false, false)
            cfgFile.setReadable(true, true)
            cfgFile.setWritable(false, false)
            cfgFile.setWritable(true, true)
        }

        logs.append(
            "MHR",
            LogLevel.INFO,
            "Starting mhrv-rs v${coreVersion()} mode=${mhrSettings.mode.wireValue} ip=${mhrSettings.googleIp} socks5=127.0.0.1:${aetherSettings.localSocksPort}",
        )

        val handle = Native.startProxy(configJson)
        drainIntoLogs()
        if (handle <= 0L) {
            return ConnectionError.ProcessExited(
                -1,
                "MHR native proxy failed to start (check google_ip, deployment IDs, and logs).",
            )
        }
        activeHandle = handle

        monitorJob = scope.launch {
            while (isActive && activeHandle == handle) {
                drainIntoLogs()
                if (_statsFlow.subscriptionCount.value > 0) {
                    val rawStats = runCatching { Native.statsJson(handle) }.getOrDefault("")
                    if (rawStats.isNotBlank()) {
                        _statsFlow.value = MhrConfigBuilder.parseStatsJson(rawStats)
                    }
                }
                delay(2500L)
            }
        }
        return null
        }
    }

    private fun startTunnelEngineLocked(
        appSettings: AppSettings,
        aetherSettings: AetherSettings,
        mhrSettings: MhrSettings,
    ): ConnectionError? {
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)
        val tunnelBin = File(nativeDir, "libmhrtunnel.so")
        if (!tunnelBin.exists() || !tunnelBin.isFile || tunnelBin.length() <= 1024L) {
            return ConnectionError.MissingBinary(
                binaryName = "libmhrtunnel.so",
                expectedAbiPath = "app/src/main/jniLibs/arm64-v8a/libmhrtunnel.so",
                buildHint = "Run scripts/build-cores.sh to bundle libmhrtunnel.so.",
            )
        }
        val cleanIds = mhrSettings.scriptIds
            .map { MhrDefaultSniPool.extractDeploymentId(it) }
            .filter { it.isNotBlank() }
        val directWorker = mhrSettings.tunnelDirectWorker.trim()
        if (mhrSettings.tunnelAppKey.trim().isBlank()) {
            return ConnectionError.ProcessExited(
                -1,
                "Enter your MHR-Tunnel APP_KEY (Worker secret) before connecting.",
            )
        }
        if (cleanIds.isEmpty() && directWorker.isBlank()) {
            return ConnectionError.ProcessExited(
                -1,
                "Add at least one Google Apps Script Deployment ID (or set Direct Worker URL) for MHR Tunnel mode.",
            )
        }
        val listenHost = if (appSettings.allowLan || mhrSettings.shareOnLan) "0.0.0.0" else "127.0.0.1"
        val listenPort = aetherSettings.localSocksPort
        val args = MhrConfigBuilder.buildTunnelArgs(
            mhr = mhrSettings,
            listenHost = listenHost,
            listenPort = listenPort,
        )
        logs.append(
            "MHR-Tunnel",
            LogLevel.INFO,
            "Starting libmhrtunnel.so socks5=$listenHost:$listenPort ip=${mhrSettings.googleIp} sni=${mhrSettings.frontDomain.ifBlank { "dl.google.com" }} scripts=${cleanIds.size} directWorker=${directWorker.isNotBlank()}",
        )
        val proc = runCatching {
            ProcessBuilder(listOf(tunnelBin.absolutePath) + args)
                .directory(mhrDataDir())
                .redirectErrorStream(true)
                .apply {
                    environment().putIfAbsent("GOGC", "50")
                    environment().putIfAbsent("GOMEMLIMIT", "64MiB")
                }
                .start()
        }.getOrElse { ex ->
            return ConnectionError.ProcessExited(-1, "Failed to start libmhrtunnel.so: ${ex.message}")
        }
        activeTunnelProcess = proc
        tunnelPumpJob = scope.launch {
            runCatching {
                proc.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { raw ->
                        val line = raw.trim()
                        if (line.isBlank()) return@forEach
                        val lvl = when {
                            line.contains("[ERR]", ignoreCase = true) || line.contains("FATAL", ignoreCase = true) -> LogLevel.ERROR
                            line.contains("[WARN]", ignoreCase = true) -> LogLevel.WARN
                            else -> LogLevel.INFO
                        }
                        logs.append("MHR-Tunnel", lvl, line)
                    }
                }
            }
            val code = runCatching { proc.waitFor() }.getOrNull()
            if (activeTunnelProcess === proc && code != null) {
                logs.append("MHR-Tunnel", LogLevel.ERROR, "libmhrtunnel.so exited unexpectedly with code $code")
            }
        }
        return null
    }

    private fun stopSync() {
        val old = monitorJob
        monitorJob = null
        old?.cancel()
        val oldPump = tunnelPumpJob
        tunnelPumpJob = null
        oldPump?.cancel()
        val tp = activeTunnelProcess
        activeTunnelProcess = null
        if (tp != null) {
            runCatching { tp.destroy() }
            val exited = runCatching { tp.waitFor(350L, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrDefault(false)
            if (!exited) {
                runCatching { tp.destroyForcibly() }
                runCatching { tp.waitFor(250L, java.util.concurrent.TimeUnit.MILLISECONDS) }
            }
            runCatching { tp.inputStream.close() }
            runCatching { tp.errorStream.close() }
            runCatching { tp.outputStream.close() }
            logs.append("MHR-Tunnel", LogLevel.INFO, "Stopped MHR-Tunnel engine.")
        }
        val h = activeHandle
        activeHandle = 0L
        if (h > 0L) {
            runCatching { Native.stopProxy(h) }
            drainIntoLogs()
            logs.append("MHR", LogLevel.INFO, "Stopped MasterHttpRelay engine.")
        }
        runCatching { File(mhrDataDir(), "config.json").delete() }
        _statsFlow.value = null
    }

    fun stopBlocking() {
        synchronized(lifecycleLock) {
            stopSync()
        }
    }

    fun stop() {
        scope.launch {
            stopBlocking()
        }
    }

    suspend fun testSni(googleIp: String, sni: String): MhrSniTestResult = withContext(Dispatchers.IO) {
        if (!Native.ensureLoaded()) {
            return@withContext MhrSniTestResult(host = sni, ok = false, error = "libmhrv_rs.so not loaded")
        }
        val raw = synchronized(lifecycleLock) {
            Native.setDataDir(mhrDataDir().absolutePath)
            runCatching { Native.testSni(googleIp.trim(), sni.trim()) }.also {
                drainIntoLogs()
            }
        }.getOrElse { ex ->
            return@withContext MhrSniTestResult(host = sni, ok = false, error = ex.message ?: "JNI error")
        }
        MhrConfigBuilder.parseTestSniJson(sni.trim(), raw)
    }

    suspend fun autoDetectGoogleIp(frontDomain: String = "www.google.com"): String? = withContext(Dispatchers.IO) {
        val host = frontDomain.trim().ifBlank { "www.google.com" }
        val resolved = runCatching {
            InetAddress.getAllByName(host)
                .filterIsInstance<Inet4Address>()
                .firstOrNull { addr ->
                    val ip = addr.hostAddress.orEmpty()
                    !addr.isLoopbackAddress &&
                        !addr.isAnyLocalAddress &&
                        !addr.isLinkLocalAddress &&
                        !addr.isSiteLocalAddress &&
                        !ip.startsWith("10.10.34.") &&
                        !ip.startsWith("10.10.35.") &&
                        !ip.startsWith("10.10.36.")
                }
                ?.hostAddress
        }.getOrNull()
        if (resolved != null) {
            logs.append("MHR", LogLevel.INFO, "Resolved Google edge IP for $host -> $resolved")
        } else {
            logs.append("MHR", LogLevel.WARN, "Failed to auto-detect IPv4 for $host via system DNS")
        }
        resolved
    }

    fun readBundledScript(fullTunnel: Boolean): String =
        readBundledMhrAsset(if (fullTunnel) "CodeFull.gs" else "Code.gs")

    fun readBundledMhrAsset(fileName: String): String {
        val assetPath = "mhr/$fileName"
        return runCatching {
            context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("// Unable to load bundled $assetPath")
    }

    private fun drainIntoLogs() {
        val blob = runCatching { Native.drainLogs() }.getOrDefault("")
        if (blob.isBlank()) return
        blob.lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .forEach { line ->
                val lvl = when {
                    line.contains("ERROR", ignoreCase = true) -> LogLevel.ERROR
                    line.contains("WARN", ignoreCase = true) -> LogLevel.WARN
                    else -> LogLevel.INFO
                }
                logs.append("MHR", lvl, line)
            }
    }
}
