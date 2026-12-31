package ir.pnifox.core.vpn

import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.view.accessibility.AccessibilityManager
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.NativeBinaryStatus
import ir.pnifox.core.model.TunnelState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VpnStateHolder @Inject constructor(
    private val logs: LogRingBuffer,
) {
    private val _tunnelState = MutableStateFlow<TunnelState>(TunnelState.Disconnected)
    val tunnelState: StateFlow<TunnelState> = _tunnelState.asStateFlow()

    @Volatile private var lastStageEn: String = ""
    @Volatile private var lastStageFa: String = ""

    private val _rxSpeedBps = MutableStateFlow(0L)
    val rxSpeedBps: StateFlow<Long> = _rxSpeedBps.asStateFlow()

    private val _txSpeedBps = MutableStateFlow(0L)
    val txSpeedBps: StateFlow<Long> = _txSpeedBps.asStateFlow()

    private val _sessionRxBytes = MutableStateFlow(0L)
    val sessionRxBytes: StateFlow<Long> = _sessionRxBytes.asStateFlow()

    private val _sessionTxBytes = MutableStateFlow(0L)
    val sessionTxBytes: StateFlow<Long> = _sessionTxBytes.asStateFlow()

    fun updateState(state: TunnelState) {
        when (state) {
            is TunnelState.Connecting -> {
                if (state.stageLabelEn.isNotBlank()) lastStageEn = state.stageLabelEn
                if (state.stageLabelFa.isNotBlank()) lastStageFa = state.stageLabelFa
                _tunnelState.value = state
            }
            is TunnelState.Error -> {
                val recent = logs.exportRecentLines(45)
                val diagnosed = ConnectionErrorAdvisor.diagnoseFromLogs(
                    rawError = state.error,
                    section = state.section,
                    recentLogs = recent,
                )
                val stageFa = state.lastStageLabelFa.ifBlank { lastStageFa }
                val stageEn = state.lastStageLabelEn.ifBlank { lastStageEn }
                val report = state.diagnosticReport.ifBlank {
                    ConnectionErrorAdvisor.buildDiagnosticReport(
                        section = state.section,
                        error = diagnosed,
                        stageLabelFa = stageFa,
                        stageLabelEn = stageEn,
                        recentLogs = recent,
                        platformLabel = "Android (API ${android.os.Build.VERSION.SDK_INT})",
                    )
                }
                _tunnelState.value = state.copy(
                    error = diagnosed,
                    lastStageLabelFa = stageFa,
                    lastStageLabelEn = stageEn,
                    diagnosticReport = report,
                )
                _rxSpeedBps.value = 0L
                _txSpeedBps.value = 0L
            }
            TunnelState.Disconnected -> {
                _tunnelState.value = state
                _rxSpeedBps.value = 0L
                _txSpeedBps.value = 0L
            }
            is TunnelState.Connected -> {
                lastStageEn = ""
                lastStageFa = ""
                _tunnelState.value = state
            }
        }
    }

    fun updateConnectedPing(pingMs: Int?) {
        val current = _tunnelState.value
        if (current is TunnelState.Connected) {
            _tunnelState.value = current.copy(pingMs = pingMs)
        }
    }

    fun updateConnectedExitInfo(exitIp: String, exitLocation: String) {
        val current = _tunnelState.value
        if (current is TunnelState.Connected && exitIp.isNotBlank()) {
            _tunnelState.value = current.copy(
                exitIp = exitIp,
                exitLocation = exitLocation.ifBlank { current.exitLocation },
            )
        }
    }

    fun updateSpeed(rxBps: Long, txBps: Long, rxDelta: Long, txDelta: Long) {
        if (_rxSpeedBps.value != rxBps) _rxSpeedBps.value = rxBps
        if (_txSpeedBps.value != txBps) _txSpeedBps.value = txBps
        if (rxDelta > 0L) _sessionRxBytes.value += rxDelta
        if (txDelta > 0L) _sessionTxBytes.value += txDelta
    }

    fun resetSessionCounters() {
        _sessionRxBytes.value = 0L
        _sessionTxBytes.value = 0L
    }
}

internal fun Context.isTouchExplorationEnabledNow(): Boolean = runCatching {
    val am = getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    am?.isEnabled == true && am.isTouchExplorationEnabled
}.getOrDefault(false)

@Singleton
class VpnController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val binaryRegistry: NativeBinaryRegistry,
    private val processManager: NativeProcessManager,
    private val realDelayProber: RealDelayProber,
    private val preferencesRepo: PreferencesRepository,
    private val dataRepo: PnifoxDataRepository,
    private val stateHolder: VpnStateHolder,
    private val logs: LogRingBuffer,
) {
    val tunnelState: StateFlow<TunnelState> = stateHolder.tunnelState
    val rxSpeedBps: StateFlow<Long> = stateHolder.rxSpeedBps
    val txSpeedBps: StateFlow<Long> = stateHolder.txSpeedBps
    val sessionRxBytes: StateFlow<Long> = stateHolder.sessionRxBytes
    val sessionTxBytes: StateFlow<Long> = stateHolder.sessionTxBytes

    @Volatile private var lastToggleTimestampMs = 0L

    init {
        runCatching {
            val crashFile = File(context.filesDir, "last_crash.txt")
            if (crashFile.exists()) {
                val report = crashFile.readText().trim()
                if (report.isNotEmpty()) {
                    logs.append("CrashReport", LogLevel.ERROR, report)
                }
                crashFile.delete()
            }
        }
    }

    fun inspectBinaries(): List<NativeBinaryStatus> = binaryRegistry.inspectAll()

    fun inspectAetherIdentities(): AetherIdentityFilesState = processManager.inspectAetherIdentities()

    fun prepareVpnPermissionIntent(): Intent? =
        runCatching { VpnService.prepare(context) }.getOrNull()

    suspend fun connectOrToggle(section: ActiveSectionEngine? = null) {
        val now = System.currentTimeMillis()
        if (now - lastToggleTimestampMs < 400L) return
        lastToggleTimestampMs = now

        when (stateHolder.tunnelState.value) {
            is TunnelState.Connected, is TunnelState.Connecting -> {
                disconnect()
            }
            is TunnelState.Disconnected, is TunnelState.Error -> {
                val targetSection = section ?: preferencesRepo.appSettingsFlow.first().activeSection
                startConnection(targetSection)
            }
        }
    }

    /**
     * Dedicated handler for per-section Android Home-Screen widgets:
     * - If already Connected or Connecting on [targetSection], disconnects it.
     * - If Connected or Connecting on a different section, cleanly disconnects and switches to [targetSection].
     * - If Disconnected or Error, saves [targetSection] as active and starts it immediately.
     */
    suspend fun toggleOrSwitchSection(targetSection: ActiveSectionEngine) {
        val now = System.currentTimeMillis()
        if (now - lastToggleTimestampMs < 400L) return
        lastToggleTimestampMs = now

        val current = stateHolder.tunnelState.value
        val currentSection = when (current) {
            is TunnelState.Connected -> current.section
            is TunnelState.Connecting -> current.section
            else -> null
        }
        if (currentSection == targetSection) {
            disconnect()
            return
        }
        if (currentSection != null) {
            disconnect()
            kotlinx.coroutines.delay(350L)
        }
        runCatching {
            preferencesRepo.updateAppSettings { it.copy(activeSection = targetSection) }
        }
        startConnection(targetSection)
    }

    suspend fun refreshActiveRealDelay(): Int? {
        val connected = stateHolder.tunnelState.value as? TunnelState.Connected ?: return null
        val dns = preferencesRepo.dnsSettingsFlow.first()
        val gaming = preferencesRepo.gamingSettingsFlow.first()
        val app = preferencesRepo.appSettingsFlow.first()
        val effectiveDns = when {
            connected.section == ActiveSectionEngine.DNS -> dns
            connected.section == ActiveSectionEngine.GAMING && gaming.mode == ir.pnifox.core.model.GamingMode.DNS_ANTI_SANCTION ->
                ir.pnifox.core.model.DnsTunnelSettings().copy(
                    mode = ir.pnifox.core.model.DnsTunnelMode.UDP,
                    resolverAddress = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp),
                )
            else -> null
        }
        val rtt = realDelayProber.measureActiveTunnelDelayMs(
            engine = connected.engine,
            localSocksPort = connected.localSocksPort,
            dnsSettings = effectiveDns,
        )
        stateHolder.updateConnectedPing(rtt)
        if (connected.section == ActiveSectionEngine.SERVER && rtt != null) {
            app.activeProfileId?.let { id ->
                dataRepo.getProfile(id)?.let { profile ->
                    dataRepo.saveProfile(profile.copy(lastPingMs = rtt))
                }
            }
        }
        if (rtt != null) {
            logs.append("RealDelay", LogLevel.INFO, "Real HTTP/tunnel delay: ${rtt}ms (${connected.engine.displayEn})")
        } else {
            logs.append("RealDelay", LogLevel.WARN, "Real delay probe timed out on :${connected.localSocksPort}")
        }
        return rtt
    }

    private val controllerScope = kotlinx.coroutines.CoroutineScope(
        kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO,
    )
    private val pendingStopJob = java.util.concurrent.atomic.AtomicReference<kotlinx.coroutines.Job?>(null)

    suspend fun startConnection(section: ActiveSectionEngine) {
        if (stateHolder.tunnelState.value is TunnelState.Connecting) return
        pendingStopJob.getAndSet(null)?.let { job ->
            job.join()
        }
        preferencesRepo.updateAppSettings { it.copy(activeSection = section) }

        val appSettings = preferencesRepo.appSettingsFlow.first()
        val aetherSettings = preferencesRepo.aetherSettingsFlow.first()
        val dnsSettings = preferencesRepo.dnsSettingsFlow.first()
        val mhrSettings = preferencesRepo.mhrSettingsFlow.first()
        val gamingSettings = preferencesRepo.gamingSettingsFlow.first()
        val profile = appSettings.activeProfileId?.let { dataRepo.getProfile(it) }
        val engine = binaryRegistry.resolveEngineForSection(section, appSettings, aetherSettings, profile, dnsSettings, gamingSettings)

        stateHolder.updateState(
            TunnelState.Connecting(
                section = section,
                stageLabelEn = "Starting ${engine.displayEn}...",
                stageLabelFa = "در حال راه‌اندازی ${engine.displayFa}...",
                targetLabel = "127.0.0.1:${aetherSettings.localSocksPort}",
            ),
        )
        val sectionLogLabel = if (section == ActiveSectionEngine.AETHER) {
            when {
                aetherSettings.psiphonEnabled && aetherSettings.psiphonMode.isStandalone -> "Unblock (Akamai / Psiphon CDN)"
                aetherSettings.psiphonEnabled -> "Unblock (${aetherSettings.protocol.label} + Psiphon)"
                aetherSettings.torEnabled -> "Unblock (${aetherSettings.protocol.label} + Tor)"
                else -> {
                    val usesMasque = aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.MASQUE ||
                        aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.MASQUE_IN_MASQUE ||
                        aetherSettings.protocol == ir.pnifox.core.model.AetherProtocol.WIREGUARD_OVER_MASQUE
                    if (usesMasque) {
                        "Unblock (${aetherSettings.protocol.label} ${aetherSettings.masqueTransport.label})"
                    } else {
                        "Unblock (${aetherSettings.protocol.label} UDP)"
                    }
                }
            }
        } else {
            section.titleEn
        }
        logs.append("Controller", LogLevel.INFO, "Checking native cores for $sectionLogLabel...")

        val missing = binaryRegistry.verifyRequiredBinaries(section, appSettings, aetherSettings, profile, dnsSettings, gamingSettings, mhrSettings)
        if (missing != null) {
            logs.append("BinaryGuard", LogLevel.ERROR, "Missing binary: ${missing.expectedAbiPath}")
            stateHolder.updateState(TunnelState.Error(section, missing))
            return
        }

        if (appSettings.connectionMode == ConnectionMode.VPN) {
            val permissionIntent = prepareVpnPermissionIntent()
            if (permissionIntent != null) {
                logs.append("Controller", LogLevel.WARN, "Android VPN consent required.")
                stateHolder.updateState(TunnelState.Error(section, ConnectionError.PermissionDenied()))
                return
            }
            val startIntent = Intent(context, PniVpnService::class.java).apply {
                action = PniVpnService.ACTION_START
                putExtra(PniVpnService.EXTRA_SECTION, section.name)
            }
            runCatching {
                ContextCompat.startForegroundService(context, startIntent)
            }.onFailure { err ->
                val msg = err.message ?: err::class.java.simpleName
                logs.append("Controller", LogLevel.ERROR, "Cannot start PniVpnService: $msg")
                stateHolder.updateState(
                    TunnelState.Error(
                        section,
                        ConnectionError.ProcessExited(-1, "VpnService start failed: $msg"),
                    ),
                )
            }
        } else {
            val proxyIntent = Intent(context, PniProxyService::class.java).apply {
                action = PniProxyService.ACTION_START
                putExtra(PniProxyService.EXTRA_SECTION, section.name)
            }
            runCatching {
                ContextCompat.startForegroundService(context, proxyIntent)
            }.onFailure { err ->
                val msg = err.message ?: err::class.java.simpleName
                logs.append("Controller", LogLevel.ERROR, "Cannot start PniProxyService: $msg")
                stateHolder.updateState(
                    TunnelState.Error(
                        section,
                        ConnectionError.ProcessExited(-1, "ProxyService start failed: $msg"),
                    ),
                )
            }
        }
    }

    fun disconnect() {
        logs.append("Controller", LogLevel.INFO, "Disconnecting tunnel.")
        val wasConnecting = stateHolder.tunnelState.value is TunnelState.Connecting
        if (PniVpnService.isRunning || wasConnecting) {
            val stopVpn = Intent(context, PniVpnService::class.java).apply {
                action = PniVpnService.ACTION_STOP
            }
            runCatching { context.startService(stopVpn) }
        }
        if (PniProxyService.isRunning || wasConnecting) {
            val stopProxy = Intent(context, PniProxyService::class.java).apply {
                action = PniProxyService.ACTION_STOP
            }
            runCatching { context.startService(stopProxy) }
        }
        val prev = pendingStopJob.getAndSet(
            controllerScope.launch {
                runCatching { processManager.stopAll() }
            },
        )
        prev?.cancel()
        stateHolder.updateState(TunnelState.Disconnected)
    }
}
