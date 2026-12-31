package ir.pnifox.core.vpn

import android.content.Context
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AetherIdentityTarget
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.GamingSettings
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.MhrSettings
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.network.ShareLinkParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject
import javax.inject.Singleton

data class AetherIdentityFilesState(
    val hasMasqueToml: Boolean,
    val hasWgToml: Boolean,
    val hasGoolToml: Boolean,
)

/**
 * Supervises native daemon subprocesses (`libaether.so`, `libdnstt.so`, `libpnisingbox.so`)
 * and `pni-core.aar` (`Pnixray`), extracts bundled geo/psiphon assets, captures stdout/stderr
 * into [LogRingBuffer], and verifies local tunnel readiness.
 */
@Singleton
class NativeProcessManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val argBuilder: AetherArgBuilder,
    private val mhrEngineManager: MhrEngineManager,
    private val logs: LogRingBuffer,
) {
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
            logs.append("NativeProc", LogLevel.ERROR, throwable.message ?: throwable::class.java.simpleName)
        },
    )
    private val geoLock = Any()
    private val stopLifecycleGen = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile private var activeProcess: Process? = null
    @Volatile private var secondaryProcess: Process? = null
    private val extraDnsttProcesses = java.util.concurrent.CopyOnWriteArrayList<Process>()
    private val officialPsiphonManager = OfficialPsiphonTunnelManager(context, logs)
    @Volatile private var dnsttLoadBalancer: LocalTcpLoadBalancer? = null
    @Volatile private var outputPumpJob: Job? = null
    @Volatile private var secondaryOutputPumpJob: Job? = null
    private val extraPumpJobs = java.util.concurrent.CopyOnWriteArrayList<Job>()
    @Volatile private var xrayStarted = false
    @Volatile private var sniSpoofAarStarted = false
    @Volatile private var mhrSessionActive = false
    @Volatile var activeXrayProfileId: String? = null
        private set
    @Volatile private var localDesyncServer: LocalDpiDesyncServer? = null
    @Volatile var activeSocketProtector: ((Socket) -> Unit)? = null
    @Volatile var activeDatagramProtector: ((java.net.DatagramSocket) -> Unit)? = null
    @Volatile private var officialPsiphonSessionActive = false
    @Volatile var lastOpenRungSnapshot: ir.pnifox.core.model.OpenRungConnectSnapshot? = null
        private set
    @Volatile var lastProtonSnapshot: ir.pnifox.core.model.ProtonConnectSnapshot? = null
        private set
    @Volatile var lastTunnelBearSnapshot: ir.pnifox.core.model.TunnelBearConnectSnapshot? = null
        private set
    @Volatile var lastScannedPnifoxGateway: Pair<String, String>? = null
        private set

    private val aetherScanStateLock = Any()
    private val aetherForceFreshScanNext = AtomicBoolean(false)
    private val aetherRescanEscalationStage = java.util.concurrent.atomic.AtomicInteger(0)

    fun markAetherFreshScanNeeded(escalationStage: Int = 0) = synchronized(aetherScanStateLock) {
        aetherForceFreshScanNext.set(true)
        aetherRescanEscalationStage.set(escalationStage.coerceAtLeast(0))
    }

    private fun consumeAetherScanOverrides(): Pair<Boolean, Int> = synchronized(aetherScanStateLock) {
        val force = aetherForceFreshScanNext.getAndSet(false)
        val stage = aetherRescanEscalationStage.getAndSet(0)
        force to stage
    }

    private fun setPrivateFileMode(file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
        }
    }

    fun clearPnifoxCoreGatewayCache() {
        lastScannedPnifoxGateway = null
        runCatching { File(context.filesDir, "pnifox-gateway-cache.json").delete() }
    }
    @Volatile var lastDiscoveredPsiphonRegions: List<String> = emptyList()
        private set
    private var firefoxPanelPumpJob: Job? = null

    fun localDesyncBytesSnapshot(): Pair<Long, Long>? = localDesyncServer?.bytesSnapshot()

    val aetherWorkDir: File
        get() = File(context.filesDir, "aether").apply { mkdirs() }

    val geoDir: File
        get() = File(context.filesDir, "geo").apply { mkdirs() }

    private val nativeDir: String
        get() = context.applicationInfo.nativeLibraryDir

    fun isXrayActive(): Boolean = xrayStarted

    fun isPrimaryDaemonAlive(): Boolean = when {
        officialPsiphonSessionActive -> officialPsiphonManager.isRunning()
        mhrSessionActive -> mhrEngineManager.isRunning
        else -> {
            val primaryOk = activeProcess?.let { isProcessAlive(it) } ?: xrayStarted
            val secondaryOk = secondaryProcess?.let { isProcessAlive(it) } ?: true
            val auxOk = extraDnsttProcesses.toList().all { isProcessAlive(it) }
            primaryOk && secondaryOk && auxOk
        }
    }

    fun describeDeadDaemon(): String = when {
        officialPsiphonSessionActive && !officialPsiphonManager.isRunning() -> "official-psiphon"
        mhrSessionActive && !mhrEngineManager.isRunning -> "mhr-engine"
        activeProcess != null && !isProcessAlive(activeProcess!!) -> "primary-core"
        activeProcess == null && !xrayStarted -> "primary-core(null)"
        secondaryProcess != null && !isProcessAlive(secondaryProcess!!) -> "secondary-bridge"
        extraDnsttProcesses.toList().any { !isProcessAlive(it) } -> "auxiliary-bridge"
        else -> "unknown"
    }

    private fun waitForCompat(proc: Process, timeoutMs: Long): Boolean = runCatching {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            proc.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } else {
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline && isProcessAlive(proc)) {
                Thread.sleep(50L)
            }
            !isProcessAlive(proc)
        }
    }.getOrDefault(!isProcessAlive(proc))

    fun inspectAetherIdentities(): AetherIdentityFilesState {
        val dir = aetherWorkDir
        return AetherIdentityFilesState(
            hasMasqueToml = File(dir, "aether-masque.toml").exists() || File(dir, "aether.toml").exists(),
            hasWgToml = File(dir, "aether-wg.toml").exists(),
            hasGoolToml = File(dir, "aether-masque-gool.toml").exists() || File(dir, "aether-gool.toml").exists(),
        )
    }

    fun resetAetherIdentities(): Int {
        val dir = aetherWorkDir
        val targets = listOf(
            "aether-masque.toml",
            "aether-masque-secondary.toml",
            "aether-wg.toml",
            "aether-wg-secondary.toml",
            "aether.toml",
            "aether-masque-gool.toml",
            "aether-gool.toml",
            "aether-gool-classic.toml",
        )
        var removed = 0
        targets.forEach { name ->
            val f = File(dir, name)
            if (f.exists() && runCatching { f.delete() }.getOrDefault(false)) {
                removed++
            }
        }
        logs.append("AETHER", LogLevel.INFO, "Reset $removed WARP/MASQUE identity file(s); fresh key will be registered on next connect.")
        return removed
    }

    private fun isIdentityRejectionLine(line: String): Boolean {
        val l = line.lowercase()
        // Never wipe aether-masque.toml on ECH rejection or transient H2 HTTP 400 from an incompatible edge.
        if (l.contains("ech_rejected") || l.contains("ech rejected")) return false
        return l.contains("connect-ip status: 401") ||
            l.contains("connect-ip status 401") ||
            l.contains("connect-ip status: 403") ||
            l.contains("connect-ip status 403") ||
            l.contains("peer closed: code=0x102") ||
            l.contains("invalid identity") ||
            l.contains("failed to parse masque")
    }

    fun ensurePsiphonServersAsset(): String? = runCatching {
        val target = File(aetherWorkDir, "psiphon_servers.dat")
        if (!target.exists() || target.length() < 1024L) {
            context.assets.open("aether/psiphon_servers.dat").use { input ->
                target.outputStream().use { out -> input.copyTo(out) }
            }
        }
        target.absolutePath
    }.getOrNull()

    /**
     * Copies bundled Chocolate4U `geoip.dat` & `geosite.dat` from APK assets into `files/geo/`
     * so Xray routing rules (`geoip:private`, `geoip:ir`, `geosite:category-ir`, `geosite:category-ads-all`) work.
     */
    fun ensureGeoAssets(): Boolean = synchronized(geoLock) {
        val dir = geoDir
        var copiedAny = false
        for (name in listOf("geoip.dat", "geosite.dat")) {
            val dest = File(dir, name)
            if (!dest.exists() || dest.length() < 1024L) {
                val tmp = File(dir, "$name.tmp")
                val ok = runCatching {
                    context.assets.open("geo/$name").use { input ->
                        tmp.outputStream().use { out -> input.copyTo(out) }
                    }
                    if (dest.exists()) dest.delete()
                    check(tmp.renameTo(dest)) { "Rename failed for $name" }
                    copiedAny = true
                }.onFailure { err ->
                    runCatching { tmp.delete() }
                    logs.append("GeoAssets", LogLevel.WARN, "Could not extract geo/$name: ${err.message}")
                }.isSuccess
                if (!ok) return@synchronized false
            }
        }
        if (copiedAny) {
            logs.append("GeoAssets", LogLevel.INFO, "Installed geoip.dat & geosite.dat in ${dir.absolutePath}")
        }
        File(dir, "geoip.dat").length() > 1024L && File(dir, "geosite.dat").length() > 1024L
    }

    suspend fun runAetherRegister(
        target: AetherIdentityTarget,
        aether: AetherSettings,
    ): Result<String> = withContext(Dispatchers.IO) {
        val exe = File(nativeDir, "libaether.so")
        if (!exe.exists()) {
            return@withContext Result.failure(IllegalStateException("libaether.so not found in $nativeDir"))
        }

        fun executeOnce(effectiveAether: AetherSettings): Result<String> {
            val args = argBuilder.buildRegisterArgs(target, effectiveAether, aetherWorkDir)
            val cmd = listOf(exe.absolutePath) + args
            logs.append("AETHER-Reg", LogLevel.INFO, "Executing: libaether.so ${args.joinToString(" ")}")

            return runCatching {
                val pb = ProcessBuilder(cmd).withGoMemoryLimits(64)
                    .directory(aetherWorkDir)
                    .redirectErrorStream(true)
                runCatching { pb.redirectInput(ProcessBuilder.Redirect.from(File("/dev/null"))) }
                val proc = pb.start()
                try {
                    val outLines = java.util.Collections.synchronizedList(mutableListOf<String>())
                    val readerThread = Thread({
                        runCatching {
                            proc.inputStream.bufferedReader().useLines { lines ->
                                lines.forEach { line ->
                                    if (outLines.size < 200) outLines += line
                                    logs.append("AETHER-Reg", LogLevel.INFO, line)
                                }
                            }
                        }
                    }, "pnifox-aether-reg-reader").apply { isDaemon = true; start() }
                    val finished = waitForCompat(proc, 45_000L)
                    if (!finished) {
                        destroyProcessSafely(proc)
                        error("Aether registration timed out after 45s")
                    }
                    runCatching { readerThread.join(1_500L) }
                    val code = proc.exitValue()
                    if (code != 0) {
                        error("Exit code $code: ${outLines.lastOrNull() ?: "Registration failed"}")
                    }
                    aetherWorkDir.listFiles()?.forEach { f ->
                        if (f.isFile && f.name.endsWith(".toml")) setPrivateFileMode(f)
                    }
                    outLines.lastOrNull() ?: "Keys registered cleanly in aether/*.toml"
                } catch (t: Throwable) {
                    destroyProcessSafely(proc)
                    throw t
                }
            }
        }

        val first = executeOnce(aether)
        if (first.isFailure && aether.warpApiUseFragment) {
            val msg = first.exceptionOrNull()?.message.orEmpty()
            if (msg.contains("EOF", ignoreCase = true) || msg.contains("tls", ignoreCase = true)) {
                logs.append("AETHER-Reg", LogLevel.WARN, "Fragmented WARP API TLS failed on this network; retrying cleanly without Fragment...")
                return@withContext executeOnce(aether.copy(warpApiUseFragment = false))
            }
        }
        first
    }

    suspend fun ensureMasqueIdentityIfMissing(aether: AetherSettings): Boolean {
        if (inspectAetherIdentities().hasMasqueToml) return true
        val res = runAetherRegister(AetherIdentityTarget.MASQUE, aether)
        return res.isSuccess
    }

    /**
     * Unified launcher for the DNS section (`AUTO_TUNNEL`, `DNS_CHANGER`, `CUSTOM_DNSTT`),
     * shared identically by VPN mode (`PniVpnService`) and Proxy mode (`VpnController`).
     */
    suspend fun startDnsSectionDaemon(
        dnsSettings: DnsTunnelSettings,
        appSettings: AppSettings,
        aetherSettings: AetherSettings,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
        onEndpointDiscovered: (ip: String, port: Int) -> Unit = { _, _ -> },
    ): ConnectionError? = when (dnsSettings.engineType) {
        DnsEngineType.AUTO_TUNNEL -> {
            if (!inspectAetherIdentities().hasMasqueToml) {
                onStageUpdate("Auto-registering WARP tunnel keys...", "در حال ساخت خودکار کلید تونل...")
                logs.append("DNS-Auto", LogLevel.INFO, "Auto-provisioning AETHER MASQUE keys for 1-tap DNS tunnel...")
                ensureMasqueIdentityIfMissing(aetherSettings)
            }
            val cleanDns = argBuilder.extractAetherDnsServer(dnsSettings)
            logs.append("DNS-Auto", LogLevel.INFO, "Starting 1-tap DNS auto-tunnel with resolver $cleanDns")
            val effectiveApp = appSettings.copy(
                localDns = cleanDns,
                activePreset = OneTapPreset.WARP_FAST_MASQUE_H2,
                exitNode = ExitNode.DEFAULT,
            )
            val effectiveAether = argBuilder.isolatedWarpAetherSettings(
                base = aetherSettings.copy(
                    scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                    noizeProfile = AetherNoizeProfile.GFW,
                ),
                masqueTransport = MasqueTransport.HTTP3,
                quicV2Enabled = true,
            )
            startAetherDaemon(effectiveApp, effectiveAether, onStageUpdate, onEndpointDiscovered)
        }
        DnsEngineType.DNS_CHANGER -> {
            onStageUpdate("Starting lightweight DNS changer...", "در حال فعال‌سازی تغییر DNS ضدتحریم...")
            startDnsChangerDaemon(dnsSettings, appSettings, aetherSettings.localSocksPort)
        }
        DnsEngineType.CUSTOM_DNSTT -> {
            onStageUpdate("Starting DNSTT (${dnsSettings.innerProtocol.label})...", "در حال برقراری تونل DNSTT...")
            startDnsttDaemon(dnsSettings, appSettings, aetherSettings.localSocksPort)
        }
    }

    suspend fun startGamingDaemon(
        gaming: GamingSettings,
        appSettings: AppSettings,
        aetherSettings: AetherSettings,
        activeProfile: ProxyProfile?,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
        onEndpointDiscovered: (ip: String, port: Int) -> Unit = { _, _ -> },
    ): ConnectionError? = when (gaming.mode) {
        GamingMode.DNS_ANTI_SANCTION -> {
            onStageUpdate("Starting Anti-Sanction Gaming DNS...", "در حال فعال‌سازی DNS ضدتحریم گیم...")
            val gamingApp = appSettings.copy(bypassIranEnabled = gaming.bypassIranGameTraffic)
            val primaryIp = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp)
            val dnsStub = DnsTunnelSettings().copy(
                engineType = DnsEngineType.DNS_CHANGER,
                mode = ir.pnifox.core.model.DnsTunnelMode.UDP,
                resolverAddress = primaryIp,
                secondaryResolverAddress = DnsE2EScanner.pairedSecondaryFor(primaryIp),
            )
            startDnsChangerDaemon(dnsStub, gamingApp, aetherSettings.localSocksPort)
        }
        GamingMode.LOCAL_DPI_DESYNC -> withContext(Dispatchers.IO) {
            stopAll()
            onStageUpdate("Starting Local DPI Desync (0-Server)...", "در حال اجرای ضدDPI محلی بدون سرور...")
            val srv = LocalDpiDesyncServer(
                listenPort = aetherSettings.localSocksPort,
                bindHost = if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1",
                fragmentChunkSize = gaming.desyncChunkLen,
                fragmentDelayMs = 2L,
                preferCleanDns = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp, fallback = "1.1.1.1"),
                protectTcpSocket = activeSocketProtector,
                protectUdpSocket = activeDatagramProtector,
                onLog = { msg -> logs.append("DPI-Desync", LogLevel.INFO, msg) },
            )
            srv.start()
            localDesyncServer = srv
            val ready = awaitLocalSocksReady(
                tag = "DPI-Desync",
                proc = null,
                socksPort = aetherSettings.localSocksPort,
                timeoutMs = 5_000L,
                waitOnMarkersFirst = false,
                verifySocksReply = true,
            )
            if (ready != null) stopAll()
            ready
        }
        GamingMode.AETHER_UDP_QUIC -> {
            if (!inspectAetherIdentities().hasMasqueToml) {
                onStageUpdate("Preparing WARP gaming identity...", "در حال آماده‌سازی هویت گیمینگ WARP...")
                ensureMasqueIdentityIfMissing(aetherSettings)
            }
            val gamingDnsIp = IranPresetsCatalog.sanitizeGamingDnsIp(
                gaming.selectedDnsIp,
                fallback = appSettings.localDns.ifBlank { "1.1.1.1" },
            )
            val gamingApp = appSettings.copy(
                mtu = gaming.udpMtu,
                localDns = gamingDnsIp,
                bypassIranEnabled = gaming.bypassIranGameTraffic,
                activePreset = OneTapPreset.WARP_FAST_MASQUE_H2,
                exitNode = ExitNode.DEFAULT,
            )
            val gamingAether = argBuilder.isolatedWarpAetherSettings(
                base = aetherSettings,
                masqueTransport = MasqueTransport.HTTP3,
                quicV2Enabled = true,
            ).copy(
                scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                noizeProfile = AetherNoizeProfile.GFW,
            )
            val primaryErr = startAetherDaemon(
                appSettings = gamingApp,
                aether = gamingAether,
                onStageUpdate = onStageUpdate,
                onEndpointDiscovered = onEndpointDiscovered,
                bindTimeoutOverrideMs = 28_000L,
            )
            if (primaryErr != null && currentCoroutineContext().isActive) {
                logs.append("Gaming", LogLevel.WARN, "Gaming WARP HTTP/3 (QUIC) timed out after 28s (UDP likely throttled); falling back to MASQUE HTTP/2 (TCP)...")
                onStageUpdate(
                    "QUIC UDP blocked — switching to fast MASQUE HTTP/2...",
                    "پورت UDP بسته بود — سوییچ خودکار روی MASQUE HTTP/2...",
                )
                val fallbackH2 = argBuilder.isolatedWarpAetherSettings(
                    base = aetherSettings,
                    masqueTransport = MasqueTransport.HTTP2,
                    quicV2Enabled = false,
                )
                startAetherDaemon(gamingApp, fallbackH2, onStageUpdate, onEndpointDiscovered)
            } else if (!currentCoroutineContext().isActive) {
                null
            } else {
                primaryErr
            }
        }
        GamingMode.CUSTOM_SERVER -> {
            if (activeProfile == null) {
                ConnectionError.ProcessExited(-1, "Select a gaming server profile first.")
            } else {
                val gamingApp = appSettings.copy(
                    bypassIranEnabled = gaming.bypassIranGameTraffic,
                    mtu = gaming.udpMtu,
                )
                startCustomServerDaemon(activeProfile, gamingApp, aetherSettings.localSocksPort)
            }
        }
    }

    private fun loadAkamaiCidrsFromAssets(): List<String> = runCatching {
        context.assets.open("scanner/akamai_v4.txt").bufferedReader(Charsets.UTF_8).use { reader ->
            reader.lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .toList()
        }
    }.getOrDefault(emptyList())

    suspend fun startAetherDaemon(
        appSettings: AppSettings,
        aether: AetherSettings,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
        onEndpointDiscovered: (ip: String, port: Int) -> Unit = { _, _ -> },
        onExitInfoDiscovered: (ip: String, location: String) -> Unit = { _, _ -> },
        onCdnPlanSucceeded: (cdnSet: String, ips: String, sni: String) -> Unit = { _, _, _ -> },
        onCachedEndpointFailed: () -> Unit = {},
        forceFreshScan: Boolean = false,
        bindTimeoutOverrideMs: Long? = null,
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        val startGen = stopLifecycleGen.get()
        val exe = File(nativeDir, "libaether.so")
        if (!exe.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libaether.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libaether.so",
                buildHint = "Add libaether.so to jniLibs.",
            )
        }
        val serversDat = ensurePsiphonServersAsset()
        val routesFile = argBuilder.writeRoutesFileIfNeeded(appSettings, aetherWorkDir)
        if (routesFile != null) {
            logs.append(
                "Rulesets",
                LogLevel.INFO,
                "Rules active (BypassIran=${appSettings.bypassIranEnabled}, Private=${appSettings.bypassPrivateLanEnabled}, AdBlock=${appSettings.blockAdsEnabled})",
            )
        }
        val isStandaloneCdn = argBuilder.isStandaloneCdnActive(appSettings, aether)
        val psiphonCacheDir = File(aetherWorkDir, "psiphon-cache").apply { mkdirs() }
        if (isStandaloneCdn) {
            return@withContext launchStandaloneCdnCascade(
                exe = exe,
                appSettings = appSettings,
                aether = aether,
                psiphonCacheDir = psiphonCacheDir,
                serversDat = serversDat,
                routesFile = routesFile,
                onStageUpdate = onStageUpdate,
                onEndpointDiscovered = onEndpointDiscovered,
                onExitInfoDiscovered = onExitInfoDiscovered,
                onCdnPlanSucceeded = onCdnPlanSucceeded,
            )
        }

        val baseAether = if (aether.echEnabled && aether.smartEchBootstrap && aether.echBase64Override.isBlank()) {
            onStageUpdate("Bootstrapping Smart ECH (DoH/DoT/53)...", "در حال دریافت هوشمند کلید ECH...")
            val res = EchBootstrapResolver.resolveEchConfig(
                targetDomain = aether.echDomain.ifBlank { "cloudflare-ech.com" },
                customDohOrDns = aether.echDns,
                onLog = { msg -> logs.append("ECH-Bootstrap", LogLevel.INFO, msg) },
            )
            if (res != null) aether.copy(echBase64Override = res.echConfigBase64) else aether
        } else {
            aether
        }
        val (queuedForceFreshScan, escalationStage) = consumeAetherScanOverrides()
        val usesMasqueProto = baseAether.protocol == ir.pnifox.core.model.AetherProtocol.MASQUE ||
            baseAether.protocol == ir.pnifox.core.model.AetherProtocol.MASQUE_IN_MASQUE ||
            baseAether.protocol == ir.pnifox.core.model.AetherProtocol.WIREGUARD_OVER_MASQUE
        val strengthenedBase = if (usesMasqueProto) {
            var tuned = baseAether
            if (tuned.scanMode == ir.pnifox.core.model.AetherScanMode.TURBO) {
                tuned = tuned.copy(scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED)
            }
            if (tuned.noizeProfile == ir.pnifox.core.model.AetherNoizeProfile.FIREWALL) {
                tuned = tuned.copy(noizeProfile = ir.pnifox.core.model.AetherNoizeProfile.GFW)
            }
            if (tuned != baseAether) {
                logs.append("AETHER", LogLevel.INFO, "Upgraded initial MASQUE scan to --scan ${tuned.scanMode.cliValue} --noize ${tuned.noizeProfile.cliValue} for stronger first-shot endpoint discovery.")
            }
            tuned
        } else {
            baseAether
        }
        val effectiveAether = when {
            escalationStage >= 2 && usesMasqueProto && strengthenedBase.masqueTransport != ir.pnifox.core.model.MasqueTransport.HTTP2 -> {
                logs.append("AETHER", LogLevel.WARN, "Dead data-plane escalation (stage $escalationStage): switching fresh scan to MASQUE HTTP/2 TCP (--h2 --noize gfw) to bypass UDP/QUIC throttling (saved settings preserved).")
                strengthenedBase.copy(
                    masqueTransport = ir.pnifox.core.model.MasqueTransport.HTTP2,
                    noizeProfile = ir.pnifox.core.model.AetherNoizeProfile.GFW,
                    scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                    endpointIp = "",
                )
            }
            escalationStage >= 2 && !usesMasqueProto && !strengthenedBase.psiphonMode.isStandalone -> {
                logs.append("AETHER", LogLevel.WARN, "Dead data-plane escalation (stage $escalationStage): WireGuard UDP dropped after handshake — switching fresh scan to MASQUE HTTP/2 TCP (--h2 --noize gfw) (saved settings preserved).")
                strengthenedBase.copy(
                    protocol = ir.pnifox.core.model.AetherProtocol.MASQUE,
                    masqueTransport = ir.pnifox.core.model.MasqueTransport.HTTP2,
                    noizeProfile = ir.pnifox.core.model.AetherNoizeProfile.GFW,
                    scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                    endpointIp = "",
                )
            }
            else -> strengthenedBase
        }
        val usePsiphon = argBuilder.isPsiphonActive(appSettings, effectiveAether)
        val useTor = argBuilder.isTorActive(appSettings, effectiveAether)
        if (usePsiphon) {
            killOrphanedProcesses("libpsiphon.so")
        }

        val readyMarkers = when {
            usePsiphon && !effectiveAether.psiphonMode.isReverse -> listOf("[+] psiphon is ready")
            useTor -> listOf("[+] tor is ready")
            else -> listOf("[+] socks5 server listening on")
        }
        val isAkamaiCdn = false
        // AetherArgBuilder only forces --peer when manual endpointIp is set; when blank, Aether runs --scan (needs >15s).
        val effectiveForceFreshScan = forceFreshScan || queuedForceFreshScan
        val hasManualPeer = effectiveAether.endpointIp.isNotBlank()
        val usingCachedAttempt = !effectiveForceFreshScan && hasManualPeer
        val timeoutMs = when {
            bindTimeoutOverrideMs != null -> bindTimeoutOverrideMs
            usingCachedAttempt && (usePsiphon || useTor) -> 45_000L // Give chained Psiphon/Tor time to finish handshake on working cached MASQUE IP
            usingCachedAttempt -> 15_000L // Fail-fast on stale cached IP instead of waiting 120s
            usePsiphon || useTor -> 120_000L
            else -> 120_000L
        }

        val hasGlobalIpv6 = AetherArgBuilder.hasRoutableGlobalIpv6()
        if (!hasGlobalIpv6 && (effectiveAether.ipVersion != ir.pnifox.core.model.IpVersionMode.V4 || appSettings.ipv6Enabled)) {
            logs.append("AETHER", LogLevel.WARN, "No native IPv6 route detected on this network — auto-switching Aether scan to IPv4 (saved preference preserved).")
        }
        val args = argBuilder.buildRunArgs(
            appSettings = appSettings,
            aether = effectiveAether,
            nativeDir = nativeDir,
            workDir = aetherWorkDir,
            psiphonServersDatPath = serversDat,
            routesFile = routesFile,
            forceFreshScan = effectiveForceFreshScan,
            hasGlobalIpv6 = hasGlobalIpv6,
        )

        var lastObservedLine = ""
        val identityRejectedRef = AtomicBoolean(false)
        val regionUnavailableRef = AtomicBoolean(false)
        val requestedPsiphonRegion = if (usePsiphon && !effectiveAether.psiphonMode.isStandalone &&
            effectiveAether.psiphonExitCountry.isNotBlank() &&
            !effectiveAether.psiphonExitCountry.equals("AUTO", ignoreCase = true)
        ) {
            effectiveAether.psiphonExitCountry.trim().uppercase()
        } else {
            ""
        }
        var firstErr = launchAndAwaitCoreReady(
            tag = "AETHER",
            command = listOf(exe.absolutePath) + args,
            socksPort = aether.localSocksPort,
            timeoutMs = timeoutMs,
            readyMarkers = readyMarkers,
            verifySocksReply = true,
            abortOnCachedFailure = usingCachedAttempt,
            abortOnIdentityRejection = !effectiveAether.psiphonMode.isStandalone,
            onIdentityRejected = { identityRejectedRef.set(true) },
            requestedPsiphonRegion = requestedPsiphonRegion,
            onRegionUnavailable = { regionUnavailableRef.set(true) },
            onStageUpdate = onStageUpdate,
            onEndpointDiscovered = onEndpointDiscovered,
            onExitInfoDiscovered = onExitInfoDiscovered,
            onLastLineObserved = { lastObservedLine = it },
        )

        // Auto-fallback to fresh scan FIRST if a cached/pinned endpoint timed out or failed MASQUE data-plane validation
        // (must run before Psiphon-region fallback so dead MASQUE edges don't falsely blame Psiphon region & re-dial the same dead IP)
        if (stopLifecycleGen.get() != startGen || !currentCoroutineContext().isActive) {
            return@withContext ConnectionError.ProcessExited(-1, "Connection cancelled by user")
        }

        if (firstErr != null && usingCachedAttempt && !regionUnavailableRef.get() && bindTimeoutOverrideMs == null &&
            (firstErr is ConnectionError.HandshakeTimeout || firstErr is ConnectionError.ProcessExited)
        ) {
            onStageUpdate("Cached IP unresponsive — scanning fresh endpoint... 🔍", "آی‌پی قبلی جواب نداد، داره سریع آی‌پی تازه اسکن می‌کنه... 🔍")
            logs.append("AETHER", LogLevel.WARN, "Cached endpoint failed fast; clearing stale cache & retrying with fresh scan...")
            onCachedEndpointFailed()
            stopAll()
            if (!currentCoroutineContext().isActive) {
                return@withContext ConnectionError.ProcessExited(-1, "Connection cancelled by user")
            }
            if (usePsiphon) killOrphanedProcesses("libpsiphon.so")
            val freshArgs = argBuilder.buildRunArgs(
                appSettings = appSettings,
                aether = effectiveAether,
                nativeDir = nativeDir,
                workDir = aetherWorkDir,
                psiphonServersDatPath = serversDat,
                routesFile = routesFile,
                forceFreshScan = true,
                hasGlobalIpv6 = hasGlobalIpv6,
            )
            firstErr = launchAndAwaitCoreReady(
                tag = "AETHER",
                command = listOf(exe.absolutePath) + freshArgs,
                socksPort = aether.localSocksPort,
                timeoutMs = 120_000L,
                readyMarkers = readyMarkers,
                verifySocksReply = true,
                abortOnIdentityRejection = !effectiveAether.psiphonMode.isStandalone,
                onIdentityRejected = { identityRejectedRef.set(true) },
                onStageUpdate = onStageUpdate,
                onEndpointDiscovered = onEndpointDiscovered,
                onExitInfoDiscovered = onExitInfoDiscovered,
                onLastLineObserved = { lastObservedLine = it },
            )
        } else if (firstErr != null && requestedPsiphonRegion.isNotBlank() && !(
                lastObservedLine.contains("masque: data-plane validation timeout", ignoreCase = true) ||
                    lastObservedLine.contains("accepts control but drops traffic", ignoreCase = true) ||
                    lastObservedLine.contains("MASQUE tunnel ended", ignoreCase = true)
                ) && (
                regionUnavailableRef.get() ||
                    firstErr is ConnectionError.HandshakeTimeout ||
                    lastObservedLine.contains("no servers", ignoreCase = true) ||
                    lastObservedLine.contains("egress region", ignoreCase = true)
                )
        ) {
            onStageUpdate(
                "Region $requestedPsiphonRegion unavailable on Psiphon — switching to AUTO fastest...",
                "کشور $requestedPsiphonRegion الان در سرورهای فعال سایفون موجود نیست — اتصال خودکار به سریع‌ترین کشور...",
            )
            logs.append(
                "AETHER",
                LogLevel.WARN,
                "Requested Psiphon region $requestedPsiphonRegion unavailable or timed out; retrying once with AUTO (saved preference preserved).",
            )
            stopAll()
            killOrphanedProcesses("libpsiphon.so")
            delay(350L)
            val autoRegionAether = effectiveAether.copy(psiphonExitCountry = "AUTO")
            val autoArgs = argBuilder.buildRunArgs(
                appSettings = appSettings,
                aether = autoRegionAether,
                nativeDir = nativeDir,
                workDir = aetherWorkDir,
                psiphonServersDatPath = serversDat,
                routesFile = routesFile,
                forceFreshScan = forceFreshScan,
                hasGlobalIpv6 = hasGlobalIpv6,
            )
            firstErr = launchAndAwaitCoreReady(
                tag = "AETHER",
                command = listOf(exe.absolutePath) + autoArgs,
                socksPort = aether.localSocksPort,
                timeoutMs = 95_000L,
                readyMarkers = readyMarkers,
                verifySocksReply = true,
                abortOnIdentityRejection = !effectiveAether.psiphonMode.isStandalone,
                onIdentityRejected = { identityRejectedRef.set(true) },
                onStageUpdate = onStageUpdate,
                onEndpointDiscovered = onEndpointDiscovered,
                onExitInfoDiscovered = onExitInfoDiscovered,
                onLastLineObserved = { lastObservedLine = it },
            )
        } else if (firstErr != null && identityRejectedRef.get() && !effectiveAether.psiphonMode.isStandalone) {
            onStageUpdate(
                "WARP/MASQUE key rejected — registering fresh key... 🔑",
                "کلید WARP/MASQUE رد شد — در حال ساخت کلید تازه... 🔑",
            )
            logs.append(
                "AETHER",
                LogLevel.WARN,
                "Detected rejected/expired WARP/MASQUE key (400/0x102); resetting identity files & retrying with fresh registration...",
            )
            stopAll()
            resetAetherIdentities()
            onCachedEndpointFailed()
            delay(350L)
            val freshKeyArgs = argBuilder.buildRunArgs(
                appSettings = appSettings,
                aether = effectiveAether,
                nativeDir = nativeDir,
                workDir = aetherWorkDir,
                psiphonServersDatPath = serversDat,
                routesFile = routesFile,
                forceFreshScan = true,
                hasGlobalIpv6 = hasGlobalIpv6,
            )
            firstErr = launchAndAwaitCoreReady(
                tag = "AETHER",
                command = listOf(exe.absolutePath) + freshKeyArgs,
                socksPort = aether.localSocksPort,
                timeoutMs = 120_000L,
                readyMarkers = readyMarkers,
                verifySocksReply = true,
                onStageUpdate = onStageUpdate,
                onEndpointDiscovered = onEndpointDiscovered,
                onExitInfoDiscovered = onExitInfoDiscovered,
                onLastLineObserved = { lastObservedLine = it },
            )
        } else if (firstErr is ConnectionError.ProcessExited && usePsiphon &&
            (firstErr.lastLogLine.contains("tryDatastoreOpenDB", ignoreCase = true) ||
                firstErr.lastLogLine.contains("psiphon stopped before it was ready", ignoreCase = true))
        ) {
            onStageUpdate("Psiphon cache locked — resetting & retrying! 🔧", "کش سایفون قفل شده بود، پاکسازی و تلاش مجدد... 🔧")
            logs.append("AETHER", LogLevel.WARN, "Detected Psiphon datastore lock timeout; killing orphans, purging psiphon-cache, and retrying...")
            stopAll()
            killOrphanedProcesses("libpsiphon.so")
            runCatching { File(aetherWorkDir, "psiphon-cache").deleteRecursively() }
            delay(400L)
            firstErr = launchAndAwaitCoreReady(
                tag = "AETHER",
                command = listOf(exe.absolutePath) + args,
                socksPort = aether.localSocksPort,
                timeoutMs = 120_000L,
                readyMarkers = readyMarkers,
                verifySocksReply = true,
                onStageUpdate = onStageUpdate,
                onEndpointDiscovered = onEndpointDiscovered,
                onExitInfoDiscovered = onExitInfoDiscovered,
                onLastLineObserved = { lastObservedLine = it },
            )
        }

        if (firstErr == null && isPrimaryDaemonAlive()) {
            onStageUpdate(
                "Verifying live tunnel traffic...",
                "در حال تایید عبور واقعی ترافیک از اندپوینت...",
            )
            val preConnectTimeoutMs = if (usePsiphon || useTor) 4000 else 2800
            val preConnectMs = RealDelaySocketProber.probeHttp204ViaSocks5(
                socksHost = "127.0.0.1",
                socksPort = aether.localSocksPort,
                timeoutMs = preConnectTimeoutMs,
                fastSingleTarget = false,
            )
            val canFallbackToMasqueH2 = (usesMasqueProto && effectiveAether.masqueTransport != MasqueTransport.HTTP2) ||
                (!usesMasqueProto && !effectiveAether.psiphonMode.isStandalone)
            if (preConnectMs != null) {
                logs.append("AETHER", LogLevel.INFO, "Pre-connect live data-plane verified (${preConnectMs}ms) before entering Connected state.")
            } else if (canFallbackToMasqueH2) {
                val udpKind = if (usesMasqueProto) "H3/UDP" else "WireGuard UDP"
                logs.append("AETHER", LogLevel.WARN, "Pre-connect verification failed on $udpKind (handshake succeeded but stateful DPI dropped HTTP traffic) — switching directly to MASQUE HTTP/2 TCP (--h2 --noize gfw) before connecting...")
                onStageUpdate(
                    if (usesMasqueProto) "UDP throttled — switching directly to MASQUE TCP (H2)..." else "WireGuard UDP blocked — switching to MASQUE TCP (H2)...",
                    if (usesMasqueProto) "ترافیک UDP محدود است — سوییچ مستقیم به MASQUE TCP (H2)..." else "ترافیک UDP وایرگارد مسدود است — سوییچ مستقیم به MASQUE TCP (H2)...",
                )
                onCachedEndpointFailed()
                stopAll()
                if (usePsiphon) killOrphanedProcesses("libpsiphon.so")
                delay(250L)
                val h2Aether = effectiveAether.copy(
                    protocol = if (usesMasqueProto) effectiveAether.protocol else ir.pnifox.core.model.AetherProtocol.MASQUE,
                    masqueTransport = MasqueTransport.HTTP2,
                    noizeProfile = ir.pnifox.core.model.AetherNoizeProfile.GFW,
                    scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                    endpointIp = "",
                )
                val h2Args = argBuilder.buildRunArgs(
                    appSettings = appSettings,
                    aether = h2Aether,
                    nativeDir = nativeDir,
                    workDir = aetherWorkDir,
                    psiphonServersDatPath = serversDat,
                    routesFile = routesFile,
                    forceFreshScan = true,
                    hasGlobalIpv6 = hasGlobalIpv6,
                )
                val h2Err = launchAndAwaitCoreReady(
                    tag = "AETHER",
                    command = listOf(exe.absolutePath) + h2Args,
                    socksPort = aether.localSocksPort,
                    timeoutMs = 120_000L,
                    readyMarkers = readyMarkers,
                    verifySocksReply = true,
                    abortOnIdentityRejection = !effectiveAether.psiphonMode.isStandalone,
                    onIdentityRejected = { identityRejectedRef.set(true) },
                    onStageUpdate = onStageUpdate,
                    onEndpointDiscovered = onEndpointDiscovered,
                    onExitInfoDiscovered = onExitInfoDiscovered,
                    onLastLineObserved = { lastObservedLine = it },
                )
                if (h2Err == null && isPrimaryDaemonAlive()) {
                    val h2ProbeMs = RealDelaySocketProber.probeHttp204ViaSocks5(
                        socksHost = "127.0.0.1",
                        socksPort = aether.localSocksPort,
                        timeoutMs = 4000,
                        fastSingleTarget = false,
                    )
                    if (h2ProbeMs != null) {
                        logs.append("AETHER", LogLevel.INFO, "MASQUE HTTP/2 TCP fallback verified (${h2ProbeMs}ms).")
                    }
                }
                return@withContext h2Err?.let {
                    ConnectionErrorAdvisor.diagnose(
                        rawError = it,
                        lastLogLine = lastObservedLine,
                        usePsiphon = usePsiphon,
                        isAkamaiCdn = isAkamaiCdn,
                        isMasqueHttp2 = true,
                    )
                }
            }
        }

        // Auto-fallback already handled before Psiphon region fallback above.
        firstErr?.let {
            ConnectionErrorAdvisor.diagnose(
                rawError = it,
                lastLogLine = lastObservedLine,
                usePsiphon = usePsiphon,
                isAkamaiCdn = isAkamaiCdn,
                isMasqueHttp2 = effectiveAether.masqueTransport == MasqueTransport.HTTP2,
            )
        }
    }

    /**
     * Multi-stage modem & blackout resilient Akamai / CDN fronting cascade:
     * Tests real TLS+SNI across diverse Akamai `akamai_v4.txt` subnets + Fastly + CloudFront, then runs
     * rapid ~28s cascade dial attempts across alternate subnets/SNIs + official Psiphon AAR fallback.
     */
    private suspend fun launchStandaloneCdnCascade(
        exe: File,
        appSettings: AppSettings,
        aether: AetherSettings,
        psiphonCacheDir: File,
        serversDat: String?,
        routesFile: File?,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit,
        onEndpointDiscovered: (ip: String, port: Int) -> Unit,
        onExitInfoDiscovered: (ip: String, location: String) -> Unit,
        onCdnPlanSucceeded: (cdnSet: String, ips: String, sni: String) -> Unit,
    ): ConnectionError? {
        val hasBundledOfficialAar = officialPsiphonManager.isLibraryBundled()
        val hasManualTokens = aether.psiphonCdnFrontingIps
            .split(',', ';', '\n', '\r', '\t', ' ')
            .any { it.isNotBlank() }

        // Stage 1 (Auto / National Internet priority): Official Psiphon-AAR uses native Android DNS,
        // supports IPv6 Akamai fronting (e.g. dscd/dscr) + auto Multi-CDN switching, connecting in ~5-15s
        // instead of burning 84s+ scanning IPv4 Akamai subsets inside Aether first.
        var lastError: ConnectionError? = null
        if (!hasManualTokens && hasBundledOfficialAar) {
            onStageUpdate(
                "Connecting via Official Psiphon SDK (CDN + IPv6)...",
                "اتصال سریع با سایفون رسمی اندروید (CDN + IPv6 بدون تاخیر)...",
            )
            stopAll()
            val fastAarErr = officialPsiphonManager.startStandalone(
                aether = aether,
                psiphonCacheDir = psiphonCacheDir,
                localSocksPort = aether.localSocksPort,
                timeoutMs = 22_000L,
                allowAllProtocolsFallback = false,
                onStageUpdate = onStageUpdate,
                onExitInfoDiscovered = onExitInfoDiscovered,
            )
            if (fastAarErr == null && currentCoroutineContext().isActive) {
                officialPsiphonSessionActive = true
                return null
            }
            if (!currentCoroutineContext().isActive) return null
            lastError = fastAarErr
        }

        val akamaiAssetCidrs = loadAkamaiCidrsFromAssets()
        val cachedIps = aether.lastWorkingCdnIps
            .split(',', ';', ' ')
            .map { it.trim() }
            .filter { it.isNotBlank() }

        onStageUpdate(
            "Deep scanning Akamai / Fastly / CloudFront edges (TLS + HTTP)...",
            "اسکن عمیق اکامای، فستلی و کلودفرانت با تایید TLS + HTTP...",
        )

        val (_, attempts) = CdnEdgeAutoResolver.prepareCascadeAttempts(
            manualIpsText = aether.psiphonCdnFrontingIps,
            sniText = aether.psiphonCdnSniHostnames,
            cdnSets = aether.psiphonCdnSets,
            akamaiCidrs = akamaiAssetCidrs,
            cachedWorkingIps = cachedIps,
            cachedWorkingSet = aether.lastWorkingCdnSet,
            cachedWorkingSni = aether.lastWorkingCdnSni,
            maxAttempts = 3,
            maxIpsPerBatch = 10,
            onLog = { msg -> logs.append("CDN-Deep", LogLevel.INFO, msg) },
        )
        var lastLineSeen = ""

        for ((idx, plan) in attempts.withIndex()) {
            if (!currentCoroutineContext().isActive) return null
            stopAll()
            killOrphanedProcesses("libpsiphon.so")

            val planIpsCsv = plan.ips.joinToString(",")
            val planSniCsv = plan.sniHostnames.joinToString(",")
            val attemptAether = aether.copy(
                psiphonEnabled = true,
                psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                torEnabled = false,
                psiphonCdnFrontingIps = planIpsCsv,
                psiphonCdnSniHostnames = planSniCsv,
                psiphonCdnSets = plan.cdnSet.ifBlank { aether.psiphonCdnSets },
            )
            onStageUpdate(
                "Attempt ${idx + 1}/${attempts.size}: ${plan.strategyLabelEn}...",
                "تلاش ${idx + 1} از ${attempts.size}: ${plan.strategyLabelFa}...",
            )
            logs.append("CDN-Cascade", LogLevel.INFO, "Attempt ${idx + 1}/${attempts.size}: set=${attemptAether.psiphonCdnSets} ips=${plan.ips.size} sni=$planSniCsv")

            val args = argBuilder.buildRunArgs(
                appSettings = appSettings,
                aether = attemptAether,
                nativeDir = nativeDir,
                workDir = aetherWorkDir,
                psiphonServersDatPath = serversDat,
                routesFile = routesFile,
                forceFreshScan = false,
                hasGlobalIpv6 = AetherArgBuilder.hasRoutableGlobalIpv6(),
            )
            var attemptLine = ""
            val err = launchAndAwaitCoreReady(
                tag = "AETHER-CDN",
                command = listOf(exe.absolutePath) + args,
                socksPort = aether.localSocksPort,
                timeoutMs = if (attempts.size == 1) 42_000L else 18_000L,
                readyMarkers = listOf("[+] psiphon is ready"),
                verifySocksReply = true,
                onStageUpdate = onStageUpdate,
                onEndpointDiscovered = onEndpointDiscovered,
                onExitInfoDiscovered = onExitInfoDiscovered,
                onLastLineObserved = { attemptLine = it; lastLineSeen = it },
            )
            if (err == null) {
                if (planIpsCsv.isNotBlank()) {
                    onCdnPlanSucceeded(
                        attemptAether.psiphonCdnSets,
                        planIpsCsv,
                        plan.sniHostnames.firstOrNull().orEmpty(),
                    )
                }
                return null
            }
            // Auto-recover locked Psiphon BoltDB immediately without sacrificing cascade
            if (err is ConnectionError.ProcessExited &&
                (attemptLine.contains("tryDatastoreOpenDB", ignoreCase = true) ||
                    attemptLine.contains("psiphon stopped before it was ready", ignoreCase = true))
            ) {
                logs.append("CDN-Cascade", LogLevel.WARN, "Purging locked psiphon-cache before next CDN batch...")
                stopAll()
                killOrphanedProcesses("libpsiphon.so")
                runCatching { psiphonCacheDir.deleteRecursively() }
                psiphonCacheDir.mkdirs()
                delay(300L)
            }
            lastError = err
        }

        // Stage 3 (Severe National Blackout Rescue): Official Psiphon-AAR with ALL protocols unlocked
        // (allows Inproxy WebRTC / TLS-OSSH / Conjure / QUIC when CDN domain-fronting itself is blocked)
        if (!currentCoroutineContext().isActive) return null
        if (hasBundledOfficialAar) {
            onStageUpdate(
                "Blackout Rescue: Trying All Official Psiphon Transports (Inproxy/TLS/CDN)...",
                "نجات نت ملی: تست همه پروتکل‌های سایفون رسمی (Inproxy / TLS / CDN)...",
            )
            stopAll()
            val rescueErr = officialPsiphonManager.startStandalone(
                aether = aether,
                psiphonCacheDir = psiphonCacheDir,
                localSocksPort = aether.localSocksPort,
                timeoutMs = 26_000L,
                allowAllProtocolsFallback = true,
                onStageUpdate = onStageUpdate,
                onExitInfoDiscovered = onExitInfoDiscovered,
            )
            if (rescueErr == null && currentCoroutineContext().isActive) {
                officialPsiphonSessionActive = true
                return null
            }
            lastError = rescueErr
        }

        return (lastError ?: ConnectionError.HandshakeTimeout()).let { raw ->
            ConnectionErrorAdvisor.diagnose(
                rawError = raw,
                lastLogLine = lastLineSeen,
                usePsiphon = true,
                isAkamaiCdn = true,
                isMasqueHttp2 = false,
            )
        }
    }

    suspend fun startDnsChangerDaemon(
        dns: DnsTunnelSettings,
        appSettings: AppSettings,
        localSocksPort: Int = 10820,
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        val hasGeo = ensureGeoAssets()
        val xrayErrFile = File(context.filesDir, "xray-error.log").apply { runCatching { delete() } }
        val cfg = ConfigBuilders.buildDnsChangerXrayConfig(
            dnsSettings = dns,
            appSettings = appSettings,
            socksPort = localSocksPort,
            errorLogPath = xrayErrFile.absolutePath,
            hasGeoAssets = hasGeo,
        )
        startXrayEngine(
            xrayConfig = cfg,
            profileId = null,
            socksPort = localSocksPort,
            xrayErrFile = xrayErrFile,
            logLabel = "DNS-Changer (${if (dns.resolverAddress.trim().endsWith(":853") || dns.resolverAddress.trim().startsWith("tls://", true)) "DoT" else dns.mode.label}: ${dns.resolverAddress})",
        )
    }

    suspend fun startDnsttDaemon(
        dns: DnsTunnelSettings,
        appSettings: AppSettings,
        localSocksPort: Int = 10820,
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        val exe = File(nativeDir, "libdnstt.so")
        if (!exe.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libdnstt.so",
                expectedAbiPath = "jniLibs/libdnstt.so",
                buildHint = "Compile Mygod/dnstt into jniLibs.",
            )
        }
        val cleanPub = dns.publicKeyHex.trim()
        if (dns.nameserver.isBlank() || cleanPub.isBlank() || cleanPub == "-") {
            return@withContext ConnectionError.DnsBlocked(
                reasonEn = "Enter both Nameserver domain and Server Public Key (Hex), or switch DNS mode to 'One-Tap Auto Tunnel' above. A '-' on panels like OpenTunnel means DNSTT is disabled on that host.",
                reasonFa = "کلید عمومی سرور (Public Key) یا دامنه Nameserver خالی است! اگر در پنل‌هایی مثل OpenTunnel روبه‌روی DNSTT Public Key علامت «-» بود، یعنی این سرور SlowDNS ندارد؛ سروری با کلید معتبر انتخاب کنید یا حالت «اتصال خودکار (بدون کلید)» را بزنید.",
            )
        }

        val effectiveFreq = (if (dns.mode == DnsTunnelMode.SUPER_DNS) maxOf(dns.tunnelFrequency, 4) else dns.tunnelFrequency).coerceIn(1, 8)
        val innerDnsttPort = 10823
        val publicBindHost = if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1"
        when (dns.innerProtocol) {
            DnsInnerProtocol.SOCKS5 -> {
                if (effectiveFreq <= 1) {
                    val args = argBuilder.buildDnsttArgs(dns, localSocksPort, bindHost = publicBindHost)
                    launchAndAwaitCoreReady(
                        tag = "DNSTT",
                        command = listOf(exe.absolutePath) + args,
                        socksPort = localSocksPort,
                        timeoutMs = 18_000L,
                        verifySocksReply = true,
                        socksReplyReadTimeoutMs = 4_500,
                    )
                } else {
                    launchParallelDnsttPool(
                        exe = exe,
                        dns = dns,
                        channels = effectiveFreq,
                        listenPort = localSocksPort,
                        bindHost = publicBindHost,
                        timeoutMs = 18_000L,
                        verifySocksReply = true,
                    )
                }
            }
            DnsInnerProtocol.SSH -> {
                if (dns.sshUsername.isBlank()) {
                    return@withContext ConnectionError.DnsBlocked(
                        reasonEn = "SSH mode requires your SlowDNS SSH Username & Password (e.g. from OpenTunnel). Enter credentials or switch inner protocol.",
                        reasonFa = "حالت SSH نیازمند نام کاربری و رمز عبور اکانت SSH (مثلاً از OpenTunnel) است. مشخصات SSH را وارد کنید.",
                    )
                }
                val sbBin = File(nativeDir, "libpnisingbox.so")
                if (!sbBin.exists()) {
                    return@withContext ConnectionError.MissingBinary(
                        binaryName = "libpnisingbox.so",
                        expectedAbiPath = "jniLibs/libpnisingbox.so",
                        buildHint = "Build sing-box core.",
                    )
                }
                // Step 1: Launch single or multi-frequency parallel dnstt-client channels onto innerDnsttPort
                val dnsttErr = if (effectiveFreq <= 1) {
                    val dnsttArgs = argBuilder.buildDnsttArgs(dns, innerDnsttPort)
                    launchSecondaryAndAwaitTcpBind("DNSTT", listOf(exe.absolutePath) + dnsttArgs, innerDnsttPort, 8_000L)
                } else {
                    launchParallelDnsttPool(
                        exe = exe,
                        dns = dns,
                        channels = effectiveFreq,
                        listenPort = innerDnsttPort,
                        timeoutMs = 10_000L,
                        verifySocksReply = false,
                    )
                }
                if (dnsttErr != null) {
                    stopAll()
                    return@withContext dnsttErr
                }
                // Step 2: Launch sing-box SSH client over 127.0.0.1:innerDnsttPort exposing SOCKS5 on localSocksPort
                val cfgFile = File(context.filesDir, "singbox-dnstt-ssh.json").apply {
                    writeText(ConfigBuilders.buildSingBoxDnsttSshConfig(dns, appSettings, innerDnsttPort, localSocksPort))
                }
                logs.append("DNSTT-SSH", LogLevel.INFO, "Starting Sing-box SSH client (${dns.sshUsername}@127.0.0.1:$innerDnsttPort -> :$localSocksPort)")
                val sbErr = launchAndAwaitCoreReady(
                    tag = "DNSTT-SSH",
                    command = listOf(sbBin.absolutePath, "--mode", "singbox", "--config", cfgFile.absolutePath),
                    socksPort = localSocksPort,
                    timeoutMs = 18_000L,
                    verifySocksReply = true,
                )
                if (sbErr != null) stopAll()
                sbErr
            }
            DnsInnerProtocol.VLESS -> {
                val parsed = ShareLinkParser.parseBatch(dns.vlessUri).firstOrNull()
                if (parsed == null || parsed.protocol != ProxyProtocol.VLESS) {
                    return@withContext ConnectionError.ProcessExited(
                        exitCode = -1,
                        lastLogLine = "Paste a valid vless:// link for DNSTT + VLESS mode.",
                    )
                }
                val dnsttErr = if (effectiveFreq <= 1) {
                    val dnsttArgs = argBuilder.buildDnsttArgs(dns, innerDnsttPort)
                    launchSecondaryAndAwaitTcpBind("DNSTT", listOf(exe.absolutePath) + dnsttArgs, innerDnsttPort, 8_000L)
                } else {
                    launchParallelDnsttPool(
                        exe = exe,
                        dns = dns,
                        channels = effectiveFreq,
                        listenPort = innerDnsttPort,
                        timeoutMs = 10_000L,
                        verifySocksReply = false,
                    )
                }
                if (dnsttErr != null) {
                    stopAll()
                    return@withContext dnsttErr
                }
                val hasGeo = ensureGeoAssets()
                val xrayErrFile = File(context.filesDir, "xray-error.log").apply { runCatching { delete() } }
                val cfg = ConfigBuilders.buildDnsttVlessXrayConfig(
                    profile = parsed,
                    innerDnsttPort = innerDnsttPort,
                    appSettings = appSettings,
                    socksPort = localSocksPort,
                    errorLogPath = xrayErrFile.absolutePath,
                    hasGeoAssets = hasGeo,
                )
                val xErr = startXrayEngine(
                    xrayConfig = cfg,
                    profileId = null,
                    socksPort = localSocksPort,
                    xrayErrFile = xrayErrFile,
                    logLabel = "DNSTT-VLESS via 127.0.0.1:$innerDnsttPort -> :$localSocksPort",
                )
                if (xErr != null) stopAll()
                xErr
            }
        }
    }

    suspend fun startCustomServerDaemon(
        profile: ProxyProfile,
        appSettings: AppSettings,
        localSocksPort: Int = 10820,
    ): ConnectionError? = withContext(Dispatchers.IO) {
        if (profile.protocol == ProxyProtocol.AETHER) {
            val shared = ir.pnifox.core.network.ShareLinkParser.decodeAetherSharePayload(profile.rawUri)
                ?: return@withContext ConnectionError.ProcessExited(exitCode = -1, lastLogLine = "Invalid aether:// share link")
            val (sharedAether, sharedApp) = shared.applyTo(
                AetherSettings(localSocksPort = localSocksPort),
                appSettings,
            )
            return@withContext startAetherDaemon(
                appSettings = sharedApp,
                aether = sharedAether.copy(localSocksPort = localSocksPort),
                forceFreshScan = sharedAether.endpointIp.isBlank() && sharedAether.scanForEndpoint,
            )
        }
        stopAll()
        if (profile.spoofLocalhost40443 && !profile.rawUri.trimStart().startsWith("{")) {
            val fakeSni = profile.spoofFakeSni.ifBlank { profile.sni }.ifBlank { "www.cloudflare.com" }
            val xrayBin = File(nativeDir, "libxray.so")
            if (xrayBin.exists()) {
                val spoofErr = launchSecondaryAndAwaitTcpBind(
                    tag = "SNI-Spoof",
                    command = listOf(
                        xrayBin.absolutePath, "sni-spoof",
                        "--listen", "127.0.0.1:40443",
                        "--target", "${profile.address}:${profile.port}",
                        "--fake-sni", fakeSni,
                        "--method", "fragment",
                        "--frag-len", "12",
                        "--frag-delay", "5",
                    ),
                    port = 40443,
                    timeoutMs = 4_000L,
                )
                if (spoofErr != null) {
                    logs.append("SNI-Spoof", LogLevel.ERROR, "Local SNI Spoof failed to bind 127.0.0.1:40443: ${spoofErr.reasonEn}")
                    return@withContext spoofErr
                }
                logs.append("SNI-Spoof", LogLevel.INFO, "Started local SNI Spoof (libxray.so) 127.0.0.1:40443 -> ${profile.address}:${profile.port} (SNI=$fakeSni)")
            } else {
                runCatching {
                    val cls = Class.forName("ir.pni.core.pnixray.Pnixray")
                    val startSpoof = cls.getMethod(
                        "startSniSpoof",
                        String::class.java,
                        String::class.java,
                        String::class.java,
                        String::class.java,
                        Int::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                    )
                    startSpoof.invoke(null, "127.0.0.1:40443", "${profile.address}:${profile.port}", fakeSni, "fragment", 12, 5)
                    sniSpoofAarStarted = true
                    logs.append("SNI-Spoof", LogLevel.INFO, "Started local SNI Spoof proxy 127.0.0.1:40443 -> ${profile.address}:${profile.port} (SNI=$fakeSni)")
                }
            }
        }

        val isRawJson = profile.rawUri.trimStart().startsWith("{")
        val useSingBox = !isRawJson && (
            profile.protocol == ProxyProtocol.HYSTERIA2 ||
                profile.protocol == ProxyProtocol.WIREGUARD ||
                profile.protocol == ProxyProtocol.TUIC ||
                profile.protocol == ProxyProtocol.ANYTLS
            )
        if (useSingBox) {
            val sbBin = File(nativeDir, "libpnisingbox.so")
            if (!sbBin.exists()) {
                return@withContext ConnectionError.MissingBinary(
                    binaryName = "libpnisingbox.so",
                    expectedAbiPath = "jniLibs/libpnisingbox.so",
                    buildHint = "Build sing-box core.",
                )
            }
            val cfgFile = File(context.filesDir, "singbox-active.json").apply {
                writeText(ConfigBuilders.buildSingBoxConfig(profile, appSettings, localSocksPort))
            }
            return@withContext launchAndAwaitCoreReady(
                tag = "Sing-box",
                command = listOf(sbBin.absolutePath, "--mode", "singbox", "--config", cfgFile.absolutePath),
                socksPort = localSocksPort,
                timeoutMs = 12_000L,
                verifySocksReply = true,
            )
        }

        val hasGeo = ensureGeoAssets()
        val xrayErrFile = File(context.filesDir, "xray-error.log").apply {
            runCatching { delete() }
        }
        val xrayConfig = ConfigBuilders.buildXrayConfig(
            profile = profile,
            appSettings = appSettings,
            socksPort = localSocksPort,
            errorLogPath = xrayErrFile.absolutePath,
            hasGeoAssets = hasGeo,
        )
        startXrayEngine(
            xrayConfig = xrayConfig,
            profileId = profile.id,
            socksPort = localSocksPort,
            xrayErrFile = xrayErrFile,
            logLabel = "Xray-core started (${profile.protocol.displayName} ${profile.address}:${profile.port}) on 127.0.0.1:$localSocksPort",
        )
    }

    private suspend fun startXrayEngine(
        xrayConfig: String,
        profileId: String?,
        socksPort: Int,
        xrayErrFile: File,
        logLabel: String,
    ): ConnectionError? {
        val xrayBin = File(nativeDir, "libxray.so")
        if (xrayBin.exists()) {
            val cfg = File(context.filesDir, "xray-active.json").apply {
                writeText(xrayConfig)
                setPrivateFileMode(this)
            }
            activeXrayProfileId = profileId
            logs.append("Xray", LogLevel.INFO, logLabel)
            return launchAndAwaitCoreReady("Xray", listOf(xrayBin.absolutePath, "run", "-c", cfg.absolutePath), socksPort, 10_000L, verifySocksReply = true)
        }

        val aarResult = runCatching {
            runCatching {
                Class.forName("go.Seq").getMethod("setContext", Context::class.java).invoke(null, context)
            }
            val cls = Class.forName("ir.pni.core.pnixray.Pnixray")
            cls.getMethod("initEnv", String::class.java).invoke(null, geoDir.absolutePath)
            cls.getMethod("startXray", String::class.java).invoke(null, xrayConfig)
            xrayStarted = true
            activeXrayProfileId = profileId
            logs.append("Xray", LogLevel.INFO, logLabel)
        }
        if (aarResult.isSuccess) {
            startXrayErrorTailer(xrayErrFile)
            return awaitLocalSocksReady("Xray", null, socksPort, 8_000L, verifySocksReply = true)
        }

        val rawErr = aarResult.exceptionOrNull()
        val causeErr = (rawErr as? InvocationTargetException)?.targetException ?: rawErr
        val errMsg = causeErr?.message ?: causeErr?.javaClass?.simpleName ?: "pni-core.aar / libxray.so unavailable"
        logs.append("Xray", LogLevel.ERROR, errMsg)
        return ConnectionError.ProcessExited(exitCode = -1, lastLogLine = errMsg)
    }

    private fun startXrayErrorTailer(logFile: File) {
        outputPumpJob?.cancel()
        outputPumpJob = scope.launch {
            var readOffset = 0L
            while (isActive && xrayStarted) {
                delay(3000L)
                if (!logFile.exists()) continue
                val len = logFile.length()
                if (len < readOffset) readOffset = 0L
                if (len > readOffset) {
                    runCatching {
                        val toRead = (len - readOffset).coerceAtMost(65_536L).toInt()
                        logFile.inputStream().use { ins ->
                            var rem = readOffset
                            while (rem > 0L) {
                                val skipped = ins.skip(rem)
                                if (skipped <= 0L) break
                                rem -= skipped
                            }
                            val buf = ByteArray(toRead)
                            val actual = ins.read(buf)
                            if (actual <= 0) return@use
                            readOffset += actual.toLong()
                            val text = String(buf, 0, actual, Charsets.UTF_8)
                            text.lineSequence().filter { it.isNotBlank() }.forEach { line ->
                                val lvl = if (line.contains("error", ignoreCase = true) || line.contains("failed", ignoreCase = true)) {
                                    LogLevel.WARN
                                } else {
                                    LogLevel.INFO
                                }
                                logs.append("Xray", lvl, line)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun ProcessBuilder.withGoMemoryLimits(limitMiB: Int = 64): ProcessBuilder = apply {
        environment().putIfAbsent("GOGC", "50")
        environment().putIfAbsent("GOMEMLIMIT", "${limitMiB}MiB")
    }

    private suspend fun launchSecondaryAndAwaitTcpBind(
        tag: String,
        command: List<String>,
        port: Int,
        timeoutMs: Long,
    ): ConnectionError? = withContext(Dispatchers.IO) {
        ensureLocalPortFree(port, tag, targetBinary = command.firstOrNull()?.substringAfterLast('/'))
        logs.append(tag, LogLevel.INFO, "Launching: ${command.first().substringAfterLast('/')} ${command.drop(1).joinToString(" ")}")
        val proc = runCatching {
            ProcessBuilder(command).withGoMemoryLimits(64).directory(aetherWorkDir).redirectErrorStream(true).apply {
                runCatching { redirectInput(ProcessBuilder.Redirect.from(File("/dev/null"))) }
            }.start()
        }.getOrElse { err ->
            logs.append(tag, LogLevel.ERROR, err.message ?: "ProcessBuilder failed")
            return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to spawn $tag")
        }
        secondaryProcess = proc
        val lastLine = AtomicReference("")
        secondaryOutputPumpJob = pumpProcessOutput(tag, proc, lastLine)
        awaitLocalSocksReady(
            tag = tag,
            proc = proc,
            socksPort = port,
            timeoutMs = timeoutMs,
            verifySocksReply = false,
            lastLineProvider = { lastLine.get() },
        )
    }

    private fun isWarpBridgeActiveLine(line: String): Boolean {
        val l = line.lowercase()
        return l.contains("engine active") ||
            l.contains("connect-ip 200 ok") ||
            l.contains("psiphon fallback active") ||
            l.contains("psiphon tunnel connected") ||
            l.contains("tunnel connected")
    }

    private suspend fun awaitWarpBridgeReady(
        tag: String,
        proc: Process,
        socksPort: Int,
        tunnelActiveFlag: java.util.concurrent.atomic.AtomicBoolean,
        timeoutMs: Long = 28_000L,
    ): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        var portOpen = false
        var lastProbeMs = 0L
        while (System.currentTimeMillis() < deadline && isProcessAlive(proc)) {
            if (!portOpen) {
                portOpen = runCatching {
                    Socket().use { it.connect(InetSocketAddress("127.0.0.1", socksPort), 300) }
                    true
                }.getOrDefault(false)
            }
            if (portOpen) {
                if (tunnelActiveFlag.get()) return true
                val now = System.currentTimeMillis()
                if (now - lastProbeMs >= 1800L) {
                    lastProbeMs = now
                    val liveOk = runCatching {
                        RealDelaySocketProber.openSocks5TcpTunnel(
                            socksHost = "127.0.0.1",
                            socksPort = socksPort,
                            targetHost = "1.1.1.1",
                            targetPort = 443,
                            timeoutMs = 1500,
                        ).use { true }
                    }.getOrDefault(false)
                    if (liveOk) {
                        tunnelActiveFlag.set(true)
                        return true
                    }
                }
            }
            delay(350L)
        }
        return false
    }

    private fun pumpProcessOutput(
        tag: String,
        proc: Process,
        lastLineRef: AtomicReference<String>,
        onLine: (String) -> Unit = {},
    ): Job = scope.launch {
        runCatching {
            proc.inputStream.bufferedReader().useLines { lines ->
                lines.forEach { rawLine ->
                    val line = ConnectionErrorAdvisor.stripAnsi(rawLine)
                    lastLineRef.set(line)
                    val lvl = if (line.contains("error", ignoreCase = true) || line.contains("fatal", ignoreCase = true)) {
                        LogLevel.ERROR
                    } else if (line.contains("WARN", ignoreCase = false) || line.contains("[-]")) {
                        LogLevel.WARN
                    } else {
                        LogLevel.INFO
                    }
                    logs.append(tag, lvl, line)
                    onLine(line)
                }
            }
        }
    }

    private suspend fun launchAndAwaitCoreReady(
        tag: String,
        command: List<String>,
        socksPort: Int,
        timeoutMs: Long,
        readyMarkers: List<String> = emptyList(),
        verifySocksReply: Boolean = true,
        socksReplyReadTimeoutMs: Int = 1500,
        abortOnCachedFailure: Boolean = false,
        abortOnIdentityRejection: Boolean = false,
        onIdentityRejected: () -> Unit = {},
        requestedPsiphonRegion: String = "",
        onRegionUnavailable: () -> Unit = {},
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
        onEndpointDiscovered: (ip: String, port: Int) -> Unit = { _, _ -> },
        onExitInfoDiscovered: (ip: String, location: String) -> Unit = { _, _ -> },
        extraEnv: Map<String, String> = emptyMap(),
        onLastLineObserved: (String) -> Unit = {},
    ): ConnectionError? = withContext(Dispatchers.IO) {
        ensureLocalPortFree(socksPort, tag, targetBinary = command.firstOrNull()?.substringAfterLast('/'))
        logs.append(tag, LogLevel.INFO, "Launching: ${command.first().substringAfterLast('/')} ${command.drop(1).joinToString(" ")}")
        val proc = runCatching {
            val pb = ProcessBuilder(command)
                .directory(aetherWorkDir)
                .redirectErrorStream(true)
            pb.environment()["XRAY_LOCATION_ASSET"] = geoDir.absolutePath
            val caPem = ensureAndroidCaBundlePem()
            if (caPem.exists() && caPem.length() > 1024L) pb.environment()["SSL_CERT_FILE"] = caPem.absolutePath
            pb.environment()["SSL_CERT_DIR"] = "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
            pb.environment().putIfAbsent("GOGC", "50")
            pb.environment().putIfAbsent("GOMEMLIMIT", "96MiB")
            if (extraEnv.isNotEmpty()) pb.environment().putAll(extraEnv)
            runCatching { pb.redirectInput(ProcessBuilder.Redirect.from(File("/dev/null"))) }
            pb.start()
        }.getOrElse { err ->
            logs.append(tag, LogLevel.ERROR, err.message ?: "ProcessBuilder failed")
            return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to spawn binary")
        }

        activeProcess = proc
        val lastLineRef = AtomicReference("")
        val markerSeenRef = AtomicBoolean(readyMarkers.isEmpty())
        val earlyAbortRef = AtomicBoolean(false)
        val identityRejectHits = java.util.concurrent.atomic.AtomicInteger(0)
        val cachedFailureHits = java.util.concurrent.atomic.AtomicInteger(0)
        val endpointRegex = Regex(
            """(?:selected (?:MASQUE gateway|WireGuard endpoint)|best (?:gateway|endpoint)|using cloudflare edge)\s+(\[?[0-9a-fA-F:.]+\]?):(\d+)""",
            RegexOption.IGNORE_CASE,
        )
        val exitRegex = Regex(
            """(?:psiphon through the tunnel exit|tor through the tunnel exit|masque exit|tunnel exit):\s*([0-9a-fA-F:.]+),\s*([^,\n]+)""",
            RegexOption.IGNORE_CASE,
        )
        val regionsRegex = Regex(
            """available(?:\s+egress)?\s+regions?\s*[:=]?\s*\[?([A-Za-z,\s"\-]+)\]?""",
            RegexOption.IGNORE_CASE,
        )
        val lastReportedEndpoint = AtomicReference("")

        outputPumpJob = pumpProcessOutput(tag, proc, lastLineRef) { line ->
            onLastLineObserved(line)
            if (requestedPsiphonRegion.isNotBlank()) {
                regionsRegex.find(line)?.let { m ->
                    val parsed = m.groupValues[1]
                        .split(Regex("""[,\s"]+"""))
                        .map { it.trim().uppercase() }
                        .filter { it.length == 2 && it.all { c -> c in 'A'..'Z' } }
                        .distinct()
                    if (parsed.isNotEmpty()) {
                        lastDiscoveredPsiphonRegions = parsed
                        if (requestedPsiphonRegion !in parsed) {
                            logs.append(tag, LogLevel.WARN, "Live Psiphon egress regions (${parsed.joinToString(",")}) do not include $requestedPsiphonRegion; aborting for AUTO fallback.")
                            onRegionUnavailable()
                            earlyAbortRef.set(true)
                        }
                    }
                }
                if (line.contains("no servers in", ignoreCase = true) ||
                    line.contains("no matching server", ignoreCase = true) ||
                    (line.contains("region", ignoreCase = true) && line.contains("unavailable", ignoreCase = true))
                ) {
                    onRegionUnavailable()
                    earlyAbortRef.set(true)
                }
            }
            if (abortOnIdentityRejection && isIdentityRejectionLine(line)) {
                val hits = identityRejectHits.incrementAndGet()
                // Aether v2.5.0 auto-reconnects on transient H2 status: 400; only wipe identity immediately on 401/403/corrupt or repeated failures.
                val hardHttpReject = line.contains("status: 401", ignoreCase = true) ||
                    line.contains("status 401", ignoreCase = true) ||
                    line.contains("status: 403", ignoreCase = true) ||
                    line.contains("status 403", ignoreCase = true) ||
                    line.contains("invalid identity", ignoreCase = true) ||
                    line.contains("failed to parse masque", ignoreCase = true)
                if (hardHttpReject || hits >= 3) {
                    onIdentityRejected()
                    earlyAbortRef.set(true)
                }
            }
            if (abortOnCachedFailure && (
                    line.contains("tunnel startup timed out", ignoreCase = true) ||
                        line.contains("data-plane validation timed out", ignoreCase = true) ||
                        (line.contains("connect-ip status: 400", ignoreCase = true) && cachedFailureHits.incrementAndGet() >= 3)
                    )
            ) {
                earlyAbortRef.set(true)
            }
            endpointRegex.find(line)?.let { m ->
                val ip = m.groupValues[1].trim('[', ']')
                val port = m.groupValues[2].toIntOrNull()
                val key = "$ip:$port"
                if (ip.isNotBlank() && port != null && lastReportedEndpoint.getAndSet(key) != key) {
                    onEndpointDiscovered(ip, port)
                }
            }
            exitRegex.find(line)?.let { m ->
                val exitIp = m.groupValues[1].trim()
                val exitLoc = m.groupValues[2].trim()
                if (exitIp.isNotBlank()) {
                    onExitInfoDiscovered(exitIp, exitLoc)
                }
            }
            if (readyMarkers.any { marker -> line.contains(marker, ignoreCase = true) }) {
                markerSeenRef.set(true)
            }
            ConnectionStatusNarrator.fromLogLine(line)?.let { funStage ->
                onStageUpdate(funStage.en, funStage.fa)
            }
        }

        awaitLocalSocksReady(
            tag = tag,
            proc = proc,
            socksPort = socksPort,
            timeoutMs = timeoutMs,
            waitOnMarkersFirst = readyMarkers.isNotEmpty(),
            verifySocksReply = verifySocksReply,
            socksReplyReadTimeoutMs = socksReplyReadTimeoutMs,
            lastLineProvider = { lastLineRef.get() },
            extraReadyCheck = { markerSeenRef.get() },
            earlyAbortCheck = { earlyAbortRef.get() },
        )
    }

    private suspend fun awaitLocalSocksReady(
        tag: String,
        proc: Process?,
        socksPort: Int,
        timeoutMs: Long,
        waitOnMarkersFirst: Boolean = false,
        verifySocksReply: Boolean = true,
        socksReplyReadTimeoutMs: Int = 1500,
        lastLineProvider: () -> String = { "" },
        extraReadyCheck: () -> Boolean = { true },
        earlyAbortCheck: () -> Boolean = { false },
    ): ConnectionError? {
        val startedAtMs = System.currentTimeMillis()
        val deadline = startedAtMs + timeoutMs
        var lastProgressLogMs = startedAtMs
        var lastMismatchError: ConnectionError? = null
        try {
            while (System.currentTimeMillis() < deadline && currentCoroutineContext().isActive) {
                val nowMs = System.currentTimeMillis()
                if (tag.equals("AETHER", ignoreCase = true) && nowMs - lastProgressLogMs >= 4_000L) {
                    lastProgressLogMs = nowMs
                    val elapsedSec = ((nowMs - startedAtMs) / 1000L).coerceAtLeast(1L)
                    val lastLine = lastLineProvider().trim()
                    val detail = if (lastLine.isNotBlank()) " — ${lastLine.take(120)}" else ""
                    logs.append(tag, LogLevel.INFO, "Scanning endpoints & testing tunnel... (${elapsedSec}s)$detail")
                }
                if (earlyAbortCheck()) {
                    runCatching { proc?.destroyForcibly() }
                    return ConnectionError.HandshakeTimeout(
                        reasonEn = "$tag cached endpoint failed validation early. ${lastLineProvider()}".trim(),
                    )
                }
                if (proc != null && !isProcessAlive(proc)) {
                    val exit = runCatching { proc.exitValue() }.getOrDefault(-1)
                    return ConnectionError.ProcessExited(exit, lastLineProvider().ifBlank { "Exited prematurely" })
                }
                if (waitOnMarkersFirst && !extraReadyCheck()) {
                    delay(250L)
                    continue
                }
                var socksReady = false
                runCatching {
                    Socket().use { s ->
                        s.soTimeout = socksReplyReadTimeoutMs
                        s.connect(InetSocketAddress("127.0.0.1", socksPort), 400)
                        if (!verifySocksReply) {
                            socksReady = true
                        } else {
                            val out = s.getOutputStream()
                            out.write(byteArrayOf(0x05, 0x01, 0x00))
                            out.flush()
                            val rx = ByteArray(4)
                            val read = s.getInputStream().read(rx)
                            if (read >= 2 && rx[0] == 0x05.toByte()) {
                                socksReady = true
                            } else if (read >= 3 && rx[0] == 'S'.code.toByte() && rx[1] == 'S'.code.toByte() && rx[2] == 'H'.code.toByte()) {
                                lastMismatchError = ConnectionError.DnsBlocked(
                                    reasonEn = "Remote SlowDNS server speaks SSH (received SSH banner instead of SOCKS5). Switch protocol below to 'SSH' and enter your SSH username/password.",
                                    reasonFa = "سرور ریموت SlowDNS از نوع SSH است نه SOCKS5! پروتکل داخلی را روی «SSH» بگذارید و نام کاربری و رمز SSH را وارد کنید.",
                                )
                            }
                        }
                    }
                }
                if (lastMismatchError != null) {
                    stopAll()
                    return lastMismatchError
                }
                if (socksReady && extraReadyCheck()) {
                    logs.append(tag, LogLevel.INFO, "$tag tunnel confirmed ready on 127.0.0.1:$socksPort")
                    return null
                }
                delay(250L)
            }
        } catch (ce: CancellationException) {
            stopAll()
            throw ce
        }
        stopAll()
        return ConnectionError.HandshakeTimeout(
            reasonEn = "$tag did not finish tunnel handshake on 127.0.0.1:$socksPort within ${timeoutMs / 1000}s. ${lastLineProvider()}".trim(),
        )
    }

    private fun isProcessAlive(proc: Process): Boolean =
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            proc.isAlive
        } else {
            runCatching {
                proc.exitValue()
                false
            }.getOrDefault(true)
        }

    val firefoxVpnDir: File
        get() = File(context.filesDir, "firefox-vpn").apply { mkdirs() }

    @Volatile
    private var firefoxPanelProcess: Process? = null
    private val firefoxPanelMutex = Mutex()

    private fun ensureAndroidCaBundlePem(): File {
        val out = File(firefoxVpnDir, "cacerts.pem")
        val hasExtraRoots = out.exists() && out.length() > 8_192L &&
            runCatching {
                val txt = out.readText(Charsets.UTF_8)
                txt.contains("GlobalSign Root R46") && txt.contains("GlobalSign Root E46")
            }.getOrDefault(false)
        if (hasExtraRoots) return out
        runCatching {
            val sb = StringBuilder(262_144)
            // 1. Append Mozilla/Fastly required GlobalSign Root R46 & E46 (missing on many Android system stores)
            runCatching {
                context.assets.open("firefox_extra_roots.pem").bufferedReader(Charsets.UTF_8).use { r ->
                    sb.append(r.readText()).append('\n')
                }
            }
            // 2. Append Android system CA store ONLY (exclude user-installed CAs to prevent silent MITM)
            val ks = java.security.KeyStore.getInstance("AndroidCAStore")
            ks.load(null, null)
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (!alias.startsWith("system:")) continue
                val cert = ks.getCertificate(alias) as? java.security.cert.X509Certificate ?: continue
                val b64 = android.util.Base64.encodeToString(cert.encoded, android.util.Base64.NO_WRAP)
                sb.append("-----BEGIN CERTIFICATE-----\n")
                var i = 0
                while (i < b64.length) {
                    val end = minOf(i + 64, b64.length)
                    sb.append(b64, i, end).append('\n')
                    i = end
                }
                sb.append("-----END CERTIFICATE-----\n")
            }
            if (sb.length > 1024) {
                val tmp = File.createTempFile("cacerts-", ".tmp", firefoxVpnDir)
                try {
                    setPrivateFileMode(tmp)
                    tmp.writeText(sb.toString(), Charsets.UTF_8)
                    if (!tmp.renameTo(out)) {
                        tmp.copyTo(out, overwrite = true)
                        runCatching { tmp.delete() }
                    }
                    setPrivateFileMode(out)
                } finally {
                    if (tmp.exists()) runCatching { tmp.delete() }
                }
            }
        }
        return out
    }

    fun firefoxDataDir(): File = firefoxVpnDir

    private fun isFirefoxPanelHttpResponding(): Boolean = runCatching {
        val conn = (java.net.URL("http://127.0.0.1:10820/api/status").openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 350
            readTimeout = 450
            instanceFollowRedirects = false
        }
        try {
            val code = conn.responseCode
            code == 200 || code == 401 || code == 403
        } finally {
            conn.disconnect()
        }
    }.getOrDefault(false)

    suspend fun ensureFirefoxPanelDaemon(): Boolean = withContext(Dispatchers.IO) {
        firefoxPanelMutex.withLock {
            val bin = File(nativeDir, "libfirefoxvpn.so")
            if (!bin.exists() || !bin.isFile || bin.length() <= 1024L) {
                logs.append("FirefoxVPN", LogLevel.ERROR, "libfirefoxvpn.so missing or corrupt in nativeLibraryDir")
                return@withLock false
            }
            if (isFirefoxPanelHttpResponding()) return@withLock true
            if (activeProcess?.let { isProcessAlive(it) } == true) {
                // Do not overwrite config.json or kill a running VPN session.
                return@withLock false
            }

            val port10820Busy = runCatching {
                Socket().use { s -> s.connect(InetSocketAddress("127.0.0.1", 10820), 250) }
                true
            }.getOrDefault(false)
            if (port10820Busy) {
                logs.append("FirefoxVPN", LogLevel.WARN, "Port 127.0.0.1:10820 is occupied by another active VPN core; disconnect first to manage Firefox VPN.")
                return@withLock false
            }

            firefoxPanelPumpJob?.cancel()
            firefoxPanelPumpJob = null
            firefoxPanelProcess?.let { destroyProcessSafely(it) }
            firefoxPanelProcess = null
            ir.pnifox.core.network.FirefoxPanelClient.patchConfigJson(
                dataDir = firefoxVpnDir,
                enableBridge = false,
                ensureResilientDns = true,
            )
            val proc = runCatching {
                val pb = ProcessBuilder(bin.absolutePath, "-plain", "-data-dir", firefoxVpnDir.absolutePath).withGoMemoryLimits(64)
                    .directory(firefoxVpnDir)
                    .redirectErrorStream(true)
                val caPem = ensureAndroidCaBundlePem()
                if (caPem.exists() && caPem.length() > 1024L) pb.environment()["SSL_CERT_FILE"] = caPem.absolutePath
                pb.environment()["SSL_CERT_DIR"] = "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
                pb.start()
            }.getOrNull() ?: return@withLock false
            firefoxPanelProcess = proc
            firefoxPanelPumpJob = pumpProcessOutput("FirefoxPanel", proc, AtomicReference(""))
            val deadline = System.currentTimeMillis() + 4500L
            while (System.currentTimeMillis() < deadline && isProcessAlive(proc)) {
                if (isFirefoxPanelHttpResponding()) return@withLock true
                delay(150L)
            }
            if (!isFirefoxPanelHttpResponding()) {
                firefoxPanelPumpJob?.cancel()
                firefoxPanelPumpJob = null
                destroyProcessSafely(proc)
                if (firefoxPanelProcess === proc) firefoxPanelProcess = null
                return@withLock false
            }
            true
        }
    }

    suspend fun startFirefoxVpnDaemon(
        appSettings: AppSettings = AppSettings(),
        aetherSettings: AetherSettings = AetherSettings(),
        localSocksPort: Int = 10810,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        val startGen = stopLifecycleGen.get()
        firefoxPanelPumpJob?.cancel()
        firefoxPanelPumpJob = null
        firefoxPanelProcess?.let { destroyProcessSafely(it) }
        firefoxPanelProcess = null
        val bin = File(nativeDir, "libfirefoxvpn.so")
        if (!bin.exists() || !bin.isFile || bin.length() <= 1024L) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libfirefoxvpn.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libfirefoxvpn.so",
                buildHint = "Rebuild Android binaries with scripts/build-binaries.sh",
            )
        }

        val bridgePort = 10815
        val bridgeMode = appSettings.effectiveFirefoxBridgeMode()
        val bridgeEnabled = bridgeMode != "direct"
        if (bridgeEnabled) {
            ensureLocalPortFree(bridgePort, "FirefoxBridge")
        }
        if (bridgeMode == "warp" && appSettings.chainBridgeSettings.warpManualMode && File(nativeDir, "libpnifoxcore.so").exists()) {
            onStageUpdate(
                "Starting Manual WARP (MASQUE) chain bridge on 127.0.0.1:$bridgePort...",
                "در حال راه‌اندازی پل زنجیره‌ای دستی WARP...",
            )
            val warpBin = File(nativeDir, "libpnifoxcore.so")
            val ffWarpStateDir = File(context.filesDir, "firefox-vpn").apply { mkdirs() }
            val warpIdentity = File(ffWarpStateDir, "warp-masque-id.json")
            val warpCtrlPort = 19815
            ensureLocalPortFree(warpCtrlPort, "FirefoxBridge-WARP-Ctrl")
            val warpCmd = ChainBridgeArgBuilder.buildWarpBridgeArgs(
                binPath = warpBin.absolutePath,
                bindPort = bridgePort,
                controlPort = warpCtrlPort,
                identityPath = warpIdentity.absolutePath,
                settings = appSettings.chainBridgeSettings,
            )
            val cToken = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.generateControlToken()
            val bridgeProc = runCatching {
                ProcessBuilder(warpCmd).withGoMemoryLimits(64)
                    .directory(ffWarpStateDir)
                    .redirectErrorStream(true)
                    .apply {
                        environment()["LD_LIBRARY_PATH"] = nativeDir
                        environment()["PNIFOX_CONTROL_TOKEN"] = cToken
                    }
                    .start()
            }.getOrNull() ?: return@withContext ConnectionError.HandshakeTimeout(
                reasonEn = "Failed to launch manual WARP bridge for Firefox VPN.",
            )
            secondaryProcess = bridgeProc
            val ffWarpActive = java.util.concurrent.atomic.AtomicBoolean(false)
            secondaryOutputPumpJob = pumpProcessOutput("FirefoxBridge-WARP", bridgeProc, AtomicReference("")) { line ->
                if (isWarpBridgeActiveLine(line)) ffWarpActive.set(true)
            }
            val bridgeReady = awaitWarpBridgeReady("FirefoxBridge-WARP", bridgeProc, bridgePort, ffWarpActive, timeoutMs = 28_000L)
            if (!bridgeReady) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout(
                    reasonEn = "Manual WARP bridge for Firefox VPN did not become ready on 127.0.0.1:$bridgePort",
                )
            }
            delay(500L)
        } else if (bridgeMode == "warp") {
            onStageUpdate(
                "Starting WARP (Aether) chain bridge on 127.0.0.1:$bridgePort...",
                "در حال راه‌اندازی پل زنجیره‌ای WARP (Aether)...",
            )
            val aetherExe = File(nativeDir, "libaether.so")
            if (!aetherExe.exists()) {
                return@withContext ConnectionError.MissingBinary(
                    binaryName = "libaether.so",
                    expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libaether.so",
                    buildHint = "Add libaether.so to jniLibs.",
                )
            }
            val bridgeApp = appSettings.copy(
                allowLan = false,
                activePreset = OneTapPreset.WARP_TO_PSIPHON,
                exitNode = ExitNode.PSIPHON,
            )
            killOrphanedProcesses("libpsiphon.so")
            val bridgeAether = aetherSettings.copy(
                localSocksPort = bridgePort,
                innerAetherBindPort = if (aetherSettings.innerAetherBindPort == bridgePort) bridgePort - 1 else aetherSettings.innerAetherBindPort,
                protocol = AetherProtocol.MASQUE,
                masqueTransport = MasqueTransport.HTTP3,
                scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                noizeProfile = AetherNoizeProfile.GFW,
                endpointIp = "",
                lastScannedEndpointIp = "",
                psiphonEnabled = true,
                psiphonMode = ir.pnifox.core.model.PsiphonChainMode.WARP_TO_PSIPHON,
                psiphonCdnFrontingIps = "",
                psiphonCdnSniHostnames = "",
                psiphonCdnSets = "",
                psiphonExitCountry = appSettings.pnifoxCoreExitCountry.ifBlank { "AUTO" },
                fragmentEnabled = false,
                echEnabled = false,
                torEnabled = false,
            )
            val serversDat = ensurePsiphonServersAsset()
            val bridgeArgs = argBuilder.buildRunArgs(
                appSettings = bridgeApp,
                aether = bridgeAether,
                nativeDir = nativeDir,
                workDir = aetherWorkDir,
                psiphonServersDatPath = serversDat,
                routesFile = null,
                forceFreshScan = false,
                hasGlobalIpv6 = AetherArgBuilder.hasRoutableGlobalIpv6(),
            )
            logs.append("FirefoxBridge", LogLevel.INFO, "Launching internal Aether bridge on 127.0.0.1:$bridgePort for Firefox VPN")
            val bridgeProc = runCatching {
                val pb = ProcessBuilder(listOf(aetherExe.absolutePath) + bridgeArgs).withGoMemoryLimits(64)
                    .directory(aetherWorkDir)
                    .redirectErrorStream(true)
                val ldPaths = listOfNotNull(nativeDir, pb.environment()["LD_LIBRARY_PATH"]?.takeIf { it.isNotBlank() }).joinToString(":")
                pb.environment()["LD_LIBRARY_PATH"] = ldPaths
                val caPem = ensureAndroidCaBundlePem()
                if (caPem.exists() && caPem.length() > 1024L) pb.environment()["SSL_CERT_FILE"] = caPem.absolutePath
                pb.environment()["SSL_CERT_DIR"] = "/apex/com.android.conscrypt/cacerts:/system/etc/security/cacerts"
                runCatching { pb.redirectInput(ProcessBuilder.Redirect.from(File("/dev/null"))) }
                pb.start()
            }.getOrNull() ?: return@withContext ConnectionError.HandshakeTimeout(
                reasonEn = "Failed to launch Aether bridge process for Firefox VPN.",
            )
            secondaryProcess = bridgeProc
            val bridgeMarkerSeen = AtomicBoolean(false)
            secondaryOutputPumpJob = pumpProcessOutput("FirefoxBridge", bridgeProc, AtomicReference("")) { line ->
                if (line.contains("[+] psiphon is ready", ignoreCase = true) ||
                    line.contains("psiphon through the tunnel", ignoreCase = true) ||
                    line.contains("tunnel exit:", ignoreCase = true)
                ) {
                    bridgeMarkerSeen.set(true)
                }
            }
            val deadline = System.currentTimeMillis() + 65_000L
            var bridgeReady = false
            while (System.currentTimeMillis() < deadline && isProcessAlive(bridgeProc)) {
                if (!bridgeMarkerSeen.get()) {
                    delay(300L)
                    continue
                }
                val ok = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress("127.0.0.1", bridgePort), 350)
                        s.soTimeout = 600
                        s.getOutputStream().write(byteArrayOf(0x05, 0x01, 0x00))
                        s.getOutputStream().flush()
                        val b0 = s.getInputStream().read()
                        val b1 = s.getInputStream().read()
                        b0 == 0x05 && b1 == 0x00
                    }
                }.getOrDefault(false)
                if (ok) {
                    bridgeReady = true
                    break
                }
                delay(350L)
            }
            if (!bridgeReady) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout(
                    reasonEn = "WARP (Aether) chain bridge did not become ready on 127.0.0.1:$bridgePort within 65s. First verify Aether (WARP->Psiphon) connects on this network.",
                )
            }
            logs.append("FirefoxBridge", LogLevel.INFO, "WARP (Aether) bridge confirmed ready on 127.0.0.1:$bridgePort; chaining Firefox VPN through it.")
        } else if (bridgeMode == "openrung") {
            val openRungBin = File(nativeDir, "libopenrung.so")
            val xrayBin = File(nativeDir, "libxray.so")
            if (!openRungBin.exists() || !xrayBin.exists()) {
                return@withContext ConnectionError.MissingBinary(
                    binaryName = if (!openRungBin.exists()) "libopenrung.so" else "libxray.so",
                    expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/${if (!openRungBin.exists()) "libopenrung.so" else "libxray.so"}",
                    buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
                )
            }
            val orStateDir = File(context.filesDir, "openrung").apply { mkdirs() }
            val orCfgFile = File(orStateDir, "firefox-openrung-xray.json")
            runCatching { if (orCfgFile.exists()) orCfgFile.delete() }
            onStageUpdate(
                "Starting OpenRung chain bridge on 127.0.0.1:$bridgePort...",
                "در حال راه‌اندازی پل زنجیره‌ای OpenRung...",
            )
            logs.append("FirefoxBridge", LogLevel.INFO, "Launching internal OpenRung bridge on 127.0.0.1:$bridgePort for Firefox VPN")
            val orProc = runCatching {
                ProcessBuilder(
                    ChainBridgeArgBuilder.buildOpenRungBridgeArgs(
                        binPath = openRungBin.absolutePath,
                        stateDir = orStateDir.absolutePath,
                        xrayConfigPath = orCfgFile.absolutePath,
                        socksPort = bridgePort,
                        settings = appSettings.chainBridgeSettings,
                    ),
                ).withGoMemoryLimits(64).directory(orStateDir).redirectErrorStream(true).apply { environment()["LD_LIBRARY_PATH"] = nativeDir }.start()
            }.getOrElse { err ->
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start libopenrung.so")
            }
            val orReader = orProc.inputStream.bufferedReader()
            var orReady = false
            var orWss = false
            val orDeadline = System.currentTimeMillis() + 30_000L
            val orWatch = scope.launch {
                delay(32_000L)
                if (isProcessAlive(orProc)) destroyProcessSafely(orProc)
            }
            try {
                while (System.currentTimeMillis() < orDeadline) {
                    val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                    val t = ln.trim()
                    if (t.isEmpty()) continue
                    logs.append("Firefox-OR", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(t))
                    if (t.startsWith("{") && t.endsWith("}")) {
                        if (t.contains("\"status\":\"ready\"") || t.contains("\"status\": \"ready\"")) {
                            orReady = true
                            orWss = t.contains("\"transport\":\"wss\"", ignoreCase = true)
                            break
                        } else if (t.contains("\"status\":\"error\"") || t.contains("\"status\": \"error\"")) {
                            break
                        }
                    }
                }
            } finally {
                orWatch.cancel()
            }
            if (stopLifecycleGen.get() != startGen || !orReady || !orCfgFile.exists()) {
                runCatching { orReader.close() }
                terminateProcessGracefully(orProc)
                runCatching { orCfgFile.delete() }
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("OpenRung chain bridge failed for Firefox VPN")
            }
            if (orWss) {
                extraDnsttProcesses.add(orProc)
                extraPumpJobs.add(scope.launch {
                    runCatching {
                        orReader.use { r ->
                            while (isActive) {
                                val ln = r.readLine() ?: break
                                if (ln.isNotBlank()) logs.append("Firefox-OR-WSS", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ln))
                            }
                        }
                    }
                })
            } else {
                runCatching { orReader.close() }
                waitForCompat(orProc, 2_000L)
                if (isProcessAlive(orProc)) terminateProcessGracefully(orProc)
            }
            if (stopLifecycleGen.get() != startGen) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("Cancelled by user")
            }
            val orXrayProc = runCatching {
                ProcessBuilder(listOf(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath)).withGoMemoryLimits(96)
                    .directory(orStateDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                    .start()
            }.getOrElse { err ->
                runCatching { orCfgFile.delete() }
                stopAll()
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start libxray.so")
            }
            secondaryProcess = orXrayProc
            extraDnsttProcesses.add(orXrayProc)
            extraPumpJobs.add(scope.launch {
                runCatching {
                    orXrayProc.inputStream.bufferedReader().use { xrReader ->
                        while (isActive) {
                            val ln = xrReader.readLine() ?: break
                            if (ln.isNotBlank()) logs.append("Firefox-OR-Xray", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ln))
                        }
                    }
                }
            })
            val xrDeadline = System.currentTimeMillis() + 12_000L
            var xrReady = false
            while (System.currentTimeMillis() < xrDeadline && isProcessAlive(orXrayProc)) {
                val ok = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress("127.0.0.1", bridgePort), 300)
                        s.soTimeout = 500
                        s.getOutputStream().write(byteArrayOf(0x05, 0x01, 0x00))
                        s.getOutputStream().flush()
                        val b0 = s.getInputStream().read()
                        val b1 = s.getInputStream().read()
                        b0 == 0x05 && b1 == 0x00
                    }
                }.getOrDefault(false)
                if (ok) {
                    xrReady = true
                    break
                }
                delay(250L)
            }
            if (!xrReady) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("OpenRung Xray SOCKS5 did not start on 127.0.0.1:$bridgePort for Firefox VPN")
            }
            logs.append("FirefoxBridge", LogLevel.INFO, "OpenRung bridge confirmed ready on 127.0.0.1:$bridgePort; chaining Firefox VPN through it.")
        }

        if (stopLifecycleGen.get() != startGen) {
            stopAll()
            return@withContext ConnectionError.HandshakeTimeout("Cancelled by user")
        }
        ir.pnifox.core.network.FirefoxPanelClient.patchConfigJson(
            dataDir = firefoxVpnDir,
            enableBridge = bridgeEnabled,
            bridgeSocksAddr = "127.0.0.1:$bridgePort",
            ensureResilientDns = true,
            preferredDns = appSettings.effectiveDnsFor(ActiveSectionEngine.FIREFOX_VPN),
            ipVersion = if (appSettings.ipv6Enabled) null else "ipv4",
        )

        onStageUpdate(
            when (bridgeMode) {
                "warp" -> "Connecting Firefox VPN via WARP (Aether)..."
                "openrung" -> "Connecting Firefox VPN via OpenRung..."
                else -> "Starting Firefox VPN (Mozilla Fastly)..."
            },
            when (bridgeMode) {
                "warp" -> "در حال اتصال فایرفاکس VPN با زنجیره WARP (Aether)..."
                "openrung" -> "در حال اتصال فایرفاکس VPN با زنجیره OpenRung..."
                else -> "در حال اتصال به فایرفاکس VPN (موزیلا / Fastly)..."
            },
        )
        val launchErr = launchAndAwaitCoreReady(
            tag = "FirefoxVPN",
            command = listOf(bin.absolutePath, "-plain", "-data-dir", firefoxVpnDir.absolutePath),
            socksPort = localSocksPort,
            timeoutMs = 15_000L,
            verifySocksReply = true,
            onStageUpdate = onStageUpdate,
        )
        if (launchErr != null) return@withContext launchErr

        // libfirefoxvpn.so is lazy: it connects to Mozilla on first TUN/SOCKS5 packet.
        // Return immediately once SOCKS5 on localSocksPort is listening so TUN starts in <1s without an 18s stall.
        logs.append("FirefoxVPN", LogLevel.INFO, "Firefox VPN SOCKS5 ready on 127.0.0.1:$localSocksPort; starting TUN immediately.")
        null
    }

    suspend fun startPnifoxCoreDaemon(
        appSettings: AppSettings = AppSettings(),
        aetherSettings: AetherSettings = AetherSettings(),
        localSocksPort: Int = 10820,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        val bin = File(nativeDir, "libpnifoxcore.so")
        if (!bin.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libpnifoxcore.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libpnifoxcore.so",
                buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
            )
        }

        val cleanLanePort = 10826
        val operaLanePort = 10828
        val operaBridgePort = 10829
        ensureLocalPortFree(cleanLanePort, "PNIFOX-CleanExit")
        ensureLocalPortFree(10827, "PNIFOX-CleanExit-Inner")
        ensureLocalPortFree(operaLanePort, "PNIFOX-OperaVPN")
        ensureLocalPortFree(operaBridgePort, "PNIFOX-OperaBridge")
        val fastUpstreamArg = ""
        val cleanUpstreams = mutableListOf<String>()

        val aetherExe = File(nativeDir, "libaether.so")
        val operaExe = File(nativeDir, "liboperaproxy.so")
        val nativeMasqueEnabled = true
        val cleanExitEngine = appSettings.pnifoxCoreCleanExitEngine.trim().uppercase()
        val noChainMode = cleanExitEngine == "NONE"
        val turboEnabled = !noChainMode && appSettings.pnifoxCoreTurboDualExit && aetherExe.exists()
        val reqCountry = appSettings.pnifoxCoreExitCountry.trim().uppercase()
        val operaSupportsExactCountry = reqCountry in setOf("", "AUTO", "EU", "AM", "AS", "SE", "US", "SG")
        val useOperaCleanExit = !noChainMode && operaExe.exists() && (cleanExitEngine == "OPERA" || (cleanExitEngine != "PSIPHON" && operaSupportsExactCountry))
        if (useOperaCleanExit) {
            cleanUpstreams.add("http://127.0.0.1:$operaLanePort")
        }
        if (nativeMasqueEnabled) {
            logs.append(
                "PNIFOX-Core",
                LogLevel.INFO,
                if (noChainMode) {
                    "Direct MASQUE mode (no Opera/Psiphon chain): Native Go MASQUE H3+STUN (auto H2 fallback) inside libpnifoxcore.so"
                } else {
                    "Lane 1 Fast Tunnel: Native Go MASQUE H3+STUN (auto H2 fallback) enabled inside libpnifoxcore.so"
                },
            )
        }
        if (turboEnabled) {
            val ldPaths = listOfNotNull(nativeDir, System.getenv("LD_LIBRARY_PATH")?.takeIf { it.isNotBlank() }).joinToString(":")

            val includePsiphonCleanExit = cleanExitEngine != "OPERA" || !operaExe.exists()

            // Lane 2B (Clean Exit): WARP->Psiphon sharing warm aetherWorkDir (psiphon-cache + verified MASQUE gateway)
            // Safe because stopAll() already terminated any standalone Aether/Psiphon session before PNIFOX Core starts.
            killOrphanedProcesses("libpsiphon.so")
            val cleanDir = aetherWorkDir
            val serversDat = ensurePsiphonServersAsset()
            val cleanApp = appSettings.copy(
                allowLan = false,
                activePreset = OneTapPreset.WARP_TO_PSIPHON,
                exitNode = ExitNode.PSIPHON,
            )
            val cleanAether = aetherSettings.copy(
                localSocksPort = cleanLanePort,
                innerAetherBindPort = 10827,
                protocol = AetherProtocol.MASQUE,
                masqueTransport = MasqueTransport.HTTP3,
                noizeProfile = AetherNoizeProfile.FIREWALL,
                // Keep endpointIp blank so Aether v2.5.0 verifies its cached gateway in aether-masque.toml
                // (<500ms) and auto-rescans only if dead, while preserving user's working SNI (e.g. grok.com).
                endpointIp = "",
                scanForEndpoint = true,
                psiphonEnabled = true,
                psiphonMode = ir.pnifox.core.model.PsiphonChainMode.WARP_TO_PSIPHON,
                psiphonExitCountry = appSettings.pnifoxCoreExitCountry.ifBlank { "AUTO" },
                torEnabled = false,
                echEnabled = false,
                smartEchBootstrap = false,
                echBase64Override = "",
            )
            val cleanArgs = argBuilder.buildRunArgs(
                appSettings = cleanApp,
                aether = cleanAether,
                nativeDir = nativeDir,
                workDir = cleanDir,
                psiphonServersDatPath = serversDat,
                routesFile = null,
                forceFreshScan = false,
                hasGlobalIpv6 = AetherArgBuilder.hasRoutableGlobalIpv6(),
            )
            val cleanProc = runCatching {
                ProcessBuilder(listOf(aetherExe.absolutePath) + cleanArgs).withGoMemoryLimits(96)
                    .directory(cleanDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = ldPaths }
                    .start()
            }.getOrNull()
            if (cleanProc != null) {
                extraDnsttProcesses.add(cleanProc)
                extraPumpJobs.add(pumpProcessOutput("PNIFOX-CleanExit", cleanProc, AtomicReference("")))
                // Always include Psiphon (:10826) as backup behind Opera (:10828) when CleanExit is active
                // so Global Clean Exit never deadlocks while OperaVPN is registering through Psiphon.
                if (includePsiphonCleanExit || useOperaCleanExit) {
                    cleanUpstreams.add("127.0.0.1:$cleanLanePort")
                }
                // Always warm-wait for Psiphon when Global Foreign IP is ON (even in Auto Opera+Psiphon mode)
                // or when Opera VPN needs Psiphon (:10826) as its -api-proxy to bypass IR code=801 registration block.
                val shouldAwaitCleanExit = appSettings.pnifoxCoreGlobalForeignIp || useOperaCleanExit
                if (shouldAwaitCleanExit) {
                    onStageUpdate(
                        "Waiting for Clean Foreign IP (${appSettings.pnifoxCoreExitCountry})...",
                        "در حال دریافت آی‌پی خارجی تمیز (${appSettings.pnifoxCoreExitCountry})...",
                    )
                    val waitMs = if (appSettings.pnifoxCoreGlobalForeignIp) 15_000L else 10_000L
                    val cleanDeadline = System.currentTimeMillis() + waitMs
                    var cleanReady = false
                    while (System.currentTimeMillis() < cleanDeadline && isProcessAlive(cleanProc)) {
                        val ok = runCatching {
                            Socket().use { s ->
                                s.connect(InetSocketAddress("127.0.0.1", cleanLanePort), 350)
                                s.soTimeout = 600
                                s.getOutputStream().write(byteArrayOf(0x05, 0x01, 0x00))
                                s.getOutputStream().flush()
                                s.getInputStream().read() == 0x05 && s.getInputStream().read() == 0x00
                            }
                        }.getOrDefault(false)
                        if (ok) {
                            cleanReady = true
                            break
                        }
                        delay(350L)
                    }
                    logs.append(
                        "PNIFOX-Core",
                        if (cleanReady) LogLevel.INFO else LogLevel.WARN,
                        if (cleanReady) "Clean Foreign-IP Exit READY on 127.0.0.1:$cleanLanePort (${appSettings.pnifoxCoreExitCountry})" else "Clean Foreign-IP Exit still warming up; Fast Lane will handle traffic until ready.",
                    )
                } else {
                    logs.append("PNIFOX-Core", LogLevel.INFO, "Fallback Clean Exit (Psiphon) warming up on 127.0.0.1:$cleanLanePort")
                }
            }
        }

        val cleanUpstreamArg = cleanUpstreams.joinToString(",")
        onStageUpdate(
            if (appSettings.pnifoxCoreAutoPilot) "Running PNIFOX Auto-Pilot & 3-Lane Smart Router..." else "Starting PNIFOX Core v1.0.1...",
            if (appSettings.pnifoxCoreAutoPilot) "در حال اجرای Auto-Pilot و روتر هوشمند ۳-مسیره..." else "در حال راه‌اندازی هسته اختصاصی PNIFOX Core v1.0.1...",
        )
        // Do NOT pre-run --mode scan (which probes Cloudflare WireGuard/CDN IPv4:443, not MASQUE
        // consumer endpoints) and pin its result to --masque-endpoint: doing so overrides pnifox-core's
        // built-in IPv6/UDP:500 MASQUE H3+STUN edges ([2606:4700:103::1]:500) and causes H2 peer public
        // key pin mismatch on non-MASQUE IPs (162.159.192.x / 162.159.195.x).
        val publicBindHost = if (appSettings.allowLan) "0.0.0.0" else "127.0.0.1"
        val cmd = buildList {
            add(bin.absolutePath)
            add("--mode"); add("proxy")
            add("--bind"); add("$publicBindHost:$localSocksPort")
            if (appSettings.allowLan) {
                add("--http-bind"); add("0.0.0.0:${appSettings.httpProxyPort}")
            }
            add("--autopilot=${appSettings.pnifoxCoreAutoPilot}")
            add("--tls-record-split=${appSettings.pnifoxCoreTlsRecordSplit}")
            add("--bypass-iran=${appSettings.bypassIranEnabled}")
            add("--prewarm-ttl"); add(appSettings.pnifoxCorePrewarmTtlSec.coerceIn(0, 60).toString())
            if (nativeMasqueEnabled) {
                val scannedGw = lastScannedPnifoxGateway
                val scannedHost = scannedGw?.first?.trim().orEmpty()
                val isVerifiedMasqueRange = scannedHost.startsWith("[2606:4700:103:") ||
                    scannedHost.startsWith("2606:4700:103:") ||
                    scannedHost.startsWith("162.159.198.") ||
                    scannedHost.startsWith("162.159.197.")
                val preferredTransport = if (isVerifiedMasqueRange) {
                    scannedGw?.second?.takeIf { it == "h2" || it == "h3" } ?: "auto"
                } else {
                    "auto"
                }
                add("--native-masque=true")
                add("--masque-transport"); add(preferredTransport)
                if (isVerifiedMasqueRange && scannedHost.isNotBlank()) {
                    add("--masque-endpoint"); add(scannedHost)
                    logs.append("PNIFOX-Core", LogLevel.INFO, "Using verified MASQUE endpoint $scannedHost (transport=$preferredTransport)")
                }
                if (aetherSettings.sni.isNotBlank()) {
                    add("--masque-sni"); add(aetherSettings.sni.trim())
                }
                add("--stun-preamble=true")
                add("--identity"); add(File(context.filesDir, "pnifox-masque-id.json").absolutePath)
                add("--gateway-cache"); add(File(context.filesDir, "pnifox-gateway-cache.json").absolutePath)
                add("--psiphon-fallback=${!noChainMode}")
                if (!noChainMode) {
                    add("--psiphon-cache"); add(File(context.filesDir, "pnifox-psiphon-cache").absolutePath)
                }
            }
            val effectiveFastUpstreams = buildList {
                if (fastUpstreamArg.isNotBlank()) add(fastUpstreamArg)
                if (turboEnabled) add("127.0.0.1:10827")
            }.joinToString(",")
            if (effectiveFastUpstreams.isNotBlank()) {
                add("--upstream-socks"); add(effectiveFastUpstreams)
            }
            if (cleanUpstreamArg.isNotBlank()) {
                add("--clean-exit-socks"); add(cleanUpstreamArg)
                add("--global-clean-exit=${appSettings.pnifoxCoreGlobalForeignIp}")
            }
            if (turboEnabled) {
                add("--strict-clean-socks"); add("127.0.0.1:$cleanLanePort")
            }
            val enableOperaBridge = turboEnabled && useOperaCleanExit
            if (enableOperaBridge) {
                add("--opera-bridge-bind"); add("127.0.0.1:$operaBridgePort")
                add("--opera-api-socks"); add("127.0.0.1:$cleanLanePort")
            }
        }
        val sessionEnv = if (appSettings.connectionMode == ConnectionMode.VPN && !appSettings.allowLan) {
            val (sUser, sPass) = LocalSocksSessionAuth.generateNewSession()
            val cToken = LocalSocksSessionAuth.activeControlToken ?: sPass
            mapOf(
                "PNIFOX_SOCKS_USER" to sUser,
                "PNIFOX_SOCKS_PASS" to sPass,
                "PNIFOX_CONTROL_TOKEN" to cToken,
            )
        } else {
            LocalSocksSessionAuth.clear()
            val cToken = LocalSocksSessionAuth.generateControlToken()
            mapOf("PNIFOX_CONTROL_TOKEN" to cToken)
        }
        val finalCmd = cmd + listOf("--control-bind", "127.0.0.1:${PnifoxCoreControlClient.DEFAULT_PORT}")
        val coreReadyErr = launchAndAwaitCoreReady(
            tag = "PNIFOX-Core",
            command = finalCmd,
            socksPort = localSocksPort,
            timeoutMs = 20_000L,
            verifySocksReply = true,
            extraEnv = sessionEnv,
            onStageUpdate = onStageUpdate,
        )
        if (coreReadyErr == null && useOperaCleanExit) {
            val operaRegion = when (appSettings.pnifoxCoreExitCountry.trim().uppercase()) {
                "US", "CA", "AM" -> "AM"
                "JP", "SG", "AS" -> "AS"
                else -> "EU"
            }
            val resolvedOperaApiIp = if (turboEnabled) {
                DnsWireCodec.resolveCleanIpv4ViaTunnels(
                    domain = DnsWireCodec.OPERA_API_DOMAIN,
                    socksPorts = listOf(operaBridgePort, cleanLanePort),
                    timeoutMs = 2500,
                )
            } else {
                null
            }
            if (!resolvedOperaApiIp.isNullOrBlank()) {
                logs.append("PNIFOX-Core", LogLevel.INFO, "Pre-resolved ${DnsWireCodec.OPERA_API_DOMAIN} -> $resolvedOperaApiIp via tunnel (bypassing local bootstrap DNS)")
            } else if (turboEnabled) {
                logs.append("PNIFOX-Core", LogLevel.WARN, "Tunnel pre-resolve for ${DnsWireCodec.OPERA_API_DOMAIN} unavailable; falling back to IP-only bootstrap DNS")
            }
            val operaCmd = buildList {
                add(operaExe.absolutePath)
                add("-bind-address"); add("127.0.0.1:$operaLanePort")
                add("-country"); add(operaRegion)
                add("-server-selection"); add("fastest")
                add("-init-retries"); add("0")
                add("-timeout"); add("20s")
                add("-bootstrap-dns"); add(DnsWireCodec.OPERA_BOOTSTRAP_DNS_IP_ONLY)
                if (!resolvedOperaApiIp.isNullOrBlank()) {
                    add("-api-address"); add(resolvedOperaApiIp)
                }
                if (turboEnabled) {
                    add("-proxy"); add("socks5://127.0.0.1:$operaBridgePort")
                    add("-api-proxy"); add("socks5://127.0.0.1:$cleanLanePort")
                }
            }
            val operaProc = runCatching {
                ProcessBuilder(operaCmd).withGoMemoryLimits(64)
                    .directory(context.filesDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                    .start()
            }.getOrNull()
            if (operaProc != null) {
                extraDnsttProcesses.add(operaProc)
                extraPumpJobs.add(pumpProcessOutput("PNIFOX-OperaVPN", operaProc, AtomicReference("")))
                val modeDesc = if (turboEnabled) "API via CleanIP, Data via WARP" else "Direct Standalone"
                logs.append("PNIFOX-Core", LogLevel.INFO, "Opera VPN Clean Exit ($operaRegion: $modeDesc) starting on http://127.0.0.1:$operaLanePort")
            }
        }
        coreReadyErr
    }

    private fun protonStateDir(): File = File(context.filesDir, "proton").apply { mkdirs() }

    private fun tunnelBearStateDir(): File = File(context.filesDir, "tunnelbear").apply { mkdirs() }

    private fun getOrCreateTunnelBearKey(): javax.crypto.SecretKey? = runCatching {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "pnifox_tb_creds_v1"
        val existing = ks.getKey(alias, null) as? javax.crypto.SecretKey
        if (existing != null) return@runCatching existing
        val gen = javax.crypto.KeyGenerator.getInstance(
            android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore",
        )
        gen.init(
            android.security.keystore.KeyGenParameterSpec.Builder(
                alias,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or
                    android.security.keystore.KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        gen.generateKey()
    }.getOrNull()

    fun saveTunnelBearCredentials(email: String, password: String) {
        val dir = tunnelBearStateDir()
        val credFile = File(dir, "creds.json")
        if (!credFile.exists()) {
            runCatching { credFile.createNewFile() }
        }
        setPrivateFileMode(credFile)
        val plainObj = org.json.JSONObject().apply {
            put("email", email.trim())
            put("password", password)
        }.toString()
        val encrypted = runCatching {
            val key = getOrCreateTunnelBearKey() ?: return@runCatching null
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key)
            val ct = cipher.doFinal(plainObj.toByteArray(Charsets.UTF_8))
            org.json.JSONObject().apply {
                put("enc", 1)
                put("iv", android.util.Base64.encodeToString(cipher.iv, android.util.Base64.NO_WRAP))
                put("ct", android.util.Base64.encodeToString(ct, android.util.Base64.NO_WRAP))
            }.toString()
        }.getOrNull()
        val cipherPayload = checkNotNull(encrypted) {
            "Android Keystore encryption unavailable; refusing to store plaintext TunnelBear credentials"
        }
        credFile.writeText(cipherPayload, Charsets.UTF_8)
        setPrivateFileMode(credFile)
    }

    fun loadTunnelBearCredentials(): Pair<String, String> {
        val credFile = File(tunnelBearStateDir(), "creds.json")
        if (!credFile.exists()) return "" to ""
        return runCatching {
            val obj = org.json.JSONObject(credFile.readText(Charsets.UTF_8))
            if (obj.optInt("enc", 0) == 1) {
                val key = getOrCreateTunnelBearKey() ?: return@runCatching "" to ""
                val iv = android.util.Base64.decode(obj.optString("iv"), android.util.Base64.NO_WRAP)
                val ct = android.util.Base64.decode(obj.optString("ct"), android.util.Base64.NO_WRAP)
                val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key, javax.crypto.spec.GCMParameterSpec(128, iv))
                val plain = org.json.JSONObject(String(cipher.doFinal(ct), Charsets.UTF_8))
                plain.optString("email") to plain.optString("password")
            } else {
                val email = obj.optString("email")
                val password = obj.optString("password")
                if (email.isNotBlank() && password.isNotBlank()) {
                    // Transparently migrate legacy plaintext creds to Keystore AES-GCM
                    runCatching { saveTunnelBearCredentials(email, password) }
                }
                email to password
            }
        }.getOrDefault("" to "")
    }

    fun clearTunnelBearCredentials() {
        runCatching { File(tunnelBearStateDir(), "creds.json").delete() }
    }

    private val tunnelBearVerifyMutex = Mutex()

    fun clearTunnelBearConfigs() {
        val dir = tunnelBearStateDir()
        listOf(
            "servers.json",
            "PrivateKey.key",
            "warp-masque-id.json",
            "ca.pem",
            "client.crt",
            "client.key",
            "tunnelbear-singbox.json",
            "tunnelbear-verify.json",
            "verify-ca.pem",
            "verify-client.crt",
            "verify-client.key",
        ).forEach { name -> runCatching { File(dir, name).delete() } }
        runCatching { File(context.filesDir, "openrung/tunnelbear-openrung-xray.json").delete() }
    }

    fun listTunnelBearServers(): List<ir.pnifox.core.model.TunnelBearServerOption> {
        val f = File(tunnelBearStateDir(), "servers.json")
        if (!f.exists()) return emptyList()
        return runCatching {
            val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
            json.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(ir.pnifox.core.model.TunnelBearServerOption.serializer()),
                f.readText(Charsets.UTF_8),
            )
        }.getOrDefault(emptyList())
    }

    private fun saveTunnelBearServers(servers: List<ir.pnifox.core.model.TunnelBearServerOption>) {
        val f = File(tunnelBearStateDir(), "servers.json")
        val json = kotlinx.serialization.json.Json { prettyPrint = false }
        f.writeText(
            json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(ir.pnifox.core.model.TunnelBearServerOption.serializer()),
                servers,
            ),
            Charsets.UTF_8,
        )
        setPrivateFileMode(f)
    }

    suspend fun importTunnelBearZipBytes(zipBytes: ByteArray): Result<List<ir.pnifox.core.model.TunnelBearServerOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = OpenVpnConfigBuilder.parseZipBundle(zipBytes)
                require(parsed.isNotEmpty()) { "هیچ فایل .ovpn معتبری در این ZIP پیدا نشد." }
                saveTunnelBearServers(parsed)
                parsed
            }
        }

    suspend fun importSingleOvpnText(fileName: String, text: String): Result<List<ir.pnifox.core.model.TunnelBearServerOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val parsed = OpenVpnConfigBuilder.parseSingleOvpn(fileName, text)
                    ?: error("فایل .ovpn نامعتبر است (خط remote پیدا نشد).")
                val merged = (listOf(parsed) + listTunnelBearServers().filterNot { it.id == parsed.id })
                    .sortedBy { it.name.lowercase() }
                saveTunnelBearServers(merged)
                merged
            }
        }

    private fun buildTunnelBearHttpClient(socksPortOverride: Int?, connectSec: Long, readSec: Long): okhttp3.OkHttpClient {
        val builder = okhttp3.OkHttpClient.Builder()
            .connectTimeout(connectSec, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(readSec, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
        if (socksPortOverride != null && socksPortOverride > 0) {
            LocalSocksSessionAuth.applySocks5RemoteDns(builder, socksPortOverride)
        }
        return builder.build()
    }

    suspend fun downloadTunnelBearZip(socksPortOverride: Int? = null): Result<List<ir.pnifox.core.model.TunnelBearServerOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val client = buildTunnelBearHttpClient(socksPortOverride, connectSec = 12L, readSec = 25L)
                try {
                    val req = okhttp3.Request.Builder()
                        .url(OpenVpnConfigBuilder.TUNNELBEAR_OPENVPN_ZIP_URL)
                        .header("User-Agent", "pnifox-android")
                        .build()
                    val bytes = client.newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "HTTP ${resp.code} هنگام دریافت بسته رسمی TunnelBear" }
                        val body = resp.body ?: error("پاسخ سرور خالی بود.")
                        body.byteStream().use { readBoundedBytes(it, 12 * 1024 * 1024) }
                    }
                    check(bytes.size in 256..(12 * 1024 * 1024)) { "حجم بسته دریافت‌شده غیرعادی است." }
                    val extraKeyPem = fetchTunnelBearPrivateKeyPem(socksPortOverride)
                    val parsed = OpenVpnConfigBuilder.parseZipBundle(bytes, extraKeyPem = extraKeyPem)
                    check(parsed.isNotEmpty()) { "بسته دانلودشده شامل پروفایل .ovpn نیست." }
                    saveTunnelBearServers(parsed)
                    if (extraKeyPem.isNotBlank()) {
                        logs.append("TunnelBear", LogLevel.INFO, "Bundled official TunnelBear PrivateKey.key for mTLS (${parsed.size} servers)")
                    } else {
                        logs.append("TunnelBear", LogLevel.WARN, "PrivateKey.key.zip could not be fetched during download; will retry on connect")
                    }
                    parsed
                } finally {
                    runCatching { client.dispatcher.executorService.shutdown() }
                    runCatching { client.connectionPool.evictAll() }
                }
            }
        }

    private fun readBoundedBytes(stream: java.io.InputStream, maxBytes: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            check(total <= maxBytes) { "Response exceeds maximum allowed size ($maxBytes bytes)" }
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun fetchTunnelBearPrivateKeyPem(socksPortOverride: Int? = null): String {
        val stateDir = tunnelBearStateDir()
        val cachedFile = File(stateDir, "PrivateKey.key")
        if (cachedFile.exists() && cachedFile.length() > 64L) {
            val cached = runCatching { cachedFile.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            if (cached.contains("PRIVATE KEY")) return cached
        }
        return runCatching {
            val client = buildTunnelBearHttpClient(socksPortOverride, connectSec = 10L, readSec = 15L)
            try {
                val req = okhttp3.Request.Builder()
                    .url(OpenVpnConfigBuilder.TUNNELBEAR_PRIVATE_KEY_ZIP_URL)
                    .header("User-Agent", "pnifox-android")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return ""
                    val rawBytes = resp.body?.byteStream()?.use { readBoundedBytes(it, 256 * 1024) } ?: return ""
                    val pem = OpenVpnConfigBuilder.extractPrivateKeyPem(rawBytes)
                    if (pem.isNotBlank()) {
                        cachedFile.writeText(pem, Charsets.UTF_8)
                        setPrivateFileMode(cachedFile)
                    }
                    pem
                }
            } finally {
                runCatching { client.dispatcher.executorService.shutdown() }
                runCatching { client.connectionPool.evictAll() }
            }
        }.getOrDefault("")
    }

    private fun ensureTunnelBearServerKey(
        server: ir.pnifox.core.model.TunnelBearServerOption,
        socksPortOverride: Int?,
    ): ir.pnifox.core.model.TunnelBearServerOption {
        if (server.certPem.isBlank() || server.keyPem.isNotBlank()) return server
        val keyPem = fetchTunnelBearPrivateKeyPem(socksPortOverride)
        if (keyPem.isBlank()) {
            logs.append("TunnelBear", LogLevel.WARN, "TunnelBear mTLS PrivateKey.key missing and could not be downloaded")
            return server
        }
        logs.append("TunnelBear", LogLevel.INFO, "Auto-fetched official TunnelBear PrivateKey.key for mTLS")
        val updatedList = listTunnelBearServers().map {
            if (it.certPem.isNotBlank() && it.keyPem.isBlank()) it.copy(keyPem = keyPem) else it
        }
        if (updatedList.isNotEmpty()) {
            runCatching { saveTunnelBearServers(updatedList) }
        }
        return server.copy(keyPem = keyPem)
    }

    suspend fun verifyTunnelBearCredentials(
        email: String,
        password: String,
        appSettings: AppSettings = AppSettings(),
        activeTunnelSocksPort: Int? = null,
    ): Result<String> = withContext(Dispatchers.IO) {
        val sbBin = File(nativeDir, "libpnisingbox.so")
        if (!sbBin.exists()) {
            return@withContext Result.failure(IllegalStateException("هسته libpnisingbox.so یافت نشد."))
        }
        val servers = listTunnelBearServers()
        if (servers.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("ابتدا بسته سرورهای رسمی TunnelBear را دانلود یا ایمپورت کنید تا صحت ایمیل و رمز با سرور واقعی بررسی شود."),
            )
        }
        val chosen = servers.firstOrNull { it.id == appSettings.tunnelBearServerId }
            ?: if (appSettings.tunnelBearCountry.isNotBlank() && !appSettings.tunnelBearCountry.equals("AUTO", ignoreCase = true)) {
                servers.firstOrNull { it.countryCode.equals(appSettings.tunnelBearCountry, ignoreCase = true) }
            } else {
                null
            }
            ?: servers.firstOrNull { it.countryCode.equals("DE", ignoreCase = true) }
            ?: servers.firstOrNull { it.countryCode.equals("NL", ignoreCase = true) }
            ?: servers.first()

        val stateDir = tunnelBearStateDir()
        val verifyCfg = File(stateDir, "tunnelbear-verify.json")
        val caFile = File(stateDir, "verify-ca.pem").apply {
            if (chosen.caPem.isNotBlank()) { writeText(chosen.caPem, Charsets.UTF_8); setPrivateFileMode(this) } else delete()
        }
        val certFile = File(stateDir, "verify-client.crt").apply {
            if (chosen.certPem.isNotBlank()) { writeText(chosen.certPem, Charsets.UTF_8); setPrivateFileMode(this) } else delete()
        }
        val keyFile = File(stateDir, "verify-client.key").apply {
            if (chosen.keyPem.isNotBlank()) { writeText(chosen.keyPem, Charsets.UTF_8); setPrivateFileMode(this) } else delete()
        }

        return@withContext tunnelBearVerifyMutex.withLock {
            val verifyPort = 10896
            val tempBridgePort = 10897
            val tempWarpCtrlPort = 19897
            var tempWarpProc: Process? = null
            var tempOrProc: Process? = null
            var tempOrXrayProc: Process? = null
            var verifyProc: Process? = null
            val tempOrCfg = File(stateDir, "tunnelbear-verify-openrung-xray.json")
            try {
                var upstreamPort: Int? = activeTunnelSocksPort?.takeIf { it in 1024..65535 }
                // Active tunnel may be TCP-only (OpenRung/MHR/Xray); only enable UDP when we spawn our own WARP MASQUE bridge.
                var upstreamSupportsUdp = false
                val mode = appSettings.tunnelBearTransportMode.trim().lowercase()
                if (upstreamPort == null && mode == "openrung") {
                    val orBin = File(nativeDir, "libopenrung.so")
                    val xrBin = File(nativeDir, "libxray.so")
                    if (!orBin.exists() || !xrBin.exists()) {
                        return@withLock Result.failure(
                            IllegalStateException("OpenRung bridge binaries (libopenrung.so / libxray.so) are missing for TunnelBear verification."),
                        )
                    }
                    runCatching { tempOrCfg.delete() }
                    val orStateDir = File(context.filesDir, "openrung").apply { mkdirs() }
                    val orProc = ProcessBuilder(
                        ChainBridgeArgBuilder.buildOpenRungBridgeArgs(
                            binPath = orBin.absolutePath,
                            stateDir = orStateDir.absolutePath,
                            xrayConfigPath = tempOrCfg.absolutePath,
                            socksPort = tempBridgePort,
                            settings = appSettings.chainBridgeSettings,
                        ),
                    ).withGoMemoryLimits(64).directory(orStateDir).redirectErrorStream(true).apply {
                        environment()["LD_LIBRARY_PATH"] = nativeDir
                    }.start()
                    tempOrProc = orProc
                    val orReader = orProc.inputStream.bufferedReader()
                    var orReady = false
                    var orWss = false
                    val orDeadline = System.currentTimeMillis() + 25_000L
                    while (System.currentTimeMillis() < orDeadline) {
                        val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                        val t = ln.trim()
                        if (t.startsWith("{") && t.endsWith("}")) {
                            if (t.contains("\"status\":\"ready\"") || t.contains("\"status\": \"ready\"")) {
                                orReady = true
                                orWss = t.contains("\"transport\":\"wss\"", ignoreCase = true) ||
                                    t.contains("\"transport\": \"wss\"", ignoreCase = true)
                                break
                            } else if (t.contains("\"status\":\"error\"") || t.contains("\"status\": \"error\"")) {
                                break
                            }
                        }
                    }
                    if (!orWss) {
                        runCatching { orReader.close() }
                        destroyProcessSafely(orProc)
                        tempOrProc = null
                    }
                    if (!orReady || !tempOrCfg.exists()) {
                        return@withLock Result.failure(
                            IllegalStateException("OpenRung Hop 1 failed during TunnelBear verification (refusing unproxied direct fallback)."),
                        )
                    }
                    val xrProc = ProcessBuilder(listOf(xrBin.absolutePath, "run", "-c", tempOrCfg.absolutePath)).withGoMemoryLimits(64)
                        .directory(orStateDir)
                        .redirectErrorStream(true)
                        .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                        .start()
                    tempOrXrayProc = xrProc
                    val xrDeadline = System.currentTimeMillis() + 10_000L
                    var xrReady = false
                    while (System.currentTimeMillis() < xrDeadline && isProcessAlive(xrProc)) {
                        if (runCatching { Socket().use { it.connect(InetSocketAddress("127.0.0.1", tempBridgePort), 250) }; true }.getOrDefault(false)) {
                            xrReady = true
                            break
                        }
                        delay(200L)
                    }
                    if (!xrReady) {
                        return@withLock Result.failure(
                            IllegalStateException("OpenRung Xray SOCKS5 bridge did not become ready for TunnelBear verification."),
                        )
                    }
                    upstreamPort = tempBridgePort
                    upstreamSupportsUdp = false
                } else if (upstreamPort == null && mode != "direct") {
                    val warpBin = File(nativeDir, "libpnifoxcore.so")
                    if (!warpBin.exists()) {
                        return@withLock Result.failure(
                            IllegalStateException("WARP bridge binary (libpnifoxcore.so) is missing for TunnelBear verification."),
                        )
                    }
                    val warpIdentity = File(stateDir, "warp-masque-id.json")
                    val cToken = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.generateControlToken()
                    val wp = runCatching {
                        ProcessBuilder(
                            ChainBridgeArgBuilder.buildWarpBridgeArgs(
                                binPath = warpBin.absolutePath,
                                bindPort = tempBridgePort,
                                controlPort = tempWarpCtrlPort,
                                identityPath = warpIdentity.absolutePath,
                                settings = appSettings.chainBridgeSettings,
                            ),
                        ).withGoMemoryLimits(64).directory(stateDir).redirectErrorStream(true).apply {
                            environment()["LD_LIBRARY_PATH"] = nativeDir
                            environment()["PNIFOX_CONTROL_TOKEN"] = cToken
                        }.start()
                    }.getOrNull()
                    if (wp == null) {
                        return@withLock Result.failure(
                            IllegalStateException("Failed to start WARP Hop 1 bridge for TunnelBear verification."),
                        )
                    }
                    tempWarpProc = wp
                    val warpActive = AtomicBoolean(false)
                    val pump = scope.launch {
                        runCatching {
                            wp.inputStream.bufferedReader().forEachLine { ln ->
                                if (isWarpBridgeActiveLine(ln)) warpActive.set(true)
                            }
                        }
                    }
                    val ok = awaitWarpBridgeReady("TunnelBear-VerifyWARP", wp, tempBridgePort, warpActive, timeoutMs = 18_000L)
                    pump.cancel()
                    if (ok) {
                        delay(400L)
                        upstreamPort = tempBridgePort
                        upstreamSupportsUdp = true
                    } else {
                        destroyProcessSafely(wp)
                        tempWarpProc = null
                        return@withLock Result.failure(
                            IllegalStateException("WARP Hop 1 bridge failed during TunnelBear verification (refusing unproxied direct fallback)."),
                        )
                    }
                }

                val effectiveChosen = ensureTunnelBearServerKey(chosen, upstreamPort)
                if (effectiveChosen.keyPem.isNotBlank() && !keyFile.exists()) {
                    runCatching { keyFile.createNewFile() }
                    setPrivateFileMode(keyFile)
                    keyFile.writeText(effectiveChosen.keyPem, Charsets.UTF_8)
                    setPrivateFileMode(keyFile)
                }
                // Only run direct DoH pre-resolution when unchained (direct mode).
                val preResolvedIp = if (upstreamPort == null) {
                    DnsWireCodec.resolveCleanIpv4Direct(effectiveChosen.host, timeoutMs = 2500)
                } else {
                    null
                }
                val cfgJson = OpenVpnConfigBuilder.buildSingBoxOpenVpnConfig(
                    server = effectiveChosen,
                    username = email,
                    password = password,
                    localSocksPort = verifyPort,
                    allowLan = false,
                    httpProxyPort = 0,
                    upstreamSocksPort = upstreamPort,
                    protocolOverride = appSettings.tunnelBearProtocolOverride,
                    caPath = if (caFile.exists()) caFile.absolutePath else "",
                    clientCertPath = if (certFile.exists()) certFile.absolutePath else "",
                    clientKeyPath = if (keyFile.exists()) keyFile.absolutePath else "",
                    resolvedServerIp = preResolvedIp,
                    upstreamSupportsUdp = upstreamSupportsUdp,
                    dnsServerIp = appSettings.effectiveDnsIpFor(ActiveSectionEngine.TUNNELBEAR),
                    ipv6Enabled = appSettings.ipv6Enabled,
                )
                runCatching { verifyCfg.createNewFile() }
                setPrivateFileMode(verifyCfg)
                verifyCfg.writeText(cfgJson, Charsets.UTF_8)
                setPrivateFileMode(verifyCfg)

                val proc = ProcessBuilder(listOf(sbBin.absolutePath, "-mode", "singbox", "-config", verifyCfg.absolutePath)).withGoMemoryLimits(64)
                    .directory(stateDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                    .start()
                verifyProc = proc

                val authFailed = AtomicBoolean(false)
                val fatalErr = AtomicReference("")
                val logReaderJob = scope.launch {
                    runCatching {
                        proc.inputStream.bufferedReader().forEachLine { line ->
                            val low = line.lowercase()
                            if (low.contains("auth_failed") || low.contains("authentication failed") || low.contains("bad credentials")) {
                                authFailed.set(true)
                                fatalErr.set(line)
                            } else if (low.contains("certificate verify failed") || low.contains("tls error") || low.contains("fatal")) {
                                fatalErr.compareAndSet("", line)
                            }
                        }
                    }
                }

                val deadline = System.currentTimeMillis() + 20_000L
                delay(1_800L)
                var verifiedOk = false
                while (System.currentTimeMillis() < deadline && isProcessAlive(proc)) {
                    if (authFailed.get()) break
                    val httpOk = runCatching {
                        RealDelaySocketProber.openSocks5TcpTunnel(
                            socksHost = "127.0.0.1",
                            socksPort = verifyPort,
                            targetHost = "1.1.1.1",
                            targetPort = 80,
                            timeoutMs = 2200,
                        ).use { sock ->
                            sock.soTimeout = 2200
                            sock.getOutputStream().write("GET / HTTP/1.1\r\nHost: 1.1.1.1\r\nConnection: close\r\n\r\n".toByteArray())
                            sock.getOutputStream().flush()
                            val buf = ByteArray(64)
                            val n = sock.getInputStream().read(buf)
                            n > 0 && String(buf, 0, n, Charsets.ISO_8859_1).startsWith("HTTP/")
                        }
                    }.getOrDefault(false)
                    if (httpOk) {
                        verifiedOk = true
                        break
                    }
                    delay(1_200L)
                }
                logReaderJob.cancel()

                when {
                    authFailed.get() -> Result.failure(
                        IllegalArgumentException("ایمیل یا رمز عبور توسط سرور TunnelBear رد شد (AUTH_FAILED) — اکانت فیک یا اشتباه ذخیره نشد!"),
                    )
                    verifiedOk -> Result.success("اکانت با موفقیت توسط سرور TunnelBear (${chosen.name}) تایید و ذخیره شد!")
                    else -> {
                        val detail = fatalErr.get().trim().take(180)
                        val suffix = if (detail.isNotBlank()) " ($detail)" else ""
                        Result.failure(
                            IllegalStateException("سرور TunnelBear برای تایید اکانت در دسترس نبود یا دست‌دهی کامل نشد$suffix. اگر فیلتر است ابتدا با رفع فیلتر وصل شوید یا حالت OpenRung/WARP را انتخاب کنید و دوباره بزنید."),
                        )
                    }
                }
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                verifyProc?.let { runCatching { destroyProcessSafely(it) } }
                tempOrXrayProc?.let { runCatching { destroyProcessSafely(it) } }
                tempOrProc?.let { runCatching { destroyProcessSafely(it) } }
                tempWarpProc?.let { runCatching { destroyProcessSafely(it) } }
                runCatching { verifyCfg.delete() }
                runCatching { tempOrCfg.delete() }
                runCatching { caFile.delete() }
                runCatching { certFile.delete() }
                runCatching { keyFile.delete() }
            }
        }
    }

    suspend fun startTunnelBearDaemon(
        appSettings: AppSettings = AppSettings(),
        localSocksPort: Int = 10820,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        lastTunnelBearSnapshot = null
        val sbBin = File(nativeDir, "libpnisingbox.so")
        if (!sbBin.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libpnisingbox.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libpnisingbox.so",
                buildHint = "Rebuild Android binaries with scripts/build-cores.sh (with_openvpn enabled)",
            )
        }
        val servers = listTunnelBearServers()
        if (servers.isEmpty()) {
            return@withContext ConnectionError.ProcessExited(
                exitCode = -1,
                lastLogLine = "No OpenVPN / TunnelBear config imported",
                reasonEn = "Import TunnelBear openvpn.zip or a .ovpn file first inside the TunnelBear tab.",
                reasonFa = "ابتدا داخل بخش تانل‌بیر، بسته رسمی openvpn.zip یا فایل .ovpn را دانلود یا ایمپورت کنید.",
            )
        }
        val (email, password) = loadTunnelBearCredentials()
        if (email.isBlank() || password.isBlank()) {
            return@withContext ConnectionError.ProcessExited(
                exitCode = -1,
                lastLogLine = "Missing TunnelBear email/password",
                reasonEn = "Enter and save your TunnelBear email and password inside the TunnelBear tab first.",
                reasonFa = "ابتدا ایمیل و رمز اکانت TunnelBear را در بخش تانل‌بیر وارد و ذخیره کنید.",
            )
        }

        val chosen = servers.firstOrNull { it.id == appSettings.tunnelBearServerId }
            ?: if (appSettings.tunnelBearCountry.isNotBlank() && !appSettings.tunnelBearCountry.equals("AUTO", ignoreCase = true)) {
                servers.firstOrNull { it.countryCode.equals(appSettings.tunnelBearCountry, ignoreCase = true) }
            } else {
                null
            }
            ?: servers.firstOrNull { it.countryCode.equals("DE", ignoreCase = true) }
            ?: servers.firstOrNull { it.countryCode.equals("NL", ignoreCase = true) }
            ?: servers.first()

        val mode = when (appSettings.tunnelBearTransportMode.trim().lowercase()) {
            "direct" -> "direct"
            "warp" -> "warp"
            else -> "openrung"
        }

        val stateDir = tunnelBearStateDir()
        val cfgFile = File(stateDir, "tunnelbear-singbox.json")
        runCatching { if (cfgFile.exists()) cfgFile.delete() }

        var upstreamPort: Int? = null
        if (mode == "warp") {
            val warpBin = File(nativeDir, "libpnifoxcore.so")
            if (!warpBin.exists()) {
                return@withContext ConnectionError.MissingBinary(
                    binaryName = "libpnifoxcore.so",
                    expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libpnifoxcore.so",
                    buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
                )
            }
            val warpPort = 10872
            val warpCtrlPort = 19872
            val warpIdentity = File(stateDir, "warp-masque-id.json")
            onStageUpdate(
                "Starting Hop 1: WARP MASQUE for TunnelBear...",
                "راه‌اندازی لایه اول: تونل WARP MASQUE برای تانل‌بیر...",
            )
            val cToken = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.generateControlToken()
            val warpProc = runCatching {
                ProcessBuilder(
                    ChainBridgeArgBuilder.buildWarpBridgeArgs(
                        binPath = warpBin.absolutePath,
                        bindPort = warpPort,
                        controlPort = warpCtrlPort,
                        identityPath = warpIdentity.absolutePath,
                        settings = appSettings.chainBridgeSettings,
                    ),
                ).withGoMemoryLimits(64).directory(stateDir).redirectErrorStream(true).apply {
                    environment()["LD_LIBRARY_PATH"] = nativeDir
                    environment()["PNIFOX_CONTROL_TOKEN"] = cToken
                }.start()
            }.getOrElse { err ->
                stopAll()
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start WARP MASQUE")
            }
            secondaryProcess = warpProc
            val tbWarpActive = java.util.concurrent.atomic.AtomicBoolean(false)
            secondaryOutputPumpJob = pumpProcessOutput("TunnelBear-WARP", warpProc, AtomicReference("")) { line ->
                if (isWarpBridgeActiveLine(line)) tbWarpActive.set(true)
            }
            val ready = awaitWarpBridgeReady("TunnelBear-WARP", warpProc, warpPort, tbWarpActive, timeoutMs = 28_000L)
            if (!ready) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("WARP MASQUE Hop 1 did not become ready for TunnelBear")
            }
            delay(600L)
            upstreamPort = warpPort
        } else if (mode == "openrung") {
            val openRungBin = File(nativeDir, "libopenrung.so")
            val xrayBin = File(nativeDir, "libxray.so")
            if (!openRungBin.exists() || !xrayBin.exists()) {
                return@withContext ConnectionError.MissingBinary(
                    binaryName = if (!openRungBin.exists()) "libopenrung.so" else "libxray.so",
                    expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/${if (!openRungBin.exists()) "libopenrung.so" else "libxray.so"}",
                    buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
                )
            }
            val openRungPort = 10874
            val startGen = stopLifecycleGen.get()
            ensureLocalPortFree(openRungPort, "TunnelBear-OR")
            val orStateDir = File(context.filesDir, "openrung").apply { mkdirs() }
            val orCfgFile = File(orStateDir, "tunnelbear-openrung-xray.json")
            runCatching { if (orCfgFile.exists()) orCfgFile.delete() }
            onStageUpdate(
                "Starting Hop 1: OpenRung relay for TunnelBear...",
                "راه‌اندازی لایه اول: رله OpenRung برای تانل‌بیر...",
            )
            val orProc = runCatching {
                ProcessBuilder(
                    ChainBridgeArgBuilder.buildOpenRungBridgeArgs(
                        binPath = openRungBin.absolutePath,
                        stateDir = orStateDir.absolutePath,
                        xrayConfigPath = orCfgFile.absolutePath,
                        socksPort = openRungPort,
                        settings = appSettings.chainBridgeSettings,
                    ),
                ).withGoMemoryLimits(64).directory(orStateDir).redirectErrorStream(true).apply { environment()["LD_LIBRARY_PATH"] = nativeDir }.start()
            }.getOrElse { err ->
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start libopenrung.so")
            }
            val orReader = orProc.inputStream.bufferedReader()
            var orReady = false
            var orWss = false
            val orDeadline = System.currentTimeMillis() + 30_000L
            val orWatch = scope.launch {
                while (System.currentTimeMillis() < orDeadline + 2_000L && isProcessAlive(orProc)) {
                    if (stopLifecycleGen.get() != startGen) {
                        destroyProcessSafely(orProc)
                        break
                    }
                    delay(200L)
                }
                if (isProcessAlive(orProc)) destroyProcessSafely(orProc)
            }
            try {
                while (stopLifecycleGen.get() == startGen && System.currentTimeMillis() < orDeadline) {
                    val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                    val t = ln.trim()
                    if (t.isEmpty()) continue
                    logs.append("TunnelBear-OR", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(t)))
                    if (t.startsWith("{") && t.endsWith("}")) {
                        val obj = runCatching { org.json.JSONObject(t) }.getOrNull()
                        val st = obj?.optString("status").orEmpty().lowercase()
                        if (st == "ready") {
                            orReady = true
                            orWss = obj?.optString("transport").orEmpty().equals("wss", ignoreCase = true)
                            break
                        } else if (st == "error") {
                            break
                        }
                    }
                }
            } finally {
                orWatch.cancel()
            }
            if (stopLifecycleGen.get() != startGen || !orReady || !orCfgFile.exists()) {
                runCatching { orReader.close() }
                terminateProcessGracefully(orProc)
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("OpenRung Hop 1 failed for TunnelBear")
            }
            setPrivateFileMode(orCfgFile)
            if (orWss) {
                extraDnsttProcesses.add(orProc)
                extraPumpJobs.add(scope.launch {
                    runCatching {
                        orReader.use { r ->
                            while (isActive) {
                                val ln = r.readLine() ?: break
                                if (ln.isNotBlank()) logs.append("TunnelBear-OR-WSS", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(ln)))
                            }
                        }
                    }
                })
            } else {
                runCatching { orReader.close() }
                waitForCompat(orProc, 2_000L)
                if (isProcessAlive(orProc)) terminateProcessGracefully(orProc)
            }
            if (stopLifecycleGen.get() != startGen) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("Cancelled")
            }
            val orXrayProc = runCatching {
                ProcessBuilder(listOf(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath)).withGoMemoryLimits(96)
                    .directory(orStateDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                    .start()
            }.getOrElse { err ->
                stopAll()
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start libxray.so")
            }
            extraDnsttProcesses.add(orXrayProc)
            extraPumpJobs.add(scope.launch {
                runCatching {
                    orXrayProc.inputStream.bufferedReader().use { xrReader ->
                        while (isActive) {
                            val ln = xrReader.readLine() ?: break
                            if (ln.isNotBlank()) logs.append("TunnelBear-OR-Xray", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(ln)))
                        }
                    }
                }
            })
            val xrDeadline = System.currentTimeMillis() + 12_000L
            var xrReady = false
            while (stopLifecycleGen.get() == startGen && System.currentTimeMillis() < xrDeadline && isProcessAlive(orXrayProc)) {
                val ok = runCatching {
                    Socket().use { sock ->
                        sock.soTimeout = 400
                        sock.connect(InetSocketAddress("127.0.0.1", openRungPort), 300)
                        sock.getOutputStream().write(byteArrayOf(0x05, 0x01, 0x00))
                        sock.getOutputStream().flush()
                        val resp = ByteArray(2)
                        sock.getInputStream().read(resp) == 2 && resp[0] == 0x05.toByte()
                    }
                }.getOrDefault(false)
                if (ok) {
                    xrReady = true
                    break
                }
                delay(250L)
            }
            if (stopLifecycleGen.get() != startGen || !xrReady) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("OpenRung Xray SOCKS5 did not start for TunnelBear")
            }
            upstreamPort = openRungPort
        }

        val effectiveChosen = ensureTunnelBearServerKey(chosen, upstreamPort)
        val caFile = File(stateDir, "ca.pem").apply {
            if (effectiveChosen.caPem.isNotBlank()) { writeText(effectiveChosen.caPem, Charsets.UTF_8); setPrivateFileMode(this) }
            else delete()
        }
        val certFile = File(stateDir, "client.crt").apply {
            if (effectiveChosen.certPem.isNotBlank()) { writeText(effectiveChosen.certPem, Charsets.UTF_8); setPrivateFileMode(this) }
            else delete()
        }
        val keyFile = File(stateDir, "client.key").apply {
            if (effectiveChosen.keyPem.isNotBlank()) { writeText(effectiveChosen.keyPem, Charsets.UTF_8); setPrivateFileMode(this) }
            else delete()
        }
        if (certFile.exists() && keyFile.exists()) {
            logs.append("TunnelBear", LogLevel.INFO, "OpenVPN mTLS client cert + PrivateKey.key ready")
        }

        // Only pre-resolve via direct DoH/DoT in direct mode; in warp/openrung keep DNS inside Hop 1.
        val preResolvedIp = if (mode == "direct") {
            val resolved = DnsWireCodec.resolveCleanIpv4Direct(effectiveChosen.host, timeoutMs = 2500)
            if (!resolved.isNullOrBlank() && resolved != effectiveChosen.host) {
                logs.append("TunnelBear", LogLevel.INFO, "Pre-resolved ${effectiveChosen.host} -> $resolved via encrypted DoH/DoT (bypassing ISP DNS reset)")
            }
            resolved
        } else {
            null
        }
        val cfgJson = OpenVpnConfigBuilder.buildSingBoxOpenVpnConfig(
            server = effectiveChosen,
            username = email,
            password = password,
            localSocksPort = localSocksPort,
            allowLan = appSettings.allowLan,
            httpProxyPort = appSettings.httpProxyPort,
            upstreamSocksPort = upstreamPort,
            protocolOverride = appSettings.tunnelBearProtocolOverride,
            caPath = if (caFile.exists()) caFile.absolutePath else "",
            clientCertPath = if (certFile.exists()) certFile.absolutePath else "",
            clientKeyPath = if (keyFile.exists()) keyFile.absolutePath else "",
            resolvedServerIp = preResolvedIp,
            upstreamSupportsUdp = (mode == "warp"),
            dnsServerIp = appSettings.effectiveDnsIpFor(ActiveSectionEngine.TUNNELBEAR),
            ipv6Enabled = appSettings.ipv6Enabled,
        )
        cfgFile.writeText(cfgJson, Charsets.UTF_8)
        setPrivateFileMode(cfgFile)

        val snap = ir.pnifox.core.model.TunnelBearConnectSnapshot(
            serverName = chosen.name,
            countryCode = chosen.countryCode,
            host = chosen.host,
            port = chosen.port,
            transport = mode,
        )
        lastTunnelBearSnapshot = snap
        onStageUpdate(
            "Connecting OpenVPN (${chosen.name})...",
            "در حال اتصال OpenVPN تانل‌بیر (${chosen.name})...",
        )
        val tbNet = when {
            upstreamPort != null && mode != "warp" -> "tcp"
            appSettings.tunnelBearProtocolOverride.equals("tcp", ignoreCase = true) -> "tcp"
            appSettings.tunnelBearProtocolOverride.equals("udp", ignoreCase = true) -> "udp"
            upstreamPort != null -> "tcp"
            else -> if (chosen.proto.equals("tcp", ignoreCase = true)) "tcp" else "udp"
        }
        logs.append("TunnelBear", LogLevel.INFO, "Starting ${snap.displayEndpointLabel()} (${chosen.host}:${chosen.port}/$tbNet)")
        val authFailedRef = AtomicBoolean(false)
        val dnsBlockedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val fatalLineRef = AtomicReference("")
        val err = launchAndAwaitCoreReady(
            tag = "TunnelBear-OVPN",
            command = listOf(sbBin.absolutePath, "-mode", "singbox", "-config", cfgFile.absolutePath),
            socksPort = localSocksPort,
            timeoutMs = 20_000L,
            verifySocksReply = true,
            onStageUpdate = onStageUpdate,
            onLastLineObserved = { line ->
                val low = line.lowercase()
                if (low.contains("auth_failed") || low.contains("authentication failed") || low.contains("bad credentials")) {
                    authFailedRef.set(true)
                    fatalLineRef.set(line)
                } else if (low.contains("dns: lookup failed") && (low.contains("connection reset") || low.contains("eof"))) {
                    dnsBlockedCount.incrementAndGet()
                    fatalLineRef.compareAndSet("", line)
                } else if (low.contains("certificate verify failed") || low.contains("tls error") || low.contains("fatal")) {
                    fatalLineRef.compareAndSet("", line)
                }
            },
        )
        if (err != null) {
            runCatching { cfgFile.delete() }
            stopAll()
            return@withContext err
        }

        // Wait until OpenVPN endpoint actually finishes TLS handshake & auth (never fake-connect on "endpoint is not ready yet")
        onStageUpdate(
            "Waiting for OpenVPN TLS handshake & auth (${chosen.name})...",
            "در حال انجام دست‌دهی OpenVPN و تایید اکانت تانل‌بیر (${chosen.name})...",
        )
        delay(2_000L) // Allow initial OpenVPN TLS handshake before first probe to avoid endpoint-not-ready log spam
        val readyDeadline = System.currentTimeMillis() + 33_000L
        var ovpnLive = false
        while (System.currentTimeMillis() < readyDeadline && isPrimaryDaemonAlive()) {
            if (authFailedRef.get()) {
                runCatching { cfgFile.delete() }
                stopAll()
                return@withContext ConnectionError.ProcessExited(
                    exitCode = -1,
                    lastLogLine = fatalLineRef.get().ifBlank { "AUTH_FAILED" },
                    reasonEn = "TunnelBear rejected your OpenVPN login (AUTH_FAILED). Check email/password, verify your email, and ensure your TunnelBear plan allows OpenVPN.",
                    reasonFa = "ورود OpenVPN توسط سرور TunnelBear رد شد (AUTH_FAILED). ایمیل/رمز (غیر از ورود مستقیم گوگل)، تایید ایمیل و پشتیبانی پلن اکانت از OpenVPN را بررسی کنید.",
                )
            }
            if (dnsBlockedCount.get() >= 3) {
                runCatching { cfgFile.delete() }
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout(
                    reasonEn = "Your ISP is resetting DoH DNS lookups for ${chosen.host}. Switch TunnelBear connection mode to WARP or OpenRung.",
                    reasonFa = "اینترنت شما درخواست‌های DoH برای ${chosen.host} را ریست می‌کند. حالت اتصال تانل‌بیر را روی زنجیره WARP یا OpenRung بگذارید.",
                )
            }
            val httpOk = runCatching {
                RealDelaySocketProber.openSocks5TcpTunnel(
                    socksHost = "127.0.0.1",
                    socksPort = localSocksPort,
                    targetHost = "1.1.1.1",
                    targetPort = 80,
                    timeoutMs = 2500,
                ).use { sock ->
                    sock.soTimeout = 2500
                    sock.getOutputStream().write("GET / HTTP/1.1\r\nHost: 1.1.1.1\r\nConnection: close\r\n\r\n".toByteArray())
                    sock.getOutputStream().flush()
                    val buf = ByteArray(64)
                    val n = sock.getInputStream().read(buf)
                    n > 0 && String(buf, 0, n, Charsets.ISO_8859_1).startsWith("HTTP/")
                }
            }.getOrDefault(false)
            if (httpOk) {
                ovpnLive = true
                logs.append("TunnelBear", LogLevel.INFO, "OpenVPN data plane verified live via HTTP 1.1.1.1:80 (${chosen.name})")
                break
            }
            delay(1_500L)
        }
        if (authFailedRef.get()) {
            runCatching { cfgFile.delete() }
            stopAll()
            return@withContext ConnectionError.ProcessExited(
                exitCode = -1,
                lastLogLine = fatalLineRef.get().ifBlank { "AUTH_FAILED" },
                reasonEn = "TunnelBear rejected your OpenVPN login (AUTH_FAILED). Check email/password, verify your email, and ensure your TunnelBear plan allows OpenVPN.",
                reasonFa = "ورود OpenVPN توسط سرور TunnelBear رد شد (AUTH_FAILED). ایمیل/رمز (غیر از ورود مستقیم گوگل)، تایید ایمیل و پشتیبانی پلن اکانت از OpenVPN را بررسی کنید.",
            )
        }
        if (!ovpnLive) {
            val detail = fatalLineRef.get().ifBlank { "endpoint did not become ready within 35s" }
            runCatching { cfgFile.delete() }
            stopAll()
            return@withContext ConnectionError.HandshakeTimeout(
                reasonEn = "OpenVPN handshake timed out on ${chosen.name} ($detail). Try OpenRung / WARP mode or another country.",
                reasonFa = "دست‌دهی OpenVPN با سرور ${chosen.name} کامل نشد ($detail). حالت OpenRung یا WARP یا کشور دیگری مثل هلند/آمریکا را امتحان کنید.",
            )
        }
        null
    }

    suspend fun startProtonDaemon(
        appSettings: AppSettings = AppSettings(),
        localSocksPort: Int = 10820,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        lastProtonSnapshot = null
        val bridgeBin = File(nativeDir, "libprotonbridge.so")
        if (!bridgeBin.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libprotonbridge.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libprotonbridge.so",
                buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
            )
        }
        val sbBin = File(nativeDir, "libpnisingbox.so")
        if (!sbBin.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libpnisingbox.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libpnisingbox.so",
                buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
            )
        }

        val mode = AppSettings.normalizeProtonTransportMode(appSettings.protonTransportMode)
        val protonProto = appSettings.effectiveProtonProtocol()
        val protonChain = appSettings.effectiveProtonChain()

        val stateDir = protonStateDir()
        val cfgFile = File(stateDir, "proton-singbox.json")
        runCatching { if (cfgFile.exists()) cfgFile.delete() }

        val warpPort = 10862
        val warpCtrlPort = 19862
        val openRungPort = 10864
        if (protonChain == "warp") {
            ensureLocalPortFree(warpPort, "Proton-WARP")
            ensureLocalPortFree(warpCtrlPort, "Proton-WARP-Ctrl")
        } else if (protonChain == "openrung") {
            ensureLocalPortFree(openRungPort, "Proton-OpenRung")
        }
        var upstreamSocksPort = 0
        var dialProxyUrl = ""

        if (protonChain == "warp") {
            val warpBin = File(nativeDir, "libpnifoxcore.so")
            if (!warpBin.exists()) {
                return@withContext ConnectionError.MissingBinary(
                    binaryName = "libpnifoxcore.so",
                    expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libpnifoxcore.so",
                    buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
                )
            }
            val warpIdentity = File(stateDir, "warp-masque-id.json")
            onStageUpdate(
                "Starting Hop 1: WARP MASQUE UDP tunnel...",
                "در حال راه‌اندازی لایه اول: تونل WARP MASQUE UDP...",
            )
            val warpCmd = ChainBridgeArgBuilder.buildWarpBridgeArgs(
                binPath = warpBin.absolutePath,
                bindPort = warpPort,
                controlPort = warpCtrlPort,
                identityPath = warpIdentity.absolutePath,
                settings = appSettings.chainBridgeSettings,
            )
            val cToken = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.generateControlToken()
            val warpProc = runCatching {
                ProcessBuilder(warpCmd).withGoMemoryLimits(64)
                    .directory(stateDir)
                    .redirectErrorStream(true)
                    .apply {
                        environment()["LD_LIBRARY_PATH"] = nativeDir
                        environment()["PNIFOX_CONTROL_TOKEN"] = cToken
                    }
                    .start()
            }.getOrElse { err ->
                stopAll()
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start WARP MASQUE")
            }
            secondaryProcess = warpProc
            secondaryOutputPumpJob?.cancel()
            val protonWarpActive = java.util.concurrent.atomic.AtomicBoolean(false)
            secondaryOutputPumpJob = pumpProcessOutput("Proton-WARP", warpProc, AtomicReference("")) { line ->
                if (isWarpBridgeActiveLine(line)) protonWarpActive.set(true)
            }
            val warpReady = awaitWarpBridgeReady("Proton-WARP", warpProc, warpPort, protonWarpActive, timeoutMs = 28_000L)
            if (!warpReady) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("WARP MASQUE Hop 1 did not become ready on 127.0.0.1:$warpPort")
            }
            delay(800L)
            upstreamSocksPort = warpPort
            if (protonProto == "stealth") {
                dialProxyUrl = "socks5://127.0.0.1:$warpPort"
            }
        } else if (protonChain == "openrung") {
            val openRungBin = File(nativeDir, "libopenrung.so")
            val xrayBin = File(nativeDir, "libxray.so")
            if (!openRungBin.exists() || !xrayBin.exists()) {
                return@withContext ConnectionError.MissingBinary(
                    binaryName = if (!openRungBin.exists()) "libopenrung.so" else "libxray.so",
                    expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/${if (!openRungBin.exists()) "libopenrung.so" else "libxray.so"}",
                    buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
                )
            }
            val startGen = stopLifecycleGen.get()
            ensureLocalPortFree(openRungPort, "Proton-OpenRung")
            val orStateDir = File(context.filesDir, "openrung").apply { mkdirs() }
            val orCfgFile = File(orStateDir, "proton-openrung-xray.json")
            runCatching { if (orCfgFile.exists()) orCfgFile.delete() }
            onStageUpdate(
                "Starting Hop 1: OpenRung relay for Proton...",
                "در حال راه‌اندازی لایه اول: رله OpenRung برای پروتون...",
            )
            val orProc = runCatching {
                ProcessBuilder(
                    ChainBridgeArgBuilder.buildOpenRungBridgeArgs(
                        binPath = openRungBin.absolutePath,
                        stateDir = orStateDir.absolutePath,
                        xrayConfigPath = orCfgFile.absolutePath,
                        socksPort = openRungPort,
                        settings = appSettings.chainBridgeSettings,
                    ),
                ).withGoMemoryLimits(64).directory(orStateDir).redirectErrorStream(true).apply { environment()["LD_LIBRARY_PATH"] = nativeDir }.start()
            }.getOrElse { err ->
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start libopenrung.so")
            }
            val orReader = orProc.inputStream.bufferedReader()
            var orReady = false
            var orWss = false
            val orDeadline = System.currentTimeMillis() + 30_000L
            val orReadWatchdog = scope.launch {
                while (System.currentTimeMillis() < orDeadline + 2_000L && isProcessAlive(orProc)) {
                    if (stopLifecycleGen.get() != startGen) {
                        destroyProcessSafely(orProc)
                        break
                    }
                    delay(200L)
                }
                if (isProcessAlive(orProc)) destroyProcessSafely(orProc)
            }
            try {
                while (stopLifecycleGen.get() == startGen && System.currentTimeMillis() < orDeadline) {
                    val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                    val t = ln.trim()
                    if (t.isEmpty()) continue
                    logs.append("Proton-OpenRung", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(t)))
                    if (t.startsWith("{") && t.endsWith("}")) {
                        val obj = runCatching { org.json.JSONObject(t) }.getOrNull()
                        val st = obj?.optString("status").orEmpty().lowercase()
                        if (st == "ready") {
                            orReady = true
                            orWss = obj?.optString("transport").orEmpty().equals("wss", ignoreCase = true)
                            break
                        } else if (st == "error") {
                            break
                        }
                    }
                }
            } finally {
                orReadWatchdog.cancel()
            }
            if (stopLifecycleGen.get() != startGen || !orReady || !orCfgFile.exists()) {
                runCatching { orReader.close() }
                terminateProcessGracefully(orProc)
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("OpenRung Hop 1 failed for Proton Stealth")
            }
            setPrivateFileMode(orCfgFile)
            if (orWss) {
                extraDnsttProcesses.add(orProc)
                extraPumpJobs.add(scope.launch {
                    runCatching {
                        orReader.use { r ->
                            while (isActive) {
                                val ln = r.readLine() ?: break
                                if (ln.isNotBlank()) logs.append("Proton-OpenRung-WSS", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(ln)))
                            }
                        }
                    }
                })
            } else {
                runCatching { orReader.close() }
                waitForCompat(orProc, 2_000L)
                if (isProcessAlive(orProc)) terminateProcessGracefully(orProc)
            }
            if (stopLifecycleGen.get() != startGen) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("Cancelled")
            }
            val orXrayProc = runCatching {
                ProcessBuilder(listOf(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath)).withGoMemoryLimits(96)
                    .directory(orStateDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                    .start()
            }.getOrElse { err ->
                stopAll()
                return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to start libxray.so")
            }
            extraDnsttProcesses.add(orXrayProc)
            extraPumpJobs.add(scope.launch {
                runCatching {
                    orXrayProc.inputStream.bufferedReader().use { xrReader ->
                        while (isActive) {
                            val ln = xrReader.readLine() ?: break
                            if (ln.isNotBlank()) logs.append("Proton-OpenRung-Xray", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(ln)))
                        }
                    }
                }
            })
            val xrDeadline = System.currentTimeMillis() + 12_000L
            var xrReady = false
            while (stopLifecycleGen.get() == startGen && System.currentTimeMillis() < xrDeadline && isProcessAlive(orXrayProc)) {
                val ok = runCatching {
                    java.net.Socket().use { sock ->
                        sock.soTimeout = 400
                        sock.connect(java.net.InetSocketAddress("127.0.0.1", openRungPort), 300)
                        sock.getOutputStream().write(byteArrayOf(0x05, 0x01, 0x00))
                        sock.getOutputStream().flush()
                        val resp = ByteArray(2)
                        sock.getInputStream().read(resp) == 2 && resp[0] == 0x05.toByte()
                    }
                }.getOrDefault(false)
                if (ok) {
                    xrReady = true
                    break
                }
                delay(250L)
            }
            if (stopLifecycleGen.get() != startGen || !xrReady) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout("OpenRung Xray SOCKS5 did not start on 127.0.0.1:$openRungPort")
            }
            upstreamSocksPort = openRungPort
            if (protonProto == "stealth") {
                dialProxyUrl = "socks5://127.0.0.1:$openRungPort"
            }
        }

        val bridgeMode = when {
            protonProto == "wg" && protonChain == "direct" -> "wireguard"
            protonProto == "wg" -> "warp-wg"
            else -> "stealth"
        }
        onStageUpdate(
            if (bridgeMode == "stealth") "Racing Proton Stealth TLS 443 servers..." else "Selecting Proton WireGuard server...",
            if (bridgeMode == "stealth") "در حال اتصال به Proton Stealth (TLS 443)..." else "در حال انتخاب سرور Proton WireGuard...",
        )
        val cmd = buildList {
            add(bridgeBin.absolutePath)
            add("connect")
            add("--state-dir"); add(stateDir.absolutePath)
            add("--singbox-config"); add(cfgFile.absolutePath)
            add("--socks-port"); add(localSocksPort.toString())
            add("--mode"); add(bridgeMode)
            if (bridgeMode == "warp-wg" && upstreamSocksPort > 0) {
                add("--warp-socks-port"); add(upstreamSocksPort.toString())
            }
            if (dialProxyUrl.isNotBlank()) {
                add("--dial-proxy"); add(dialProxyUrl)
            }
            add("--singbox-schema"); add("v14")
            val c = appSettings.protonCountry.trim().uppercase()
            if (c.length == 2 && c.all { it in 'A'..'Z' } && c != "AUTO") {
                add("--country"); add(c)
            }
            val sn = appSettings.protonServerName.trim()
            if (sn.isNotBlank() && !sn.startsWith("-") && sn.none { it.isISOControl() || it.isWhitespace() }) {
                add("--server"); add(sn)
            }
        }
        val bridgeProc = runCatching {
            ProcessBuilder(cmd).withGoMemoryLimits(64)
                .directory(stateDir)
                .redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                .start()
        }.getOrElse { err ->
            stopAll()
            return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to run libprotonbridge.so")
        }

        val reader = bridgeProc.inputStream.bufferedReader()
        var jsonLine: String? = null
        val bDeadline = System.currentTimeMillis() + 30_000L
        val bridgeReadWatchdog = scope.launch {
            delay(32_000L)
            if (isProcessAlive(bridgeProc)) destroyProcessSafely(bridgeProc)
        }
        try {
            while (System.currentTimeMillis() < bDeadline) {
                val ln = runCatching { reader.readLine() }.getOrNull() ?: break
                val t = ln.trim()
                if (t.isEmpty()) continue
                logs.append("Proton", LogLevel.INFO, t)
                if (t.startsWith("{") && t.endsWith("}")) {
                    jsonLine = t
                    if (t.contains("\"status\":\"ready\"") || t.contains("\"status\": \"ready\"") ||
                        t.contains("\"status\":\"error\"") || t.contains("\"status\": \"error\"")) {
                        break
                    }
                }
            }
        } finally {
            bridgeReadWatchdog.cancel()
        }
        val obj = jsonLine?.let { runCatching { org.json.JSONObject(it) }.getOrNull() }
        if (obj == null || obj.optString("status") != "ready" || !cfgFile.exists()) {
            runCatching { reader.close() }
            terminateProcessGracefully(bridgeProc)
            stopAll()
            val errMsg = obj?.optString("error").orEmpty().ifBlank { "Proton connection failed. Check account or try Stealth via OpenRung." }
            logs.append("Proton", LogLevel.ERROR, errMsg)
            return@withContext ConnectionError.ProcessExited(-1, errMsg)
        }
        if (bridgeMode == "stealth") {
            extraDnsttProcesses.add(bridgeProc)
            extraPumpJobs.add(scope.launch {
                try {
                    while (isActive) {
                        val ln = reader.readLine() ?: break
                        if (ln.isNotBlank()) logs.append("Proton-Stealth", LogLevel.INFO, ln)
                    }
                } catch (_: Throwable) {
                } finally {
                    runCatching { reader.close() }
                }
            })
        } else {
            runCatching { reader.close() }
            waitForCompat(bridgeProc, 2_000L)
            if (isProcessAlive(bridgeProc)) terminateProcessGracefully(bridgeProc)
        }

        runCatching {
            val needsLowerMtu = protonChain != "direct"
            val protonDns = appSettings.effectiveDnsIpFor(ActiveSectionEngine.PROTON)
            val patched = ProtonConfigPatcher.patchSingBoxConfig(
                rawJson = cfgFile.readText(Charsets.UTF_8),
                isChainedOverWarp = needsLowerMtu,
                dnsServerIp = protonDns,
            )
            setPrivateFileMode(cfgFile)
            cfgFile.writeText(patched, Charsets.UTF_8)
            setPrivateFileMode(cfgFile)
            logs.append("Proton", LogLevel.INFO, "Applied Proton sing-box tuning (wgMtu=${if (needsLowerMtu) 1160 else "default"}, dns=udp://10.2.0.1:53 [in-tunnel])")
        }.onFailure { err ->
            logs.append("Proton", LogLevel.WARN, "ProtonConfigPatcher failed: ${err.message}")
            setPrivateFileMode(cfgFile)
        }

        val snap = ir.pnifox.core.model.ProtonConnectSnapshot(
            server = obj.optString("server"),
            country = obj.optString("country"),
            city = obj.optString("city"),
            entryIp = obj.optString("entry_ip"),
            transport = mode,
        )
        lastProtonSnapshot = snap
        logs.append("Proton", LogLevel.INFO, "Starting Proton WireGuard: ${snap.displayEndpointLabel()} (mode=$mode)")

        onStageUpdate(
            "Starting Proton WireGuard (${snap.server})...",
            "راه‌اندازی Proton WireGuard (${snap.server})...",
        )
        val protonErr = launchAndAwaitCoreReady(
            tag = "Proton-WG",
            command = listOf(sbBin.absolutePath, "--mode", "singbox", "--config", cfgFile.absolutePath),
            socksPort = localSocksPort,
            timeoutMs = 12_000L,
            verifySocksReply = true,
        )
        if (protonErr != null) {
            return@withContext protonErr
        }
        onStageUpdate(
            "Verifying live Proton tunnel traffic (${snap.server})...",
            "در حال تایید عبور واقعی ترافیک از پروتون (${snap.server})...",
        )
        val protonLiveMs = RealDelaySocketProber.probeHttp204ViaSocks5(
            socksHost = "127.0.0.1",
            socksPort = localSocksPort,
            timeoutMs = 10_000,
            fastSingleTarget = false,
        )
        if (protonLiveMs == null) {
            logs.append("Proton-WG", LogLevel.ERROR, "WireGuard handshake succeeded on ${snap.server} but live HTTP/204 data-plane timed out — aborting fake-connected state.")
            stopAll()
            return@withContext ConnectionError.HandshakeTimeout(
                reasonEn = "Proton server ${snap.server} completed handshake but passed no traffic. Try another country/server or switch transport mode (WARP / OpenRung / Stealth).",
                reasonFa = "سرور پروتون ${snap.server} دست‌دهی انجام داد ولی ترافیک رد نکرد. سرور/کشور دیگری انتخاب کنید یا حالت اتصال (WARP / OpenRung / Stealth) را عوض کنید.",
            )
        }
        logs.append("Proton-WG", LogLevel.INFO, "Proton live data-plane verified (${protonLiveMs}ms) on ${snap.server}")
        null
    }

    suspend fun getProtonAccountStatus(): ir.pnifox.core.model.ProtonAccountStatus = withContext(Dispatchers.IO) {
        val bridgeBin = File(nativeDir, "libprotonbridge.so")
        if (!bridgeBin.exists()) return@withContext ir.pnifox.core.model.ProtonAccountStatus()
        runCatching {
            val stateDir = protonStateDir()
            val proc = ProcessBuilder(bridgeBin.absolutePath, "status", "--state-dir", stateDir.absolutePath).withGoMemoryLimits(48)
                .directory(stateDir)
                .redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                .start()
            val statusWatchdog = scope.launch {
                delay(10_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val text = try {
                proc.inputStream.bufferedReader().readText()
            } finally {
                statusWatchdog.cancel()
                waitForCompat(proc, 8_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: return@runCatching ir.pnifox.core.model.ProtonAccountStatus()
            val o = org.json.JSONObject(jsonLine)
            val ccArr = o.optJSONArray("countries")
            val countries = buildList {
                if (ccArr != null) {
                    for (i in 0 until ccArr.length()) {
                        val c = ccArr.optString(i)
                        if (c.isNotBlank()) add(c)
                    }
                }
            }
            ir.pnifox.core.model.ProtonAccountStatus(
                loggedIn = o.optBoolean("logged_in", false),
                username = o.optString("username"),
                plan = o.optString("plan"),
                serverCount = o.optInt("server_count", 0),
                certExpiresAt = o.optString("cert_expires_at"),
                countries = countries,
            )
        }.getOrDefault(ir.pnifox.core.model.ProtonAccountStatus())
    }

    suspend fun loginProtonAccount(
        username: String,
        password: String,
        totp: String = "",
        activeSocksPort: Int = 0,
        activeSection: ir.pnifox.core.model.ActiveSectionEngine? = null,
    ): Result<ir.pnifox.core.model.ProtonAccountStatus> = withContext(Dispatchers.IO) {
        val bridgeBin = File(nativeDir, "libprotonbridge.so")
        if (!bridgeBin.exists()) return@withContext Result.failure(IllegalStateException("libprotonbridge.so not found"))
        val openRungBin = File(nativeDir, "libopenrung.so")
        val xrayBin = File(nativeDir, "libxray.so")
        val warpBin = File(nativeDir, "libpnifoxcore.so")
        val stateDir = protonStateDir()
        val loginOrCfgFile = File(File(context.filesDir, "openrung").apply { mkdirs() }, "proton-login-openrung-xray.json")
        var tempOrBridge: Process? = null
        var tempOrXray: Process? = null
        var tempWarp: Process? = null
        val tempOrPort = 10867
        val tempWarpPort = 10866
        ensureLocalPortFree(tempOrPort, "ProtonLoginOpenRung")
        ensureLocalPortFree(tempWarpPort, "ProtonLoginWarp")
        return@withContext tunnelBearVerifyMutex.withLock {
        try {
            var apiProxyArg = ""

            // Priority 1: Reuse already-connected PNIFOX tunnel (skip DNS/Gaming sections which may run DNS-only/DPI-only modes)
            val isDnsOnlyActive = activeSection == ActiveSectionEngine.DNS ||
                activeSection == ActiveSectionEngine.GAMING
            if (activeSocksPort > 0 && !isDnsOnlyActive) {
                val alive = runCatching {
                    java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", activeSocksPort), 300) }
                    true
                }.getOrDefault(false)
                if (alive) {
                    val sUser = LocalSocksSessionAuth.activeUser
                    val sPass = LocalSocksSessionAuth.activePass
                    val authPrefix = if (!sUser.isNullOrBlank() && !sPass.isNullOrBlank()) {
                        val u = java.net.URLEncoder.encode(sUser, "UTF-8")
                        val p = java.net.URLEncoder.encode(sPass, "UTF-8")
                        "$u:$p@"
                    } else {
                        ""
                    }
                    apiProxyArg = "socks5://${authPrefix}127.0.0.1:$activeSocksPort"
                    logs.append("Proton", LogLevel.INFO, "Proton login using active tunnel on 127.0.0.1:$activeSocksPort")
                }
            }

            // Priority 2: If not connected, spin up a temporary OpenRung relay (works on Iran Wi-Fi even when WARP is blocked)
            if (apiProxyArg.isBlank() && openRungBin.exists() && xrayBin.exists()) {
                val orStateDir = File(context.filesDir, "openrung").apply { mkdirs() }
                val orCfgFile = loginOrCfgFile
                runCatching { if (orCfgFile.exists()) orCfgFile.delete() }
                val orProc = runCatching {
                    ProcessBuilder(
                        listOf(
                            openRungBin.absolutePath, "connect",
                            "--state-dir", orStateDir.absolutePath,
                            "--xray-config", orCfgFile.absolutePath,
                            "--socks-port", tempOrPort.toString(),
                            "--mode", "auto",
                        ),
                    ).withGoMemoryLimits(64).directory(orStateDir)
                        .redirectErrorStream(true)
                        .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                        .start()
                }.getOrNull()
                if (orProc != null) {
                    tempOrBridge = orProc
                    val orReader = orProc.inputStream.bufferedReader()
                    var orReady = false
                    var orWss = false
                    val orDeadline = System.currentTimeMillis() + 25_000L
                    val orWatchdog = scope.launch {
                        delay(27_000L)
                        if (isProcessAlive(orProc)) destroyProcessSafely(orProc)
                    }
                    try {
                        while (System.currentTimeMillis() < orDeadline) {
                            val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                            val t = ln.trim()
                            if (t.startsWith("{") && t.endsWith("}")) {
                                if (t.contains("\"status\":\"ready\"") || t.contains("\"status\": \"ready\"")) {
                                    orReady = true
                                    orWss = t.contains("\"transport\":\"wss\"", ignoreCase = true)
                                    break
                                } else if (t.contains("\"status\":\"error\"") || t.contains("\"status\": \"error\"")) {
                                    break
                                }
                            }
                        }
                    } finally {
                        orWatchdog.cancel()
                    }
                    if (orReady && orCfgFile.exists()) {
                        if (orWss) {
                            scope.launch {
                                runCatching {
                                    while (isActive) {
                                        if (orReader.readLine() == null) break
                                    }
                                }
                            }
                        } else {
                            waitForCompat(orProc, 1_500L)
                            if (isProcessAlive(orProc)) terminateProcessGracefully(orProc)
                            tempOrBridge = null
                        }
                        val xrProc = runCatching {
                            ProcessBuilder(listOf(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath)).withGoMemoryLimits(96)
                                .directory(orStateDir)
                                .redirectErrorStream(true)
                                .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                                .start()
                        }.getOrNull()
                        if (xrProc != null) {
                            tempOrXray = xrProc
                            scope.launch {
                                runCatching {
                                    val xrReader = xrProc.inputStream.bufferedReader()
                                    while (isActive) {
                                        if (xrReader.readLine() == null) break
                                    }
                                }
                            }
                            val xrDl = System.currentTimeMillis() + 10_000L
                            while (System.currentTimeMillis() < xrDl && isProcessAlive(xrProc)) {
                                if (runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", tempOrPort), 250) }; true }.getOrDefault(false)) {
                                    apiProxyArg = "socks5://127.0.0.1:$tempOrPort"
                                    logs.append("Proton", LogLevel.INFO, "Proton login using temporary OpenRung relay on 127.0.0.1:$tempOrPort")
                                    delay(400L)
                                    break
                                }
                                delay(250L)
                            }
                        }
                    } else {
                        terminateProcessGracefully(orProc)
                        tempOrBridge = null
                    }
                }
            }

            // Priority 3: Fallback to temporary WARP MASQUE proxy
            if (apiProxyArg.isBlank() && warpBin.exists()) {
                val idFile = File(stateDir, "warp-masque-id.json")
                val cToken = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.generateControlToken()
                tempWarp = ProcessBuilder(
                    warpBin.absolutePath,
                    "--mode", "proxy",
                    "--bind", "127.0.0.1:$tempWarpPort",
                    "--autopilot=true",
                    "--tls-record-split=true",
                    "--bypass-iran=false",
                    "--native-masque=true",
                    "--masque-transport", "auto",
                    "--stun-preamble=true",
                    "--identity", idFile.absolutePath,
                    "--control-bind", "127.0.0.1:19866",
                ).withGoMemoryLimits(64).directory(stateDir)
                    .redirectErrorStream(true)
                    .apply {
                        environment()["LD_LIBRARY_PATH"] = nativeDir
                        environment()["PNIFOX_CONTROL_TOKEN"] = cToken
                    }
                    .start()
                val warpDrainRef = tempWarp
                if (warpDrainRef != null) {
                    scope.launch {
                        runCatching {
                            val wr = warpDrainRef.inputStream.bufferedReader()
                            while (isActive) {
                                if (wr.readLine() == null) break
                            }
                        }
                    }
                }
                val dl = System.currentTimeMillis() + 18_000L
                while (System.currentTimeMillis() < dl && warpDrainRef != null && isProcessAlive(warpDrainRef)) {
                    if (runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", tempWarpPort), 300) }; true }.getOrDefault(false)) {
                        apiProxyArg = "socks5://127.0.0.1:$tempWarpPort"
                        delay(700L)
                        break
                    }
                    delay(350L)
                }
            }

            val cmd = buildList {
                add(bridgeBin.absolutePath)
                add("login")
                add("--state-dir"); add(stateDir.absolutePath)
                add("--username"); add(username.trim())
                add("--password-env"); add("PROTON_PASS")
                if (totp.isNotBlank()) {
                    add("--totp-env"); add("PROTON_TOTP")
                }
                if (apiProxyArg.isNotBlank()) {
                    add("--api-proxy"); add(apiProxyArg)
                }
            }
            val proc = ProcessBuilder(cmd).withGoMemoryLimits(64)
                .directory(stateDir)
                .redirectErrorStream(true)
                .apply {
                    environment()["LD_LIBRARY_PATH"] = nativeDir
                    environment()["PROTON_PASS"] = password
                    if (totp.isNotBlank()) {
                        environment()["PROTON_TOTP"] = totp.trim()
                    }
                }
                .start()
            val loginWatchdog = scope.launch {
                delay(50_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val text = try {
                proc.inputStream.bufferedReader().readText()
            } finally {
                loginWatchdog.cancel()
                waitForCompat(proc, 2_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: return@withLock Result.failure(IllegalStateException("No response from Proton login"))
            val o = org.json.JSONObject(jsonLine)
            if (o.optString("status") != "ok") {
                return@withLock Result.failure(IllegalStateException(o.optString("error").ifBlank { "Proton login failed" }))
            }
            Result.success(getProtonAccountStatus())
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            tempOrXray?.let { terminateProcessGracefully(it) }
            tempOrBridge?.let { terminateProcessGracefully(it) }
            tempWarp?.let { terminateProcessGracefully(it) }
            runCatching { if (loginOrCfgFile.exists()) loginOrCfgFile.delete() }
        }
        }
    }

    suspend fun fetchProtonServers(country: String = "AUTO"): Result<List<ir.pnifox.core.model.ProtonServerInfo>> = withContext(Dispatchers.IO) {
        val bridgeBin = File(nativeDir, "libprotonbridge.so")
        if (!bridgeBin.exists()) return@withContext Result.failure(IllegalStateException("libprotonbridge.so not found"))
        runCatching {
            val stateDir = protonStateDir()
            val cmd = buildList {
                add(bridgeBin.absolutePath)
                add("servers")
                add("--state-dir"); add(stateDir.absolutePath)
                val c = country.trim().uppercase()
                if (c.length == 2 && c.all { it in 'A'..'Z' } && c != "AUTO") {
                    add("--country"); add(c)
                }
            }
            val proc = ProcessBuilder(cmd).withGoMemoryLimits(64)
                .directory(stateDir)
                .redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                .start()
            val srvWatchdog = scope.launch {
                delay(12_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val text = try {
                proc.inputStream.bufferedReader().use { it.readText() }
            } finally {
                srvWatchdog.cancel()
                waitForCompat(proc, 10_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: error("No JSON output from libprotonbridge.so")
            val o = org.json.JSONObject(jsonLine)
            if (o.optString("status") != "ok") {
                error(o.optString("error").ifBlank { "Failed to load Proton servers" })
            }
            val arr = o.optJSONArray("servers") ?: org.json.JSONArray()
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optJSONObject(i) ?: continue
                    add(
                        ir.pnifox.core.model.ProtonServerInfo(
                            name = s.optString("name"),
                            country = s.optString("country"),
                            city = s.optString("city"),
                            entryIp = s.optString("entry_ip"),
                            load = s.optInt("load", 0),
                            tier = s.optInt("tier", 0),
                        ),
                    )
                }
            }.sortedWith(compareBy<ir.pnifox.core.model.ProtonServerInfo> { it.load }.thenBy { it.name })
        }
    }

    suspend fun logoutProtonAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        val bridgeBin = File(nativeDir, "libprotonbridge.so")
        runCatching {
            val stateDir = protonStateDir()
            if (bridgeBin.exists()) {
                val proc = ProcessBuilder(bridgeBin.absolutePath, "logout", "--state-dir", stateDir.absolutePath).withGoMemoryLimits(48)
                    .directory(stateDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                    .start()
                val loWatchdog = scope.launch {
                    delay(6_000L)
                    if (isProcessAlive(proc)) destroyProcessSafely(proc)
                }
                try {
                    runCatching { proc.inputStream.bufferedReader().use { it.readText() } }
                    waitForCompat(proc, 5_000L)
                } finally {
                    loWatchdog.cancel()
                    if (isProcessAlive(proc)) destroyProcessSafely(proc)
                }
            } else {
                File(stateDir, "session.json").delete()
                File(stateDir, "wg_cert.json").delete()
                File(stateDir, "servers.json").delete()
            }
            listOf(
                "proton/proton-singbox.json",
                "proton/warp-masque-id.json",
                "openrung/proton-openrung-xray.json",
                "openrung/proton-login-openrung-xray.json",
            ).forEach { rel -> runCatching { File(context.filesDir, rel).delete() } }
            Unit
        }
    }

    suspend fun startOpenRungDaemon(
        appSettings: AppSettings = AppSettings(),
        localSocksPort: Int = 10820,
        onStageUpdate: (stageEn: String, stageFa: String) -> Unit = { _, _ -> },
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        val startGen = stopLifecycleGen.get()
        lastOpenRungSnapshot = null
        val bridgeBin = File(nativeDir, "libopenrung.so")
        if (!bridgeBin.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libopenrung.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libopenrung.so",
                buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
            )
        }
        val xrayBin = File(nativeDir, "libxray.so")
        if (!xrayBin.exists()) {
            return@withContext ConnectionError.MissingBinary(
                binaryName = "libxray.so",
                expectedAbiPath = "jniLibs/${nativeDir.substringAfterLast('/')}/libxray.so",
                buildHint = "Rebuild Android binaries with scripts/build-cores.sh",
            )
        }

        val stateDir = File(context.filesDir, "openrung").apply { mkdirs() }
        val xrayCfgFile = File(stateDir, "openrung-xray.json")
        runCatching { if (xrayCfgFile.exists()) xrayCfgFile.delete() }

        onStageUpdate(
            "Discovering signed OpenRung relays...",
            "در حال یافتن رله‌های فعال OpenRung...",
        )

        val requestedMode = when (appSettings.openRungTransportMode.trim().lowercase()) {
            "reality", "direct" -> "direct"
            "wss" -> "wss"
            else -> "auto"
        }
        val cmd = buildList {
            add(bridgeBin.absolutePath)
            add("connect")
            add("--state-dir=${stateDir.absolutePath}")
            add("--xray-config=${xrayCfgFile.absolutePath}")
            add("--socks-port=$localSocksPort")
            val c = ChainBridgeArgBuilder.sanitizeCliValue(appSettings.openRungCountry).uppercase()
            if (c.length == 2 && c != "AUTO" && c.all { it in 'A'..'Z' }) {
                add("--country=$c")
            }
            val rid = ChainBridgeArgBuilder.sanitizeCliValue(appSettings.openRungRelayId)
            if (rid.isNotBlank()) {
                add("--relay-id=$rid")
            }
            val customBroker = ChainBridgeArgBuilder.sanitizeCliValue(appSettings.chainBridgeSettings.openRungBrokerUrl)
            if (appSettings.chainBridgeSettings.openRungManualMode && ChainBridgeArgBuilder.isSafeOpenRungBrokerUrl(customBroker)) {
                add("--broker=$customBroker")
            }
            add("--mode=$requestedMode")
        }
        logs.append("OpenRung", LogLevel.INFO, "Running libopenrung.so connect (country=${appSettings.openRungCountry}, transport=$requestedMode)")

        val proc = runCatching {
            ProcessBuilder(cmd).withGoMemoryLimits(64)
                .directory(stateDir)
                .redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                .start()
        }.getOrElse { err ->
            return@withContext ConnectionError.ProcessExited(-1, err.message ?: "Failed to launch libopenrung.so")
        }

        val reader = proc.inputStream.bufferedReader()
        var readyJson: org.json.JSONObject? = null
        var errorMessage: String? = null
        val deadline = System.currentTimeMillis() + 35_000L
        val readWatchdog = scope.launch {
            while (System.currentTimeMillis() < deadline + 2_000L && isProcessAlive(proc)) {
                if (stopLifecycleGen.get() != startGen) {
                    destroyProcessSafely(proc)
                    break
                }
                delay(200L)
            }
            if (isProcessAlive(proc)) destroyProcessSafely(proc)
        }
        try {
            while (stopLifecycleGen.get() == startGen && System.currentTimeMillis() < deadline) {
                val line = runCatching { reader.readLine() }.getOrNull() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                logs.append("OpenRung", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(trimmed)))
                if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                    val obj = runCatching { org.json.JSONObject(trimmed) }.getOrNull()
                    val st = obj?.optString("status").orEmpty()
                    if (st == "ready") {
                        readyJson = obj
                        break
                    } else if (st == "error") {
                        errorMessage = obj?.optString("error").orEmpty().ifBlank { trimmed }
                        break
                    }
                }
            }
        } finally {
            readWatchdog.cancel()
        }

        var activeBridgeProc = proc
        var activeBridgeReader = reader
        val errLower = errorMessage.orEmpty().lowercase()
        val hitCloudfrontReset = errLower.contains("cloudfront") ||
            errLower.contains("connection reset") ||
            errLower.contains("wss ticket") ||
            errLower.contains("eof") ||
            errLower.contains("timeout")
        if (stopLifecycleGen.get() == startGen && readyJson == null && requestedMode == "auto" && hitCloudfrontReset) {
            runCatching { activeBridgeReader.close() }
            destroyProcessSafely(activeBridgeProc)
            logs.append("OpenRung", LogLevel.WARN, "Auto mode hit ISP reset/timeout — retrying directly with --mode=wss...")
            onStageUpdate("Auto mode reset by ISP — retrying OpenRung WSS...", "حالت خودکار ریست شد — تلاش مجدد با OpenRung WSS...")
            val wssCmd = cmd.map { if (it.startsWith("--mode=")) "--mode=wss" else it }
            val wssProc = runCatching {
                ProcessBuilder(wssCmd).withGoMemoryLimits(64)
                    .directory(stateDir)
                    .redirectErrorStream(true)
                    .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                    .start()
            }.getOrNull()
            if (wssProc != null) {
                activeBridgeProc = wssProc
                activeBridgeReader = wssProc.inputStream.bufferedReader()
                val wssDeadline = System.currentTimeMillis() + 30_000L
                val wssWatchdog = scope.launch {
                    while (System.currentTimeMillis() < wssDeadline + 2_000L && isProcessAlive(wssProc)) {
                        if (stopLifecycleGen.get() != startGen) {
                            destroyProcessSafely(wssProc)
                            break
                        }
                        delay(200L)
                    }
                    if (isProcessAlive(wssProc)) destroyProcessSafely(wssProc)
                }
                try {
                    while (stopLifecycleGen.get() == startGen && System.currentTimeMillis() < wssDeadline) {
                        val line = runCatching { activeBridgeReader.readLine() }.getOrNull() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) continue
                        logs.append("OpenRung", LogLevel.INFO, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(trimmed)))
                        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                            val obj = runCatching { org.json.JSONObject(trimmed) }.getOrNull()
                            val st = obj?.optString("status").orEmpty()
                            if (st == "ready") {
                                readyJson = obj
                                break
                            } else if (st == "error") {
                                errorMessage = obj?.optString("error").orEmpty().ifBlank { trimmed }
                                break
                            }
                        }
                    }
                } finally {
                    wssWatchdog.cancel()
                }
            }
        }

        if (stopLifecycleGen.get() != startGen || readyJson == null) {
            runCatching { activeBridgeReader.close() }
            destroyProcessSafely(activeBridgeProc)
            runCatching { if (xrayCfgFile.exists()) xrayCfgFile.delete() }
            val msg = errorMessage ?: "OpenRung broker discovery timed out or failed"
            logs.append("OpenRung", LogLevel.ERROR, DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(msg)))
            return@withContext ConnectionError.HandshakeTimeout(msg)
        }

        val snap = ir.pnifox.core.model.OpenRungConnectSnapshot(
            relayId = readyJson.optString("relay_id").ifBlank { readyJson.optString("relay_label") },
            country = readyJson.optString("country_code").ifBlank { readyJson.optString("country") },
            region = readyJson.optString("region"),
            city = readyJson.optString("city"),
            transport = readyJson.optString("transport"),
            broker = readyJson.optString("broker_url"),
            latencyMs = readyJson.optInt("latency_ms", -1),
        )
        lastOpenRungSnapshot = snap
        logs.append("OpenRung", LogLevel.INFO, "Selected ${snap.displayEndpointLabel()} via ${DiagnosticReportBuilder.sanitizeText(snap.broker)}")

        if (snap.transport.equals("wss", ignoreCase = true)) {
            secondaryProcess = activeBridgeProc
            secondaryOutputPumpJob?.cancel()
            secondaryOutputPumpJob = scope.launch {
                var lastWssLine = ""
                runCatching {
                    activeBridgeReader.use { r ->
                        while (isActive) {
                            val ln = r.readLine() ?: break
                            if (ln.isNotBlank()) {
                                val cleanLn = DiagnosticReportBuilder.sanitizeText(ConnectionErrorAdvisor.stripAnsi(ln))
                                lastWssLine = cleanLn
                                logs.append("OpenRung-WSS", LogLevel.INFO, cleanLn)
                            }
                        }
                    }
                }
                waitForCompat(activeBridgeProc, 1_500L)
                val code = runCatching { activeBridgeProc.exitValue() }.getOrNull()
                logs.append("OpenRung-WSS", LogLevel.WARN, "WSS bridge exited (code=${code ?: "still-running"}, last=${lastWssLine.take(140)})")
            }
        } else {
            runCatching { activeBridgeReader.close() }
            waitForCompat(activeBridgeProc, 2_000L)
            if (isProcessAlive(activeBridgeProc)) destroyProcessSafely(activeBridgeProc)
        }

        if (stopLifecycleGen.get() != startGen) {
            if (secondaryProcess === activeBridgeProc) {
                secondaryOutputPumpJob?.cancel()
                destroyProcessSafely(activeBridgeProc)
                secondaryProcess = null
            }
            runCatching { if (xrayCfgFile.exists()) xrayCfgFile.delete() }
            return@withContext ConnectionError.HandshakeTimeout("Cancelled")
        }

        if (!xrayCfgFile.exists() || xrayCfgFile.length() < 32L) {
            if (secondaryProcess === activeBridgeProc) {
                secondaryOutputPumpJob?.cancel()
                destroyProcessSafely(activeBridgeProc)
                secondaryProcess = null
            }
            return@withContext ConnectionError.ProcessExited(-1, "openrung-xray.json was not generated")
        }
        setPrivateFileMode(xrayCfgFile)

        onStageUpdate(
            "Starting Xray VLESS+REALITY (${snap.relayId})...",
            "راه‌اندازی تونل Xray VLESS+REALITY (${snap.relayId})...",
        )
        val xrayErrFile = File(context.filesDir, "xray-openrung-err.log")
        runCatching { if (xrayErrFile.exists()) xrayErrFile.delete() }
        startXrayEngine(
            xrayConfig = xrayCfgFile.readText(Charsets.UTF_8),
            profileId = "openrung:${snap.relayId}",
            socksPort = localSocksPort,
            xrayErrFile = xrayErrFile,
            logLabel = "OpenRung + Xray started (${snap.displayEndpointLabel()}) on 127.0.0.1:$localSocksPort",
        )
    }

    suspend fun fetchOpenRungRelays(country: String = "AUTO"): Result<List<ir.pnifox.core.model.OpenRungRelayInfo>> = withContext(Dispatchers.IO) {
        val bridgeBin = File(nativeDir, "libopenrung.so")
        if (!bridgeBin.exists()) {
            return@withContext Result.failure(IllegalStateException("libopenrung.so not found"))
        }
        runCatching {
            val stateDir = File(context.filesDir, "openrung").apply { mkdirs() }
            val reqCountry = country.trim().uppercase()
            val cmd = buildList {
                add(bridgeBin.absolutePath)
                add("list")
                add("--probe")
                add("--limit"); add("20")
                add("--timeout"); add("22")
                add("--state-dir"); add(stateDir.absolutePath)
                if (reqCountry.isNotBlank() && reqCountry != "AUTO") {
                    add("--country"); add(reqCountry)
                }
            }
            val proc = ProcessBuilder(cmd).withGoMemoryLimits(64)
                .directory(stateDir)
                .redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
                .start()
            val listWatchdog = scope.launch {
                delay(26_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val output = try {
                proc.inputStream.bufferedReader().use { it.readText() }
            } finally {
                listWatchdog.cancel()
                waitForCompat(proc, 2_000L)
                if (isProcessAlive(proc)) destroyProcessSafely(proc)
            }
            val jsonLine = output.lineSequence()
                .map { it.trim() }
                .lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: run {
                    val startIdx = output.indexOf('{')
                    val endIdx = output.lastIndexOf('}')
                    if (startIdx >= 0 && endIdx > startIdx) output.substring(startIdx, endIdx + 1) else null
                }
                ?: error("No JSON response from libopenrung.so list")
            val root = org.json.JSONObject(jsonLine)
            if (root.optString("status") == "error") {
                error(root.optString("error").ifBlank { "OpenRung list failed" })
            }
            val arr = root.optJSONArray("relays") ?: org.json.JSONArray()
            val list = ArrayList<ir.pnifox.core.model.OpenRungRelayInfo>(arr.length())
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                list.add(
                    ir.pnifox.core.model.OpenRungRelayInfo(
                        id = item.optString("id").ifBlank { item.optString("label") },
                        country = item.optString("country_code").ifBlank { item.optString("country") },
                        region = item.optString("region"),
                        city = item.optString("city"),
                        latencyMs = item.optInt("latency_ms", -1),
                        hasReality = item.optBoolean("has_reality", true),
                        hasWss = item.optBoolean("has_wss", false),
                    ),
                )
            }
            list.filter { val c = country.trim().uppercase(); c.isBlank() || c == "AUTO" || it.country.equals(c, ignoreCase = true) }.sortedWith(compareBy<ir.pnifox.core.model.OpenRungRelayInfo> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }.thenBy { it.id })
        }
    }

    suspend fun runPnifoxCoreAutopilotOnce(): Result<String> = runPnifoxCoreOneShot(
        listOf("--mode", "autopilot"),
        timeoutMs = 12_000L,
    )

    suspend fun runPnifoxCoreScanOnce(): Result<String> {
        val cacheFile = File(context.filesDir, "pnifox-gateway-cache.json")
        runCatching { if (cacheFile.exists()) cacheFile.delete() }
        lastScannedPnifoxGateway = null
        val res = runPnifoxCoreOneShot(
            listOf("--mode", "scan", "--scan-probes", "36", "--gateway-cache", cacheFile.absolutePath),
            timeoutMs = 15_000L,
        )
        res.getOrNull()?.let { output ->
            val ipPortRe = Regex("(\\d{1,3}(?:\\.\\d{1,3}){3}:\\d{2,5})")
            val lines = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            val winnerLine = lines.lastOrNull { ln ->
                val low = ln.lowercase()
                ipPortRe.containsMatchIn(ln) &&
                    (low.contains("best") || low.contains("selected") || low.contains("winner") || low.contains("fastest")) &&
                    !low.contains("fail") && !low.contains("error")
            } ?: lines.firstOrNull { ln ->
                val low = ln.lowercase()
                ipPortRe.containsMatchIn(ln) &&
                    (low.contains("ms") || low.contains("ok") || low.contains("alpn=")) &&
                    !low.contains("fail") && !low.contains("error") && !low.contains("timeout")
            }
            val ep = winnerLine?.let { ipPortRe.find(it)?.groupValues?.get(1) }
            if (ep != null && winnerLine != null) {
                val tr = when {
                    winnerLine.contains("alpn=h2", ignoreCase = true) || winnerLine.contains("HTTP/2", ignoreCase = true) -> "h2"
                    winnerLine.contains("alpn=h3", ignoreCase = true) || winnerLine.contains("HTTP/3", ignoreCase = true) -> "h3"
                    else -> "auto"
                }
                lastScannedPnifoxGateway = ep to tr
                logs.append("PNIFOX-Core", LogLevel.INFO, "Saved best scanned gateway $ep ($tr) for next Connect")
            }
        }
        return res
    }

    private suspend fun runPnifoxCoreOneShot(args: List<String>, timeoutMs: Long): Result<String> = withContext(Dispatchers.IO) {
        val bin = File(nativeDir, "libpnifoxcore.so")
        if (!bin.exists()) {
            return@withContext Result.failure(IllegalStateException("libpnifoxcore.so not found in $nativeDir"))
        }
        runCatching {
            val pb = ProcessBuilder(listOf(bin.absolutePath) + args).withGoMemoryLimits(64)
                .directory(aetherWorkDir)
                .redirectErrorStream(true)
                .apply { environment()["LD_LIBRARY_PATH"] = nativeDir }
            val proc = pb.start()
            val out = StringBuilder()
            val readerJob = java.lang.Thread {
                runCatching {
                    proc.inputStream.bufferedReader().forEachLine { line ->
                        out.appendLine(line)
                        logs.append("PNIFOX-Core", LogLevel.INFO, line)
                    }
                }
            }.apply { isDaemon = true; start() }
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline && isProcessAlive(proc) && currentCoroutineContext().isActive) {
                delay(100L)
            }
            val finished = !isProcessAlive(proc)
            if (!finished) {
                destroyProcessSafely(proc)
            }
            readerJob.join(1_000L)
            out.toString().trim().ifBlank { "Completed (exit=${if (finished) runCatching { proc.exitValue() }.getOrDefault(-1) else -1})" }
        }
    }

    suspend fun startMhrDaemon(
        appSettings: AppSettings,
        aetherSettings: AetherSettings,
        mhrSettings: MhrSettings,
    ): ConnectionError? = withContext(Dispatchers.IO) {
        stopAll()
        val err = mhrEngineManager.start(appSettings, aetherSettings, mhrSettings)
        if (err != null) return@withContext err
        mhrSessionActive = true
        val socksPort = aetherSettings.localSocksPort
        repeat(24) {
            if (!mhrEngineManager.isRunning) {
                stopAll()
                return@withContext ConnectionError.ProcessExited(
                    -1,
                    "MHR engine exited unexpectedly before binding 127.0.0.1:$socksPort. Check Logs for details.",
                )
            }
            val open = runCatching {
                Socket().use { s ->
                    s.soTimeout = 400
                    s.connect(InetSocketAddress("127.0.0.1", socksPort), 250)
                    val out = s.getOutputStream()
                    out.write(byteArrayOf(0x05, 0x01, 0x00))
                    out.flush()
                    val reply = ByteArray(2)
                    val read = s.getInputStream().read(reply)
                    read == 2 && reply[0] == 0x05.toByte() && reply[1] == 0x00.toByte()
                }
            }.getOrDefault(false)
            if (open) {
                logs.append("MHR", LogLevel.INFO, "MHR SOCKS5 confirmed listening on 127.0.0.1:$socksPort")
                return@withContext null
            }
            delay(200L)
        }
        stopAll()
        ConnectionError.HandshakeTimeout(
            reasonEn = "MHR SOCKS5 did not bind 127.0.0.1:$socksPort within 5s. Check Logs for details.",
        )
    }

    /**
     * Launches [channels] real parallel `libdnstt.so` processes on consecutive loopback ports
     * (`10831..10838`) and binds a genuine round-robin [LocalTcpLoadBalancer] on [listenPort].
     */
    private suspend fun launchParallelDnsttPool(
        exe: File,
        dns: DnsTunnelSettings,
        channels: Int,
        listenPort: Int,
        bindHost: String = "127.0.0.1",
        timeoutMs: Long,
        verifySocksReply: Boolean,
    ): ConnectionError? = withContext(Dispatchers.IO) {
        val basePort = 10831
        val healthyPorts = mutableListOf<Int>()
        logs.append("DNSTT", LogLevel.INFO, "Launching $channels parallel DNSTT frequency channels -> 127.0.0.1:$listenPort")
        ensureLocalPortFree(basePort, "DNSTT#1")
        for (idx in 0 until channels) {
            val port = basePort + idx
            if (idx > 0 && !isLocalPortBindable(port)) {
                logs.append("DNSTT#${idx + 1}", LogLevel.WARN, "Port 127.0.0.1:$port busy — skipping channel #${idx + 1} without killing active channels.")
                continue
            }
            val args = argBuilder.buildDnsttArgs(dns, port)
            val pb = ProcessBuilder(listOf(exe.absolutePath) + args).withGoMemoryLimits(48)
                .directory(aetherWorkDir)
                .redirectErrorStream(true)
            val proc = runCatching { pb.start() }.getOrNull() ?: continue
            extraDnsttProcesses.add(proc)
            if (idx == 0) {
                if (verifySocksReply) activeProcess = proc else secondaryProcess = proc
            }
            extraPumpJobs.add(scope.launch {
                runCatching {
                    proc.inputStream.bufferedReader().useLines { lines ->
                        lines.forEach { l -> logs.append("DNSTT#${idx + 1}", LogLevel.INFO, l) }
                    }
                }
            })
            val deadline = System.currentTimeMillis() + (timeoutMs / channels.coerceAtLeast(1)).coerceIn(3_000L, 8_000L)
            var ready = false
            while (System.currentTimeMillis() < deadline && isProcessAlive(proc)) {
                if (runCatching { Socket().use { s -> s.connect(InetSocketAddress("127.0.0.1", port), 350) }; true }.getOrDefault(false)) {
                    ready = true
                    break
                }
                delay(150L)
            }
            if (ready) {
                healthyPorts += port
            } else {
                extraDnsttProcesses.remove(proc)
                if (activeProcess === proc) activeProcess = null
                if (secondaryProcess === proc) secondaryProcess = null
                terminateProcessGracefully(proc)
            }
        }
        if (healthyPorts.isEmpty()) {
            stopAll()
            return@withContext ConnectionError.HandshakeTimeout(
                reasonEn = "None of $channels DNSTT frequency channels bound locally.",
                reasonFa = "هیچ‌کدام از $channels کانال موازی DNSTT راه‌اندازی نشد.",
            )
        }
        val lb = LocalTcpLoadBalancer(listenPort = listenPort, upstreamPorts = healthyPorts, bindHost = bindHost)
        if (!lb.start()) {
            stopAll()
            return@withContext ConnectionError.ProcessExited(-1, "Failed to bind DNSTT load balancer on $bindHost:$listenPort")
        }
        dnsttLoadBalancer = lb
        logs.append("DNSTT", LogLevel.INFO, "DNSTT Multi-Frequency active: ${healthyPorts.size}/$channels parallel channels -> $bindHost:$listenPort")
        if (verifySocksReply) {
            val ok = runCatching {
                Socket().use { s ->
                    s.connect(InetSocketAddress("127.0.0.1", listenPort), 1500)
                    s.soTimeout = 4_500
                    s.getOutputStream().write(byteArrayOf(0x05, 0x01, 0x00))
                    s.getOutputStream().flush()
                    val reply = ByteArray(2)
                    val n = s.getInputStream().read(reply)
                    n == 2 && reply[0] == 0x05.toByte()
                }
            }.getOrDefault(false)
            if (!ok) {
                stopAll()
                return@withContext ConnectionError.HandshakeTimeout(
                    reasonEn = "DNSTT multi-channel tunnel did not complete SOCKS5 greeting.",
                    reasonFa = "تونل چندکاناله DNSTT پاسخ SOCKS5 برنگرداند.",
                )
            }
        }
        null
    }

    fun reconnectOfficialPsiphonIfActive(): Boolean = officialPsiphonManager.reconnectOnNetworkChange()

    fun stopAllAsync(threadName: String = "pnifox-stop-all") {
        val targetGen = stopLifecycleGen.incrementAndGet()
        Thread({
            runCatching { stopAllIfGeneration(targetGen) }
        }, threadName).apply {
            isDaemon = true
            start()
        }
    }

    @Synchronized
    private fun stopAllIfGeneration(expectedGen: Long) {
        if (stopLifecycleGen.get() != expectedGen) return
        stopAllLocked()
    }

    @Synchronized
    fun stopAll() {
        stopLifecycleGen.incrementAndGet()
        stopAllLocked()
    }

    private fun stopAllLocked() {
        LocalSocksSessionAuth.clear()
        officialPsiphonSessionActive = false
        mhrSessionActive = false
        runCatching { mhrEngineManager.stopBlocking() }
        runCatching { officialPsiphonManager.stop() }
        activeProcess?.let { proc ->
            terminateProcessGracefully(proc)
        }
        activeProcess = null
        secondaryProcess?.let { proc ->
            terminateProcessGracefully(proc)
        }
        secondaryProcess = null
        dnsttLoadBalancer?.stop()
        dnsttLoadBalancer = null
        extraDnsttProcesses.forEach { proc -> terminateProcessGracefully(proc) }
        extraDnsttProcesses.clear()
        firefoxPanelProcess?.let { proc -> terminateProcessGracefully(proc) }
        firefoxPanelProcess = null
        outputPumpJob?.cancel()
        outputPumpJob = null
        secondaryOutputPumpJob?.cancel()
        secondaryOutputPumpJob = null
        extraPumpJobs.forEach { it.cancel() }
        extraPumpJobs.clear()
        firefoxPanelPumpJob?.cancel()
        firefoxPanelPumpJob = null
        killOrphanedProcesses(*ORPHAN_BINARY_NAMES)
        if (xrayStarted || sniSpoofAarStarted) {
            runCatching {
                val cls = Class.forName("ir.pni.core.pnixray.Pnixray")
                if (xrayStarted) cls.getMethod("stopXray").invoke(null)
                if (sniSpoofAarStarted || xrayStarted) cls.getMethod("stopSniSpoof").invoke(null)
            }
            xrayStarted = false
            sniSpoofAarStarted = false
        }
        activeXrayProfileId = null
        localDesyncServer?.stop()
        localDesyncServer = null
        listOf(
            "openrung/openrung-xray.json",
            "openrung/firefox-openrung-xray.json",
            "tunnelbear/tunnelbear-verify-openrung-xray.json",
            "xray-active.json",
            "xray-openrung-err.log",
            "firefox-vpn/warp-masque-id.json",
            "tunnelbear/tunnelbear-singbox.json",
            "tunnelbear/tunnelbear-verify.json",
            "tunnelbear/ca.pem",
            "tunnelbear/client.crt",
            "tunnelbear/client.key",
            "tunnelbear/verify-ca.pem",
            "tunnelbear/verify-client.crt",
            "tunnelbear/verify-client.key",
            "openrung/tunnelbear-openrung-xray.json",
            "proton/proton-singbox.json",
            "openrung/proton-openrung-xray.json",
            "openrung/proton-login-openrung-xray.json",
            "aether/aether-routes.txt",
        ).forEach { rel -> runCatching { File(context.filesDir, rel).delete() } }
    }

    private fun terminateProcessGracefully(proc: Process) {
        runCatching { proc.destroy() }
        val deadline = System.currentTimeMillis() + 450L
        while (System.currentTimeMillis() < deadline) {
            if (!isProcessAlive(proc)) return
            runCatching { Thread.sleep(45L) }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { proc.destroyForcibly() }
        }
        val forceDeadline = System.currentTimeMillis() + 700L
        while (System.currentTimeMillis() < forceDeadline) {
            if (!isProcessAlive(proc)) return
            runCatching { Thread.sleep(40L) }
        }
    }

    private fun isLocalPortBindable(port: Int): Boolean = runCatching {
        java.net.ServerSocket().use { ss ->
            ss.reuseAddress = true
            ss.bind(InetSocketAddress("127.0.0.1", port))
        }
        true
    }.getOrDefault(false)

    private fun extractProcessPid(proc: Process): Int? {
        runCatching {
            val f = proc.javaClass.getDeclaredField("pid")
            f.isAccessible = true
            val v = (f.get(proc) as? Number)?.toInt()
            if (v != null && v > 0) return v
        }
        runCatching {
            val m = Process::class.java.getMethod("pid")
            val v = (m.invoke(proc) as? Number)?.toInt()
            if (v != null && v > 0) return v
        }
        val match = Regex("""pid=(\d+)""").find(proc.toString())
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun collectActiveManagedPids(): Set<Int> {
        val pids = HashSet<Int>()
        listOfNotNull(activeProcess, secondaryProcess).forEach { proc ->
            if (isProcessAlive(proc)) extractProcessPid(proc)?.let { pids.add(it) }
        }
        extraDnsttProcesses.toList().forEach { proc ->
            if (isProcessAlive(proc)) extractProcessPid(proc)?.let { pids.add(it) }
        }
        return pids
    }

    private fun ensureLocalPortFree(
        port: Int,
        tag: String,
        targetBinary: String? = null,
        timeoutMs: Long = 2_500L,
    ) {
        if (port !in 1024..65535 || isLocalPortBindable(port)) return
        val targets = if (!targetBinary.isNullOrBlank()) arrayOf(targetBinary) else ORPHAN_BINARY_NAMES
        logs.append(tag, LogLevel.WARN, "Port 127.0.0.1:$port still busy before launch — cleaning orphaned ${targetBinary ?: "core"} processes...")
        killOrphanedProcesses(*targets)
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (isLocalPortBindable(port)) return
            runCatching { Thread.sleep(80L) }
        }
    }

    /**
     * Cleans up orphaned child daemons (e.g. libpsiphon.so holding BoltDB lock in psiphon-cache)
     * owned by this app's UID without requiring root.
     */
    private fun destroyProcessSafely(proc: Process) {
        runCatching { proc.destroy() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { proc.destroyForcibly() }
        }
    }

    private fun killOrphanedProcesses(vararg targetNames: String) {
        val myPid = android.os.Process.myPid()
        val myUid = android.os.Process.myUid()
        val protectedPids = collectActiveManagedPids()
        runCatching {
            File("/proc").listFiles()?.forEach { entry ->
                val pid = entry.name.toIntOrNull() ?: return@forEach
                if (pid == myPid || pid in protectedPids) return@forEach
                val uidLine = runCatching {
                    File(entry, "status").bufferedReader().useLines { lines ->
                        lines.firstOrNull { it.startsWith("Uid:") }
                    }
                }.getOrNull()
                if (uidLine != null) {
                    val procUid = uidLine.removePrefix("Uid:").trim().split(Regex("\\s+")).firstOrNull()?.toIntOrNull()
                    if (procUid != null && procUid != myUid) return@forEach
                }
                val cmd = runCatching { File(entry, "cmdline").readText() }.getOrNull() ?: return@forEach
                val argv0 = cmd.substringBefore('\u0000').trim()
                val binName = argv0.substringAfterLast('/')
                if (binName.isNotEmpty() && targetNames.any { binName.equals(it, ignoreCase = true) }) {
                    runCatching { android.os.Process.killProcess(pid) }
                }
            }
        }
    }

    companion object {
        private val ORPHAN_BINARY_NAMES = arrayOf(
            "libaether.so",
            "libfirefoxvpn.so",
            "libpnifoxcore.so",
            "libpsiphon.so",
            "libdnstt.so",
            "libpnisingbox.so",
            "libtor.so",
            "liblyrebird.so",
            "libxray.so",
            "libopenrung.so",
            "libprotonbridge.so",
            "liboperaproxy.so",
            "libmhrtunnel.so",
        )
    }
}
