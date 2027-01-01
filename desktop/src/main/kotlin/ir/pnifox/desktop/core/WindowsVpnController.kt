package ir.pnifox.desktop.core

import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AetherIdentityTarget
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.vpn.ChainBridgeArgBuilder
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.CoreEngine
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.GamingSettings
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.MhrDefaultSniPool
import ir.pnifox.core.model.MhrMode
import ir.pnifox.core.model.MhrSettings
import ir.pnifox.core.model.MhrSniTestResult
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.PnifoxScenarioCatalog
import ir.pnifox.core.model.ScanStyle
import ir.pnifox.core.model.ScenarioGoalId
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.vpn.AetherArgBuilder
import ir.pnifox.core.vpn.ConfigBuilders
import ir.pnifox.core.vpn.DnsE2EResult
import ir.pnifox.core.vpn.DnsE2EScanner
import ir.pnifox.core.vpn.DnsWireCodec
import ir.pnifox.core.vpn.LocalSocksSessionAuth
import ir.pnifox.core.vpn.PnifoxCoreControlClient
import ir.pnifox.core.vpn.EchBootstrapResolver
import ir.pnifox.core.vpn.JvmCdnScanner
import ir.pnifox.core.vpn.JvmScanCandidateResult
import ir.pnifox.core.vpn.JvmScanProgress
import ir.pnifox.core.vpn.LocalDpiDesyncServer
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.MhrConfigBuilder
import ir.pnifox.core.vpn.CdnEdgeAutoResolver
import ir.pnifox.core.vpn.ConnectionErrorAdvisor
import ir.pnifox.core.vpn.ConnectionStatusNarrator
import ir.pnifox.core.vpn.LocalTcpLoadBalancer
import ir.pnifox.core.vpn.RealDelaySocketProber
import ir.pnifox.core.vpn.ResolvedCdnPlan
import ir.pnifox.core.vpn.SniSpoofServer
import ir.pnifox.desktop.model.WindowsBinaryStatus
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.storage.WindowsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class WindowsVpnController(
    private val store: WindowsStore,
    val logs: LogRingBuffer,
    val coreLocator: WindowsCoreLocator = WindowsCoreLocator(),
    val systemProxy: WindowsSystemProxy = WindowsSystemProxy(store.dataDir),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val connectMutex = Mutex()
    private val argBuilder = AetherArgBuilder()
    private val spoofServer = SniSpoofServer()
    private val httpClient = OkHttpClient.Builder().connectTimeout(5, TimeUnit.SECONDS).build()
    private val trafficStreamClient = httpClient.newBuilder().readTimeout(0, TimeUnit.MILLISECONDS).build()
    private val disconnectLock = Any()
    private val json = Json { ignoreUnknownKeys = true }

    private val _tunnelState = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
    val tunnelState: StateFlow<TunnelState> = _tunnelState.asStateFlow()

    private val _rxSpeedBps = MutableStateFlow(0L)
    val rxSpeedBps: StateFlow<Long> = _rxSpeedBps.asStateFlow()

    private val _txSpeedBps = MutableStateFlow(0L)
    val txSpeedBps: StateFlow<Long> = _txSpeedBps.asStateFlow()

    private val _sessionRxBytes = MutableStateFlow(0L)
    val sessionRxBytes: StateFlow<Long> = _sessionRxBytes.asStateFlow()

    private val _sessionTxBytes = MutableStateFlow(0L)
    val sessionTxBytes: StateFlow<Long> = _sessionTxBytes.asStateFlow()

    private val _isAdmin = MutableStateFlow(false)
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _isMhrCaInstalled = MutableStateFlow(false)
    val isMhrCaInstalled: StateFlow<Boolean> = _isMhrCaInstalled.asStateFlow()

    private val _binaries = MutableStateFlow<List<WindowsBinaryStatus>>(emptyList())
    val binaries: StateFlow<List<WindowsBinaryStatus>> = _binaries.asStateFlow()

    private val connectJob = AtomicReference<Job?>(null)
    @Volatile private var trafficJob: Job? = null
    @Volatile private var watchdogJob: Job? = null
    @Volatile private var userRequestedDisconnect = false
    @Volatile private var coreProcess: Process? = null
    @Volatile private var secondaryProcess: Process? = null
    private val extraDnsttProcesses = java.util.concurrent.CopyOnWriteArrayList<Process>()
    @Volatile private var dnsttLoadBalancer: LocalTcpLoadBalancer? = null
    @Volatile private var gatewayProcess: Process? = null
    @Volatile private var localDesyncServer: LocalDpiDesyncServer? = null
    @Volatile private var activeHttpGatewayPort: Int? = null
    @Volatile private var activeSocksGatewayPort: Int? = null

    init {
        WindowsSecurityHelper.hardenDirectoryAcl(store.dataDir)
        WindowsSecurityHelper.cleanupTempConfigs(store.runtimeDir, store.mhrDir)
        if (systemProxy.restoreIfStaleOnStartup()) {
            val osLabel = if (WindowsPrivilegeHelper.isWindows()) "Windows" else "Desktop"
            logs.append("SystemProxy", LogLevel.INFO, "Restored $osLabel system proxy settings from previous session.")
        }
        scope.launch {
            _isAdmin.value = WindowsPrivilegeHelper.isAdministrator()
            _binaries.value = coreLocator.inspectAll()
            _isMhrCaInstalled.value = queryMhrCaInstalled()
        }
        Runtime.getRuntime().addShutdownHook(
            Thread {
                disconnectSync(updateState = false)
                store.flushState()
            },
        )
    }

    fun activeProxyPorts(): Pair<Int?, Int?> {
        val state = _tunnelState.value as? TunnelState.Connected ?: return null to null
        return activeHttpGatewayPort to (activeSocksGatewayPort ?: state.localSocksPort)
    }

    fun refreshEnvironment() {
        scope.launch {
            _isAdmin.value = WindowsPrivilegeHelper.isAdministrator()
            _binaries.value = coreLocator.inspectAll()
            _isMhrCaInstalled.value = queryMhrCaInstalled()
        }
    }

    suspend fun connectOrToggle(section: ActiveSectionEngine? = null) {
        when (_tunnelState.value) {
            is TunnelState.Connected, is TunnelState.Connecting -> disconnect()
            is TunnelState.Disconnected, is TunnelState.Error -> {
                val target = section ?: store.stateFlow.value.appSettings.activeSection
                startConnection(target)
            }
        }
    }

    suspend fun reconnectActive() {
        val current = _tunnelState.value
        val activeSection = when (current) {
            is TunnelState.Connected -> current.section
            is TunnelState.Connecting -> current.section
            else -> store.stateFlow.value.appSettings.activeSection
        }
        reconnectSection(activeSection)
    }

    suspend fun reconnectSection(
        section: ActiveSectionEngine,
        fastScan: Boolean = false,
        forceFreshScan: Boolean = false,
    ) {
        val current = _tunnelState.value
        if (current is TunnelState.Connected || current is TunnelState.Connecting) {
            disconnect()
            delay(350L)
        }
        startConnection(section, fastScan = fastScan, forceFreshScan = forceFreshScan)
    }

    fun startConnection(
        section: ActiveSectionEngine,
        fastScan: Boolean = false,
        forceFreshScan: Boolean = false,
    ) {
        if (_tunnelState.value is TunnelState.Connecting) return
        userRequestedDisconnect = false
        watchdogJob?.cancel()
        val previousJob = connectJob.getAndSet(null)
        previousJob?.cancel()
        val newJob = scope.launch {
            previousJob?.join()
            if (userRequestedDisconnect) return@launch
            executeConnection(section, fastScan = fastScan, forceFreshScan = forceFreshScan)
        }
        connectJob.set(newJob)
    }

    private suspend fun executeConnection(
        section: ActiveSectionEngine,
        fastScan: Boolean = false,
        forceFreshScan: Boolean = false,
        fromAutoRecovery: Boolean = false,
    ) {
        store.updateAppSettings { it.copy(activeSection = section) }
        val persisted = store.stateFlow.value
        val app = persisted.appSettings
        val aether = when {
            forceFreshScan && section == ActiveSectionEngine.AETHER -> persisted.aetherSettings.copy(
                endpointIp = "",
                scanForEndpoint = true,
                scanMode = if (fastScan) ir.pnifox.core.model.AetherScanMode.TURBO else persisted.aetherSettings.scanMode,
            )
            fastScan && (persisted.aetherSettings.scanForEndpoint || persisted.aetherSettings.endpointIp.isBlank()) ->
                persisted.aetherSettings.copy(scanMode = ir.pnifox.core.model.AetherScanMode.TURBO)
            else -> persisted.aetherSettings
        }
        val dns = persisted.dnsSettings
        val mhr = persisted.mhrSettings
        val tunMode = persisted.windowsTunnelMode
        val profile = persisted.profiles.firstOrNull { it.id == app.activeProfileId }

        connectMutex.withLock {
                val isMhrProxyOnly = section == ActiveSectionEngine.MHR && mhr.proxyOnly
                if (!isMhrProxyOnly && tunMode == WindowsTunnelMode.TUN_WINTUN && !WindowsPrivilegeHelper.isAdministrator()) {
                    val isWinOs = WindowsPrivilegeHelper.isWindows()
                    _tunnelState.value = TunnelState.Error(
                        section,
                        ConnectionError.PermissionDenied(
                            titleEn = if (isWinOs) "TUN Mode Requires Administrator" else "Linux TUN Requires Root Privileges",
                            titleFa = if (isWinOs) "حالت TUN نیاز به دسترسی ادمین دارد" else "حالت TUN لینوکس نیاز به دسترسی روت (Root) دارد",
                            reasonEn = if (isWinOs) {
                                "Wintun virtual adapter needs Administrator privileges on Windows. Click 'Connect via System Proxy (No Admin)' for instant browsing, or 'Restart as Admin' to enable TUN Mode for games and all apps."
                            } else {
                                "Linux TUN virtual interface needs root (pkexec / sudo) privileges. Click 'Connect via System Proxy' for instant browsing, or 'Restart as Admin' to enable TUN Mode for all apps."
                            },
                            reasonFa = if (isWinOs) {
                                "حالت TUN برای ساخت کارت شبکه مجازی به دسترسی ادمین نیاز دارد. می‌توانید همین الان با System Proxy (بدون ادمین) متصل شوید یا «اجرا با دسترسی ادمین» را بزنید."
                            } else {
                                "حالت TUN در لینوکس برای ساخت رابط شبکه مجازی نیاز به دسترسی روت دارد. می‌توانید با System Proxy متصل شوید یا «اجرا با دسترسی ادمین» را بزنید."
                            },
                        ),
                    )
                    logs.append("TUN", LogLevel.ERROR, "TUN (Wintun) requires Administrator. Use 'Connect via System Proxy' or 'Restart as Admin'.")
                    return@withLock
                }

                disconnectSync(updateState = false)
                _sessionRxBytes.value = 0L
                _sessionTxBytes.value = 0L
                _rxSpeedBps.value = 0L
                _txSpeedBps.value = 0L

                if (section == ActiveSectionEngine.SERVER && profile == null) {
                    _tunnelState.value = TunnelState.Error(
                        section,
                        ConnectionError.ProcessExited(-1, "Select or import a server profile first."),
                    )
                    return@withLock
                }

                if (section == ActiveSectionEngine.GAMING &&
                    persisted.gamingSettings.mode == GamingMode.CUSTOM_SERVER &&
                    profile == null
                ) {
                    _tunnelState.value = TunnelState.Error(
                        section,
                        ConnectionError.ProcessExited(-1, "Select or import a game server profile in Servers first."),
                    )
                    return@withLock
                }

                if (section != ActiveSectionEngine.FIREFOX_VPN) {
                    killOrphanedFirefoxWindows()
                }
                val reserveFirefoxPanel = section == ActiveSectionEngine.FIREFOX_VPN
                val gatewaySocksPort = resolveGatewaySocksPort(aether.localSocksPort, mhr, reserveFirefoxPanel)
                val gatewayHttpPort = resolveGatewayHttpPort(app.httpProxyPort, gatewaySocksPort, mhr, reserveFirefoxPanel)
                val internalSocksPort = when (section) {
                    ActiveSectionEngine.MHR -> {
                        val safeMhrHttp = mhr.listenPort.coerceIn(1024, 65535)
                        val safeMhrSocks = mhr.socks5Port.coerceIn(1024, 65535)
                        if (safeMhrSocks == safeMhrHttp) (if (safeMhrHttp >= 65535) 65534 else safeMhrHttp + 1) else safeMhrSocks
                    }
                    ActiveSectionEngine.FIREFOX_VPN -> 10810
                    else -> pickInternalCoreSocksPort(gatewaySocksPort, gatewayHttpPort)
                }

                val engine = resolveEngine(section, profile, dns, persisted.gamingSettings)
                val connectModeLabel = if (isMhrProxyOnly) "Proxy Only" else tunMode.labelEn
                _tunnelState.value = TunnelState.Connecting(
                    section = section,
                    stageLabelEn = "Starting ${engine.displayEn}...",
                    stageLabelFa = "در حال راه‌اندازی ${engine.displayFa}...",
                    targetLabel = "127.0.0.1:$gatewaySocksPort",
                )
                logs.append("Controller", LogLevel.INFO, "Starting Windows tunnel ($connectModeLabel) section=${section.titleEn}")

                val bypassIps = java.util.Collections.synchronizedList(mutableListOf<String>())
                var activeEndpointLabel = ""
                val lastLogLineRef = java.util.concurrent.atomic.AtomicReference("")
                var discoveredExitIp = ""
                var discoveredExitLoc = ""
                var pendingDiscoveredEndpoint: Pair<String, Int>? = null

                val err: ConnectionError? = when (section) {
                    ActiveSectionEngine.AETHER -> {
                        activeEndpointLabel = if (aether.scanForEndpoint || aether.endpointIp.isBlank()) "Auto-Scanned WARP" else "${aether.endpointIp}:${aether.endpointPort}"
                        if (aether.endpointIp.isNotBlank()) bypassIps += aether.endpointIp
                        val aetherErr = startAether(
                            app = app,
                            aether = aether,
                            coreSocksPort = internalSocksPort,
                            onStage = { en, fa ->
                                if (_tunnelState.value is TunnelState.Connecting) _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                            },
                            onDiscovered = { ip, safePort ->
                                bypassIps += ip
                                activeEndpointLabel = "$ip:$safePort"
                                pendingDiscoveredEndpoint = ip to safePort
                            },
                            onBypassIp = { ip ->
                                if (ip.isNotBlank()) bypassIps += ip
                            },
                            onExitInfo = { exIp, exLoc ->
                                discoveredExitIp = exIp
                                discoveredExitLoc = exLoc
                            },
                            onLastLine = { lastLogLineRef.set(it) },
                            forceFreshScan = forceFreshScan,
                        )
                        if (aetherErr == null) {
                            pendingDiscoveredEndpoint?.let { (ip, safePort) ->
                                store.update { cur ->
                                    val keepPinned = !cur.aetherSettings.scanForEndpoint &&
                                        cur.aetherSettings.endpointIp.isNotBlank() &&
                                        cur.aetherSettings.endpointIp != cur.aetherSettings.lastScannedEndpointIp
                                    cur.copy(
                                        aetherSettings = cur.aetherSettings.copy(
                                            endpointIp = if (keepPinned) cur.aetherSettings.endpointIp else ip,
                                            endpointPort = if (keepPinned) cur.aetherSettings.endpointPort else safePort,
                                            lastScannedEndpointIp = ip,
                                            lastScannedEndpointPort = safePort,
                                            scanForEndpoint = false,
                                        ),
                                    )
                                }
                                logs.append("AETHER", LogLevel.INFO, "Cached verified fastest endpoint $ip:$safePort for fast next connect")
                            }
                        }
                        aetherErr
                    }
                    ActiveSectionEngine.GAMING -> {
                        val gaming = persisted.gamingSettings
                        val cleanGamingDns = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp)
                        when (gaming.mode) {
                            GamingMode.DNS_ANTI_SANCTION -> {
                                bypassIps += cleanGamingDns
                                activeEndpointLabel = "Game DNS • $cleanGamingDns"
                                startGamingDns(gaming.copy(selectedDnsIp = cleanGamingDns), app, internalSocksPort) { lastLogLineRef.set(it) }
                            }
                            GamingMode.LOCAL_DPI_DESYNC -> {
                                val cleanDesyncDns = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp, fallback = "1.1.1.1")
                                bypassIps += listOf(cleanDesyncDns, "1.1.1.1", "8.8.8.8")
                                activeEndpointLabel = "Local DPI Desync (No Server)"
                                startLocalDesync(gaming.copy(selectedDnsIp = cleanDesyncDns), internalSocksPort)
                            }
                            GamingMode.AETHER_UDP_QUIC -> {
                                activeEndpointLabel = "Gaming HTTP/3 QUIC v2 • WARP"
                                val gamingDnsIp = IranPresetsCatalog.sanitizeGamingDnsIp(
                                    gaming.selectedDnsIp,
                                    fallback = app.effectiveDnsFor(section),
                                )
                                val tuned = argBuilder.isolatedWarpAetherSettings(
                                    base = aether,
                                    masqueTransport = MasqueTransport.HTTP3,
                                    quicV2Enabled = true,
                                ).copy(
                                    scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                                    noizeProfile = AetherNoizeProfile.GFW,
                                )
                                val tunedApp = app.copy(
                                    activePreset = OneTapPreset.WARP_FAST_MASQUE_H2,
                                    exitNode = ExitNode.DEFAULT,
                                    localDns = gamingDnsIp,
                                    mtu = gaming.udpMtu,
                                    bypassIranEnabled = gaming.bypassIranGameTraffic,
                                )
                                val primaryErr = startAether(
                                    app = tunedApp,
                                    aether = tuned,
                                    coreSocksPort = internalSocksPort,
                                    onStage = { en, fa ->
                                        if (_tunnelState.value is TunnelState.Connecting) _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                                    },
                                    onDiscovered = { ip, port ->
                                        bypassIps += ip
                                        activeEndpointLabel = "Gaming WARP • $ip:$port"
                                    },
                                    onLastLine = { lastLogLineRef.set(it) },
                                    bindTimeoutOverrideMs = if (gaming.preferQuicV2H3) 28_000L else null,
                                )
                                if (primaryErr != null && gaming.preferQuicV2H3 && !userRequestedDisconnect && currentCoroutineContext().isActive) {
                                    logs.append("Gaming", LogLevel.WARN, "Gaming WARP HTTP/3 (QUIC) timed out after 28s (UDP likely throttled); falling back to MASQUE HTTP/2 (TCP)...")
                                    if (_tunnelState.value is TunnelState.Connecting) {
                                        _tunnelState.value = TunnelState.Connecting(
                                            section,
                                            "QUIC UDP blocked — switching to fast MASQUE HTTP/2...",
                                            "پورت UDP بسته بود — سوییچ خودکار روی MASQUE HTTP/2...",
                                            "127.0.0.1:$gatewaySocksPort",
                                        )
                                    }
                                    killProcessTree(coreProcess)
                                    coreProcess = null
                                    ensureDesktopPortFree(internalSocksPort)
                                    activeEndpointLabel = "Gaming MASQUE H2 • WARP"
                                    val fallbackH2 = argBuilder.isolatedWarpAetherSettings(
                                        base = aether,
                                        masqueTransport = MasqueTransport.HTTP2,
                                        quicV2Enabled = false,
                                    )
                                    startAether(
                                        app = tunedApp,
                                        aether = fallbackH2,
                                        coreSocksPort = internalSocksPort,
                                        onStage = { en, fa ->
                                            if (_tunnelState.value is TunnelState.Connecting) _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                                        },
                                        onDiscovered = { ip, port ->
                                            bypassIps += ip
                                            activeEndpointLabel = "Gaming WARP H2 • $ip:$port"
                                        },
                                        onLastLine = { lastLogLineRef.set(it) },
                                    )
                                } else if (userRequestedDisconnect || !currentCoroutineContext().isActive) {
                                    null
                                } else {
                                    primaryErr
                                }
                            }
                            GamingMode.CUSTOM_SERVER -> {
                                val p = profile!!
                                bypassIps += p.address
                                activeEndpointLabel = "Game Server • ${p.name}"
                                val gamingApp = app.copy(
                                    bypassIranEnabled = gaming.bypassIranGameTraffic,
                                    mtu = gaming.udpMtu,
                                )
                                startCustomServer(p, gamingApp, internalSocksPort) { lastLogLineRef.set(it) }
                            }
                        }
                    }
                    ActiveSectionEngine.SERVER -> {
                        val p = profile!!
                        if (p.protocol == ProxyProtocol.AETHER) {
                            val shared = ir.pnifox.core.network.ShareLinkParser.decodeAetherSharePayload(p.rawUri)
                            if (shared == null) {
                                ConnectionError.ProcessExited(exitCode = -1, lastLogLine = "Invalid aether:// share link")
                            } else {
                                val (sharedAether, sharedApp) = shared.applyTo(aether, app)
                                if (sharedAether.endpointIp.isNotBlank()) bypassIps += sharedAether.endpointIp
                                activeEndpointLabel = p.name.ifBlank { "Aether Share • ${p.transport}" }
                                startAether(
                                    app = sharedApp,
                                    aether = sharedAether,
                                    coreSocksPort = internalSocksPort,
                                    onStage = { en, fa ->
                                        if (_tunnelState.value is TunnelState.Connecting) _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                                    },
                                    onDiscovered = { ip, port ->
                                        bypassIps += ip
                                        activeEndpointLabel = "$ip:$port"
                                    },
                                    onExitInfo = { exIp, exLoc ->
                                        discoveredExitIp = exIp
                                        discoveredExitLoc = exLoc
                                    },
                                    onLastLine = { lastLogLineRef.set(it) },
                                    forceFreshScan = sharedAether.endpointIp.isBlank() && sharedAether.scanForEndpoint,
                                )
                            }
                        } else {
                            bypassIps += p.address
                            activeEndpointLabel = "${p.address}:${p.port}"
                            startCustomServer(p, app, internalSocksPort) { lastLogLineRef.set(it) }
                        }
                    }
                    ActiveSectionEngine.MHR -> {
                        val effGoogleIp = mhr.googleIp.trim().ifBlank { "216.239.38.120" }
                        bypassIps += effGoogleIp
                        val directWorkerUrl = mhr.tunnelDirectWorker.trim()
                        if (directWorkerUrl.isNotBlank()) {
                            runCatching {
                                val host = java.net.URI(directWorkerUrl).host?.trim().orEmpty()
                                if (host.isNotBlank()) {
                                    bypassIps += host
                                    java.net.InetAddress.getAllByName(host)
                                        .filterIsInstance<java.net.Inet4Address>()
                                        .forEach { addr ->
                                            val ip = addr.hostAddress.orEmpty()
                                            if (ip.isNotBlank() && ip !in bypassIps) bypassIps += ip
                                        }
                                }
                            }
                        }
                        val httpPort = mhr.listenPort.coerceIn(1024, 65535)
                        activeEndpointLabel = if (mhr.mode == MhrMode.TUNNEL) {
                            val target = if (mhr.scriptIds.isEmpty() && mhr.tunnelDirectWorker.isNotBlank()) "Direct Worker" else mhr.googleIp
                            "${mhr.mode.labelEn} • $target (SOCKS:$internalSocksPort)"
                        } else {
                            "${mhr.mode.labelEn} • ${mhr.googleIp} (HTTP:$httpPort / SOCKS:$internalSocksPort)"
                        }
                        startMhr(app, aether, mhr, internalSocksPort) { lastLogLineRef.set(it) }
                    }
                    ActiveSectionEngine.FIREFOX_VPN -> {
                        activeEndpointLabel = when (app.effectiveFirefoxBridgeMode()) {
                            "warp" -> "Mozilla Fastly (via WARP)"
                            "openrung" -> "Mozilla Fastly (via OpenRung)"
                            else -> "Mozilla Fastly (HTTP/2-3)"
                        }
                        startFirefoxVpnCore(
                            app = app,
                            aether = aether,
                            socksPort = internalSocksPort,
                            onBypassIps = { ips ->
                                ips.forEach { ip ->
                                    val clean = ip.trim()
                                    if (clean.isNotBlank() && !clean.startsWith("127.") && clean !in bypassIps) {
                                        bypassIps += clean
                                    }
                                }
                            },
                            onStage = { en, fa ->
                                if (_tunnelState.value is TunnelState.Connecting) {
                                    _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                                }
                            },
                        )
                    }
                    ActiveSectionEngine.PROTON -> {
                        activeEndpointLabel = when (AppSettings.normalizeProtonTransportMode(app.protonTransportMode)) {
                            "warp-wg" -> "Proton VPN (WARP → WireGuard)"
                            "wg-openrung" -> "Proton VPN (OpenRung → WireGuard)"
                            "wg-direct" -> "Proton VPN (Direct WireGuard)"
                            "stealth-warp" -> "Proton VPN (WARP → Stealth)"
                            "stealth-openrung" -> "Proton VPN (OpenRung → Stealth)"
                            else -> "Proton VPN (Direct Stealth)"
                        }
                        startProton(
                            app = app,
                            socksPort = internalSocksPort,
                            onBypassIps = { ips ->
                                ips.forEach { ip ->
                                    val clean = ip.trim()
                                    if (clean.isNotBlank() && !clean.startsWith("127.") && clean !in bypassIps) {
                                        bypassIps += clean
                                    }
                                }
                            },
                            onStage = { en, fa ->
                                if (_tunnelState.value is TunnelState.Connecting) {
                                    _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                                }
                            },
                        )
                    }
                    ActiveSectionEngine.TUNNELBEAR -> {
                        activeEndpointLabel = "TunnelBear (OpenVPN)"
                        startTunnelBearEngine(
                            app = app,
                            socksPort = internalSocksPort,
                            onEndpoint = { activeEndpointLabel = it },
                            onBypassIps = { ips ->
                                ips.forEach { ip ->
                                    val clean = ip.trim()
                                    if (clean.isNotBlank() && !clean.startsWith("127.") && clean !in bypassIps) {
                                        bypassIps += clean
                                    }
                                }
                            },
                            onStage = { en, fa ->
                                if (_tunnelState.value is TunnelState.Connecting) {
                                    _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                                }
                            },
                        )
                    }
                    ActiveSectionEngine.OPENRUNG -> {
                        activeEndpointLabel = "OpenRung (VLESS Reality)"
                        startOpenRung(
                            app = app,
                            socksPort = internalSocksPort,
                            onEndpoint = { activeEndpointLabel = it },
                            onRelayIps = { ips ->
                                ips.forEach { ip ->
                                    val clean = ip.trim()
                                    if (clean.isNotBlank() && clean !in bypassIps) {
                                        bypassIps += clean
                                    }
                                }
                            },
                            onStage = { en, fa ->
                                if (_tunnelState.value is TunnelState.Connecting) {
                                    _tunnelState.value = TunnelState.Connecting(section, en, fa, "127.0.0.1:$gatewaySocksPort")
                                }
                            },
                        )
                    }
                    ActiveSectionEngine.PNIFOX_CORE -> {
                        activeEndpointLabel = when {
                            app.pnifoxCoreCleanExitEngine.equals("NONE", ignoreCase = true) -> "PNIFOX Core v1.0.1 (Direct MASQUE)"
                            app.pnifoxCoreTurboDualExit -> "PNIFOX Core v1.0.1 (Native MASQUE 3-Lane)"
                            else -> "PNIFOX Core v1.0.1 (Auto-Pilot)"
                        }
                        startPnifoxCore(app, aether, internalSocksPort)
                    }
                    ActiveSectionEngine.DNS -> {
                        val cleanDnsHost = IranPresetsCatalog.extractDnsHostOrIp(dns.resolverAddress)
                        if (IranPresetsCatalog.isValidIpv4(cleanDnsHost)) bypassIps += cleanDnsHost
                        activeEndpointLabel = when (dns.engineType) {
                            DnsEngineType.AUTO_TUNNEL -> "Auto DNS • ${dns.resolverAddress}"
                            DnsEngineType.DNS_CHANGER -> "DNS Changer • ${dns.resolverAddress}"
                            DnsEngineType.CUSTOM_DNSTT -> "${dns.nameserver} (${dns.innerProtocol.label})"
                        }
                        startDns(dns, app, aether, internalSocksPort) { lastLogLineRef.set(it) }
                    }
                }

                val isDnsChangerOnly = IranPresetsCatalog.isDnsOnlyTunnel(section, dns, persisted.gamingSettings)
                val cleanGamingIp = IranPresetsCatalog.sanitizeGamingDnsIp(persisted.gamingSettings.selectedDnsIp)
                val overrideResolver = when {
                    section == ActiveSectionEngine.GAMING && persisted.gamingSettings.mode == GamingMode.DNS_ANTI_SANCTION -> cleanGamingIp
                    section == ActiveSectionEngine.DNS && dns.engineType == DnsEngineType.DNS_CHANGER ->
                        dns.resolverAddress.ifBlank { "1.1.1.1" }
                    else -> null
                }
                val secondaryOverrideResolver = when {
                    section == ActiveSectionEngine.GAMING && persisted.gamingSettings.mode == GamingMode.DNS_ANTI_SANCTION ->
                        DnsE2EScanner.pairedSecondaryFor(cleanGamingIp).ifBlank { null }
                    section == ActiveSectionEngine.DNS && dns.engineType == DnsEngineType.DNS_CHANGER ->
                        dns.secondaryResolverAddress.trim().ifBlank { null }
                    else -> null
                }

                if (err != null) {
                    logs.append("Controller", LogLevel.ERROR, "Core failed: ${lastLogLineRef.get().ifBlank { err.toString() }}")
                    disconnectSync(updateState = false)
                    emitTunnelError(section, err)
                    if (!fromAutoRecovery && !fastScan && !userRequestedDisconnect && app.autoReconnectOnNetworkChange && isRetryableConnectionError(err)) {
                        scheduleAutoRecovery(section, lastLogLineRef.get().ifBlank { err.toString() })
                    }
                    return@withLock
                }

                val clashSecret = WindowsSecurityHelper.generateSessionToken()
                val clashPort = pickFreeLocalPort(19090)

                if (isMhrProxyOnly) {
                    // Proxy-only mode: expose MHR's own listeners directly without changing system proxy
                    activeHttpGatewayPort = if (mhr.mode == MhrMode.TUNNEL) null else mhr.listenPort.coerceIn(1024, 65535)
                    activeSocksGatewayPort = internalSocksPort
                    if (mhr.mode == MhrMode.TUNNEL) {
                        logs.append("MHR-Tunnel", LogLevel.INFO, "Proxy Only active -> SOCKS5 :$internalSocksPort")
                    } else {
                        logs.append("MHR", LogLevel.INFO, "Proxy Only active -> HTTP :${activeHttpGatewayPort} | SOCKS5 :$internalSocksPort")
                    }
                } else {
                    // Unified sing-box gateway for BOTH System Proxy and Wintun TUN modes:
                    // ensures HTTP/SOCKS5 parity (fixes Psiphon/DNSTT HTTP routing) AND live speed telemetry + rulesets!
                    val sbExe = coreLocator.binaryFile("sing-box.exe")
                    val wintun = coreLocator.binaryFile("wintun.dll")
                    val needWintun = WindowsPrivilegeHelper.isWindows() && tunMode == WindowsTunnelMode.TUN_WINTUN
                    if (!sbExe.exists() || (needWintun && !wintun.exists())) {
                        disconnectSync(updateState = false)
                        _tunnelState.value = TunnelState.Error(
                            section,
                            ConnectionError.MissingBinary(
                                if (WindowsPrivilegeHelper.isWindows()) "sing-box.exe / wintun.dll" else "sing-box",
                                sbExe.absolutePath,
                                if (WindowsPrivilegeHelper.isWindows()) "Run scripts/fetch-windows-cores.ps1" else "Run scripts/fetch-linux-cores.sh",
                            ),
                        )
                        return@withLock
                    }

                    val gatewayFile = File(
                        store.runtimeDir,
                        if (tunMode == WindowsTunnelMode.TUN_WINTUN) "win-tun-bridge.json" else "win-gateway.json",
                    )
                    val isFirefoxVpn = section == ActiveSectionEngine.FIREFOX_VPN
                    val isPnifoxCore = section == ActiveSectionEngine.PNIFOX_CORE
                    val isOpenRung = section == ActiveSectionEngine.OPENRUNG
                    val isProton = section == ActiveSectionEngine.PROTON
                    val isMhr = section == ActiveSectionEngine.MHR
                    val isAetherTcpOnly = section == ActiveSectionEngine.AETHER && (
                        aether.psiphonEnabled ||
                            aether.torEnabled ||
                            app.exitNode == ExitNode.PSIPHON ||
                            app.exitNode == ExitNode.TOR ||
                            app.activePreset == OneTapPreset.WARP_TO_PSIPHON ||
                            app.activePreset == OneTapPreset.PSIPHON_AKAMAI_CDN ||
                            app.activePreset == OneTapPreset.WARP_TO_TOR
                        )
                    val perEngineDns = app.perEngineDnsOverrides[section.name]?.trim()?.ifBlank { null }
                    val effectiveResolver = when {
                        overrideResolver != null -> overrideResolver
                        perEngineDns != null -> perEngineDns
                        else -> app.effectiveDnsFor(section)
                    }
                    val isTunnelBearChained = section == ActiveSectionEngine.TUNNELBEAR &&
                        !app.tunnelBearTransportMode.equals("direct", ignoreCase = true)
                    val isFirefoxChained = section == ActiveSectionEngine.FIREFOX_VPN &&
                        app.effectiveFirefoxBridgeMode() != "direct"
                    val isAetherDoubleEncap = section == ActiveSectionEngine.AETHER && (
                        aether.protocol == AetherProtocol.MASQUE_IN_MASQUE ||
                            aether.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE ||
                            aether.protocol == AetherProtocol.WARP_IN_WARP ||
                            isAetherTcpOnly
                        )
                    val effectiveTunApp = when {
                        section == ActiveSectionEngine.OPENRUNG -> app.copy(mtu = app.mtu.coerceAtMost(1280))
                        section == ActiveSectionEngine.PROTON -> app.copy(mtu = app.mtu.coerceAtMost(1280))
                        section == ActiveSectionEngine.TUNNELBEAR -> app.copy(mtu = app.mtu.coerceAtMost(1280))
                        isFirefoxChained -> app.copy(mtu = app.mtu.coerceAtMost(1280))
                        isAetherDoubleEncap -> app.copy(mtu = app.mtu.coerceAtMost(1280))
                        section == ActiveSectionEngine.GAMING -> app.copy(mtu = persisted.gamingSettings.udpMtu.coerceIn(1280, 1420))
                        else -> app
                    }
                    val bypassSnapshot = synchronized(bypassIps) { bypassIps.toList() }
                    val gatewayJson = if (tunMode == WindowsTunnelMode.TUN_WINTUN) {
                        WindowsTunConfigBuilder.buildTunBridgeConfig(
                            appSettings = effectiveTunApp,
                            socksPort = internalSocksPort,
                            clashApiPort = clashPort,
                            clashSecret = clashSecret,
                            bypassTargetIps = bypassSnapshot,
                            dnsChangerOnly = isDnsChangerOnly,
                            overrideResolver = effectiveResolver,
                            secondaryOverrideResolver = secondaryOverrideResolver,
                            rejectQuic = isFirefoxVpn || isPnifoxCore || isOpenRung || isProton || isMhr || isTunnelBearChained || isAetherTcpOnly,
                        )
                    } else {
                        WindowsTunConfigBuilder.buildSystemGatewayConfig(
                            appSettings = app,
                            socksListenPort = gatewaySocksPort,
                            httpListenPort = gatewayHttpPort,
                            upstreamSocksPort = internalSocksPort,
                            clashApiPort = clashPort,
                            clashSecret = clashSecret,
                            bypassTargetIps = bypassSnapshot,
                            dnsChangerOnly = isDnsChangerOnly,
                            overrideResolver = effectiveResolver,
                            secondaryOverrideResolver = secondaryOverrideResolver,
                        )
                    }
                    gatewayFile.writeText(gatewayJson, Charsets.UTF_8)

                    if (userRequestedDisconnect) {
                        disconnectSync(updateState = false)
                        return@withLock
                    }
                    val gwProc = ProcessBuilder(sbExe.absolutePath, "run", "-c", gatewayFile.absolutePath)
                        .directory(sbExe.parentFile)
                        .redirectErrorStream(true)
                        .apply {
                            environment().putIfAbsent("GOGC", "50")
                            environment().putIfAbsent("GOMEMLIMIT", "160MiB")
                        }
                        .start()
                    gatewayProcess = gwProc
                    val isWinOs = WindowsPrivilegeHelper.isWindows()
                    val gwTag = if (tunMode == WindowsTunnelMode.TUN_WINTUN) (if (isWinOs) "WinTUN" else "LinuxTUN") else (if (isWinOs) "WinGateway" else "LinuxGateway")
                    pumpProcessOutput(gwTag, gwProc) { lastLogLineRef.set(it) }

                    if (tunMode == WindowsTunnelMode.TUN_WINTUN) {
                        delay(700L)
                        if (!gwProc.isAlive) {
                            disconnectSync(updateState = false)
                            val tunErrHint = if (isWinOs) {
                                "Windows Wintun failed to start (run as Administrator). ${lastLogLineRef.get()}"
                            } else {
                                "Linux TUN failed to start (run with sudo -E or root privileges). ${lastLogLineRef.get()}"
                            }
                            logs.append(gwTag, LogLevel.ERROR, tunErrHint)
                            emitTunnelError(
                                section,
                                ConnectionError.ProcessExited(-1, tunErrHint),
                            )
                            return@withLock
                        }
                        activeSocksGatewayPort = internalSocksPort
                        logs.append(
                            gwTag,
                            LogLevel.INFO,
                            if (isWinOs) "Wintun adapter 'pnifox-tun' active for all Windows apps & games."
                            else "Linux TUN interface 'pnifox-tun' active for all system apps & games.",
                        )
                    } else {
                        val gwErr = awaitSocksReady(gwTag, gwProc, gatewaySocksPort, timeoutMs = 8_000L)
                        if (gwErr != null) {
                            logs.append(gwTag, LogLevel.ERROR, "Gateway failed: ${gwErr.reasonEn}")
                            disconnectSync(updateState = false)
                            emitTunnelError(section, gwErr)
                            return@withLock
                        }
                        if (userRequestedDisconnect) {
                            disconnectSync(updateState = false)
                            return@withLock
                        }
                        activeHttpGatewayPort = gatewayHttpPort
                        activeSocksGatewayPort = gatewaySocksPort
                        systemProxy.apply(httpPort = gatewayHttpPort, bypassIran = app.bypassIranEnabled, customDirectRules = app.customDirectRules).onFailure { ex ->
                            logs.append("SystemProxy", LogLevel.WARN, "System proxy apply note: ${ex.message}")
                        }.onSuccess {
                            logs.append("SystemProxy", LogLevel.INFO, "${if (isWinOs) "Windows" else "Desktop"} System Proxy set to 127.0.0.1:$gatewayHttpPort (SOCKS5 :$gatewaySocksPort)")
                        }
                    }

                    startClashTrafficMonitor(clashPort = clashPort, clashSecret = clashSecret)
                }

                val exposedSocksPort = if (isMhrProxyOnly || tunMode == WindowsTunnelMode.TUN_WINTUN) internalSocksPort else gatewaySocksPort
                val activeDnsLabel = if (section == ActiveSectionEngine.GAMING) {
                    IranPresetsCatalog.sanitizeGamingDnsIp(persisted.gamingSettings.selectedDnsIp)
                } else {
                    app.effectiveDnsFor(section)
                }
                val modeStr = if (persisted.windowsTunnelMode == WindowsTunnelMode.TUN_WINTUN) (if (WindowsPrivilegeHelper.isWindows()) "Wintun VPN" else "Linux TUN") else "System Proxy"
                val netSummary = "$modeStr • DNS $activeDnsLabel" + if (app.bypassIranEnabled) " • Bypass IR" else ""
                val connected = TunnelState.Connected(
                    section = section,
                    engine = engine,
                    localSocksPort = exposedSocksPort,
                    activeEndpoint = activeEndpointLabel,
                    resolvedIp = bypassIps.firstOrNull().orEmpty(),
                    pingMs = profile?.lastPingMs,
                    connectedAtEpochMs = System.currentTimeMillis(),
                    exitIp = discoveredExitIp,
                    exitLocation = discoveredExitLoc.ifBlank { ir.pnifox.core.model.CountryFlagHelper.extractCountryCode(activeEndpointLabel).orEmpty() },
                    activeDnsSummary = activeDnsLabel,
                    networkChangeSummary = netSummary,
                )
                _tunnelState.value = connected

                if (!fastScan) {
                    startConnectionWatchdog(section)
                }

                delay(800L)
                refreshActiveRealDelay()
                val exitPair = withContext(Dispatchers.IO) {
                    if (isDnsChangerOnly) {
                        RealDelaySocketProber.fetchExitIpDirect()
                    } else {
                        // Never fall back to unproxied ISP direct probe for VPN/Proxy sections (leaks real ISP IP).
                        RealDelaySocketProber.fetchExitIpViaSocks5("127.0.0.1", exposedSocksPort)
                    }
                }
                if (exitPair != null) {
                    val cur = _tunnelState.value
                    if (cur is TunnelState.Connected) {
                        _tunnelState.value = cur.copy(exitIp = exitPair.first, exitLocation = exitPair.second.ifBlank { cur.exitLocation })
                        logs.append("ExitIP", LogLevel.INFO, "Connected Exit IP: ${exitPair.first} (${exitPair.second})")
                    }
                }
            }
        }

    private suspend fun startAether(
        app: AppSettings,
        aether: AetherSettings,
        coreSocksPort: Int,
        onStage: (String, String) -> Unit,
        onDiscovered: (String, Int) -> Unit,
        onLastLine: (String) -> Unit,
        onExitInfo: (String, String) -> Unit = { _, _ -> },
        onBypassIp: (String) -> Unit = {},
        forceFreshScan: Boolean = false,
        bindTimeoutOverrideMs: Long? = null,
        allowIdentityResetRetry: Boolean = true,
        allowPsiphonCacheRetry: Boolean = true,
    ): ConnectionError? {
        val bin = coreLocator.binaryFile("aether.exe")
        if (!bin.exists()) {
            val isWin = WindowsPrivilegeHelper.isWindows()
            return ConnectionError.MissingBinary(
                if (isWin) "aether.exe" else "aether",
                bin.absolutePath,
                if (isWin) "Run scripts/fetch-windows-cores.ps1" else "Run scripts/fetch-linux-cores.sh",
            )
        }
        ensureDesktopPortFree(coreSocksPort)
        val dir = store.aetherDir
        WindowsSecurityHelper.hardenDirectoryAcl(dir)
        File(dir, "aether.toml").apply { if (!exists()) createNewFile() }

        // Isolate internal listener to strictly localhost on coreSocksPort; sing-box gateway handles public/LAN/HTTP/stats
        val innerAether = aether.copy(
            localSocksPort = coreSocksPort,
            innerAetherBindPort = if (aether.innerAetherBindPort == coreSocksPort) coreSocksPort - 1 else aether.innerAetherBindPort,
        )
        val innerApp = app.copy(allowLan = false)

        val usesPsiphon = argBuilder.isPsiphonActive(innerApp, innerAether)
        val psiphonStandalone = argBuilder.isStandaloneCdnActive(innerApp, innerAether)
        val usesTor = argBuilder.isTorActive(innerApp, innerAether)

        val routesFile = argBuilder.writeRoutesFileIfNeeded(innerApp, dir)
        if (psiphonStandalone) {
            return startWindowsStandaloneCdnCascade(
                bin = bin,
                dir = dir,
                innerApp = innerApp,
                innerAether = innerAether,
                coreSocksPort = coreSocksPort,
                routesFile = routesFile,
                onStage = onStage,
                onDiscovered = onDiscovered,
                onBypassIp = onBypassIp,
                onLastLine = onLastLine,
                onExitInfo = onExitInfo,
            )
        }
        val effectiveAether = if (innerAether.echEnabled && innerAether.smartEchBootstrap && innerAether.echBase64Override.isBlank()) {
            onStage("Bootstrapping ECH config (DoH / DoT / Port-53)...", "در حال دریافت هوشمند ECH از شبکه...")
            val bootstrapped = withContext(Dispatchers.IO) {
                EchBootstrapResolver.resolveEchConfig(
                    targetDomain = innerAether.echDomain.ifBlank { "cloudflare-ech.com" },
                    customDohOrDns = innerAether.echDns,
                    onLog = { msg -> logs.append("ECH-Bootstrap", LogLevel.INFO, msg) },
                )
            }
            if (bootstrapped != null) {
                innerAether.copy(echBase64Override = bootstrapped.echConfigBase64)
            } else {
                innerAether
            }
        } else {
            innerAether
        }
        val usesMasqueProto = effectiveAether.protocol == AetherProtocol.MASQUE ||
            effectiveAether.protocol == AetherProtocol.MASQUE_IN_MASQUE ||
            effectiveAether.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE
        val finalAether = if (usesMasqueProto) {
            var tuned = effectiveAether
            if (tuned.scanMode == ir.pnifox.core.model.AetherScanMode.TURBO) {
                tuned = tuned.copy(scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED)
            }
            if (tuned.noizeProfile == AetherNoizeProfile.FIREWALL) {
                tuned = tuned.copy(noizeProfile = AetherNoizeProfile.GFW)
            }
            if (tuned != effectiveAether) {
                logs.append("AETHER", LogLevel.INFO, "Upgraded desktop MASQUE scan to --scan ${tuned.scanMode.cliValue} --noize ${tuned.noizeProfile.cliValue} for stronger first-shot discovery.")
            }
            tuned
        } else {
            effectiveAether
        }
        // AetherArgBuilder only forces --peer when manual endpointIp is set; when blank, Aether runs --scan (needs >15s).
        val hasManualPeer = finalAether.endpointIp.isNotBlank()
        val usingCachedAttempt = !forceFreshScan && hasManualPeer && !psiphonStandalone
        val hasGlobalIpv6 = AetherArgBuilder.hasRoutableGlobalIpv6()
        if (!hasGlobalIpv6 && (finalAether.ipVersion != ir.pnifox.core.model.IpVersionMode.V4 || innerApp.ipv6Enabled)) {
            logs.append("AETHER", LogLevel.WARN, "No native IPv6 route detected on this network — auto-switching Aether scan to IPv4 (saved preference preserved).")
        }
        val args = argBuilder.buildRunArgs(
            appSettings = innerApp,
            aether = finalAether,
            nativeDir = coreLocator.resolveCoresDirectory().absolutePath,
            workDir = dir,
            psiphonServersDatPath = null,
            routesFile = routesFile,
            exposeLocalHttpProxy = false,
            forceFreshScan = forceFreshScan,
            hasGlobalIpv6 = hasGlobalIpv6,
        )

        val cmd = listOf(bin.absolutePath) + args
        logs.append("AETHER", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine("Launching: ${cmd.joinToString(" ")}"))
        onStage(
            if (psiphonStandalone) "Dialing Akamai / Psiphon CDN..." else "AETHER handshaking (MASQUE / WARP)...",
            if (psiphonStandalone) "در حال اتصال از طریق Akamai CDN..." else "در حال برقراری اتصال AETHER...",
        )

        if (usesPsiphon) {
            killOrphanedPsiphonWindows()
        }
        val pb = ProcessBuilder(cmd).directory(bin.parentFile).redirectErrorStream(true)
        val curPath = pb.environment()["PATH"].orEmpty()
        pb.environment()["PATH"] = "${bin.parentFile.absolutePath}${File.pathSeparator}$curPath"
        pb.environment().putIfAbsent("GOGC", "50")
        pb.environment().putIfAbsent("GOMEMLIMIT", "160MiB")
        val proc = pb.start()
        coreProcess = proc
        var procRetained = false
        try {

        val psiphonReverse = usesPsiphon && argBuilder.effectivePsiphonMode(innerApp, finalAether).isReverse
        val coreTunnelReady = AtomicBoolean(false)
        val secondaryTunnelReady = AtomicBoolean(!(usesPsiphon || usesTor))
        val detectedExitLocation = AtomicBoolean(false)
        val cachedFailedEarly = AtomicBoolean(false)
        val identityRejectedEarly = AtomicBoolean(false)
        val identityRejectHits = java.util.concurrent.atomic.AtomicInteger(0)
        val latestLineRef = java.util.concurrent.atomic.AtomicReference("")

        val peerPattern = Regex("""(\d{1,3}(?:\.\d{1,3}){3}):(\d+)""")
        val exitPattern = Regex(
            """(?:psiphon through the tunnel exit|tor through the tunnel exit|masque exit|tunnel exit):\s*([0-9a-fA-F:.]+),\s*([^,\n]+)""",
            RegexOption.IGNORE_CASE,
        )
        pumpProcessOutput("AETHER", proc) { line ->
            latestLineRef.set(line)
            onLastLine(line)
            if (allowIdentityResetRetry && !psiphonStandalone && isIdentityRejectionLine(line)) {
                val hits = identityRejectHits.incrementAndGet()
                // Aether v2.5.0 auto-reconnects on transient H2 status: 400; only wipe identity immediately on 401/403/corrupt or repeated failures.
                val hardHttpReject = line.contains("status: 401", ignoreCase = true) ||
                    line.contains("status 401", ignoreCase = true) ||
                    line.contains("status: 403", ignoreCase = true) ||
                    line.contains("status 403", ignoreCase = true) ||
                    line.contains("invalid identity", ignoreCase = true) ||
                    line.contains("failed to parse masque", ignoreCase = true)
                if (hardHttpReject || hits >= 3) {
                    identityRejectedEarly.set(true)
                    cachedFailedEarly.set(true)
                }
            }
            if (usingCachedAttempt && (
                    line.contains("tunnel startup timed out", ignoreCase = true) ||
                        line.contains("data-plane validation timed out", ignoreCase = true)
                    )
            ) {
                cachedFailedEarly.set(true)
            }
            if (line.contains("[+] socks5 server listening on", ignoreCase = true) ||
                line.contains("tunnel validated", ignoreCase = true) ||
                line.contains("[+] psiphon is ready", ignoreCase = true) ||
                line.contains("[+] tor is ready", ignoreCase = true)
            ) {
                coreTunnelReady.set(true)
            }
            exitPattern.find(line)?.let { m ->
                val exIp = m.groupValues[1].trim()
                val exLoc = m.groupValues[2].trim()
                if (exIp.isNotBlank()) {
                    onExitInfo(exIp, exLoc)
                }
            }
            if (!psiphonStandalone && (line.contains("registering", ignoreCase = true) || line.contains("no warp identity", ignoreCase = true))) {
                onStage("Registering WARP identity...", "در حال ثبت هویت WARP...")
            } else if (!psiphonStandalone && line.contains("scanning", ignoreCase = true)) {
                onStage("Scanning clean WARP endpoints...", "در حال اسکن اندپوینت تمیز...")
            } else if (usesPsiphon && line.contains("psiphon", ignoreCase = true) && !secondaryTunnelReady.get()) {
                onStage(
                    if (psiphonStandalone) "Dialing Akamai / Psiphon CDN..." else "Dialing Psiphon inside WARP tunnel...",
                    if (psiphonStandalone) "در حال برقراری اتصال Akamai / سایفون..." else "در حال اتصال سایفون از داخل تونل WARP...",
                )
            } else if (usesTor && line.contains("tor", ignoreCase = true) && !secondaryTunnelReady.get()) {
                onStage("Bootstrapping Tor inside WARP...", "در حال راه‌اندازی Tor از داخل WARP...")
            }

            if (usesPsiphon && psiphonReverse && (
                    line.contains("[+] socks5 server listening on", ignoreCase = true) ||
                        line.contains("tunnel validated", ignoreCase = true)
                    )
            ) {
                secondaryTunnelReady.set(true)
                coreTunnelReady.set(true)
            } else if (usesPsiphon && !psiphonReverse && (
                    line.contains("[+] psiphon is ready", ignoreCase = true) ||
                        line.contains("psiphon through the tunnel", ignoreCase = true) ||
                        line.contains("tunnel exit:", ignoreCase = true)
                    )
            ) {
                secondaryTunnelReady.set(true)
                coreTunnelReady.set(true)
                detectedExitLocation.set(true)
            }
            if (usesTor && (line.contains("[+] tor is ready", ignoreCase = true) ||
                    line.contains("Bootstrapped 100%", ignoreCase = true) ||
                    line.contains("tor through the tunnel", ignoreCase = true))
            ) {
                secondaryTunnelReady.set(true)
                coreTunnelReady.set(true)
                detectedExitLocation.set(true)
            }

            ConnectionStatusNarrator.fromLogLine(line)?.let { funStage ->
                onStage(funStage.en, funStage.fa)
            }
            if (line.contains("tryDatastoreOpenDB", ignoreCase = true)) {
                runCatching { File(store.aetherDir, "psiphon-cache").deleteRecursively() }
            }
            if (line.contains("using cloudflare edge", ignoreCase = true) ||
                line.contains("using gateway", ignoreCase = true) ||
                line.contains("selected endpoint", ignoreCase = true) ||
                line.contains("selected wireguard", ignoreCase = true) ||
                line.contains("selected masque", ignoreCase = true) ||
                line.contains("best gateway", ignoreCase = true) ||
                line.contains("best endpoint", ignoreCase = true)
            ) {
                peerPattern.find(line)?.let { m ->
                    val ip = m.groupValues[1]
                    val octets = ip.split('.').mapNotNull { it.toIntOrNull() }
                    val validPublicV4 = octets.size == 4 && octets.all { it in 0..255 } &&
                        octets[0] !in setOf(0, 10, 127) &&
                        !(octets[0] == 172 && octets[1] in 16..31) &&
                        !(octets[0] == 192 && octets[1] == 168) &&
                        !(octets[0] == 169 && octets[1] == 254) &&
                        !(octets[0] == 198 && octets[1] in 18..19) &&
                        octets[0] < 224
                    val rawPort = m.groupValues[2].toIntOrNull()?.takeIf { it in 1..65535 } ?: 443
                    val safePort = if (usesMasqueProto && finalAether.masqueTransport == MasqueTransport.HTTP2 && rawPort !in setOf(443, 8443)) {
                        443
                    } else {
                        rawPort
                    }
                    if (validPublicV4) {
                        onDiscovered(ip, safePort)
                    }
                }
            }
        }

        val bindTimeout = bindTimeoutOverrideMs ?: if (usingCachedAttempt) {
            if (usesPsiphon || usesTor) 45_000L else 15_000L
        } else {
            90_000L
        }
        val bindErr = awaitSocksReady(
            tag = "AETHER",
            proc = proc,
            socksPort = coreSocksPort,
            timeoutMs = bindTimeout,
            extraReadyCheck = { coreTunnelReady.get() },
            earlyAbortCheck = { cachedFailedEarly.get() },
        )
        val effectiveErr: ConnectionError? = when {
            cachedFailedEarly.get() -> ConnectionError.HandshakeTimeout("Cached endpoint failed validation early. ${latestLineRef.get()}")
            bindErr != null -> bindErr
            (usesPsiphon || usesTor) && !secondaryTunnelReady.get() -> {
                val subName = if (usesPsiphon) "Psiphon" else "Tor"
                onStage("Waiting for $subName exit tunnel...", "در انتظار آماده شدن خروجی $subName...")
                val subDeadline = System.currentTimeMillis() + if (usingCachedAttempt) 22_000L else 45_000L
                while (System.currentTimeMillis() < subDeadline && proc.isAlive) {
                    if (secondaryTunnelReady.get() || detectedExitLocation.get() || cachedFailedEarly.get()) break
                    delay(400L)
                }
                if (!proc.isAlive) {
                    ConnectionError.ProcessExited(proc.exitValue(), latestLineRef.get().ifBlank { "$subName exited unexpectedly before establishing tunnel." })
                } else if (!secondaryTunnelReady.get()) {
                    val probeOk = withContext(Dispatchers.IO) {
                        RealDelaySocketProber.probeHttp204ViaSocks5("127.0.0.1", coreSocksPort, timeoutMs = 6000) != null
                    }
                    if (!probeOk) {
                        ConnectionError.HandshakeTimeout(
                            if (usesPsiphon) {
                                "Psiphon did not finish connecting inside WARP. ${latestLineRef.get()}"
                            } else {
                                "Tor did not bootstrap in time. ${latestLineRef.get()}"
                            },
                        )
                    } else null
                } else null
            }
            else -> null
        }

        if (effectiveErr != null && identityRejectedEarly.get() && allowIdentityResetRetry && !psiphonStandalone && !userRequestedDisconnect && currentCoroutineContext().isActive) {
            onStage("WARP/MASQUE key rejected — registering fresh key... 🔑", "کلید WARP/MASQUE رد شد — در حال ساخت کلید تازه... 🔑")
            logs.append("AETHER", LogLevel.WARN, "Detected rejected/expired WARP/MASQUE key (400/0x102) on desktop; resetting identity files & retrying...")
            resetAetherIdentities()
            store.updateAetherSettings { cur -> cur.copy(lastScannedEndpointIp = "") }
            killProcessTree(proc)
            if (usesPsiphon) killOrphanedPsiphonWindows()
            delay(350L)
            return startAether(
                app = app,
                aether = effectiveAether,
                coreSocksPort = coreSocksPort,
                onStage = onStage,
                onDiscovered = onDiscovered,
                onLastLine = onLastLine,
                onExitInfo = onExitInfo,
                onBypassIp = onBypassIp,
                forceFreshScan = true,
                allowIdentityResetRetry = false,
                allowPsiphonCacheRetry = allowPsiphonCacheRetry,
            )
        }

        if (effectiveErr is ConnectionError.ProcessExited && usesPsiphon && allowPsiphonCacheRetry &&
            !userRequestedDisconnect && currentCoroutineContext().isActive &&
            (latestLineRef.get().contains("tryDatastoreOpenDB", ignoreCase = true) ||
                latestLineRef.get().contains("psiphon stopped before it was ready", ignoreCase = true))
        ) {
            onStage("Psiphon cache locked — resetting & retrying! 🔧", "کش سایفون قفل شده بود، پاکسازی و تلاش مجدد... 🔧")
            logs.append("AETHER", LogLevel.WARN, "Detected Psiphon datastore lock timeout on desktop; killing orphans, purging psiphon-cache, and retrying...")
            killProcessTree(proc)
            killOrphanedPsiphonWindows()
            runCatching { File(store.aetherDir, "psiphon-cache").deleteRecursively() }
            delay(400L)
            return startAether(
                app = app,
                aether = effectiveAether,
                coreSocksPort = coreSocksPort,
                onStage = onStage,
                onDiscovered = onDiscovered,
                onLastLine = onLastLine,
                onExitInfo = onExitInfo,
                onBypassIp = onBypassIp,
                forceFreshScan = forceFreshScan,
                bindTimeoutOverrideMs = bindTimeoutOverrideMs,
                allowIdentityResetRetry = allowIdentityResetRetry,
                allowPsiphonCacheRetry = false,
            )
        }

        if (effectiveErr != null && usingCachedAttempt && bindTimeoutOverrideMs == null && !userRequestedDisconnect && currentCoroutineContext().isActive) {
            onStage("Cached IP unresponsive — scanning fresh endpoint... 🔍", "آی‌پی قبلی جواب نداد، داره سریع آی‌پی تازه اسکن می‌کنه... 🔍")
            logs.append("AETHER", LogLevel.WARN, "Cached endpoint failed fast on desktop; clearing stale cache & retrying with fresh scan...")
            store.updateAetherSettings { cur ->
                val isAutoCached = cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                cur.copy(
                    lastScannedEndpointIp = "",
                    endpointIp = if (isAutoCached) "" else cur.endpointIp,
                    scanForEndpoint = if (isAutoCached) true else cur.scanForEndpoint,
                )
            }
            killProcessTree(proc)
            if (usesPsiphon) killOrphanedPsiphonWindows()
            return startAether(
                app = app,
                aether = effectiveAether,
                coreSocksPort = coreSocksPort,
                onStage = onStage,
                onDiscovered = onDiscovered,
                onLastLine = onLastLine,
                onExitInfo = onExitInfo,
                onBypassIp = onBypassIp,
                forceFreshScan = true,
                allowIdentityResetRetry = allowIdentityResetRetry,
                allowPsiphonCacheRetry = allowPsiphonCacheRetry,
            )
        }

        if (effectiveErr == null && proc.isAlive && !userRequestedDisconnect && currentCoroutineContext().isActive) {
            onStage("Verifying live tunnel traffic...", "در حال تایید عبور واقعی ترافیک از اندپوینت...")
            val preConnectTimeoutMs = if (usesPsiphon || usesTor) 4000 else 2800
            val preConnectMs = withContext(Dispatchers.IO) {
                RealDelaySocketProber.probeHttp204ViaSocks5(
                    socksHost = "127.0.0.1",
                    socksPort = coreSocksPort,
                    timeoutMs = preConnectTimeoutMs,
                    fastSingleTarget = false,
                )
            }
            val canFallbackToMasqueH2 = (usesMasqueProto && finalAether.masqueTransport != MasqueTransport.HTTP2) ||
                (!usesMasqueProto && !finalAether.psiphonMode.isStandalone)
            if (preConnectMs != null) {
                logs.append("AETHER", LogLevel.INFO, "Desktop pre-connect live data-plane verified (${preConnectMs}ms) before entering Connected state.")
            } else if (canFallbackToMasqueH2) {
                val udpKind = if (usesMasqueProto) "H3/UDP" else "WireGuard UDP"
                logs.append("AETHER", LogLevel.WARN, "Desktop pre-connect verification failed on $udpKind (handshake succeeded but stateful DPI dropped HTTP traffic) — switching directly to MASQUE HTTP/2 TCP (--h2 --noize gfw) before connecting...")
                onStage(
                    if (usesMasqueProto) "UDP throttled — switching directly to MASQUE TCP (H2)..." else "WireGuard UDP blocked — switching to MASQUE TCP (H2)...",
                    if (usesMasqueProto) "ترافیک UDP محدود است — سوییچ مستقیم به MASQUE TCP (H2)..." else "ترافیک UDP وایرگارد مسدود است — سوییچ مستقیم به MASQUE TCP (H2)...",
                )
                val keepManualPin = usesMasqueProto && finalAether.endpointIp.isNotBlank() && finalAether.endpointIp != finalAether.lastScannedEndpointIp
                store.updateAetherSettings { cur ->
                    val isAutoCached = cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                    if (isAutoCached) cur.copy(endpointIp = "", lastScannedEndpointIp = "", scanForEndpoint = true) else cur
                }
                killProcessTree(proc)
                if (coreProcess === proc) coreProcess = null
                if (usesPsiphon) killOrphanedPsiphonWindows()
                if (usesTor) killOrphanedTorDesktop()
                ensureDesktopPortFree(coreSocksPort, timeoutMs = 1_500L)
                procRetained = true
                return startAether(
                    app = app,
                    aether = finalAether.copy(
                        protocol = if (usesMasqueProto) finalAether.protocol else AetherProtocol.MASQUE,
                        masqueTransport = MasqueTransport.HTTP2,
                        noizeProfile = AetherNoizeProfile.GFW,
                        scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                        endpointIp = if (keepManualPin) finalAether.endpointIp else "",
                    ),
                    coreSocksPort = coreSocksPort,
                    onStage = onStage,
                    onDiscovered = onDiscovered,
                    onLastLine = onLastLine,
                    onExitInfo = onExitInfo,
                    onBypassIp = onBypassIp,
                    forceFreshScan = !keepManualPin,
                    allowIdentityResetRetry = allowIdentityResetRetry,
                    allowPsiphonCacheRetry = allowPsiphonCacheRetry,
                )
            }
        }

        if (effectiveErr == null && proc.isAlive && !userRequestedDisconnect && currentCoroutineContext().isActive) {
            procRetained = true
        }
        return effectiveErr?.let {
            ir.pnifox.core.vpn.ConnectionErrorAdvisor.diagnose(
                rawError = it,
                lastLogLine = latestLineRef.get(),
                usePsiphon = usesPsiphon,
                isAkamaiCdn = false,
                isMasqueHttp2 = finalAether.masqueTransport == MasqueTransport.HTTP2,
            )
        }
        } finally {
            if (!procRetained) {
                killProcessTree(proc)
                if (coreProcess === proc) coreProcess = null
            }
        }
    }

    private fun emitTunnelError(section: ActiveSectionEngine, rawError: ConnectionError) {
        val prev = _tunnelState.value as? TunnelState.Connecting
        val stageEn = prev?.stageLabelEn.orEmpty()
        val stageFa = prev?.stageLabelFa.orEmpty()
        val recentLogs = logs.exportRecentLines(45)
        val diagnosed = ir.pnifox.core.vpn.ConnectionErrorAdvisor.diagnoseFromLogs(
            rawError = rawError,
            section = section,
            recentLogs = recentLogs,
        )
        val osName = System.getProperty("os.name") ?: "Desktop"
        val report = ir.pnifox.core.vpn.ConnectionErrorAdvisor.buildDiagnosticReport(
            section = section,
            error = diagnosed,
            stageLabelFa = stageFa,
            stageLabelEn = stageEn,
            recentLogs = recentLogs,
            platformLabel = "Desktop ($osName)",
        )
        _tunnelState.value = TunnelState.Error(
            section = section,
            error = diagnosed,
            lastStageLabelFa = stageFa,
            lastStageLabelEn = stageEn,
            diagnosticReport = report,
        )
    }

    private fun loadWindowsAkamaiCidrs(): List<String> = runCatching {
        javaClass.getResourceAsStream("/scanner/akamai_v4.txt")?.bufferedReader(Charsets.UTF_8)?.use { r ->
            r.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.toList()
        } ?: emptyList()
    }.getOrDefault(emptyList())

    /**
     * Multi-stage modem & blackout resilient Akamai / CDN fronting cascade on Windows:
     * Tests real TLS+SNI across diverse Akamai `akamai_v4.txt` subnets + Fastly + CloudFront,
     * then executes up to 3 focused ~28s cascade dial attempts across alternate subnets & SNIs.
     */
    private suspend fun startWindowsStandaloneCdnCascade(
        bin: File,
        dir: File,
        innerApp: AppSettings,
        innerAether: AetherSettings,
        coreSocksPort: Int,
        routesFile: File?,
        onStage: (String, String) -> Unit,
        onDiscovered: (String, Int) -> Unit,
        onLastLine: (String) -> Unit,
        onExitInfo: (String, String) -> Unit,
        onBypassIp: (String) -> Unit = {},
    ): ConnectionError? {
        val akamaiCidrs = loadWindowsAkamaiCidrs()
        onStage(
            "Deep scanning Akamai / Fastly / CloudFront edges (TLS + HTTP)...",
            "اسکن عمیق و تست واقعی TLS + HTTP روی اکامای، فستلی و کلودفرانت...",
        )
        val cachedIps = innerAether.lastWorkingCdnIps.split(',', ';', ' ').map { it.trim() }.filter { it.isNotBlank() }
        val (_, attempts) = CdnEdgeAutoResolver.prepareCascadeAttempts(
            manualIpsText = innerAether.psiphonCdnFrontingIps,
            sniText = innerAether.psiphonCdnSniHostnames,
            cdnSets = innerAether.psiphonCdnSets,
            akamaiCidrs = akamaiCidrs,
            cachedWorkingIps = cachedIps,
            cachedWorkingSet = innerAether.lastWorkingCdnSet,
            cachedWorkingSni = innerAether.lastWorkingCdnSni,
            maxAttempts = 3,
            maxIpsPerBatch = 10,
            onLog = { msg -> logs.append("CDN-Deep", LogLevel.INFO, msg) },
        )
        var lastError: ConnectionError? = null
        var latestLine = ""
        val exitPattern = Regex(
            """(?:psiphon through the tunnel exit|tunnel exit):\s*([0-9a-fA-F:.]+),\s*([^,\n]+)""",
            RegexOption.IGNORE_CASE,
        )

        for ((idx, plan) in attempts.withIndex()) {
            if (userRequestedDisconnect || !currentCoroutineContext().isActive) return null
            killProcessTree(coreProcess)
            coreProcess = null
            killOrphanedPsiphonWindows()
            ensureDesktopPortFree(coreSocksPort, timeoutMs = 1_200L)
            plan.ips.forEach { ip -> onBypassIp(ip) }

            val planIpsCsv = plan.ips.joinToString(",")
            val planSniCsv = plan.sniHostnames.joinToString(",")
            val attemptAether = innerAether.copy(
                psiphonEnabled = true,
                psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                torEnabled = false,
                psiphonCdnFrontingIps = planIpsCsv,
                psiphonCdnSniHostnames = planSniCsv,
                psiphonCdnSets = plan.cdnSet.ifBlank { innerAether.psiphonCdnSets },
            )
            onStage(
                "Attempt ${idx + 1}/${attempts.size}: ${plan.strategyLabelEn}...",
                "تلاش ${idx + 1} از ${attempts.size}: ${plan.strategyLabelFa}...",
            )
            logs.append("CDN-Cascade", LogLevel.INFO, "Windows attempt ${idx + 1}/${attempts.size}: set=${attemptAether.psiphonCdnSets} ips=${plan.ips.size} sni=$planSniCsv")

            val args = argBuilder.buildRunArgs(
                appSettings = innerApp,
                aether = attemptAether,
                nativeDir = coreLocator.resolveCoresDirectory().absolutePath,
                workDir = dir,
                psiphonServersDatPath = null,
                routesFile = routesFile,
                exposeLocalHttpProxy = false,
                forceFreshScan = false,
                hasGlobalIpv6 = AetherArgBuilder.hasRoutableGlobalIpv6(),
            )
            val cmd = listOf(bin.absolutePath) + args
            val pb = ProcessBuilder(cmd).directory(bin.parentFile).redirectErrorStream(true)
            val curPath = pb.environment()["PATH"].orEmpty()
            pb.environment()["PATH"] = "${bin.parentFile.absolutePath}${File.pathSeparator}$curPath"
            pb.environment().putIfAbsent("GOGC", "50")
            pb.environment().putIfAbsent("GOMEMLIMIT", "180MiB")
            val proc = pb.start()
            coreProcess = proc
            var attemptRetained = false
            try {
                val secondaryReady = AtomicBoolean(false)
                val boltLockSeen = AtomicBoolean(false)
                val attemptLineRef = java.util.concurrent.atomic.AtomicReference("")
                pumpProcessOutput("AETHER-CDN", proc) { line ->
                    attemptLineRef.set(line)
                    latestLine = line
                    onLastLine(line)
                    exitPattern.find(line)?.let { m ->
                        val exIp = m.groupValues[1].trim()
                        val exLoc = m.groupValues[2].trim()
                        if (exIp.isNotBlank()) onExitInfo(exIp, exLoc)
                    }
                    if (line.contains("psiphon through the tunnel", ignoreCase = true) ||
                        line.contains("tunnel exit:", ignoreCase = true) ||
                        line.contains("[+] psiphon is ready", ignoreCase = true)
                    ) {
                        secondaryReady.set(true)
                    }
                    if (line.contains("tryDatastoreOpenDB", ignoreCase = true)) {
                        boltLockSeen.set(true)
                        runCatching { File(store.aetherDir, "psiphon-cache").deleteRecursively() }
                    }
                    ConnectionStatusNarrator.fromLogLine(line)?.let { onStage(it.en, it.fa) }
                }

                val attemptWindowMs = if (attempts.size == 1) 42_000L else 20_000L
                val bindErr = awaitSocksReady("AETHER-CDN", proc, coreSocksPort, timeoutMs = attemptWindowMs)
                if (userRequestedDisconnect || !currentCoroutineContext().isActive) return null
                val stageErr: ConnectionError? = when {
                    bindErr != null -> bindErr
                    !secondaryReady.get() -> {
                        val subDeadline = System.currentTimeMillis() + 18_000L
                        while (System.currentTimeMillis() < subDeadline && proc.isAlive && !secondaryReady.get() && !boltLockSeen.get() && !userRequestedDisconnect && currentCoroutineContext().isActive) {
                            delay(350L)
                        }
                        if (userRequestedDisconnect || !currentCoroutineContext().isActive) return null
                        when {
                            !proc.isAlive -> ConnectionError.ProcessExited(proc.exitValue(), attemptLineRef.get().ifBlank { "Akamai CDN exited before tunnel ready." })
                            secondaryReady.get() -> null
                            withContext(Dispatchers.IO) { RealDelaySocketProber.probeHttp204ViaSocks5("127.0.0.1", coreSocksPort, timeoutMs = 4500) != null } -> null
                            else -> ConnectionError.HandshakeTimeout("Akamai / CDN attempt timed out. ${attemptLineRef.get()}")
                        }
                    }
                    else -> null
                }

                if (stageErr == null && !userRequestedDisconnect && currentCoroutineContext().isActive) {
                    if (planIpsCsv.isNotBlank()) {
                        store.updateAetherSettings { cur ->
                            cur.copy(
                                lastWorkingCdnSet = attemptAether.psiphonCdnSets,
                                lastWorkingCdnIps = planIpsCsv,
                                lastWorkingCdnSni = plan.sniHostnames.firstOrNull().orEmpty(),
                            )
                        }
                        logs.append("CDN-Cache", LogLevel.INFO, "Saved verified Windows CDN batch (${attemptAether.psiphonCdnSets})")
                    }
                    attemptRetained = true
                    return null
                }
                lastError = stageErr
                if (boltLockSeen.get()) {
                    killProcessTree(proc)
                    if (coreProcess === proc) coreProcess = null
                    killOrphanedPsiphonWindows()
                    runCatching { File(store.aetherDir, "psiphon-cache").deleteRecursively() }
                    delay(300L)
                }
            } finally {
                if (!attemptRetained) {
                    killProcessTree(proc)
                    if (coreProcess === proc) coreProcess = null
                    killOrphanedPsiphonWindows()
                }
            }
        }

        return (lastError ?: ConnectionError.HandshakeTimeout()).let { raw ->
            ir.pnifox.core.vpn.ConnectionErrorAdvisor.diagnose(
                rawError = raw,
                lastLogLine = latestLine,
                usePsiphon = true,
                isAkamaiCdn = true,
                isMasqueHttp2 = false,
            )
        }
    }

    private suspend fun startCustomServer(
        profile: ProxyProfile,
        app: AppSettings,
        coreSocksPort: Int,
        onLastLine: (String) -> Unit,
    ): ConnectionError? {
        if (profile.spoofLocalhost40443 && !profile.rawUri.trimStart().startsWith("{")) {
            val fakeSni = profile.spoofFakeSni.ifBlank { profile.sni }.ifBlank { "www.cloudflare.com" }
            spoofServer.start(
                listenHost = "127.0.0.1",
                listenPort = 40443,
                targetHost = profile.address,
                targetPort = profile.port,
                fakeSni = fakeSni,
                method = "fragment+sni",
                fragLen = 12,
                fragDelayMs = 5L,
            )
            logs.append("SNI-Spoof", LogLevel.INFO, "Started local SNI Spoof 127.0.0.1:40443 -> ${profile.address}:${profile.port} (SNI=$fakeSni)")
        }

        val innerApp = app.copy(allowLan = false)
        val isRawJson = profile.rawUri.trimStart().startsWith("{")
        val useSingBox = !isRawJson && (
            profile.protocol == ProxyProtocol.HYSTERIA2 ||
                profile.protocol == ProxyProtocol.WIREGUARD ||
                profile.protocol == ProxyProtocol.TUIC ||
                profile.protocol == ProxyProtocol.ANYTLS
            )
        val fetchHint = if (WindowsPrivilegeHelper.isWindows()) "Run scripts/fetch-windows-cores.ps1" else "Run scripts/fetch-linux-cores.sh"
        if (useSingBox) {
            val sbExe = coreLocator.binaryFile("sing-box.exe")
            if (!sbExe.exists()) return ConnectionError.MissingBinary(sbExe.name, sbExe.absolutePath, fetchHint)
            val cfg = File(store.runtimeDir, "singbox-server.json")
            cfg.writeText(ConfigBuilders.buildSingBoxConfig(profile, innerApp, coreSocksPort, exposeLocalHttpProxy = false), Charsets.UTF_8)
            val proc = ProcessBuilder(sbExe.absolutePath, "run", "-c", cfg.absolutePath)
                .directory(sbExe.parentFile)
                .redirectErrorStream(true)
                .apply {
                    environment().putIfAbsent("GOGC", "50")
                    environment().putIfAbsent("GOMEMLIMIT", "160MiB")
                }
                .start()
            coreProcess = proc
            pumpProcessOutput("Sing-box", proc, onLastLine)
            return awaitSocksReady("Sing-box", proc, coreSocksPort, timeoutMs = 15_000L)
        }

        val xrayExe = coreLocator.binaryFile("xray.exe")
        if (!xrayExe.exists()) return ConnectionError.MissingBinary(xrayExe.name, xrayExe.absolutePath, fetchHint)
        val hasGeo = coreLocator.ensureGeoAssets(store.geoDir)
        val cfg = File(store.runtimeDir, "xray-server.json")
        cfg.writeText(
            ConfigBuilders.buildXrayConfig(
                profile = profile,
                appSettings = innerApp,
                socksPort = coreSocksPort,
                errorLogPath = null,
                hasGeoAssets = hasGeo,
                exposeLocalHttpProxy = false,
            ),
            Charsets.UTF_8,
        )
        normalizeXrayConfigFor2612(cfg)
        val pb = ProcessBuilder(xrayExe.absolutePath, "run", "-c", cfg.absolutePath)
            .directory(xrayExe.parentFile)
            .redirectErrorStream(true)
        pb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
        pb.environment().putIfAbsent("GOGC", "50")
        pb.environment().putIfAbsent("GOMEMLIMIT", "160MiB")
        val proc = pb.start()
        coreProcess = proc
        pumpProcessOutput("Xray", proc, onLastLine)
        return awaitSocksReady("Xray", proc, coreSocksPort, timeoutMs = 12_000L)
    }

    private suspend fun startMhr(
        app: AppSettings,
        aether: AetherSettings,
        mhr: MhrSettings,
        mhrSocksPort: Int,
        onLastLine: (String) -> Unit,
    ): ConnectionError? {
        val mhrHint = if (WindowsPrivilegeHelper.isWindows()) "Run scripts/fetch-windows-cores.ps1" else "Run scripts/fetch-linux-cores.sh"
        val cleanIds = mhr.scriptIds.map { MhrDefaultSniPool.extractDeploymentId(it) }.filter { it.isNotBlank() }
        val listenHost = if (mhr.shareOnLan || app.allowLan) "0.0.0.0" else "127.0.0.1"

        if (mhr.mode == MhrMode.TUNNEL) {
            val tunnelExe = coreLocator.binaryFile("mhr-tunnel.exe")
            if (!tunnelExe.exists()) return ConnectionError.MissingBinary(tunnelExe.name, tunnelExe.absolutePath, mhrHint)
            val directWorker = mhr.tunnelDirectWorker.trim()
            if (mhr.tunnelAppKey.trim().isBlank()) {
                return ConnectionError.ProcessExited(
                    -1,
                    "Enter your MHR-Tunnel APP_KEY (Worker secret) before connecting.",
                )
            }
            if (cleanIds.isEmpty() && directWorker.isBlank()) {
                return ConnectionError.ProcessExited(
                    -1,
                    "Add at least one Apps Script Deployment ID (or set Direct Worker URL) for MHR Tunnel mode.",
                )
            }
            val args = MhrConfigBuilder.buildTunnelArgs(
                mhr = mhr,
                listenHost = listenHost,
                listenPort = mhrSocksPort,
            )
            logs.append(
                "MHR-Tunnel",
                LogLevel.INFO,
                "Starting ${tunnelExe.name} socks5=$listenHost:$mhrSocksPort ip=${mhr.googleIp} sni=${mhr.frontDomain.ifBlank { "dl.google.com" }} scripts=${cleanIds.size} directWorker=${directWorker.isNotBlank()}",
            )
            val pb = ProcessBuilder(listOf(tunnelExe.absolutePath) + args).withGoMemoryLimits(96)
                .directory(store.mhrDir)
                .redirectErrorStream(true)
            val proc = pb.start()
            coreProcess = proc
            pumpProcessOutput("MHR-Tunnel", proc, onLastLine)
            return awaitSocksReady("MHR-Tunnel", proc, mhrSocksPort, timeoutMs = 10_000L)
        }

        val mhrExe = coreLocator.binaryFile("mhrv-rs.exe")
        if (!mhrExe.exists()) return ConnectionError.MissingBinary(mhrExe.name, mhrExe.absolutePath, mhrHint)
        if ((mhr.mode == MhrMode.APPS_SCRIPT || mhr.mode == MhrMode.FULL) && cleanIds.isEmpty()) {
            return ConnectionError.ProcessExited(
                -1,
                "Add at least one Apps Script Deployment ID or switch MHR Mode to 'Direct (SNI Front)'.",
            )
        }
        val mhrHttpPort = mhr.listenPort.coerceIn(1024, 65535)
        val cfgFile = File(store.mhrDir, "config.json")
        cfgFile.writeText(
            MhrConfigBuilder.buildConfigJson(
                appSettings = app,
                aetherSettings = aether,
                mhr = mhr,
                overrideSocks5Port = mhrSocksPort,
                overrideListenPort = mhrHttpPort,
                overrideListenHost = listenHost,
            ),
            Charsets.UTF_8,
        )
        val mhrCmd = buildList {
            add(mhrExe.absolutePath)
            add("-c")
            add(cfgFile.absolutePath)
            if (!mhr.verifySsl) add("--no-cert-check")
        }
        val pb = ProcessBuilder(mhrCmd)
            .directory(store.mhrDir)
            .redirectErrorStream(true)
        pb.environment()["RUST_LOG"] = mhr.logLevel.ifBlank { "info" }
        val proc = pb.start()
        coreProcess = proc
        pumpProcessOutput("MHR", proc, onLastLine)
        return awaitSocksReady("MHR", proc, mhrSocksPort, timeoutMs = 12_000L)
    }

    private suspend fun startDns(
        dns: DnsTunnelSettings,
        app: AppSettings,
        aether: AetherSettings,
        coreSocksPort: Int,
        onLastLine: (String) -> Unit,
    ): ConnectionError? {
        val innerApp = app.copy(allowLan = false)
        return when (dns.engineType) {
            DnsEngineType.AUTO_TUNNEL -> {
                val dnsIp = argBuilder.extractAetherDnsServer(dns)
                val tunedAether = argBuilder.isolatedWarpAetherSettings(
                    base = aether.copy(
                        scanMode = ir.pnifox.core.model.AetherScanMode.BALANCED,
                        noizeProfile = AetherNoizeProfile.GFW,
                    ),
                    masqueTransport = MasqueTransport.HTTP3,
                    quicV2Enabled = true,
                )
                val tunedApp = innerApp.copy(
                    localDns = dnsIp,
                    activePreset = OneTapPreset.WARP_FAST_MASQUE_H2,
                    exitNode = ExitNode.DEFAULT,
                )
                startAether(tunedApp, tunedAether, coreSocksPort, onStage = { _, _ -> }, onDiscovered = { _, _ -> }, onLastLine = onLastLine)
            }
            DnsEngineType.DNS_CHANGER -> {
                val xrayExe = coreLocator.binaryFile("xray.exe")
                val fetchHint = if (WindowsPrivilegeHelper.isWindows()) "Run scripts/fetch-windows-cores.ps1" else "Run scripts/fetch-linux-cores.sh"
                if (!xrayExe.exists()) return ConnectionError.MissingBinary(xrayExe.name, xrayExe.absolutePath, fetchHint)
                val hasGeo = coreLocator.ensureGeoAssets(store.geoDir)
                val cfg = File(store.runtimeDir, "xray-dnschanger.json")
                cfg.writeText(
                    ConfigBuilders.buildDnsChangerXrayConfig(dns, innerApp, coreSocksPort, null, hasGeo, exposeLocalHttpProxy = false),
                    Charsets.UTF_8,
                )
                val pb = ProcessBuilder(xrayExe.absolutePath, "run", "-c", cfg.absolutePath).withGoMemoryLimits(128)
                    .directory(xrayExe.parentFile)
                    .redirectErrorStream(true)
                pb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
                val proc = pb.start()
                coreProcess = proc
                pumpProcessOutput("DNS-Xray", proc, onLastLine)
                awaitSocksReady("DNS-Xray", proc, coreSocksPort, timeoutMs = 10_000L)
            }
            DnsEngineType.CUSTOM_DNSTT -> {
                val dnsttExe = coreLocator.binaryFile("dnstt-client.exe")
                if (!dnsttExe.exists()) return ConnectionError.MissingBinary(dnsttExe.name, dnsttExe.absolutePath, "Optional external binary not bundled; place ${dnsttExe.name} in cores/ or use Auto DNS Firewall Tunnel.")
                val cleanPub = dns.publicKeyHex.trim()
                if (dns.nameserver.isBlank() || cleanPub.isBlank() || cleanPub == "-") {
                    return ConnectionError.DnsBlocked(
                        reasonEn = "Nameserver domain or 64-char hex Public Key is missing. On OpenTunnel, a '-' next to DNSTT Public Key means SlowDNS/DNSTT is disabled on that server (pick another server with a real key, or use Auto DNS Firewall Tunnel).",
                        reasonFa = "کلید عمومی سرور (Public Key) یا دامنه Nameserver وارد نشده است! در اسکرین‌شات OpenTunnel روبه‌روی DNSTT PUBLIC KEY خالی (علامت خط تیره) است یعنی این سرور سرویس SlowDNS ندارد؛ سروری بسازید که کلید عمومی ۶۴ کاراکتری بدهد یا حالت بالا را روی «تونل از فایروال DNS (خودکار)» بگذارید.",
                    )
                }
                if (dns.innerProtocol == DnsInnerProtocol.SSH && dns.sshUsername.isBlank()) {
                    return ConnectionError.DnsBlocked(
                        reasonEn = "Enter SSH Username & Password for DNSTT + SSH mode.",
                        reasonFa = "در حالت DNSTT + SSH نام کاربری و رمز SSH را وارد کنید یا پروتکل داخلی را روی SOCKS5 بگذارید.",
                    )
                }
                val parsedVless = if (dns.innerProtocol == DnsInnerProtocol.VLESS) {
                    val p = ir.pnifox.core.network.ShareLinkParser.parseBatch(dns.vlessUri).firstOrNull()
                    if (p == null || p.protocol != ProxyProtocol.VLESS) {
                        return ConnectionError.ProcessExited(
                            -1,
                            "Paste a valid vless:// link for DNSTT + VLESS mode.",
                        )
                    }
                    p
                } else {
                    null
                }
                val resolverHost = dns.resolverAddress.trim().substringBefore(':')
                if (resolverHost in setOf("178.22.122.100", "185.51.200.2", "78.157.42.100", "78.157.42.101", "10.202.10.202", "10.202.10.102", "10.202.10.10")) {
                    logs.append("DNSTT", LogLevel.WARN, "نکته: DNS فعلی ($resolverHost) مخصوص گیم/رفع تحریم است و معمولاً کوئری DNSTT را رد نمی‌کند؛ از «اسکن نشتی پورت ۵۳» برای پیدا کردن DNS مناسب استفاده کنید.")
                }
                val effectiveFreq = (if (dns.mode == DnsTunnelMode.SUPER_DNS) maxOf(dns.tunnelFrequency, 4) else dns.tunnelFrequency).coerceIn(1, 8)
                val directSocks = dns.innerProtocol == DnsInnerProtocol.SOCKS5
                val dnsttListenPort = if (directSocks) coreSocksPort else coreSocksPort - 1
                val dnsttBindHost = if (directSocks && innerApp.allowLan) "0.0.0.0" else "127.0.0.1"

                if (effectiveFreq > 1) {
                    val basePort = 10831
                    val healthyPorts = mutableListOf<Int>()
                    logs.append("DNSTT", LogLevel.INFO, "Launching $effectiveFreq parallel DNSTT frequency channels -> $dnsttBindHost:$dnsttListenPort")
                    for (idx in 0 until effectiveFreq) {
                        val port = basePort + idx
                        val args = argBuilder.buildDnsttArgs(dns, localSocksPort = port)
                        val p = ProcessBuilder(listOf(dnsttExe.absolutePath) + args).withGoMemoryLimits(48)
                            .directory(dnsttExe.parentFile)
                            .redirectErrorStream(true)
                            .start()
                        extraDnsttProcesses.add(p)
                        if (idx == 0) {
                            if (directSocks) coreProcess = p else secondaryProcess = p
                        }
                        pumpProcessOutput("DNSTT#${idx + 1}", p, onLastLine)
                        val deadline = System.currentTimeMillis() + 5_000L
                        while (System.currentTimeMillis() < deadline && p.isAlive) {
                            val ok = runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 350) }; true }.getOrDefault(false)
                            if (ok) { healthyPorts += port; break }
                            kotlinx.coroutines.delay(150L)
                        }
                    }
                    if (healthyPorts.isEmpty()) return ConnectionError.HandshakeTimeout("No DNSTT frequency channels bound locally.")
                    val lb = LocalTcpLoadBalancer(listenPort = dnsttListenPort, upstreamPorts = healthyPorts, bindHost = dnsttBindHost)
                    if (!lb.start()) return ConnectionError.ProcessExited(-1, "Failed to bind DNSTT load balancer on $dnsttBindHost:$dnsttListenPort")
                    dnsttLoadBalancer = lb
                    logs.append("DNSTT", LogLevel.INFO, "DNSTT Multi-Frequency active: ${healthyPorts.size}/$effectiveFreq parallel channels -> $dnsttBindHost:$dnsttListenPort")
                    if (directSocks) return null
                } else {
                    val dnsttArgs = argBuilder.buildDnsttArgs(dns, localSocksPort = dnsttListenPort, bindHost = dnsttBindHost)
                    val dnsttProc = ProcessBuilder(listOf(dnsttExe.absolutePath) + dnsttArgs).withGoMemoryLimits(48)
                        .directory(dnsttExe.parentFile)
                        .redirectErrorStream(true)
                        .start()
                    if (directSocks) {
                        coreProcess = dnsttProc
                        pumpProcessOutput("DNSTT", dnsttProc, onLastLine)
                        return awaitSocksReady("DNSTT", dnsttProc, coreSocksPort, timeoutMs = 12_000L)
                    } else {
                        secondaryProcess = dnsttProc
                        pumpProcessOutput("DNSTT", dnsttProc, onLastLine)
                        val deadline = System.currentTimeMillis() + 10_000L
                        var innerReady = false
                        while (System.currentTimeMillis() < deadline && dnsttProc.isAlive) {
                            val ok = runCatching {
                                java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", dnsttListenPort), 350) }
                                true
                            }.getOrDefault(false)
                            if (ok) {
                                innerReady = true
                                break
                            }
                            kotlinx.coroutines.delay(150L)
                        }
                        if (!dnsttProc.isAlive) {
                            return ConnectionError.ProcessExited(dnsttProc.exitValue(), "DNSTT-Inner exited before listening on :$dnsttListenPort")
                        }
                        if (!innerReady) {
                            return ConnectionError.HandshakeTimeout("DNSTT-Inner did not bind 127.0.0.1:$dnsttListenPort within 10s.")
                        }
                    }
                }
                val coreHint = if (WindowsPrivilegeHelper.isWindows()) "Run scripts/fetch-windows-cores.ps1" else "Run scripts/fetch-linux-cores.sh"
                when (dns.innerProtocol) {
                    DnsInnerProtocol.SSH -> {
                        val sbExe = coreLocator.binaryFile("sing-box.exe")
                        if (!sbExe.exists()) return ConnectionError.MissingBinary("sing-box.exe", sbExe.absolutePath, coreHint)
                        val cfg = File(store.runtimeDir, "singbox-dnstt-ssh.json")
                        cfg.writeText(
                            ConfigBuilders.buildSingBoxDnsttSshConfig(dns, innerApp, dnsttListenPort, coreSocksPort, exposeLocalHttpProxy = false),
                            Charsets.UTF_8,
                        )
                        val sbProc = ProcessBuilder(sbExe.absolutePath, "run", "-c", cfg.absolutePath).withGoMemoryLimits(128)
                            .directory(sbExe.parentFile)
                            .redirectErrorStream(true)
                            .start()
                        coreProcess = sbProc
                        pumpProcessOutput("DNSTT-SSH", sbProc, onLastLine)
                        awaitSocksReady("DNSTT-SSH", sbProc, coreSocksPort, timeoutMs = 15_000L)
                    }
                    DnsInnerProtocol.VLESS -> {
                        val xrayExe = coreLocator.binaryFile("xray.exe")
                        if (!xrayExe.exists()) return ConnectionError.MissingBinary("xray.exe", xrayExe.absolutePath, coreHint)
                        val hasGeo = coreLocator.ensureGeoAssets(store.geoDir)
                        val cfg = File(store.runtimeDir, "xray-dnstt-vless.json")
                        cfg.writeText(
                            ConfigBuilders.buildDnsttVlessXrayConfig(
                                profile = parsedVless!!,
                                innerDnsttPort = dnsttListenPort,
                                appSettings = innerApp,
                                socksPort = coreSocksPort,
                                errorLogPath = null,
                                hasGeoAssets = hasGeo,
                                exposeLocalHttpProxy = false,
                            ),
                            Charsets.UTF_8,
                        )
                        normalizeXrayConfigFor2612(cfg)
                        val pb = ProcessBuilder(xrayExe.absolutePath, "run", "-c", cfg.absolutePath).withGoMemoryLimits(128)
                            .directory(xrayExe.parentFile)
                            .redirectErrorStream(true)
                        pb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
                        val xProc = pb.start()
                        coreProcess = xProc
                        pumpProcessOutput("DNSTT-VLESS", xProc, onLastLine)
                        awaitSocksReady("DNSTT-VLESS", xProc, coreSocksPort, timeoutMs = 15_000L)
                    }
                    DnsInnerProtocol.SOCKS5 -> null
                }
            }
        }
    }

    /**
     * Verifies a real SOCKS5 NO-AUTH greeting (`0x05 0x01 0x00` -> `0x05 0x00`) rather than a raw
     * empty TCP connect+close, preventing spurious `socksPeekByte() failed: EOF` errors in Psiphon.
     */
    private suspend fun awaitSocksReady(
        tag: String,
        proc: Process,
        socksPort: Int,
        timeoutMs: Long,
        extraReadyCheck: () -> Boolean = { true },
        earlyAbortCheck: () -> Boolean = { false },
    ): ConnectionError? {
        val startedAtMs = System.currentTimeMillis()
        val deadline = startedAtMs + timeoutMs
        var lastProgressLogMs = startedAtMs
        while (System.currentTimeMillis() < deadline) {
            val nowMs = System.currentTimeMillis()
            if (tag.equals("AETHER", ignoreCase = true) && nowMs - lastProgressLogMs >= 4_000L) {
                lastProgressLogMs = nowMs
                val elapsedSec = ((nowMs - startedAtMs) / 1000L).coerceAtLeast(1L)
                logs.append(tag, LogLevel.INFO, "Scanning endpoints & testing tunnel... (${elapsedSec}s)")
            }
            if (earlyAbortCheck()) {
                return ConnectionError.HandshakeTimeout("$tag aborted early during validation")
            }
            if (!proc.isAlive) {
                return ConnectionError.ProcessExited(proc.exitValue(), "$tag process exited before listening on :$socksPort")
            }
            if (!extraReadyCheck()) {
                delay(300L)
                continue
            }
            val open = probeSocks5Greeting("127.0.0.1", socksPort)
            if (open) {
                logs.append(tag, LogLevel.INFO, "$tag SOCKS5 ready on 127.0.0.1:$socksPort")
                return null
            }
            delay(350L)
        }
        return ConnectionError.HandshakeTimeout("$tag did not open SOCKS5 127.0.0.1:$socksPort within ${timeoutMs / 1000}s")
    }

    private fun probeSocks5Greeting(host: String, port: Int): Boolean = runCatching {
        Socket().use { s ->
            s.soTimeout = 400
            s.connect(InetSocketAddress(host, port), 350)
            val out = s.getOutputStream()
            out.write(byteArrayOf(0x05, 0x01, 0x00))
            out.flush()
            val ins: InputStream = s.getInputStream()
            val b0 = ins.read()
            val b1 = ins.read()
            b0 == 0x05 && b1 == 0x00
        }
    }.getOrDefault(false)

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
    ): ConnectionError? {
        val deadline = System.currentTimeMillis() + timeoutMs
        var portOpen = false
        var lastProbeMs = 0L
        while (System.currentTimeMillis() < deadline && proc.isAlive) {
            if (!portOpen) {
                portOpen = runCatching {
                    java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", socksPort), 300) }
                    true
                }.getOrDefault(false)
            }
            if (portOpen) {
                if (tunnelActiveFlag.get()) return null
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
                        return null
                    }
                }
            }
            delay(350L)
        }
        return ConnectionError.HandshakeTimeout("$tag Hop 1 did not become ready on 127.0.0.1:$socksPort")
    }

    private fun pumpProcessOutput(tag: String, proc: Process, onLine: (String) -> Unit) {
        scope.launch {
            runCatching {
                proc.inputStream.bufferedReader().use { br ->
                    var line = br.readLine()
                    while (line != null && isActive) {
                        val safe = WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(line.trim()))
                        if (safe.isNotEmpty()) {
                            onLine(safe)
                            val lvl = when {
                                safe.contains("ERROR", ignoreCase = true) || safe.contains("FATAL", ignoreCase = true) -> LogLevel.ERROR
                                safe.contains("WARN", ignoreCase = true) -> LogLevel.WARN
                                else -> LogLevel.INFO
                            }
                            logs.append(tag, lvl, safe)
                        }
                        line = br.readLine()
                    }
                }
            }
        }
    }

    private fun startClashTrafficMonitor(clashPort: Int, clashSecret: String) {
        trafficJob?.cancel()
        trafficJob = scope.launch {
            val req = Request.Builder()
                .url("http://127.0.0.1:$clashPort/traffic")
                .header("Authorization", "Bearer $clashSecret")
                .build()
            var backoffMs = 1200L
            while (isActive && (gatewayProcess?.isAlive != false)) {
                var ok = false
                runCatching {
                    trafficStreamClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) return@use
                        val source = resp.body?.source() ?: return@use
                        ok = true
                        backoffMs = 1200L
                        while (isActive && !source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            val obj = json.parseToJsonElement(line) as? JsonObject ?: continue
                            val up = obj["up"]?.jsonPrimitive?.longOrNull ?: 0L
                            val down = obj["down"]?.jsonPrimitive?.longOrNull ?: 0L
                            if (_txSpeedBps.value != up) _txSpeedBps.value = up
                            if (_rxSpeedBps.value != down) _rxSpeedBps.value = down
                            if (up > 0L) _sessionTxBytes.value += up
                            if (down > 0L) _sessionRxBytes.value += down
                            if (up > 0L || down > 0L) store.recordTrafficDelta(rxDelta = down, txDelta = up)
                        }
                    }
                }
                if (!ok) {
                    backoffMs = (backoffMs * 2L).coerceAtMost(10_000L)
                }
                delay(backoffMs)
            }
        }
    }

    suspend fun refreshActiveRealDelay(): Int? = withContext(Dispatchers.IO) {
        val connected = _tunnelState.value as? TunnelState.Connected
        if (connected == null) {
            null
        } else {
            val persisted = store.stateFlow.value
            val isDnsProbe = IranPresetsCatalog.isDnsOnlyTunnel(connected.section, persisted.dnsSettings, persisted.gamingSettings)
            val rtt = when {
                connected.section == ActiveSectionEngine.DNS && persisted.dnsSettings.engineType == DnsEngineType.DNS_CHANGER ->
                    RealDelaySocketProber.measureDnsResolverLatencyMs(persisted.dnsSettings)
                connected.section == ActiveSectionEngine.GAMING && persisted.gamingSettings.mode == GamingMode.DNS_ANTI_SANCTION ->
                    RealDelaySocketProber.measureDnsResolverLatencyMs(
                        persisted.dnsSettings.copy(
                            mode = DnsTunnelMode.UDP,
                            resolverAddress = IranPresetsCatalog.sanitizeGamingDnsIp(persisted.gamingSettings.selectedDnsIp),
                        ),
                    )
                connected.section == ActiveSectionEngine.MHR -> {
                    val mhrCaFile = File(store.mhrDir, "ca/ca.crt").takeIf { it.isFile }
                    RealDelaySocketProber.probeHttp204ViaSocks5(
                        socksHost = "127.0.0.1",
                        socksPort = activeSocksGatewayPort ?: connected.localSocksPort,
                        targetHost = "www.google.com",
                        extraCaCertFile = mhrCaFile,
                    )
                }
                else -> RealDelaySocketProber.probeHttp204ViaSocks5("127.0.0.1", activeSocksGatewayPort ?: connected.localSocksPort)
            }
            val cur = _tunnelState.value
            if (cur is TunnelState.Connected) {
                _tunnelState.value = cur.copy(pingMs = rtt)
            }
            if (rtt != null) {
                logs.append("RealDelay", LogLevel.INFO, "Measured ${if (isDnsProbe) "DNS" else "HTTP 204"} delay: ${rtt}ms")
            } else {
                logs.append(
                    "RealDelay",
                    LogLevel.WARN,
                    if (isDnsProbe) "DNS latency probe timed out" else "Real HTTP 204 probe timed out on :${connected.localSocksPort}",
                )
                if (!isDnsProbe && connected.section == ActiveSectionEngine.PNIFOX_CORE) {
                    clearPnifoxCoreGatewayCache()
                    logs.append("PNIFOX-Core", LogLevel.WARN, "Evicted stale pnifox-gateway-cache.json after desktop data-plane timeout.")
                } else if (!isDnsProbe && connected.section == ActiveSectionEngine.AETHER) {
                    store.updateAetherSettings { cur ->
                        val isAutoCached = cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                        if (isAutoCached) cur.copy(endpointIp = "", lastScannedEndpointIp = "", scanForEndpoint = true) else cur
                    }
                    logs.append("AETHER", LogLevel.WARN, "Evicted unresponsive endpoint after desktop data-plane timeout.")
                }
            }
            rtt
        }
    }

    suspend fun registerAetherKeys(target: AetherIdentityTarget): Result<Unit> = withContext(Dispatchers.IO) {
        val bin = coreLocator.binaryFile("aether.exe")
        if (!bin.exists()) {
            Result.failure(IllegalStateException("aether.exe missing"))
        } else {
            val aether = store.stateFlow.value.aetherSettings
            val args = argBuilder.buildRegisterArgs(target, aether, store.aetherDir)
            runCatching {
                val proc = ProcessBuilder(listOf(bin.absolutePath) + args)
                    .directory(bin.parentFile)
                    .redirectErrorStream(true)
                    .start()
                val (finished, _) = runProcessWithTimeout(proc, 45_000L) { l ->
                    if (l.isNotBlank()) logs.append("AETHER-Reg", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(l.trim()))
                }
                if (!finished) error("Registration timed out after 45s")
                if (proc.exitValue() != 0) error("Registration exited with code ${proc.exitValue()}")
                store.updateAetherSettings { it.copy(masqueAccountRegistered = true) }
                Unit
            }
        }
    }

    fun clearAetherCache(): Result<Unit> = runCatching {
        check(_tunnelState.value is TunnelState.Disconnected) {
            "Disconnect the active tunnel before clearing cache directories."
        }
        File(store.aetherDir, "psiphon-cache").deleteRecursively()
        File(store.aetherDir, "tor-cache").deleteRecursively()
        logs.append("AETHER", LogLevel.INFO, "Cleared Psiphon & Tor cache directories.")
    }

    fun resetAetherIdentities(): Result<Int> = runCatching {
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
            val f = File(store.aetherDir, name)
            if (f.exists()) {
                WindowsSecurityHelper.secureWipeAndDelete(f)
                if (!f.exists()) removed++
            }
        }
        logs.append("AETHER", LogLevel.INFO, "Reset $removed WARP/MASQUE identity file(s); fresh key will be registered on next connect.")
        removed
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

    suspend fun installMhrCaCert(): Result<String> = withContext(Dispatchers.IO) {
        val mhrExe = coreLocator.binaryFile("mhrv-rs.exe")
        if (!mhrExe.exists()) {
            Result.failure(IllegalStateException("${mhrExe.name} missing"))
        } else {
            runCatching {
                val proc = ProcessBuilder(mhrExe.absolutePath, "--install-cert")
                    .directory(store.mhrDir)
                    .redirectErrorStream(true)
                    .start()
                val (finished, output) = runProcessWithTimeout(proc, 30_000L)
                if (!finished) error("CA cert installer timed out after 30s")
                logs.append("MHR-CA", LogLevel.INFO, output.ifBlank { "CA cert installer finished (code ${proc.exitValue()})" })
                if (proc.exitValue() != 0) error("CA install exited with code ${proc.exitValue()}")
                _isMhrCaInstalled.value = queryMhrCaInstalled()
                if (WindowsPrivilegeHelper.isWindows()) "MITM CA Certificate installed in Windows Trust Store ✓" else "MITM CA Certificate installed in system trust store ✓"
            }
        }
    }

    suspend fun removeMhrCaCert(): Result<String> = withContext(Dispatchers.IO) {
        val mhrExe = coreLocator.binaryFile("mhrv-rs.exe")
        runCatching {
            if (mhrExe.exists()) {
                val proc = ProcessBuilder(mhrExe.absolutePath, "--remove-cert")
                    .directory(store.mhrDir)
                    .redirectErrorStream(true)
                    .start()
                val (_, output) = runProcessWithTimeout(proc, 30_000L)
                if (output.isNotBlank()) logs.append("MHR-CA", LogLevel.INFO, output.trim())
            }
            // Extra PowerShell sweep on CurrentUser\Root & LocalMachine\Root in case CA name remained in store
            val psRemove = """
                Get-ChildItem -Path Cert:\CurrentUser\Root, Cert:\LocalMachine\Root -ErrorAction SilentlyContinue |
                  Where-Object { ${'$'}_.Subject -match 'MasterHttpRelay|mhrv' -or ${'$'}_.FriendlyName -match 'MasterHttpRelay|mhrv' } |
                  ForEach-Object { Remove-Item -Path ${'$'}_.PSPath -Force -ErrorAction SilentlyContinue }
            """.trimIndent()
            if (WindowsPrivilegeHelper.isWindows()) {
                val rmProc = ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden", "-Command", psRemove)
                    .redirectErrorStream(true)
                    .start()
                runProcessWithTimeout(rmProc, 8_000L)
            }

            // Clean any leftover CA folders
            File(store.mhrDir, "ca").deleteRecursively()
            System.getenv("APPDATA")?.takeIf { it.isNotBlank() }?.let { appData ->
                File(File(appData, "mhrv-rs"), "ca").deleteRecursively()
            }
            System.getProperty("user.home")?.takeIf { it.isNotBlank() }?.let { home ->
                File(File(home, ".local/share/mhrv-rs"), "ca").deleteRecursively()
                File(File(home, ".config/mhrv-rs"), "ca").deleteRecursively()
            }
            val stillPresent = queryMhrCaInstalled()
            _isMhrCaInstalled.value = stillPresent
            if (stillPresent) {
                error(
                    if (WindowsPrivilegeHelper.isWindows()) "Certificate still present in Machine Store — retry after Restart as Administrator."
                    else "Certificate still present in Linux trust store — retry with sudo/root privileges."
                )
            }
            logs.append("MHR-CA", LogLevel.INFO, "Removed MHR MITM CA certificate and local ca/ keypair cleanly.")
            if (WindowsPrivilegeHelper.isWindows()) "MITM CA Certificate removed cleanly from Windows Trust Store ✓" else "MITM CA Certificate removed cleanly ✓"
        }
    }

    private fun queryMhrCaInstalled(): Boolean = runCatching {
        if (!WindowsPrivilegeHelper.isWindows()) {
            val systemDirs = listOf(
                File("/usr/local/share/ca-certificates"),
                File("/etc/ca-certificates/trust-source/anchors"),
                File("/etc/pki/ca-trust/source/anchors"),
            )
            val installedInSystem = systemDirs.any { d ->
                d.isDirectory && (d.listFiles()?.any { f ->
                    val n = f.name.lowercase()
                    n.contains("mhrv") || n.contains("masterhttprelay")
                } == true)
            }
            return@runCatching installedInSystem
        }
        val psCheck = """
            ${'$'}found = Get-ChildItem -Path Cert:\CurrentUser\Root, Cert:\LocalMachine\Root -ErrorAction SilentlyContinue |
              Where-Object { ${'$'}_.Subject -match 'MasterHttpRelay|mhrv' -or ${'$'}_.FriendlyName -match 'MasterHttpRelay|mhrv' } |
              Select-Object -First 1
            if (${'$'}found) { Write-Output 'INSTALLED' }
        """.trimIndent()
        val proc = ProcessBuilder("powershell.exe", "-NoProfile", "-WindowStyle", "Hidden", "-Command", psCheck)
            .redirectErrorStream(true)
            .start()
        val (_, out) = runProcessWithTimeout(proc, 5_000L)
        out.contains("INSTALLED")
    }.getOrDefault(false)

    suspend fun probeSni(googleIp: String, sni: String): MhrSniTestResult = withContext(Dispatchers.IO) {
        val tStart = System.nanoTime()
        runCatching {
            Socket().use { raw ->
                raw.connect(InetSocketAddress(googleIp.trim(), 443), 3500)
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val ssl = factory.createSocket(raw, googleIp.trim(), 443, true) as SSLSocket
                ssl.use { tls ->
                    tls.soTimeout = 3500
                    val params = tls.sslParameters
                    params.serverNames = listOf(SNIHostName(sni.trim()))
                    tls.sslParameters = params
                    tls.startHandshake()
                }
            }
            val ms = ((System.nanoTime() - tStart) / 1_000_000L).coerceAtLeast(1L)
            MhrSniTestResult(host = sni.trim(), ok = true, latencyMs = ms, status = "${ms}ms")
        }.getOrElse { ex ->
            MhrSniTestResult(host = sni.trim(), ok = false, error = ex.message ?: "TLS failed")
        }
    }

    suspend fun autoDetectGoogleIp(frontDomain: String = "www.google.com"): String? = withContext(Dispatchers.IO) {
        runCatching {
            InetAddress.getAllByName(frontDomain.trim().ifBlank { "www.google.com" })
                .filterIsInstance<Inet4Address>()
                .firstOrNull()
                ?.hostAddress
        }.getOrNull()
    }

    suspend fun testUdpPort53AndTxt(resolver: String, nameserver: String): String = withContext(Dispatchers.IO) {
        val cleaned = resolver.removePrefix("https://").removePrefix("http://").removePrefix("quic://").removePrefix("tls://")
            .substringBefore('/').trim()
        val hostIp = cleaned.substringBefore(':').ifBlank { "1.1.1.1" }
        val port = cleaned.substringAfter(':', "").toIntOrNull()?.coerceIn(1, 65535) ?: 53
        val aRes = DnsWireCodec.sendUdpDnsQuery(hostIp, "cloudflare.com", DnsWireCodec.QTYPE_A, port = port, timeoutMs = 3000)
        val txtRes = if (nameserver.isNotBlank()) {
            DnsWireCodec.sendUdpDnsQuery(hostIp, nameserver.trim(), DnsWireCodec.QTYPE_TXT, port = port, timeoutMs = 3000)
        } else null
        buildString {
            val dec = aRes.decoded
            when {
                dec == null -> append("UDP/$port blocked/timeout (${aRes.errorMessage})")
                !dec.isSuccessNoError -> append("UDP/$port rejected (${DnsWireCodec.rcodeLabel(dec.rcode)})")
                aRes.isPoisoned -> append("UDP/$port POISONED -> ${aRes.firstIpv4}")
                aRes.firstIpv4.isNullOrBlank() -> append("UDP/$port empty A record")
                else -> append("UDP/$port OK ($hostIp: ${aRes.latencyMs}ms -> ${aRes.firstIpv4})")
            }
            if (txtRes != null) {
                val txtDec = txtRes.decoded
                when {
                    txtDec == null -> append(" • TXT timeout/filtered")
                    !txtDec.isSuccessNoError -> append(" • TXT rejected (${DnsWireCodec.rcodeLabel(txtDec.rcode)})")
                    else -> append(" • TXT: ${txtRes.latencyMs}ms (${DnsWireCodec.rcodeLabel(txtDec.rcode)}${if (txtDec.hasAuthorityOrTxtRecord) ", payload OK" else ", empty"})")
                }
            }
        }
    }

    suspend fun runCdnScan(
        provider: String,
        cidrResource: String,
        customTargets: String,
        sni: String,
        count: Int,
        style: ScanStyle = ScanStyle.TURBO_FAST,
        gentleMode: Boolean = false,
        onProgress: (JvmScanProgress) -> Unit,
        onResult: (JvmScanCandidateResult) -> Unit,
    ): List<JvmScanCandidateResult> {
        val cidrs = if (customTargets.isNotBlank()) {
            customTargets.lines()
        } else {
            coreLocator.readBundledResourceText("scanner/$cidrResource").lines()
        }
        val ips = JvmCdnScanner.expandCidrs(cidrs, count.coerceIn(10, 400))
        val ports = when {
            provider.equals("warp", ignoreCase = true) && style == ScanStyle.DEEP_MULTIPORT -> listOf(443, 8443, 4443, 2408)
            provider.equals("warp", ignoreCase = true) -> listOf(2408)
            style == ScanStyle.DEEP_MULTIPORT -> style.ports
            else -> listOf(443)
        }
        return JvmCdnScanner.scanCandidates(
            ips = ips,
            ports = ports,
            provider = provider,
            sni = sni,
            style = style,
            testTls = true,
            measureColoAndSpeed = style != ScanStyle.TURBO_FAST,
            gentleMode = gentleMode,
            onProgress = onProgress,
            onResult = onResult,
        )
    }

    fun disconnect() {
        userRequestedDisconnect = true
        watchdogJob?.cancel()
        watchdogJob = null
        connectJob.getAndSet(null)?.cancel()
        disconnectSync(updateState = true)
    }

    private fun isRetryableConnectionError(err: ConnectionError): Boolean {
        if (err is ConnectionError.MissingBinary ||
            err is ConnectionError.PermissionDenied ||
            err is ConnectionError.DnsBlocked
        ) return false
        val detail = buildString {
            append(err.reasonEn)
            if (err is ConnectionError.ProcessExited) {
                append(' ')
                append(err.lastLogLine)
            }
        }.lowercase()
        val nonRetryableMarkers = listOf(
            "certificate expired",
            "re-login",
            "not logged in",
            "please log in",
            "no account",
            "no openvpn",
            "config imported",
            "import a .ovpn",
            "auth_failed",
            "authentication failed",
            "invalid credentials",
            "invalid aether://",
            "missing binary",
            "run as administrator",
            "root privileges",
            "has been removed and migrated",
            "failed to build outbound",
        )
        return nonRetryableMarkers.none { detail.contains(it) }
    }

    /**
     * Xray-core 26.12.22+ removed legacy nested `settings.vnext` (VLESS/VMess) and
     * `settings.servers` (Trojan/Shadowsocks) outbound blocks in favor of flat `settings`.
     * Normalizes generated or pre-built bridge configs in place before launching `xray.exe`.
     */
    private fun normalizeXrayConfigFor2612(cfgFile: File) {
        if (!cfgFile.exists() || cfgFile.length() < 16L) return
        runCatching {
            val root = json.parseToJsonElement(cfgFile.readText(Charsets.UTF_8)) as? JsonObject ?: return
            val outbounds = root["outbounds"] as? JsonArray ?: return
            var changed = false
            val normalizedOutbounds = outbounds.map { el ->
                val ob = el as? JsonObject ?: return@map el
                val proto = ob["protocol"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                val settings = ob["settings"] as? JsonObject ?: return@map el
                val flattenedSettings: JsonObject? = when (proto) {
                    "vless", "vmess" -> {
                        val vnext = settings["vnext"] as? JsonArray
                        val first = if (vnext?.size == 1) vnext.firstOrNull() as? JsonObject else null
                        val users = first?.get("users") as? JsonArray
                        if (first != null && (users == null || users.size <= 1)) {
                            val firstUser = users?.firstOrNull() as? JsonObject
                            val merged = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
                            settings.forEach { (k, v) -> if (k != "vnext") merged[k] = v }
                            first.forEach { (k, v) -> if (k != "users") merged[k] = v }
                            firstUser?.forEach { (k, v) -> merged[k] = v }
                            JsonObject(merged)
                        } else null
                    }
                    "trojan", "shadowsocks" -> {
                        val servers = settings["servers"] as? JsonArray
                        val first = if (servers?.size == 1) servers.firstOrNull() as? JsonObject else null
                        if (first != null) {
                            val merged = LinkedHashMap<String, kotlinx.serialization.json.JsonElement>()
                            settings.forEach { (k, v) -> if (k != "servers") merged[k] = v }
                            first.forEach { (k, v) -> merged[k] = v }
                            JsonObject(merged)
                        } else null
                    }
                    else -> null
                }
                if (flattenedSettings != null) {
                    changed = true
                    val updatedOb = LinkedHashMap(ob)
                    updatedOb["settings"] = flattenedSettings
                    JsonObject(updatedOb)
                } else {
                    el
                }
            }
            if (changed) {
                val updatedRoot = LinkedHashMap(root)
                updatedRoot["outbounds"] = JsonArray(normalizedOutbounds)
                cfgFile.writeText(JsonObject(updatedRoot).toString(), Charsets.UTF_8)
            }
        }.onFailure { err ->
            logs.append("Xray", LogLevel.WARN, "normalizeXrayConfigFor2612 failed for ${cfgFile.name}: ${err.message}")
        }
    }

    private fun activeNetworkSignature(): String = runCatching {
        NetworkInterface.getNetworkInterfaces()
            .asSequence()
            .filter { iface ->
                iface.isUp && !iface.isLoopback && !iface.isVirtual &&
                    !iface.name.contains("wintun", ignoreCase = true) &&
                    !iface.name.contains("pnifox", ignoreCase = true) &&
                    !iface.displayName.contains("wintun", ignoreCase = true) &&
                    !iface.displayName.contains("pnifox", ignoreCase = true)
            }
            .flatMap { iface ->
                iface.inetAddresses.asSequence()
                    .filterIsInstance<Inet4Address>()
                    .map { "${iface.name}:${it.hostAddress}" }
                    .filterNot { it.contains("198.18.") || it.contains("172.19.") || it.contains("169.254.") }
            }
            .sorted()
            .joinToString("|")
    }.getOrDefault("")

    private fun startConnectionWatchdog(section: ActiveSectionEngine) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            var lastSig = activeNetworkSignature()
            var networkWasOffline = lastSig.isEmpty()
            var consecutiveProbesFailed = 0
            var probeTickCounter = 0

            while (isActive && !userRequestedDisconnect) {
                delay(12000L)
                if (userRequestedDisconnect) break
                val settings = store.stateFlow.value.appSettings
                if (!settings.autoReconnectOnNetworkChange) continue

                val state = _tunnelState.value
                if (state is TunnelState.Connecting) continue
                if (state is TunnelState.Disconnected) break

                val curSig = activeNetworkSignature()
                if (curSig.isEmpty()) {
                    if (!networkWasOffline) {
                        networkWasOffline = true
                        logs.append("Watchdog", LogLevel.WARN, "Internet/network adapter went offline — waiting for network recovery to refresh tunnel...")
                        _tunnelState.value = TunnelState.Connecting(
                            section = section,
                            stageLabelEn = "Network offline — waiting to auto-reconnect...",
                            stageLabelFa = "اینترنت قطع شد — در انتظار بازگشت برای اتصال مجدد خودکار...",
                            targetLabel = "",
                        )
                    }
                    continue
                }

                if (networkWasOffline || (lastSig.isNotEmpty() && curSig != lastSig)) {
                    val reason = if (networkWasOffline) "Internet restored ($curSig)" else "Network switched ($lastSig -> $curSig)"
                    logs.append("Watchdog", LogLevel.INFO, "$reason — refreshing tunnel automatically...")
                    if (section == ActiveSectionEngine.AETHER) {
                        resetAutoCachedEndpointIfUnpinned()
                    }
                    val prev = connectJob.getAndSet(null)
                    prev?.cancel()
                    connectJob.set(scope.launch {
                        prev?.join()
                        if (userRequestedDisconnect) return@launch
                        executeConnection(section, forceFreshScan = true)
                    })
                    return@launch
                }
                lastSig = curSig

                val expectedGateway = (section != ActiveSectionEngine.MHR || !store.stateFlow.value.mhrSettings.proxyOnly)
                val expectedBridge = (section == ActiveSectionEngine.FIREFOX_VPN && store.stateFlow.value.appSettings.effectiveFirefoxBridgeMode() in setOf("warp", "openrung"))
                val coreDead = coreProcess?.let { !it.isAlive } ?: false
                val gwDead = expectedGateway && (gatewayProcess?.let { !it.isAlive } ?: false)
                val bridgeDead = expectedBridge && (firefoxBridgeProcess?.let { !it.isAlive } ?: false)
                val secDead = secondaryProcess?.let { !it.isAlive } ?: false
                val extraDead = extraDnsttProcesses.any { !it.isAlive }
                if (coreDead || gwDead || bridgeDead || secDead || extraDead) {
                    logs.append("Watchdog", LogLevel.WARN, "Core/Gateway process exited unexpectedly — auto-reconnecting...")
                    if (section == ActiveSectionEngine.AETHER) {
                        resetAutoCachedEndpointIfUnpinned()
                    }
                    val prev = connectJob.getAndSet(null)
                    prev?.cancel()
                    connectJob.set(scope.launch {
                        prev?.join()
                        if (userRequestedDisconnect) return@launch
                        executeConnection(section, forceFreshScan = true)
                    })
                    return@launch
                }

                // Periodic light check (~180s) only when idle; never interrupt active downloads/streams
                probeTickCounter++
                if (probeTickCounter >= 23 && state is TunnelState.Connected) {
                    probeTickCounter = 0
                    if (_rxSpeedBps.value > 512L || _txSpeedBps.value > 512L) {
                        consecutiveProbesFailed = 0
                        continue
                    }
                    val ms = refreshActiveRealDelay()
                    if (ms == null) {
                        consecutiveProbesFailed++
                        if (consecutiveProbesFailed >= 4) {
                            logs.append("Watchdog", LogLevel.WARN, "Tunnel stalled across consecutive checks while internet is UP — refreshing connection...")
                            if (section == ActiveSectionEngine.AETHER) {
                                resetAutoCachedEndpointIfUnpinned()
                            }
                            val prev = connectJob.getAndSet(null)
                            prev?.cancel()
                            connectJob.set(
                                scope.launch {
                                    prev?.join()
                                    if (userRequestedDisconnect) return@launch
                                    executeConnection(section, forceFreshScan = true, fromAutoRecovery = true)
                                },
                            )
                            return@launch
                        }
                    } else {
                        consecutiveProbesFailed = 0
                    }
                }
            }
        }
    }

    private fun resetAutoCachedEndpointIfUnpinned() {
        store.updateAetherSettings { cur ->
            if (cur.scanForEndpoint || cur.endpointIp == cur.lastScannedEndpointIp) {
                cur.copy(scanForEndpoint = true, endpointIp = "")
            } else {
                cur
            }
        }
    }

    private fun scheduleAutoRecovery(section: ActiveSectionEngine, reason: String) {
        watchdogJob?.cancel()
        watchdogJob = scope.launch {
            var attempt = 0
            while (isActive && !userRequestedDisconnect && store.stateFlow.value.appSettings.autoReconnectOnNetworkChange) {
                attempt++
                val sig = activeNetworkSignature()
                if (sig.isEmpty()) {
                    _tunnelState.value = TunnelState.Connecting(
                        section = section,
                        stageLabelEn = "Waiting for internet to return before reconnecting...",
                        stageLabelFa = "در انتظار برقراری اینترنت برای اتصال مجدد خودکار...",
                        targetLabel = "",
                    )
                    delay(3000L)
                    continue
                }
                val waitMs = when (attempt) {
                    1 -> 3000L
                    2 -> 7000L
                    3 -> 15000L
                    else -> 25000L
                }
                logs.append("Watchdog", LogLevel.INFO, "Auto-reconnect attempt #$attempt in ${waitMs / 1000}s (last reason: ${reason.take(80)})")
                delay(waitMs)
                if (userRequestedDisconnect) return@launch
                if (section == ActiveSectionEngine.AETHER && attempt > 1) {
                    resetAutoCachedEndpointIfUnpinned()
                }
                val prev = connectJob.getAndSet(null)
                prev?.cancel()
                prev?.join()
                if (userRequestedDisconnect) return@launch
                val retryJob = scope.launch {
                    if (userRequestedDisconnect) return@launch
                    executeConnection(section, forceFreshScan = attempt > 1, fromAutoRecovery = true)
                }
                connectJob.set(retryJob)
                retryJob.join()
                if (userRequestedDisconnect) return@launch
                if (_tunnelState.value is TunnelState.Connected) return@launch
                if (attempt >= 5) {
                    logs.append("Watchdog", LogLevel.WARN, "Paused auto-retries after 5 attempts; will auto-retry when network changes.")
                    var baseline = activeNetworkSignature()
                    while (isActive && !userRequestedDisconnect && store.stateFlow.value.appSettings.autoReconnectOnNetworkChange) {
                        delay(12000L)
                        val nowSig = activeNetworkSignature()
                        if (nowSig.isNotEmpty() && nowSig != baseline) {
                            logs.append("Watchdog", LogLevel.INFO, "Network changed ($nowSig) — resuming auto-reconnect...")
                            val prev = connectJob.getAndSet(null)
                            prev?.cancel()
                            connectJob.set(scope.launch {
                                prev?.join()
                                if (userRequestedDisconnect) return@launch
                                executeConnection(section, forceFreshScan = true)
                            })
                            return@launch
                        }
                        if (nowSig.isEmpty()) baseline = ""
                    }
                    return@launch
                }
            }
        }
    }

    fun disconnectSync(updateState: Boolean = true) = synchronized(disconnectLock) {
            trafficJob?.cancel()
            trafficJob = null
            activeHttpGatewayPort = null
            activeSocksGatewayPort = null
            killProcessTree(gatewayProcess)
            gatewayProcess = null
            if (systemProxy.isApplied || systemProxy.hasPendingBackup()) {
                systemProxy.restore()
                val osLabel = if (WindowsPrivilegeHelper.isWindows()) "Windows" else "Desktop"
                logs.append("SystemProxy", LogLevel.INFO, "Restored $osLabel System Proxy settings.")
            }
            killProcessTree(coreProcess)
            coreProcess = null
            killOrphanedAetherDesktop()
            killOrphanedFirefoxWindows()
            killOrphanedPsiphonWindows()
            killOrphanedOpenRung()
            killOrphanedTorDesktop()
            killOrphanedBundledCoresDesktop()
            killProcessTree(secondaryProcess)
            secondaryProcess = null
            killProcessTree(firefoxBridgeProcess)
            firefoxBridgeProcess = null
            dnsttLoadBalancer?.stop()
            dnsttLoadBalancer = null
            extraDnsttProcesses.forEach { killProcessTree(it) }
            extraDnsttProcesses.clear()
            localDesyncServer?.stop()
            localDesyncServer = null
            spoofServer.stop()
            LocalSocksSessionAuth.clear()
            WindowsSecurityHelper.cleanupTempConfigs(store.runtimeDir, store.mhrDir)
            runCatching {
                val ffDir = File(store.dataDir, "firefox-vpn")
                if (ffDir.exists()) {
                    ffDir.listFiles()?.forEach { f ->
                        if (f.isFile && ((f.name.startsWith("config-") && f.name.endsWith(".tmp")) || f.name == "warp-masque-id.json")) {
                            WindowsSecurityHelper.secureWipeAndDelete(f)
                        }
                    }
                }
            }
            store.flushState()
            _rxSpeedBps.value = 0L
            _txSpeedBps.value = 0L
            if (updateState) {
                _tunnelState.value = TunnelState.Disconnected
            }
    }

    @Volatile
    private var firefoxPanelProcess: Process? = null

    @Volatile
    private var firefoxBridgeProcess: Process? = null
    private val firefoxPanelLock = Any()

    fun firefoxDataDir(): File = File(store.dataDir, "firefox-vpn").apply {
        mkdirs()
        WindowsSecurityHelper.hardenDirectoryAcl(this)
    }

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

    fun ensureFirefoxPanelRunning(): Boolean = synchronized(firefoxPanelLock) {
        val curState = _tunnelState.value
        val otherEngineActive = (curState is TunnelState.Connected && curState.section != ActiveSectionEngine.FIREFOX_VPN) ||
            (curState is TunnelState.Connecting && curState.section != ActiveSectionEngine.FIREFOX_VPN)
        if (otherEngineActive) {
            logs.append("FirefoxVPN", LogLevel.WARN, "Another VPN engine is active/connecting; skipping background firefox-vpn-core launch.")
            return false
        }
        val bin = coreLocator.binaryFile("firefox-vpn-core.exe")
        if (!bin.exists()) {
            logs.append("FirefoxVPN", LogLevel.ERROR, "${bin.name} missing from resources")
            return false
        }
        if (isFirefoxPanelHttpResponding()) return true
        val firefoxSessionActive = (curState is TunnelState.Connected && curState.section == ActiveSectionEngine.FIREFOX_VPN) ||
            (curState is TunnelState.Connecting && curState.section == ActiveSectionEngine.FIREFOX_VPN)
        if (firefoxSessionActive) {
            // Never reset config.json or kill the active Firefox VPN daemon mid-session.
            return false
        }
        val port10820Busy = runCatching {
            java.net.Socket().use { s -> s.connect(java.net.InetSocketAddress("127.0.0.1", 10820), 250) }
            true
        }.getOrDefault(false)
        if (port10820Busy) {
            logs.append("FirefoxVPN", LogLevel.WARN, "Port 127.0.0.1:10820 is occupied by another active VPN core; disconnect first to manage Firefox VPN.")
            return false
        }
        killProcessTree(firefoxPanelProcess)
        val dataDir = firefoxDataDir()
        // Reset stale upstream_proxy_enabled from a previous bridge session & ensure resilient DNS before sign-in/ping.
        ir.pnifox.core.network.FirefoxPanelClient.patchConfigJson(
            dataDir = dataDir,
            enableBridge = false,
            ensureResilientDns = true,
            preferredDns = store.stateFlow.value.appSettings.effectiveDnsFor(ActiveSectionEngine.FIREFOX_VPN),
        )
        val proc = runCatching {
            ProcessBuilder(bin.absolutePath, "-plain", "-data-dir", dataDir.absolutePath).withGoMemoryLimits(96)
                .directory(dataDir)
                .redirectErrorStream(true)
                .start()
        }.getOrNull() ?: return false
        firefoxPanelProcess = proc
        pumpProcessOutput("FirefoxVPN", proc) {}
        val deadline = System.currentTimeMillis() + 4500L
        while (System.currentTimeMillis() < deadline && proc.isAlive) {
            if (isFirefoxPanelHttpResponding()) return true
            Thread.sleep(150L)
        }
        if (!isFirefoxPanelHttpResponding()) {
            killProcessTree(proc)
            if (firefoxPanelProcess === proc) firefoxPanelProcess = null
            return false
        }
        true
    }

    private fun killOrphanedFirefoxWindows() {
        killProcessTree(firefoxPanelProcess)
        firefoxPanelProcess = null
        val myBinDir = runCatching { coreLocator.binaryFile("firefox-vpn-core.exe").parentFile?.absolutePath?.lowercase() }.getOrNull().orEmpty()
        val myBinPrefix = if (myBinDir.isBlank()) "" else myBinDir.trimEnd('/', '\\') + File.separator
        runCatching {
            ProcessHandle.allProcesses().forEach { ph ->
                val cmd = ph.info().command().orElse("").lowercase()
                val isFf = cmd.endsWith("firefox-vpn-core.exe") || cmd.endsWith("/firefox-vpn-core") || cmd.endsWith("\\firefox-vpn-core")
                if (isFf && (myBinPrefix.isBlank() || cmd.startsWith(myBinPrefix))) {
                    runCatching { ph.destroyForcibly() }
                }
            }
        }
        // Wait briefly for OS to release both 127.0.0.1:10820 and 127.0.0.1:10810
        val deadline = System.currentTimeMillis() + 2_000L
        while (System.currentTimeMillis() < deadline) {
            val busy10820 = runCatching {
                java.net.Socket().use { s -> s.connect(java.net.InetSocketAddress("127.0.0.1", 10820), 120) }
                true
            }.getOrDefault(false)
            val busy10810 = runCatching {
                java.net.Socket().use { s -> s.connect(java.net.InetSocketAddress("127.0.0.1", 10810), 120) }
                true
            }.getOrDefault(false)
            if (!busy10820 && !busy10810) break
            runCatching { Thread.sleep(100L) }
        }
    }

    private suspend fun startFirefoxVpnCore(
        app: AppSettings,
        aether: AetherSettings,
        socksPort: Int,
        onBypassIps: (List<String>) -> Unit = {},
        onStage: (String, String) -> Unit = { _, _ -> },
    ): ConnectionError? {
        val bin = coreLocator.binaryFile("firefox-vpn-core.exe")
        if (!bin.exists()) {
            return ConnectionError.MissingBinary(bin.name, bin.absolutePath, "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh")
        }
        killOrphanedFirefoxWindows()
        killProcessTree(firefoxBridgeProcess)
        firefoxBridgeProcess = null
        val dataDir = firefoxDataDir()
        val bridgePort = pickFreeLocalPort(10815)
        val bridgeMode = app.effectiveFirefoxBridgeMode()
        val bridgeEnabled = bridgeMode != "direct"

        if (bridgeMode == "warp" && app.chainBridgeSettings.warpManualMode && coreLocator.binaryFile("pnifox-core.exe").exists()) {
            onStage("Starting Manual WARP chain bridge...", "در حال راه‌اندازی پل زنجیره‌ای دستی WARP...")
            val warpBin = coreLocator.binaryFile("pnifox-core.exe")
            val warpId = File(dataDir, "warp-masque-id.json")
            val warpCmd = ChainBridgeArgBuilder.buildWarpBridgeArgs(
                binPath = warpBin.absolutePath,
                bindPort = bridgePort,
                controlPort = pickFreeLocalPort(19815),
                identityPath = warpId.absolutePath,
                settings = app.chainBridgeSettings,
            )
            if (userRequestedDisconnect) return ConnectionError.HandshakeTimeout("Cancelled by user")
            val warpProc = runCatching {
                ProcessBuilder(warpCmd).withGoMemoryLimits(64).directory(dataDir).redirectErrorStream(true).start()
            }.getOrElse { err ->
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${warpBin.name}")
            }
            firefoxBridgeProcess = warpProc
            extraDnsttProcesses.add(warpProc)
            val ffWarpActive = java.util.concurrent.atomic.AtomicBoolean(false)
            pumpProcessOutput("FirefoxBridge-WARP", warpProc) { line ->
                if (isWarpBridgeActiveLine(line)) ffWarpActive.set(true)
            }
            val warpErr = awaitWarpBridgeReady("FirefoxBridge-WARP", warpProc, bridgePort, ffWarpActive, timeoutMs = 28_000L)
            if (warpErr != null) {
                killProcessTree(warpProc)
                firefoxBridgeProcess = null
                return warpErr
            }
            delay(500L)
        } else if (bridgeMode == "warp") {
            onStage(
                "Starting WARP (Aether) chain bridge on 127.0.0.1:$bridgePort...",
                "در حال راه‌اندازی پل زنجیره‌ای WARP (Aether)...",
            )
            logs.append("FirefoxBridge", LogLevel.INFO, "Starting internal WARP (Aether) bridge on 127.0.0.1:$bridgePort for Firefox VPN...")
            val bridgeErr = startAether(
                app = app.copy(
                    allowLan = false,
                    activePreset = OneTapPreset.WARP_TO_PSIPHON,
                    exitNode = ExitNode.PSIPHON,
                ),
                aether = aether.copy(
                    innerAetherBindPort = if (aether.innerAetherBindPort == bridgePort) bridgePort - 1 else aether.innerAetherBindPort,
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
                    fragmentEnabled = false,
                    echEnabled = false,
                    torEnabled = false,
                ),
                coreSocksPort = bridgePort,
                onStage = onStage,
                onDiscovered = { ip, _ ->
                    if (ip.isNotBlank()) onBypassIps(listOf(ip))
                },
                onLastLine = {},
            )
            if (bridgeErr != null) {
                killProcessTree(secondaryProcess)
                secondaryProcess = null
                killProcessTree(coreProcess)
                coreProcess = null
                return bridgeErr
            }
            firefoxBridgeProcess = coreProcess
            coreProcess = null
            logs.append("FirefoxBridge", LogLevel.INFO, "WARP (Aether) bridge ready on 127.0.0.1:$bridgePort; chaining Firefox VPN through it.")
        } else if (bridgeMode == "openrung") {
            val openRungBin = coreLocator.binaryFile("openrung-bridge.exe")
            val xrayBin = coreLocator.binaryFile("xray.exe")
            if (!openRungBin.exists() || !xrayBin.exists()) {
                return ConnectionError.MissingBinary(
                    binaryName = if (!openRungBin.exists()) openRungBin.name else xrayBin.name,
                    expectedAbiPath = if (!openRungBin.exists()) openRungBin.absolutePath else xrayBin.absolutePath,
                    buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
                )
            }
            val orStateDir = openRungStateDir()
            val orCfgFile = File(store.runtimeDir, "firefox-openrung-xray.json")
            WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
            onStage(
                "Starting OpenRung chain bridge on 127.0.0.1:$bridgePort...",
                "در حال راه‌اندازی پل زنجیره‌ای OpenRung...",
            )
            logs.append("FirefoxBridge", LogLevel.INFO, "Starting internal OpenRung bridge on 127.0.0.1:$bridgePort for Firefox VPN...")
            val orCmd = ChainBridgeArgBuilder.buildOpenRungBridgeArgs(
                binPath = openRungBin.absolutePath,
                stateDir = orStateDir.absolutePath,
                xrayConfigPath = orCfgFile.absolutePath,
                socksPort = bridgePort,
                settings = app.chainBridgeSettings,
            )
            val orProc = runCatching {
                ProcessBuilder(orCmd).withGoMemoryLimits(64).directory(orStateDir).redirectErrorStream(true).start()
            }.getOrElse { err ->
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${openRungBin.name}")
            }
            val orReader = orProc.inputStream.bufferedReader()
            var orReadyLine: String? = null
            val orDeadline = System.currentTimeMillis() + 30_000L
            val orReadWatchdog = scope.launch {
                delay(32_000L)
                if (orProc.isAlive) killProcessTree(orProc)
            }
            try {
                while (!userRequestedDisconnect && System.currentTimeMillis() < orDeadline) {
                    val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                    val t = ln.trim()
                    if (t.isEmpty()) continue
                    logs.append("Firefox-OpenRung", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(t))
                    if (t.startsWith("{") && t.endsWith("}")) {
                        val obj = runCatching { json.parseToJsonElement(t) as? JsonObject }.getOrNull()
                        val st = obj?.get("status")?.jsonPrimitive?.contentOrNull?.lowercase()
                        if (st == "ready") {
                            orReadyLine = t
                            break
                        } else if (st == "error") {
                            break
                        }
                    }
                }
            } finally {
                orReadWatchdog.cancel()
            }
            if (userRequestedDisconnect || orReadyLine == null || !orCfgFile.exists()) {
                runCatching { orReader.close() }
                killProcessTree(orProc)
                runCatching { WindowsSecurityHelper.secureWipeAndDelete(orCfgFile) }
                return ConnectionError.HandshakeTimeout("OpenRung chain bridge failed for Firefox VPN")
            }
            val orIps = extractOpenRungRelayIps(orReadyLine)
            if (orIps.isNotEmpty()) onBypassIps(orIps.toList())
            val ffOrTransport = runCatching {
                (json.parseToJsonElement(orReadyLine) as? JsonObject)
                    ?.get("transport")?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
            }.getOrDefault("")
            if (ffOrTransport == "wss") {
                extraDnsttProcesses.add(orProc)
                pumpReaderOutput("Firefox-OpenRung-WSS", orReader)
            } else {
                runCatching { orReader.close() }
                runCatching { orProc.waitFor(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                if (orProc.isAlive) killProcessTree(orProc)
            }
            if (userRequestedDisconnect) {
                killProcessTree(orProc)
                runCatching { WindowsSecurityHelper.secureWipeAndDelete(orCfgFile) }
                return ConnectionError.HandshakeTimeout("Cancelled by user")
            }
            normalizeXrayConfigFor2612(orCfgFile)
            val orXrayPb = ProcessBuilder(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath).withGoMemoryLimits(128)
                .directory(xrayBin.parentFile)
                .redirectErrorStream(true)
            orXrayPb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
            val orXrayProc = runCatching { orXrayPb.start() }.getOrElse { err ->
                killProcessTree(orProc)
                runCatching { WindowsSecurityHelper.secureWipeAndDelete(orCfgFile) }
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${xrayBin.name}")
            }
            firefoxBridgeProcess = orXrayProc
            pumpProcessOutput("Firefox-OpenRung-Xray", orXrayProc) {}
            val orErr = awaitSocksReady("Firefox-OpenRung-Xray", orXrayProc, bridgePort, timeoutMs = 12_000L)
            if (orErr != null) {
                killProcessTree(orXrayProc)
                killProcessTree(orProc)
                firefoxBridgeProcess = null
                runCatching { WindowsSecurityHelper.secureWipeAndDelete(orCfgFile) }
                return orErr
            }
            logs.append("FirefoxBridge", LogLevel.INFO, "OpenRung bridge ready on 127.0.0.1:$bridgePort; chaining Firefox VPN through it.")
        }

        if (userRequestedDisconnect) {
            killProcessTree(firefoxBridgeProcess)
            firefoxBridgeProcess = null
            return ConnectionError.HandshakeTimeout("Cancelled by user")
        }
        if (!bridgeEnabled) {
            runCatching {
                val cfgFile = File(dataDir, "config.json")
                if (cfgFile.exists()) {
                    val root = json.parseToJsonElement(cfgFile.readText(Charsets.UTF_8)) as? JsonObject
                    val edgeRaw = (root?.get("network") as? JsonObject)?.get("edge")?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                    val edgeIp = edgeRaw.substringBefore('/').substringBefore(':').trim()
                    if (edgeIp.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$"""))) {
                        onBypassIps(listOf(edgeIp))
                    }
                }
            }
        }
        ir.pnifox.core.network.FirefoxPanelClient.patchConfigJson(
            dataDir = dataDir,
            enableBridge = bridgeEnabled,
            bridgeSocksAddr = "127.0.0.1:$bridgePort",
            ensureResilientDns = true,
            preferredDns = app.effectiveDnsFor(ActiveSectionEngine.FIREFOX_VPN),
            ipVersion = if (app.ipv6Enabled) null else "ipv4",
        )

        val proc = runCatching {
            ProcessBuilder(bin.absolutePath, "-plain", "-data-dir", dataDir.absolutePath).withGoMemoryLimits(96)
                .directory(dataDir)
                .redirectErrorStream(true)
                .start()
        }.getOrElse { err ->
            killProcessTree(firefoxBridgeProcess)
            firefoxBridgeProcess = null
            return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${bin.name}")
        }
        coreProcess = proc
        pumpProcessOutput("FirefoxVPN", proc) {}
        val err = awaitSocksReady("FirefoxVPN", proc, socksPort, timeoutMs = 15_000L)
        if (err != null) {
            killProcessTree(firefoxBridgeProcess)
            firefoxBridgeProcess = null
            extraDnsttProcesses.forEach { killProcessTree(it) }
            extraDnsttProcesses.clear()
        }
        return err
    }

    private val protonStateMutex = Mutex()

    private fun protonStateDir(): File = File(store.dataDir, "proton").apply {
        mkdirs()
        WindowsSecurityHelper.hardenDirectoryAcl(this)
    }

    private suspend fun startProton(
        app: AppSettings,
        socksPort: Int,
        onBypassIps: (List<String>) -> Unit = {},
        onStage: (en: String, fa: String) -> Unit = { _, _ -> },
    ): ConnectionError? {
        val bridgeBin = coreLocator.binaryFile("proton-bridge.exe")
        if (!bridgeBin.exists()) {
            return ConnectionError.MissingBinary(
                binaryName = bridgeBin.name,
                expectedAbiPath = bridgeBin.absolutePath,
                buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
            )
        }
        val sbBin = coreLocator.binaryFile("sing-box.exe")
        if (!sbBin.exists()) {
            return ConnectionError.MissingBinary(
                binaryName = sbBin.name,
                expectedAbiPath = sbBin.absolutePath,
                buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
            )
        }

        val mode = AppSettings.normalizeProtonTransportMode(app.protonTransportMode)
        val protonProto = app.effectiveProtonProtocol()
        val protonChain = app.effectiveProtonChain()

        val stateDir = protonStateDir()
        val cfgFile = File(store.runtimeDir, "proton-singbox.json")
        runCatching { if (cfgFile.exists()) cfgFile.delete() }

        val warpPort = pickFreeLocalPort(10850)
        val warpCtrlPort = pickFreeLocalPort(19850)
        val openRungPort = pickFreeLocalPort(10852)
        var upstreamSocksPort = 0
        var dialProxyUrl = ""

        if (protonChain == "warp") {
            val warpBin = coreLocator.binaryFile("pnifox-core.exe")
            if (!warpBin.exists()) {
                return ConnectionError.MissingBinary(
                    binaryName = warpBin.name,
                    expectedAbiPath = warpBin.absolutePath,
                    buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
                )
            }
            val warpId = File(stateDir, "warp-masque-id.json")
            onStage("Starting Hop 1: WARP MASQUE UDP...", "راه‌اندازی لایه اول: تونل WARP MASQUE UDP...")
            val warpProc = runCatching {
                ProcessBuilder(
                    ChainBridgeArgBuilder.buildWarpBridgeArgs(
                        binPath = warpBin.absolutePath,
                        bindPort = warpPort,
                        controlPort = warpCtrlPort,
                        identityPath = warpId.absolutePath,
                        settings = app.chainBridgeSettings,
                    ),
                ).directory(stateDir).redirectErrorStream(true).start()
            }.getOrElse { err ->
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${warpBin.name}")
            }
            extraDnsttProcesses.add(warpProc)
            val protonWarpActive = java.util.concurrent.atomic.AtomicBoolean(false)
            pumpProcessOutput("Proton-WARP", warpProc) { line ->
                if (isWarpBridgeActiveLine(line)) protonWarpActive.set(true)
            }
            val warpErr = awaitWarpBridgeReady("Proton-WARP", warpProc, warpPort, protonWarpActive, timeoutMs = 28_000L)
            if (warpErr != null) {
                killProcessTree(warpProc)
                extraDnsttProcesses.remove(warpProc)
                return warpErr
            }
            val customWarpIps = listOf(app.chainBridgeSettings.warpEndpoint, app.chainBridgeSettings.warpMimEndpoint)
                .map { raw ->
                    val t = raw.trim()
                    if (t.startsWith("[")) t.substringAfter('[').substringBefore(']')
                    else if (t.count { it == ':' } == 1) t.substringBeforeLast(':')
                    else t
                }
                .filter { it.isNotBlank() && !it.startsWith("127.") }
                .distinct()
            if (customWarpIps.isNotEmpty()) onBypassIps(customWarpIps)
            delay(800L)
            upstreamSocksPort = warpPort
            if (protonProto == "stealth") {
                dialProxyUrl = "socks5://127.0.0.1:$warpPort"
            }
        } else if (protonChain == "openrung") {
            val openRungBin = coreLocator.binaryFile("openrung-bridge.exe")
            val xrayBin = coreLocator.binaryFile("xray.exe")
            if (!openRungBin.exists() || !xrayBin.exists()) {
                return ConnectionError.MissingBinary(
                    binaryName = if (!openRungBin.exists()) openRungBin.name else xrayBin.name,
                    expectedAbiPath = if (!openRungBin.exists()) openRungBin.absolutePath else xrayBin.absolutePath,
                    buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
                )
            }
            val orStateDir = openRungStateDir()
            val orCfgFile = File(store.runtimeDir, "proton-openrung-xray.json")
            WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
            onStage("Starting Hop 1: OpenRung relay for Proton Stealth...", "راه‌اندازی لایه اول: رله OpenRung برای Proton Stealth...")
            val orCmd = ChainBridgeArgBuilder.buildOpenRungBridgeArgs(
                binPath = openRungBin.absolutePath,
                stateDir = orStateDir.absolutePath,
                xrayConfigPath = orCfgFile.absolutePath,
                socksPort = openRungPort,
                settings = app.chainBridgeSettings,
            )
            val orProc = runCatching {
                ProcessBuilder(orCmd).withGoMemoryLimits(64).directory(orStateDir).redirectErrorStream(true).start()
            }.getOrElse { err ->
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${openRungBin.name}")
            }
            val orReader = orProc.inputStream.bufferedReader()
            var orReadyLine: String? = null
            var orTransport = ""
            val orDeadline = System.currentTimeMillis() + 30_000L
            val orReadWatchdog = scope.launch {
                delay(32_000L)
                if (orProc.isAlive) killProcessTree(orProc)
            }
            try {
                while (!userRequestedDisconnect && System.currentTimeMillis() < orDeadline) {
                    val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                    val t = ln.trim()
                    if (t.isEmpty()) continue
                    logs.append("Proton-OpenRung", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(t)))
                    if (t.startsWith("{") && t.endsWith("}")) {
                        val obj = runCatching { json.parseToJsonElement(t) as? JsonObject }.getOrNull()
                        val st = obj?.get("status")?.jsonPrimitive?.contentOrNull?.lowercase()
                        if (st == "ready") {
                            orReadyLine = t
                            orTransport = obj?.get("transport")?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                            break
                        } else if (st == "error") {
                            break
                        }
                    }
                }
            } finally {
                orReadWatchdog.cancel()
            }
            if (userRequestedDisconnect || orReadyLine == null || !orCfgFile.exists()) {
                runCatching { orReader.close() }
                killProcessTree(orProc)
                WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
                return ConnectionError.HandshakeTimeout("OpenRung Hop 1 failed for Proton ($protonProto)")
            }
            val orIps = extractOpenRungRelayIps(orReadyLine)
            if (orIps.isNotEmpty()) onBypassIps(orIps.toList())
            if (orTransport == "wss") {
                extraDnsttProcesses.add(orProc)
                pumpReaderOutput("Proton-OpenRung-WSS", orReader)
            } else {
                runCatching { orReader.close() }
                runCatching { orProc.waitFor(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                if (orProc.isAlive) killProcessTree(orProc)
            }
            normalizeXrayConfigFor2612(orCfgFile)
            val orXrayPb = ProcessBuilder(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath).withGoMemoryLimits(128)
                .directory(xrayBin.parentFile)
                .redirectErrorStream(true)
            orXrayPb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
            val orXrayProc = runCatching { orXrayPb.start() }.getOrElse { err ->
                if (orTransport == "wss") {
                    killProcessTree(orProc)
                    extraDnsttProcesses.remove(orProc)
                }
                WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start OpenRung Xray")
            }
            extraDnsttProcesses.add(orXrayProc)
            pumpProcessOutput("Proton-OpenRung-Xray", orXrayProc) {}
            val orErr = awaitSocksReady("Proton-OpenRung-Xray", orXrayProc, openRungPort, timeoutMs = 12_000L)
            if (orErr != null) {
                killProcessTree(orXrayProc)
                extraDnsttProcesses.remove(orXrayProc)
                if (orTransport == "wss") {
                    killProcessTree(orProc)
                    extraDnsttProcesses.remove(orProc)
                }
                WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
                return orErr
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
        onStage(
            if (bridgeMode == "stealth") "Racing Proton Stealth TLS 443 servers..." else "Selecting Proton WireGuard server...",
            if (bridgeMode == "stealth") "در حال اتصال به Proton Stealth (TLS 443)..." else "در حال انتخاب سرور Proton WireGuard...",
        )
        val cmd = buildList {
            add(bridgeBin.absolutePath)
            add("connect")
            add("--state-dir"); add(stateDir.absolutePath)
            add("--singbox-config"); add(cfgFile.absolutePath)
            add("--socks-port"); add(socksPort.toString())
            add("--mode"); add(bridgeMode)
            if (bridgeMode == "warp-wg" && upstreamSocksPort > 0) {
                add("--warp-socks-port"); add(upstreamSocksPort.toString())
            }
            if (dialProxyUrl.isNotBlank()) {
                add("--dial-proxy"); add(dialProxyUrl)
            }
            add("--singbox-schema"); add("v14")
            val c = app.protonCountry.trim().uppercase()
            if (c.isNotBlank() && c != "AUTO") {
                add("--country"); add(c)
            }
            val sn = app.protonServerName.trim()
            if (sn.isNotBlank()) {
                add("--server"); add(sn)
            }
        }
        val bridgeProc = runCatching {
            ProcessBuilder(cmd).withGoMemoryLimits(64).directory(stateDir).redirectErrorStream(true).start()
        }.getOrElse { err ->
            return ConnectionError.ProcessExited(-1, err.message ?: "Failed to run ${bridgeBin.name}")
        }

        // IMPORTANT: In stealth mode, proton-bridge stays alive serving UDP<->TLS443,
        // so we must read line-by-line until the ready/error JSON line instead of readText().
        val reader = bridgeProc.inputStream.bufferedReader()
        var jsonLine: String? = null
        val deadline = System.currentTimeMillis() + 30_000L
        val bridgeReadWatchdog = scope.launch {
            delay(32_000L)
            if (bridgeProc.isAlive) killProcessTree(bridgeProc)
        }
        try {
            while (!userRequestedDisconnect && System.currentTimeMillis() < deadline) {
                val line = runCatching { reader.readLine() }.getOrNull() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                logs.append("Proton", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(trimmed)))
                if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                    jsonLine = trimmed
                    if (trimmed.contains("\"status\":\"ready\"") || trimmed.contains("\"status\": \"ready\"") ||
                        trimmed.contains("\"status\":\"error\"") || trimmed.contains("\"status\": \"error\"")) {
                        break
                    }
                }
            }
        } finally {
            bridgeReadWatchdog.cancel()
        }

        val parsed = jsonLine?.let {
            runCatching {
                kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.parseToJsonElement(it) as kotlinx.serialization.json.JsonObject
            }.getOrNull()
        }
        fun jStr(k: String) = (parsed?.get(k) as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
        if (userRequestedDisconnect || parsed == null || jStr("status") != "ready" || !cfgFile.exists()) {
            runCatching { reader.close() }
            killProcessTree(bridgeProc)
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            val errMsg = jStr("error").ifBlank { "Proton connection failed. Check your account or try Stealth via OpenRung." }
            logs.append("Proton", LogLevel.ERROR, errMsg)
            return ConnectionError.ProcessExited(-1, errMsg)
        }

        val entryIp = jStr("entry_ip").trim()
        if (bridgeMode == "stealth") {
            extraDnsttProcesses.add(bridgeProc)
            pumpProcessOutput("Proton-Stealth", bridgeProc) {}
        } else {
            runCatching { reader.close() }
            runCatching { bridgeProc.waitFor(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
            if (bridgeProc.isAlive) killProcessTree(bridgeProc)
        }
        if ((bridgeMode == "stealth" || bridgeMode == "wireguard") &&
            dialProxyUrl.isBlank() && entryIp.isNotBlank() && !entryIp.startsWith("127.")
        ) {
            onBypassIps(listOf(entryIp))
            logs.append("Proton", LogLevel.INFO, "Bypassing Proton $bridgeMode IP $entryIp in WinTUN")
        }

        runCatching {
            val needsLowerMtu = protonChain != "direct"
            val protonDns = app.effectiveDnsIpFor(ActiveSectionEngine.PROTON)
            val patched = ir.pnifox.core.vpn.ProtonConfigPatcher.patchSingBoxConfig(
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
            server = jStr("server"),
            country = jStr("country"),
            city = jStr("city"),
            entryIp = entryIp,
            transport = mode,
        )
        logs.append("Proton", LogLevel.INFO, "Starting Proton WireGuard: ${snap.displayEndpointLabel()} (mode=$mode)")

        onStage("Starting Proton WireGuard (${snap.server})...", "راه‌اندازی Proton WireGuard (${snap.server})...")
        val sbProc = ProcessBuilder(sbBin.absolutePath, "run", "-c", cfgFile.absolutePath).withGoMemoryLimits(128)
            .directory(sbBin.parentFile)
            .redirectErrorStream(true)
            .start()
        coreProcess = sbProc
        pumpProcessOutput("Proton-WG", sbProc) {}
        val protonErr = awaitSocksReady("Proton-WG", sbProc, socksPort, timeoutMs = 12_000L)
        if (protonErr != null) {
            killProcessTree(sbProc)
            coreProcess = null
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            return protonErr
        }
        onStage(
            "Verifying live Proton tunnel traffic (${snap.server})...",
            "در حال تایید عبور واقعی ترافیک از پروتون (${snap.server})...",
        )
        val protonLiveMs = withContext(Dispatchers.IO) {
            RealDelaySocketProber.probeHttp204ViaSocks5(
                socksHost = "127.0.0.1",
                socksPort = socksPort,
                timeoutMs = 10_000,
                fastSingleTarget = false,
            )
        }
        if (protonLiveMs == null) {
            logs.append("Proton-WG", LogLevel.ERROR, "Desktop WireGuard handshake succeeded on ${snap.server} but live HTTP/204 data-plane timed out — aborting fake-connected state.")
            killProcessTree(sbProc)
            coreProcess = null
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            return ConnectionError.HandshakeTimeout(
                reasonEn = "Proton server ${snap.server} completed handshake but passed no traffic. Try another country/server or switch transport mode (WARP / OpenRung / Stealth).",
                reasonFa = "سرور پروتون ${snap.server} دست‌دهی انجام داد ولی ترافیک رد نکرد. سرور/کشور دیگری انتخاب کنید یا حالت اتصال (WARP / OpenRung / Stealth) را عوض کنید.",
            )
        }
        logs.append("Proton-WG", LogLevel.INFO, "Desktop Proton live data-plane verified (${protonLiveMs}ms) on ${snap.server}")
        return null
    }
    private fun tunnelBearStateDir(): File {
        val dir = File(store.dataDir, "tunnelbear").apply { mkdirs() }
        WindowsSecurityHelper.hardenDirectoryAcl(dir)
        return dir
    }

    private fun setPrivateFileMode(file: File) {
        runCatching {
            file.setReadable(false, false)
            file.setReadable(true, true)
            file.setWritable(false, false)
            file.setWritable(true, true)
        }
    }

    fun saveTunnelBearCredentials(email: String, password: String) {
        val dir = tunnelBearStateDir()
        val credFile = File(dir, "creds.json")
        if (!credFile.exists()) {
            runCatching { credFile.createNewFile() }
        }
        setPrivateFileMode(credFile)
        val payload = kotlinx.serialization.json.buildJsonObject {
            put("email", kotlinx.serialization.json.JsonPrimitive(email.trim()))
            put("password", kotlinx.serialization.json.JsonPrimitive(password))
        }.toString()
        credFile.writeText(payload, Charsets.UTF_8)
        setPrivateFileMode(credFile)
        WindowsSecurityHelper.restoreLinuxOwnerIfRoot(credFile)
    }

    fun loadTunnelBearCredentials(): Pair<String, String> {
        val credFile = File(tunnelBearStateDir(), "creds.json")
        if (!credFile.exists()) return "" to ""
        return runCatching {
            val obj = json.parseToJsonElement(credFile.readText(Charsets.UTF_8)) as? JsonObject
                ?: return@runCatching "" to ""
            val email = obj["email"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val password = obj["password"]?.jsonPrimitive?.contentOrNull.orEmpty()
            email to password
        }.getOrDefault("" to "")
    }

    fun clearTunnelBearCredentials() {
        WindowsSecurityHelper.secureWipeAndDelete(File(tunnelBearStateDir(), "creds.json"))
    }

    fun clearTunnelBearConfigs() {
        val dir = tunnelBearStateDir()
        WindowsSecurityHelper.secureWipeAndDelete(File(dir, "servers.json"))
        WindowsSecurityHelper.secureWipeAndDelete(File(dir, "PrivateKey.key"))
        WindowsSecurityHelper.secureWipeAndDelete(File(dir, "warp-masque-id.json"))
        WindowsSecurityHelper.secureWipeAndDelete(File(dir, "ca.pem"))
        WindowsSecurityHelper.secureWipeAndDelete(File(dir, "client.crt"))
        WindowsSecurityHelper.secureWipeAndDelete(File(dir, "client.key"))
        WindowsSecurityHelper.secureWipeAndDelete(File(store.runtimeDir, "tunnelbear-singbox.json"))
        WindowsSecurityHelper.secureWipeAndDelete(File(store.runtimeDir, "tunnelbear-openrung-xray.json"))
    }

    fun listTunnelBearServers(): List<ir.pnifox.core.model.TunnelBearServerOption> {
        val f = File(tunnelBearStateDir(), "servers.json")
        if (!f.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(ir.pnifox.core.model.TunnelBearServerOption.serializer()),
                f.readText(Charsets.UTF_8),
            )
        }.getOrDefault(emptyList())
    }

    private fun saveTunnelBearServers(servers: List<ir.pnifox.core.model.TunnelBearServerOption>) {
        val f = File(tunnelBearStateDir(), "servers.json")
        val compactJson = Json { prettyPrint = false }
        f.writeText(
            compactJson.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(ir.pnifox.core.model.TunnelBearServerOption.serializer()),
                servers,
            ),
            Charsets.UTF_8,
        )
        setPrivateFileMode(f)
        WindowsSecurityHelper.restoreLinuxOwnerIfRoot(f)
    }

    private fun buildTunnelBearHttpClient(socksPortOverride: Int?, connectSec: Long, readSec: Long): OkHttpClient {
        val builder = httpClient.newBuilder()
            .connectTimeout(connectSec, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(readSec, java.util.concurrent.TimeUnit.SECONDS)
            .followRedirects(true)
        if (socksPortOverride != null && socksPortOverride > 0) {
            LocalSocksSessionAuth.applySocks5RemoteDns(builder, socksPortOverride)
        }
        return builder.build()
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
                val req = Request.Builder()
                    .url(ir.pnifox.core.vpn.OpenVpnConfigBuilder.TUNNELBEAR_PRIVATE_KEY_ZIP_URL)
                    .header("User-Agent", "pnifox-desktop")
                    .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return ""
                    val rawBytes = resp.body?.byteStream()?.use { readBoundedBytes(it, 256 * 1024) } ?: return ""
                    val pem = ir.pnifox.core.vpn.OpenVpnConfigBuilder.extractPrivateKeyPem(rawBytes)
                    if (pem.isNotBlank()) {
                        cachedFile.writeText(pem, Charsets.UTF_8)
                        setPrivateFileMode(cachedFile)
                        WindowsSecurityHelper.restoreLinuxOwnerIfRoot(cachedFile)
                    }
                    pem
                }
            } finally {
                // Derived from shared httpClient; do not shut down shared dispatcher/pool.
            }
        }.getOrDefault("")
    }

    private fun ensureTunnelBearServerKey(
        server: ir.pnifox.core.model.TunnelBearServerOption,
        upstreamSocksPort: Int?,
    ): ir.pnifox.core.model.TunnelBearServerOption {
        if (server.keyPem.isNotBlank() || server.certPem.isBlank()) return server
        val keyPem = fetchTunnelBearPrivateKeyPem(upstreamSocksPort)
        if (keyPem.isBlank()) return server
        val updatedAll = listTunnelBearServers().map { s ->
            if (s.keyPem.isBlank() && s.certPem.isNotBlank()) s.copy(keyPem = keyPem) else s
        }
        if (updatedAll.isNotEmpty()) saveTunnelBearServers(updatedAll)
        return server.copy(keyPem = keyPem)
    }

    suspend fun downloadTunnelBearZip(socksPortOverride: Int? = null): Result<List<ir.pnifox.core.model.TunnelBearServerOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val resolvedSocksPort = socksPortOverride?.takeIf { it in 1024..65535 }
                    ?: (_tunnelState.value as? TunnelState.Connected)
                        ?.takeIf { it.section != ActiveSectionEngine.DNS && it.section != ActiveSectionEngine.GAMING }
                        ?.localSocksPort
                        ?.takeIf { it in 1024..65535 }
                logs.append(
                    "TunnelBear",
                    LogLevel.INFO,
                    if (resolvedSocksPort != null) "Downloading official TunnelBear bundle via SOCKS5 127.0.0.1:$resolvedSocksPort"
                    else "Downloading official TunnelBear bundle directly (no active VPN tunnel)",
                )
                val client = buildTunnelBearHttpClient(resolvedSocksPort, connectSec = 12L, readSec = 25L)
                try {
                    val req = Request.Builder()
                        .url(ir.pnifox.core.vpn.OpenVpnConfigBuilder.TUNNELBEAR_OPENVPN_ZIP_URL)
                        .header("User-Agent", "pnifox-desktop")
                        .build()
                    val bytes = client.newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "HTTP ${resp.code} while downloading official TunnelBear bundle" }
                        val body = resp.body ?: error("Empty response from TunnelBear server.")
                        body.byteStream().use { readBoundedBytes(it, 12 * 1024 * 1024) }
                    }
                    check(bytes.size in 256..(12 * 1024 * 1024)) { "Unexpected TunnelBear bundle size (${bytes.size} bytes)." }
                    val extraKeyPem = fetchTunnelBearPrivateKeyPem(resolvedSocksPort)
                    val parsed = ir.pnifox.core.vpn.OpenVpnConfigBuilder.parseZipBundle(bytes, extraKeyPem = extraKeyPem)
                    check(parsed.isNotEmpty()) { "Downloaded bundle contains no .ovpn profiles." }
                    saveTunnelBearServers(parsed)
                    if (extraKeyPem.isNotBlank()) {
                        logs.append("TunnelBear", LogLevel.INFO, "Bundled official TunnelBear PrivateKey.key for mTLS (${parsed.size} servers)")
                    } else {
                        logs.append("TunnelBear", LogLevel.WARN, "PrivateKey.key.zip could not be fetched during download; will retry on connect")
                    }
                    parsed
                } finally {
                    // Derived from shared httpClient; do not shut down shared dispatcher/pool.
                }
            }
        }

    suspend fun importTunnelBearFile(file: File): Result<List<ir.pnifox.core.model.TunnelBearServerOption>> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(file.exists() && file.isFile) { "Selected file does not exist." }
                require(file.length() in 1..(12 * 1024 * 1024)) { "File size is invalid (max 12 MB)." }
                val bytes = file.readBytes()
                val isZip = file.name.endsWith(".zip", ignoreCase = true) ||
                    (bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())
                if (isZip) {
                    val cachedKey = runCatching {
                        File(tunnelBearStateDir(), "PrivateKey.key").takeIf { it.exists() }?.readText(Charsets.UTF_8)?.trim().orEmpty()
                    }.getOrDefault("")
                    val parsed = ir.pnifox.core.vpn.OpenVpnConfigBuilder.parseZipBundle(bytes, extraKeyPem = cachedKey)
                    require(parsed.isNotEmpty()) { "No valid .ovpn profile found inside this ZIP." }
                    saveTunnelBearServers(parsed)
                    parsed
                } else {
                    val text = bytes.toString(Charsets.UTF_8)
                    val parsed = ir.pnifox.core.vpn.OpenVpnConfigBuilder.parseSingleOvpn(file.name, text)
                        ?: error("Invalid .ovpn file (missing remote directive).")
                    val merged = (listOf(parsed) + listTunnelBearServers().filterNot { it.id == parsed.id })
                        .sortedBy { it.name.lowercase() }
                    saveTunnelBearServers(merged)
                    merged
                }
            }
        }

    private suspend fun startTunnelBearEngine(
        app: AppSettings,
        socksPort: Int,
        onEndpoint: (String) -> Unit = {},
        onBypassIps: (List<String>) -> Unit = {},
        onStage: (en: String, fa: String) -> Unit = { _, _ -> },
    ): ConnectionError? {
        val sbBin = coreLocator.binaryFile("pnisingbox.exe")
        if (!sbBin.exists()) {
            return ConnectionError.MissingBinary(
                binaryName = sbBin.name,
                expectedAbiPath = sbBin.absolutePath,
                buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh (with_openvpn enabled)",
            )
        }
        val servers = listTunnelBearServers()
        if (servers.isEmpty()) {
            return ConnectionError.ProcessExited(
                exitCode = -1,
                lastLogLine = "No OpenVPN / TunnelBear config imported",
                reasonEn = "Download the official TunnelBear openvpn.zip or import a .ovpn file inside the TunnelBear tab first.",
                reasonFa = "ابتدا داخل تب تانل‌بیر، بسته رسمی openvpn.zip را دانلود یا یک فایل .ovpn ایمپورت کنید.",
            )
        }
        val (email, password) = loadTunnelBearCredentials()
        if (email.isBlank() || password.isBlank()) {
            return ConnectionError.ProcessExited(
                exitCode = -1,
                lastLogLine = "Missing TunnelBear email/password",
                reasonEn = "Enter and save your TunnelBear email and password inside the TunnelBear tab first.",
                reasonFa = "ابتدا ایمیل و رمز اکانت TunnelBear را در تب تانل‌بیر وارد و ذخیره کنید.",
            )
        }

        val chosen = servers.firstOrNull { it.id == app.tunnelBearServerId }
            ?: if (app.tunnelBearCountry.isNotBlank() && !app.tunnelBearCountry.equals("AUTO", ignoreCase = true)) {
                servers.firstOrNull { it.countryCode.equals(app.tunnelBearCountry, ignoreCase = true) }
            } else {
                null
            }
            ?: servers.firstOrNull { it.countryCode.equals("DE", ignoreCase = true) }
            ?: servers.firstOrNull { it.countryCode.equals("NL", ignoreCase = true) }
            ?: servers.first()

        val mode = when (app.tunnelBearTransportMode.trim().lowercase()) {
            "direct" -> "direct"
            "warp" -> "warp"
            else -> "openrung"
        }

        val stateDir = tunnelBearStateDir()
        val cfgFile = File(store.runtimeDir, "tunnelbear-singbox.json")
        WindowsSecurityHelper.secureWipeAndDelete(cfgFile)

        var upstreamPort: Int? = null
        if (mode == "warp") {
            val warpBin = coreLocator.binaryFile("pnifox-core.exe")
            if (!warpBin.exists()) {
                return ConnectionError.MissingBinary(
                    binaryName = warpBin.name,
                    expectedAbiPath = warpBin.absolutePath,
                    buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
                )
            }
            val warpPort = pickFreeLocalPort(10872)
            val warpCtrlPort = pickFreeLocalPort(19872)
            val warpIdentity = File(stateDir, "warp-masque-id.json")
            onStage(
                "Starting Hop 1: WARP MASQUE UDP for TunnelBear...",
                "راه‌اندازی لایه اول: تونل WARP MASQUE UDP برای تانل‌بیر...",
            )
            val cToken = LocalSocksSessionAuth.activeControlToken ?: LocalSocksSessionAuth.generateControlToken()
            val warpProc = runCatching {
                ProcessBuilder(
                    ChainBridgeArgBuilder.buildWarpBridgeArgs(
                        binPath = warpBin.absolutePath,
                        bindPort = warpPort,
                        controlPort = warpCtrlPort,
                        identityPath = warpIdentity.absolutePath,
                        settings = app.chainBridgeSettings,
                    ),
                ).directory(stateDir).redirectErrorStream(true).apply {
                    environment()["PNIFOX_CONTROL_TOKEN"] = cToken
                }.start()
            }.getOrElse { err ->
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${warpBin.name}")
            }
            extraDnsttProcesses.add(warpProc)
            val tbWarpActive = java.util.concurrent.atomic.AtomicBoolean(false)
            pumpProcessOutput("TunnelBear-WARP", warpProc) { line ->
                if (isWarpBridgeActiveLine(line)) tbWarpActive.set(true)
            }
            val warpErr = awaitWarpBridgeReady("TunnelBear-WARP", warpProc, warpPort, tbWarpActive, timeoutMs = 28_000L)
            if (warpErr != null) return warpErr
            delay(600L)
            upstreamPort = warpPort
        } else if (mode == "openrung") {
            val openRungBin = coreLocator.binaryFile("openrung-bridge.exe")
            val xrayBin = coreLocator.binaryFile("xray.exe")
            if (!openRungBin.exists() || !xrayBin.exists()) {
                return ConnectionError.MissingBinary(
                    binaryName = if (!openRungBin.exists()) openRungBin.name else xrayBin.name,
                    expectedAbiPath = if (!openRungBin.exists()) openRungBin.absolutePath else xrayBin.absolutePath,
                    buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
                )
            }
            val openRungPort = pickFreeLocalPort(10874)
            val orStateDir = openRungStateDir()
            val orCfgFile = File(store.runtimeDir, "tunnelbear-openrung-xray.json")
            WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
            onStage(
                "Starting Hop 1: OpenRung relay for TunnelBear...",
                "راه‌اندازی لایه اول: رله OpenRung برای تانل‌بیر...",
            )
            val orCmd = ChainBridgeArgBuilder.buildOpenRungBridgeArgs(
                binPath = openRungBin.absolutePath,
                stateDir = orStateDir.absolutePath,
                xrayConfigPath = orCfgFile.absolutePath,
                socksPort = openRungPort,
                settings = app.chainBridgeSettings,
            )
            val orProc = runCatching {
                ProcessBuilder(orCmd).withGoMemoryLimits(64).directory(orStateDir).redirectErrorStream(true).start()
            }.getOrElse { err ->
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${openRungBin.name}")
            }
            val orReader = orProc.inputStream.bufferedReader()
            var orReadyLine: String? = null
            var orTransport = ""
            val orReadyFlag = java.util.concurrent.atomic.AtomicBoolean(false)
            val orDeadline = System.currentTimeMillis() + 30_000L
            val orReadWatchdog = scope.launch {
                delay(32_000L)
                if (!orReadyFlag.get() && orProc.isAlive) killProcessTree(orProc)
            }
            try {
                while (!userRequestedDisconnect && System.currentTimeMillis() < orDeadline) {
                    val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                    val t = ln.trim()
                    if (t.isEmpty()) continue
                    logs.append("TunnelBear-OpenRung", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(t)))
                    if (t.startsWith("{") && t.endsWith("}")) {
                        val obj = runCatching { json.parseToJsonElement(t) as? JsonObject }.getOrNull()
                        val st = obj?.get("status")?.jsonPrimitive?.contentOrNull?.lowercase()
                        if (st == "ready") {
                            orReadyFlag.set(true)
                            orReadyLine = t
                            orTransport = obj?.get("transport")?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                            break
                        } else if (st == "error") {
                            break
                        }
                    }
                }
            } finally {
                orReadWatchdog.cancel()
            }
            if (userRequestedDisconnect || orReadyLine == null || !orCfgFile.exists()) {
                runCatching { orReader.close() }
                killProcessTree(orProc)
                WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
                return ConnectionError.HandshakeTimeout("OpenRung Hop 1 failed for TunnelBear")
            }
            val orIps = extractOpenRungRelayIps(orReadyLine)
            if (orIps.isNotEmpty()) onBypassIps(orIps.toList())
            if (orTransport == "wss") {
                extraDnsttProcesses.add(orProc)
                pumpReaderOutput("TunnelBear-OpenRung-WSS", orReader)
            } else {
                runCatching { orReader.close() }
                runCatching { orProc.waitFor(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                if (orProc.isAlive) killProcessTree(orProc)
            }
            normalizeXrayConfigFor2612(orCfgFile)
            val orXrayPb = ProcessBuilder(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath).withGoMemoryLimits(128)
                .directory(xrayBin.parentFile)
                .redirectErrorStream(true)
            orXrayPb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
            val orXrayProc = runCatching { orXrayPb.start() }.getOrElse { err ->
                if (orProc.isAlive) killProcessTree(orProc)
                extraDnsttProcesses.remove(orProc)
                WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
                return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${xrayBin.name}")
            }
            extraDnsttProcesses.add(orXrayProc)
            pumpProcessOutput("TunnelBear-OpenRung-Xray", orXrayProc) {}
            val orErr = awaitSocksReady("TunnelBear-OpenRung-Xray", orXrayProc, openRungPort, timeoutMs = 12_000L)
            if (orErr != null) {
                killProcessTree(orXrayProc)
                extraDnsttProcesses.remove(orXrayProc)
                if (orProc.isAlive) killProcessTree(orProc)
                extraDnsttProcesses.remove(orProc)
                WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
                return orErr
            }
            upstreamPort = openRungPort
        }

        if (userRequestedDisconnect) {
            return ConnectionError.HandshakeTimeout("Cancelled by user")
        }
        val effectiveChosen = ensureTunnelBearServerKey(chosen, upstreamPort)
        if (userRequestedDisconnect) {
            return ConnectionError.HandshakeTimeout("Cancelled by user")
        }
        val caFile = File(stateDir, "ca.pem").apply {
            if (effectiveChosen.caPem.isNotBlank()) {
                runCatching { createNewFile() }; setPrivateFileMode(this)
                writeText(effectiveChosen.caPem, Charsets.UTF_8); setPrivateFileMode(this)
            } else {
                WindowsSecurityHelper.secureWipeAndDelete(this)
            }
        }
        val certFile = File(stateDir, "client.crt").apply {
            if (effectiveChosen.certPem.isNotBlank()) {
                runCatching { createNewFile() }; setPrivateFileMode(this)
                writeText(effectiveChosen.certPem, Charsets.UTF_8); setPrivateFileMode(this)
            } else {
                WindowsSecurityHelper.secureWipeAndDelete(this)
            }
        }
        val keyFile = File(stateDir, "client.key").apply {
            if (effectiveChosen.keyPem.isNotBlank()) {
                runCatching { createNewFile() }; setPrivateFileMode(this)
                writeText(effectiveChosen.keyPem, Charsets.UTF_8); setPrivateFileMode(this)
            } else {
                WindowsSecurityHelper.secureWipeAndDelete(this)
            }
        }
        if (certFile.exists() && keyFile.exists()) {
            logs.append("TunnelBear", LogLevel.INFO, "OpenVPN mTLS client cert + PrivateKey.key ready")
        }

        // Only pre-resolve via direct DoH/DoT in direct mode; in warp/openrung modes keep DNS inside Hop 1.
        val preResolvedIp = if (mode == "direct") {
            val resolved = DnsWireCodec.resolveCleanIpv4Direct(effectiveChosen.host, timeoutMs = 2500)
            if (!resolved.isNullOrBlank() && resolved != effectiveChosen.host) {
                logs.append("TunnelBear", LogLevel.INFO, "Pre-resolved ${effectiveChosen.host} -> $resolved via encrypted DoH/DoT (bypassing ISP DNS reset)")
            }
            resolved
        } else {
            null
        }
        if (mode == "direct" && !preResolvedIp.isNullOrBlank() && !preResolvedIp.startsWith("127.")) {
            onBypassIps(listOf(preResolvedIp))
            logs.append("TunnelBear", LogLevel.INFO, "Bypassing TunnelBear direct IP $preResolvedIp in TUN")
        }
        if (userRequestedDisconnect) {
            return ConnectionError.HandshakeTimeout("Cancelled by user")
        }

        val cfgJson = ir.pnifox.core.vpn.OpenVpnConfigBuilder.buildSingBoxOpenVpnConfig(
            server = effectiveChosen,
            username = email,
            password = password,
            localSocksPort = socksPort,
            allowLan = false,
            httpProxyPort = 0,
            upstreamSocksPort = upstreamPort,
            protocolOverride = app.tunnelBearProtocolOverride,
            caPath = if (caFile.exists()) caFile.absolutePath else "",
            clientCertPath = if (certFile.exists()) certFile.absolutePath else "",
            clientKeyPath = if (keyFile.exists()) keyFile.absolutePath else "",
            resolvedServerIp = preResolvedIp,
            upstreamSupportsUdp = (mode == "warp"),
            dnsServerIp = app.effectiveDnsIpFor(ActiveSectionEngine.TUNNELBEAR),
            ipv6Enabled = app.ipv6Enabled,
        )
        runCatching { cfgFile.createNewFile() }
        setPrivateFileMode(cfgFile)
        cfgFile.writeText(cfgJson, Charsets.UTF_8)
        setPrivateFileMode(cfgFile)

        val snap = ir.pnifox.core.model.TunnelBearConnectSnapshot(
            serverName = chosen.name,
            countryCode = chosen.countryCode,
            host = chosen.host,
            port = chosen.port,
            transport = mode,
        )
        onEndpoint(snap.displayEndpointLabel())

        val tbNet = when {
            upstreamPort != null && mode != "warp" -> "tcp"
            app.tunnelBearProtocolOverride.equals("tcp", ignoreCase = true) -> "tcp"
            app.tunnelBearProtocolOverride.equals("udp", ignoreCase = true) -> "udp"
            upstreamPort != null -> "tcp"
            else -> if (chosen.proto.equals("tcp", ignoreCase = true)) "tcp" else "udp"
        }
        logs.append("TunnelBear", LogLevel.INFO, "Starting ${snap.displayEndpointLabel()} (${chosen.host}:${chosen.port}/$tbNet)")
        onStage(
            "Starting TunnelBear OpenVPN (${chosen.name})...",
            "راه‌اندازی OpenVPN تانل‌بیر (${chosen.name})...",
        )

        val authFailedRef = java.util.concurrent.atomic.AtomicBoolean(false)
        val dnsBlockedCount = java.util.concurrent.atomic.AtomicInteger(0)
        val fatalLineRef = java.util.concurrent.atomic.AtomicReference("")

        val sbProc = runCatching {
            ProcessBuilder(sbBin.absolutePath, "-mode", "singbox", "-config", cfgFile.absolutePath).withGoMemoryLimits(128)
                .directory(stateDir)
                .redirectErrorStream(true)
                .start()
        }.getOrElse { err ->
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${sbBin.name}")
        }
        coreProcess = sbProc
        pumpProcessOutput("TunnelBear-OVPN", sbProc) { line ->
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
        }

        val socksErr = awaitSocksReady("TunnelBear-OVPN", sbProc, socksPort, timeoutMs = 15_000L)
        if (socksErr != null) {
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            return socksErr
        }

        onStage(
            "Waiting for OpenVPN TLS handshake & auth (${chosen.name})...",
            "در حال انجام دست‌دهی OpenVPN و تایید اکانت تانل‌بیر (${chosen.name})...",
        )
        delay(2_000L)
        val readyDeadline = System.currentTimeMillis() + 33_000L
        var ovpnLive = false
        while (!userRequestedDisconnect && System.currentTimeMillis() < readyDeadline && sbProc.isAlive) {
            if (authFailedRef.get()) {
                WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
                killProcessTree(sbProc)
                coreProcess = null
                return ConnectionError.ProcessExited(
                    exitCode = -1,
                    lastLogLine = fatalLineRef.get().ifBlank { "AUTH_FAILED" },
                    reasonEn = "TunnelBear rejected your OpenVPN login (AUTH_FAILED). Check email/password (non-Google login), verify your email, and ensure your TunnelBear plan allows OpenVPN.",
                    reasonFa = "ورود OpenVPN توسط سرور TunnelBear رد شد (AUTH_FAILED). ایمیل/رمز (غیر از ورود مستقیم گوگل)، تایید ایمیل و پشتیبانی پلن اکانت از OpenVPN را بررسی کنید.",
                )
            }
            if (dnsBlockedCount.get() >= 3) {
                WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
                killProcessTree(sbProc)
                coreProcess = null
                return ConnectionError.HandshakeTimeout(
                    reasonEn = "Your ISP is resetting DoH DNS lookups for ${chosen.host}. Switch TunnelBear connection mode to WARP or OpenRung.",
                    reasonFa = "اینترنت شما درخواست‌های DoH برای ${chosen.host} را ریست می‌کند. حالت اتصال تانل‌بیر را روی زنجیره WARP یا OpenRung بگذارید.",
                )
            }
            val httpOk = runCatching {
                RealDelaySocketProber.openSocks5TcpTunnel(
                    socksHost = "127.0.0.1",
                    socksPort = socksPort,
                    targetHost = "1.1.1.1",
                    targetPort = 80,
                    timeoutMs = 2500,
                ).use { sock ->
                    sock.soTimeout = 2500
                    sock.getOutputStream().write("GET / HTTP/1.1\r\nHost: 1.1.1.1\r\nConnection: close\r\n\r\n".toByteArray())
                    sock.getOutputStream().flush()
                    val buf = ByteArray(128)
                    val n = sock.getInputStream().read(buf)
                    n > 0 && String(buf, 0, n, Charsets.ISO_8859_1).contains("HTTP/")
                }
            }.getOrDefault(false)
            if (httpOk) {
                ovpnLive = true
                break
            }
            delay(1_500L)
        }
        if (!ovpnLive) {
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            killProcessTree(sbProc)
            coreProcess = null
            if (authFailedRef.get()) {
                return ConnectionError.ProcessExited(
                    exitCode = -1,
                    lastLogLine = fatalLineRef.get().ifBlank { "AUTH_FAILED" },
                    reasonEn = "TunnelBear rejected your OpenVPN login (AUTH_FAILED). Check email/password and account verification.",
                    reasonFa = "ورود OpenVPN توسط سرور TunnelBear رد شد (AUTH_FAILED). ایمیل/رمز و تایید اکانت را بررسی کنید.",
                )
            }
            val hint = fatalLineRef.get().take(140)
            return ConnectionError.HandshakeTimeout(
                reasonEn = "TunnelBear OpenVPN did not complete handshake within 35s (${chosen.name}). Try switching transport mode (WARP / OpenRung) or another server.${if (hint.isNotBlank()) " [$hint]" else ""}",
                reasonFa = "دست‌دهی OpenVPN تانل‌بیر روی ${chosen.name} در ۳۵ ثانیه کامل نشد. حالت اتصال (WARP یا OpenRung) یا سرور دیگری را امتحان کنید.${if (hint.isNotBlank()) " [$hint]" else ""}",
            )
        }
        logs.append("TunnelBear-OVPN", LogLevel.INFO, "Desktop TunnelBear OpenVPN live data-plane verified on ${chosen.name} (mode=$mode)")
        return null
    }


    suspend fun getProtonAccountStatus(): ir.pnifox.core.model.ProtonAccountStatus = withContext(Dispatchers.IO) {
        val bridgeBin = coreLocator.binaryFile("proton-bridge.exe")
        if (!bridgeBin.exists()) return@withContext ir.pnifox.core.model.ProtonAccountStatus()
        runCatching {
            val stateDir = protonStateDir()
            val proc = ProcessBuilder(bridgeBin.absolutePath, "status", "--state-dir", stateDir.absolutePath).withGoMemoryLimits(64)
                .directory(stateDir)
                .redirectErrorStream(true)
                .start()
            val (_, text) = runProcessWithTimeout(proc, 8_000L)
            val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: return@runCatching ir.pnifox.core.model.ProtonAccountStatus()
            val o = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.parseToJsonElement(jsonLine) as kotlinx.serialization.json.JsonObject
            fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            fun i(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: 0
            fun b(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
            val cc = (o["countries"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull {
                (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() }
            }.orEmpty()
            ir.pnifox.core.model.ProtonAccountStatus(
                loggedIn = b("logged_in"),
                username = s("username"),
                plan = s("plan"),
                serverCount = i("server_count"),
                certExpiresAt = s("cert_expires_at"),
                countries = cc,
            )
        }.getOrDefault(ir.pnifox.core.model.ProtonAccountStatus())
    }

    suspend fun refreshProtonAccount(): Result<ir.pnifox.core.model.ProtonAccountStatus> = withContext(Dispatchers.IO) {
        val bridgeBin = coreLocator.binaryFile("proton-bridge.exe")
        if (!bridgeBin.exists()) return@withContext Result.failure(IllegalStateException("${bridgeBin.name} not found"))
        runCatching {
            val stateDir = protonStateDir()
            val cmd = buildList {
                add(bridgeBin.absolutePath)
                add("refresh")
                add("--state-dir"); add(stateDir.absolutePath)
                if (_tunnelState.value is TunnelState.Connected) {
                    val socksPort = (activeSocksGatewayPort ?: store.stateFlow.value.aetherSettings.localSocksPort).coerceIn(1024, 65535)
                    add("--api-proxy"); add("socks5://127.0.0.1:$socksPort")
                }
            }
            val proc = ProcessBuilder(cmd).withGoMemoryLimits(64)
                .directory(stateDir)
                .redirectErrorStream(true)
                .start()
            val (_, text) = runProcessWithTimeout(proc, 35_000L)
            val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: error("No JSON response from ${bridgeBin.name}")
            val o = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.parseToJsonElement(jsonLine) as kotlinx.serialization.json.JsonObject
            fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            fun i(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: 0
            fun b(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
            if (s("status") != "ok") {
                error(s("error").ifBlank { "Failed to refresh Proton servers" })
            }
            val cc = (o["countries"] as? kotlinx.serialization.json.JsonArray)?.mapNotNull {
                (it as? kotlinx.serialization.json.JsonPrimitive)?.content?.takeIf { c -> c.isNotBlank() }
            }.orEmpty()
            ir.pnifox.core.model.ProtonAccountStatus(
                loggedIn = b("logged_in"),
                username = s("username"),
                plan = s("plan"),
                serverCount = i("server_count"),
                certExpiresAt = s("cert_expires_at"),
                countries = cc,
            )
        }
    }

    suspend fun loginProtonAccount(
        username: String,
        password: String,
        totp: String = "",
    ): Result<ir.pnifox.core.model.ProtonAccountStatus> = withContext(Dispatchers.IO) {
        val bridgeBin = coreLocator.binaryFile("proton-bridge.exe")
        if (!bridgeBin.exists()) return@withContext Result.failure(IllegalStateException("${bridgeBin.name} not found"))
        val openRungBin = coreLocator.binaryFile("openrung-bridge.exe")
        val xrayBin = coreLocator.binaryFile("xray.exe")
        val warpBin = coreLocator.binaryFile("pnifox-core.exe")
        val stateDir = protonStateDir()
        var tempOrBridge: Process? = null
        var tempOrXray: Process? = null
        var tempWarp: Process? = null
        val loginOrCfgFile = File(store.runtimeDir, "proton-login-openrung-xray.json")
        val tempOrPort = pickFreeLocalPort(10859)
        val tempWarpPort = pickFreeLocalPort(10858)
        val tempWarpCtrlPort = pickFreeLocalPort(19858)
        return@withContext protonStateMutex.withLock {
        try {
            var apiProxyArg = ""

            // Priority 1: Reuse already-connected PNIFOX tunnel (OpenRung, Unblock, Firefox, PNIFOX Core, Servers, MHR)
            val connectedState = _tunnelState.value as? TunnelState.Connected
            if (connectedState != null && connectedState.section != ActiveSectionEngine.DNS) {
                val candidatePorts = linkedSetOf<Int>()
                if (connectedState.localSocksPort > 0) candidatePorts += connectedState.localSocksPort
                val cfgSocks = store.stateFlow.value.aetherSettings.localSocksPort
                if (cfgSocks > 0) candidatePorts += cfgSocks
                candidatePorts += 10818
                for (p in candidatePorts) {
                    val alive = runCatching {
                        java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", p), 300) }
                        true
                    }.getOrDefault(false)
                    if (alive) {
                        apiProxyArg = "socks5://127.0.0.1:$p"
                        logs.append("Proton", LogLevel.INFO, "Proton login using active ${connectedState.section.titleEn} tunnel on 127.0.0.1:$p")
                        break
                    }
                }
            }

            // Priority 2: If not connected, spin up a temporary OpenRung relay (works on Iran Wi-Fi even when WARP is blocked)
            if (apiProxyArg.isBlank() && openRungBin.exists() && xrayBin.exists()) {
                val orStateDir = openRungStateDir()
                val orCfgFile = loginOrCfgFile
                WindowsSecurityHelper.secureWipeAndDelete(orCfgFile)
                val orProc = runCatching {
                    ProcessBuilder(
                        openRungBin.absolutePath,
                        "connect",
                        "--state-dir", orStateDir.absolutePath,
                        "--xray-config", orCfgFile.absolutePath,
                        "--socks-port", tempOrPort.toString(),
                        "--mode", "auto",
                    ).directory(orStateDir).redirectErrorStream(true).start()
                }.getOrNull()
                if (orProc != null) {
                    tempOrBridge = orProc
                    val orReader = orProc.inputStream.bufferedReader()
                    var orReadyLine: String? = null
                    var loginOrTransport = ""
                    val orDeadline = System.currentTimeMillis() + 25_000L
                    val orWatchdog = scope.launch {
                        delay(27_000L)
                        if (orProc.isAlive) killProcessTree(orProc)
                    }
                    try {
                        while (currentCoroutineContext().isActive && System.currentTimeMillis() < orDeadline) {
                            val ln = runCatching { orReader.readLine() }.getOrNull() ?: break
                            val t = ln.trim()
                            if (t.startsWith("{") && t.endsWith("}")) {
                                val obj = runCatching { json.parseToJsonElement(t) as? JsonObject }.getOrNull()
                                val st = obj?.get("status")?.jsonPrimitive?.contentOrNull?.lowercase()
                                if (st == "ready") {
                                    orReadyLine = t
                                    loginOrTransport = obj?.get("transport")?.jsonPrimitive?.contentOrNull?.trim()?.lowercase().orEmpty()
                                    break
                                } else if (st == "error") {
                                    break
                                }
                            }
                        }
                    } finally {
                        orWatchdog.cancel()
                    }
                    if (orReadyLine != null && orCfgFile.exists()) {
                        if (loginOrTransport == "wss") {
                            pumpReaderOutput("Proton-Login-OpenRung-WSS", orReader)
                        } else {
                            runCatching { orReader.close() }
                            runCatching { orProc.waitFor(1_500L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                            if (orProc.isAlive) killProcessTree(orProc)
                            tempOrBridge = null
                        }
                        normalizeXrayConfigFor2612(orCfgFile)
                        val xrPb = ProcessBuilder(xrayBin.absolutePath, "run", "-c", orCfgFile.absolutePath).withGoMemoryLimits(128)
                            .directory(xrayBin.parentFile)
                            .redirectErrorStream(true)
                        xrPb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
                        val xrProc = runCatching { xrPb.start() }.getOrNull()
                        if (xrProc != null) {
                            tempOrXray = xrProc
                            pumpProcessOutput("Proton-Login-OpenRung", xrProc) {}
                            val xrErr = awaitSocksReady("Proton-Login-OpenRung", xrProc, tempOrPort, timeoutMs = 10_000L)
                            if (xrErr == null) {
                                apiProxyArg = "socks5://127.0.0.1:$tempOrPort"
                                logs.append("Proton", LogLevel.INFO, "Proton login using temporary OpenRung relay on 127.0.0.1:$tempOrPort")
                                delay(400L)
                            }
                        }
                    } else {
                        killProcessTree(orProc)
                        tempOrBridge = null
                    }
                }
            }

            // Priority 3: Fallback to temporary WARP MASQUE proxy
            if (apiProxyArg.isBlank() && warpBin.exists()) {
                val warpId = File(stateDir, "warp-masque-id.json")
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
                    "--identity", warpId.absolutePath,
                    "--control-bind", "127.0.0.1:$tempWarpCtrlPort",
                ).directory(stateDir).redirectErrorStream(true).start()
                tempWarp?.let { pumpProcessOutput("Proton-Login-WARP", it) {} }
                val err = awaitSocksReady("Proton-Login-WARP", tempWarp, tempWarpPort, timeoutMs = 18_000L)
                if (err == null) {
                    apiProxyArg = "socks5://127.0.0.1:$tempWarpPort"
                    delay(700L)
                }
            }

            if (apiProxyArg.isBlank()) {
                logs.append("Proton", LogLevel.WARN, "No Hop-1 relay available for Proton login; falling back to direct connection to vpn-api.proton.me")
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
            val pb = ProcessBuilder(cmd).withGoMemoryLimits(64).directory(stateDir).redirectErrorStream(true)
            pb.environment()["PROTON_PASS"] = password
            if (totp.isNotBlank()) {
                pb.environment()["PROTON_TOTP"] = totp.trim()
            }
            val proc = pb.start()
            val loginWatchdog = scope.launch {
                delay(50_000L)
                if (proc.isAlive) killProcessTree(proc)
            }
            val text = try {
                readStreamBounded(proc.inputStream, maxBytes = 2 * 1024 * 1024)
            } finally {
                loginWatchdog.cancel()
                runCatching { proc.waitFor(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                if (proc.isAlive) killProcessTree(proc)
            }
            val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: return@withLock Result.failure(IllegalStateException("No response from Proton login"))
            val o = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.parseToJsonElement(jsonLine) as kotlinx.serialization.json.JsonObject
            val st = (o["status"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            if (st != "ok") {
                val err = (o["error"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "Proton login failed"
                return@withLock Result.failure(IllegalStateException(err))
            }
            Result.success(getProtonAccountStatus())
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (tempOrXray != null) killProcessTree(tempOrXray)
            if (tempOrBridge != null) killProcessTree(tempOrBridge)
            if (tempWarp != null) killProcessTree(tempWarp)
            WindowsSecurityHelper.secureWipeAndDelete(loginOrCfgFile)
        }
        }
    }

    suspend fun fetchProtonServers(country: String = "AUTO"): Result<List<ir.pnifox.core.model.ProtonServerInfo>> = withContext(Dispatchers.IO) {
        val bridgeBin = coreLocator.binaryFile("proton-bridge.exe")
        if (!bridgeBin.exists()) return@withContext Result.failure(IllegalStateException("${bridgeBin.name} not found"))
        runCatching {
            val stateDir = protonStateDir()
            val cmd = buildList {
                add(bridgeBin.absolutePath)
                add("servers")
                add("--state-dir"); add(stateDir.absolutePath)
                val c = country.trim().uppercase()
                if (c.isNotBlank() && c != "AUTO") {
                    add("--country"); add(c)
                }
            }
            val proc = ProcessBuilder(cmd).withGoMemoryLimits(128).withGoMemoryLimits(64).directory(stateDir).redirectErrorStream(true).start()
            val (_, text) = runProcessWithTimeout(proc, 10_000L)
            val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: error("No JSON output from ${bridgeBin.name}")
            val o = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }.parseToJsonElement(jsonLine) as kotlinx.serialization.json.JsonObject
            val st = (o["status"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
            if (st != "ok") {
                val err = (o["error"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "Failed to load Proton servers"
                error(err)
            }
            val arr = o["servers"] as? kotlinx.serialization.json.JsonArray ?: kotlinx.serialization.json.JsonArray(emptyList())
            arr.mapNotNull { el ->
                val s = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                fun gs(k: String) = (s[k] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                fun gi(k: String) = (s[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: 0
                ir.pnifox.core.model.ProtonServerInfo(
                    name = gs("name"),
                    country = gs("country"),
                    city = gs("city"),
                    entryIp = gs("entry_ip"),
                    load = gi("load"),
                    tier = gi("tier"),
                )
            }.sortedWith(compareBy<ir.pnifox.core.model.ProtonServerInfo> { it.load }.thenBy { it.name })
        }
    }

    suspend fun logoutProtonAccount(): Result<Unit> = withContext(Dispatchers.IO) {
        val bridgeBin = coreLocator.binaryFile("proton-bridge.exe")
        runCatching {
            val stateDir = protonStateDir()
            if (bridgeBin.exists()) {
                val proc = ProcessBuilder(bridgeBin.absolutePath, "logout", "--state-dir", stateDir.absolutePath).withGoMemoryLimits(64)
                    .directory(stateDir)
                    .redirectErrorStream(true)
                    .start()
                runProcessWithTimeout(proc, 5_000L)
            } else {
                File(stateDir, "session.json").delete()
                File(stateDir, "wg_cert.json").delete()
                File(stateDir, "servers.json").delete()
            }
            Unit
        }
    }

    private suspend fun startOpenRung(
        app: AppSettings,
        socksPort: Int,
        onEndpoint: (String) -> Unit = {},
        onRelayIps: (List<String>) -> Unit = {},
        onStage: (en: String, fa: String) -> Unit = { _, _ -> },
    ): ConnectionError? {
        val bridgeBin = coreLocator.binaryFile("openrung-bridge.exe")
        if (!bridgeBin.exists()) {
            return ConnectionError.MissingBinary(
                binaryName = bridgeBin.name,
                expectedAbiPath = bridgeBin.absolutePath,
                buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
            )
        }
        val xrayBin = coreLocator.binaryFile("xray.exe")
        if (!xrayBin.exists()) {
            return ConnectionError.MissingBinary(
                binaryName = xrayBin.name,
                expectedAbiPath = xrayBin.absolutePath,
                buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
            )
        }

        val stateDir = openRungStateDir()
        val cfgFile = File(store.runtimeDir, "openrung-xray.json")
        WindowsSecurityHelper.secureWipeAndDelete(cfgFile)

        onStage("Discovering signed OpenRung relays...", "در حال یافتن رله‌های فعال OpenRung...")
        val requestedMode = when (app.openRungTransportMode.trim().lowercase()) {
            "reality", "direct" -> "direct"
            "wss" -> "wss"
            else -> "auto"
        }
        val cmd = buildList {
            add(bridgeBin.absolutePath)
            add("connect")
            add("--state-dir=${stateDir.absolutePath}")
            add("--xray-config=${cfgFile.absolutePath}")
            add("--socks-port=$socksPort")
            val rid = ChainBridgeArgBuilder.sanitizeCliValue(app.openRungRelayId)
            val c = ChainBridgeArgBuilder.sanitizeCliValue(app.openRungCountry).uppercase()
            if (rid.isNotBlank()) {
                add("--relay-id=$rid")
            } else if (c.length == 2 && c != "AUTO" && c.all { it in 'A'..'Z' }) {
                add("--country=$c")
            }
            val customBroker = ChainBridgeArgBuilder.sanitizeCliValue(app.chainBridgeSettings.openRungBrokerUrl)
            if (app.chainBridgeSettings.openRungManualMode && ChainBridgeArgBuilder.isSafeOpenRungBrokerUrl(customBroker)) {
                add("--broker=$customBroker")
            }
            add("--mode=$requestedMode")
        }
        logs.append("OpenRung", LogLevel.INFO, "Launching ${bridgeBin.name} connect (country=${app.openRungCountry}, transport=$requestedMode)")

        val bridgeProc = runCatching {
            ProcessBuilder(cmd)
                .directory(stateDir)
                .redirectErrorStream(true)
                .start()
        }.getOrElse { err ->
            return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${bridgeBin.name}")
        }

        val reader = bridgeProc.inputStream.bufferedReader()
        var activeReader: java.io.BufferedReader = reader
        var readyLine: String? = null
        var errorMsg: String? = null
        val deadline = System.currentTimeMillis() + 35_000L
        val readWatchdog = scope.launch {
            while (System.currentTimeMillis() < deadline + 2_000L && bridgeProc.isAlive) {
                if (userRequestedDisconnect) {
                    killProcessTree(bridgeProc)
                    break
                }
                delay(250L)
            }
            if (bridgeProc.isAlive) killProcessTree(bridgeProc)
        }
        try {
            while (!userRequestedDisconnect && System.currentTimeMillis() < deadline) {
                val line = runCatching { reader.readLine() }.getOrNull() ?: break
                val trimmed = line.trim()
                if (trimmed.isEmpty()) continue
                logs.append("OpenRung", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(trimmed)))
                if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                    val obj = runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
                    val st = obj?.get("status")?.jsonPrimitive?.contentOrNull?.lowercase()
                    if (st == "ready") {
                        readyLine = trimmed
                        break
                    } else if (st == "error") {
                        errorMsg = trimmed
                        break
                    }
                }
            }
        } finally {
            readWatchdog.cancel()
        }

        var activeBridgeProc = bridgeProc
        val errLower = errorMsg.orEmpty().lowercase()
        val hitTransientFailure = errLower.contains("cloudfront") ||
            errLower.contains("connection reset") ||
            errLower.contains("wss ticket") ||
            errLower.contains("eof") ||
            errLower.contains("timeout") ||
            errLower.contains("broken pipe") ||
            errLower.contains("forcibly closed") ||
            errLower.contains("connection refused")
        if (!userRequestedDisconnect && readyLine == null && requestedMode == "auto" && hitTransientFailure) {
            runCatching { reader.close() }
            killProcessTree(activeBridgeProc)
            logs.append("OpenRung", LogLevel.WARN, "Auto mode hit ISP reset/timeout — retrying directly with --mode=wss...")
            onStage("Auto mode reset by ISP — retrying OpenRung WSS...", "حالت خودکار ریست شد — تلاش مجدد با OpenRung WSS...")
            val wssCmd = cmd.map { if (it.startsWith("--mode=")) "--mode=wss" else it }
            val wssProc = runCatching {
                ProcessBuilder(wssCmd).withGoMemoryLimits(64).directory(stateDir).redirectErrorStream(true).start()
            }.onFailure { err ->
                logs.append("OpenRung", LogLevel.ERROR, "Failed to launch WSS retry process: ${err.message}")
            }.getOrNull()
            if (wssProc != null) {
                activeBridgeProc = wssProc
                val wssReader = wssProc.inputStream.bufferedReader()
                activeReader = wssReader
                val wssDeadline = System.currentTimeMillis() + 30_000L
                val wssWatchdog = scope.launch {
                    while (System.currentTimeMillis() < wssDeadline + 2_000L && wssProc.isAlive) {
                        if (userRequestedDisconnect) {
                            killProcessTree(wssProc)
                            break
                        }
                        delay(250L)
                    }
                    if (wssProc.isAlive) killProcessTree(wssProc)
                }
                try {
                    while (!userRequestedDisconnect && System.currentTimeMillis() < wssDeadline) {
                        val line = runCatching { wssReader.readLine() }.getOrNull() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isEmpty()) continue
                        logs.append("OpenRung", LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(trimmed)))
                        if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                            val obj = runCatching { json.parseToJsonElement(trimmed) as? JsonObject }.getOrNull()
                            val st = obj?.get("status")?.jsonPrimitive?.contentOrNull?.lowercase()
                            if (st == "ready") {
                                readyLine = trimmed
                                break
                            } else if (st == "error") {
                                errorMsg = trimmed
                                break
                            }
                        }
                    }
                } finally {
                    wssWatchdog.cancel()
                }
            }
        }

        if (userRequestedDisconnect || readyLine == null) {
            runCatching { activeReader.close() }
            killProcessTree(activeBridgeProc)
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            val msg = errorMsg ?: "OpenRung broker discovery failed or timed out"
            logs.append("OpenRung", LogLevel.ERROR, WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(msg)))
            return ConnectionError.HandshakeTimeout(msg)
        }

        val readyObj = runCatching { json.parseToJsonElement(readyLine) as? JsonObject }.getOrNull()
        fun extractJsonStr(@Suppress("UNUSED_PARAMETER") raw: String, key: String): String =
            readyObj?.get(key)?.jsonPrimitive?.contentOrNull.orEmpty()
        fun extractJsonInt(@Suppress("UNUSED_PARAMETER") raw: String, key: String): Int =
            readyObj?.get(key)?.jsonPrimitive?.intOrNull ?: -1

        val relayIps = extractOpenRungRelayIps(readyLine)
        if (relayIps.isNotEmpty()) {
            onRelayIps(relayIps.toList())
            val tunLabel = if (WindowsPrivilegeHelper.isWindows()) "WinTUN" else "TUN"
            logs.append("OpenRung", LogLevel.INFO, "Bypassing ${relayIps.size} OpenRung relay/broker IP(s) in $tunLabel: ${relayIps.joinToString(", ")}")
        }

        val snap = ir.pnifox.core.model.OpenRungConnectSnapshot(
            relayId = extractJsonStr(readyLine, "relay_label").ifBlank { extractJsonStr(readyLine, "relay_id") },
            country = extractJsonStr(readyLine, "country_code").ifBlank { extractJsonStr(readyLine, "country") },
            region = extractJsonStr(readyLine, "region"),
            city = extractJsonStr(readyLine, "city"),
            transport = extractJsonStr(readyLine, "transport"),
            broker = extractJsonStr(readyLine, "broker_url"),
            latencyMs = extractJsonInt(readyLine, "latency_ms"),
        )
        onEndpoint(snap.displayEndpointLabel())
        logs.append("OpenRung", LogLevel.INFO, "Selected ${snap.displayEndpointLabel()} via ${WindowsSecurityHelper.sanitizeLogLine(snap.broker)}")

        if (snap.transport.equals("wss", ignoreCase = true)) {
            extraDnsttProcesses.add(activeBridgeProc)
            pumpReaderOutput("OpenRung-WSS", activeReader)
        } else {
            runCatching { activeReader.close() }
            runCatching { activeBridgeProc.waitFor(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
            if (activeBridgeProc.isAlive) killProcessTree(activeBridgeProc)
        }

        if (userRequestedDisconnect) {
            if (activeBridgeProc.isAlive) killProcessTree(activeBridgeProc)
            extraDnsttProcesses.remove(activeBridgeProc)
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            return ConnectionError.HandshakeTimeout("Cancelled by user")
        }

        if (!cfgFile.exists() || cfgFile.length() < 32L) {
            if (activeBridgeProc.isAlive) killProcessTree(activeBridgeProc)
            extraDnsttProcesses.remove(activeBridgeProc)
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            return ConnectionError.ProcessExited(-1, "openrung-xray.json was not written")
        }

        normalizeXrayConfigFor2612(cfgFile)
        onStage("Starting Xray VLESS+REALITY (${snap.relayId})...", "راه‌اندازی تونل Xray VLESS+REALITY (${snap.relayId})...")
        val pb = ProcessBuilder(xrayBin.absolutePath, "run", "-c", cfgFile.absolutePath).withGoMemoryLimits(128)
            .directory(xrayBin.parentFile)
            .redirectErrorStream(true)
        pb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
        val xrayProc = runCatching { pb.start() }.getOrElse { err ->
            if (activeBridgeProc.isAlive) killProcessTree(activeBridgeProc)
            extraDnsttProcesses.remove(activeBridgeProc)
            WindowsSecurityHelper.secureWipeAndDelete(cfgFile)
            return ConnectionError.ProcessExited(-1, err.message ?: "Failed to start ${xrayBin.name}")
        }
        coreProcess = xrayProc
        pumpProcessOutput("OpenRung-Xray", xrayProc) {}
        return awaitSocksReady("OpenRung-Xray", xrayProc, socksPort, timeoutMs = 12_000L)
    }

    suspend fun fetchOpenRungRelays(country: String = "AUTO"): Result<List<ir.pnifox.core.model.OpenRungRelayInfo>> =
        withContext(Dispatchers.IO) {
            val bridgeBin = coreLocator.binaryFile("openrung-bridge.exe")
            if (!bridgeBin.exists()) {
                return@withContext Result.failure(IllegalStateException("${bridgeBin.name} not found"))
            }
            runCatching {
                val stateDir = openRungStateDir()
                val reqCountry = ChainBridgeArgBuilder.sanitizeCliValue(country).uppercase()
                val cmd = buildList {
                    add(bridgeBin.absolutePath)
                    add("list")
                    add("--probe")
                    add("--limit=20")
                    add("--timeout=22")
                    add("--state-dir=${stateDir.absolutePath}")
                    if (reqCountry.length == 2 && reqCountry != "AUTO" && reqCountry.all { it in 'A'..'Z' }) {
                        add("--country=$reqCountry")
                    }
                }
                val proc = ProcessBuilder(cmd).withGoMemoryLimits(128)
                    .directory(stateDir)
                    .redirectErrorStream(true)
                    .start()
                val parentCtx = currentCoroutineContext()
                val listWatchdog = scope.launch {
                    val endAt = System.currentTimeMillis() + 26_000L
                    while (System.currentTimeMillis() < endAt && proc.isAlive) {
                        if (!parentCtx.isActive) {
                            killProcessTree(proc)
                            break
                        }
                        delay(200L)
                    }
                    if (proc.isAlive) killProcessTree(proc)
                }
                val text = try {
                    readStreamBounded(proc.inputStream, maxBytes = 2 * 1024 * 1024)
                } finally {
                    listWatchdog.cancel()
                    runCatching { proc.waitFor(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS) }
                    if (proc.isAlive) killProcessTree(proc)
                }
                val jsonLine = text.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") && it.endsWith("}") }
                    ?: run {
                        val startIdx = text.indexOf('{')
                        val endIdx = text.lastIndexOf('}')
                        if (startIdx >= 0 && endIdx > startIdx) text.substring(startIdx, endIdx + 1) else null
                    }
                    ?: error("No JSON output from ${bridgeBin.name}")
                val parsed = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
                    .parseToJsonElement(jsonLine) as kotlinx.serialization.json.JsonObject
                val status = (parsed["status"] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                if (status == "error") {
                    val err = (parsed["error"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "OpenRung list failed"
                    error(err)
                }
                val arr = parsed["relays"] as? kotlinx.serialization.json.JsonArray ?: kotlinx.serialization.json.JsonArray(emptyList())
                arr.mapNotNull { el ->
                    val o = el as? kotlinx.serialization.json.JsonObject ?: return@mapNotNull null
                    fun s(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content.orEmpty()
                    fun i(k: String) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toIntOrNull() ?: -1
                    fun b(k: String, d: Boolean) = (o[k] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: d
                    ir.pnifox.core.model.OpenRungRelayInfo(
                        id = s("label").ifBlank { s("id") },
                        country = s("country_code").ifBlank { s("country") },
                        region = s("region"),
                        city = s("city"),
                        latencyMs = i("latency_ms"),
                        hasReality = b("has_reality", true),
                        hasWss = b("has_wss", false),
                    )
                }.filter { reqCountry.isBlank() || reqCountry == "AUTO" || it.country.equals(reqCountry, ignoreCase = true) }.sortedWith(compareBy<ir.pnifox.core.model.OpenRungRelayInfo> { if (it.latencyMs > 0) it.latencyMs else Int.MAX_VALUE }.thenBy { it.id })
            }
        }

    private suspend fun startPnifoxCore(app: AppSettings, aether: AetherSettings, socksPort: Int): ConnectionError? {
        val bin = coreLocator.binaryFile("pnifox-core.exe")
        if (!bin.exists()) {
            return ConnectionError.MissingBinary(
                binaryName = bin.name,
                expectedAbiPath = bin.absolutePath,
                buildHint = "Run scripts/fetch-windows-cores.ps1 or scripts/fetch-linux-cores.sh",
            )
        }

        val cleanLanePort = 10826
        val operaLanePort = 10828
        val operaBridgePort = 10829
        val fastUpstreamArg = ""
        val cleanUpstreams = mutableListOf<String>()

        val aetherBin = coreLocator.binaryFile("aether.exe")
        val operaBin = coreLocator.binaryFile("opera-proxy.exe")
        val nativeMasqueEnabled = true
        val cleanExitEngine = app.pnifoxCoreCleanExitEngine.trim().uppercase()
        val noChainMode = cleanExitEngine == "NONE"
        val turboEnabled = !noChainMode && app.pnifoxCoreTurboDualExit && aetherBin.exists()
        val reqCountry = app.pnifoxCoreExitCountry.trim().uppercase()
        val operaSupportsExactCountry = reqCountry in setOf("", "AUTO", "EU", "AM", "AS", "SE", "US", "SG")
        val useOperaCleanExit = !noChainMode && operaBin.exists() && (cleanExitEngine == "OPERA" || (cleanExitEngine != "PSIPHON" && operaSupportsExactCountry))
        if (useOperaCleanExit) {
            cleanUpstreams.add("http://127.0.0.1:$operaLanePort")
        }
        if (nativeMasqueEnabled) {
            // Lane 1 (Max-Speed): 100% Native Go WARP MASQUE H3+STUN / H2+Fragment inside pnifox-core (zero Aether dependency!)
            logs.append(
                "PNIFOX-Core",
                LogLevel.INFO,
                if (noChainMode) {
                    "Direct MASQUE mode (no Opera/Psiphon chain): Native Go MASQUE H3+STUN (auto H2 fallback) inside pnifox-core"
                } else {
                    "Lane 1 Fast Tunnel: Native Go MASQUE H3+STUN (auto H2 fallback) enabled inside pnifox-core"
                },
            )
        }
        if (turboEnabled) {

            val includePsiphonCleanExit = cleanExitEngine != "OPERA" || !operaBin.exists()

            // Lane 2B (Clean Exit): WARP->Psiphon sharing warm store.aetherDir (psiphon-cache + verified MASQUE gateway)
            val cleanDir = store.aetherDir.apply { mkdirs() }
            val cleanApp = app.copy(
                allowLan = false,
                activePreset = OneTapPreset.WARP_TO_PSIPHON,
                exitNode = ExitNode.PSIPHON,
            )
            val cleanAether = aether.copy(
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
                psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                psiphonExitCountry = app.pnifoxCoreExitCountry.ifBlank { aether.psiphonExitCountry }.ifBlank { "AUTO" },
                torEnabled = false,
                echEnabled = false,
                smartEchBootstrap = false,
                echBase64Override = "",
            )
            val cleanArgs = argBuilder.buildRunArgs(
                appSettings = cleanApp,
                aether = cleanAether,
                nativeDir = coreLocator.resolveCoresDirectory().absolutePath,
                workDir = cleanDir,
                psiphonServersDatPath = null,
                routesFile = null,
                exposeLocalHttpProxy = false,
                forceFreshScan = false,
                hasGlobalIpv6 = AetherArgBuilder.hasRoutableGlobalIpv6(),
            )
            val cleanCmd = listOf(aetherBin.absolutePath) + cleanArgs
            killOrphanedPsiphonWindows()
            val cleanProc = runCatching {
                val pb = ProcessBuilder(cleanCmd).withGoMemoryLimits(128)
                    .directory(aetherBin.parentFile)
                    .redirectErrorStream(true)
                val curPath = pb.environment()["PATH"].orEmpty()
                pb.environment()["PATH"] = "${aetherBin.parentFile.absolutePath}${File.pathSeparator}$curPath"
                pb.start()
            }.getOrNull()
            if (cleanProc != null) {
                extraDnsttProcesses.add(cleanProc)
                pumpProcessOutput("PNIFOX-CleanExit", cleanProc) {}
                // Always include Psiphon (:10826) as backup behind Opera (:10828) when CleanExit is active
                // so Global Clean Exit never deadlocks while OperaVPN is registering through Psiphon.
                if (includePsiphonCleanExit || useOperaCleanExit) {
                    cleanUpstreams.add("127.0.0.1:$cleanLanePort")
                }
                // Always warm-wait for Psiphon when Global Foreign IP is ON (even in Auto Opera+Psiphon mode)
                // or when Opera VPN needs Psiphon (:10826) as its -api-proxy to bypass IR code=801 registration block.
                val shouldAwaitCleanExit = app.pnifoxCoreGlobalForeignIp || useOperaCleanExit
                if (shouldAwaitCleanExit) {
                    val waitMs = if (app.pnifoxCoreGlobalForeignIp) 15_000L else 10_000L
                    val readyErr = awaitSocksReady("PNIFOX-CleanExit", cleanProc, cleanLanePort, timeoutMs = waitMs)
                    logs.append(
                        "PNIFOX-Core",
                        if (readyErr == null) LogLevel.INFO else LogLevel.WARN,
                        if (readyErr == null) "Clean Foreign-IP Exit READY on 127.0.0.1:$cleanLanePort" else "Clean Foreign-IP Exit warming up; Fast Lane active until ready.",
                    )
                } else {
                    logs.append("PNIFOX-Core", LogLevel.INFO, "Fallback Clean Exit (Psiphon) warming up on 127.0.0.1:$cleanLanePort")
                }
            }
        }

        val cleanUpstreamArg = cleanUpstreams.joinToString(",")
        val cmd = buildList {
            add(bin.absolutePath)
            add("--mode"); add("proxy")
            add("--bind"); add("127.0.0.1:$socksPort")
            add("--autopilot=${app.pnifoxCoreAutoPilot}")
            add("--tls-record-split=${app.pnifoxCoreTlsRecordSplit}")
            add("--bypass-iran=${app.bypassIranEnabled}")
            add("--prewarm-ttl"); add(app.pnifoxCorePrewarmTtlSec.coerceIn(0, 60).toString())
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
                if (aether.sni.isNotBlank()) {
                    add("--masque-sni"); add(aether.sni.trim())
                }
                add("--stun-preamble=true")
                add("--identity"); add(File(store.dataDir, "pnifox-masque-id.json").absolutePath)
                add("--gateway-cache"); add(File(store.dataDir, "pnifox-gateway-cache.json").absolutePath)
                add("--psiphon-fallback=${!noChainMode}")
                if (!noChainMode) {
                    add("--psiphon-cache"); add(File(store.dataDir, "pnifox-psiphon-cache").absolutePath)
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
                add("--global-clean-exit=${app.pnifoxCoreGlobalForeignIp}")
            }
            if (turboEnabled) {
                add("--strict-clean-socks"); add("127.0.0.1:$cleanLanePort")
            }
            val enableOperaBridge = turboEnabled && useOperaCleanExit
            if (enableOperaBridge) {
                add("--opera-bridge-bind"); add("127.0.0.1:$operaBridgePort")
                add("--opera-api-socks"); add("127.0.0.1:$cleanLanePort")
            }
            add("--control-bind"); add("127.0.0.1:${PnifoxCoreControlClient.DEFAULT_PORT}")
        }
        val controlToken = LocalSocksSessionAuth.generateControlToken()
        logs.append("PNIFOX-Core", LogLevel.INFO, "Launching: ${WindowsSecurityHelper.sanitizeLogLine(cmd.joinToString(" "))}")
        val proc = ProcessBuilder(cmd).withGoMemoryLimits(128)
            .directory(store.dataDir)
            .redirectErrorStream(true)
            .apply { environment()["PNIFOX_CONTROL_TOKEN"] = controlToken }
            .start()
        coreProcess = proc
        pumpProcessOutput("PNIFOX-Core", proc) {}
        val coreReadyErr = awaitSocksReady("PNIFOX-Core", proc, socksPort, timeoutMs = 20_000L)
        if (coreReadyErr == null && useOperaCleanExit) {
            val operaRegion = when (app.pnifoxCoreExitCountry.trim().uppercase()) {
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
                add(operaBin.absolutePath)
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
                    .directory(operaBin.parentFile)
                    .redirectErrorStream(true)
                    .start()
            }.getOrNull()
            if (operaProc != null) {
                extraDnsttProcesses.add(operaProc)
                pumpProcessOutput("PNIFOX-OperaVPN", operaProc) {}
                val modeDesc = if (turboEnabled) "API via CleanIP, Data via WARP" else "Direct Standalone"
                logs.append("PNIFOX-Core", LogLevel.INFO, "Opera VPN Clean Exit ($operaRegion: $modeDesc) starting on http://127.0.0.1:$operaLanePort")
            }
        }
        return coreReadyErr
    }

    @Volatile private var lastScannedPnifoxGateway: Pair<String, String>? = null

    fun clearPnifoxCoreGatewayCache() {
        lastScannedPnifoxGateway = null
        runCatching { File(store.dataDir, "pnifox-gateway-cache.json").delete() }
    }

    suspend fun runPnifoxCoreScanOnce(): Result<String> {
        val cacheFile = File(store.dataDir, "pnifox-gateway-cache.json")
        runCatching { if (cacheFile.exists()) cacheFile.delete() }
        lastScannedPnifoxGateway = null
        val res = runPnifoxCoreOneShot(
            listOf("--mode", "scan", "--scan-probes", "24", "--gateway-cache", cacheFile.absolutePath),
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

    suspend fun runPnifoxCoreOneShot(args: List<String>, timeoutMs: Long = 15_000L): Result<String> = withContext(Dispatchers.IO) {
        val bin = coreLocator.binaryFile("pnifox-core.exe")
        if (!bin.exists()) {
            return@withContext Result.failure(IllegalStateException("${bin.name} not found in ${bin.parentFile?.absolutePath}"))
        }
        runCatching {
            val proc = ProcessBuilder(listOf(bin.absolutePath) + args)
                .directory(store.dataDir)
                .redirectErrorStream(true)
                .start()
            val sb = StringBuilder()
            val reader = Thread {
                runCatching {
                    proc.inputStream.bufferedReader().forEachLine { line ->
                        val clean = WindowsSecurityHelper.sanitizeLogLine(line)
                        sb.appendLine(clean)
                        logs.append("PNIFOX-Core", LogLevel.INFO, clean)
                    }
                }
            }.apply { isDaemon = true; start() }
            val finished = proc.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (!finished) killProcessTree(proc)
            reader.join(1_000L)
            sb.toString().trim().ifBlank { "Completed (exit=${if (finished) proc.exitValue() else -1})" }
        }
    }

    private fun runProcessWithTimeout(
        proc: Process,
        timeoutMs: Long,
        onLine: ((String) -> Unit)? = null,
    ): Pair<Boolean, String> {
        val sb = StringBuilder()
        val reader = Thread {
            runCatching {
                proc.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                    sb.appendLine(line)
                    onLine?.invoke(line)
                }
            }
        }.apply { isDaemon = true; start() }
        val finished = runCatching { proc.waitFor(timeoutMs, TimeUnit.MILLISECONDS) }.getOrDefault(false)
        if (!finished) {
            killProcessTree(proc)
        }
        runCatching { reader.join(1_000L) }
        return finished to sb.toString()
    }

    private fun openRungStateDir(): File = File(store.dataDir, "openrung").apply {
        mkdirs()
        WindowsSecurityHelper.hardenDirectoryAcl(this)
    }

    private fun pumpReaderOutput(tag: String, reader: java.io.BufferedReader) {
        Thread({
            runCatching {
                reader.use { r ->
                    while (true) {
                        val line = r.readLine() ?: break
                        val trimmed = line.trim()
                        if (trimmed.isNotEmpty()) {
                            logs.append(tag, LogLevel.INFO, WindowsSecurityHelper.sanitizeLogLine(ConnectionErrorAdvisor.stripAnsi(trimmed)))
                        }
                    }
                }
            }
        }, "pump-$tag").apply { isDaemon = true; start() }
    }

    private fun stripHostPort(raw: String): String {
        val t = raw.trim()
        return when {
            t.startsWith("[") -> t.substringAfter("[").substringBefore("]")
            t.count { it == ':' } == 1 -> t.substringBefore(':')
            else -> t
        }
    }

    private fun extractOpenRungRelayIps(readyJson: String): Set<String> {
        val out = linkedSetOf<String>()
        val obj = runCatching { json.parseToJsonElement(readyJson) as? JsonObject }.getOrNull() ?: return out
        fun addIfNonLocal(raw: String?) {
            val host = stripHostPort(raw.orEmpty())
            if (host.isNotBlank() && !host.startsWith("127.") && host != "::1" && !host.equals("localhost", ignoreCase = true)) {
                out += host
            }
        }
        addIfNonLocal(obj["address"]?.jsonPrimitive?.contentOrNull)
        (obj["pool_addresses"] as? JsonArray)?.forEach { elem ->
            addIfNonLocal(elem.jsonPrimitive.contentOrNull)
        }
        val brokerUrl = obj["broker_url"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        if (brokerUrl.isNotBlank()) {
            runCatching {
                val host = java.net.URI(brokerUrl).host?.trim().orEmpty()
                if (host.isNotBlank()) {
                    java.net.InetAddress.getAllByName(host).forEach { addr ->
                        addIfNonLocal(addr.hostAddress)
                    }
                }
            }
        }
        return out
    }

    private fun pickFreeLocalPort(preferred: Int): Int {
        runCatching {
            java.net.ServerSocket().use { ss ->
                ss.reuseAddress = false
                ss.bind(java.net.InetSocketAddress("127.0.0.1", preferred))
                return preferred
            }
        }
        return runCatching {
            java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1")).use { it.localPort }
        }.getOrDefault(preferred)
    }

    private fun normalizedBinPrefix(binaryName: String): String {
        val dir = runCatching {
            val parent = coreLocator.binaryFile(binaryName).parentFile
            (parent?.canonicalPath ?: parent?.absolutePath).orEmpty().lowercase()
        }.getOrNull().orEmpty()
        return if (dir.isBlank()) "" else dir.trimEnd('/', '\\') + File.separator
    }

    private fun killOrphanedPsiphonWindows() {
        val myBinPrefix = normalizedBinPrefix("aether.exe")
        runCatching {
            ProcessHandle.allProcesses().forEach { ph ->
                val rawCmd = ph.info().command().orElse("")
                val cmd = runCatching { File(rawCmd).canonicalPath.lowercase() }.getOrDefault(rawCmd.lowercase())
                val isPsiphon = cmd.endsWith("psiphon-tunnel-core.exe") || cmd.endsWith("/psiphon-tunnel-core") || cmd.endsWith("\\psiphon-tunnel-core")
                if (isPsiphon && (myBinPrefix.isBlank() || cmd.startsWith(myBinPrefix))) {
                    runCatching { ph.destroyForcibly() }
                }
            }
        }
        runCatching {
            val cacheDir = File(store.aetherDir, "psiphon-cache")
            File(cacheDir, "psiphon.boltdb.lock").delete()
            File(cacheDir, "psiphon.datastore.db.lock").delete()
        }
    }

    private fun ProcessBuilder.withGoMemoryLimits(limitMiB: Int = 128): ProcessBuilder = apply {
        environment().putIfAbsent("GOGC", "50")
        environment().putIfAbsent("GOMEMLIMIT", "${limitMiB}MiB")
    }

    private fun killOrphanedBundledCoresDesktop() {
        val myBinPrefix = normalizedBinPrefix("aether.exe")
        if (myBinPrefix.isBlank()) return
        val targets = setOf(
            "sing-box.exe", "sing-box",
            "dnstt-client.exe", "dnstt-client",
            "mhrv-rs.exe", "mhrv-rs",
            "mhrv-tunnel.exe", "mhrv-tunnel",
            "pnifox-core.exe", "pnifox-core",
            "proton-bridge.exe", "proton-bridge",
            "opera-proxy.exe", "opera-proxy",
            "warp-plus.exe", "warp-plus",
            "tor.exe", "tor",
            "lyrebird.exe", "lyrebird",
        )
        runCatching {
            ProcessHandle.allProcesses().forEach { ph ->
                val rawCmd = ph.info().command().orElse("")
                if (rawCmd.isBlank()) return@forEach
                val cmd = runCatching { File(rawCmd).canonicalPath.lowercase() }.getOrDefault(rawCmd.lowercase())
                if (!cmd.startsWith(myBinPrefix)) return@forEach
                val fileName = File(cmd).name.lowercase()
                if (fileName in targets) {
                    runCatching { ph.destroyForcibly() }
                }
            }
        }
    }

    private fun killOrphanedTorDesktop() {
        val myBinPrefix = normalizedBinPrefix("aether.exe")
        runCatching {
            ProcessHandle.allProcesses().forEach { ph ->
                val rawCmd = ph.info().command().orElse("")
                val cmd = runCatching { File(rawCmd).canonicalPath.lowercase() }.getOrDefault(rawCmd.lowercase())
                val isTor = cmd.endsWith("tor.exe") || cmd.endsWith("/tor") || cmd.endsWith("\\tor") ||
                    cmd.endsWith("lyrebird.exe") || cmd.endsWith("/lyrebird") || cmd.endsWith("\\lyrebird")
                if (isTor && (myBinPrefix.isBlank() || cmd.startsWith(myBinPrefix))) {
                    runCatching { ph.destroyForcibly() }
                }
            }
        }
    }

    private fun resolveGatewaySocksPort(configured: Int, mhr: MhrSettings, reserveFirefoxPanel: Boolean = false): Int {
        var port = configured.coerceIn(1024, 65535)
        var tries = 0
        while (tries++ < 64 && (port == 19090 || port == mhr.listenPort || port == mhr.socks5Port || (reserveFirefoxPanel && port == 10820))) {
            port = if (port >= 65535) 1024 else port + 1
        }
        return port
    }

    private fun resolveGatewayHttpPort(configuredHttp: Int, socksPort: Int, mhr: MhrSettings, reserveFirefoxPanel: Boolean = false): Int {
        var port = configuredHttp.coerceIn(1024, 65535)
        var tries = 0
        while (tries++ < 64 && (port == socksPort || port == 19090 || port == mhr.listenPort || port == mhr.socks5Port || (reserveFirefoxPanel && port == 10820))) {
            port = if (port >= 65535) 1024 else port + 1
        }
        return port
    }

    private fun pickInternalCoreSocksPort(gatewaySocksPort: Int, gatewayHttpPort: Int): Int {
        var candidate = 10818
        var attempts = 0
        while (attempts++ < 64) {
            if (candidate != gatewaySocksPort && candidate != gatewayHttpPort && candidate != 19090 && candidate != 40443) {
                val free = runCatching {
                    java.net.ServerSocket().use { ss ->
                        ss.reuseAddress = false
                        ss.bind(java.net.InetSocketAddress("127.0.0.1", candidate))
                    }
                    true
                }.getOrDefault(false)
                if (free) return candidate
            }
            candidate++
        }
        return pickFreeLocalPort(candidate)
    }

    private fun killOrphanedAetherDesktop() {
        val myBinPrefix = normalizedBinPrefix("aether.exe")
        runCatching {
            ProcessHandle.allProcesses().forEach { ph ->
                val rawCmd = ph.info().command().orElse("")
                val cmd = runCatching { File(rawCmd).canonicalPath.lowercase() }.getOrDefault(rawCmd.lowercase())
                val isAether = cmd.endsWith("aether.exe") || cmd.endsWith("/aether") || cmd.endsWith("\\aether")
                if (isAether && (myBinPrefix.isBlank() || cmd.startsWith(myBinPrefix))) {
                    runCatching { ph.destroyForcibly() }
                }
            }
        }
    }

    private fun killOrphanedOpenRung() {
        val myBinDir = runCatching { coreLocator.binaryFile("openrung-bridge.exe").parentFile?.absolutePath?.lowercase() }.getOrNull().orEmpty()
        val myBinPrefix = if (myBinDir.isBlank()) "" else myBinDir.trimEnd('/', '\\') + File.separator
        runCatching {
            ProcessHandle.allProcesses().forEach { ph ->
                val cmd = ph.info().command().orElse("").lowercase()
                val isOpenRungOrXray = cmd.endsWith("openrung-bridge.exe") || cmd.endsWith("/openrung-bridge") || cmd.endsWith("\\openrung-bridge") ||
                    cmd.endsWith("xray.exe") || cmd.endsWith("/xray") || cmd.endsWith("\\xray")
                if (isOpenRungOrXray && (myBinPrefix.isBlank() || cmd.startsWith(myBinPrefix))) {
                    runCatching { ph.destroyForcibly() }
                }
            }
        }
    }

    private fun readStreamBounded(input: java.io.InputStream, maxBytes: Int): String {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(8192)
        var total = 0
        while (true) {
            val n = input.read(chunk)
            if (n <= 0) break
            if (total < maxBytes) {
                val toWrite = minOf(n, maxBytes - total)
                buf.write(chunk, 0, toWrite)
                total += toWrite
            }
        }
        return buf.toString(Charsets.UTF_8.name())
    }

    private fun ensureDesktopPortFree(port: Int, timeoutMs: Long = 2_500L) {
        if (port !in 1024..65535) return
        val bindable = {
            runCatching {
                java.net.ServerSocket().use { ss ->
                    ss.reuseAddress = false
                    ss.bind(java.net.InetSocketAddress("127.0.0.1", port))
                }
                true
            }.getOrDefault(false)
        }
        if (bindable()) return
        killOrphanedAetherDesktop()
        killOrphanedPsiphonWindows()
        killOrphanedTorDesktop()
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (bindable()) return
            runCatching { Thread.sleep(80L) }
        }
    }

    private fun killProcessTree(proc: Process?) {
        if (proc == null) return
        runCatching {
            proc.descendants().forEach { h -> runCatching { h.destroyForcibly() } }
            proc.destroyForcibly()
            proc.waitFor(700L, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    private fun resolveEngine(
        section: ActiveSectionEngine,
        profile: ProxyProfile?,
        dns: DnsTunnelSettings,
        gaming: GamingSettings = GamingSettings(),
    ): CoreEngine =
        when (section) {
            ActiveSectionEngine.AETHER -> CoreEngine.AETHER
            ActiveSectionEngine.GAMING -> when (gaming.mode) {
                GamingMode.DNS_ANTI_SANCTION -> CoreEngine.XRAY
                GamingMode.LOCAL_DPI_DESYNC -> CoreEngine.LOCAL_DESYNC
                GamingMode.AETHER_UDP_QUIC -> CoreEngine.AETHER
                GamingMode.CUSTOM_SERVER -> resolveEngine(ActiveSectionEngine.SERVER, profile, dns, gaming)
            }
            ActiveSectionEngine.MHR -> CoreEngine.MHR
            ActiveSectionEngine.FIREFOX_VPN -> CoreEngine.FIREFOX_VPN
            ActiveSectionEngine.PNIFOX_CORE -> CoreEngine.PNIFOX_CORE
            ActiveSectionEngine.OPENRUNG -> CoreEngine.OPENRUNG
            ActiveSectionEngine.PROTON -> CoreEngine.PROTON
            ActiveSectionEngine.TUNNELBEAR -> CoreEngine.OPENVPN
            ActiveSectionEngine.DNS -> when (dns.engineType) {
                DnsEngineType.AUTO_TUNNEL -> CoreEngine.AETHER
                DnsEngineType.DNS_CHANGER -> CoreEngine.XRAY
                DnsEngineType.CUSTOM_DNSTT -> CoreEngine.DNSTT
            }
            ActiveSectionEngine.SERVER -> when {
                profile?.rawUri?.trimStart()?.startsWith("{") == true -> CoreEngine.XRAY
                profile?.protocol == ProxyProtocol.HYSTERIA2 ||
                    profile?.protocol == ProxyProtocol.WIREGUARD ||
                    profile?.protocol == ProxyProtocol.TUIC ||
                    profile?.protocol == ProxyProtocol.ANYTLS -> CoreEngine.SING_BOX
                else -> CoreEngine.XRAY
            }
        }

    private suspend fun startGamingDns(
        gaming: GamingSettings,
        app: AppSettings,
        coreSocksPort: Int,
        onLastLine: (String) -> Unit,
    ): ConnectionError? {
        val xrayExe = coreLocator.binaryFile("xray.exe")
        val fetchHint = if (WindowsPrivilegeHelper.isWindows()) "Run scripts/fetch-windows-cores.ps1" else "Run scripts/fetch-linux-cores.sh"
        if (!xrayExe.exists()) return ConnectionError.MissingBinary(xrayExe.name, xrayExe.absolutePath, fetchHint)
        val hasGeo = coreLocator.ensureGeoAssets(store.geoDir)
        val innerApp = app.copy(
            allowLan = false,
            bypassIranEnabled = gaming.bypassIranGameTraffic,
        )
        val cleanDns = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp)
        val dnsStub = DnsTunnelSettings().copy(
            engineType = DnsEngineType.DNS_CHANGER,
            mode = DnsTunnelMode.UDP,
            resolverAddress = cleanDns,
            secondaryResolverAddress = DnsE2EScanner.pairedSecondaryFor(cleanDns),
        )
        val cfg = File(store.runtimeDir, "xray-gaming-dns.json")
        cfg.writeText(
            ConfigBuilders.buildDnsChangerXrayConfig(dnsStub, innerApp, coreSocksPort, null, hasGeo, exposeLocalHttpProxy = false),
            Charsets.UTF_8,
        )
        val pb = ProcessBuilder(xrayExe.absolutePath, "run", "-c", cfg.absolutePath).withGoMemoryLimits(128)
            .directory(xrayExe.parentFile)
            .redirectErrorStream(true)
        pb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
        val proc = pb.start()
        coreProcess = proc
        pumpProcessOutput("Gaming-DNS", proc, onLastLine)
        return awaitSocksReady("Gaming-DNS", proc, coreSocksPort, timeoutMs = 10_000L)
    }

    private fun startLocalDesync(
        gaming: GamingSettings,
        coreSocksPort: Int,
    ): ConnectionError? {
        val srv = LocalDpiDesyncServer(
            listenPort = coreSocksPort,
            bindHost = "127.0.0.1",
            fragmentChunkSize = gaming.desyncChunkLen,
            fragmentDelayMs = 2L,
            preferCleanDns = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp, fallback = "1.1.1.1"),
            onLog = { msg -> logs.append("DPI-Desync", LogLevel.INFO, msg) },
        )
        srv.start()
        localDesyncServer = srv
        return if (probeSocks5Greeting("127.0.0.1", coreSocksPort)) {
            null
        } else {
            ConnectionError.HandshakeTimeout("Local DPI Desync failed to bind :$coreSocksPort")
        }
    }

    suspend fun scanDnsE2E(
        extraCsv: String = "",
        onProgress: ((Int, Int) -> Unit)? = null,
    ): List<DnsE2EResult> {
        val dns = store.stateFlow.value.dnsSettings
        val goal = if (dns.engineType == DnsEngineType.DNS_CHANGER) {
            ir.pnifox.core.vpn.DnsScanGoal.ANTI_SANCTION_UNBLOCK
        } else {
            ir.pnifox.core.vpn.DnsScanGoal.BLACKOUT_NS_LEAK
        }
        return scanDnsE2EPro(
            rangePreset = ir.pnifox.core.vpn.DnsRangePresetId.RECOMMENDED_ALL,
            scanGoal = goal,
            protocol = ir.pnifox.core.vpn.DnsScanProtocol.UDP_53,
            extraCsv = extraCsv,
            customProbeDomain = "",
            onProgress = onProgress,
        )
    }

    suspend fun scanDnsE2EPro(
        rangePreset: ir.pnifox.core.vpn.DnsRangePresetId = ir.pnifox.core.vpn.DnsRangePresetId.RECOMMENDED_ALL,
        scanGoal: ir.pnifox.core.vpn.DnsScanGoal = ir.pnifox.core.vpn.DnsScanGoal.BLACKOUT_NS_LEAK,
        protocol: ir.pnifox.core.vpn.DnsScanProtocol = ir.pnifox.core.vpn.DnsScanProtocol.UDP_53,
        extraCsv: String = "",
        customProbeDomain: String = "",
        onProgress: ((Int, Int) -> Unit)? = null,
    ): List<DnsE2EResult> = withContext(Dispatchers.IO) {
        val dns = store.stateFlow.value.dnsSettings
        val results = ir.pnifox.core.vpn.DnsE2EScanner.scanPro(
            rangePreset = rangePreset,
            scanGoal = scanGoal,
            protocol = protocol,
            extraInput = extraCsv,
            customProbeDomain = customProbeDomain,
            tunnelNameserver = dns.nameserver,
            onProgress = onProgress,
        )
        val cleanCount = results.count { it.isReachable && !it.isPoisoned }
        val poisonedCount = results.count { it.isPoisoned }
        logs.append("DNS-E2E", LogLevel.INFO, "Pro DNS scan (${rangePreset.name}/${protocol.name}): $cleanCount clean, $poisonedCount poisoned.")
        results
    }
}
