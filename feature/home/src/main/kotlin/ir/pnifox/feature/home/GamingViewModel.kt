package ir.pnifox.feature.home

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.GamingSettings
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ScenarioGoalId
import ir.pnifox.core.model.ScenarioProfile
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.vpn.DnsE2EScanner
import ir.pnifox.core.vpn.DnsSpyProbeResult
import ir.pnifox.core.vpn.GameLivePingResult
import ir.pnifox.core.vpn.WhiteGameOptimizer
import ir.pnifox.core.vpn.LogEntry
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GamingUiState(
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val gaming: GamingSettings = GamingSettings(),
    val appSettings: AppSettings = AppSettings(),
    val isDnsOnlyActive: Boolean = false,
    val activeProfile: ProxyProfile? = null,
    val selectedScenario: ScenarioGoalId? = null,
    val isTestingDnsPing: Boolean = false,
    val dnsPingMap: Map<String, Int?> = emptyMap(),
    val isTestingActivePing: Boolean = false,
    val isRunningDnsSpy: Boolean = false,
    val dnsSpyResults: List<DnsSpyProbeResult> = emptyList(),
    val isProbingGames: Boolean = false,
    val gameCatalogResults: List<GameLivePingResult> = emptyList(),
    val isVerifyingActiveDns: Boolean = false,
    val activeDnsReport: ir.pnifox.core.vpn.ActiveGamingDnsReport? = null,
    val isCheckingNat: Boolean = false,
    val stunNatResult: ir.pnifox.core.vpn.StunNatResult? = null,
    val isProbingCustomGame: Boolean = false,
    val customGamePingResult: GameLivePingResult? = null,
    val isAutoOptimizingDns: Boolean = false,
    val autoOptimizeNote: String? = null,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val logs: List<LogEntry> = emptyList(),
)

private data class GamingRuntimeFlags(
    val isTestingDnsPing: Boolean = false,
    val dnsPingMap: Map<String, Int?> = emptyMap(),
    val isTestingActivePing: Boolean = false,
    val isRunningDnsSpy: Boolean = false,
    val dnsSpyResults: List<DnsSpyProbeResult> = emptyList(),
    val isProbingGames: Boolean = false,
    val gameCatalogResults: List<GameLivePingResult> = emptyList(),
    val isVerifyingActiveDns: Boolean = false,
    val activeDnsReport: ir.pnifox.core.vpn.ActiveGamingDnsReport? = null,
    val isCheckingNat: Boolean = false,
    val stunNatResult: ir.pnifox.core.vpn.StunNatResult? = null,
    val isProbingCustomGame: Boolean = false,
    val customGamePingResult: GameLivePingResult? = null,
    val isAutoOptimizingDns: Boolean = false,
    val autoOptimizeNote: String? = null,
)

private data class GamingTrafficTuple(
    val rxSpeedBps: Long,
    val txSpeedBps: Long,
    val sessionRxBytes: Long,
    val sessionTxBytes: Long,
)

@HiltViewModel
class GamingViewModel @Inject constructor(
    private val vpnController: VpnController,
    private val preferencesRepo: PreferencesRepository,
    private val dataRepo: PnifoxDataRepository,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {

    private val rtFlags = MutableStateFlow(GamingRuntimeFlags())

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx -> GamingTrafficTuple(rx, tx, sRx, sTx) }

    val uiState: StateFlow<GamingUiState> = combine(
        vpnController.tunnelState,
        preferencesRepo.gamingSettingsFlow,
        preferencesRepo.appSettingsFlow,
        preferencesRepo.dnsSettingsFlow,
        dataRepo.observeProfiles(),
        preferencesRepo.selectedScenarioIdFlow,
        rtFlags,
        trafficFlow,
        logRingBuffer.logsFlow,
    ) { values ->
        val state = values[0] as TunnelState
        val gaming = values[1] as GamingSettings
        val app = values[2] as AppSettings
        val dns = values[3] as DnsTunnelSettings
        @Suppress("UNCHECKED_CAST")
        val profiles = values[4] as List<ProxyProfile>
        val scenario = values[5] as ScenarioGoalId?
        val rt = values[6] as GamingRuntimeFlags
        val tr = values[7] as GamingTrafficTuple
        @Suppress("UNCHECKED_CAST")
        val logList = values[8] as List<LogEntry>
        val connected = state as? TunnelState.Connected
        val isDnsOnly = connected != null && IranPresetsCatalog.isDnsOnlyTunnel(
            section = connected.section,
            dnsSettings = dns,
            gamingSettings = gaming,
        )

        GamingUiState(
            tunnelState = state,
            gaming = gaming,
            appSettings = app,
            isDnsOnlyActive = isDnsOnly,
            activeProfile = profiles.firstOrNull { it.id == app.activeProfileId },
            selectedScenario = scenario,
            isTestingDnsPing = rt.isTestingDnsPing,
            dnsPingMap = rt.dnsPingMap,
            isTestingActivePing = rt.isTestingActivePing,
            isRunningDnsSpy = rt.isRunningDnsSpy,
            dnsSpyResults = rt.dnsSpyResults,
            isProbingGames = rt.isProbingGames,
            gameCatalogResults = rt.gameCatalogResults,
            isVerifyingActiveDns = rt.isVerifyingActiveDns,
            activeDnsReport = rt.activeDnsReport,
            isCheckingNat = rt.isCheckingNat,
            stunNatResult = rt.stunNatResult,
            isProbingCustomGame = rt.isProbingCustomGame,
            customGamePingResult = rt.customGamePingResult,
            isAutoOptimizingDns = rt.isAutoOptimizingDns,
            autoOptimizeNote = rt.autoOptimizeNote,
            rxSpeedBps = tr.rxSpeedBps,
            txSpeedBps = tr.txSpeedBps,
            sessionRxBytes = tr.sessionRxBytes,
            sessionTxBytes = tr.sessionTxBytes,
            logs = logList,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), GamingUiState())

    fun prepareVpnIntent(): Intent? = vpnController.prepareVpnPermissionIntent()

    fun toggleGamingConnection() {
        viewModelScope.launch { vpnController.connectOrToggle(ActiveSectionEngine.GAMING) }
    }

    fun startGamingAfterPermission() {
        viewModelScope.launch { vpnController.startConnection(ActiveSectionEngine.GAMING) }
    }

    fun updateGaming(transform: (GamingSettings) -> GamingSettings) {
        viewModelScope.launch { preferencesRepo.updateGamingSettings(transform) }
    }

    fun testActivePing() {
        if (rtFlags.value.isTestingActivePing) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isTestingActivePing = true) }
            try {
                vpnController.refreshActiveRealDelay()
            } finally {
                rtFlags.update { it.copy(isTestingActivePing = false) }
            }
        }
    }

    fun testGamingDnsPings() {
        if (rtFlags.value.isTestingDnsPing) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isTestingDnsPing = true) }
            try {
                val targets = IranPresetsCatalog.gameDnsPresets.map { it.address }
                val results = WhiteGameOptimizer.pingPresetResolvers(
                    addresses = targets,
                    probeDomain = "auth.riotgames.com",
                )
                rtFlags.update { it.copy(dnsPingMap = results) }
            } finally {
                rtFlags.update { it.copy(isTestingDnsPing = false) }
            }
        }
    }

    fun applyScenario(profile: ScenarioProfile, autoConnect: Boolean, onNavigateSection: (ActiveSectionEngine) -> Unit) {
        viewModelScope.launch {
            preferencesRepo.saveSelectedScenarioId(profile.id)
            preferencesRepo.updateAppSettings {
                it.copy(
                    activeSection = profile.recommendedSection,
                    activePreset = profile.recommendedAetherPreset,
                    mtu = if (profile.id == ScenarioGoalId.VOICE_CALL_UDP) it.mtu.coerceAtMost(1280) else it.mtu,
                    exitNode = when {
                        profile.recommendedTor -> ExitNode.TOR
                        profile.recommendedPsiphon -> ExitNode.PSIPHON
                        else -> ExitNode.DEFAULT
                    },
                )
            }
            preferencesRepo.updateAetherSettings {
                it.copy(
                    protocol = profile.recommendedAetherProtocol,
                    masqueTransport = profile.recommendedMasqueTransport,
                    psiphonEnabled = profile.recommendedPsiphon,
                    psiphonMode = profile.recommendedPsiphonMode ?: it.psiphonMode,
                    psiphonCdnSets = if (profile.recommendedPsiphonMode == ir.pnifox.core.model.PsiphonChainMode.STANDALONE_CDN && it.psiphonCdnSets.isBlank()) {
                        "psiphon-akamai"
                    } else {
                        it.psiphonCdnSets
                    },
                    torEnabled = profile.recommendedTor,
                    noizeProfile = profile.recommendedNoiseProfile,
                    echEnabled = profile.recommendedEch,
                    quicV2Enabled = profile.recommendedQuicV2,
                    fragmentEnabled = if (profile.id == ScenarioGoalId.VOICE_CALL_UDP) true else it.fragmentEnabled,
                )
            }
            preferencesRepo.updateGamingSettings {
                it.copy(mode = profile.recommendedGamingMode, preferQuicV2H3 = profile.recommendedQuicV2)
            }
            preferencesRepo.updateDnsSettings {
                it.copy(engineType = profile.recommendedDnsEngine)
            }
            if (profile.recommendedSection != ActiveSectionEngine.GAMING) {
                onNavigateSection(profile.recommendedSection)
            }
            if (autoConnect) {
                vpnController.startConnection(profile.recommendedSection)
            }
        }
    }

    private fun currentRouteParams(): Pair<Int?, String?> {
        val current = uiState.value
        val connected = current.tunnelState as? TunnelState.Connected
        val socksPort = if (connected == null || current.isDnsOnlyActive) {
            null
        } else {
            connected.localSocksPort.takeIf { it in 1..65535 }
        }
        val dnsIp = IranPresetsCatalog.sanitizeGamingDnsIp(current.gaming.selectedDnsIp)
        return socksPort to dnsIp
    }

    fun runDnsSpyOptimizer() {
        if (rtFlags.value.isRunningDnsSpy || rtFlags.value.isAutoOptimizingDns) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isRunningDnsSpy = true) }
            try {
                val res = WhiteGameOptimizer.runDnsSpyScan(
                    probeDomain = "auth.riotgames.com",
                    verifySanctionTls = true,
                )
                rtFlags.update { it.copy(dnsSpyResults = res) }
            } finally {
                rtFlags.update { it.copy(isRunningDnsSpy = false) }
            }
        }
    }

    fun autoPickBestGamingDns() {
        if (rtFlags.value.isAutoOptimizingDns || rtFlags.value.isRunningDnsSpy) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isAutoOptimizingDns = true, autoOptimizeNote = null) }
            try {
                val res = WhiteGameOptimizer.runDnsSpyScan(
                    probeDomain = "auth.riotgames.com",
                    verifySanctionTls = true,
                )
                val best = WhiteGameOptimizer.findBestGamingDns(res)
                val note = if (best != null) {
                    preferencesRepo.updateGamingSettings { it.copy(selectedDnsIp = best.resolver.ip) }
                    logRingBuffer.append("GamingDNS", LogLevel.INFO, "Auto-selected best Gaming DNS: ${best.resolver.nameEn} (${best.resolver.ip}) ${best.latencyMs}ms")
                    "Applied best DNS: ${best.resolver.nameEn} (${best.resolver.ip}) • ${best.latencyMs}ms"
                } else {
                    "No clean direct Gaming DNS unlocked TLS — enable DPI Desync or MASQUE UDP."
                }
                rtFlags.update {
                    it.copy(
                        dnsSpyResults = res,
                        autoOptimizeNote = note,
                    )
                }
            } finally {
                rtFlags.update { it.copy(isAutoOptimizingDns = false) }
            }
        }
    }

    fun runGameCatalogPing() {
        if (rtFlags.value.isProbingGames) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isProbingGames = true) }
            try {
                val (socksPort, dnsIp) = currentRouteParams()
                val res = WhiteGameOptimizer.probeGameCatalog(
                    activeSocksPort = socksPort,
                    selectedDnsIp = dnsIp,
                    sampleCount = 3,
                )
                rtFlags.update { it.copy(gameCatalogResults = res) }
            } finally {
                rtFlags.update { it.copy(isProbingGames = false) }
            }
        }
    }

    fun probeCustomGameTarget(rawTarget: String) {
        val cleaned = rawTarget.trim()
        if (cleaned.isEmpty() || rtFlags.value.isProbingCustomGame) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isProbingCustomGame = true) }
            try {
                val (socksPort, dnsIp) = currentRouteParams()
                val res = WhiteGameOptimizer.probeCustomGameHost(
                    rawHostPort = cleaned,
                    activeSocksPort = socksPort,
                    selectedDnsIp = dnsIp,
                    sampleCount = 5,
                )
                rtFlags.update { it.copy(customGamePingResult = res) }
            } finally {
                rtFlags.update { it.copy(isProbingCustomGame = false) }
            }
        }
    }

    fun verifyActiveGamingDns() {
        if (rtFlags.value.isVerifyingActiveDns) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isVerifyingActiveDns = true) }
            try {
                val (socksPort, dnsIp) = currentRouteParams()
                val report = WhiteGameOptimizer.verifyActiveGamingDns(
                    activeSocksPort = socksPort,
                    selectedDnsIp = dnsIp,
                )
                rtFlags.update { it.copy(activeDnsReport = report) }
            } finally {
                rtFlags.update { it.copy(isVerifyingActiveDns = false) }
            }
        }
    }

    fun checkStunNatType() {
        if (rtFlags.value.isCheckingNat) return
        viewModelScope.launch {
            rtFlags.update { it.copy(isCheckingNat = true) }
            try {
                val res = ir.pnifox.core.vpn.StunNatDetector.detect()
                rtFlags.update { it.copy(stunNatResult = res) }
            } finally {
                rtFlags.update { it.copy(isCheckingNat = false) }
            }
        }
    }

    fun exportLogs(): String = logRingBuffer.exportPlainText()
    fun clearLogs() = logRingBuffer.clear()
}
