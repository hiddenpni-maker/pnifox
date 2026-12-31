package ir.pnifox.core.vpn

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.CoreEngine
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.net.ServerSocket
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ProfilePingResult {
    data class Success(val latencyMs: Int) : ProfilePingResult
    data class XrayBusyWithOtherProfile(val activeProfileId: String?) : ProfilePingResult
    data class Failed(val reason: String) : ProfilePingResult
}

/**
 * Measures real end-to-end HTTP delay (`generate_204`) via `Pnixray.measureDelay()` or SOCKS5
 * remote-hostname (`ATYP=0x03`) HTTPS probes rather than misleading raw TCP connect times.
 */
@Singleton
class RealDelayProber @Inject constructor(
    @ApplicationContext private val context: Context,
    private val processManager: NativeProcessManager,
    private val logs: LogRingBuffer,
) {
    private val xrayProbeMutex = Mutex()

    suspend fun measureActiveTunnelDelayMs(
        engine: CoreEngine,
        localSocksPort: Int,
        dnsSettings: DnsTunnelSettings? = null,
        timeoutMs: Int = 5500,
    ): Int? = withContext(Dispatchers.IO) {
        if (dnsSettings?.engineType == DnsEngineType.DNS_CHANGER && engine == CoreEngine.XRAY) {
            return@withContext measureDnsResolverLatencyMs(dnsSettings, timeoutMs)
        }
        if (engine == CoreEngine.XRAY && processManager.isXrayActive()) {
            val ms = measureXrayRunningDelay(DEFAULT_PROBE_URL, timeoutMs)
            if (ms != null) return@withContext ms
        }
        if (engine == CoreEngine.MHR) {
            val mhrCaFile = File(context.filesDir, "mhr/ca/ca.crt").takeIf { it.isFile }
                ?: File(context.filesDir, "mhr-ca.crt").takeIf { it.isFile }
            return@withContext RealDelaySocketProber.probeHttp204ViaSocks5(
                socksHost = "127.0.0.1",
                socksPort = localSocksPort,
                targetHost = "www.google.com",
                timeoutMs = timeoutMs,
                extraCaCertFile = mhrCaFile,
            )
        }
        probeHttp204ViaSocks5("127.0.0.1", localSocksPort, timeoutMs = timeoutMs)
    }

    suspend fun measureProfileRealDelayMs(
        profile: ProxyProfile,
        appSettings: AppSettings,
        timeoutMs: Int = 6000,
    ): ProfilePingResult = withContext(Dispatchers.IO) {
        if (profile.protocol == ProxyProtocol.AETHER) {
            return@withContext ProfilePingResult.Failed("Connect directly to test Aether config")
        }
        val isRawJson = profile.rawUri.trimStart().startsWith("{")
        if (!isRawJson && (profile.protocol == ProxyProtocol.HYSTERIA2 || profile.protocol == ProxyProtocol.WIREGUARD || profile.protocol == ProxyProtocol.TUIC || profile.protocol == ProxyProtocol.ANYTLS)) {
            return@withContext measureSingBoxProfileDelay(profile, appSettings, timeoutMs)
        }
        measureXrayProfileDelay(profile, appSettings, timeoutMs)
    }

    private suspend fun measureXrayProfileDelay(
        profile: ProxyProfile,
        appSettings: AppSettings,
        timeoutMs: Int,
    ): ProfilePingResult {
        val xrayBin = File(context.applicationInfo.nativeLibraryDir, "libxray.so")
        if (xrayBin.exists()) {
            return measureCliBinaryProfileDelay(
                profile = profile,
                bin = xrayBin,
                argsBuilder = { cfgPath -> listOf(xrayBin.absolutePath, "run", "-c", cfgPath) },
                configBuilder = { port ->
                    ConfigBuilders.buildXrayConfig(
                        profile = profile,
                        appSettings = appSettings.copy(allowLan = false, bypassIranEnabled = false, blockAdsEnabled = false),
                        socksPort = port,
                        errorLogPath = null,
                        hasGeoAssets = false,
                    )
                },
                label = "Xray",
                timeoutMs = minOf(timeoutMs, 4000),
            )
        }

        if (processManager.isXrayActive()) {
            if (processManager.activeXrayProfileId == profile.id) {
                val ms = measureXrayRunningDelay(DEFAULT_PROBE_URL, timeoutMs)
                return if (ms != null) ProfilePingResult.Success(ms)
                else ProfilePingResult.Failed("Timeout / Unreachable")
            }
            return ProfilePingResult.XrayBusyWithOtherProfile(processManager.activeXrayProfileId)
        }

        return xrayProbeMutex.withLock {
            if (processManager.isXrayActive()) {
                return@withLock ProfilePingResult.XrayBusyWithOtherProfile(processManager.activeXrayProfileId)
            }
            var lastFailure: ProfilePingResult? = null
            for (attempt in 0..1) {
                val freePort = findUnusedLocalPort() ?: (10835 + attempt)
                val cfg = ConfigBuilders.buildXrayConfig(
                    profile = profile,
                    appSettings = appSettings.copy(allowLan = false, bypassIranEnabled = false, blockAdsEnabled = false),
                    socksPort = freePort,
                    errorLogPath = null,
                    hasGeoAssets = false,
                )

                var startedTemp = false
                try {
                    runCatching {
                        Class.forName("go.Seq").getMethod("setContext", Context::class.java).invoke(null, context)
                    }
                    val cls = Class.forName("ir.pni.core.pnixray.Pnixray")
                    cls.getMethod("initEnv", String::class.java).invoke(null, processManager.geoDir.absolutePath)
                    cls.getMethod("startXray", String::class.java).invoke(null, cfg)
                    startedTemp = true
                    val ms = measureXrayRunningDelay(DEFAULT_PROBE_URL, timeoutMs)
                    return@withLock if (ms != null) ProfilePingResult.Success(ms) else ProfilePingResult.Failed("Timeout / No response")
                } catch (t: Throwable) {
                    val msg = (t.cause ?: t).message ?: t::class.java.simpleName
                    val isBindCollision = attempt == 0 && (
                        msg.contains("address already in use", ignoreCase = true) ||
                            msg.contains("bind", ignoreCase = true)
                        )
                    if (isBindCollision) {
                        logs.append("RealPing", LogLevel.WARN, "${profile.name}: port $freePort bind collision, retrying on fresh port")
                        continue
                    }
                    logs.append("RealPing", LogLevel.WARN, "${profile.name}: $msg")
                    lastFailure = ProfilePingResult.Failed(msg)
                    break
                } finally {
                    if (startedTemp) {
                        runCatching {
                            Class.forName("ir.pni.core.pnixray.Pnixray").getMethod("stopXray").invoke(null)
                        }
                    }
                }
            }
            lastFailure ?: ProfilePingResult.Failed("Failed to allocate local probe port")
        }
    }

    private suspend fun measureSingBoxProfileDelay(
        profile: ProxyProfile,
        appSettings: AppSettings,
        timeoutMs: Int,
    ): ProfilePingResult {
        val sbBin = File(context.applicationInfo.nativeLibraryDir, "libpnisingbox.so")
        if (!sbBin.exists()) return ProfilePingResult.Failed("libpnisingbox.so missing")
        return measureCliBinaryProfileDelay(
            profile = profile,
            bin = sbBin,
            argsBuilder = { cfgPath -> listOf(sbBin.absolutePath, "--mode", "singbox", "--config", cfgPath) },
            configBuilder = { port -> ConfigBuilders.buildSingBoxConfig(profile, appSettings.copy(allowLan = false, bypassIranEnabled = false, blockAdsEnabled = false), socksPort = port) },
            label = "Sing-box",
            timeoutMs = minOf(timeoutMs, 4000),
        )
    }

    private suspend fun measureCliBinaryProfileDelay(
        profile: ProxyProfile,
        bin: File,
        argsBuilder: (cfgPath: String) -> List<String>,
        configBuilder: (port: Int) -> String,
        label: String,
        timeoutMs: Int,
    ): ProfilePingResult = withContext(Dispatchers.IO) {
        val freePort = findUnusedLocalPort()
            ?: return@withContext ProfilePingResult.Failed("$label no free local port")
        val tmpCfg = File(context.cacheDir, "ping-${label.lowercase()}-${System.nanoTime()}.json")
        val procRef = java.util.concurrent.atomic.AtomicReference<Process?>(null)
        val sockRef = java.util.concurrent.atomic.AtomicReference<Socket?>(null)
        val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
        val effectiveTimeoutMs = timeoutMs.coerceIn(1_000, 30_000)
        val startupBudgetMs = minOf(2_500L, effectiveTimeoutMs.toLong())
        val watchdogMs = (effectiveTimeoutMs.toLong() + startupBudgetMs).coerceAtLeast(3_500L)
        val watchdog = launch {
            delay(watchdogMs)
            timedOut.set(true)
            runCatching { sockRef.get()?.close() }
            procRef.get()?.let { p ->
                runCatching { p.destroy() }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching { p.destroyForcibly() }
                }
            }
        }
        try {
            tmpCfg.writeText(configBuilder(freePort))
            val pb = ProcessBuilder(argsBuilder(tmpCfg.absolutePath))
            runCatching {
                val devNull = File("/dev/null")
                pb.redirectOutput(devNull)
                pb.redirectError(devNull)
            }
            pb.environment()["XRAY_LOCATION_ASSET"] = processManager.geoDir.absolutePath
            pb.environment().putIfAbsent("GOGC", "50")
            pb.environment().putIfAbsent("GOMEMLIMIT", "48MiB")
            val proc = pb.start()
            procRef.set(proc)
            val deadline = System.currentTimeMillis() + startupBudgetMs
            var portUp = false
            while (System.currentTimeMillis() < deadline && !timedOut.get()) {
                val alive = runCatching { proc.exitValue(); false }.getOrDefault(true)
                if (!alive) break
                val ok = runCatching {
                    Socket().use { s ->
                        sockRef.set(s)
                        s.connect(InetSocketAddress("127.0.0.1", freePort), 220)
                    }
                    true
                }.getOrDefault(false)
                if (ok) {
                    portUp = true
                    break
                }
                delay(80L)
            }
            if (!portUp || timedOut.get()) return@withContext ProfilePingResult.Failed("$label startup timeout")
            val ms = RealDelaySocketProber.probeHttp204ViaSocks5(
                socksHost = "127.0.0.1",
                socksPort = freePort,
                timeoutMs = timeoutMs,
                fastSingleTarget = true,
                shouldAbort = { timedOut.get() },
                onSocketOpened = { s ->
                    sockRef.set(s)
                    if (timedOut.get()) runCatching { s.close() }
                },
            )
            if (ms != null) ProfilePingResult.Success(ms) else ProfilePingResult.Failed("Timeout / No 204 response")
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message ?: "$label ping failed"
            logs.append("RealPing", LogLevel.WARN, "${profile.name}: $msg")
            ProfilePingResult.Failed(msg)
        } finally {
            watchdog.cancel()
            runCatching { sockRef.get()?.close() }
            procRef.get()?.let { p ->
                runCatching { p.destroy() }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    runCatching { p.destroyForcibly() }
                    runCatching { p.waitFor(500L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                } else {
                    runCatching { p.waitFor() }
                }
            }
            runCatching { tmpCfg.delete() }
        }
    }

    private fun measureXrayRunningDelay(probeUrl: String, timeoutMs: Int): Int? = runCatching {
        val cls = Class.forName("ir.pni.core.pnixray.Pnixray")
        val res = cls.getMethod("measureDelay", String::class.java, Int::class.javaPrimitiveType)
            .invoke(null, probeUrl, timeoutMs) as Long
        if (res >= 0L) res.toInt().coerceAtLeast(1) else null
    }.getOrNull()

    fun probeHttp204ViaSocks5(
        socksHost: String,
        socksPort: Int,
        targetHost: String = "www.gstatic.com",
        targetPort: Int = 443,
        path: String = "/generate_204",
        timeoutMs: Int = 5500,
    ): Int? = RealDelaySocketProber.probeHttp204ViaSocks5(
        socksHost = socksHost,
        socksPort = socksPort,
        targetHost = targetHost,
        targetPort = targetPort,
        path = path,
        timeoutMs = timeoutMs,
    )

    fun measureDnsResolverLatencyMs(dns: DnsTunnelSettings, timeoutMs: Int = 3500): Int? =
        RealDelaySocketProber.measureDnsResolverLatencyMs(dns, timeoutMs)

    private val portAllocLock = Any()
    private val recentAllocatedPorts = ArrayDeque<Int>()

    private fun findUnusedLocalPort(): Int? = synchronized(portAllocLock) {
        repeat(8) {
            val port = runCatching { ServerSocket(0).use { it.localPort } }.getOrNull()
            if (port != null && port !in recentAllocatedPorts) {
                recentAllocatedPorts.addLast(port)
                while (recentAllocatedPorts.size > 24) recentAllocatedPorts.removeFirst()
                return@synchronized port
            }
        }
        runCatching { ServerSocket(0).use { it.localPort } }.getOrNull()
    }

    companion object {
        const val DEFAULT_PROBE_URL = RealDelaySocketProber.DEFAULT_PROBE_URL
    }
}
