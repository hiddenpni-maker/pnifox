package ir.pnifox.core.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import dagger.hilt.android.AndroidEntryPoint
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.IranPresetsCatalog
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
import javax.inject.Inject

/**
 * Dedicated Foreground Service for Proxy-Only mode on Android.
 * Keeps the native proxy core and local/LAN listening ports alive when the app
 * is backgrounded or the screen is turned off, preventing Android App Freezer
 * from closing the shared proxy port.
 */
@AndroidEntryPoint
class PniProxyService : Service() {

    @Inject lateinit var binaryRegistry: NativeBinaryRegistry
    @Inject lateinit var processManager: NativeProcessManager
    @Inject lateinit var realDelayProber: RealDelayProber
    @Inject lateinit var preferencesRepo: PreferencesRepository
    @Inject lateinit var dataRepo: PnifoxDataRepository
    @Inject lateinit var vpnStateHolder: VpnStateHolder
    @Inject lateinit var logs: LogRingBuffer

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var proxyWakeLock: PowerManager.WakeLock? = null
    @Volatile private var lastNotifUpdateMs: Long = 0L
    @Volatile private var lastNotifCompact: String = ""
    @Volatile private var lastNotifBig: String = ""
    @Volatile private var isScreenInteractive: Boolean = true
    @Volatile private var pauseOnScreenOff: Boolean = true
    @Volatile private var statsBatcher: TrafficTelemetryBatcher? = null
    @Volatile private var userRequestedStop = false
    @Volatile private var notifEngineLabel = "pnifox"
    @Volatile private var notifPortLabel = ":10820"
    @Volatile private var notifEndpoint = ""
    @Volatile private var notifConnectedAtMs = 0L
    @Volatile private var notifIsFa = false
    @Volatile private var notifLatestPingMs: Int? = null
    @Volatile private var deadDataPlaneRetryCount = 0

    private val serviceExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        val msg = throwable.message ?: throwable::class.java.simpleName
        if (::logs.isInitialized) {
            logs.append("ProxyService", LogLevel.ERROR, "Unhandled proxy coroutine error: $msg")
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
    private var connectJob: Job? = null
    private var statsJob: Job? = null
    private val wakeLockMonitor = Any()
    private var postConnectProbeJob: Job? = null
    private var deadRetryJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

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
        isScreenInteractive = runCatching { getSystemService(PowerManager::class.java)?.isInteractive }.getOrNull() ?: true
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
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            userRequestedStop = true
            if (::logs.isInitialized) {
                logs.append("ProxyService", LogLevel.INFO, "Proxy disconnect requested.")
            }
            teardownAndStop(keepErrorState = false)
            return START_NOT_STICKY
        }

        val requestedSection = intent?.getStringExtra(EXTRA_SECTION)
            ?.let { runCatching { ActiveSectionEngine.valueOf(it) }.getOrNull() }
        isRunning = true
        userRequestedStop = false
        deadDataPlaneRetryCount = 0
        lastNotifCompact = ""
        lastNotifBig = ""

        updateForegroundNotification(
            title = getString(R.string.pnifox_notif_title),
            contentText = "Starting background proxy server...",
            asStartForeground = true,
        )
        launchProxyAttempt(requestedSection)
        return START_STICKY
    }

    private fun launchProxyAttempt(requestedSection: ActiveSectionEngine?) {
        deadRetryJob?.cancel()
        deadRetryJob = null
        postConnectProbeJob?.cancel()
        postConnectProbeJob = null
        val previousJob = connectJob
        previousJob?.cancel()
        connectJob = serviceScope.launch {
            previousJob?.join()
            vpnStateHolder.resetSessionCounters()

            val appSettings = preferencesRepo.appSettingsFlow.first()
            pauseOnScreenOff = appSettings.pauseTelemetryOnScreenOff
            val aetherSettings = preferencesRepo.aetherSettingsFlow.first()
            val dnsSettings = preferencesRepo.dnsSettingsFlow.first()
            val mhrSettings = preferencesRepo.mhrSettingsFlow.first()
            val gamingSettings = preferencesRepo.gamingSettingsFlow.first()
            val section = requestedSection ?: appSettings.activeSection
            if (appSettings.allowLan && section != ActiveSectionEngine.FIREFOX_VPN && section != ActiveSectionEngine.PROTON && section != ActiveSectionEngine.OPENRUNG) {
                acquireProxyWakeLock()
            } else {
                releaseProxyWakeLock()
            }
            val profile = appSettings.activeProfileId?.let { dataRepo.getProfile(it) }
            val engine = binaryRegistry.resolveEngineForSection(
                section,
                appSettings,
                aetherSettings,
                profile,
                dnsSettings,
                gamingSettings,
            )

            notifIsFa = appSettings.language == AppLanguage.PERSIAN
            notifEngineLabel = if (notifIsFa) engine.displayFa else engine.displayEn

            val discoveredIpRef = java.util.concurrent.atomic.AtomicReference<String?>(null)
            val discoveredPortRef = java.util.concurrent.atomic.AtomicReference<Int?>(null)
            val discoveredExitIpRef = java.util.concurrent.atomic.AtomicReference("")
            val discoveredExitLocRef = java.util.concurrent.atomic.AtomicReference("")

            val onStage: (String, String) -> Unit = { stageEn, stageFa ->
                if (vpnStateHolder.tunnelState.value is TunnelState.Connecting) {
                    vpnStateHolder.updateState(
                        TunnelState.Connecting(
                            section = section,
                            stageLabelEn = stageEn,
                            stageLabelFa = stageFa,
                            targetLabel = "127.0.0.1:${aetherSettings.localSocksPort}",
                        ),
                    )
                }
            }

            val onDiscovered: (String, Int) -> Unit = { ip, port ->
                discoveredIpRef.set(ip)
                discoveredPortRef.set(port)
                logs.append("AETHER", LogLevel.INFO, "Candidate endpoint $ip:$port selected (caching deferred until real traffic passes)")
            }

            val err = when (section) {
                ActiveSectionEngine.AETHER -> processManager.startAetherDaemon(
                    appSettings = appSettings,
                    aether = aetherSettings,
                    onStageUpdate = onStage,
                    onEndpointDiscovered = onDiscovered,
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
                )
                ActiveSectionEngine.GAMING -> processManager.startGamingDaemon(
                    gaming = gamingSettings,
                    appSettings = appSettings,
                    aetherSettings = aetherSettings,
                    activeProfile = profile,
                    onStageUpdate = onStage,
                    onEndpointDiscovered = onDiscovered,
                )
                ActiveSectionEngine.DNS -> processManager.startDnsSectionDaemon(
                    dnsSettings = dnsSettings,
                    appSettings = appSettings,
                    aetherSettings = aetherSettings,
                    onStageUpdate = onStage,
                    onEndpointDiscovered = onDiscovered,
                )
                ActiveSectionEngine.SERVER -> {
                    if (profile == null) {
                        ConnectionError.ProcessExited(-1, "Select a server profile first.")
                    } else {
                        processManager.startCustomServerDaemon(profile, appSettings, aetherSettings.localSocksPort)
                    }
                }
                ActiveSectionEngine.MHR -> processManager.startMhrDaemon(appSettings, aetherSettings, mhrSettings)
                ActiveSectionEngine.FIREFOX_VPN -> processManager.startFirefoxVpnDaemon(
                    appSettings = appSettings,
                    aetherSettings = aetherSettings,
                    localSocksPort = 10810,
                    onStageUpdate = onStage,
                )
                ActiveSectionEngine.PROTON -> processManager.startProtonDaemon(
                    appSettings = appSettings,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStage,
                )
                ActiveSectionEngine.TUNNELBEAR -> processManager.startTunnelBearDaemon(
                    appSettings = appSettings,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStage,
                )
                ActiveSectionEngine.OPENRUNG -> processManager.startOpenRungDaemon(
                    appSettings = appSettings,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStage,
                )
                ActiveSectionEngine.PNIFOX_CORE -> processManager.startPnifoxCoreDaemon(
                    appSettings = appSettings,
                    aetherSettings = aetherSettings,
                    localSocksPort = aetherSettings.localSocksPort,
                    onStageUpdate = onStage,
                )
            }

            if (err != null) {
                vpnStateHolder.updateState(TunnelState.Error(section, err))
                teardownAndStop(keepErrorState = true)
                return@launch
            }

            val endpoint = when (section) {
                ActiveSectionEngine.AETHER -> "${discoveredIpRef.get() ?: aetherSettings.endpointIp}:${discoveredPortRef.get() ?: aetherSettings.endpointPort}"
                ActiveSectionEngine.GAMING -> when (gamingSettings.mode) {
                    GamingMode.DNS_ANTI_SANCTION ->
                        "Game DNS • ${IranPresetsCatalog.sanitizeGamingDnsIp(gamingSettings.selectedDnsIp)}"
                    GamingMode.LOCAL_DPI_DESYNC -> "Local DPI Desync (0-Server)"
                    GamingMode.AETHER_UDP_QUIC -> "Game WARP • ${discoveredIpRef.get() ?: aetherSettings.endpointIp}"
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
                    appSettings.pnifoxCoreCleanExitEngine.equals("NONE", ignoreCase = true) -> "PNIFOX Core (Direct MASQUE)"
                    appSettings.pnifoxCoreTurboDualExit -> "PNIFOX Core (Turbo 3-Lane)"
                    else -> "PNIFOX Core (Auto-Pilot)"
                }
                ActiveSectionEngine.OPENRUNG -> processManager.lastOpenRungSnapshot?.displayEndpointLabel() ?: "OpenRung (VLESS Reality)"
                ActiveSectionEngine.PROTON -> processManager.lastProtonSnapshot?.displayEndpointLabel()
                    ?: ir.pnifox.core.model.ProtonConnectSnapshot(transport = appSettings.protonTransportMode).displayEndpointLabel()
                ActiveSectionEngine.TUNNELBEAR -> processManager.lastTunnelBearSnapshot?.displayEndpointLabel() ?: "TunnelBear (OpenVPN)"
            }
            val effectiveSocksPort = if (section == ActiveSectionEngine.FIREFOX_VPN) 10810 else aetherSettings.localSocksPort
            val dnsLabel = if (section == ActiveSectionEngine.GAMING) {
                IranPresetsCatalog.sanitizeGamingDnsIp(gamingSettings.selectedDnsIp)
            } else {
                appSettings.effectiveDnsFor(section)
            }
            val bindPrefix = if (appSettings.allowLan && section != ActiveSectionEngine.FIREFOX_VPN && section != ActiveSectionEngine.PROTON && section != ActiveSectionEngine.OPENRUNG) "0.0.0.0:$effectiveSocksPort (LAN)" else "127.0.0.1:$effectiveSocksPort"
            val netSummary = "Proxy $bindPrefix • DNS $dnsLabel" + if (appSettings.bypassIranEnabled) " • IR Bypass" else ""

            notifEndpoint = endpoint
            notifPortLabel = ":$effectiveSocksPort"
            notifConnectedAtMs = System.currentTimeMillis()
            notifLatestPingMs = profile?.lastPingMs

            vpnStateHolder.updateState(
                TunnelState.Connected(
                    section = section,
                    engine = engine,
                    localSocksPort = effectiveSocksPort,
                    activeEndpoint = endpoint,
                    resolvedIp = if (section == ActiveSectionEngine.FIREFOX_VPN || section == ActiveSectionEngine.OPENRUNG) discoveredExitIpRef.get() else endpoint,
                    pingMs = profile?.lastPingMs,
                    connectedAtEpochMs = notifConnectedAtMs,
                    exitIp = discoveredExitIpRef.get(),
                    exitLocation = discoveredExitLocRef.get().ifBlank {
                        ir.pnifox.core.model.CountryFlagHelper.extractCountryCode(endpoint).orEmpty()
                    },
                    activeDnsSummary = dnsLabel,
                    networkChangeSummary = netSummary,
                ),
            )
            refreshProxyNotification(rxBps = 0L, txBps = 0L, force = true)
            startProxyTrafficLoop()

            postConnectProbeJob = serviceScope.launch {
                delay(800L)
                val effectiveDns = when {
                    section == ActiveSectionEngine.DNS -> dnsSettings
                    section == ActiveSectionEngine.GAMING && gamingSettings.mode == GamingMode.DNS_ANTI_SANCTION ->
                        ir.pnifox.core.model.DnsTunnelSettings().copy(
                            mode = ir.pnifox.core.model.DnsTunnelMode.UDP,
                            resolverAddress = IranPresetsCatalog.sanitizeGamingDnsIp(gamingSettings.selectedDnsIp),
                        )
                    else -> null
                }
                val rtt = realDelayProber.measureActiveTunnelDelayMs(
                    engine = engine,
                    localSocksPort = effectiveSocksPort,
                    dnsSettings = effectiveDns,
                )
                if (rtt != null) {
                    deadDataPlaneRetryCount = 0
                    notifLatestPingMs = rtt
                    vpnStateHolder.updateConnectedPing(rtt)
                    logs.append("RealDelay", LogLevel.INFO, "Real HTTP/tunnel delay: ${rtt}ms (${engine.displayEn})")
                    val verifiedIp = discoveredIpRef.get()
                    val verifiedPort = discoveredPortRef.get()
                    if (section == ActiveSectionEngine.AETHER && !verifiedIp.isNullOrBlank() && verifiedPort != null &&
                        (aetherSettings.scanForEndpoint || aetherSettings.endpointIp.isBlank() || aetherSettings.endpointIp == aetherSettings.lastScannedEndpointIp)
                    ) {
                        preferencesRepo.updateAetherSettings { cur ->
                            val canAutoCache = cur.scanForEndpoint || cur.endpointIp.isBlank() || cur.endpointIp == cur.lastScannedEndpointIp
                            if (!canAutoCache) {
                                cur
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
                        logs.append("AETHER", LogLevel.INFO, "Verified & cached working endpoint $verifiedIp:$verifiedPort (${rtt}ms)")
                    }
                    refreshProxyNotification(
                        rxBps = vpnStateHolder.rxSpeedBps.value,
                        txBps = vpnStateHolder.txSpeedBps.value,
                        force = true,
                    )
                } else if (!userRequestedStop && (section == ActiveSectionEngine.AETHER || section == ActiveSectionEngine.PNIFOX_CORE || section == ActiveSectionEngine.OPENRUNG)) {
                    val tcpOk = runCatching {
                        RealDelaySocketProber.openSocks5TcpTunnel("127.0.0.1", effectiveSocksPort, "1.1.1.1", 443, timeoutMs = 2500).use { }
                        true
                    }.getOrDefault(false)
                    val maxRetries = if (section == ActiveSectionEngine.OPENRUNG) 2 else 3
                    if (!tcpOk && deadDataPlaneRetryCount < maxRetries) {
                        if (section == ActiveSectionEngine.PNIFOX_CORE) {
                            processManager.clearPnifoxCoreGatewayCache()
                        } else if (section == ActiveSectionEngine.AETHER) {
                            preferencesRepo.updateAetherSettings { cur ->
                                val isAutoCached = cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                                if (isAutoCached) cur.copy(endpointIp = "", lastScannedEndpointIp = "", scanForEndpoint = true) else cur
                            }
                            processManager.markAetherFreshScanNeeded()
                        }
                        deadDataPlaneRetryCount++
                        val attempt = deadDataPlaneRetryCount
                        val retryDelayMs = (2000L shl (attempt - 1).coerceAtMost(3)).coerceAtMost(15_000L)
                        if (section == ActiveSectionEngine.AETHER) {
                            processManager.markAetherFreshScanNeeded(escalationStage = attempt)
                        }
                        logs.append("ProxyService", LogLevel.WARN, "Dead data-plane confirmed on ${section.name} — auto-rescanning fresh endpoint ($attempt/3) in ${retryDelayMs}ms...")
                        vpnStateHolder.updateState(
                            TunnelState.Connecting(
                                section = section,
                                stageLabelEn = "Endpoint passed no traffic — scanning fresh ($attempt/3)...",
                                stageLabelFa = "اندپوینت ترافیک رد نکرد — اسکن اندپوینت سالم ($attempt/3)...",
                                targetLabel = "127.0.0.1:$effectiveSocksPort",
                            ),
                        )
                        deadRetryJob?.cancel()
                        deadRetryJob = serviceScope.launch {
                            delay(retryDelayMs)
                            if (!userRequestedStop) launchProxyAttempt(section)
                        }
                        return@launch
                    }
                }
                if (discoveredExitIpRef.get().isBlank()) {
                    RealDelaySocketProber.fetchExitIpViaSocks5("127.0.0.1", effectiveSocksPort)?.let { (ip, loc) ->
                        vpnStateHolder.updateConnectedExitInfo(ip, loc)
                    }
                }
            }
        }
    }

    private fun startProxyTrafficLoop() {
        statsJob?.cancel()
        val batcher = TrafficTelemetryBatcher()
        statsBatcher = batcher
        statsJob = serviceScope.launch {
            val uid = android.os.Process.myUid()
            var lastRx = android.net.TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
            var lastTx = android.net.TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
            var idleDaemonTick = 0
            var wasScreenOffPaused = false
            try {
                while (isActive && !userRequestedStop) {
                    val connected = vpnStateHolder.tunnelState.value as? TunnelState.Connected ?: break
                    val screenOffPaused = pauseOnScreenOff && !isScreenInteractive
                    delay(if (screenOffPaused) 6_000L else 1_500L)
                    if (vpnStateHolder.tunnelState.value !is TunnelState.Connected) break
                    val screenOffNow = pauseOnScreenOff && !isScreenInteractive
                    if (screenOffNow) {
                        wasScreenOffPaused = true
                    }
                    if (!processManager.isPrimaryDaemonAlive() && !userRequestedStop) {
                        val deadWho = processManager.describeDeadDaemon()
                        logs.append("ProxyService", LogLevel.WARN, "Native proxy core exited unexpectedly ($deadWho).")
                        vpnStateHolder.updateState(
                            TunnelState.Error(
                                connected.section,
                                ConnectionError.ProcessExited(-1, "Proxy core exited unexpectedly ($deadWho)."),
                            ),
                        )
                        teardownAndStop(keepErrorState = true)
                        break
                    }
                    if (screenOffNow) {
                        // Refresh short LAN wakelock only while actual traffic is flowing
                        if (proxyWakeLock != null) {
                            val curRxIdle = android.net.TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
                            val curTxIdle = android.net.TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                            if (curRxIdle > lastRx || curTxIdle > lastTx) {
                                lastRx = curRxIdle
                                lastTx = curTxIdle
                                acquireProxyWakeLock()
                            }
                        }
                        continue
                    }
                    val curRx = android.net.TrafficStats.getUidRxBytes(uid).coerceAtLeast(0L)
                    val curTx = android.net.TrafficStats.getUidTxBytes(uid).coerceAtLeast(0L)
                    val dRx = (curRx - lastRx).coerceAtLeast(0L)
                    val dTx = (curTx - lastTx).coerceAtLeast(0L)
                    lastRx = curRx
                    lastTx = curTx
                    if (wasScreenOffPaused) {
                        wasScreenOffPaused = false
                        if (dRx > 0L || dTx > 0L) {
                            vpnStateHolder.updateSpeed(0L, 0L, dRx, dTx)
                            runCatching { dataRepo.recordTrafficDelta(rxDelta = dRx, txDelta = dTx) }
                        }
                        continue
                    }
                    batcher.recordTick(rxDelta = dRx, txDelta = dTx)
                    batcher.popUiUpdateIfDue(isTouchExplorationEnabledNow())?.let { ui ->
                        vpnStateHolder.updateSpeed(ui.rxBps, ui.txBps, ui.rxDelta, ui.txDelta)
                        refreshProxyNotification(rxBps = ui.rxBps, txBps = ui.txBps, force = false)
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

    private fun refreshProxyNotification(rxBps: Long, txBps: Long, force: Boolean = false) {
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
            "pnifox • پراکسی فعال $notifPortLabel ($notifEngineLabel)"
        } else {
            "pnifox • Proxy Active $notifPortLabel ($notifEngineLabel)"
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
                val stopIntent = Intent(this, PniProxyService::class.java).apply { action = ACTION_STOP }
                val stopPending = PendingIntent.getService(
                    this,
                    201,
                    stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val launchIntent = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val contentPending = launchIntent?.let {
                    PendingIntent.getActivity(
                        this,
                        200,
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
                    logs.append("ProxyService", LogLevel.ERROR, "Foreground notification error: ${err.message}")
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

    private val statsFlushLock = Any()
    private val statsFlushScope = CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, _ -> },
    )

    private fun flushPendingStatsAsync(cancelScopeAfter: Boolean = false) {
        val remaining = synchronized(statsFlushLock) {
            val popped = statsBatcher?.popRemainingDb()
            statsBatcher = null
            popped
        }
        if (remaining == null || !::dataRepo.isInitialized) {
            if (cancelScopeAfter) statsFlushScope.cancel()
            return
        }
        val repo = dataRepo
        statsFlushScope.launch {
            try {
                runCatching { repo.recordTrafficDelta(rxDelta = remaining.first, txDelta = remaining.second) }
            } finally {
                if (cancelScopeAfter) statsFlushScope.cancel()
            }
        }
    }

    private fun teardownAndStop(keepErrorState: Boolean = false) {
        isRunning = false
        deadRetryJob?.cancel()
        deadRetryJob = null
        postConnectProbeJob?.cancel()
        postConnectProbeJob = null
        connectJob?.cancel()
        statsJob?.cancel()
        flushPendingStatsAsync()
        releaseProxyWakeLock()
        if (::processManager.isInitialized) {
            val pm = processManager
            if (Looper.myLooper() == Looper.getMainLooper()) {
                pm.stopAllAsync("pnifox-proxy-stop")
            } else {
                runCatching { pm.stopAll() }
            }
        }
        if (!keepErrorState && ::vpnStateHolder.isInitialized) {
            vpnStateHolder.updateState(TunnelState.Disconnected)
        }
        val stopOnMain = {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            runCatching { stopSelf() }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            stopOnMain()
        } else {
            mainHandler.post { stopOnMain() }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (::logs.isInitialized) {
            logs.append("ProxyService", LogLevel.INFO, "App swiped from recents; keeping background proxy alive.")
        }
        super.onTaskRemoved(rootIntent)
    }

    private fun acquireProxyWakeLock() = synchronized(wakeLockMonitor) {
        runCatching {
            val pm = getSystemService(PowerManager::class.java) ?: return@synchronized
            val wl = proxyWakeLock ?: pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pnifox:ProxyWakeLock").apply {
                setReferenceCounted(false)
            }
            // 20-minute rolling timeout refreshed only when active LAN/proxy traffic flows (prevents 6h idle drain)
            wl.acquire(20L * 60L * 1000L)
            proxyWakeLock = wl
        }
    }

    private fun releaseProxyWakeLock() = synchronized(wakeLockMonitor) {
        runCatching {
            val wl = proxyWakeLock
            proxyWakeLock = null
            if (wl != null && wl.isHeld) wl.release()
        }
    }

    override fun onDestroy() {
        isRunning = false
        runCatching { unregisterReceiver(screenStateReceiver) }
        releaseProxyWakeLock()
        deadRetryJob?.cancel()
        deadRetryJob = null
        postConnectProbeJob?.cancel()
        connectJob?.cancel()
        statsJob?.cancel()
        flushPendingStatsAsync(cancelScopeAfter = true)
        if (::processManager.isInitialized) {
            val pm = processManager
            pm.stopAllAsync("pnifox-proxy-destroy")
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
        const val ACTION_START = "ir.pnifox.core.vpn.PROXY_START"
        const val ACTION_STOP = "ir.pnifox.core.vpn.PROXY_STOP"
        const val EXTRA_SECTION = "section"
        private const val CHANNEL_ID = "pnifox_vpn_channel"
        private const val NOTIF_ID = 2002
    }
}
