package ir.pnifox.desktop.ui

import ir.pnifox.core.vpn.MhrConfigBuilder
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AetherIdentityTarget
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.AppUpdateInfo
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.DnsTunnelSettings
import ir.pnifox.core.model.TelegramProxyEntry
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.GamingSettings
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.MhrDefaultSniPool
import ir.pnifox.core.model.MhrMode
import ir.pnifox.core.model.MhrSettings
import ir.pnifox.core.model.MhrSniTestResult
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.ScenarioGoalId
import ir.pnifox.core.model.ScenarioProfile
import ir.pnifox.core.model.SubscriptionGroup
import ir.pnifox.core.model.TransportMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.model.UpdateCheckState
import ir.pnifox.core.model.UpdateDownloadState
import ir.pnifox.core.network.AppUpdateChecker
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.network.FirefoxAccountInfo
import ir.pnifox.core.network.FirefoxCoreSettings
import ir.pnifox.core.network.FirefoxLocationInfo
import ir.pnifox.core.network.FirefoxPanelClient
import ir.pnifox.core.network.FirefoxSignInState
import ir.pnifox.core.network.FirefoxStatusSnapshot
import ir.pnifox.core.network.MhrShareCodec
import ir.pnifox.core.network.PnifoxBackupBundle
import ir.pnifox.core.network.ShareLinkParser
import ir.pnifox.core.network.VersionComparator
import ir.pnifox.core.vpn.BlackoutDiagnosisSummary
import ir.pnifox.core.vpn.DnsE2EResult
import ir.pnifox.core.vpn.DnsE2EScanner
import ir.pnifox.core.vpn.DnsRangePresetId
import ir.pnifox.core.vpn.DnsScanGoal
import ir.pnifox.core.vpn.DnsScanProtocol
import ir.pnifox.core.vpn.EchBootstrapResolver
import ir.pnifox.core.vpn.JvmScanCandidateResult
import ir.pnifox.core.vpn.JvmScanProgress
import ir.pnifox.core.vpn.RealEndpointProbeResult
import ir.pnifox.core.vpn.LanNetworkHelper
import ir.pnifox.core.vpn.SlipnetLinkParser
import ir.pnifox.core.vpn.TelegramProxyToolkit
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.ControlStatusSnapshot
import ir.pnifox.core.vpn.PnifoxCoreControlClient
import ir.pnifox.core.vpn.RealDelaySocketProber
import ir.pnifox.core.vpn.ServerListMaintenance
import ir.pnifox.desktop.core.WindowsPrivilegeHelper
import ir.pnifox.desktop.core.WindowsSecurityHelper
import ir.pnifox.desktop.core.WindowsSubscriptionFetcher
import ir.pnifox.desktop.core.WindowsVpnController
import ir.pnifox.desktop.model.DesktopPersistedState
import ir.pnifox.desktop.model.DesktopTab
import ir.pnifox.desktop.model.WindowsBinaryStatus
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.storage.WindowsStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class DesktopFirefoxState(
    val daemonReady: Boolean = false,
    val isLoading: Boolean = false,
    val isPingingLocations: Boolean = false,
    val isSavingSettings: Boolean = false,
    val isSubmittingSignIn: Boolean = false,
    val status: FirefoxStatusSnapshot = FirefoxStatusSnapshot(),
    val accounts: List<FirefoxAccountInfo> = emptyList(),
    val locations: List<FirefoxLocationInfo> = emptyList(),
    val coreSettings: FirefoxCoreSettings = FirefoxCoreSettings(),
    val signIn: FirefoxSignInState? = null,
    val bannerMessage: String = "",
    val bannerIsError: Boolean = false,
)

data class DesktopUiState(
    val selectedTab: DesktopTab = DesktopTab.AETHER,
    val persisted: DesktopPersistedState = DesktopPersistedState(),
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val isAdmin: Boolean = false,
    val isMhrCaInstalled: Boolean = false,
    val isCaActionRunning: Boolean = false,
    val binaries: List<WindowsBinaryStatus> = emptyList(),
    val logs: List<LogEntry> = emptyList(),
    val statusBanner: String? = null,
    val isRegisteringWarp: Boolean = false,
    val isSyncingSubs: Boolean = false,
    val isTestingPing: Boolean = false,
    val isTestingAllServers: Boolean = false,
    val pingingProfileIds: Set<String> = emptySet(),
    val isScanning: Boolean = false,
    val scanProgressText: String = "",
    val scanResults: List<JvmScanCandidateResult> = emptyList(),
    val isProbingEndpoint: Boolean = false,
    val endpointProbeResult: RealEndpointProbeResult? = null,
    val isProbingDns: Boolean = false,
    val dnsProbeStatus: String = "",
    val sniTestResults: Map<String, MhrSniTestResult> = emptyMap(),
    val testingSniHost: String? = null,
    val isTestingAllSnis: Boolean = false,
    val isDetectingGoogleIp: Boolean = false,
    val lanIps: List<String> = emptyList(),
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val startupUpdateModal: AppUpdateInfo? = null,
    val dnsE2eResults: List<DnsE2EResult> = emptyList(),
    val isScanningDnsE2e: Boolean = false,
    val dnsE2eProgressText: String = "",
    val dnsBlackoutDiagnosis: BlackoutDiagnosisSummary? = null,
    val isProbingTelegramProxies: Boolean = false,
    val slipnetImportFeedback: String? = null,
    val gamingPingResults: Map<String, Int?> = emptyMap(),
    val isRunningDnsSpy: Boolean = false,
    val dnsSpyResults: List<ir.pnifox.core.vpn.DnsSpyProbeResult> = emptyList(),
    val isProbingGames: Boolean = false,
    val gameCatalogResults: List<ir.pnifox.core.vpn.GameLivePingResult> = emptyList(),
    val isVerifyingActiveDns: Boolean = false,
    val activeDnsReport: ir.pnifox.core.vpn.ActiveGamingDnsReport? = null,
    val isCheckingNat: Boolean = false,
    val stunNatResult: ir.pnifox.core.vpn.StunNatResult? = null,
    val isProbingCustomGame: Boolean = false,
    val customGamePingResult: ir.pnifox.core.vpn.GameLivePingResult? = null,
    val isAutoOptimizingDns: Boolean = false,
    val autoOptimizeNote: String? = null,
    val speedTest: ir.pnifox.core.vpn.SpeedTestSnapshot = ir.pnifox.core.vpn.SpeedTestSnapshot(),
    val speedTestHistory: List<ir.pnifox.core.vpn.SpeedTestSnapshot> = emptyList(),
    val iranRadar: ir.pnifox.core.network.IranRadarSnapshot = ir.pnifox.core.network.IranRadarSnapshot(),
    val isTestingGamingPings: Boolean = false,
    val isFetchingEch: Boolean = false,
    val firefox: DesktopFirefoxState = DesktopFirefoxState(),
    val pnifoxCoreDiagBusy: Boolean = false,
    val pnifoxCoreDiagKind: String = "",
    val pnifoxCoreDiagOutput: String = "",
    val pnifoxCoreStatus: ControlStatusSnapshot? = null,
    val pnifoxCoreStatusBusy: Boolean = false,
    val pnifoxCoreStatusError: String = "",
    val pnifoxCoreOverrideFeedback: String = "",
    val openRungRelays: List<ir.pnifox.core.model.OpenRungRelayInfo> = emptyList(),
    val isProbingOpenRung: Boolean = false,
    val openRungProbeError: String = "",
    val protonStatus: ir.pnifox.core.model.ProtonAccountStatus = ir.pnifox.core.model.ProtonAccountStatus(),
    val protonServers: List<ir.pnifox.core.model.ProtonServerInfo> = emptyList(),
    val isLoggingInProton: Boolean = false,
    val isRefreshingProton: Boolean = false,
    val protonLoginError: String = "",
    val tunnelBearEmail: String = "",
    val tunnelBearHasCredentials: Boolean = false,
    val tunnelBearServers: List<ir.pnifox.core.model.TunnelBearServerOption> = emptyList(),
    val tunnelBearBusy: Boolean = false,
    val tunnelBearMessage: String = "",
    val tunnelBearError: String = "",
    val appVersion: String = System.getProperty("jpackage.app-version")?.takeIf { it.isNotBlank() } ?: "3.3.5",
)

private data class RuntimeUiFlags(
    val selectedTab: DesktopTab = DesktopTab.AETHER,
    val statusBanner: String? = null,
    val isRegisteringWarp: Boolean = false,
    val isSyncingSubs: Boolean = false,
    val isCaActionRunning: Boolean = false,
    val isTestingPing: Boolean = false,
    val isTestingAllServers: Boolean = false,
    val pingingProfileIds: Set<String> = emptySet(),
    val isScanning: Boolean = false,
    val scanProgressText: String = "",
    val scanResults: List<JvmScanCandidateResult> = emptyList(),
    val isProbingEndpoint: Boolean = false,
    val endpointProbeResult: RealEndpointProbeResult? = null,
    val isProbingDns: Boolean = false,
    val dnsProbeStatus: String = "",
    val sniTestResults: Map<String, MhrSniTestResult> = emptyMap(),
    val testingSniHost: String? = null,
    val isTestingAllSnis: Boolean = false,
    val isDetectingGoogleIp: Boolean = false,
    val lanIps: List<String> = emptyList(),
    val updateState: UpdateCheckState = UpdateCheckState.Idle,
    val updateDownloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val startupUpdateModal: AppUpdateInfo? = null,
    val dnsE2eResults: List<DnsE2EResult> = emptyList(),
    val isScanningDnsE2e: Boolean = false,
    val dnsE2eProgressText: String = "",
    val dnsBlackoutDiagnosis: BlackoutDiagnosisSummary? = null,
    val isProbingTelegramProxies: Boolean = false,
    val slipnetImportFeedback: String? = null,
    val gamingPingResults: Map<String, Int?> = emptyMap(),
    val isTestingGamingPings: Boolean = false,
    val isRunningDnsSpy: Boolean = false,
    val dnsSpyResults: List<ir.pnifox.core.vpn.DnsSpyProbeResult> = emptyList(),
    val isProbingGames: Boolean = false,
    val gameCatalogResults: List<ir.pnifox.core.vpn.GameLivePingResult> = emptyList(),
    val isVerifyingActiveDns: Boolean = false,
    val activeDnsReport: ir.pnifox.core.vpn.ActiveGamingDnsReport? = null,
    val isCheckingNat: Boolean = false,
    val stunNatResult: ir.pnifox.core.vpn.StunNatResult? = null,
    val isProbingCustomGame: Boolean = false,
    val customGamePingResult: ir.pnifox.core.vpn.GameLivePingResult? = null,
    val isAutoOptimizingDns: Boolean = false,
    val autoOptimizeNote: String? = null,
    val speedTest: ir.pnifox.core.vpn.SpeedTestSnapshot = ir.pnifox.core.vpn.SpeedTestSnapshot(),
    val speedTestHistory: List<ir.pnifox.core.vpn.SpeedTestSnapshot> = emptyList(),
    val iranRadar: ir.pnifox.core.network.IranRadarSnapshot = ir.pnifox.core.network.IranRadarSnapshot(),
    val isFetchingEch: Boolean = false,
    val firefox: DesktopFirefoxState = DesktopFirefoxState(),
    val pnifoxCoreDiagBusy: Boolean = false,
    val pnifoxCoreDiagKind: String = "",
    val pnifoxCoreDiagOutput: String = "",
    val pnifoxCoreStatus: ControlStatusSnapshot? = null,
    val pnifoxCoreStatusBusy: Boolean = false,
    val pnifoxCoreStatusError: String = "",
    val pnifoxCoreOverrideFeedback: String = "",
    val openRungRelays: List<ir.pnifox.core.model.OpenRungRelayInfo> = emptyList(),
    val isProbingOpenRung: Boolean = false,
    val openRungProbeError: String = "",
    val protonStatus: ir.pnifox.core.model.ProtonAccountStatus = ir.pnifox.core.model.ProtonAccountStatus(),
    val protonServers: List<ir.pnifox.core.model.ProtonServerInfo> = emptyList(),
    val isLoggingInProton: Boolean = false,
    val isRefreshingProton: Boolean = false,
    val protonLoginError: String = "",
    val tunnelBearEmail: String = "",
    val tunnelBearHasCredentials: Boolean = false,
    val tunnelBearServers: List<ir.pnifox.core.model.TunnelBearServerOption> = emptyList(),
    val tunnelBearBusy: Boolean = false,
    val tunnelBearMessage: String = "",
    val tunnelBearError: String = "",
)

class DesktopStateHolder {
    val store = WindowsStore()
    val logs = LogRingBuffer()
    val controller = WindowsVpnController(store = store, logs = logs)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val httpClient = OkHttpClient.Builder().connectTimeout(12, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val subscriptionFetcher = WindowsSubscriptionFetcher(httpClient, logs)
    private val updateChecker = AppUpdateChecker()
    private val firefoxClient = FirefoxPanelClient(dataDirProvider = { controller.firefoxDataDir() })
    private var firefoxSignInPollJob: Job? = null

    private val flags = MutableStateFlow(RuntimeUiFlags(lanIps = LanNetworkHelper.detectLocalIpv4Addresses()))
    private var scanJob: Job? = null
    private var speedTestJob: Job? = null
    private var updateDownloadJob: Job? = null

    private val trafficFlow = combine(
        controller.rxSpeedBps,
        controller.txSpeedBps,
        controller.sessionRxBytes,
        controller.sessionTxBytes,
    ) { rx, tx, sRx, sTx -> listOf(rx, tx, sRx, sTx) }

    private val envFlow = combine(
        controller.isAdmin,
        controller.binaries,
        controller.isMhrCaInstalled,
    ) { admin, bins, caInstalled -> Triple(admin, bins, caInstalled) }

    val uiState: StateFlow<DesktopUiState> = combine(
        flags,
        store.stateFlow,
        controller.tunnelState,
        trafficFlow,
        envFlow,
        logs.logsFlow,
    ) { values ->
        val f = values[0] as RuntimeUiFlags
        val persisted = values[1] as DesktopPersistedState
        val tunnel = values[2] as TunnelState
        @Suppress("UNCHECKED_CAST")
        val traffic = values[3] as List<Long>
        @Suppress("UNCHECKED_CAST")
        val env = values[4] as Triple<Boolean, List<WindowsBinaryStatus>, Boolean>
        @Suppress("UNCHECKED_CAST")
        val logList = values[5] as List<LogEntry>

        DesktopUiState(
            selectedTab = f.selectedTab,
            persisted = persisted,
            tunnelState = tunnel,
            rxSpeedBps = traffic[0],
            txSpeedBps = traffic[1],
            sessionRxBytes = traffic[2],
            sessionTxBytes = traffic[3],
            isAdmin = env.first,
            binaries = env.second,
            isMhrCaInstalled = env.third,
            isCaActionRunning = f.isCaActionRunning,
            logs = logList,
            statusBanner = f.statusBanner,
            isRegisteringWarp = f.isRegisteringWarp,
            isSyncingSubs = f.isSyncingSubs,
            isTestingPing = f.isTestingPing,
            isTestingAllServers = f.isTestingAllServers,
            pingingProfileIds = f.pingingProfileIds,
            isScanning = f.isScanning,
            scanProgressText = f.scanProgressText,
            scanResults = f.scanResults,
            isProbingEndpoint = f.isProbingEndpoint,
            endpointProbeResult = f.endpointProbeResult,
            isProbingDns = f.isProbingDns,
            dnsProbeStatus = f.dnsProbeStatus,
            sniTestResults = f.sniTestResults,
            testingSniHost = f.testingSniHost,
            isTestingAllSnis = f.isTestingAllSnis,
            isDetectingGoogleIp = f.isDetectingGoogleIp,
            lanIps = f.lanIps,
            updateState = f.updateState,
            updateDownloadState = f.updateDownloadState,
            startupUpdateModal = f.startupUpdateModal,
            dnsE2eResults = f.dnsE2eResults,
            isScanningDnsE2e = f.isScanningDnsE2e,
            dnsE2eProgressText = f.dnsE2eProgressText,
            dnsBlackoutDiagnosis = f.dnsBlackoutDiagnosis,
            isProbingTelegramProxies = f.isProbingTelegramProxies,
            slipnetImportFeedback = f.slipnetImportFeedback,
            gamingPingResults = f.gamingPingResults,
            isRunningDnsSpy = f.isRunningDnsSpy,
            dnsSpyResults = f.dnsSpyResults,
            isProbingGames = f.isProbingGames,
            gameCatalogResults = f.gameCatalogResults,
            isVerifyingActiveDns = f.isVerifyingActiveDns,
            activeDnsReport = f.activeDnsReport,
            isCheckingNat = f.isCheckingNat,
            stunNatResult = f.stunNatResult,
            isProbingCustomGame = f.isProbingCustomGame,
            customGamePingResult = f.customGamePingResult,
            isAutoOptimizingDns = f.isAutoOptimizingDns,
            autoOptimizeNote = f.autoOptimizeNote,
            speedTest = f.speedTest,
            speedTestHistory = f.speedTestHistory,
            iranRadar = f.iranRadar,
            isTestingGamingPings = f.isTestingGamingPings,
            isFetchingEch = f.isFetchingEch,
            firefox = f.firefox,
            pnifoxCoreDiagBusy = f.pnifoxCoreDiagBusy,
            pnifoxCoreDiagKind = f.pnifoxCoreDiagKind,
            pnifoxCoreDiagOutput = f.pnifoxCoreDiagOutput,
            pnifoxCoreStatus = f.pnifoxCoreStatus,
            pnifoxCoreStatusBusy = f.pnifoxCoreStatusBusy,
            pnifoxCoreStatusError = f.pnifoxCoreStatusError,
            pnifoxCoreOverrideFeedback = f.pnifoxCoreOverrideFeedback,
            openRungRelays = f.openRungRelays,
            isProbingOpenRung = f.isProbingOpenRung,
            openRungProbeError = f.openRungProbeError,
            protonStatus = f.protonStatus,
            protonServers = f.protonServers,
            isLoggingInProton = f.isLoggingInProton,
            isRefreshingProton = f.isRefreshingProton,
            protonLoginError = f.protonLoginError,
            tunnelBearEmail = f.tunnelBearEmail,
            tunnelBearHasCredentials = f.tunnelBearHasCredentials,
            tunnelBearServers = f.tunnelBearServers,
            tunnelBearBusy = f.tunnelBearBusy,
            tunnelBearMessage = f.tunnelBearMessage,
            tunnelBearError = f.tunnelBearError,
        )
    }.stateIn(scope, SharingStarted.Eagerly, DesktopUiState())

    init {
        scope.launch {
            val updatesDir = File(store.dataDir, "updates")
            if (updatesDir.exists() && updatesDir.isDirectory) {
                updatesDir.listFiles()?.forEach { f ->
                    if (f.isFile && VersionComparator.isStaleCachedInstaller(f.name, uiState.value.appVersion)) {
                        runCatching { f.delete() }
                    }
                }
            }
        }
        if (store.stateFlow.value.appSettings.autoCheckUpdates) {
            scope.launch {
                val res = updateChecker.checkLatestRelease(uiState.value.appVersion)
                flags.value = flags.value.copy(updateState = res)
                if (res is UpdateCheckState.UpdateAvailable &&
                    res.info.latestTag != store.stateFlow.value.appSettings.lastDismissedUpdateTag
                ) {
                    flags.value = flags.value.copy(startupUpdateModal = res.info)
                }
            }
        }
    }

    fun selectTab(tab: DesktopTab) {
        flags.value = flags.value.copy(selectedTab = tab)
    }

    private var bannerAutoDismissJob: Job? = null

    fun dismissBanner() {
        bannerAutoDismissJob?.cancel()
        bannerAutoDismissJob = null
        flags.update { it.copy(statusBanner = null) }
    }

    fun applyRecoveryAction(action: ir.pnifox.core.model.RecoveryAction) {
        when (action) {
            ir.pnifox.core.model.RecoveryAction.RESCAN_FRESH_ENDPOINT -> {
                store.updateAetherSettings {
                    it.copy(endpointIp = "", lastScannedEndpointIp = "", scanForEndpoint = true)
                }
                controller.startConnection(ActiveSectionEngine.AETHER)
            }
            ir.pnifox.core.model.RecoveryAction.ENABLE_FRAGMENT -> {
                store.updateAetherSettings { it.copy(fragmentEnabled = true) }
                controller.startConnection(ActiveSectionEngine.AETHER)
            }
            ir.pnifox.core.model.RecoveryAction.SWITCH_AKAMAI_CDN -> {
                store.updateAppSettings {
                    it.copy(
                        activePreset = OneTapPreset.PSIPHON_AKAMAI_CDN,
                        exitNode = ExitNode.PSIPHON,
                    )
                }
                store.updateAetherSettings {
                    it.copy(
                        psiphonEnabled = true,
                        torEnabled = false,
                        psiphonMode = ir.pnifox.core.model.PsiphonChainMode.STANDALONE_CDN,
                    )
                }
                controller.startConnection(ActiveSectionEngine.AETHER)
            }
            ir.pnifox.core.model.RecoveryAction.SWITCH_DIRECT_WARP -> {
                store.updateAppSettings {
                    it.copy(
                        activePreset = OneTapPreset.WARP_FAST_MASQUE_H2,
                        exitNode = ExitNode.DEFAULT,
                    )
                }
                store.updateAetherSettings {
                    it.copy(
                        protocol = ir.pnifox.core.model.AetherProtocol.MASQUE,
                        masqueTransport = MasqueTransport.HTTP3,
                        noizeProfile = ir.pnifox.core.model.AetherNoizeProfile.FIREWALL,
                        psiphonEnabled = false,
                        torEnabled = false,
                    )
                }
                controller.startConnection(ActiveSectionEngine.AETHER)
            }
            ir.pnifox.core.model.RecoveryAction.SWITCH_WARP_PSIPHON -> {
                store.updateAppSettings {
                    it.copy(
                        activePreset = OneTapPreset.WARP_TO_PSIPHON,
                        exitNode = ExitNode.PSIPHON,
                    )
                }
                store.updateAetherSettings {
                    it.copy(
                        protocol = ir.pnifox.core.model.AetherProtocol.MASQUE,
                        masqueTransport = MasqueTransport.HTTP3,
                        noizeProfile = ir.pnifox.core.model.AetherNoizeProfile.FIREWALL,
                        psiphonEnabled = true,
                        torEnabled = false,
                        psiphonMode = ir.pnifox.core.model.PsiphonChainMode.WARP_TO_PSIPHON,
                    )
                }
                controller.startConnection(ActiveSectionEngine.AETHER)
            }
            ir.pnifox.core.model.RecoveryAction.OPEN_CLOUDFLARE_SCANNER -> selectTab(DesktopTab.SCANNER)
            ir.pnifox.core.model.RecoveryAction.TRY_DNS_TUNNEL -> selectTab(DesktopTab.DNS)
            ir.pnifox.core.model.RecoveryAction.RENEW_WARP_KEYS -> {
                controller.resetAetherIdentities()
                store.updateAetherSettings { it.copy(endpointIp = "", lastScannedEndpointIp = "", scanForEndpoint = true) }
                controller.startConnection(ActiveSectionEngine.AETHER)
            }
            ir.pnifox.core.model.RecoveryAction.OPEN_LOGS -> {
                setBanner("Live logs are visible in the bottom panel.")
            }
        }
    }

    fun setBanner(msg: String) {
        bannerAutoDismissJob?.cancel()
        flags.update { it.copy(statusBanner = msg) }
        if (msg.isNotBlank()) {
            bannerAutoDismissJob = scope.launch {
                kotlinx.coroutines.delay(6_000L)
                flags.update { cur ->
                    if (cur.statusBanner == msg) cur.copy(statusBanner = null) else cur
                }
            }
        }
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) = store.updateAppSettings(transform)
    fun updateAether(transform: (AetherSettings) -> AetherSettings) = store.updateAetherSettings(transform)
    fun updateDns(transform: (DnsTunnelSettings) -> DnsTunnelSettings) = store.updateDnsSettings(transform)
    fun updateMhr(transform: (MhrSettings) -> MhrSettings) = store.updateMhrSettings(transform)
    fun updateGaming(transform: (GamingSettings) -> GamingSettings) = store.updateGamingSettings(transform)
    fun setWindowsTunnelMode(mode: WindowsTunnelMode) = store.setWindowsTunnelMode(mode)

    fun switchWindowsTunnelModeQuick(mode: WindowsTunnelMode) {
        if (mode == WindowsTunnelMode.TUN_WINTUN && !controller.isAdmin.value) {
            relaunchAsAdmin(onBeforeExit = { store.setWindowsTunnelMode(mode) })
            return
        }
        val wasConnected = controller.tunnelState.value is TunnelState.Connected
        store.setWindowsTunnelMode(mode)
        if (wasConnected) {
            scope.launch { controller.reconnectActive() }
        }
    }

    fun connectViaSystemProxyFallback(section: ActiveSectionEngine) {
        store.setWindowsTunnelMode(WindowsTunnelMode.SYSTEM_PROXY)
        scope.launch { controller.startConnection(section) }
    }

    fun enableTunAndReconnect(section: ActiveSectionEngine) {
        if (!controller.isAdmin.value) {
            relaunchAsAdmin(onBeforeExit = { store.setWindowsTunnelMode(WindowsTunnelMode.TUN_WINTUN) })
        } else {
            store.setWindowsTunnelMode(WindowsTunnelMode.TUN_WINTUN)
            scope.launch { controller.reconnectActive() }
        }
    }

    fun dismissTunSuggestion() {
        store.setTunPromptDismissed(true)
    }

    fun applyScenario(profile: ScenarioProfile, autoConnect: Boolean) {
        store.setSelectedScenario(profile.id)
        store.updateAppSettings {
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
        store.updateAetherSettings {
            it.copy(
                protocol = profile.recommendedAetherProtocol,
                masqueTransport = MasqueTransport.HTTP3,
                psiphonEnabled = profile.recommendedPsiphon,
                psiphonMode = profile.recommendedPsiphonMode ?: it.psiphonMode,
                psiphonCdnSets = if (profile.recommendedPsiphonMode == PsiphonChainMode.STANDALONE_CDN && it.psiphonCdnSets.isBlank()) {
                    "psiphon-akamai"
                } else {
                    it.psiphonCdnSets
                },
                torEnabled = profile.recommendedTor,
                noizeProfile = profile.recommendedNoiseProfile,
                echEnabled = profile.recommendedEch,
                quicV2Enabled = profile.recommendedQuicV2,
            )
        }
        store.updateGamingSettings {
            it.copy(mode = profile.recommendedGamingMode, preferQuicV2H3 = profile.recommendedQuicV2)
        }
        store.updateDnsSettings {
            it.copy(engineType = profile.recommendedDnsEngine)
        }
        val targetTab = when (profile.recommendedSection) {
            ActiveSectionEngine.AETHER -> DesktopTab.AETHER
            ActiveSectionEngine.GAMING -> DesktopTab.GAMING
            ActiveSectionEngine.SERVER -> DesktopTab.SERVERS
            ActiveSectionEngine.MHR -> DesktopTab.MHR
            ActiveSectionEngine.FIREFOX_VPN -> DesktopTab.FIREFOX_VPN
            ActiveSectionEngine.PNIFOX_CORE -> DesktopTab.PNIFOX_CORE
            ActiveSectionEngine.OPENRUNG -> DesktopTab.OPENRUNG
            ActiveSectionEngine.PROTON -> DesktopTab.PROTON
            ActiveSectionEngine.TUNNELBEAR -> DesktopTab.TUNNELBEAR
            ActiveSectionEngine.DNS -> DesktopTab.DNS
        }
        selectTab(targetTab)
        if (profile.id == ScenarioGoalId.VOICE_CALL_UDP && store.stateFlow.value.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY) {
            store.setWindowsTunnelMode(WindowsTunnelMode.TUN_WINTUN)
        }
        val tunTip = if (profile.preferTunOnDesktop && store.stateFlow.value.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY) {
            " (Tip: Enable TUN Mode for PC games / non-proxy apps)"
        } else {
            ""
        }
        setBanner("Scenario '${profile.id.titleEn}' applied.$tunTip")
        if (autoConnect) {
            scope.launch { controller.startConnection(profile.recommendedSection) }
        }
    }

    fun runDnsE2EScan(
        extraCsv: String = "",
        rangePreset: DnsRangePresetId = DnsRangePresetId.RECOMMENDED_ALL,
        scanGoal: DnsScanGoal? = null,
        protocol: DnsScanProtocol = DnsScanProtocol.UDP_53,
        customProbeDomain: String = "",
    ) {
        if (flags.value.isScanningDnsE2e) return
        scope.launch {
            val dns = store.stateFlow.value.dnsSettings
            val effectiveGoal = scanGoal ?: if (dns.engineType == DnsEngineType.DNS_CHANGER) {
                DnsScanGoal.ANTI_SANCTION_UNBLOCK
            } else {
                DnsScanGoal.BLACKOUT_NS_LEAK
            }
            flags.update {
                it.copy(
                    isScanningDnsE2e = true,
                    dnsE2eProgressText = "Scanning ${rangePreset.labelEn} (${protocol.labelEn})...",
                )
            }
            try {
                val results = controller.scanDnsE2EPro(
                    rangePreset = rangePreset,
                    scanGoal = effectiveGoal,
                    protocol = protocol,
                    extraCsv = extraCsv,
                    customProbeDomain = customProbeDomain,
                ) { done, total ->
                    flags.update { it.copy(dnsE2eProgressText = "Scanned $done/$total (${protocol.labelEn})...") }
                }
                val clean = results.count { it.isReachable && !it.isPoisoned }
                val poisoned = results.count { it.isPoisoned }
                val diagnosis = DnsE2EScanner.diagnoseBlackout(
                    results = results,
                    hasCustomTunnel = dns.nameserver.isNotBlank() && dns.publicKeyHex.isNotBlank(),
                )
                flags.update {
                    it.copy(
                        dnsE2eResults = results,
                        dnsBlackoutDiagnosis = diagnosis,
                        dnsE2eProgressText = "Done: $clean clean, $poisoned poisoned (${results.size} tested)",
                    )
                }
            } finally {
                flags.update { it.copy(isScanningDnsE2e = false) }
            }
        }
    }

    fun applyScannedDnsResolver(
        ipOrUrl: String,
        protocol: DnsScanProtocol = DnsScanProtocol.UDP_53,
        asSecondary: Boolean = false,
    ) {
        val currentEngine = store.stateFlow.value.dnsSettings.engineType
        val formatted = when (protocol) {
            DnsScanProtocol.UDP_53 -> if (ipOrUrl.contains(':')) ipOrUrl else "$ipOrUrl:53"
            DnsScanProtocol.DOH_HTTPS -> if (ipOrUrl.startsWith("http", ignoreCase = true)) ipOrUrl else "https://$ipOrUrl/dns-query"
            DnsScanProtocol.DOT_853 -> {
                val base = ipOrUrl.removePrefix("tls://")
                if (base.contains(':')) "tls://$base" else "tls://$base:853"
            }
        }
        val targetMode = when (protocol) {
            DnsScanProtocol.UDP_53 -> DnsTunnelMode.UDP
            DnsScanProtocol.DOH_HTTPS -> DnsTunnelMode.DOH
            DnsScanProtocol.DOT_853 -> DnsTunnelMode.DOT
        }
        val matchedId = IranPresetsCatalog.findMatchingDnsPreset(formatted)?.id.orEmpty()
        updateDns {
            if (asSecondary) {
                it.copy(secondaryResolverAddress = formatted)
            } else {
                it.copy(
                    mode = targetMode,
                    selectedPresetId = matchedId,
                    resolverAddress = formatted,
                    secondaryResolverAddress = DnsE2EScanner.pairedSecondaryFor(formatted).ifBlank { it.secondaryResolverAddress },
                )
            }
        }
        if (!asSecondary && currentEngine == DnsEngineType.DNS_CHANGER && protocol == DnsScanProtocol.UDP_53) {
            updateGaming { it.copy(selectedDnsIp = IranPresetsCatalog.sanitizeGamingDnsIp(ipOrUrl)) }
        }
        setBanner(if (asSecondary) "Set backup DNS: $formatted" else "Applied clean DNS: $formatted")
    }

    fun importSlipnetLink(rawLink: String, isFa: Boolean) {
        val parsed = SlipnetLinkParser.parse(rawLink)
        parsed.fold(
            onSuccess = { cfg ->
                updateDns {
                    it.copy(
                        engineType = DnsEngineType.CUSTOM_DNSTT,
                        mode = cfg.tunnelMode,
                        resolverAddress = cfg.resolverAddress,
                        secondaryResolverAddress = DnsE2EScanner.pairedSecondaryFor(cfg.resolverAddress),
                        nameserver = cfg.nameserver,
                        publicKeyHex = cfg.publicKeyHex,
                        innerProtocol = cfg.innerProtocol,
                        sshUsername = cfg.sshUsername,
                        sshPassword = cfg.sshPassword,
                    )
                }
                val msg = if (isFa) "${cfg.name}: ${cfg.noteFa}" else "${cfg.name}: ${cfg.noteEn}"
                logs.append("SlipNet", LogLevel.INFO, "Imported ${cfg.protocolKind} ns=${cfg.nameserver}")
                flags.value = flags.value.copy(slipnetImportFeedback = msg)
                setBanner(msg)
            },
            onFailure = { err ->
                val msg = if (isFa) "خطا در خواندن لینک: ${err.message}" else "Import failed: ${err.message}"
                flags.value = flags.value.copy(slipnetImportFeedback = msg)
            },
        )
    }

    fun importTelegramProxies(rawText: String, probeImmediately: Boolean = true) {
        val parsed = TelegramProxyToolkit.parseProxies(rawText)
        if (parsed.isEmpty()) {
            setBanner("No valid tg://proxy or t.me/proxy link found.")
            return
        }
        updateDns { dns ->
            val merged = (parsed + dns.telegramProxies)
                .distinctBy { "${it.server}:${it.port}:${it.secret}" }
            dns.copy(telegramProxies = merged)
        }
        if (probeImmediately) {
            probeAllTelegramProxies()
        }
    }

    fun probeAllTelegramProxies() {
        val list = store.stateFlow.value.dnsSettings.telegramProxies
        if (list.isEmpty() || flags.value.isProbingTelegramProxies) return
        scope.launch {
            flags.update { it.copy(isProbingTelegramProxies = true) }
            try {
                val probed = list.map { entry -> TelegramProxyToolkit.probeProxy(entry) }
                    .sortedWith(
                        compareBy<TelegramProxyEntry>(
                            { it.isReachable != true },
                            { it.lastPingMs ?: Int.MAX_VALUE },
                        ),
                    )
                updateDns { dns -> dns.copy(telegramProxies = probed) }
            } finally {
                flags.update { it.copy(isProbingTelegramProxies = false) }
            }
        }
    }

    fun deleteTelegramProxy(id: String) {
        updateDns { dns -> dns.copy(telegramProxies = dns.telegramProxies.filterNot { it.id == id }) }
    }

    fun openTelegramUri(uri: String) {
        WindowsSecurityHelper.openExternalUrl(uri).onFailure { err ->
            setBanner("Open Telegram URI failed: ${err.message}")
        }
    }

    fun testGamingPings() {
        if (flags.value.isTestingGamingPings) return
        scope.launch {
            flags.update { it.copy(isTestingGamingPings = true) }
            try {
                val targets = IranPresetsCatalog.gameDnsPresets.map { it.address }
                val results = ir.pnifox.core.vpn.WhiteGameOptimizer.pingPresetResolvers(
                    addresses = targets,
                    probeDomain = "auth.riotgames.com",
                )
                flags.update { it.copy(gamingPingResults = results) }
            } finally {
                flags.update { it.copy(isTestingGamingPings = false) }
            }
        }
    }

    fun fetchEchConfigNow(domain: String = "cloudflare-ech.com") {
        if (flags.value.isFetchingEch) return
        scope.launch {
            flags.update { it.copy(isFetchingEch = true) }
            try {
                val echDns = store.stateFlow.value.aetherSettings.echDns
                val res = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    EchBootstrapResolver.resolveEchConfig(domain, echDns) { msg ->
                        logs.append("ECH", LogLevel.INFO, msg)
                    }
                }
                if (res != null) {
                    store.updateAetherSettings { it.copy(echEnabled = true, echBase64Override = res.echConfigBase64) }
                    setBanner("Smart ECH Bootstrap succeeded via ${res.sourceLabel} (${res.resolvedDomain})")
                } else {
                    setBanner("ECH Bootstrap could not reach DoH/DoT/UDP 53; Aether will use --ech auto.")
                }
            } finally {
                flags.update { it.copy(isFetchingEch = false) }
            }
        }
    }

    fun clearAppliedEndpointIp() {
        store.updateAetherSettings { it.copy(endpointIp = "", scanForEndpoint = true) }
        setBanner(if (store.stateFlow.value.appSettings.language == ir.pnifox.core.model.AppLanguage.PERSIAN) "آی‌پی دستی WARP پاک شد (اسکن خودکار فعال)" else "Cleared applied WARP endpoint IP (Auto-Scan active)")
    }

    fun clearAppliedCdnIps() {
        store.updateAetherSettings {
            it.copy(
                psiphonCdnFrontingIps = "",
                lastWorkingCdnIps = "",
                lastWorkingCdnSni = "",
                lastWorkingCdnSet = "",
            )
        }
        setBanner("Cleared applied Akamai / CDN IPs.")
    }

    fun clearAllAppliedIps() {
        store.updateAetherSettings {
            it.copy(
                endpointIp = "",
                scanForEndpoint = true,
                psiphonCdnFrontingIps = "",
                lastWorkingCdnIps = "",
                lastWorkingCdnSni = "",
                lastWorkingCdnSet = "",
            )
        }
        setBanner(if (store.stateFlow.value.appSettings.language == ir.pnifox.core.model.AppLanguage.PERSIAN) "همهٔ آی‌پی‌های دستی پاک شدند" else "Cleared all applied IPs")
    }

    fun toggleConnect(section: ActiveSectionEngine) {
        if (section == ActiveSectionEngine.FIREFOX_VPN) {
            updateFirefox { it.copy(bannerMessage = "", bannerIsError = false) }
        }
        scope.launch {
            controller.connectOrToggle(section)
            if (section == ActiveSectionEngine.FIREFOX_VPN && controller.tunnelState.value is TunnelState.Connected) {
                kotlinx.coroutines.delay(1500L)
                if (controller.tunnelState.value is TunnelState.Connected) {
                    refreshFirefoxInternal()
                }
            }
        }
    }

    fun reconnectActive() {
        scope.launch { controller.reconnectActive() }
    }

    fun rescanAndReconnectAether() {
        store.updateAetherSettings {
            it.copy(
                endpointIp = "",
                lastScannedEndpointIp = "",
                scanForEndpoint = true,
                scanMode = ir.pnifox.core.model.AetherScanMode.TURBO,
            )
        }
        setBanner("Scanning WARP subnets...")
        scope.launch {
            controller.reconnectSection(
                section = ActiveSectionEngine.AETHER,
                fastScan = true,
                forceFreshScan = true,
            )
        }
    }

    fun testActiveRealPing() {
        if (flags.value.isTestingPing) return
        scope.launch {
            flags.update { it.copy(isTestingPing = true) }
            try {
                controller.refreshActiveRealDelay()
            } finally {
                flags.update { it.copy(isTestingPing = false) }
            }
        }
    }

    fun registerAetherKeys(target: AetherIdentityTarget = AetherIdentityTarget.ALL) {
        if (flags.value.isRegisteringWarp) return
        scope.launch {
            flags.update { it.copy(isRegisteringWarp = true, statusBanner = "Registering WARP identity via Aether...") }
            controller.registerAetherKeys(target)
                .onSuccess {
                    flags.update { it.copy(isRegisteringWarp = false, statusBanner = "WARP account registered successfully ✓") }
                }
                .onFailure { err ->
                    flags.update { it.copy(isRegisteringWarp = false, statusBanner = "WARP registration failed: ${err.message}") }
                }
        }
    }

    fun clearAetherCache() {
        controller.clearAetherCache()
            .onSuccess { setBanner("Cleared AETHER Psiphon & Tor caches.") }
            .onFailure { setBanner("Cache cleanup error: ${it.message}") }
    }

    fun runPnifoxCoreAutopilot() {
        if (flags.value.pnifoxCoreDiagBusy) return
        scope.launch {
            flags.update { it.copy(pnifoxCoreDiagBusy = true, pnifoxCoreDiagKind = "autopilot", pnifoxCoreDiagOutput = "") }
            val res = controller.runPnifoxCoreOneShot(listOf("--mode", "autopilot"), timeoutMs = 12_000L)
            flags.update {
                it.copy(
                    pnifoxCoreDiagBusy = false,
                    pnifoxCoreDiagKind = "",
                    pnifoxCoreDiagOutput = res.getOrElse { err -> err.message ?: "Auto-Pilot failed" },
                )
            }
        }
    }

    fun runPnifoxCoreScan() {
        if (flags.value.pnifoxCoreDiagBusy) return
        scope.launch {
            flags.update { it.copy(pnifoxCoreDiagBusy = true, pnifoxCoreDiagKind = "scan", pnifoxCoreDiagOutput = "") }
            val res = controller.runPnifoxCoreScanOnce()
            flags.update {
                it.copy(
                    pnifoxCoreDiagBusy = false,
                    pnifoxCoreDiagKind = "",
                    pnifoxCoreDiagOutput = res.getOrElse { err -> err.message ?: "Scan failed" },
                )
            }
        }
    }

    fun refreshPnifoxCoreStatus() {
        if (flags.value.pnifoxCoreStatusBusy) return
        scope.launch {
            flags.update { it.copy(pnifoxCoreStatusBusy = true, pnifoxCoreStatusError = "") }
            val res = PnifoxCoreControlClient.fetchStatus()
            flags.update { cur ->
                res.fold(
                    onSuccess = { snap -> cur.copy(pnifoxCoreStatusBusy = false, pnifoxCoreStatus = snap, pnifoxCoreStatusError = "") },
                    onFailure = { err -> cur.copy(pnifoxCoreStatusBusy = false, pnifoxCoreStatusError = err.message ?: "Status refresh failed") },
                )
            }
        }
    }

    fun switchPnifoxServiceNextExit(serviceId: String, ttlMin: Int = 120) {
        if (flags.value.pnifoxCoreStatusBusy) return
        scope.launch {
            flags.update { it.copy(pnifoxCoreStatusBusy = true, pnifoxCoreOverrideFeedback = "") }
            val res = PnifoxCoreControlClient.cycleNextExit(serviceId = serviceId, ttlMin = ttlMin)
            val refreshed = PnifoxCoreControlClient.fetchStatus().getOrNull()
            flags.update { cur ->
                res.fold(
                    onSuccess = { ov ->
                        cur.copy(
                            pnifoxCoreStatusBusy = false,
                            pnifoxCoreStatus = refreshed ?: cur.pnifoxCoreStatus,
                            pnifoxCoreOverrideFeedback = "${PnifoxCoreControlClient.serviceDisplayName(ov.service, persian = false)} → ${PnifoxCoreControlClient.exitDisplayName(ov.pinnedExit)} (${ov.ttlMin}m)",
                        )
                    },
                    onFailure = { err ->
                        cur.copy(
                            pnifoxCoreStatusBusy = false,
                            pnifoxCoreStatus = refreshed ?: cur.pnifoxCoreStatus,
                            pnifoxCoreOverrideFeedback = err.message ?: "Override failed",
                        )
                    },
                )
            }
        }
    }

    fun resetAetherKeys() {
        scope.launch {
            if (controller.tunnelState.value !is TunnelState.Disconnected) {
                controller.disconnect()
            }
            controller.resetAetherIdentities()
                .onSuccess {
                    store.updateAetherSettings {
                        it.copy(
                            masqueAccountRegistered = false,
                            wgAccountRegistered = false,
                            goolAccountRegistered = false,
                            lastScannedEndpointIp = "",
                        )
                    }
                    val isFa = store.stateFlow.value.appSettings.language == ir.pnifox.core.model.AppLanguage.PERSIAN
                    setBanner(
                        if (isFa) "کلیدهای WARP / MASQUE ریست شدند — در اتصال بعدی کلید تازه ساخته می‌شود."
                        else "WARP / MASQUE keys reset — a fresh key will be registered on next connect.",
                    )
                }
                .onFailure { setBanner("Key reset error: ${it.message}") }
        }
    }

    fun importServerConfigs(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            setBanner("Paste config URI, Base64, JSON, YAML, or https:// subscription link.")
            return
        }
        if (trimmed.startsWith("pnifox://backup/", ignoreCase = true) ||
            (trimmed.startsWith("{") && trimmed.contains("\"profiles\""))
        ) {
            importBackup(trimmed)
            return
        }
        val parsed = ShareLinkParser.parseBatch(trimmed)
        if (parsed.isNotEmpty()) {
            store.saveProfiles(parsed)
            if (store.stateFlow.value.appSettings.activeProfileId == null) {
                store.updateAppSettings { it.copy(activeProfileId = parsed.first().id) }
            }
            setBanner("Imported ${parsed.size} server profile(s).")
            return
        }

        val backupRes = ConfigBackupCodec.parseBackup(trimmed)
        if (backupRes.isSuccess) {
            applyBackupBundle(backupRes.getOrThrow())
            return
        }

        // If user pasted subscription URL(s) in the Import box, automatically subscribe & sync!
        val urls = trimmed.lineSequence()
            .map { it.trim() }
            .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
            .toList()
        if (urls.isNotEmpty()) {
            urls.forEachIndexed { idx, u ->
                addSubscription("Sub ${store.stateFlow.value.subscriptions.size + idx + 1}", u)
            }
            return
        }

        setBanner("No valid URI, Base64, YAML, pnifox://backup token, or Xray/Sing-box/MASQUE JSON found.")
    }

    fun exportBackupBundle(): PnifoxBackupBundle {
        val state = store.stateFlow.value
        val app = state.appSettings
        return PnifoxBackupBundle(
            profiles = state.profiles,
            subscriptions = state.subscriptions,
            customDirectRules = app.customDirectRules,
            customBlockRules = app.customBlockRules,
            localDns = app.localDns,
            antiSanctionDns = app.antiSanctionDns,
            bypassIranEnabled = app.bypassIranEnabled,
            bypassPrivateLanEnabled = app.bypassPrivateLanEnabled,
            blockAdsEnabled = app.blockAdsEnabled,
        )
    }

    fun exportBackupJson(): String = ConfigBackupCodec.exportJson(exportBackupBundle())

    fun exportBackupQrToken(): String = ConfigBackupCodec.exportShareToken(exportBackupBundle())

    fun importBackup(rawText: String): Result<PnifoxBackupBundle> {
        val parsed = ConfigBackupCodec.parseBackup(rawText)
        parsed.onSuccess { bundle ->
            applyBackupBundle(bundle)
        }.onFailure { err ->
            setBanner("خطا در بازیابی بکاپ: ${err.message ?: "داده نامعتبر"}")
        }
        return parsed
    }

    private fun applyBackupBundle(bundle: PnifoxBackupBundle) {
        if (bundle.profiles.isNotEmpty()) {
            store.saveProfiles(bundle.profiles)
        }
        bundle.subscriptions.forEach { store.saveSubscription(it) }
        store.updateAppSettings { cur ->
            cur.copy(
                activeProfileId = cur.activeProfileId ?: bundle.profiles.firstOrNull()?.id,
                customDirectRules = bundle.customDirectRules.ifBlank { cur.customDirectRules },
                customBlockRules = bundle.customBlockRules.ifBlank { cur.customBlockRules },
                localDns = bundle.localDns.ifBlank { cur.localDns },
                antiSanctionDns = bundle.antiSanctionDns.ifBlank { cur.antiSanctionDns },
                bypassIranEnabled = bundle.bypassIranEnabled,
                bypassPrivateLanEnabled = bundle.bypassPrivateLanEnabled,
                blockAdsEnabled = bundle.blockAdsEnabled,
            )
        }
        val msg = "بکاپ بازیابی شد: ${bundle.profiles.size} سرور و ${bundle.subscriptions.size} اشتراک ✓"
        logs.append("Backup", LogLevel.INFO, msg)
        setBanner(msg)
    }

    fun addSubscription(name: String, url: String) {
        val clean = url.trim()
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            setBanner("Subscription URL must start with http:// or https://")
            return
        }
        scope.launch {
            val existing = store.stateFlow.value.subscriptions.firstOrNull { it.url.equals(clean, ignoreCase = true) }
            val sub = existing ?: SubscriptionGroup(
                id = UUID.randomUUID().toString(),
                name = name.trim().ifBlank { "Subscription ${store.stateFlow.value.subscriptions.size + 1}" },
                url = clean,
                lastUpdatedEpochMs = System.currentTimeMillis(),
            )
            store.saveSubscription(sub)
            flags.value = flags.value.copy(isSyncingSubs = true, statusBanner = "Fetching '${sub.name}'...")
            syncSubscription(sub)
            flags.value = flags.value.copy(isSyncingSubs = false)
        }
    }

    fun syncSingleSubscription(sub: SubscriptionGroup) {
        if (flags.value.isSyncingSubs) return
        scope.launch {
            flags.value = flags.value.copy(isSyncingSubs = true, statusBanner = "Syncing '${sub.name}'...")
            syncSubscription(sub)
            flags.value = flags.value.copy(isSyncingSubs = false)
        }
    }

    fun deleteSubscription(subId: String) {
        store.deleteSubscription(subId)
        setBanner("Subscription removed.")
    }

    fun refreshAllSubscriptions() {
        val subs = store.stateFlow.value.subscriptions
        if (subs.isEmpty()) {
            setBanner("No subscriptions added yet — click 'Add Subscription' first.")
            return
        }
        if (flags.value.isSyncingSubs) return
        scope.launch {
            flags.value = flags.value.copy(isSyncingSubs = true, statusBanner = "Syncing ${subs.size} subscription(s)...")
            subs.forEach { syncSubscription(it) }
            flags.value = flags.value.copy(isSyncingSubs = false)
        }
    }

    private suspend fun syncSubscription(sub: SubscriptionGroup) {
        val (httpPort, socksPort) = controller.activeProxyPorts()
        subscriptionFetcher.fetch(
            url = sub.url,
            groupId = sub.id,
            activeHttpPort = httpPort,
            activeSocksPort = socksPort,
        )
            .onSuccess { outcome ->
                val list = outcome.profiles
                if (list.isNotEmpty()) {
                    store.deleteGroupProfiles(sub.id)
                    store.saveProfiles(list)
                    store.saveSubscription(sub.copy(profileCount = list.size, lastUpdatedEpochMs = System.currentTimeMillis()))
                    if (store.stateFlow.value.appSettings.activeProfileId == null) {
                        store.updateAppSettings { it.copy(activeProfileId = list.first().id) }
                    }
                    setBanner("Synced '${sub.name}': ${list.size} server(s) via ${outcome.transportUsed} ✓")
                } else {
                    setBanner("'${sub.name}' returned 0 valid servers.")
                }
            }
            .onFailure { err ->
                logs.append("Sub", LogLevel.ERROR, "Subscription '${sub.name}' failed: ${err.message}")
                val hint = if (httpPort == null && socksPort == null) {
                    " (Tip: Connect AETHER/MHR first or retry)"
                } else {
                    ""
                }
                setBanner("Subscription '${sub.name}' failed: ${err.message}$hint")
            }
    }

    fun selectProfile(p: ProxyProfile) = store.updateAppSettings { it.copy(activeProfileId = p.id) }
    fun saveCurrentAetherToServers(customName: String = ""): Boolean {
        val snap = store.stateFlow.value
        val uri = ShareLinkParser.encodeAetherShareUri(snap.aetherSettings, snap.appSettings, customName)
        val parsed = ShareLinkParser.parseBatch(uri)
        if (parsed.isEmpty()) return false
        store.saveProfiles(parsed)
        return true
    }

    fun togglePin(p: ProxyProfile) = store.saveProfiles(listOf(p.copy(isPinned = !p.isPinned)))
    fun toggleSpoof(p: ProxyProfile) = store.saveProfiles(listOf(ShareLinkParser.toggleSoldierSniSpoof(p)))
    fun updateAetherPsiphonChain(p: ProxyProfile, enabled: Boolean, exitCountry: String) {
        val updated = ShareLinkParser.withUpdatedAetherPsiphonChain(
            profile = p,
            psiphonEnabled = enabled,
            exitCountry = exitCountry,
        ) ?: return
        store.saveProfiles(listOf(updated))
        val regionLabel = if (enabled) updated.pathOrServiceName.ifBlank { "AUTO" } else "OFF"
        setBanner(
            if (enabled) {
                "Psiphon chain ($regionLabel) saved on '${p.name}' (kept all settings)."
            } else {
                "Psiphon chain disabled on '${p.name}' (direct mode)."
            },
        )
    }
    fun deleteAllProfiles() {
        val count = store.stateFlow.value.profiles.size
        store.update { cur ->
            cur.copy(
                profiles = emptyList(),
                appSettings = cur.appSettings.copy(activeProfileId = null),
            )
        }
        setBanner("Deleted all $count server profile(s).")
    }

    fun importPublicFreeConfigs() {
        if (flags.value.isSyncingSubs) return
        scope.launch {
            flags.value = flags.value.copy(isSyncingSubs = true, statusBanner = "Testing public servers & picking top 4 working nodes...")
            val (httpPort, socksPort) = controller.activeProxyPorts()
            val feeds = listOf(
                "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/Sub1.txt",
                "https://raw.githubusercontent.com/yebekhe/TVC/main/subscriptions/xray/normal/mix",
            )
            val candidates = mutableListOf<ProxyProfile>()
            for (url in feeds) {
                subscriptionFetcher.fetch(
                    url = url,
                    groupId = "manual",
                    activeHttpPort = httpPort,
                    activeSocksPort = socksPort,
                ).onSuccess { outcome ->
                    candidates += outcome.profiles
                }
                if (candidates.size >= 30) break
            }
            val unique = candidates
                .filter { it.address.isNotBlank() && it.port in 1..65535 }
                .distinctBy { "${it.address}:${it.port}" }
                .take(28)
            val top4 = kotlinx.coroutines.withContext(Dispatchers.IO) {
                kotlinx.coroutines.coroutineScope {
                    unique.map { p ->
                        async {
                            val ms = runCatching {
                                val t0 = System.nanoTime()
                                java.net.Socket().use { s ->
                                    s.connect(java.net.InetSocketAddress(p.address, p.port), 1800)
                                }
                                ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
                            }.getOrNull()
                            if (ms != null) p.copy(lastPingMs = ms) else null
                        }
                    }.awaitAll().filterNotNull()
                }.sortedBy { it.lastPingMs ?: Int.MAX_VALUE }.take(4)
            }

            if (top4.isEmpty()) {
                flags.value = flags.value.copy(isSyncingSubs = false, statusBanner = "No responsive public servers found right now.")
            } else {
                store.update { cur ->
                    val merged = (cur.profiles + top4).distinctBy { "${it.address}:${it.port}" }
                    cur.copy(
                        profiles = merged,
                        appSettings = cur.appSettings.copy(activeProfileId = top4.first().id),
                    )
                }
                flags.value = flags.value.copy(
                    isSyncingSubs = false,
                    statusBanner = "Added ${top4.size} verified working servers (fastest: ${top4.first().lastPingMs}ms).",
                )
            }
        }
    }

    private fun gamingRouteParams(): Pair<Int?, String?> {
        val persisted = store.stateFlow.value
        val connected = controller.tunnelState.value as? TunnelState.Connected
        val isDnsOnly = connected != null && IranPresetsCatalog.isDnsOnlyTunnel(
            section = connected.section,
            dnsSettings = persisted.dnsSettings,
            gamingSettings = persisted.gamingSettings,
        )
        val socksPort = if (connected == null || isDnsOnly) {
            null
        } else {
            controller.activeProxyPorts().second?.takeIf { it in 1..65535 }
        }
        val dnsIp = IranPresetsCatalog.sanitizeGamingDnsIp(persisted.gamingSettings.selectedDnsIp)
        return socksPort to dnsIp
    }

    fun verifyActiveGamingDns() {
        if (flags.value.isVerifyingActiveDns) return
        scope.launch {
            flags.value = flags.value.copy(isVerifyingActiveDns = true)
            val (socksPort, dnsIp) = gamingRouteParams()
            val rep = ir.pnifox.core.vpn.WhiteGameOptimizer.verifyActiveGamingDns(
                activeSocksPort = socksPort,
                selectedDnsIp = dnsIp,
            )
            flags.value = flags.value.copy(isVerifyingActiveDns = false, activeDnsReport = rep)
        }
    }

    fun checkStunNatType() {
        if (flags.value.isCheckingNat) return
        scope.launch {
            flags.value = flags.value.copy(isCheckingNat = true)
            val res = ir.pnifox.core.vpn.StunNatDetector.detect()
            flags.value = flags.value.copy(isCheckingNat = false, stunNatResult = res)
        }
    }

    fun selectSpeedTestMode(mode: ir.pnifox.core.vpn.SpeedTestMode) {
        if (flags.value.speedTest.isRunning) return
        flags.update { it.copy(speedTest = it.speedTest.copy(mode = mode)) }
    }

    fun selectSpeedTestServer(server: ir.pnifox.core.vpn.SpeedTestServer) {
        if (flags.value.speedTest.isRunning) return
        flags.update { it.copy(speedTest = it.speedTest.copy(server = server)) }
    }

    fun viewSpeedTestHistorySnapshot(snapshot: ir.pnifox.core.vpn.SpeedTestSnapshot) {
        if (flags.value.speedTest.isRunning) return
        flags.update { it.copy(speedTest = snapshot) }
    }

    private var iranRadarJob: kotlinx.coroutines.Job? = null

    fun refreshIranRadar() {
        if (flags.value.iranRadar.isScanning) return
        val connected = controller.tunnelState.value as? TunnelState.Connected
        val socksPort = connected?.localSocksPort?.takeIf { it > 0 }
        iranRadarJob?.cancel()
        iranRadarJob = scope.launch {
            try {
                val result = ir.pnifox.core.network.IranInternetRadarEngine.runFullScan(
                    activeSocksPort = socksPort,
                    onPartialUpdate = { partial ->
                        if (isActive) flags.update { it.copy(iranRadar = partial) }
                    },
                )
                if (isActive) flags.update { it.copy(iranRadar = result) }
            } finally {
                flags.update {
                    if (it.iranRadar.isScanning) it.copy(iranRadar = it.iranRadar.copy(isScanning = false)) else it
                }
            }
        }
    }

    fun clearSpeedTestHistory() {
        flags.update { it.copy(speedTestHistory = emptyList()) }
    }

    fun startOrStopSpeedTest() {
        if (flags.value.speedTest.isRunning) {
            speedTestJob?.cancel()
            flags.update {
                it.copy(speedTest = it.speedTest.copy(isRunning = false, phase = ir.pnifox.core.vpn.SpeedTestPhase.IDLE))
            }
            return
        }
        val mode = flags.value.speedTest.mode
        val server = flags.value.speedTest.server
        val connected = controller.tunnelState.value as? TunnelState.Connected
        val persisted = store.stateFlow.value
        val isDnsOnly = connected != null && IranPresetsCatalog.isDnsOnlyTunnel(
            section = connected.section,
            dnsSettings = persisted.dnsSettings,
            gamingSettings = persisted.gamingSettings,
        )
        val bypassDomestic = server == ir.pnifox.core.vpn.SpeedTestServer.IRAN_DOMESTIC && persisted.appSettings.bypassIranEnabled
        // Route through the active core's local SOCKS5 port (10818 in WinTUN, 10820 in System Proxy)
        // because pnifox.exe itself is bypassed by WinTUN to prevent routing loops.
        val socksPort = when {
            connected == null || isDnsOnly || bypassDomestic -> null
            else -> connected.localSocksPort.takeIf { it > 0 }
        }
        val routeMode = when {
            connected == null -> ir.pnifox.core.vpn.SpeedTestRouteMode.DIRECT_ISP
            isDnsOnly -> ir.pnifox.core.vpn.SpeedTestRouteMode.DNS_ONLY
            bypassDomestic -> ir.pnifox.core.vpn.SpeedTestRouteMode.DIRECT_BYPASS_IRAN
            socksPort != null -> ir.pnifox.core.vpn.SpeedTestRouteMode.TUNNEL_SOCKS5
            else -> ir.pnifox.core.vpn.SpeedTestRouteMode.DIRECT_ISP
        }
        // Mark running synchronously before launching to prevent duplicate concurrent speed tests on double-click.
        flags.update { it.copy(speedTest = it.speedTest.copy(isRunning = true)) }
        speedTestJob = scope.launch {
            try {
                val result = ir.pnifox.core.vpn.RealSpeedTestEngine.runSpeedTest(
                    mode = mode,
                    activeSocksPort = socksPort,
                    server = server,
                    viaSystemVpn = false,
                    routeMode = routeMode,
                    onProgress = { snap ->
                        if (isActive) flags.update { it.copy(speedTest = snap) }
                    },
                )
                if (isActive && result.phase == ir.pnifox.core.vpn.SpeedTestPhase.DONE) {
                    flags.update {
                        it.copy(speedTestHistory = (listOf(result) + it.speedTestHistory).take(5))
                    }
                }
            } finally {
                flags.update {
                    if (it.speedTest.isRunning) it.copy(speedTest = it.speedTest.copy(isRunning = false)) else it
                }
            }
        }
    }

    fun deleteProfile(id: String) = store.deleteProfile(id)

    fun saveQuickEdit(
        existing: ProxyProfile,
        name: String,
        address: String,
        port: Int,
        secret: String,
        sni: String,
        transport: String,
        pathOrServiceName: String,
        tlsFingerprint: String,
        realityPublicKey: String,
        realityShortId: String,
        fragmentEnabled: Boolean,
        spoofLocalhost40443: Boolean,
        spoofFakeSni: String,
    ) {
        val edited = ShareLinkParser.applyQuickEdit(
            existing = existing,
            name = name,
            address = address,
            port = port,
            secret = secret,
            sni = sni,
            transport = transport,
            pathOrServiceName = pathOrServiceName,
            tlsFingerprint = tlsFingerprint,
            realityPublicKey = realityPublicKey,
            realityShortId = realityShortId,
            fragmentEnabled = fragmentEnabled,
            spoofLocalhost40443 = spoofLocalhost40443,
            spoofFakeSni = spoofFakeSni,
        )
        store.saveProfiles(listOf(edited))
        setBanner("Saved changes to '${edited.name}'.")
    }

    fun saveRawJsonEdit(existing: ProxyProfile, rawJsonText: String): Result<Unit> {
        val res = ShareLinkParser.applyRawJsonEdit(existing, rawJsonText)
        return res.map { updated ->
            store.saveProfiles(listOf(updated))
            setBanner("Updated raw JSON config '${updated.name}'.")
        }
    }

    fun pingProfile(profile: ProxyProfile) {
        scope.launch {
            flags.update { it.copy(pingingProfileIds = it.pingingProfileIds + profile.id) }
            val ms = measureSingleProfileHttpDelay(profile)
            flags.update { it.copy(pingingProfileIds = it.pingingProfileIds - profile.id) }
            store.saveProfiles(listOf(profile.copy(lastPingMs = ms ?: -1)))
            setBanner(if (ms != null) "${profile.name}: ${ms}ms (HTTP 204)" else "${profile.name}: Timeout")
        }
    }

    private var pingAllJob: kotlinx.coroutines.Job? = null

    fun pingAllProfiles(useRealDelay: Boolean = true) {
        if (flags.value.isTestingAllServers) {
            pingAllJob?.cancel()
            pingAllJob = null
            flags.update {
                it.copy(
                    isTestingAllServers = false,
                    pingingProfileIds = emptySet(),
                    statusBanner = "تست پینگ متوقف شد",
                )
            }
            return
        }
        val list = store.stateFlow.value.profiles
        if (list.isEmpty()) return
        val modeLabel = if (useRealDelay) "Real Delay 204" else "TCP Ping"
        pingAllJob = scope.launch {
            flags.update {
                it.copy(
                    isTestingAllServers = true,
                    statusBanner = "تست $modeLabel... 0/${list.size}",
                )
            }
            val okCount = java.util.concurrent.atomic.AtomicInteger(0)
            val doneCount = java.util.concurrent.atomic.AtomicInteger(0)
            val cancelled = java.util.concurrent.atomic.AtomicBoolean(false)
            try {
                val sem = kotlinx.coroutines.sync.Semaphore(if (useRealDelay) 6 else 12)
                kotlinx.coroutines.coroutineScope {
                    list.map { p ->
                        async(Dispatchers.IO) {
                            sem.withPermit {
                                if (!isActive || cancelled.get()) return@withPermit
                                flags.update { it.copy(pingingProfileIds = it.pingingProfileIds + p.id) }
                                val ms = try {
                                    if (useRealDelay) {
                                        measureSingleProfileHttpDelay(p, hardTimeoutMs = 5_000L, cancelled = cancelled)
                                    } else {
                                        ServerListMaintenance.probeTcpConnectMs(p.address, p.port)
                                    }
                                } finally {
                                    flags.update { it.copy(pingingProfileIds = it.pingingProfileIds - p.id) }
                                }
                                if (ms != null) okCount.incrementAndGet()
                                val done = doneCount.incrementAndGet()
                                val latest = store.stateFlow.value.profiles.firstOrNull { it.id == p.id }
                                if (latest != null) {
                                    store.saveProfiles(listOf(latest.copy(lastPingMs = ms ?: -1)))
                                }
                                if (isActive) {
                                    flags.update {
                                        it.copy(statusBanner = "$modeLabel: $done/${list.size} (${okCount.get()} سالم)")
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                cancelled.set(true)
                throw e
            } finally {
                val wasCancelled = cancelled.get()
                cancelled.set(true)
                pingAllJob = null
                flags.update {
                    it.copy(
                        isTestingAllServers = false,
                        pingingProfileIds = emptySet(),
                        statusBanner = if (wasCancelled) {
                            "تست پینگ متوقف شد"
                        } else {
                            "$modeLabel finished: ${okCount.get()}/${list.size} reachable."
                        },
                    )
                }
            }
        }
    }

    fun sortProfilesByFastest() {
        val current = store.stateFlow.value.profiles
        if (current.isEmpty()) return
        val sorted = ServerListMaintenance.sortByFastestForPersistence(current)
        store.saveProfiles(sorted)
        setBanner("سرورها بر اساس سریع‌ترین پینگ مرتب شدند (${sorted.size} سرور).")
    }

    fun removeDeadProfiles() {
        val cur = store.stateFlow.value
        val res = ServerListMaintenance.partitionDeadProfiles(
            profiles = cur.profiles,
            activeProfileId = cur.appSettings.activeProfileId,
        )
        if (res.removed.isEmpty()) {
            setBanner("سرور خرابی یافت نشد؛ ابتدا یک تست گروهی اجرا کنید.")
            return
        }
        store.update { state ->
            state.copy(
                profiles = res.surviving,
                appSettings = state.appSettings.copy(activeProfileId = res.nextActiveProfileId),
            )
        }
        setBanner("تعداد ${res.removed.size} سرور خراب / Timeout حذف شد.")
    }

    private suspend fun measureSingleProfileHttpDelay(
        profile: ProxyProfile,
        hardTimeoutMs: Long = 5_000L,
        cancelled: java.util.concurrent.atomic.AtomicBoolean = java.util.concurrent.atomic.AtomicBoolean(false),
    ): Int? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        if (profile.protocol == ProxyProtocol.AETHER) return@withContext null
        val freePort = runCatching { java.net.ServerSocket(0).use { it.localPort } }.getOrDefault(10845)
        val app = store.stateFlow.value.appSettings.copy(allowLan = false, bypassIranEnabled = false, blockAdsEnabled = false)
        val tmpCfg = File(store.runtimeDir, "ping-${System.nanoTime()}.json")
        val isRawJson = profile.rawUri.trimStart().startsWith("{")
        val isSb = !isRawJson && (profile.protocol == ProxyProtocol.HYSTERIA2 || profile.protocol == ProxyProtocol.WIREGUARD || profile.protocol == ProxyProtocol.TUIC || profile.protocol == ProxyProtocol.ANYTLS)
        val bin = controller.coreLocator.binaryFile(if (isSb) "sing-box.exe" else "xray.exe")
        if (!bin.exists()) return@withContext null
        val jsonCfg = if (isSb) {
            ir.pnifox.core.vpn.ConfigBuilders.buildSingBoxConfig(profile, app, socksPort = freePort)
        } else {
            ir.pnifox.core.vpn.ConfigBuilders.buildXrayConfig(profile, app, socksPort = freePort, hasGeoAssets = false)
        }
        tmpCfg.writeText(jsonCfg, Charsets.UTF_8)
        val procRef = java.util.concurrent.atomic.AtomicReference<Process?>(null)
        val sockRef = java.util.concurrent.atomic.AtomicReference<java.net.Socket?>(null)
        val timedOut = java.util.concurrent.atomic.AtomicBoolean(false)
        val watchdog = launch {
            kotlinx.coroutines.delay(hardTimeoutMs)
            timedOut.set(true)
            runCatching { sockRef.get()?.close() }
            runCatching { procRef.get()?.destroyForcibly() }
        }
        try {
            val pb = ProcessBuilder(bin.absolutePath, "run", "-c", tmpCfg.absolutePath)
                .directory(bin.parentFile)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
            pb.environment()["XRAY_LOCATION_ASSET"] = store.geoDir.absolutePath
            val proc = pb.start()
            procRef.set(proc)
            val deadline = System.currentTimeMillis() + 2800L
            var ready = false
            while (System.currentTimeMillis() < deadline && proc.isAlive && !timedOut.get() && !cancelled.get()) {
                val up = runCatching {
                    java.net.Socket().use { s ->
                        sockRef.set(s)
                        s.soTimeout = 250
                        s.connect(java.net.InetSocketAddress("127.0.0.1", freePort), 200)
                        s.getOutputStream().write(byteArrayOf(0x05, 0x01, 0x00))
                        s.getOutputStream().flush()
                        val b0 = s.getInputStream().read()
                        b0 == 0x05
                    }
                }.getOrDefault(false)
                if (up) {
                    ready = true
                    break
                }
                kotlinx.coroutines.delay(80L)
            }
            if (!ready || timedOut.get() || cancelled.get()) return@withContext null
            RealDelaySocketProber.probeHttp204ViaSocks5(
                socksHost = "127.0.0.1",
                socksPort = freePort,
                timeoutMs = 3500,
                fastSingleTarget = true,
                shouldAbort = { timedOut.get() || cancelled.get() },
                onSocketOpened = { s ->
                    sockRef.set(s)
                    if (timedOut.get() || cancelled.get()) runCatching { s.close() }
                },
            )
        } finally {
            watchdog.cancel()
            runCatching { sockRef.get()?.close() }
            runCatching { procRef.get()?.destroyForcibly() }
            WindowsSecurityHelper.secureWipeAndDelete(tmpCfg)
        }
    }

    // MHR helpers
    fun addMhrScriptIds(rawInput: String) {
        val tokens = rawInput.split('\n', '\r', ' ', '\t', ',', ';')
            .map { MhrDefaultSniPool.extractDeploymentId(it) }
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) return
        store.updateMhrSettings { cur -> cur.copy(scriptIds = (cur.scriptIds + tokens).distinct()) }
    }

    fun autoDetectGoogleIp() {
        if (flags.value.isDetectingGoogleIp) return
        val domain = store.stateFlow.value.mhrSettings.frontDomain
        scope.launch {
            flags.value = flags.value.copy(isDetectingGoogleIp = true)
            val ip = controller.autoDetectGoogleIp(domain)
            if (ip != null) {
                store.updateMhrSettings { it.copy(googleIp = ip) }
                flags.value = flags.value.copy(isDetectingGoogleIp = false, statusBanner = "Detected google_ip = $ip")
            } else {
                flags.value = flags.value.copy(isDetectingGoogleIp = false, statusBanner = "Auto-detect google_ip failed.")
            }
        }
    }

    fun testSingleSni(host: String) {
        if (flags.value.testingSniHost != null) return
        val ip = store.stateFlow.value.mhrSettings.googleIp
        scope.launch {
            flags.value = flags.value.copy(testingSniHost = host)
            val res = controller.probeSni(ip, host)
            flags.value = flags.value.copy(
                testingSniHost = null,
                sniTestResults = flags.value.sniTestResults + (host to res),
            )
        }
    }

    fun testAllSnis() {
        if (flags.value.isTestingAllSnis) return
        val mhr = store.stateFlow.value.mhrSettings
        scope.launch {
            flags.update { it.copy(isTestingAllSnis = true) }
            try {
                for (sni in mhr.sniHosts) {
                    flags.update { it.copy(testingSniHost = sni) }
                    val res = controller.probeSni(mhr.googleIp, sni)
                    flags.update { it.copy(sniTestResults = it.sniTestResults + (sni to res)) }
                }
            } finally {
                flags.update { it.copy(isTestingAllSnis = false, testingSniHost = null) }
            }
        }
    }

    fun installMhrCaCert() {
        if (flags.value.isCaActionRunning) return
        scope.launch {
            flags.update { it.copy(isCaActionRunning = true) }
            try {
                controller.installMhrCaCert()
                    .onSuccess { msg -> flags.update { it.copy(statusBanner = msg) } }
                    .onFailure { err -> flags.update { it.copy(statusBanner = "CA install failed: ${err.message}") } }
            } finally {
                flags.update { it.copy(isCaActionRunning = false) }
            }
        }
    }

    fun removeMhrCaCert() {
        if (flags.value.isCaActionRunning) return
        scope.launch {
            flags.update { it.copy(isCaActionRunning = true) }
            try {
                controller.removeMhrCaCert()
                    .onSuccess { msg -> flags.update { it.copy(statusBanner = msg) } }
                    .onFailure { err -> flags.update { it.copy(statusBanner = "CA removal note: ${err.message}") } }
            } finally {
                flags.update { it.copy(isCaActionRunning = false) }
            }
        }
    }

    fun generateMhrAuthKey(): String {
        val key = MhrConfigBuilder.generateRandomAuthKey()
        store.updateMhrSettings { it.copy(authKey = key) }
        return key
    }

    fun generateAndCopyMhrScript(fullTunnel: Boolean): Pair<String, String> {
        val key = generateMhrAuthKey()
        val raw = readMhrScript(fullTunnel)
        val injected = MhrConfigBuilder.injectAuthKeyIntoScript(raw, key)
        return key to injected
    }

    fun readMhrScript(fullTunnel: Boolean): String =
        controller.coreLocator.readBundledResourceText(if (fullTunnel) "mhr/CodeFull.gs" else "mhr/Code.gs")

    fun generateAndCopyMhrTunnelCodeGs(): Triple<String, String, String> {
        val cur = store.stateFlow.value.mhrSettings
        val appKey = cur.tunnelAppKey.trim().ifBlank {
            val fresh = MhrConfigBuilder.generateRandomAuthKey()
            store.updateMhrSettings { it.copy(tunnelAppKey = fresh) }
            fresh
        }
        val gateKey = MhrConfigBuilder.deriveTunnelGateKey(appKey)
        val raw = controller.coreLocator.readBundledResourceText("mhr/MhrTunnelCode.gs")
        val injected = MhrConfigBuilder.injectTunnelCodeGs(raw, gateKey, cur.tunnelDirectWorker)
        return Triple(appKey, gateKey, injected)
    }

    fun readMhrTunnelAsset(fileName: String): String =
        controller.coreLocator.readBundledResourceText("mhr/$fileName")

    fun exportReadyMhrWorkerBundle(): Result<java.io.File> = runCatching {
        val cur = store.stateFlow.value.mhrSettings
        val appKey = cur.tunnelAppKey.trim().ifBlank {
            val fresh = MhrConfigBuilder.generateRandomAuthKey()
            store.updateMhrSettings { it.copy(tunnelAppKey = fresh) }
            fresh
        }
        val home = java.io.File(System.getProperty("user.home", "."))
        val desktop = java.io.File(home, "Desktop")
        val parentDir = if (desktop.exists() && desktop.isDirectory) desktop else home
        val outDir = java.io.File(parentDir, "pnifox-mhr-worker").apply { mkdirs() }
        val srcDir = java.io.File(outDir, "src").apply { mkdirs() }
        val rawToml = controller.coreLocator.readBundledResourceText("mhr/MhrTunnelWrangler.toml")
        val readyToml = MhrConfigBuilder.injectTunnelWranglerToml(rawToml, appKey)
        val workerJs = controller.coreLocator.readBundledResourceText("mhr/MhrTunnelWorker.js")
        java.io.File(outDir, "wrangler.toml").writeText(readyToml, Charsets.UTF_8)
        java.io.File(srcDir, "index.js").writeText(workerJs, Charsets.UTF_8)
        java.io.File(outDir, "DEPLOY.bat").writeText(MhrConfigBuilder.buildWorkerDeployBat(), Charsets.UTF_8)
        val deploySh = java.io.File(outDir, "deploy.sh").apply {
            writeText(MhrConfigBuilder.buildWorkerDeploySh(), Charsets.UTF_8)
            setExecutable(true)
        }
        runCatching { deploySh.setExecutable(true) }
        ir.pnifox.desktop.core.WindowsSecurityHelper.openLocalPath(outDir.absolutePath)
        outDir
    }

    fun importMhrShareLink(raw: String) {
        MhrShareCodec.decode(raw, store.stateFlow.value.mhrSettings)
            .onSuccess { s ->
                store.updateMhrSettings { s }
                setBanner("Imported mhrv-rs:// config (${s.scriptIds.size} IDs)")
            }
            .onFailure { setBanner(it.message ?: "Invalid mhrv-rs:// link") }
    }

    fun exportMhrShareLink(): String = MhrShareCodec.encode(store.stateFlow.value.mhrSettings)

    // DNS Probe
    fun testPort53AndTxt() {
        if (flags.value.isProbingDns) return
        val dns = store.stateFlow.value.dnsSettings
        scope.launch {
            flags.update { it.copy(isProbingDns = true, dnsProbeStatus = "Probing UDP/53 & TXT...") }
            try {
                val msg = controller.testUdpPort53AndTxt(dns.resolverAddress, dns.nameserver)
                logs.append("DnsProbe", LogLevel.INFO, msg)
                flags.update { it.copy(dnsProbeStatus = msg) }
            } finally {
                flags.update { it.copy(isProbingDns = false) }
            }
        }
    }

    // CDN Scanner
    fun startScan(
        provider: String,
        cidrFile: String,
        customTargets: String,
        sni: String,
        sampleCount: Int,
        style: ir.pnifox.core.model.ScanStyle = ir.pnifox.core.model.ScanStyle.TURBO_FAST,
        gentleMode: Boolean = false,
    ) {
        if (flags.value.isScanning) return
        scanJob = scope.launch {
            flags.update {
                it.copy(
                    isScanning = true,
                    scanResults = emptyList(),
                    scanProgressText = "Sampling diverse $provider subnets (${style.labelEn})...",
                )
            }
            try {
                val results = controller.runCdnScan(
                    provider = provider,
                    cidrResource = cidrFile,
                    customTargets = customTargets,
                    sni = sni,
                    count = sampleCount,
                    style = style,
                    gentleMode = gentleMode,
                    onProgress = { p ->
                        val isFa = store.stateFlow.value.appSettings.language == ir.pnifox.core.model.AppLanguage.PERSIAN
                        val text = if (p.phase == "deep") {
                            if (isFa) "فاز ۲ (تست واقعی TLS/پینگ): ${p.tested}/${p.total} • سالم: ${p.healthy}"
                            else "Phase 2 (Deep TLS/RTT): ${p.tested}/${p.total} • Healthy: ${p.healthy}"
                        } else {
                            if (isFa) "فاز ۱ (بررسی دسترسی): ${p.tested}/${p.total} • سالم: ${p.healthy}"
                            else "Phase 1 (Reachability): ${p.tested}/${p.total} • Healthy: ${p.healthy}"
                        }
                        flags.update { it.copy(scanProgressText = text) }
                    },
                    onResult = { res ->
                        flags.update { cur ->
                            cur.copy(scanResults = (cur.scanResults + res).sortedByDescending { it.score })
                        }
                    },
                )
                flags.update {
                    it.copy(
                        scanResults = results,
                        scanProgressText = "Finished: ${results.size} diverse healthy IPs found.",
                    )
                }
            } finally {
                flags.update { it.copy(isScanning = false) }
            }
        }
    }

    fun runDnsSpyOptimizer() {
        if (flags.value.isRunningDnsSpy) return
        scope.launch {
            flags.update { it.copy(isRunningDnsSpy = true) }
            try {
                val res = ir.pnifox.core.vpn.WhiteGameOptimizer.runDnsSpyScan(
                    probeDomain = "auth.riotgames.com",
                    verifySanctionTls = true,
                )
                flags.update { it.copy(dnsSpyResults = res) }
            } finally {
                flags.update { it.copy(isRunningDnsSpy = false) }
            }
        }
    }

    fun autoPickBestGamingDns() {
        if (flags.value.isAutoOptimizingDns || flags.value.isRunningDnsSpy) return
        scope.launch {
            flags.update { it.copy(isAutoOptimizingDns = true, autoOptimizeNote = null) }
            try {
                val res = ir.pnifox.core.vpn.WhiteGameOptimizer.runDnsSpyScan(
                    probeDomain = "auth.riotgames.com",
                    verifySanctionTls = true,
                )
                val best = ir.pnifox.core.vpn.WhiteGameOptimizer.findBestGamingDns(res)
                val note = if (best != null) {
                    store.updateGamingSettings { it.copy(selectedDnsIp = best.resolver.ip) }
                    logs.append("GamingDNS", LogLevel.INFO, "Auto-selected best Gaming DNS: ${best.resolver.nameEn} (${best.resolver.ip}) ${best.latencyMs}ms")
                    "Applied best DNS: ${best.resolver.nameEn} (${best.resolver.ip}) • ${best.latencyMs}ms"
                } else {
                    "No clean direct Gaming DNS unlocked TLS — enable DPI Desync or MASQUE UDP."
                }
                flags.update {
                    it.copy(
                        dnsSpyResults = res,
                        autoOptimizeNote = note,
                        statusBanner = note,
                    )
                }
            } finally {
                flags.update { it.copy(isAutoOptimizingDns = false) }
            }
        }
    }

    fun runGameCatalogPing() {
        if (flags.value.isProbingGames) return
        scope.launch {
            flags.update { it.copy(isProbingGames = true) }
            try {
                val (socksPort, dnsIp) = gamingRouteParams()
                val res = ir.pnifox.core.vpn.WhiteGameOptimizer.probeGameCatalog(
                    activeSocksPort = socksPort,
                    selectedDnsIp = dnsIp,
                    sampleCount = 3,
                )
                flags.update { it.copy(gameCatalogResults = res) }
            } finally {
                flags.update { it.copy(isProbingGames = false) }
            }
        }
    }

    fun probeCustomGameTarget(rawTarget: String) {
        val cleaned = rawTarget.trim()
        if (cleaned.isEmpty() || flags.value.isProbingCustomGame) return
        scope.launch {
            flags.update { it.copy(isProbingCustomGame = true) }
            try {
                val (socksPort, dnsIp) = gamingRouteParams()
                val res = ir.pnifox.core.vpn.WhiteGameOptimizer.probeCustomGameHost(
                    rawHostPort = cleaned,
                    activeSocksPort = socksPort,
                    selectedDnsIp = dnsIp,
                    sampleCount = 5,
                )
                flags.update { it.copy(customGamePingResult = res) }
            } finally {
                flags.update { it.copy(isProbingCustomGame = false) }
            }
        }
    }

    fun clearScanResults() {
        flags.value = flags.value.copy(scanResults = emptyList(), scanProgressText = "")
        setBanner("Cleared previous scanned IPs.")
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        flags.value = flags.value.copy(isScanning = false)
    }

    fun probeCustomEndpoint(rawTarget: String, sni: String) {
        val target = rawTarget.trim()
        if (target.isBlank() || flags.value.isProbingEndpoint) return
        scope.launch {
            flags.update { it.copy(isProbingEndpoint = true, endpointProbeResult = null) }
            try {
                val res = ir.pnifox.core.vpn.JvmCdnScanner.probeRealEndpoint(
                    rawTarget = target,
                    sni = sni.trim().ifBlank { "chess.com" },
                    sampleCount = 4,
                    timeoutMs = 3000,
                )
                flags.update { it.copy(endpointProbeResult = res) }
            } finally {
                flags.update { it.copy(isProbingEndpoint = false) }
            }
        }
    }

    fun applyScannedIp(ip: String, port: Int) {
        store.updateAetherSettings {
            it.copy(endpointIp = ip, endpointPort = port, scanForEndpoint = false)
        }
        setBanner("Applied clean endpoint $ip:$port to AETHER!")
    }

    fun applyScannedIpsToPsiphonCdn(ips: List<String>, provider: String) {
        val cleaned = ips.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) return
        val existing = store.stateFlow.value.aetherSettings.psiphonCdnFrontingIps
            .split(',', ';', '\n', ' ')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        val merged = (cleaned + existing).distinct().take(60).joinToString(", ")
        store.updateAppSettings {
            it.copy(
                activeSection = ActiveSectionEngine.AETHER,
                activePreset = OneTapPreset.PSIPHON_AKAMAI_CDN,
                exitNode = ExitNode.PSIPHON,
            )
        }
        store.updateAetherSettings {
            it.copy(
                psiphonEnabled = true,
                psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                psiphonCdnFrontingIps = merged,
                psiphonCdnSets = if (provider.equals("akamai", true)) "psiphon-akamai" else it.psiphonCdnSets,
                torEnabled = false,
            )
        }
        setBanner("Applied ${cleaned.size} $provider edge IP(s) to Akamai / CDN Fronting ✓")
        selectTab(DesktopTab.AETHER)
    }

    fun testAndSortPsiphonCdnEdges() {
        if (flags.value.isScanning) return
        val aether = store.stateFlow.value.aetherSettings
        val rawIps = aether.psiphonCdnFrontingIps
        if (rawIps.isBlank()) {
            deepScanAkamaiForModem()
            return
        }
        scope.launch {
            flags.update { it.copy(isScanning = true, statusBanner = "Testing CDN edge IPs with real TLS + SNI...") }
            val snis = aether.psiphonCdnSniHostnames.split(',', ';', '\n', ' ').map { it.trim() }.filter { it.isNotBlank() }
            val sniCandidates = ir.pnifox.core.vpn.CdnEdgeAutoResolver.buildSniCandidatesForSet(aether.psiphonCdnSets, snis)
            val expanded = ir.pnifox.core.vpn.JvmCdnScanner.expandCidrs(rawIps.split(',', ';', '\n', ' '), 60)
            val results = try {
                withContext(Dispatchers.IO) {
                    ir.pnifox.core.vpn.CdnEdgeAutoResolver.verifyEdgeListWithTls(
                        ips = expanded,
                        sniCandidates = sniCandidates,
                        timeoutMs = 1900,
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                setBanner("CDN TLS verification failed: ${t.message ?: "unexpected error"}")
                return@launch
            } finally {
                flags.update { it.copy(isScanning = false) }
            }
            if (results.isEmpty()) {
                setBanner("None of ${expanded.size} CDN edge IPs passed TLS+SNI (Modem DPI?). Try Deep Modem Scan.")
            } else {
                val sortedList = results.map { it.ip }.distinct()
                val winSni = results.firstOrNull { it.workingSni.isNotBlank() }?.workingSni.orEmpty()
                store.updateAetherSettings { cur ->
                    cur.copy(
                        psiphonCdnFrontingIps = sortedList.joinToString(", "),
                        psiphonCdnSniHostnames = if (snis.isEmpty() && winSni.isNotBlank()) winSni else cur.psiphonCdnSniHostnames,
                    )
                }
                setBanner("${results.size}/${expanded.size} CDN IPs TLS-verified (fastest: ${sortedList.first()} @ ${results.first().tlsMs ?: results.first().tcpMs}ms) ✓")
            }
        }
    }

    fun deepScanAkamaiForModem() {
        if (flags.value.isScanning) return
        val aether = store.stateFlow.value.aetherSettings
        scope.launch {
            flags.update {
                it.copy(
                    isScanning = true,
                    statusBanner = "Deep scanning 2,200+ Akamai CIDRs with real TLS+SNI (Modem mode)...",
                )
            }
            val snis = aether.psiphonCdnSniHostnames.split(',', ';', '\n', ' ').map { it.trim() }.filter { it.isNotBlank() }
            val plans = try {
                val akamaiCidrs = withContext(Dispatchers.IO) {
                    runCatching {
                        DesktopStateHolder::class.java.getResourceAsStream("/scanner/akamai_v4.txt")?.bufferedReader(Charsets.UTF_8)?.use { r ->
                            r.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.toList()
                        } ?: emptyList()
                    }.getOrDefault(emptyList())
                }
                withContext(Dispatchers.IO) {
                    ir.pnifox.core.vpn.CdnEdgeAutoResolver.resolveCascadePlans(
                        cdnSets = aether.psiphonCdnSets,
                        akamaiCidrs = akamaiCidrs,
                        preferredSnis = snis,
                        maxIpsPerBatch = 10,
                        onLog = { msg -> logs.append("Akamai-Scan", LogLevel.INFO, msg) },
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                setBanner("Akamai deep scan failed: ${t.message ?: "unexpected error"}")
                return@launch
            } finally {
                flags.update { it.copy(isScanning = false) }
            }
            val best = plans.firstOrNull { it.ips.isNotEmpty() }
            if (best == null) {
                setBanner("No TLS-clean CDN edge found on this modem. Try All Sets (Auto) or DNS Tunnel.")
            } else {
                val ipsCsv = best.ips.joinToString(", ")
                val sniCsv = best.sniHostnames.take(2).joinToString(", ")
                store.updateAetherSettings { cur ->
                    cur.copy(
                        psiphonEnabled = true,
                        psiphonMode = ir.pnifox.core.model.PsiphonChainMode.STANDALONE_CDN,
                        psiphonCdnSets = best.cdnSet.ifBlank { cur.psiphonCdnSets },
                        psiphonCdnFrontingIps = ipsCsv,
                        psiphonCdnSniHostnames = if (snis.isEmpty()) sniCsv else cur.psiphonCdnSniHostnames,
                        lastWorkingCdnSet = best.cdnSet,
                        lastWorkingCdnIps = ipsCsv,
                        lastWorkingCdnSni = best.sniHostnames.firstOrNull().orEmpty(),
                    )
                }
                setBanner("Found ${best.ips.size} TLS-verified ${best.cdnSet} edge IPs (${best.ips.first()}) ✓")
            }
        }
    }

    fun refreshLanIps() {
        flags.value = flags.value.copy(lanIps = LanNetworkHelper.detectLocalIpv4Addresses())
    }

    fun checkForUpdates() {
        if (flags.value.updateState is UpdateCheckState.Checking) return
        scope.launch {
            flags.value = flags.value.copy(updateState = UpdateCheckState.Checking)
            val res = updateChecker.checkLatestRelease(uiState.value.appVersion)
            flags.value = flags.value.copy(updateState = res)
        }
    }

    fun dismissStartupUpdate(tag: String?) {
        flags.value = flags.value.copy(startupUpdateModal = null)
        if (!tag.isNullOrBlank()) {
            store.updateAppSettings { it.copy(lastDismissedUpdateTag = tag) }
        }
    }

    fun openTelegramChannel() {
        val url = store.stateFlow.value.appSettings.telegramUrl.ifBlank { "https://t.me/otaqe_pni" }
        WindowsSecurityHelper.openExternalUrl(url).onFailure { err ->
            setBanner("Open Telegram failed: ${err.message} ($url)")
        }
    }

    fun openGitHubIssues() {
        val url = "https://github.com/hiddenpni-maker/pnifox/issues/new/choose"
        WindowsSecurityHelper.openExternalUrl(url).onFailure { err ->
            setBanner("Open GitHub Issues failed: ${err.message}")
        }
    }

    fun buildDiagnosticReport(): String {
        val snap = uiState.value
        val logLines = snap.logs.map { "[${it.timestamp}] ${it.level.name}/${it.tag}: ${it.message}" }
        val isWin = WindowsPrivilegeHelper.isWindows()
        return ir.pnifox.core.vpn.DiagnosticReportBuilder.build(
            platform = "${if (isWin) "Windows" else "Linux"} ${System.getProperty("os.arch").orEmpty()}",
            appVersion = snap.appVersion,
            tunnelState = snap.tunnelState,
            appSettings = snap.persisted.appSettings,
            binaryStatuses = snap.binaries.map { it.name to it.available },
            recentLogs = logLines,
            extraFields = mapOf(
                "Tunnel Mode" to snap.persisted.windowsTunnelMode.name,
                "Privileged (Admin/Root)" to snap.isAdmin.toString(),
                "OS" to "${System.getProperty("os.name").orEmpty()} ${System.getProperty("os.version").orEmpty()}".trim(),
            ),
        )
    }

    fun cancelUpdateDownload() {
        updateDownloadJob?.cancel()
        updateDownloadJob = null
        flags.value = flags.value.copy(updateDownloadState = UpdateDownloadState.Idle)
    }

    fun downloadAndInstallUpdate(info: AppUpdateInfo) {
        if (flags.value.updateDownloadState is UpdateDownloadState.Downloading) return
        val isWin = WindowsPrivilegeHelper.isWindows()
        val hasDpkg = !isWin && File("/usr/bin/dpkg").exists()
        val targetUrl: String?
        val targetAssetName: String
        val expectedBytes: Long
        val sumsUrl: String?
        val ext: String
        var isExe = false
        var isDeb = false

        if (isWin) {
            val exeUrl = info.windowsExeDownloadUrl
            val zipUrl = info.windowsZipDownloadUrl
            targetUrl = exeUrl ?: zipUrl
            if (targetUrl.isNullOrBlank()) {
                flags.value = flags.value.copy(updateDownloadState = UpdateDownloadState.Error("فایل نصبی ویندوز در این ریلیز پیدا نشد"))
                return
            }
            isExe = exeUrl != null
            targetAssetName = if (isExe) info.windowsExeAssetName else info.windowsZipAssetName
            expectedBytes = if (isExe) info.windowsExeSizeBytes else info.windowsZipSizeBytes
            sumsUrl = info.windowsSha256SumsUrl
            ext = if (isExe) "exe" else "zip"
        } else {
            val debUrl = info.linuxDebDownloadUrl
            val tarUrl = info.linuxTarDownloadUrl
            targetUrl = if (hasDpkg && !debUrl.isNullOrBlank()) debUrl else (tarUrl ?: debUrl)
            if (targetUrl.isNullOrBlank()) {
                flags.value = flags.value.copy(updateDownloadState = UpdateDownloadState.Error("فایل نصبی لینوکس در این ریلیز پیدا نشد"))
                return
            }
            isDeb = targetUrl == debUrl && !debUrl.isNullOrBlank()
            targetAssetName = if (isDeb) info.linuxDebAssetName else info.linuxTarAssetName
            expectedBytes = if (isDeb) info.linuxDebSizeBytes else info.linuxTarSizeBytes
            sumsUrl = info.linuxSha256SumsUrl
            ext = if (isDeb) "deb" else "tar.gz"
        }

        val connected = controller.tunnelState.value as? TunnelState.Connected
        val socksPort = connected?.localSocksPort?.takeIf { it > 0 }
        updateDownloadJob?.cancel()
        updateDownloadJob = scope.launch {
            val tmpDir = File(store.dataDir, "updates").apply { mkdirs() }
            val safeVer = info.versionName.replace(Regex("[^0-9A-Za-z._-]"), "_").ifBlank { "latest" }
            val dest = File(tmpDir, "pnifox-update-$safeVer.$ext")
            require(dest.canonicalFile.parentFile == tmpDir.canonicalFile) { "Invalid update destination path" }
            val partFile = File(tmpDir, "${dest.name}.part")
            // Clean only older versions; keep current version's .part or completed file for resume
            tmpDir.listFiles()?.forEach { f ->
                if (f.isFile && !f.name.startsWith(dest.name) && f.name != "apply-update.ps1") runCatching { f.delete() }
            }
            val resumedBytes = when {
                dest.exists() -> dest.length()
                partFile.exists() -> partFile.length()
                else -> 0L
            }
            val initFrac = if (expectedBytes > 0L) (resumedBytes.toFloat() / expectedBytes.toFloat()).coerceIn(0f, 1f) else 0f
            flags.value = flags.value.copy(
                updateDownloadState = UpdateDownloadState.Downloading(initFrac, resumedBytes, expectedBytes),
                statusBanner = if (resumedBytes > 0L) "ادامه دانلود نسخه ${info.latestTag}..." else "در حال دانلود نسخه ${info.latestTag}...",
            )
            val checker = AppUpdateChecker()
            val expectedSha256 = checker.fetchExpectedSha256(
                sumsUrl = sumsUrl,
                assetName = targetAssetName,
                socksPort = socksPort,
            )
            if (expectedSha256.isNullOrBlank()) {
                flags.value = flags.value.copy(
                    updateDownloadState = UpdateDownloadState.Error("امکان تایید هش SHA-256 فایل نصب وجود ندارد؛ لطفاً دستی از گیت‌هاب دانلود کنید."),
                    statusBanner = "تایید امنیتی SHA-256 ناموفق بود — نصب خودکار لغو شد.",
                )
                return@launch
            }
            val res = checker.downloadAsset(
                url = targetUrl,
                destFile = dest,
                socksPort = socksPort,
                expectedSha256 = expectedSha256,
                onProgress = { done, total ->
                    val tot = if (total > 0L) total else expectedBytes
                    val frac = if (tot > 0L) (done.toFloat() / tot.toFloat()).coerceIn(0f, 1f) else 0f
                    flags.value = flags.value.copy(
                        updateDownloadState = UpdateDownloadState.Downloading(frac, done, tot),
                    )
                },
            )
            res.onSuccess { file ->
                flags.value = flags.value.copy(
                    updateDownloadState = UpdateDownloadState.ReadyToInstall(file.absolutePath),
                    statusBanner = if (isWin) "دانلود کامل شد! در حال اجرای نصب‌کننده..." else "دانلود نسخه جدید کامل شد ✓ (${file.absolutePath})",
                )
                runCatching {
                    if (isWin) {
                        controller.disconnectSync(updateState = false)
                        if (isExe) {
                            WindowsPrivilegeHelper.launchWithElevation(
                                executablePath = file.absolutePath,
                                elevate = !WindowsPrivilegeHelper.isAdministrator(),
                            )
                        } else {
                            val appExe = ProcessHandle.current().info().command().orElse("")
                            val appDir = if (appExe.isNotBlank()) File(appExe).parentFile else null
                            if (appDir != null && appDir.exists()) {
                                val psScript = File(tmpDir, "apply-update.ps1")
                                val escZip = file.absolutePath.replace("'", "''")
                                val escAppDir = appDir.absolutePath.replace("'", "''")
                                val escStage = File(tmpDir, "stage-$safeVer").absolutePath.replace("'", "''")
                                val escExe = appExe.replace("'", "''")
                                val launchVerb = if (WindowsPrivilegeHelper.isAdministrator()) " -Verb RunAs" else ""
                                psScript.writeText(
                                    "\$ErrorActionPreference = 'Stop'\n" +
                                        "Start-Sleep -Seconds 2\n" +
                                        "if (Test-Path '$escStage') { Remove-Item -Recurse -Force '$escStage' }\n" +
                                        "Expand-Archive -Path '$escZip' -DestinationPath '$escStage' -Force\n" +
                                        "\$inner = Get-ChildItem -Path '$escStage' -Directory | Select-Object -First 1\n" +
                                        "\$src = if (\$inner -and (Test-Path (Join-Path \$inner.FullName 'pnifox.exe'))) { \$inner.FullName } else { '$escStage' }\n" +
                                        "Copy-Item -Path (Join-Path \$src '*') -Destination '$escAppDir' -Recurse -Force -ErrorAction Stop\n" +
                                        "Remove-Item -Recurse -Force '$escStage' -ErrorAction SilentlyContinue\n" +
                                        "if (Test-Path '$escExe') { Start-Process -FilePath '$escExe'$launchVerb }\n",
                                    Charsets.UTF_8,
                                )
                                val needsDirElevation = !WindowsPrivilegeHelper.isAdministrator() && !appDir.canWrite()
                                if (needsDirElevation) {
                                    val escScript = psScript.absolutePath.replace("'", "''")
                                    ProcessBuilder(
                                        "powershell.exe",
                                        "-NoProfile",
                                        "-WindowStyle",
                                        "Hidden",
                                        "-Command",
                                        "Start-Process -FilePath 'powershell.exe' -ArgumentList @('-NoProfile','-ExecutionPolicy','Bypass','-WindowStyle','Hidden','-File','$escScript') -Verb RunAs",
                                    ).start()
                                } else {
                                    ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", psScript.absolutePath).start()
                                }
                            } else {
                                ProcessBuilder("explorer.exe", "/select,${file.absolutePath}").start()
                            }
                        }
                        kotlinx.coroutines.delay(500L)
                        kotlin.system.exitProcess(0)
                    } else {
                        if (isDeb && File("/usr/bin/pkexec").exists() && (File("/usr/bin/dpkg").exists() || File("/usr/bin/apt-get").exists())) {
                            controller.disconnectSync(updateState = true)
                            val cmd = if (File("/usr/bin/apt-get").exists()) {
                                listOf("pkexec", "env", "DEBIAN_FRONTEND=noninteractive", "apt-get", "install", "-y", file.absolutePath)
                            } else {
                                listOf("pkexec", "env", "DEBIAN_FRONTEND=noninteractive", "dpkg", "-i", file.absolutePath)
                            }
                            val proc = ProcessBuilder(cmd)
                                .redirectErrorStream(true)
                                .start()
                            scope.launch(Dispatchers.IO) {
                                val outBuf = StringBuilder()
                                val reader = Thread {
                                    runCatching {
                                        proc.inputStream.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                                            if (outBuf.length < 4096) outBuf.appendLine(line)
                                        }
                                    }
                                }.apply { isDaemon = true; start() }
                                val finished = runCatching { proc.waitFor(180, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(false)
                                if (!finished) runCatching { proc.destroyForcibly() }
                                runCatching { reader.join(1_000L) }
                                val exitCode = if (finished) runCatching { proc.exitValue() }.getOrDefault(-1) else -1
                                if (exitCode == 0) {
                                    setBanner("بسته deb نصب شد — برای استفاده از نسخه جدید، برنامه را یک‌بار ببندید و باز کنید.")
                                } else {
                                    setBanner("نصب deb ناموفق بود (کد $exitCode). دستی نصب کنید: sudo dpkg -i ${file.absolutePath} ${outBuf.toString().take(120)}")
                                }
                            }
                            setBanner("در حال نصب بسته deb...")
                        } else {
                            WindowsSecurityHelper.openLocalPath(file.parentFile.absolutePath)
                            setBanner("فایل آپدیت ذخیره شد: ${file.absolutePath}")
                        }
                    }
                }.onFailure { err ->
                    flags.value = flags.value.copy(
                        updateDownloadState = UpdateDownloadState.Error("خطا در اجرای نصب: ${err.message}"),
                    )
                }
            }.onFailure { err ->
                flags.value = flags.value.copy(
                    updateDownloadState = UpdateDownloadState.Error("خطا در دانلود آپدیت: ${err.message}"),
                    statusBanner = "خطا در دانلود آپدیت",
                )
            }
        }
    }

    private val firefoxStateGen = java.util.concurrent.atomic.AtomicLong(0L)

    private fun updateFirefox(transform: (DesktopFirefoxState) -> DesktopFirefoxState) {
        flags.update { it.copy(firefox = transform(it.firefox)) }
    }

    fun initFirefoxPanel() {
        scope.launch(Dispatchers.IO) {
            updateFirefox { it.copy(isLoading = true) }
            val ok = controller.ensureFirefoxPanelRunning()
            if (!ok) {
                val otherConnected = controller.tunnelState.value is TunnelState.Connected ||
                    controller.tunnelState.value is TunnelState.Connecting
                val msg = if (otherConnected) {
                    "پورت 10820 در اختیار اتصال فعال دیگر است؛ برای مدیریت حساب فایرفاکس ابتدا اتصال فعلی را قطع کنید."
                } else {
                    "هسته ${if (WindowsPrivilegeHelper.isWindows()) "firefox-vpn-core.exe" else "firefox-vpn-core"} در پوشه باینری‌ها پیدا نشد."
                }
                updateFirefox {
                    it.copy(
                        daemonReady = false,
                        isLoading = false,
                        bannerMessage = msg,
                        bannerIsError = true,
                    )
                }
                return@launch
            }
            updateFirefox { it.copy(daemonReady = true) }
            refreshFirefoxInternal()
        }
    }

    fun refreshFirefoxPanel() {
        scope.launch(Dispatchers.IO) {
            updateFirefox { it.copy(isLoading = true) }
            controller.ensureFirefoxPanelRunning()
            refreshFirefoxInternal()
        }
    }

    private suspend fun refreshFirefoxInternal() {
        val gen = firefoxStateGen.incrementAndGet()
        val st = firefoxClient.getStatus().getOrNull()
        val accs = firefoxClient.getAccounts().getOrNull()
        val locs = firefoxClient.getLocations().getOrNull()
        val cfg = firefoxClient.getSettings().getOrNull()
        if (firefoxStateGen.get() != gen) return
        val anyOk = st != null || accs != null || locs != null || cfg != null
        updateFirefox { cur ->
            cur.copy(
                daemonReady = anyOk,
                isLoading = false,
                status = st ?: cur.status,
                accounts = accs ?: cur.accounts,
                locations = locs ?: cur.locations,
                coreSettings = cfg ?: cur.coreSettings,
            )
        }
    }

    fun refreshFirefoxQuotaAndStatus() {
        scope.launch(Dispatchers.IO) {
            val st = firefoxClient.getStatus().getOrNull()
            val accs = firefoxClient.getAccounts().getOrNull()
            if (st != null || accs != null) {
                updateFirefox { cur ->
                    cur.copy(
                        status = st ?: cur.status,
                        accounts = accs ?: cur.accounts,
                    )
                }
            }
        }
    }

    fun startFirefoxSignIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            updateFirefox { it.copy(bannerMessage = "ایمیل و رمز عبور موزیلا را وارد کنید.", bannerIsError = true) }
            return
        }
        scope.launch(Dispatchers.IO) {
            updateFirefox { it.copy(isSubmittingSignIn = true, bannerMessage = "", bannerIsError = false) }
            val panelOk = controller.ensureFirefoxPanelRunning()
            if (!panelOk) {
                updateFirefox {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = "پنل داخلی فایرفاکس آماده نیست (اگر به هسته دیگری وصل هستید ابتدا آن را قطع کنید).",
                        bannerIsError = true,
                    )
                }
                return@launch
            }
            firefoxClient.startSignIn(email, password).onSuccess { session ->
                updateFirefox { it.copy(isSubmittingSignIn = false, signIn = session) }
                pollFirefoxSignIn(session.id)
            }.onFailure { err ->
                updateFirefox {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = err.message ?: "خطا در شروع ورود به حساب موزیلا",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun submitFirefoxSignInAnswer(value: String) {
        val id = flags.value.firefox.signIn?.id.orEmpty()
        if (id.isBlank() || value.isBlank()) return
        scope.launch(Dispatchers.IO) {
            updateFirefox { it.copy(isSubmittingSignIn = true) }
            firefoxClient.answerSignIn(id, value).onSuccess { session ->
                updateFirefox { it.copy(isSubmittingSignIn = false, signIn = session) }
                pollFirefoxSignIn(session.id)
            }.onFailure { err ->
                updateFirefox {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = err.message ?: "خطا در ارسال کد تایید",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun cancelFirefoxSignIn() {
        val id = flags.value.firefox.signIn?.id.orEmpty()
        firefoxSignInPollJob?.cancel()
        updateFirefox { it.copy(signIn = null, isSubmittingSignIn = false) }
        if (id.isNotBlank()) {
            scope.launch(Dispatchers.IO) { firefoxClient.cancelSignIn(id) }
        }
    }

    private fun pollFirefoxSignIn(id: String) {
        firefoxSignInPollJob?.cancel()
        firefoxSignInPollJob = scope.launch(Dispatchers.IO) {
            var consecutiveErrors = 0
            repeat(180) {
                kotlinx.coroutines.delay(900L)
                val next = firefoxClient.getSignIn(id).getOrNull()
                if (next == null) {
                    consecutiveErrors++
                    if (consecutiveErrors >= 3) {
                        updateFirefox {
                            it.copy(
                                signIn = null,
                                isSubmittingSignIn = false,
                                bannerMessage = "ارتباط با هسته داخلی فایرفاکس قطع شد؛ دوباره تلاش کنید.",
                                bannerIsError = true,
                            )
                        }
                        return@launch
                    }
                    return@repeat
                }
                consecutiveErrors = 0
                updateFirefox { it.copy(signIn = next) }
                when (next.step) {
                    "done" -> {
                        updateFirefox {
                            it.copy(
                                signIn = null,
                                bannerMessage = "حساب موزیلا با موفقیت اضافه شد!",
                                bannerIsError = false,
                            )
                        }
                        refreshFirefoxInternal()
                        return@launch
                    }
                    "failed" -> {
                        updateFirefox {
                            it.copy(
                                bannerMessage = FirefoxPanelClient.translateSignInErrorFa(next),
                                bannerIsError = true,
                            )
                        }
                        return@launch
                    }
                    "cancelled" -> {
                        updateFirefox { it.copy(signIn = null) }
                        return@launch
                    }
                    "need_email_code", "need_totp", "need_unblock_code", "need_captcha" -> return@launch
                }
            }
            updateFirefox {
                it.copy(
                    isSubmittingSignIn = false,
                    bannerMessage = "مهلت انتظار برای ورود به حساب موزیلا تمام شد؛ دوباره تلاش کنید.",
                    bannerIsError = true,
                )
            }
        }
    }

    fun activateFirefoxAccount(id: String) {
        scope.launch(Dispatchers.IO) {
            firefoxClient.activateAccount(id).onSuccess {
                updateFirefox { it.copy(bannerMessage = "حساب فعال تغییر کرد.", bannerIsError = false) }
                refreshFirefoxInternal()
            }.onFailure { err ->
                updateFirefox { it.copy(bannerMessage = err.message ?: "خطا در تغییر حساب", bannerIsError = true) }
            }
        }
    }

    fun refreshFirefoxAccountQuota(id: String) {
        scope.launch(Dispatchers.IO) {
            firefoxClient.refreshAccount(id).onSuccess {
                updateFirefox { it.copy(bannerMessage = "حجم حساب بروزرسانی شد.", bannerIsError = false) }
                refreshFirefoxInternal()
            }.onFailure { err ->
                updateFirefox { it.copy(bannerMessage = err.message ?: "خطا در بروزرسانی حجم", bannerIsError = true) }
            }
        }
    }

    fun removeFirefoxAccount(id: String) {
        scope.launch(Dispatchers.IO) {
            firefoxClient.removeAccount(id).onSuccess {
                updateFirefox { it.copy(bannerMessage = "حساب حذف شد.", bannerIsError = false) }
                refreshFirefoxInternal()
            }.onFailure { err ->
                updateFirefox { it.copy(bannerMessage = err.message ?: "خطا در حذف حساب", bannerIsError = true) }
            }
        }
    }

    fun selectFirefoxLocation(countryCodeOrMode: String, displayLabel: String) {
        scope.launch(Dispatchers.IO) {
            firefoxClient.setLocation(countryCodeOrMode).onSuccess {
                updateFirefox { it.copy(bannerMessage = "کشور روی «$displayLabel» تنظیم شد.", bannerIsError = false) }
                kotlinx.coroutines.delay(400L)
                refreshFirefoxInternal()
            }.onFailure { err ->
                updateFirefox { it.copy(bannerMessage = err.message ?: "خطا در تغییر کشور", bannerIsError = true) }
            }
        }
    }

    fun pingAllFirefoxLocations() {
        if (flags.value.firefox.isPingingLocations) return
        if (flags.value.firefox.accounts.isEmpty()) {
            updateFirefox {
                it.copy(
                    bannerMessage = "برای تست پینگ سرورها ابتدا یک حساب موزیلا اضافه کنید.",
                    bannerIsError = true,
                )
            }
            return
        }
        scope.launch(Dispatchers.IO) {
            updateFirefox {
                it.copy(
                    isPingingLocations = true,
                    bannerMessage = "در حال تست پینگ واقعی همه کشورها...",
                    bannerIsError = false,
                )
            }
            firefoxClient.pingAllLocations(fresh = true).onSuccess { locs ->
                val sorted = locs.sortedWith(
                    compareBy<FirefoxLocationInfo>(
                        { if (it.pingMs > 0L && it.pingError.isBlank()) 0 else if (it.pingError.isBlank()) 1 else 2 },
                        { if (it.pingMs > 0L) it.pingMs else Long.MAX_VALUE },
                        { it.name },
                    ),
                )
                val working = sorted.filter { it.pingMs > 0L && it.pingError.isBlank() }
                val best = working.firstOrNull()
                val setLocResult = if (best != null) firefoxClient.setLocation(best.code) else null
                val appliedBest = best != null && setLocResult?.isSuccess == true
                updateFirefox {
                    it.copy(
                        isPingingLocations = false,
                        locations = if (sorted.isNotEmpty()) sorted else it.locations,
                        bannerMessage = when {
                            appliedBest -> "سالم‌ترین کشور برای نت شما خودکار انتخاب شد: ${best!!.flagEmoji} ${best.name} (${best.pingMs} ms) • ${working.size} کشور سالم پیدا شد."
                            best != null -> "سالم‌ترین کشور (${best.flagEmoji} ${best.name}) پیدا شد اما تغییر لوکیشن ناموفق بود: ${setLocResult?.exceptionOrNull()?.message ?: "خطای نامشخص"}"
                            else -> "تست پینگ انجام شد اما کشوری مستقیم جواب نداد. کلید «حالت ایرانسل (پل خودکار Aether)» را روشن کنید."
                        },
                        bannerIsError = !appliedBest,
                    )
                }
                if (appliedBest) {
                    kotlinx.coroutines.delay(350L)
                    refreshFirefoxInternal()
                }
            }.onFailure { err ->
                updateFirefox {
                    it.copy(
                        isPingingLocations = false,
                        bannerMessage = err.message ?: "برای تست پینگ، ابتدا یک بار اتصال را برقرار کنید یا حساب را چک کنید.",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun updateFirefoxCoreSettings(transport: String, ipVersion: String, helloSplit: String) {
        scope.launch(Dispatchers.IO) {
            updateFirefox { it.copy(isSavingSettings = true) }
            firefoxClient.updateSettings(transport, ipVersion, helloSplit).onSuccess {
                val ffActive = (controller.tunnelState.value as? TunnelState.Connected)?.section == ActiveSectionEngine.FIREFOX_VPN
                updateFirefox {
                    it.copy(
                        isSavingSettings = false,
                        coreSettings = it.coreSettings.copy(transport = transport, ipVersion = ipVersion, helloSplit = helloSplit),
                        bannerMessage = if (ffActive) {
                            "تنظیمات اتصال فایرفاکس ذخیره شد — در حال اتصال مجدد..."
                        } else {
                            "تنظیمات اتصال فایرفاکس ذخیره و اعمال شد."
                        },
                        bannerIsError = false,
                    )
                }
                if (ffActive) {
                    controller.reconnectActive()
                } else {
                    kotlinx.coroutines.delay(300L)
                    refreshFirefoxInternal()
                }
            }.onFailure { err ->
                updateFirefox {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = err.message ?: "خطا در ذخیره تنظیمات",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun updateFirefoxRelaySettings(
        apiRelay: String,
        apiRelayEnabled: Boolean,
        sharedRelayEnabled: Boolean,
        apiRelayEch: String = flags.value.firefox.coreSettings.apiRelayEch,
        edge: String = flags.value.firefox.coreSettings.edge,
    ) {
        if (flags.value.firefox.isSavingSettings) return
        scope.launch(Dispatchers.IO) {
            val cur = flags.value.firefox.coreSettings
            updateFirefox { it.copy(isSavingSettings = true) }
            firefoxClient.updateSettings(
                transport = cur.transport,
                ipVersion = cur.ipVersion,
                helloSplit = cur.helloSplit,
                apiRelay = apiRelay,
                apiRelayEnabled = apiRelayEnabled,
                sharedRelayEnabled = sharedRelayEnabled,
                apiRelayEch = apiRelayEch,
                edge = edge,
            ).onSuccess {
                updateFirefox {
                    it.copy(
                        isSavingSettings = false,
                        coreSettings = cur.copy(
                            apiRelay = apiRelay.trim(),
                            apiRelayEnabled = apiRelayEnabled,
                            sharedRelayEnabled = sharedRelayEnabled,
                            apiRelayEch = apiRelayEch.trim().ifBlank { "on" },
                            edge = edge.trim(),
                        ),
                        bannerMessage = if ((controller.tunnelState.value as? TunnelState.Connected)?.section == ActiveSectionEngine.FIREFOX_VPN) {
                            "تنظیمات رله و آی‌پی تمیز ذخیره شد — در حال اتصال مجدد..."
                        } else {
                            "تنظیمات رله و آی‌پی تمیز ذخیره شد."
                        },
                        bannerIsError = false,
                    )
                }
                if ((controller.tunnelState.value as? TunnelState.Connected)?.section == ActiveSectionEngine.FIREFOX_VPN) {
                    controller.reconnectActive()
                } else {
                    kotlinx.coroutines.delay(300L)
                    refreshFirefoxInternal()
                }
            }.onFailure { err ->
                updateFirefox {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = err.message ?: "خطا در ذخیره رله شخصی",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun testFirefoxRelay(url: String) {
        scope.launch(Dispatchers.IO) {
            updateFirefox { it.copy(isSavingSettings = true, bannerMessage = "در حال تست رله شخصی...", bannerIsError = false) }
            firefoxClient.testRelay(url.ifBlank { null }).onSuccess { msg ->
                updateFirefox {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = msg,
                        bannerIsError = msg.contains("ناموفق"),
                    )
                }
            }.onFailure { err ->
                updateFirefox {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = err.message ?: "خطا در تست رله",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun openMozillaCreateAccount() {
        openExternal("https://accounts.firefox.com/")
    }

    fun openFirefoxAccountPanel() {
        scope.launch(Dispatchers.IO) {
            val ok = controller.ensureFirefoxPanelRunning()
            if (ok) {
                setBanner("پنل حساب موزیلا روی 127.0.0.1:10820 باز شد")
                openExternal("http://127.0.0.1:10820/app/")
            } else {
                setBanner("هسته ${if (WindowsPrivilegeHelper.isWindows()) "firefox-vpn-core.exe" else "firefox-vpn-core"} در پوشه باینری‌ها پیدا نشد")
            }
        }
    }

    private val protonStateGen = java.util.concurrent.atomic.AtomicLong(0L)
    private var protonAsyncJob: Job? = null

    fun refreshProtonStatus(forceNetwork: Boolean = false) {
        if (forceNetwork && flags.value.isRefreshingProton) return
        val gen = protonStateGen.incrementAndGet()
        protonAsyncJob?.cancel()
        protonAsyncJob = scope.launch {
            if (forceNetwork) {
                flags.update { it.copy(isRefreshingProton = true, protonLoginError = "") }
                val liveRes = controller.refreshProtonAccount()
                val st = liveRes.getOrElse { controller.getProtonAccountStatus() }
                val srvs = if (st.loggedIn) {
                    controller.fetchProtonServers(store.stateFlow.value.appSettings.protonCountry).getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (protonStateGen.get() == gen) {
                    flags.update { it.copy(isRefreshingProton = false, protonStatus = st, protonServers = srvs) }
                    val isFa = store.stateFlow.value.appSettings.language == ir.pnifox.core.model.AppLanguage.PERSIAN
                    liveRes.fold(
                        onSuccess = {
                            setBanner(
                                if (isFa) "لیست سرورهای پروتون به‌روزرسانی شد (${srvs.size} سرور)"
                                else "Proton servers refreshed (${srvs.size} servers)",
                            )
                        },
                        onFailure = { err ->
                            setBanner(
                                if (isFa) "خطا در به‌روزرسانی آنلاین پروتون (لیست کش‌شده حفظ شد): ${err.message ?: "اتصال برقرار نشد"}"
                                else "Online refresh failed (cached list kept): ${err.message ?: "unreachable"}",
                            )
                        },
                    )
                }
            } else {
                val st = controller.getProtonAccountStatus()
                val srvs = if (st.loggedIn) {
                    controller.fetchProtonServers(store.stateFlow.value.appSettings.protonCountry).getOrDefault(emptyList())
                } else {
                    emptyList()
                }
                if (protonStateGen.get() == gen) {
                    flags.update { it.copy(protonStatus = st, protonServers = srvs) }
                }
            }
        }
    }

    fun loginProton(username: String, password: String, totp: String = "") {
        if (flags.value.isLoggingInProton) return
        val cleanUser = username.trim()
        val cleanTotp = totp.trim()
        if (cleanUser.isBlank() || password.isBlank()) {
            flags.update { it.copy(protonLoginError = "Username and password are required.") }
            return
        }
        if (cleanTotp.isNotEmpty() && (cleanTotp.length != 6 || !cleanTotp.all { it.isDigit() })) {
            flags.update { it.copy(protonLoginError = "2FA code must be exactly 6 digits.") }
            return
        }
        val gen = protonStateGen.incrementAndGet()
        protonAsyncJob?.cancel()
        protonAsyncJob = scope.launch {
            flags.update { it.copy(isLoggingInProton = true, protonLoginError = "") }
            val res = controller.loginProtonAccount(cleanUser, password, cleanTotp)
            if (protonStateGen.get() != gen) {
                flags.update { it.copy(isLoggingInProton = false) }
                return@launch
            }
            res.fold(
                onSuccess = { st ->
                    val srvs = controller.fetchProtonServers(store.stateFlow.value.appSettings.protonCountry).getOrDefault(emptyList())
                    if (protonStateGen.get() == gen) {
                        flags.update { it.copy(isLoggingInProton = false, protonStatus = st, protonServers = srvs, protonLoginError = "") }
                    }
                },
                onFailure = { err ->
                    flags.update { it.copy(isLoggingInProton = false, protonLoginError = err.message ?: "Login failed") }
                },
            )
        }
    }

    fun logoutProton() {
        protonStateGen.incrementAndGet()
        protonAsyncJob?.cancel()
        scope.launch {
            controller.logoutProtonAccount()
            flags.update {
                it.copy(
                    isLoggingInProton = false,
                    protonStatus = ir.pnifox.core.model.ProtonAccountStatus(),
                    protonServers = emptyList(),
                    protonLoginError = "",
                )
            }
        }
    }

    fun setProtonCountry(code: String) {
        val cc = code.trim().uppercase().ifBlank { "AUTO" }
        store.updateAppSettings { it.copy(protonCountry = cc, protonServerName = "") }
        if (flags.value.protonStatus.loggedIn) {
            val gen = protonStateGen.incrementAndGet()
            protonAsyncJob?.cancel()
            protonAsyncJob = scope.launch {
                val srvs = controller.fetchProtonServers(cc).getOrDefault(emptyList())
                if (protonStateGen.get() == gen) {
                    flags.update { it.copy(protonServers = srvs) }
                }
            }
        }
    }

    fun setProtonServerName(name: String) {
        store.updateAppSettings { it.copy(protonServerName = name.trim()) }
    }

    fun setProtonTransportMode(mode: String) {
        val clean = AppSettings.normalizeProtonTransportMode(mode)
        store.updateAppSettings { it.copy(protonTransportMode = clean) }
    }

    fun setProtonProtocol(protocol: String) {
        store.updateAppSettings {
            it.copy(protonTransportMode = AppSettings.combineProtonTransportMode(protocol, it.effectiveProtonChain()))
        }
    }

    fun setProtonChain(chain: String) {
        store.updateAppSettings {
            it.copy(protonTransportMode = AppSettings.combineProtonTransportMode(it.effectiveProtonProtocol(), chain))
        }
    }

    fun updateChainBridgeSettings(block: (ir.pnifox.core.model.ChainBridgeSettings) -> ir.pnifox.core.model.ChainBridgeSettings) {
        store.updateAppSettings { it.copy(chainBridgeSettings = block(it.chainBridgeSettings)) }
    }
    fun refreshTunnelBearState() {
        scope.launch {
            val (email, pass) = controller.loadTunnelBearCredentials()
            val servers = controller.listTunnelBearServers()
            flags.update {
                it.copy(
                    tunnelBearEmail = email,
                    tunnelBearHasCredentials = email.isNotBlank() && pass.isNotBlank(),
                    tunnelBearServers = servers,
                )
            }
        }
    }

    fun saveTunnelBearCredentials(email: String, password: String) {
        val cleanEmail = email.trim()
        if (cleanEmail.isBlank() || password.isBlank()) {
            flags.update { it.copy(tunnelBearError = "Email and password are required.") }
            return
        }
        scope.launch {
            runCatching { controller.saveTunnelBearCredentials(cleanEmail, password) }
                .onSuccess {
                    flags.update {
                        it.copy(
                            tunnelBearEmail = cleanEmail,
                            tunnelBearHasCredentials = true,
                            tunnelBearError = "",
                            tunnelBearMessage = "TunnelBear credentials saved.",
                        )
                    }
                }
                .onFailure { err ->
                    flags.update { it.copy(tunnelBearError = err.message ?: "Failed to save credentials") }
                }
        }
    }

    fun clearTunnelBearCredentials() {
        scope.launch {
            controller.clearTunnelBearCredentials()
            flags.update {
                it.copy(
                    tunnelBearEmail = "",
                    tunnelBearHasCredentials = false,
                    tunnelBearError = "",
                    tunnelBearMessage = "Saved credentials cleared.",
                )
            }
        }
    }

    fun clearTunnelBearConfigs() {
        scope.launch {
            controller.clearTunnelBearConfigs()
            store.updateAppSettings { it.copy(tunnelBearServerId = "", tunnelBearCountry = "AUTO") }
            flags.update {
                it.copy(
                    tunnelBearServers = emptyList(),
                    tunnelBearError = "",
                    tunnelBearMessage = "Imported TunnelBear configs cleared.",
                )
            }
        }
    }

    fun downloadTunnelBearBundle() {
        if (flags.value.tunnelBearBusy) return
        scope.launch {
            flags.update { it.copy(tunnelBearBusy = true, tunnelBearError = "", tunnelBearMessage = "") }
            val connectedState = controller.tunnelState.value as? TunnelState.Connected
            val activeSocksPort = if (connectedState != null &&
                connectedState.section != ActiveSectionEngine.DNS &&
                connectedState.section != ActiveSectionEngine.GAMING
            ) {
                connectedState.localSocksPort.takeIf { it in 1024..65535 }
                    ?: store.stateFlow.value.aetherSettings.localSocksPort.takeIf { it in 1024..65535 }
            } else {
                null
            }
            val res = controller.downloadTunnelBearZip(socksPortOverride = activeSocksPort)
            res.fold(
                onSuccess = { list ->
                    flags.update {
                        it.copy(
                            tunnelBearBusy = false,
                            tunnelBearServers = list,
                            tunnelBearError = "",
                            tunnelBearMessage = "Downloaded ${list.size} TunnelBear servers.",
                        )
                    }
                },
                onFailure = { err ->
                    val rawMsg = err.message.orEmpty()
                    val friendly = if (activeSocksPort == null) {
                        "دانلود مستقیم ناموفق بود (${rawMsg.ifBlank { "Timeout / DNS فیلتر" }}). ابتدا یکی از تب‌های VPN (مثل Firefox VPN یا Aether) را وصل کنید و دوباره بزنید، یا فایل openvpn.zip را دستی ایمپورت کنید."
                    } else {
                        rawMsg.ifBlank { "Download failed via 127.0.0.1:$activeSocksPort. Retry or import openvpn.zip manually." }
                    }
                    flags.update {
                        it.copy(
                            tunnelBearBusy = false,
                            tunnelBearError = friendly,
                        )
                    }
                },
            )
        }
    }

    fun importTunnelBearFile(file: File) {
        if (flags.value.tunnelBearBusy) return
        scope.launch {
            flags.update { it.copy(tunnelBearBusy = true, tunnelBearError = "", tunnelBearMessage = "") }
            val res = controller.importTunnelBearFile(file)
            res.fold(
                onSuccess = { list ->
                    flags.update {
                        it.copy(
                            tunnelBearBusy = false,
                            tunnelBearServers = list,
                            tunnelBearError = "",
                            tunnelBearMessage = "Imported ${list.size} server(s) from ${file.name}.",
                        )
                    }
                },
                onFailure = { err ->
                    flags.update {
                        it.copy(
                            tunnelBearBusy = false,
                            tunnelBearError = err.message ?: "Import failed.",
                        )
                    }
                },
            )
        }
    }

    fun setTunnelBearCountry(code: String) {
        val cc = code.trim().uppercase().ifBlank { "AUTO" }
        store.updateAppSettings { it.copy(tunnelBearCountry = cc, tunnelBearServerId = "") }
    }

    fun selectTunnelBearServer(serverId: String) {
        store.updateAppSettings { it.copy(tunnelBearServerId = serverId.trim()) }
    }

    fun setTunnelBearTransportMode(mode: String) {
        val clean = when (mode.trim().lowercase()) {
            "direct" -> "direct"
            "warp" -> "warp"
            else -> "openrung"
        }
        store.updateAppSettings { it.copy(tunnelBearTransportMode = clean) }
    }

    fun setTunnelBearProtocolOverride(proto: String) {
        val clean = when (proto.trim().lowercase()) {
            "tcp" -> "tcp"
            "udp" -> "udp"
            else -> "auto"
        }
        store.updateAppSettings { it.copy(tunnelBearProtocolOverride = clean) }
    }


    private var openRungProbeJob: Job? = null
    private val openRungProbeGen = java.util.concurrent.atomic.AtomicLong(0L)

    fun setOpenRungCountry(code: String) {
        val normalized = code.trim().uppercase().ifBlank { "AUTO" }
        openRungProbeJob?.cancel()
        openRungProbeGen.incrementAndGet()
        flags.update { it.copy(isProbingOpenRung = false, openRungRelays = emptyList(), openRungProbeError = "") }
        store.updateAppSettings { it.copy(openRungCountry = normalized, openRungRelayId = "") }
        val cur = controller.tunnelState.value
        if (cur is TunnelState.Connected && cur.section == ActiveSectionEngine.OPENRUNG) {
            setBanner("OpenRung country updated to $normalized — reconnect to apply.")
        }
    }

    fun setOpenRungRelayId(relayId: String) {
        val clean = ir.pnifox.core.vpn.ChainBridgeArgBuilder.sanitizeCliValue(relayId)
        store.updateAppSettings { it.copy(openRungRelayId = clean) }
        val cur = controller.tunnelState.value
        if (cur is TunnelState.Connected && cur.section == ActiveSectionEngine.OPENRUNG) {
            setBanner("OpenRung relay selection updated — reconnect to apply.")
        }
    }

    fun setOpenRungTransportMode(mode: String) {
        val normalized = when (mode.trim().lowercase()) {
            "reality", "direct" -> "direct"
            "wss" -> "wss"
            else -> "auto"
        }
        openRungProbeJob?.cancel()
        openRungProbeGen.incrementAndGet()
        flags.update { it.copy(isProbingOpenRung = false, openRungRelays = emptyList(), openRungProbeError = "") }
        store.updateAppSettings { it.copy(openRungTransportMode = normalized, openRungRelayId = "") }
        val cur = controller.tunnelState.value
        if (cur is TunnelState.Connected && cur.section == ActiveSectionEngine.OPENRUNG) {
            setBanner("OpenRung transport updated to $normalized — reconnect to apply.")
        }
    }

    fun refreshOpenRungRelays() {
        openRungProbeJob?.cancel()
        val gen = openRungProbeGen.incrementAndGet()
        val country = store.stateFlow.value.appSettings.openRungCountry
        openRungProbeJob = scope.launch {
            flags.update { it.copy(isProbingOpenRung = true, openRungProbeError = "") }
            val res = controller.fetchOpenRungRelays(country)
            if (openRungProbeGen.get() != gen) return@launch
            flags.update { cur ->
                res.fold(
                    onSuccess = { list -> cur.copy(isProbingOpenRung = false, openRungRelays = list, openRungProbeError = "") },
                    onFailure = { err -> cur.copy(isProbingOpenRung = false, openRungProbeError = err.message ?: "Probe failed") },
                )
            }
        }
    }

    fun openExternal(url: String) {
        WindowsSecurityHelper.openExternalUrl(url).onFailure { err ->
            setBanner("Could not open link: ${err.message}")
        }
    }

    fun relaunchAsAdmin(onBeforeExit: (() -> Unit)? = null) {
        scope.launch(Dispatchers.IO) {
            WindowsPrivilegeHelper.relaunchAsAdministrator(
                waitForUacDecision = true,
                dataDirPath = store.dataDir.absolutePath,
            )
                .onSuccess {
                    onBeforeExit?.invoke()
                    controller.disconnect()
                    System.exit(0)
                }
                .onFailure { setBanner("Elevation cancelled or failed: ${it.message}") }
        }
    }

    fun pickFirstLaunchLanguage(lang: AppLanguage) {
        store.updateAppSettings { it.copy(language = lang, hasSelectedLanguage = true) }
    }

    fun markTelegramPromptSeen() {
        store.updateAppSettings { it.copy(hasPromptedTelegramJoin = true) }
    }
}
