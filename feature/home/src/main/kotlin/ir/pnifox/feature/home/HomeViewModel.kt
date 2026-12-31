package ir.pnifox.feature.home

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AetherIdentityTarget
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.RecoveryAction
import ir.pnifox.core.model.ScenarioGoalId
import ir.pnifox.core.model.ScenarioProfile
import ir.pnifox.core.model.TransportMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.network.WarpKeyClient
import ir.pnifox.core.vpn.AetherArgBuilder
import ir.pnifox.core.vpn.AetherIdentityFilesState
import ir.pnifox.core.vpn.CdnEdgeAutoResolver
import ir.pnifox.core.vpn.EchBootstrapResolver
import ir.pnifox.core.vpn.JvmCdnScanner
import ir.pnifox.core.vpn.LogEntry
import ir.pnifox.core.vpn.LogLevel
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.NativeProcessManager
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

data class HomeUiState(
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val appSettings: AppSettings = AppSettings(),
    val aetherSettings: AetherSettings = AetherSettings(),
    val identitiesState: AetherIdentityFilesState = AetherIdentityFilesState(false, false, false),
    val commandPreview: String = "",
    val selectedKeyTarget: AetherIdentityTarget = AetherIdentityTarget.ALL,
    val isRegisteringKeys: Boolean = false,
    val isTestingPing: Boolean = false,
    val isFetchingEch: Boolean = false,
    val isScanningCdnEdges: Boolean = false,
    val isScanningAkamai: Boolean = false,
    val isScanningMasqueSni: Boolean = false,
    val masqueSniStatusMsg: String? = null,
    val masqueSniResults: List<ir.pnifox.core.vpn.MasqueSniProbeResult> = emptyList(),
    val selectedScenario: ScenarioGoalId? = null,
    val keyActionMessage: String? = null,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val logs: List<LogEntry> = emptyList(),
)

private data class AetherRuntimeTuple(
    val selectedKeyTarget: AetherIdentityTarget = AetherIdentityTarget.ALL,
    val isRegisteringKeys: Boolean = false,
    val isTestingPing: Boolean = false,
    val isFetchingEch: Boolean = false,
    val isScanningCdnEdges: Boolean = false,
    val isScanningAkamai: Boolean = false,
    val isScanningMasqueSni: Boolean = false,
    val masqueSniStatusMsg: String? = null,
    val masqueSniResults: List<ir.pnifox.core.vpn.MasqueSniProbeResult> = emptyList(),
    val keyActionMessage: String? = null,
    val identities: AetherIdentityFilesState = AetherIdentityFilesState(false, false, false),
)

private data class HomeTrafficTuple(
    val rxSpeedBps: Long,
    val txSpeedBps: Long,
    val sessionRx: Long,
    val sessionTx: Long,
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val vpnController: VpnController,
    private val processManager: NativeProcessManager,
    private val warpKeyClient: WarpKeyClient,
    private val aetherArgBuilder: AetherArgBuilder,
    private val preferencesRepo: PreferencesRepository,
    private val dataRepo: PnifoxDataRepository,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {

    private val aetherRuntime = MutableStateFlow(
        AetherRuntimeTuple(identities = processManager.inspectAetherIdentities()),
    )

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx ->
        HomeTrafficTuple(rx, tx, sRx, sTx)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        vpnController.tunnelState,
        preferencesRepo.appSettingsFlow,
        preferencesRepo.aetherSettingsFlow,
        preferencesRepo.selectedScenarioIdFlow,
        aetherRuntime,
        trafficFlow,
        logRingBuffer.logsFlow,
    ) { values ->
        val state = values[0] as TunnelState
        val app = values[1] as AppSettings
        val aether = values[2] as AetherSettings
        val scenario = values[3] as ScenarioGoalId?
        val rt = values[4] as AetherRuntimeTuple
        val traffic = values[5] as HomeTrafficTuple
        @Suppress("UNCHECKED_CAST")
        val logList = values[6] as List<LogEntry>

        val psiphonDat = File(context.filesDir, "aether/psiphon_servers.dat").absolutePath
        HomeUiState(
            tunnelState = state,
            appSettings = app,
            aetherSettings = aether,
            identitiesState = rt.identities,
            commandPreview = aetherArgBuilder.formatCommandPreview(app, aether, psiphonDat),
            selectedKeyTarget = rt.selectedKeyTarget,
            isRegisteringKeys = rt.isRegisteringKeys,
            isTestingPing = rt.isTestingPing,
            isFetchingEch = rt.isFetchingEch,
            isScanningCdnEdges = rt.isScanningCdnEdges,
            isScanningAkamai = rt.isScanningAkamai,
            isScanningMasqueSni = rt.isScanningMasqueSni,
            masqueSniStatusMsg = rt.masqueSniStatusMsg,
            masqueSniResults = rt.masqueSniResults,
            selectedScenario = scenario,
            keyActionMessage = rt.keyActionMessage,
            rxSpeedBps = traffic.rxSpeedBps,
            txSpeedBps = traffic.txSpeedBps,
            sessionRxBytes = traffic.sessionRx,
            sessionTxBytes = traffic.sessionTx,
            logs = logList,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun prepareVpnIntent(): Intent? = vpnController.prepareVpnPermissionIntent()

    fun toggleAetherConnection() {
        viewModelScope.launch {
            vpnController.connectOrToggle(ActiveSectionEngine.AETHER)
        }
    }

    fun startAetherAfterPermission() {
        viewModelScope.launch {
            vpnController.startConnection(ActiveSectionEngine.AETHER)
        }
    }

    fun setConnectionMode(mode: ConnectionMode) {
        viewModelScope.launch {
            preferencesRepo.updateAppSettings { it.copy(connectionMode = mode) }
        }
    }

    fun saveCurrentAetherToServers(customName: String = "") {
        viewModelScope.launch {
            val snap = uiState.value
            val uri = ir.pnifox.core.network.ShareLinkParser.encodeAetherShareUri(
                snap.aetherSettings,
                snap.appSettings,
                customName,
            )
            val parsed = ir.pnifox.core.network.ShareLinkParser.parseBatch(uri)
            if (parsed.isNotEmpty()) {
                dataRepo.saveProfiles(parsed)
            }
        }
    }

    fun selectKeyTarget(target: AetherIdentityTarget) {
        aetherRuntime.update { it.copy(selectedKeyTarget = target) }
    }

    fun generateAetherKeys() {
        if (aetherRuntime.value.isRegisteringKeys) return
        val target = aetherRuntime.value.selectedKeyTarget
        val aether = uiState.value.aetherSettings

        viewModelScope.launch {
            aetherRuntime.update {
                it.copy(
                    isRegisteringKeys = true,
                    keyActionMessage = "Registering ${target.label} keys via AETHER core...",
                )
            }

            // Prefer native libaether.so --register so aether*.toml gets full MASQUE cert + WG keys.
            val nativeRes = processManager.runAetherRegister(target, aether)
            if (nativeRes.isSuccess) {
                val ids = processManager.inspectAetherIdentities()
                preferencesRepo.updateAetherSettings {
                    it.copy(
                        masqueAccountRegistered = ids.hasMasqueToml,
                        wgAccountRegistered = ids.hasWgToml,
                        goolAccountRegistered = ids.hasGoolToml,
                    )
                }
                aetherRuntime.update {
                    it.copy(
                        isRegisteringKeys = false,
                        identities = ids,
                        keyActionMessage = "Keys generated and saved to aether config (${nativeRes.getOrNull()}).",
                    )
                }
            } else {
                // Fallback direct WARP registration via Cloudflare API
                val fallbackTags = if (target == AetherIdentityTarget.ALL) {
                    listOf("MASQUE", "WIREGUARD")
                } else {
                    listOf(target.name)
                }
                var savedCount = 0
                var lastDevice = ""
                var lastErr: String? = null
                for (tag in fallbackTags) {
                    warpKeyClient.registerFreshKey(
                        protocolTag = tag,
                        primaryHost = aether.warpApiPrimaryHost,
                        fallbackHost = aether.warpApiFallbackHost,
                    ).onSuccess { key ->
                        dataRepo.saveWarpKey(key)
                        savedCount++
                        lastDevice = key.deviceId.take(8)
                    }.onFailure { err ->
                        lastErr = err.message
                    }
                }
                val ids = processManager.inspectAetherIdentities()
                if (savedCount > 0) {
                    preferencesRepo.updateAetherSettings { cur ->
                        cur.copy(
                            masqueAccountRegistered = ids.hasMasqueToml,
                            wgAccountRegistered = ids.hasWgToml,
                            goolAccountRegistered = ids.hasGoolToml,
                        )
                    }
                    aetherRuntime.update {
                        it.copy(
                            isRegisteringKeys = false,
                            identities = ids,
                            keyActionMessage = "API fallback key(s) saved ($savedCount, $lastDevice); native libaether.so registration still required if .toml is missing.",
                        )
                    }
                } else {
                    aetherRuntime.update {
                        it.copy(
                            isRegisteringKeys = false,
                            identities = ids,
                            keyActionMessage = "Key generation failed: ${nativeRes.exceptionOrNull()?.message ?: lastErr}",
                        )
                    }
                }
            }
        }
    }

    fun resetAetherKeys() {
        if (aetherRuntime.value.isRegisteringKeys) return
        viewModelScope.launch {
            if (uiState.value.tunnelState !is TunnelState.Disconnected) {
                vpnController.disconnect()
            }
            withContext(Dispatchers.IO) {
                processManager.resetAetherIdentities()
            }
            val ids = processManager.inspectAetherIdentities()
            preferencesRepo.updateAetherSettings {
                it.copy(
                    masqueAccountRegistered = ids.hasMasqueToml,
                    wgAccountRegistered = ids.hasWgToml,
                    goolAccountRegistered = ids.hasGoolToml,
                    lastScannedEndpointIp = "",
                )
            }
            val isFa = uiState.value.appSettings.language == ir.pnifox.core.model.AppLanguage.PERSIAN
            aetherRuntime.value = aetherRuntime.value.copy(
                identities = ids,
                keyActionMessage = if (isFa) {
                    "کلیدهای WARP / MASQUE ریست شدند — در اتصال بعدی کلید تازه ساخته می‌شود."
                } else {
                    "WARP / MASQUE keys reset — a fresh key will be registered on next connect."
                },
            )
        }
    }

    fun updateAether(transform: (AetherSettings) -> AetherSettings) {
        val prevTransport = uiState.value.aetherSettings.masqueTransport
        viewModelScope.launch {
            preferencesRepo.updateAetherSettings { cur ->
                val updated = transform(cur)
                if (updated.masqueTransport != prevTransport) {
                    aetherRuntime.update { it.copy(masqueSniResults = emptyList(), masqueSniStatusMsg = null) }
                }
                updated
            }
        }
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            preferencesRepo.updateAppSettings(transform)
        }
    }

    fun testActiveRealPing() {
        if (aetherRuntime.value.isTestingPing) return
        viewModelScope.launch {
            aetherRuntime.value = aetherRuntime.value.copy(isTestingPing = true)
            try {
                vpnController.refreshActiveRealDelay()
            } finally {
                aetherRuntime.value = aetherRuntime.value.copy(isTestingPing = false)
            }
        }
    }

    fun reconnectAether() {
        viewModelScope.launch {
            val st = vpnController.tunnelState.value
            if (st is TunnelState.Connected || st is TunnelState.Connecting) {
                vpnController.disconnect()
                kotlinx.coroutines.delay(400L)
            }
            vpnController.startConnection(ActiveSectionEngine.AETHER)
        }
    }

    fun clearAppliedEndpointIp() {
        updateAether { it.copy(endpointIp = "", scanForEndpoint = true) }
        aetherRuntime.value = aetherRuntime.value.copy(keyActionMessage = "Cleared saved endpoint IP.")
    }

    fun clearAppliedCdnIps() {
        updateAether {
            it.copy(
                psiphonCdnFrontingIps = "",
                lastWorkingCdnIps = "",
                lastWorkingCdnSni = "",
                lastWorkingCdnSet = "",
            )
        }
        aetherRuntime.value = aetherRuntime.value.copy(keyActionMessage = "Cleared saved Akamai / CDN IPs.")
    }

    fun clearAllAppliedIps() {
        updateAether {
            it.copy(
                endpointIp = "",
                scanForEndpoint = true,
                psiphonCdnFrontingIps = "",
                lastWorkingCdnIps = "",
                lastWorkingCdnSni = "",
                lastWorkingCdnSet = "",
            )
        }
        aetherRuntime.value = aetherRuntime.value.copy(keyActionMessage = "Cleared all applied IPs.")
    }

    fun selectRegion(countryCode: String) {
        viewModelScope.launch {
            val clean = countryCode.uppercase()
            preferencesRepo.updateAppSettings { it.copy(regionCode = clean) }
            preferencesRepo.updateAetherSettings { it.copy(psiphonExitCountry = clean) }
        }
    }

    fun enablePsiphonForRegion() {
        applyOneTapPreset(OneTapPreset.WARP_TO_PSIPHON)
    }

    fun testAndSortPsiphonCdnEdges() {
        if (aetherRuntime.value.isScanningCdnEdges || aetherRuntime.value.isScanningAkamai) return
        val aether = uiState.value.aetherSettings
        val tokens = aether.psiphonCdnFrontingIps
            .split(',', ';', '\n', '\r', '\t', ' ')
            .map { it.trim() }
            .filter { it.isNotBlank() }
        if (tokens.isEmpty()) {
            deepScanAkamaiForModem()
            return
        }
        viewModelScope.launch {
            aetherRuntime.value = aetherRuntime.value.copy(
                isScanningCdnEdges = true,
                keyActionMessage = "تست واقعی TCP + TLS + SNI روی ${tokens.size} آی‌پی/رنج...",
            )
            try {
                val snis = aether.psiphonCdnSniHostnames
                    .split(',', ';', '\n', ' ')
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                val sniCandidates = CdnEdgeAutoResolver.buildSniCandidatesForSet(aether.psiphonCdnSets, snis)
                val expanded = JvmCdnScanner.expandCidrs(tokens, maxSamples = 48)
                val ranked = CdnEdgeAutoResolver.verifyEdgeListWithTls(
                    ips = expanded,
                    sniCandidates = sniCandidates,
                    timeoutMs = 1900,
                )
                if (ranked.isEmpty()) {
                    aetherRuntime.value = aetherRuntime.value.copy(
                        keyActionMessage = "هیچ‌کدام TLS+SNI را پاس نکردند (احتمال فیلتر SNI مودم). دکمه «اسکن عمیق اکامای» را بزنید.",
                    )
                } else {
                    val sortedIps = ranked.map { it.ip }.distinct().joinToString(", ")
                    val winSni = ranked.firstOrNull { it.workingSni.isNotBlank() }?.workingSni.orEmpty()
                    preferencesRepo.updateAetherSettings { cur ->
                        cur.copy(
                            psiphonCdnFrontingIps = sortedIps,
                            psiphonCdnSniHostnames = if (snis.isEmpty() && winSni.isNotBlank()) winSni else cur.psiphonCdnSniHostnames,
                        )
                    }
                    aetherRuntime.value = aetherRuntime.value.copy(
                        keyActionMessage = "${ranked.size}/${expanded.size} آی‌پی با TLS تایید شد (بهترین: ${ranked.first().ip} @ ${ranked.first().tlsMs ?: ranked.first().tcpMs}ms ✓)",
                    )
                }
            } finally {
                aetherRuntime.value = aetherRuntime.value.copy(isScanningCdnEdges = false)
            }
        }
    }

    fun deepScanAkamaiForModem() {
        if (aetherRuntime.value.isScanningAkamai || aetherRuntime.value.isScanningCdnEdges) return
        val aether = uiState.value.aetherSettings
        viewModelScope.launch {
            aetherRuntime.value = aetherRuntime.value.copy(
                isScanningAkamai = true,
                keyActionMessage = "در حال اسکن ۲۲۰۰+ رنج Akamai و تست TLS/SNI برای مودم و نت ملی...",
            )
            try {
                val akamaiCidrs = withContext(Dispatchers.IO) {
                    runCatching {
                        context.assets.open("scanner/akamai_v4.txt").bufferedReader(Charsets.UTF_8).use { r ->
                            r.lineSequence().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }.toList()
                        }
                    }.getOrDefault(emptyList())
                }
                val preferredSnis = aether.psiphonCdnSniHostnames
                    .split(',', ';', '\n', ' ')
                    .map { it.trim() }
                    .filter { it.isNotBlank() }
                val plans = CdnEdgeAutoResolver.resolveCascadePlans(
                    cdnSets = aether.psiphonCdnSets,
                    akamaiCidrs = akamaiCidrs,
                    preferredSnis = preferredSnis,
                    maxIpsPerBatch = 10,
                    onLog = { msg -> logRingBuffer.append("Akamai-Scan", LogLevel.INFO, msg) },
                )
                val best = plans.firstOrNull { it.ips.isNotEmpty() }
                if (best == null) {
                    aetherRuntime.value = aetherRuntime.value.copy(
                        keyActionMessage = "آی‌پی سالمی با TLS روی این شبکه پیدا نشد؛ حالت Auto یا تانل DNS را امتحان کنید.",
                    )
                } else {
                    val ipsCsv = best.ips.joinToString(", ")
                    val sniCsv = best.sniHostnames.take(2).joinToString(", ")
                    preferencesRepo.updateAetherSettings { cur ->
                        cur.copy(
                            psiphonEnabled = true,
                            psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                            psiphonCdnSets = best.cdnSet.ifBlank { cur.psiphonCdnSets },
                            psiphonCdnFrontingIps = ipsCsv,
                            psiphonCdnSniHostnames = if (preferredSnis.isEmpty()) sniCsv else cur.psiphonCdnSniHostnames,
                            lastWorkingCdnSet = best.cdnSet,
                            lastWorkingCdnIps = ipsCsv,
                            lastWorkingCdnSni = best.sniHostnames.firstOrNull().orEmpty(),
                        )
                    }
                    aetherRuntime.value = aetherRuntime.value.copy(
                        keyActionMessage = "یافت شد! ${best.ips.size} آی‌پی سالم (${best.cdnSet}) با TLS+SNI اعمال شد (${best.ips.first()}) ✓",
                    )
                }
            } finally {
                aetherRuntime.value = aetherRuntime.value.copy(isScanningAkamai = false)
            }
        }
    }

    fun scanBestMasqueSnis() {
        if (aetherRuntime.value.isScanningMasqueSni) return
        val aether = uiState.value.aetherSettings
        viewModelScope.launch {
            aetherRuntime.value = aetherRuntime.value.copy(
                isScanningMasqueSni = true,
                masqueSniStatusMsg = null,
            )
            try {
                val targetIp = aether.endpointIp.ifBlank { aether.lastScannedEndpointIp }
                val probeTransport = if (aether.masqueTransport == ir.pnifox.core.model.MasqueTransport.HTTP2) {
                    ir.pnifox.core.vpn.MasqueProbeTransport.HTTP2
                } else {
                    ir.pnifox.core.vpn.MasqueProbeTransport.HTTP3
                }
                val results = ir.pnifox.core.vpn.MasqueSniScanner.scanBestSnis(
                    endpointIp = targetIp,
                    endpointPort = aether.endpointPort,
                    currentSni = aether.sni,
                    transport = probeTransport,
                )
                val best = results.firstOrNull { it.reachable }
                if (best != null) {
                    preferencesRepo.updateAetherSettings { it.copy(sni = best.sni) }
                    aetherRuntime.value = aetherRuntime.value.copy(
                        masqueSniResults = results,
                        masqueSniStatusMsg = "${best.sni} (${best.latencyMs}ms)",
                    )
                } else {
                    aetherRuntime.value = aetherRuntime.value.copy(
                        masqueSniResults = results,
                        masqueSniStatusMsg = "BLOCKED",
                    )
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (t: Throwable) {
                aetherRuntime.value = aetherRuntime.value.copy(
                    masqueSniStatusMsg = t.message ?: "Scan error",
                )
            } finally {
                aetherRuntime.value = aetherRuntime.value.copy(isScanningMasqueSni = false)
            }
        }
    }

    fun rescanAetherEndpointAndConnect() {
        viewModelScope.launch {
            preferencesRepo.updateAetherSettings {
                it.copy(
                    endpointIp = "",
                    scanForEndpoint = true,
                    scanMode = ir.pnifox.core.model.AetherScanMode.TURBO,
                )
            }
            logRingBuffer.append("Controller", LogLevel.INFO, "Fresh diverse endpoint scan requested (Turbo across all WARP prefixes).")
            val st = vpnController.tunnelState.value
            if (st is TunnelState.Connected || st is TunnelState.Connecting) {
                vpnController.disconnect()
                kotlinx.coroutines.delay(350L)
            }
            vpnController.startConnection(ActiveSectionEngine.AETHER)
        }
    }

    fun applyOneTapPreset(preset: OneTapPreset) {
        viewModelScope.launch {
            applyOneTapPresetSuspend(preset)
        }
    }

    private suspend fun applyOneTapPresetSuspend(preset: OneTapPreset) {
        preferencesRepo.updateAppSettings { current ->
            when (preset) {
                OneTapPreset.WARP_FAST_MASQUE_H2 -> current.copy(
                    activePreset = preset,
                    exitNode = ExitNode.DEFAULT,
                )
                OneTapPreset.WARP_TO_PSIPHON, OneTapPreset.PSIPHON_AKAMAI_CDN -> current.copy(
                    activePreset = preset,
                    exitNode = ExitNode.PSIPHON,
                )
                OneTapPreset.WARP_TO_TOR -> current.copy(
                    activePreset = preset,
                    exitNode = ExitNode.TOR,
                )
                OneTapPreset.WARP_IN_WARP_UDP -> current.copy(
                    activePreset = preset,
                    exitNode = ExitNode.DEFAULT,
                    mtu = current.mtu.coerceAtMost(1280),
                )
                else -> current.copy(activePreset = preset, exitNode = ExitNode.DEFAULT)
            }
        }
        preferencesRepo.updateAetherSettings { current ->
            when (preset) {
                OneTapPreset.WARP_FAST_MASQUE_H2 -> current.copy(
                    protocol = AetherProtocol.MASQUE,
                    masqueTransport = MasqueTransport.HTTP3,
                    noizeProfile = AetherNoizeProfile.FIREWALL,
                    fragmentEnabled = false,
                    psiphonEnabled = false,
                    torEnabled = false,
                )
                OneTapPreset.WARP_TO_PSIPHON -> current.copy(
                    protocol = AetherProtocol.MASQUE,
                    masqueTransport = MasqueTransport.HTTP3,
                    noizeProfile = AetherNoizeProfile.FIREWALL,
                    psiphonEnabled = true,
                    psiphonMode = if (current.psiphonMode.isStandalone) PsiphonChainMode.WARP_TO_PSIPHON else current.psiphonMode,
                    torEnabled = false,
                )
                OneTapPreset.PSIPHON_AKAMAI_CDN -> current.copy(
                    protocol = AetherProtocol.MASQUE,
                    masqueTransport = MasqueTransport.HTTP3,
                    noizeProfile = AetherNoizeProfile.FIREWALL,
                    psiphonEnabled = true,
                    psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                    psiphonCdnSets = current.psiphonCdnSets,
                    torEnabled = false,
                )
                OneTapPreset.WG_OVER_MASQUE -> current.copy(
                    protocol = AetherProtocol.WIREGUARD_OVER_MASQUE,
                    masqueTransport = MasqueTransport.HTTP3,
                    noizeProfile = AetherNoizeProfile.FIREWALL,
                    psiphonEnabled = false,
                    torEnabled = false,
                )
                OneTapPreset.WARP_IN_WARP_UDP -> current.copy(
                    protocol = AetherProtocol.MASQUE_IN_MASQUE,
                    masqueTransport = MasqueTransport.HTTP3,
                    fragmentEnabled = true,
                    noizeProfile = AetherNoizeProfile.FIREWALL,
                    psiphonEnabled = false,
                    torEnabled = false,
                )
                OneTapPreset.MASQUE_IN_MASQUE -> current.copy(
                    protocol = AetherProtocol.MASQUE_IN_MASQUE,
                    masqueTransport = MasqueTransport.HTTP3,
                    noizeProfile = AetherNoizeProfile.FIREWALL,
                    psiphonEnabled = false,
                    torEnabled = false,
                )
                OneTapPreset.WARP_TO_TOR -> current.copy(
                    protocol = AetherProtocol.MASQUE,
                    psiphonEnabled = false,
                    torEnabled = true,
                )
            }
        }
    }

    private suspend fun restartAetherConnection() {
        val st = vpnController.tunnelState.value
        if (st is TunnelState.Connected || st is TunnelState.Connecting) {
            vpnController.disconnect()
            kotlinx.coroutines.delay(350L)
        }
        vpnController.startConnection(ActiveSectionEngine.AETHER)
    }

    fun applyRecoveryAction(
        action: RecoveryAction,
        onNavigateScanner: () -> Unit,
        onNavigateDns: () -> Unit,
        onOpenLogs: () -> Unit,
    ) {
        when (action) {
            RecoveryAction.RESCAN_FRESH_ENDPOINT -> {
                viewModelScope.launch {
                    preferencesRepo.updateAetherSettings {
                        it.copy(
                            endpointIp = "",
                            lastScannedEndpointIp = "",
                            scanForEndpoint = true,
                        )
                    }
                    restartAetherConnection()
                }
            }
            RecoveryAction.ENABLE_FRAGMENT -> {
                viewModelScope.launch {
                    preferencesRepo.updateAetherSettings { it.copy(fragmentEnabled = true) }
                    restartAetherConnection()
                }
            }
            RecoveryAction.SWITCH_AKAMAI_CDN -> {
                viewModelScope.launch {
                    applyOneTapPresetSuspend(OneTapPreset.PSIPHON_AKAMAI_CDN)
                    restartAetherConnection()
                }
            }
            RecoveryAction.SWITCH_DIRECT_WARP -> {
                viewModelScope.launch {
                    applyOneTapPresetSuspend(OneTapPreset.WARP_FAST_MASQUE_H2)
                    restartAetherConnection()
                }
            }
            RecoveryAction.SWITCH_WARP_PSIPHON -> {
                viewModelScope.launch {
                    applyOneTapPresetSuspend(OneTapPreset.WARP_TO_PSIPHON)
                    restartAetherConnection()
                }
            }
            RecoveryAction.OPEN_CLOUDFLARE_SCANNER -> onNavigateScanner()
            RecoveryAction.TRY_DNS_TUNNEL -> onNavigateDns()
            RecoveryAction.RENEW_WARP_KEYS -> generateAetherKeys()
            RecoveryAction.OPEN_LOGS -> onOpenLogs()
        }
    }

    fun applyScenario(
        profile: ScenarioProfile,
        autoConnect: Boolean,
        onNavigateSection: (ActiveSectionEngine) -> Unit,
    ) {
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
                    psiphonCdnSets = if (profile.recommendedPsiphonMode == PsiphonChainMode.STANDALONE_CDN && it.psiphonCdnSets.isBlank()) {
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
            if (profile.recommendedSection != ActiveSectionEngine.AETHER) {
                onNavigateSection(profile.recommendedSection)
            }
            if (autoConnect) {
                vpnController.startConnection(profile.recommendedSection)
            }
        }
    }

    fun fetchEchConfigNow() {
        if (aetherRuntime.value.isFetchingEch) return
        viewModelScope.launch {
            aetherRuntime.update { it.copy(isFetchingEch = true) }
            try {
                val aether = uiState.value.aetherSettings
                val res = withContext(Dispatchers.IO) {
                    EchBootstrapResolver.resolveEchConfig(
                        targetDomain = aether.echDomain.ifBlank { "cloudflare-ech.com" },
                        customDohOrDns = aether.echDns,
                        onLog = { logRingBuffer.append("ECH-Bootstrap", LogLevel.INFO, it) },
                    )
                }
                if (res != null) {
                    preferencesRepo.updateAetherSettings {
                        it.copy(echEnabled = true, echBase64Override = res.echConfigBase64)
                    }
                    aetherRuntime.update {
                        it.copy(keyActionMessage = "Smart ECH ready via ${res.sourceLabel}")
                    }
                } else {
                    aetherRuntime.update {
                        it.copy(keyActionMessage = "Could not fetch external ECH; Aether will use --ech auto.")
                    }
                }
            } finally {
                aetherRuntime.update { it.copy(isFetchingEch = false) }
            }
        }
    }

    fun dismissBanner() {
        aetherRuntime.update { it.copy(keyActionMessage = null) }
    }

    fun clearLogs() = logRingBuffer.clear()
    fun exportLogs(): String = logRingBuffer.exportPlainText()
}
