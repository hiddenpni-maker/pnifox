package ir.pnifox.feature.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.TrafficSummary
import ir.pnifox.core.model.TrafficTimeframe
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.network.IranInternetRadarEngine
import ir.pnifox.core.network.IranRadarSnapshot
import ir.pnifox.core.vpn.RealSpeedTestEngine
import ir.pnifox.core.vpn.SpeedTestMode
import ir.pnifox.core.vpn.SpeedTestPhase
import ir.pnifox.core.vpn.SpeedTestRouteMode
import ir.pnifox.core.vpn.SpeedTestServer
import ir.pnifox.core.vpn.SpeedTestSnapshot
import ir.pnifox.core.vpn.VpnController
import ir.pnifox.core.vpn.VpnStateHolder
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class StatsUiState(
    val timeframe: TrafficTimeframe = TrafficTimeframe.SESSION,
    val summary: TrafficSummary = TrafficSummary(),
    val speedTest: SpeedTestSnapshot = SpeedTestSnapshot(),
    val speedTestHistory: List<SpeedTestSnapshot> = emptyList(),
    val iranRadar: IranRadarSnapshot = IranRadarSnapshot(),
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    private val dataRepo: PnifoxDataRepository,
    private val preferencesRepo: PreferencesRepository,
    private val vpnController: VpnController,
    private val stateHolder: VpnStateHolder,
) : ViewModel() {

    private val timeframe = MutableStateFlow(TrafficTimeframe.SESSION)
    private val speedTestFlow = MutableStateFlow(SpeedTestSnapshot())
    private val speedTestHistoryFlow = MutableStateFlow<List<SpeedTestSnapshot>>(emptyList())
    private val iranRadarFlow = MutableStateFlow(IranRadarSnapshot())
    private var speedTestJob: Job? = null
    private var radarJob: Job? = null

    val uiState: StateFlow<StatsUiState> = combine(
        timeframe,
        dataRepo.observeTrafficBuckets30Days(),
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
        speedTestFlow,
        speedTestHistoryFlow,
        iranRadarFlow,
    ) { values ->
        val tf = values[0] as TrafficTimeframe
        val base = values[1] as TrafficSummary
        val rxSpeed = values[2] as Long
        val txSpeed = values[3] as Long
        val sRx = values[4] as Long
        val sTx = values[5] as Long
        val st = values[6] as SpeedTestSnapshot
        @Suppress("UNCHECKED_CAST")
        val hist = values[7] as List<SpeedTestSnapshot>
        val radar = values[8] as IranRadarSnapshot
        StatsUiState(
            timeframe = tf,
            summary = base.copy(
                rxSpeedBps = rxSpeed,
                txSpeedBps = txSpeed,
                sessionRxBytes = sRx,
                sessionTxBytes = sTx,
            ),
            speedTest = st,
            speedTestHistory = hist,
            iranRadar = radar,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = StatsUiState(),
    )

    fun selectTimeframe(tf: TrafficTimeframe) {
        timeframe.value = tf
    }

    fun selectSpeedTestMode(mode: SpeedTestMode) {
        if (speedTestFlow.value.isRunning) return
        speedTestFlow.value = speedTestFlow.value.copy(mode = mode)
    }

    fun selectSpeedTestServer(server: SpeedTestServer) {
        if (speedTestFlow.value.isRunning) return
        speedTestFlow.value = speedTestFlow.value.copy(server = server)
    }

    fun viewHistorySnapshot(snapshot: SpeedTestSnapshot) {
        if (speedTestFlow.value.isRunning) return
        speedTestFlow.value = snapshot
    }

    fun clearSpeedTestHistory() {
        speedTestHistoryFlow.value = emptyList()
    }

    fun startOrStopSpeedTest() {
        if (speedTestFlow.value.isRunning) {
            speedTestJob?.cancel()
            speedTestFlow.value = speedTestFlow.value.copy(isRunning = false, phase = SpeedTestPhase.IDLE)
            return
        }
        val mode = speedTestFlow.value.mode
        val server = speedTestFlow.value.server
        val connected = stateHolder.tunnelState.value as? TunnelState.Connected
        speedTestFlow.value = speedTestFlow.value.copy(isRunning = true)
        speedTestJob = viewModelScope.launch {
            try {
                val app = runCatching { preferencesRepo.appSettingsFlow.first() }.getOrNull()
                val dns = runCatching { preferencesRepo.dnsSettingsFlow.first() }.getOrNull()
                val gaming = runCatching { preferencesRepo.gamingSettingsFlow.first() }.getOrNull()
                val isDnsOnly = connected != null && (
                    (connected.section == ActiveSectionEngine.DNS && dns?.engineType == DnsEngineType.DNS_CHANGER) ||
                        (connected.section == ActiveSectionEngine.GAMING && gaming?.mode == GamingMode.DNS_ANTI_SANCTION)
                    )
                val bypassDomestic = server == SpeedTestServer.IRAN_DOMESTIC && (app?.bypassIranEnabled == true)
                // Note: PniVpnService excludes pnifox itself from tun0, so VPN routing goes explicitly via SOCKS5.
                val socksPort = when {
                    connected == null || isDnsOnly || bypassDomestic -> null
                    else -> connected.localSocksPort.takeIf { it > 0 }
                }
                val routeMode = when {
                    connected == null -> SpeedTestRouteMode.DIRECT_ISP
                    isDnsOnly -> SpeedTestRouteMode.DNS_ONLY
                    bypassDomestic -> SpeedTestRouteMode.DIRECT_BYPASS_IRAN
                    socksPort != null -> SpeedTestRouteMode.TUNNEL_SOCKS5
                    else -> SpeedTestRouteMode.DIRECT_ISP
                }
                val result = RealSpeedTestEngine.runSpeedTest(
                    mode = mode,
                    activeSocksPort = socksPort,
                    server = server,
                    viaSystemVpn = false,
                    routeMode = routeMode,
                    onProgress = { snap -> if (isActive) speedTestFlow.value = snap },
                )
                if (result.phase == SpeedTestPhase.DONE) {
                    speedTestHistoryFlow.value = (listOf(result) + speedTestHistoryFlow.value).take(5)
                }
            } finally {
                if (speedTestJob === coroutineContext[kotlinx.coroutines.Job] && speedTestFlow.value.isRunning) {
                    speedTestFlow.value = speedTestFlow.value.copy(isRunning = false)
                }
            }
        }
    }

    fun refreshIranRadar() {
        if (iranRadarFlow.value.isScanning) return
        val connected = stateHolder.tunnelState.value as? TunnelState.Connected
        radarJob?.cancel()
        iranRadarFlow.value = iranRadarFlow.value.copy(isScanning = true)
        radarJob = viewModelScope.launch {
            try {
                val dns = runCatching { preferencesRepo.dnsSettingsFlow.first() }.getOrNull()
                val gaming = runCatching { preferencesRepo.gamingSettingsFlow.first() }.getOrNull()
                val isDnsOnly = connected != null && (
                    (connected.section == ActiveSectionEngine.DNS && dns?.engineType == DnsEngineType.DNS_CHANGER) ||
                        (connected.section == ActiveSectionEngine.GAMING && gaming?.mode == GamingMode.DNS_ANTI_SANCTION)
                    )
                val socksPort = if (connected == null || isDnsOnly) null else connected.localSocksPort.takeIf { it > 0 }
                val finalSnap = IranInternetRadarEngine.runFullScan(
                    activeSocksPort = socksPort,
                    onPartialUpdate = { partial ->
                        if (isActive) iranRadarFlow.value = partial
                    },
                )
                if (isActive) iranRadarFlow.value = finalSnap
            } finally {
                if (radarJob === coroutineContext[kotlinx.coroutines.Job] && iranRadarFlow.value.isScanning) {
                    iranRadarFlow.value = iranRadarFlow.value.copy(isScanning = false)
                }
            }
        }
    }

    fun resetAllStats() {
        viewModelScope.launch {
            stateHolder.resetSessionCounters()
            dataRepo.resetTrafficStats()
        }
    }
}
