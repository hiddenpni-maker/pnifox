package ir.pnifox.core.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.CoreEngine
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.PnifoxRegionsCatalog
import ir.pnifox.core.model.TrafficFormatters
import ir.pnifox.core.model.TunnelState
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Real Android VpnService host for `pnifox`.
 * Starts the selected native daemon (`AETHER`, `Xray`/`Sing-box`, or `DNS`/`DNSTT`), awaits local
 * SOCKS5 `127.0.0.1:10820` readiness, binds TUN fd via `libhev-socks5-tunnel.so`, measures live
 * speed & real end-to-end ping, and keeps the persistent notification updated.
 */
@AndroidEntryPoint
class PniVpnService : VpnService() {

    @Inject lateinit var binaryRegistry: NativeBinaryRegistry
    @Inject lateinit var processManager: NativeProcessManager
    @Inject lateinit var realDelayProber: RealDelayProber
    @Inject lateinit var preferencesRepo: PreferencesRepository
    @Inject lateinit var dataRepo: PnifoxDataRepository
    @Inject lateinit var vpnStateHolder: VpnStateHolder
    @Inject lateinit var logs: LogRingBuffer

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var lastNotifUpdateMs: Long = 0L
    @Volatile private var statsBatcher: TrafficTelemetryBatcher? = null
    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        val msg = throwable.message ?: throwable::class.java.simpleName
        if (::logs.isInitialized) {
            logs.append("VpnService", LogLevel.ERROR, "Unhandled VPN coroutine error: $msg")
        }
        if (::vpnStateHolder.isInitialized) {
            val section = vpnStateHolder.tunnelState.value.let {
                when (it) {
                    is TunnelState.Connecting -> it.section
                    is TunnelState.Connected -> it.section
                    is TunnelState.Error -> it.section
                    TunnelState.Disconnected -> ActiveSectionEngine.AETHER
                }
            }
            vpnStateHolder.updateState(TunnelState.Error(section, ConnectionError.ProcessExited(-1, msg)))
        }
        teardownAndStop(keepErrorState = true)
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + serviceExceptionHandler)
    @Volatile private var tunInterface: ParcelFileDescriptor? = null
    @Volatile private var lastUnderlyingNetwork: Network? = null
    private var tProxyService: TProxyService? = null
    private var tcpOnlySanitizer: TcpOnlySocks5Sanitizer? = null
    private var connectJob: Job? = null
    private var statsJob: Job? = null
    private var reconnectJob: Job? = null
    private var postConnectProbeJob: Job? = null
    @Volatile private var isScreenInteractive = true
    @Volatile private var userRequestedStop = false
    @Volatile private var autoReconnectEnabled = true
    @Volatile private var activeSectionState = ActiveSectionEngine.AETHER
    @Volatile private var hadPhysicalNetworkLoss = false
    @Volatile private var hasPhysicalInternet = true
    private val physicalNetworks = ConcurrentHashMap.newKeySet<Network>()

    @Volatile private var notifEngineLabel = "pnifox"
    @Volatile private var notifEndpoint = ""
    @Volatile private var notifRegionBadge = ""
    @Volatile private var notifConnectedAtMs = 0L
    @Volatile private var notifIsFa = false
    @Volatile private var notifLatestPingMs: Int? = null
    @Volatile private var lastNotifCompact = ""
    @Volatile private var lastNotifBig = ""
    @Volatile private var reconnectAttemptCount = 0
    @Volatile private var deadDataPlaneRetryCount = 0

    private val underlyingNetworkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            physicalNetworks.add(network)
            val prevOnline = hasPhysicalInternet
            hasPhysicalInternet = true
            if (!userRequestedStop) {
                syncUnderlyingNetworks()
            }
            if (!::vpnStateHolder.isInitialized || userRequestedStop || !autoReconnectEnabled) return
            val state = vpnStateHolder.tunnelState.value
            val isActiveOrWaiting = state is TunnelState.Connected || state is TunnelState.Error
            if ((hadPhysicalNetworkLoss || !prevOnline) && isActiveOrWaiting) {
                hadPhysicalNetworkLoss = false
                reconnectAttemptCount = 0
                deadDataPlaneRetryCount = 0
                if (::logs.isInitialized) {
                    logs.append("VpnService", LogLevel.INFO, "Underlying internet restored/switched — scheduling automatic tunnel refresh...")
                }
                scheduleAutoReconnect("Underlying network changed/restored", delayMs = 1400L)
            }
        }

        override fun onLost(network: Network) {
            physicalNetworks.remove(network)
            if (!userRequestedStop) {
                syncUnderlyingNetworks(force = true)
            }
            if (physicalNetworks.isEmpty()) {
                hasPhysicalInternet = false
                if (!userRequestedStop && autoReconnectEnabled && ::vpnStateHolder.isInitialized) {
                    hadPhysicalNetworkLoss = true
                    if (::logs.isInitialized) {
                        logs.append("VpnService", LogLevel.WARN, "Internet lost — waiting for network recovery to reconnect automatically.")
                    }
                    updateForegroundNotification(
                        title = getString(R.string.pnifox_notif_title),
                        contentText = if (notifIsFa) "اینترنت قطع شد — در انتظار اتصال مجدد..." else "Internet lost — waiting to auto-reconnect...",
                        asStartForeground = false,
                    )
                }
            }
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> isScreenInteractive = false
                Intent.ACTION_SCREEN_ON -> isScreenInteractive = true
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isScreenInteractive = runCatching { getSystemService(android.os.PowerManager::class.java)?.isInteractive }.getOrNull() ?: true
        createNotificationChannel()
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenStateReceiver, filter, RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenStateReceiver, filter)
        }
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()
            cm?.registerNetworkCallback(req, underlyingNetworkCallback)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            userRequestedStop = true
            reconnectJob?.cancel()
            reconnectJob = null
            if (::logs.isInitialized) {
                logs.append("VpnService", LogLevel.INFO, "Disconnect requested from notification.")
            }
            teardownAndStop()
            return START_NOT_STICKY
        }

        val requestedSection = intent?.getStringExtra(EXTRA_SECTION)
            ?.let { runCatching { ActiveSectionEngine.valueOf(it) }.getOrNull() }
        isRunning = true
        userRequestedStop = false
        reconnectAttemptCount = 0
        reconnectJob?.cancel()
        reconnectJob = null

        updateForegroundNotification(
            title = getString(R.string.pnifox_notif_title),
            contentText = "Starting native tunnel engine...",
            asStartForeground = true,
        )
        launchTunnelAttempt(requestedSection = requestedSection, isAutoRetry = false)
        return START_STICKY
    }

    private fun launchTunnelAttempt(
        requestedSection: ActiveSectionEngine?,
        isAutoRetry: Boolean,
    ) {
        postConnectProbeJob?.cancel()
        postConnectProbeJob = null
        val previousJob = connectJob
        previousJob?.cancel()
        connectJob = serviceScope.launch {
            previousJob?.join()
            if (!isAutoRetry) vpnStateHolder.resetSessionCounters()
            val appSettings = preferencesRepo.appSettingsFlow.first()
            autoReconnectEnabled = appSettings.autoReconnectOnNetworkChange
            val aetherSettings = preferencesRepo.aetherSettingsFlow.first()
            val dnsSettings = preferencesRepo.dnsSettingsFlow.first()
            val mhrSettings = preferencesRepo.mhrSettingsFlow.first()
            val gamingSettings = preferencesRepo.gamingSettingsFlow.first()
            val section = requestedSection ?: appSettings.activeSection
            activeSectionState = section
            val profile = appSettings.activeProfileId?.let { dataRepo.getProfile(it) }
            notifIsFa = appSettings.language == AppLanguage.PERSIAN

            val missing = binaryRegistry.verifyRequiredBinaries(section, appSettings, aetherSettings, profile, dnsSettings, gamingSettings, mhrSettings)
            if (missing != null) {
                logs.append("VpnService", LogLevel.ERROR, "Missing binary: ${missing.expectedAbiPath}")
                vpnStateHolder.updateState(TunnelState.Error(section, missing))
                teardownAndStop(keepErrorState = true)
                return@launch
            }

            if ((section == ActiveSectionEngine.SERVER || (section == ActiveSectionEngine.GAMING && gamingSettings.mode == GamingMode.CUSTOM_SERVER)) &&
                profile == null
            ) {
                vpnStateHolder.updateState(
                    TunnelState.Error(
                        section,
                        ConnectionError.ProcessExited(-1, "No server selected. Import and pick a server profile first."),
                    ),
                )
                teardownAndStop(keepErrorState = true)
                return@launch
            }

            if (!isAutoRetry) {
                reconnectAttemptCount = 0
                deadDataPlaneRetryCount = 0
            }
            // Always tear down any active previous TUN/proxy before starting a fresh or retried session
            if (isAutoRetry || tunInterface != null || tProxyService != null || tcpOnlySanitizer != null) {
                statsJob?.cancel()
                runCatching { tProxyService?.stop() }
                tProxyService = null
                runCatching { tcpOnlySanitizer?.stop() }
                tcpOnlySanitizer = null
                runCatching { processManager.stopAll() }
                runCatching { tunInterface?.close() }
                tunInterface = null
                lastUnderlyingNetwork = null
                delay(if (isAutoRetry) 300L else 150L)
            }

            // 1. Start underlying SOCKS5 core daemon first (127.0.0.1:10820) and wait until ready
            val discoveredEndpointIpRef = java.util.concurrent.atomic.AtomicReference<String?>(null)
            val discoveredEndpointPortRef = java.util.concurrent.atomic.AtomicReference<Int?>(null)
            val discoveredExitIpRef = java.util.concurrent.atomic.AtomicReference("")
            val discoveredExitLocRef = java.util.concurrent.atomic.AtomicReference("")
            val resolvedSocksPort = if (section == ActiveSectionEngine.FIREFOX_VPN) 10810 else aetherSettings.localSocksPort
            val onStageUpdate: (String, String) -> Unit = { stageEn, stageFa ->
                if (vpnStateHolder.tunnelState.value is TunnelState.Connecting) {
                    vpnStateHolder.updateState(
                        TunnelState.Connecting(
                            section = section,
                            stageLabelEn = stageEn,
                            stageLabelFa = stageFa,
                            targetLabel = "127.0.0.1:$resolvedSocksPort",
                        ),
                    )
                }
                updateForegroundNotification(
                    title = getString(R.string.pnifox_notif_title),
                    contentText = if (notifIsFa) stageFa else stageEn,
                    asStartForeground = false,
                )
            }
            val onEndpointDiscovered: (String, Int) -> Unit = { ip, port ->
                val isMasqueProto = aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.MASQUE ||
                    aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.MASQUE_IN_MASQUE ||
                    aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.WIREGUARD_OVER_MASQUE
                val safePort = if (isMasqueProto && aetherSettings.masqueTransport == ir.pnifox.core.model.MasqueTransport.HTTP2 && port !in setOf(443, 8443)) {
                    443
                } else {
                    port
                }
                discoveredEndpointIpRef.set(ip)
                discoveredEndpointPortRef.set(safePort)
                logs.append("AETHER", LogLevel.INFO, "Candidate endpoint $ip:$safePort selected (caching deferred until real traffic passes)")
            }

            processManager.activeSocketProtector = { sock -> protect(sock) }
            processManager.activeDatagramProtector = { sock -> protect(sock) }
            val effectiveAether = if (isAutoRetry && section == ActiveSectionEngine.AETHER && aetherSettings.endpointIp.isNotBlank()) {
                aetherSettings.copy(scanForEndpoint = true, endpointIp = "")
            } else {
                aetherSettings
            }
            val coreErr = when (section) {
                ActiveSectionEngine.AETHER -> processManager.startAetherDaemon(
                    appSettings = appSettings,
                    aether = effectiveAether,
                    onStageUpdate = onStageUpdate,
                    onEndpointDiscovered = onEndpointDiscovered,
                    onCachedEndpointFailed = {
                        serviceScope.launch {
                            preferencesRepo.updateAetherSettings { cur ->
                                val isAutoCached = cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                                cur.copy(
                                    lastScannedEndpointIp = "",
                                    endpointIp = if (isAutoCached) "" else cur.endpointIp,
                                    scanForEndpoint = if (isAutoCached) true else cur.scanForEndpoint,
                                )
                            }
                        }
                    },
                    onExitInfoDiscovered = { exIp, exLoc ->
                        discoveredExitIpRef.set(exIp)
                        discoveredExitLocRef.set(exLoc)
                        vpnStateHolder.updateConnectedExitInfo(exIp, exLoc)
                    },
                    onCdnPlanSucceeded = { cdnSet, ips, sni ->
                        serviceScope.launch {
                            preferencesRepo.updateAetherSettings { cur ->
                                cur.copy(
                                    lastWorkingCdnSet = cdnSet,
                                    lastWorkingCdnIps = ips,
                                    lastWorkingCdnSni = sni,
                                )
                            }
                            logs.append("CDN-Cache", LogLevel.INFO, "Saved verified working CDN batch ($cdnSet, sni=$sni)")
                        }
                    },
                    forceFreshScan = isAutoRetry,
                )
                ActiveSectionEngine.GAMING -> processManager.startGamingDaemon(
                    gaming = gamingSettings,
                    appSettings = appSettings,
                    aetherSettings = effectiveAether,
                    activeProfile = profile,
                    onStageUpdate = onStageUpdate,
                    onEndpointDiscovered = onEndpointDiscovered,
                )
                ActiveSectionEngine.DNS -> processManager.startDnsSectionDaemon(
                    dnsSettings = dnsSettings,
                    appSettings = appSettings,
                    aetherSettings = effectiveAether,
                    onStageUpdate = onStageUpdate,
                    onEndpointDiscovered = onEndpointDiscovered,
                )
                ActiveSectionEngine.SERVER -> processManager.startCustomServerDaemon(profile!!, appSettings, aetherSettings.localSocksPort)
                ActiveSectionEngine.MHR -> processManager.startMhrDaemon(appSettings, aetherSettings, mhrSettings)
                ActiveSectionEngine.FIREFOX_VPN -> processManager.startFirefoxVpnDaemon(
                    appSettings = appSettings,
                    aetherSettings = effectiveAether,
                    localSocksPort = 10810,
                    onStageUpdate = onStageUpdate,
                )
                ActiveSectionEngine.PROTON -> processManager.startProtonDaemon(
                    appSettings = appSettings,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStageUpdate,
                )
                ActiveSectionEngine.TUNNELBEAR -> processManager.startTunnelBearDaemon(
                    appSettings = appSettings,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStageUpdate,
                )
                ActiveSectionEngine.OPENRUNG -> processManager.startOpenRungDaemon(
                    appSettings = appSettings,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStageUpdate,
                )
                ActiveSectionEngine.PNIFOX_CORE -> processManager.startPnifoxCoreDaemon(
                    appSettings = appSettings,
                    aetherSettings = effectiveAether,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStageUpdate,
                )
            }
            if (coreErr != null) {
                val isNonRetryableConfigOrAuthError = coreErr is ConnectionError.ProcessExited && (
                    coreErr.lastLogLine.contains("auth_failed", ignoreCase = true) ||
                        coreErr.lastLogLine.contains("authentication failed", ignoreCase = true) ||
                        coreErr.reasonEn.contains("AUTH_FAILED", ignoreCase = true) ||
                        coreErr.lastLogLine.contains("No OpenVPN / TunnelBear config imported", ignoreCase = true) ||
                        coreErr.lastLogLine.contains("Missing TunnelBear email/password", ignoreCase = true) ||
                        coreErr.lastLogLine.contains("Add at least one Google Apps Script Deployment ID", ignoreCase = true) ||
                        coreErr.lastLogLine.contains("Enter your MHR-Tunnel APP_KEY", ignoreCase = true) ||
                        coreErr.lastLogLine.contains("No server selected", ignoreCase = true) ||
                        coreErr.lastLogLine.contains("Connection cancelled by user", ignoreCase = true)
                    )
                val canAutoRetry = !userRequestedStop &&
                    autoReconnectEnabled &&
                    !isNonRetryableConfigOrAuthError &&
                    coreErr !is ConnectionError.MissingBinary &&
                    coreErr !is ConnectionError.PermissionDenied &&
                    reconnectAttemptCount < MAX_AUTO_RECONNECT_ATTEMPTS
                if (canAutoRetry && hasPhysicalInternet) {
                    val nextAttempt = reconnectAttemptCount + 1
                    logs.append("VpnService", LogLevel.WARN, "Attempt failed (${coreErr.titleEn}) — auto-retrying ($nextAttempt/$MAX_AUTO_RECONNECT_ATTEMPTS) with fresh scan...")
                    vpnStateHolder.updateState(
                        TunnelState.Connecting(
                            section = section,
                            stageLabelEn = "Route timed out — retrying with fresh IP ($nextAttempt/$MAX_AUTO_RECONNECT_ATTEMPTS)...",
                            stageLabelFa = "مسیر اول جواب نداد — تلاش خودکار با آی‌پی تازه ($nextAttempt/$MAX_AUTO_RECONNECT_ATTEMPTS)...",
                            targetLabel = "127.0.0.1:$resolvedSocksPort",
                        ),
                    )
                    scheduleAutoReconnect("Core failed: ${coreErr.titleEn}", delayMs = 3_500L)
                } else {
                    vpnStateHolder.updateState(TunnelState.Error(section, coreErr))
                    if (canAutoRetry && !hasPhysicalInternet) {
                        logs.append("VpnService", LogLevel.WARN, "No active internet during connect — waiting for network recovery to retry automatically.")
                    } else {
                        teardownAndStop(keepErrorState = true)
                    }
                }
                return@launch
            }

            // 2. Establish Android TUN and route through libhev-socks5-tunnel.so -> 127.0.0.1:10820
            val isDnsChangerOnly = (section == ActiveSectionEngine.DNS && dnsSettings.engineType == DnsEngineType.DNS_CHANGER) ||
                (section == ActiveSectionEngine.GAMING && gamingSettings.mode == GamingMode.DNS_ANTI_SANCTION)
            val isTcpOnlyCore = (section == ActiveSectionEngine.AETHER && (
                aetherSettings.psiphonEnabled ||
                    aetherSettings.torEnabled ||
                    appSettings.exitNode == ir.pnifox.core.model.ExitNode.PSIPHON ||
                    appSettings.exitNode == ir.pnifox.core.model.ExitNode.TOR ||
                    appSettings.activePreset == ir.pnifox.core.model.OneTapPreset.WARP_TO_PSIPHON ||
                    appSettings.activePreset == ir.pnifox.core.model.OneTapPreset.PSIPHON_AKAMAI_CDN ||
                    appSettings.activePreset == ir.pnifox.core.model.OneTapPreset.WARP_TO_TOR
                )) || section == ActiveSectionEngine.MHR ||
                section == ActiveSectionEngine.OPENRUNG ||
                section == ActiveSectionEngine.FIREFOX_VPN ||
                (section == ActiveSectionEngine.PROTON && appSettings.effectiveProtonChain() == "openrung") ||
                (section == ActiveSectionEngine.TUNNELBEAR && appSettings.tunnelBearTransportMode.equals("openrung", ignoreCase = true)) ||
                (section == ActiveSectionEngine.DNS &&
                    dnsSettings.engineType == DnsEngineType.CUSTOM_DNSTT &&
                    dnsSettings.innerProtocol != DnsInnerProtocol.VLESS)
            val localRoutingPolicy = if (!isDnsChangerOnly && section != ActiveSectionEngine.GAMING) {
                LocalSocksRoutingPolicy.fromAppSettings(appSettings)
            } else {
                null
            }
            val localRoutingActive = localRoutingPolicy?.isActive == true
            val useMapDns = !isDnsChangerOnly && (
                appSettings.fakeDnsEnabled ||
                    isTcpOnlyCore ||
                    localRoutingActive ||
                    section == ActiveSectionEngine.DNS ||
                    section == ActiveSectionEngine.MHR ||
                    section == ActiveSectionEngine.PROTON ||
                    section == ActiveSectionEngine.TUNNELBEAR ||
                    section == ActiveSectionEngine.FIREFOX_VPN ||
                    section == ActiveSectionEngine.PNIFOX_CORE
                )
            val cleanGamingDnsIp = IranPresetsCatalog.sanitizeGamingDnsIp(gamingSettings.selectedDnsIp)
            val tunDns = when {
                isDnsChangerOnly -> "10.233.233.2"
                useMapDns -> "10.233.233.2"
                section == ActiveSectionEngine.GAMING -> cleanGamingDnsIp
                else -> appSettings.effectiveDnsIpFor(section)
            }
            val isDoubleEncapAether = section == ActiveSectionEngine.AETHER && (
                aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.WARP_IN_WARP ||
                    aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.MASQUE_IN_MASQUE ||
                    aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.WIREGUARD_OVER_MASQUE
                )
            val effectiveMtu = when {
                section == ActiveSectionEngine.GAMING && gamingSettings.mode == GamingMode.AETHER_UDP_QUIC -> gamingSettings.udpMtu.coerceAtLeast(1280)
                section == ActiveSectionEngine.FIREFOX_VPN && appSettings.effectiveFirefoxBridgeMode() != "direct" -> 1280
                isDoubleEncapAether -> 1280
                else -> appSettings.mtu.coerceAtLeast(1280)
            }
            val effectiveIpv6 = appSettings.ipv6Enabled && section != ActiveSectionEngine.OPENRUNG
            val pfd = buildTunInterface(
                mtu = effectiveMtu,
                dnsServer = tunDns,
                ipv6Enabled = effectiveIpv6,
                perAppEnabled = appSettings.perAppProxyEnabled,
                perAppWhitelist = appSettings.perAppWhitelistMode,
                packages = appSettings.perAppPackages,
                dnsOnlyMode = isDnsChangerOnly,
                allowLan = appSettings.allowLan,
            )
            if (pfd == null) {
                vpnStateHolder.updateState(TunnelState.Error(section, ConnectionError.PermissionDenied()))
                teardownAndStop(keepErrorState = true)
                return@launch
            }
            if (!isRunning || userRequestedStop) {
                runCatching { pfd.close() }
                return@launch
            }
            tunInterface = pfd

            val enableUdp = !isTcpOnlyCore && !(
                section == ActiveSectionEngine.DNS &&
                    dnsSettings.engineType == DnsEngineType.CUSTOM_DNSTT &&
                    dnsSettings.innerProtocol != DnsInnerProtocol.VLESS
                )
            val effectiveSocksPort = resolvedSocksPort
            runCatching { tcpOnlySanitizer?.stop() }
            tcpOnlySanitizer = null
            val tunTargetSocksPort = if (!enableUdp || localRoutingActive) {
                TcpOnlySocks5Sanitizer(
                    upstreamPort = effectiveSocksPort,
                    authUser = LocalSocksSessionAuth.activeUser,
                    authPass = LocalSocksSessionAuth.activePass,
                    blockNonTcp = !enableUdp,
                    routingPolicy = localRoutingPolicy?.takeIf { it.isActive },
                ).also { tcpOnlySanitizer = it }.start()
            } else {
                effectiveSocksPort
            }
            val proxy = TProxyService(this@PniVpnService)
            tProxyService = proxy
            val started = proxy.start(
                vpnInterface = pfd,
                mtu = effectiveMtu,
                socksPort = tunTargetSocksPort,
                // Keep TProxy IPv6 aligned with user preference and TUN (IPv6 still captured in TUN to prevent leaks).
                ipv6Enabled = effectiveIpv6,
                useMapDns = useMapDns,
                mapDnsAddress = "10.233.233.2",
                enableUdp = enableUdp,
            )
            started.onFailure { err ->
                logs.append("TProxy", LogLevel.ERROR, err.message ?: "TProxyStartService failed")
                vpnStateHolder.updateState(
                    TunnelState.Error(
                        section,
                        ConnectionError.ProcessExited(-1, err.message ?: "TUN startup failed"),
                    ),
                )
                teardownAndStop(keepErrorState = true)
                return@launch
            }
            if (!isRunning || userRequestedStop) {
                runCatching { proxy.stop() }
                runCatching { pfd.close() }
                return@launch
            }
            logs.append(
                "TProxy",
                LogLevel.INFO,
                "hev-socks5-tunnel started (fd=${pfd.fd}, tunSocks=:$tunTargetSocksPort -> core=:$effectiveSocksPort, dns=$tunDns, mapdns=$useMapDns, udp=$enableUdp, 0x05-guard=${!enableUdp}, localRouter=$localRoutingActive)",
            )

            val engine = binaryRegistry.resolveEngineForSection(section, appSettings, aetherSettings, profile, dnsSettings, gamingSettings)
            val resolvedAetherIp = discoveredEndpointIpRef.get() ?: aetherSettings.endpointIp
            val resolvedAetherPort = discoveredEndpointPortRef.get() ?: aetherSettings.endpointPort
            val endpointLabel = when (section) {
                ActiveSectionEngine.AETHER -> if (discoveredEndpointIpRef.get() != null || !aetherSettings.scanForEndpoint) {
                    "$resolvedAetherIp:$resolvedAetherPort"
                } else {
                    "Auto-Scanned WARP"
                }
                ActiveSectionEngine.GAMING -> when (gamingSettings.mode) {
                    GamingMode.DNS_ANTI_SANCTION -> "Game DNS • $cleanGamingDnsIp"
                    GamingMode.LOCAL_DPI_DESYNC -> "Local DPI Desync (0-Server)"
                    GamingMode.AETHER_UDP_QUIC -> "Game WARP • ${discoveredEndpointIpRef.get() ?: resolvedAetherIp}"
                    GamingMode.CUSTOM_SERVER -> "Game Server • ${profile?.name ?: "-"}"
                }
                ActiveSectionEngine.SERVER -> "${profile!!.address}:${profile.port}"
                ActiveSectionEngine.DNS -> when (dnsSettings.engineType) {
                    DnsEngineType.AUTO_TUNNEL -> "Auto DNS • ${dnsSettings.resolverAddress}"
                    DnsEngineType.DNS_CHANGER -> "DNS Changer • ${dnsSettings.resolverAddress}"
                    DnsEngineType.CUSTOM_DNSTT -> "${dnsSettings.nameserver} (${dnsSettings.innerProtocol.label})"
                }
                ActiveSectionEngine.MHR -> "${mhrSettings.mode.labelEn} • ${mhrSettings.googleIp}"
                ActiveSectionEngine.FIREFOX_VPN -> when (appSettings.effectiveFirefoxBridgeMode()) {
                    "warp" -> "Mozilla Fastly (via WARP)"
                    "openrung" -> "Mozilla Fastly (via OpenRung)"
                    else -> "Mozilla Fastly (HTTP/2-3)"
                }
                ActiveSectionEngine.PNIFOX_CORE -> when {
                    appSettings.pnifoxCoreCleanExitEngine.equals("NONE", ignoreCase = true) -> "PNIFOX Core v1.0.1 (Direct MASQUE)"
                    appSettings.pnifoxCoreTurboDualExit -> "PNIFOX Core v1.0.1 (Turbo 3-Lane)"
                    else -> "PNIFOX Core v1.0.1 (Auto-Pilot)"
                }
                ActiveSectionEngine.OPENRUNG -> processManager.lastOpenRungSnapshot?.displayEndpointLabel() ?: "OpenRung (VLESS Reality)"
                ActiveSectionEngine.PROTON -> processManager.lastProtonSnapshot?.displayEndpointLabel()
                    ?: ir.pnifox.core.model.ProtonConnectSnapshot(transport = appSettings.protonTransportMode).displayEndpointLabel()
                ActiveSectionEngine.TUNNELBEAR -> processManager.lastTunnelBearSnapshot?.displayEndpointLabel() ?: "TunnelBear (OpenVPN)"
            }

            notifEngineLabel = if (notifIsFa) engine.displayFa else engine.displayEn
            notifEndpoint = endpointLabel
            notifConnectedAtMs = System.currentTimeMillis()
            notifLatestPingMs = profile?.lastPingMs
            val region = PnifoxRegionsCatalog.findByCode(aetherSettings.psiphonExitCountry)
            notifRegionBadge = if (section == ActiveSectionEngine.AETHER && !region.code.equals("AUTO", ignoreCase = true)) {
                " • ${region.code} ${region.flag}"
            } else {
                ""
            }

            refreshSpeedNotification(rxBps = 0L, txBps = 0L, force = true)
            val activeDnsLabel = when {
                isDnsChangerOnly && section == ActiveSectionEngine.GAMING -> cleanGamingDnsIp
                isDnsChangerOnly -> dnsSettings.resolverAddress
                useMapDns -> "MapDNS (10.233.233.2) → ${appSettings.effectiveDnsFor(section)}"
                else -> tunDns
            }
            val netChanges = buildString {
                append(if (isDnsChangerOnly) "DNS-Only TUN" else "VPN TUN (10.233.233.1)")
                append(" • DNS: $activeDnsLabel")
                if (appSettings.bypassIranEnabled) append(" • Bypass IR")
                if (appSettings.blockAdsEnabled) append(" • AdBlock")
            }
            reconnectAttemptCount = 0
            vpnStateHolder.updateState(
                TunnelState.Connected(
                    section = section,
                    engine = engine,
                    localSocksPort = effectiveSocksPort,
                    activeEndpoint = endpointLabel,
                    resolvedIp = when (section) {
                        ActiveSectionEngine.SERVER -> profile!!.address
                        ActiveSectionEngine.MHR -> mhrSettings.googleIp
                        ActiveSectionEngine.PROTON -> processManager.lastProtonSnapshot?.entryIp.orEmpty()
                        ActiveSectionEngine.FIREFOX_VPN -> discoveredExitIpRef.get()
                        ActiveSectionEngine.OPENRUNG -> discoveredExitIpRef.get().ifBlank { processManager.lastOpenRungSnapshot?.relayId.orEmpty() }
                        else -> resolvedAetherIp
                    },
                    pingMs = profile?.lastPingMs,
                    connectedAtEpochMs = notifConnectedAtMs,
                    exitIp = discoveredExitIpRef.get(),
                    exitLocation = discoveredExitLocRef.get().ifBlank {
                        ir.pnifox.core.model.CountryFlagHelper.extractCountryCode(endpointLabel).orEmpty()
                    },
                    activeDnsSummary = activeDnsLabel,
                    networkChangeSummary = netChanges,
                ),
            )
            startStatsLoop(proxy, pauseOnScreenOff = appSettings.pauseTelemetryOnScreenOff, isDnsOnly = isDnsChangerOnly)

            // Probe real end-to-end delay shortly after tunnel becomes active
            postConnectProbeJob?.cancel()
            postConnectProbeJob = serviceScope.launch {
                delay(1100L)
                if (section == ActiveSectionEngine.PROTON) {
                    // 1. Plain HTTP GET 1.1.1.1:80 (bypasses DNS & TLS)
                    val t0 = System.nanoTime()
                    val httpRes = runCatching {
                        RealDelaySocketProber.openSocks5TcpTunnel(
                            socksHost = "127.0.0.1",
                            socksPort = effectiveSocksPort,
                            targetHost = "1.1.1.1",
                            targetPort = 80,
                            timeoutMs = 3000,
                        ).use { sock ->
                            sock.soTimeout = 3000
                            sock.getOutputStream().write("GET / HTTP/1.1\r\nHost: 1.1.1.1\r\nConnection: close\r\n\r\n".toByteArray())
                            sock.getOutputStream().flush()
                            val buf = ByteArray(128)
                            val n = sock.getInputStream().read(buf)
                            val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                            if (n > 0) {
                                val firstLine = String(buf, 0, n, Charsets.ISO_8859_1).lineSequence().firstOrNull().orEmpty().take(48)
                                "OK ${ms}ms ($n B: $firstLine)"
                            } else {
                                "EOF ${ms}ms (0 B)"
                            }
                        }
                    }.getOrElse { e -> "FAIL (${e.javaClass.simpleName}: ${e.message})" }
                    logs.append("TunnelDiag", if (httpRes.startsWith("OK")) LogLevel.INFO else LogLevel.WARN, "HTTP 1.1.1.1:80 via :$effectiveSocksPort -> $httpRes")

                    // 2. Real TLS handshake 1.1.1.1:443
                    val t1 = System.nanoTime()
                    val tlsRes = runCatching {
                        RealDelaySocketProber.openSocks5TcpTunnel(
                            socksHost = "127.0.0.1",
                            socksPort = effectiveSocksPort,
                            targetHost = "1.1.1.1",
                            targetPort = 443,
                            timeoutMs = 3500,
                        ).use { raw ->
                            raw.soTimeout = 3500
                            val ssl = (javax.net.ssl.SSLSocketFactory.getDefault() as javax.net.ssl.SSLSocketFactory)
                                .createSocket(raw, "cloudflare-dns.com", 443, true) as javax.net.ssl.SSLSocket
                            ssl.use { s ->
                                s.soTimeout = 3500
                                s.startHandshake()
                                val ms = ((System.nanoTime() - t1) / 1_000_000L).toInt().coerceAtLeast(1)
                                "OK ${ms}ms (${s.session.protocol} / ${s.session.cipherSuite})"
                            }
                        }
                    }.getOrElse { e -> "FAIL (${e.javaClass.simpleName}: ${e.message})" }
                    logs.append("TunnelDiag", if (tlsRes.startsWith("OK")) LogLevel.INFO else LogLevel.WARN, "TLS 1.1.1.1:443 via :$effectiveSocksPort -> $tlsRes")
                }
                val probeDnsSettings = when {
                    section == ActiveSectionEngine.DNS -> dnsSettings
                    section == ActiveSectionEngine.GAMING && gamingSettings.mode == GamingMode.DNS_ANTI_SANCTION ->
                        DnsTunnelSettings().copy(mode = DnsTunnelMode.UDP, resolverAddress = cleanGamingDnsIp)
                    else -> null
                }
                if (userRequestedStop || !processManager.isPrimaryDaemonAlive() || vpnStateHolder.tunnelState.value !is TunnelState.Connected) {
                    return@launch
                }
                var measured = realDelayProber.measureActiveTunnelDelayMs(
                    engine = engine,
                    localSocksPort = effectiveSocksPort,
                    dnsSettings = probeDnsSettings,
                )
                if (measured == null && section == ActiveSectionEngine.PNIFOX_CORE &&
                    !userRequestedStop && processManager.isPrimaryDaemonAlive() &&
                    vpnStateHolder.tunnelState.value is TunnelState.Connected
                ) {
                    // pnifox-core opens SOCKS5 immediately while MASQUE H3->H2 fallback warms up in background.
                    delay(6_000L)
                    if (!userRequestedStop && processManager.isPrimaryDaemonAlive() &&
                        vpnStateHolder.tunnelState.value is TunnelState.Connected
                    ) {
                        measured = realDelayProber.measureActiveTunnelDelayMs(
                            engine = engine,
                            localSocksPort = effectiveSocksPort,
                            dnsSettings = probeDnsSettings,
                        )
                    }
                }
                if (userRequestedStop || !processManager.isPrimaryDaemonAlive() || vpnStateHolder.tunnelState.value !is TunnelState.Connected) {
                    return@launch
                }
                if (measured != null) {
                    deadDataPlaneRetryCount = 0
                    notifLatestPingMs = measured
                    vpnStateHolder.updateConnectedPing(measured)
                    logs.append("RealDelay", LogLevel.INFO, "Measured active tunnel delay: ${measured}ms")
                    val verifiedIp = discoveredEndpointIpRef.get()
                    val verifiedPort = discoveredEndpointPortRef.get()
                    if (section == ActiveSectionEngine.AETHER && !verifiedIp.isNullOrBlank() && verifiedPort != null) {
                        serviceScope.launch {
                            preferencesRepo.updateAetherSettings { cur ->
                                val keepManualPin = !cur.scanForEndpoint &&
                                    cur.endpointIp.isNotBlank() &&
                                    cur.endpointIp != cur.lastScannedEndpointIp
                                if (keepManualPin) {
                                    cur.copy(lastScannedEndpointIp = verifiedIp, lastScannedEndpointPort = verifiedPort)
                                } else {
                                    cur.copy(
                                        endpointIp = verifiedIp,
                                        endpointPort = verifiedPort,
                                        lastScannedEndpointIp = verifiedIp,
                                        lastScannedEndpointPort = verifiedPort,
                                        scanForEndpoint = false,
                                    )
                                }
                            }
                        }
                        logs.append("AETHER", LogLevel.INFO, "Verified & cached working endpoint $verifiedIp:$verifiedPort (${measured}ms)")
                    }
                    if (section == ActiveSectionEngine.SERVER && profile != null) {
                        runCatching { dataRepo.saveProfile(profile.copy(lastPingMs = measured)) }
                    }
                    refreshSpeedNotification(
                        rxBps = vpnStateHolder.rxSpeedBps.value,
                        txBps = vpnStateHolder.txSpeedBps.value,
                        force = true,
                    )
                } else {
                    logs.append(
                        "RealDelay",
                        LogLevel.WARN,
                        "Active tunnel real delay probe timed out (no HTTP response from upstream). Verify server/nameserver/credentials and ISP filtering.",
                    )
                    var anyRawTcpOk = false
                    if (!isDnsChangerOnly) {
                        val diagTargets = if (section == ActiveSectionEngine.PROTON) {
                            listOf("10.2.0.1" to 53, "1.1.1.1" to 53)
                        } else {
                            listOf("1.1.1.1" to 443)
                        }
                        diagTargets.forEach { (host, port) ->
                            val t0 = System.nanoTime()
                            val res = runCatching {
                                RealDelaySocketProber.openSocks5TcpTunnel(
                                    socksHost = "127.0.0.1",
                                    socksPort = effectiveSocksPort,
                                    targetHost = host,
                                    targetPort = port,
                                    timeoutMs = 2500,
                                ).use { }
                                anyRawTcpOk = true
                                val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                                "OK (${ms}ms)"
                            }.getOrElse { e -> "FAIL (${e.message ?: e.javaClass.simpleName})" }
                            logs.append("TunnelDiag", LogLevel.WARN, "raw TCP $host:$port via :$effectiveSocksPort -> $res")
                        }
                    }
                    if (section == ActiveSectionEngine.PNIFOX_CORE) {
                        processManager.clearPnifoxCoreGatewayCache()
                        logs.append("PNIFOX-Core", LogLevel.WARN, "Evicted stale pnifox-gateway-cache.json after data-plane timeout.")
                    } else if (section == ActiveSectionEngine.AETHER) {
                        preferencesRepo.updateAetherSettings { cur ->
                            val isAutoCached = cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                            if (isAutoCached) {
                                cur.copy(endpointIp = "", lastScannedEndpointIp = "", scanForEndpoint = true)
                            } else {
                                cur
                            }
                        }
                        processManager.markAetherFreshScanNeeded()
                        logs.append("AETHER", LogLevel.WARN, "Evicted unresponsive endpoint after data-plane timeout (--no-quick-reconnect armed).")
                    }
                    val maxDeadRetries = if (section == ActiveSectionEngine.OPENRUNG) 2 else 3
                    if (!anyRawTcpOk && !userRequestedStop &&
                        (section == ActiveSectionEngine.AETHER || section == ActiveSectionEngine.PNIFOX_CORE || section == ActiveSectionEngine.OPENRUNG) &&
                        deadDataPlaneRetryCount < maxDeadRetries
                    ) {
                        deadDataPlaneRetryCount++
                        val attempt = deadDataPlaneRetryCount
                        if (section == ActiveSectionEngine.AETHER) {
                            processManager.markAetherFreshScanNeeded(escalationStage = attempt)
                        }
                        logs.append(
                            "Watchdog",
                            LogLevel.WARN,
                            "Confirmed dead data-plane on ${section.name} (HTTP + TCP 1.1.1.1:443 both failed) — auto-rescanning fresh working endpoint ($attempt/3)...",
                        )
                        vpnStateHolder.updateState(
                            TunnelState.Connecting(
                                section = section,
                                stageLabelEn = "Endpoint passed no traffic — scanning fresh ($attempt/3)...",
                                stageLabelFa = "اندپوینت ترافیک رد نکرد — اسکن اندپوینت سالم ($attempt/3)...",
                                targetLabel = "127.0.0.1:$effectiveSocksPort",
                            ),
                        )
                        serviceScope.launch {
                            launchTunnelAttempt(requestedSection = section, isAutoRetry = true)
                        }
                        return@launch
                    }
                }
                if (discoveredExitIpRef.get().isBlank() && !isDnsChangerOnly) {
                    RealDelaySocketProber.fetchExitIpViaSocks5("127.0.0.1", effectiveSocksPort)?.let { (ip, loc) ->
                        discoveredExitIpRef.set(ip)
                        discoveredExitLocRef.set(loc)
                        vpnStateHolder.updateConnectedExitInfo(ip, loc)
                        logs.append("ExitIP", LogLevel.INFO, "Connected Exit IP: $ip ($loc)")
                    }
                }
            }
        }
    }

    private fun scheduleAutoReconnect(reason: String, delayMs: Long = 2000L) {
        if (userRequestedStop || !autoReconnectEnabled) return
        if (reconnectAttemptCount >= MAX_AUTO_RECONNECT_ATTEMPTS) {
            if (::logs.isInitialized) {
                logs.append("Watchdog", LogLevel.WARN, "Max auto-reconnect attempts ($MAX_AUTO_RECONNECT_ATTEMPTS) reached — pausing until network changes or manual reconnect.")
            }
            return
        }
        reconnectAttemptCount++
        val expDelayMs = (delayMs * (1L shl (reconnectAttemptCount - 1).coerceAtMost(4))).coerceAtMost(60_000L)
        reconnectJob?.cancel()
        reconnectJob = serviceScope.launch {
            delay(expDelayMs)
            if (userRequestedStop || !autoReconnectEnabled) return@launch
            if (!hasPhysicalInternet) {
                logs.append("Watchdog", LogLevel.INFO, "Auto-reconnect paused until internet returns ($reason).")
                return@launch
            }
            logs.append("Watchdog", LogLevel.INFO, "Refreshing tunnel ($reason)...")
            launchTunnelAttempt(requestedSection = activeSectionState, isAutoRetry = true)
        }
    }

    private fun buildTunInterface(
        mtu: Int,
        dnsServer: String,
        ipv6Enabled: Boolean,
        perAppEnabled: Boolean,
        perAppWhitelist: Boolean,
        packages: Set<String>,
        dnsOnlyMode: Boolean = false,
        allowLan: Boolean = false,
    ): ParcelFileDescriptor? = runCatching {
        val builder = Builder()
            .setSession("pnifox")
            .setMtu(mtu.coerceIn(if (dnsOnlyMode) 1200 else 1280, 1500))
            .addAddress("10.233.233.1", 30)
            .addDnsServer(dnsServer)

        if (dnsOnlyMode) {
            // Capture only DNS requests directed to virtual TUN DNS server
            builder.addRoute("10.233.233.2", 32)
        } else {
            if (allowLan && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                // Android 10-12 lack Builder.excludeRoute(); route exact complement of RFC1918 LAN subnets
                // plus our virtual MapDNS subnet 10.233.233.0/30 so hotspot/Wi-Fi LAN clients reach this device.
                runCatching { builder.allowBypass() }
                listOf(
                    "0.0.0.0" to 5,
                    "8.0.0.0" to 7,
                    "11.0.0.0" to 8,
                    "12.0.0.0" to 6,
                    "16.0.0.0" to 4,
                    "32.0.0.0" to 3,
                    "64.0.0.0" to 2,
                    "128.0.0.0" to 3,
                    "160.0.0.0" to 5,
                    "168.0.0.0" to 6,
                    "172.0.0.0" to 12,
                    "172.32.0.0" to 11,
                    "172.64.0.0" to 10,
                    "172.128.0.0" to 9,
                    "173.0.0.0" to 8,
                    "174.0.0.0" to 7,
                    "176.0.0.0" to 4,
                    "192.0.0.0" to 9,
                    "192.128.0.0" to 11,
                    "192.160.0.0" to 13,
                    "192.169.0.0" to 16,
                    "192.170.0.0" to 15,
                    "192.172.0.0" to 14,
                    "192.176.0.0" to 12,
                    "192.192.0.0" to 10,
                    "193.0.0.0" to 8,
                    "194.0.0.0" to 7,
                    "196.0.0.0" to 6,
                    "200.0.0.0" to 5,
                    "208.0.0.0" to 4,
                    "224.0.0.0" to 3,
                    "10.233.233.0" to 30,
                ).forEach { (addr, prefix) ->
                    builder.addRoute(addr, prefix)
                }
            } else {
                builder.addRoute("0.0.0.0", 0)
                if (allowLan) {
                    runCatching { builder.allowBypass() }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        // Exclude RFC1918 LAN subnets so Wi-Fi proxy clients (phones/tablets) reach this device directly,
                        // while keeping our virtual TUN subnet 10.233.233.0/30 routed into TUN for MapDNS.
                        listOf(
                            "192.168.0.0" to 16,
                            "10.0.0.0" to 8,
                            "172.16.0.0" to 12,
                        ).forEach { (addr, prefix) ->
                            runCatching {
                                builder.excludeRoute(IpPrefix(InetAddress.getByName(addr), prefix))
                            }
                        }
                        runCatching { builder.addRoute("10.233.233.0", 30) }
                    }
                }
            }
            if (ipv6Enabled) {
                builder.addAddress("fd00:233::1", 126)
                builder.addRoute("::", 0)
                if (allowLan && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    listOf("fc00::" to 7, "fe80::" to 10).forEach { (addr, prefix) ->
                        runCatching { builder.excludeRoute(IpPrefix(InetAddress.getByName(addr), prefix)) }
                    }
                    // Keep our virtual IPv6 TUN subnet routed into TUN even when ULA fc00::/7 is excluded for LAN.
                    runCatching { builder.addRoute("fd00:233::", 126) }
                }
            } else {
                // Capture IPv6 into TUN so dual-stack ISP networks cannot bypass the VPN and leak real IPv6.
                runCatching {
                    builder.addAddress("fd00:233::1", 126)
                    builder.addRoute("::", 0)
                    if (allowLan && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        listOf("fc00::" to 7, "fe80::" to 10).forEach { (addr, prefix) ->
                            runCatching { builder.excludeRoute(IpPrefix(InetAddress.getByName(addr), prefix)) }
                        }
                        runCatching { builder.addRoute("fd00:233::", 126) }
                    }
                }
            }
        }

        // CRITICAL: Always disallow our own app so native engines never loop back into TUN.
        // Also auto-bypass Android/OEM Captive Portal & NetworkStack packages in default/blacklist mode
        // so hotel/airport/campus Wi-Fi login pages work without disconnecting the VPN.
        if (perAppEnabled && packages.isNotEmpty() && perAppWhitelist) {
            var addedAny = false
            packages.filter { it != packageName }.forEach { pkg ->
                if (runCatching { builder.addAllowedApplication(pkg) }.isSuccess) {
                    addedAny = true
                }
            }
            if (!addedAny) {
                runCatching { builder.addDisallowedApplication(packageName) }
                bypassCaptivePortalPackages(builder)
            }
        } else {
            runCatching { builder.addDisallowedApplication(packageName) }
            bypassCaptivePortalPackages(builder)
            if (perAppEnabled && packages.isNotEmpty()) {
                packages.filter { it != packageName }.forEach { pkg ->
                    runCatching { builder.addDisallowedApplication(pkg) }
                }
            }
        }

        builder.establish()?.also {
            lastUnderlyingNetwork = null
            applyUnderlyingNetworks(force = true)
        }
    }.onFailure { err ->
        if (::logs.isInitialized) {
            logs.append(
                "VPN",
                LogLevel.ERROR,
                "buildTunInterface failed (mtu=$mtu, dnsOnly=$dnsOnlyMode): ${err.javaClass.simpleName}: ${err.message}",
            )
        }
    }.getOrNull()

    private fun resolveActivePhysicalNetworks(): Array<Network>? {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return null
        val candidates = LinkedHashSet<Network>()

        // Prefer the system's current active non-VPN network when available.
        cm.activeNetwork?.let { active ->
            val caps = cm.getNetworkCapabilities(active)
            if (caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            ) {
                candidates.add(active)
            }
        }

        // Fall back to tracked physical networks (Ethernet > Wi-Fi > Cellular).
        val tracked = physicalNetworks.toList().filter { net ->
            val caps = cm.getNetworkCapabilities(net)
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
        }.sortedBy { net ->
            val caps = cm.getNetworkCapabilities(net)
            when {
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) == true -> 0
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true -> 1
                caps?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true -> 2
                else -> 3
            }
        }
        candidates.addAll(tracked)

        // Bind to the single active physical transport so Android/OEM NetworkStatsService
        // attributes proxied app traffic to each app instead of lumping it under pnifox,
        // and accurately inherits cellular meteredness.
        return candidates.firstOrNull()?.let { arrayOf(it) }
    }

    private fun syncUnderlyingNetworks(force: Boolean = false) {
        if (tunInterface == null) return
        applyUnderlyingNetworks(force = force)
    }

    private fun applyUnderlyingNetworks(force: Boolean = false) {
        runCatching {
            val underlying = resolveActivePhysicalNetworks()
            val primary = underlying?.firstOrNull()
            if (!force && primary == lastUnderlyingNetwork) return
            lastUnderlyingNetwork = primary
            setUnderlyingNetworks(underlying)
        }
    }

    private fun resolveCaptivePortalPackages(): Set<String> {
        val pkgs = linkedSetOf(
            "com.android.captiveportallogin",
            "com.google.android.captiveportallogin",
            "com.samsung.android.captiveportallogin",
            "com.miui.captiveportallogin",
            "com.huawei.captiveportallogin",
            "com.android.networkstack",
            "com.google.android.networkstack",
            "com.android.networkstack.inprocess",
        )
        runCatching {
            val intent = Intent("android.net.conn.CAPTIVE_PORTAL")
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0).forEach { ri ->
                ri.activityInfo?.packageName?.takeIf { it.isNotBlank() }?.let(pkgs::add)
            }
        }
        pkgs.remove(packageName)
        return pkgs
    }

    private fun bypassCaptivePortalPackages(builder: Builder) {
        var bypassed = 0
        resolveCaptivePortalPackages().forEach { pkg ->
            if (runCatching { builder.addDisallowedApplication(pkg) }.isSuccess) {
                bypassed++
            }
        }
        if (bypassed > 0 && ::logs.isInitialized) {
            logs.append("VPN", LogLevel.INFO, "Captive Portal auto-bypass active ($bypassed system packages)")
        }
    }

    private fun startStatsLoop(proxy: TProxyService, pauseOnScreenOff: Boolean, isDnsOnly: Boolean = false) {
        statsJob?.cancel()
        var lastTx = 0L
        var lastRx = 0L
        val myUid = android.os.Process.myUid()
        var lastUidRx = android.net.TrafficStats.getUidRxBytes(myUid).coerceAtLeast(0L)
        var lastUidTx = android.net.TrafficStats.getUidTxBytes(myUid).coerceAtLeast(0L)
        var uidRxAccumulated = 0L
        var ticks = 0
        var zeroRxWarned = false
        val batcher = TrafficTelemetryBatcher()
        statsBatcher = batcher
        statsJob = serviceScope.launch {
            var idleDaemonTick = 0
            var wasScreenOffPaused = false
            try {
                while (isActive && !userRequestedStop) {
                    val screenOffPaused = pauseOnScreenOff && !isScreenInteractive
                    delay(if (screenOffPaused) 6_000L else 1_500L)
                    val screenOffNow = pauseOnScreenOff && !isScreenInteractive
                    if (screenOffNow) {
                        wasScreenOffPaused = true
                    }
                    if (!processManager.isPrimaryDaemonAlive() && !userRequestedStop) {
                        val deadWho = processManager.describeDeadDaemon()
                        if (autoReconnectEnabled) {
                            logs.append("Watchdog", LogLevel.WARN, "Native core process exited unexpectedly ($deadWho) — scheduling auto-reconnect...")
                            scheduleAutoReconnect("Native core exited ($deadWho)", delayMs = 2500L)
                        } else {
                            logs.append("Watchdog", LogLevel.ERROR, "Native core process exited unexpectedly ($deadWho, auto-reconnect disabled) — tearing down TUN.")
                            vpnStateHolder.updateState(
                                TunnelState.Error(
                                    activeSectionState,
                                    ConnectionError.ProcessExited(-1, "Native core process exited unexpectedly."),
                                ),
                            )
                            teardownAndStop(keepErrorState = true)
                        }
                        break
                    }
                    if (screenOffNow) continue
                    val resumedFromScreenOff = wasScreenOffPaused
                    if (resumedFromScreenOff) wasScreenOffPaused = false
                    val curUidRx = android.net.TrafficStats.getUidRxBytes(myUid).coerceAtLeast(0L)
                    val curUidTx = android.net.TrafficStats.getUidTxBytes(myUid).coerceAtLeast(0L)
                    val uidRxDelta = (curUidRx - lastUidRx).coerceAtLeast(0L)
                    val uidTxDelta = (curUidTx - lastUidTx).coerceAtLeast(0L)
                    uidRxAccumulated += uidRxDelta
                    lastUidRx = curUidRx
                    lastUidTx = curUidTx

                    val raw = proxy.getStats()
                    val effRx: Long
                    val effTx: Long
                    if (raw != null && raw.size >= 4) {
                        val txTotal = raw[1]
                        val rxTotal = raw[3]
                        ticks++
                        if (!isDnsOnly && !zeroRxWarned && ticks >= 8 && txTotal > 6144L && rxTotal == 0L && uidRxAccumulated == 0L) {
                            zeroRxWarned = true
                            logs.append(
                                "TProxy",
                                LogLevel.WARN,
                                "Sent ${txTotal}B into TUN with 0B RX — checking upstream health...",
                            )
                            if (!userRequestedStop && autoReconnectEnabled && hasPhysicalInternet) {
                                scheduleAutoReconnect("Extended 0-RX stall while internet is active", delayMs = 1500L)
                                break
                            }
                        }
                        val txDelta = (txTotal - lastTx).coerceAtLeast(0L)
                        val rxDelta = (rxTotal - lastRx).coerceAtLeast(0L)
                        lastTx = txTotal
                        lastRx = rxTotal
                        effRx = if (rxDelta > 0L) rxDelta else uidRxDelta
                        effTx = if (txDelta > 0L) txDelta else uidTxDelta
                    } else {
                        effRx = uidRxDelta
                        effTx = uidTxDelta
                    }
                    if (resumedFromScreenOff) {
                        if (effRx > 0L || effTx > 0L) {
                            vpnStateHolder.updateSpeed(0L, 0L, effRx, effTx)
                            runCatching { dataRepo.recordTrafficDelta(rxDelta = effRx, txDelta = effTx) }
                        }
                        continue
                    }
                    batcher.recordTick(rxDelta = effRx, txDelta = effTx)
                    batcher.popUiUpdateIfDue(isTouchExplorationEnabledNow())?.let { ui ->
                        vpnStateHolder.updateSpeed(
                            rxBps = ui.rxBps,
                            txBps = ui.txBps,
                            rxDelta = ui.rxDelta,
                            txDelta = ui.txDelta,
                        )
                        refreshSpeedNotification(rxBps = ui.rxBps, txBps = ui.txBps, force = false)
                    }
                    batcher.popDbFlushIfDue()?.let { (rxFlush, txFlush) ->
                        runCatching { dataRepo.recordTrafficDelta(rxDelta = rxFlush, txDelta = txFlush) }
                    }
                }
            } finally {
                withContext(NonCancellable + Dispatchers.IO) {
                    batcher.popRemainingUi()?.let { ui ->
                        if (ui.rxDelta > 0L || ui.txDelta > 0L) {
                            vpnStateHolder.updateSpeed(0L, 0L, ui.rxDelta, ui.txDelta)
                        }
                    }
                    batcher.popRemainingDb()?.let { (rxFlush, txFlush) ->
                        runCatching { dataRepo.recordTrafficDelta(rxDelta = rxFlush, txDelta = txFlush) }
                    }
                }
            }
        }
    }

    private fun refreshSpeedNotification(rxBps: Long, txBps: Long, force: Boolean = false) {
        val now = System.currentTimeMillis()
        val minIntervalMs = if (isTouchExplorationEnabledNow()) 15_000L else 3_000L
        if (!force && (now - lastNotifUpdateMs) < minIntervalMs) return
        lastNotifUpdateMs = now
        val dlStr = TrafficFormatters.formatSpeedBps(rxBps)
        val ulStr = TrafficFormatters.formatSpeedBps(txBps)
        val totalDown = TrafficFormatters.formatBytes(vpnStateHolder.sessionRxBytes.value)
        val totalUp = TrafficFormatters.formatBytes(vpnStateHolder.sessionTxBytes.value)
        val pingSuffix = notifLatestPingMs?.let { " • ${it}ms" }.orEmpty()

        val title = if (notifIsFa) {
            "pnifox • متصل ($notifEngineLabel)$notifRegionBadge"
        } else {
            "pnifox • Connected ($notifEngineLabel)$notifRegionBadge"
        }
        val compactText = "↓ $dlStr  ↑ $ulStr$pingSuffix"
        val bigText = "$compactText\n↓ $totalDown  ↑ $totalUp • $notifEndpoint"
        if (!force && compactText == lastNotifCompact && bigText == lastNotifBig) return
        lastNotifCompact = compactText
        lastNotifBig = bigText
        updateForegroundNotification(
            title = title,
            contentText = compactText,
            bigText = bigText,
            asStartForeground = false,
        )
    }

    private fun updateForegroundNotification(
        title: String,
        contentText: String,
        bigText: String? = null,
        asStartForeground: Boolean,
    ) {
        val runBlock = {
            runCatching {
                val stopIntent = Intent(this, PniVpnService::class.java).apply { action = ACTION_STOP }
                val stopPending = PendingIntent.getService(
                    this,
                    101,
                    stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_TARGET_SECTION, activeSectionState.name)
                }
                val contentPending = launchIntent?.let {
                    PendingIntent.getActivity(
                        this,
                        100,
                        it,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                }

                val builder = NotificationCompat.Builder(this, CHANNEL_ID)
                    .setContentTitle(title)
                    .setContentText(contentText)
                    .setSmallIcon(R.drawable.ic_pnifox_notif)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSilent(true)
                    .setShowWhen(true)
                    .setWhen(if (notifConnectedAtMs > 0L) notifConnectedAtMs else System.currentTimeMillis())
                    .setUsesChronometer(notifConnectedAtMs > 0L)
                    .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                    .addAction(0, getString(R.string.pnifox_action_disconnect), stopPending)

                if (contentPending != null) {
                    builder.setContentIntent(contentPending)
                }
                if (!bigText.isNullOrBlank()) {
                    builder.setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
                }

                val notification: Notification = builder.build()
                if (asStartForeground) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        try {
                            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
                        } catch (_: Throwable) {
                            startForeground(NOTIF_ID, notification)
                        }
                    } else {
                        startForeground(NOTIF_ID, notification)
                    }
                } else {
                    val nm = getSystemService(NotificationManager::class.java)
                    nm?.notify(NOTIF_ID, notification)
                }
            }.onFailure { err ->
                if (::logs.isInitialized) {
                    logs.append("VpnService", LogLevel.ERROR, "Foreground notification error: ${err.message}")
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            runBlock()
        } else {
            mainHandler.post { runBlock() }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.pnifox_notif_channel),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private val statsBatcherLock = Any()
    private val statsFlushScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, _ -> },
    )

    private fun flushPendingStatsAsync(cancelScopeAfter: Boolean = false) {
        val remaining = synchronized(statsBatcherLock) {
            val popped = statsBatcher?.popRemainingDb()
            statsBatcher = null
            popped
        }
        if (remaining == null || !::dataRepo.isInitialized) {
            if (cancelScopeAfter) statsFlushScope.cancel()
            return
        }
        statsFlushScope.launch {
            try {
                runCatching { dataRepo.recordTrafficDelta(rxDelta = remaining.first, txDelta = remaining.second) }
            } finally {
                if (cancelScopeAfter) statsFlushScope.cancel()
            }
        }
    }

    private fun teardownAndStop(keepErrorState: Boolean = false) {
        isRunning = false
        postConnectProbeJob?.cancel()
        postConnectProbeJob = null
        connectJob?.cancel()
        statsJob?.cancel()
        flushPendingStatsAsync()
        runCatching { tProxyService?.stop() }
        tProxyService = null
        runCatching { tcpOnlySanitizer?.stop() }
        tcpOnlySanitizer = null
        if (::processManager.isInitialized) {
            val pm = processManager
            pm.activeSocketProtector = null
            pm.activeDatagramProtector = null
            if (Looper.myLooper() == Looper.getMainLooper()) {
                pm.stopAllAsync("pnifox-vpn-stop")
            } else {
                runCatching { pm.stopAll() }
            }
        }
        runCatching { tunInterface?.close() }
        tunInterface = null
        lastUnderlyingNetwork = null
        if (!keepErrorState && ::vpnStateHolder.isInitialized) {
            vpnStateHolder.updateState(TunnelState.Disconnected)
        }
        val stopOnMain = {
            if (!isRunning) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                runCatching { stopSelf() }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopOnMain()
        } else {
            mainHandler.post { stopOnMain() }
        }
    }

    override fun onRevoke() {
        userRequestedStop = true
        if (::logs.isInitialized) {
            logs.append("VpnService", LogLevel.WARN, "VPN permission revoked by system/user — tearing down tunnel immediately.")
        }
        teardownAndStop(keepErrorState = false)
        super.onRevoke()
    }

    override fun onDestroy() {
        isRunning = false
        runCatching { unregisterReceiver(screenStateReceiver) }
        runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            cm?.unregisterNetworkCallback(underlyingNetworkCallback)
        }
        postConnectProbeJob?.cancel()
        reconnectJob?.cancel()
        statsJob?.cancel()
        flushPendingStatsAsync(cancelScopeAfter = true)
        runCatching { tProxyService?.stop() }
        runCatching { tcpOnlySanitizer?.stop() }
        tcpOnlySanitizer = null
        if (::processManager.isInitialized) {
            val pm = processManager
            pm.activeSocketProtector = null
            pm.activeDatagramProtector = null
            pm.stopAllAsync("pnifox-vpn-destroy")
        }
        runCatching { tunInterface?.close() }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
        const val ACTION_START = "ir.pnifox.core.vpn.START"
        const val ACTION_STOP = "ir.pnifox.core.vpn.STOP"
        const val EXTRA_SECTION = "section"
        const val EXTRA_TARGET_SECTION = "extra_target_section"
        private const val CHANNEL_ID = "pnifox_vpn_channel"
        private const val NOTIF_ID = 2001
        private const val MAX_AUTO_RECONNECT_ATTEMPTS = 6
    }
}
