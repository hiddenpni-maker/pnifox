package ir.pnifox.feature.servers

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.RecoveryAction
import ir.pnifox.core.model.SubscriptionGroup
import ir.pnifox.core.model.TransportMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.network.PnifoxBackupBundle
import ir.pnifox.core.network.ShareLinkParser
import ir.pnifox.core.network.SubscriptionClient
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.ProfilePingResult
import ir.pnifox.core.vpn.RealDelayProber
import ir.pnifox.core.vpn.ServerListMaintenance
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import javax.inject.Inject

enum class ServerCategory(val labelEn: String, val labelFa: String) {
    ALL("All", "همه"),
    VLESS("VLESS / Reality", "VLESS / Reality"),
    VMESS_TROJAN("VMess / Trojan", "VMess / Trojan"),
    HY2_WG("Hy2 / WG / SS / MASQUE", "Hy2 / WG / SS / MASQUE"),
    SUBSCRIPTIONS("Subscriptions", "اشتراک‌ها"),
}

data class ServersUiState(
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val appSettings: AppSettings = AppSettings(),
    val selectedCategory: ServerCategory = ServerCategory.ALL,
    val profiles: List<ProxyProfile> = emptyList(),
    val subscriptions: List<SubscriptionGroup> = emptyList(),
    val activeProfile: ProxyProfile? = null,
    val statusMessage: String? = null,
    val isRefreshingSubs: Boolean = false,
    val isTestingActivePing: Boolean = false,
    val isTestingAllPings: Boolean = false,
    val pingingProfileIds: Set<String> = emptySet(),
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val logs: List<LogEntry> = emptyList(),
)

private data class ServerRuntimeFlags(
    val selectedCategory: ServerCategory = ServerCategory.ALL,
    val statusMessage: String? = null,
    val isRefreshingSubs: Boolean = false,
    val isTestingActivePing: Boolean = false,
    val isTestingAllPings: Boolean = false,
    val pingingProfileIds: Set<String> = emptySet(),
)

private data class ServerTrafficTuple(
    val rxSpeedBps: Long,
    val txSpeedBps: Long,
    val sessionRxBytes: Long,
    val sessionTxBytes: Long,
)

@HiltViewModel
class ServersViewModel @Inject constructor(
    private val dataRepo: PnifoxDataRepository,
    private val preferencesRepo: PreferencesRepository,
    private val subscriptionClient: SubscriptionClient,
    private val vpnController: VpnController,
    private val realDelayProber: RealDelayProber,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {

    private val runtimeFlags = MutableStateFlow(ServerRuntimeFlags())

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx ->
        ServerTrafficTuple(rx, tx, sRx, sTx)
    }

    val uiState: StateFlow<ServersUiState> = combine(
        vpnController.tunnelState,
        runtimeFlags,
        dataRepo.observeProfiles(),
        dataRepo.observeSubscriptions(),
        preferencesRepo.appSettingsFlow,
        trafficFlow,
        logRingBuffer.logsFlow,
    ) { values ->
        val tunnel = values[0] as TunnelState
        val flags = values[1] as ServerRuntimeFlags
        @Suppress("UNCHECKED_CAST")
        val profiles = values[2] as List<ProxyProfile>
        @Suppress("UNCHECKED_CAST")
        val subs = values[3] as List<SubscriptionGroup>
        val app = values[4] as AppSettings
        val traffic = values[5] as ServerTrafficTuple
        @Suppress("UNCHECKED_CAST")
        val logList = values[6] as List<LogEntry>

        val filtered = when (flags.selectedCategory) {
            ServerCategory.ALL -> profiles
            ServerCategory.VLESS -> profiles.filter { it.protocol == ProxyProtocol.VLESS }
            ServerCategory.VMESS_TROJAN -> profiles.filter {
                it.protocol == ProxyProtocol.VMESS || it.protocol == ProxyProtocol.TROJAN
            }
            ServerCategory.HY2_WG -> profiles.filter {
                it.protocol == ProxyProtocol.HYSTERIA2 ||
                    it.protocol == ProxyProtocol.TUIC ||
                    it.protocol == ProxyProtocol.ANYTLS ||
                    it.protocol == ProxyProtocol.WIREGUARD ||
                    it.protocol == ProxyProtocol.SHADOWSOCKS ||
                    it.protocol == ProxyProtocol.MASQUE
            }
            ServerCategory.SUBSCRIPTIONS -> profiles.filter { it.groupId != "manual" && it.groupId != "default" }
        }
        ServersUiState(
            tunnelState = tunnel,
            appSettings = app,
            selectedCategory = flags.selectedCategory,
            profiles = filtered,
            subscriptions = subs,
            activeProfile = profiles.firstOrNull { it.id == app.activeProfileId },
            statusMessage = flags.statusMessage,
            isRefreshingSubs = flags.isRefreshingSubs,
            isTestingActivePing = flags.isTestingActivePing,
            isTestingAllPings = flags.isTestingAllPings,
            pingingProfileIds = flags.pingingProfileIds,
            rxSpeedBps = traffic.rxSpeedBps,
            txSpeedBps = traffic.txSpeedBps,
            sessionRxBytes = traffic.sessionRxBytes,
            sessionTxBytes = traffic.sessionTxBytes,
            logs = logList,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ServersUiState(),
    )

    fun prepareVpnIntent(): Intent? = vpnController.prepareVpnPermissionIntent()

    fun toggleServerConnection() {
        viewModelScope.launch {
            vpnController.connectOrToggle(ActiveSectionEngine.SERVER)
        }
    }

    fun startServerAfterPermission() {
        viewModelScope.launch {
            vpnController.startConnection(ActiveSectionEngine.SERVER)
        }
    }

    fun reconnectServer() {
        viewModelScope.launch {
            val st = vpnController.tunnelState.value
            if (st is TunnelState.Connected || st is TunnelState.Connecting) {
                vpnController.disconnect()
                delay(400L)
            }
            vpnController.startConnection(ActiveSectionEngine.SERVER)
        }
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch {
            preferencesRepo.updateAppSettings(transform)
        }
    }

    fun setConnectionMode(mode: ConnectionMode) {
        viewModelScope.launch {
            preferencesRepo.updateAppSettings { it.copy(connectionMode = mode) }
        }
    }

    fun toggleFragmentMode() {
        viewModelScope.launch {
            preferencesRepo.updateAppSettings {
                val next = if (it.transportMode == TransportMode.FRAGMENT) TransportMode.NORMAL else TransportMode.FRAGMENT
                it.copy(transportMode = next)
            }
        }
    }

    fun selectCategory(category: ServerCategory) {
        runtimeFlags.value = runtimeFlags.value.copy(selectedCategory = category)
    }

    fun selectProfile(profile: ProxyProfile) {
        viewModelScope.launch {
            preferencesRepo.updateAppSettings { it.copy(activeProfileId = profile.id) }
            runtimeFlags.value = runtimeFlags.value.copy(
                statusMessage = "Selected '${profile.name}' for Custom Server connection.",
            )
        }
    }

    fun importShareLinks(rawText: String) {
        val trimmed = rawText.trim()
        if (trimmed.startsWith("pnifox://backup/", ignoreCase = true) ||
            (trimmed.startsWith("{") && trimmed.contains("\"profiles\""))
        ) {
            importBackup(trimmed)
            return
        }
        viewModelScope.launch {
            val parsed = ShareLinkParser.parseBatch(rawText)
            if (parsed.isEmpty()) {
                val backupRes = ConfigBackupCodec.parseBackup(trimmed)
                if (backupRes.isSuccess) {
                    applyBackupBundle(backupRes.getOrThrow())
                    return@launch
                }
                runtimeFlags.update {
                    it.copy(
                        statusMessage = "No valid vless://, vmess://, trojan://, ss://, hy2://, wg://, pnifox://backup or JSON config found.",
                    )
                }
                return@launch
            }
            dataRepo.saveProfiles(parsed)
            if (uiState.value.activeProfile == null) {
                preferencesRepo.updateAppSettings { it.copy(activeProfileId = parsed.first().id) }
            }
            runtimeFlags.update {
                it.copy(statusMessage = "Imported ${parsed.size} server profile(s).")
            }
        }
    }

    suspend fun exportBackupJson(): String {
        val profiles = dataRepo.observeProfiles().first()
        val subs = dataRepo.observeSubscriptions().first()
        val app = uiState.value.appSettings
        return ConfigBackupCodec.exportJson(
            PnifoxBackupBundle(
                profiles = profiles,
                subscriptions = subs,
                customDirectRules = app.customDirectRules,
                customBlockRules = app.customBlockRules,
                localDns = app.localDns,
                antiSanctionDns = app.antiSanctionDns,
                bypassIranEnabled = app.bypassIranEnabled,
                bypassPrivateLanEnabled = app.bypassPrivateLanEnabled,
                blockAdsEnabled = app.blockAdsEnabled,
            ),
        )
    }

    suspend fun exportBackupQrToken(): String {
        val profiles = dataRepo.observeProfiles().first()
        val subs = dataRepo.observeSubscriptions().first()
        val app = uiState.value.appSettings
        return ConfigBackupCodec.exportShareToken(
            PnifoxBackupBundle(
                profiles = profiles,
                subscriptions = subs,
                customDirectRules = app.customDirectRules,
                customBlockRules = app.customBlockRules,
                localDns = app.localDns,
                antiSanctionDns = app.antiSanctionDns,
                bypassIranEnabled = app.bypassIranEnabled,
                bypassPrivateLanEnabled = app.bypassPrivateLanEnabled,
                blockAdsEnabled = app.blockAdsEnabled,
            ),
        )
    }

    fun importBackup(rawText: String) {
        viewModelScope.launch {
            val parsed = ConfigBackupCodec.parseBackup(rawText)
            parsed.onSuccess { bundle ->
                applyBackupBundle(bundle)
            }.onFailure { err ->
                runtimeFlags.update {
                    it.copy(statusMessage = "خطا در بازیابی بکاپ: ${err.message ?: "فرمت نامعتبر"}")
                }
            }
        }
    }

    private suspend fun applyBackupBundle(bundle: PnifoxBackupBundle) {
        if (bundle.profiles.isNotEmpty()) {
            dataRepo.saveProfiles(bundle.profiles)
        }
        bundle.subscriptions.forEach { dataRepo.saveSubscription(it) }
        preferencesRepo.updateAppSettings { cur ->
            val nextActive = cur.activeProfileId ?: bundle.profiles.firstOrNull()?.id
            cur.copy(
                activeProfileId = nextActive,
                customDirectRules = bundle.customDirectRules.ifBlank { cur.customDirectRules },
                customBlockRules = bundle.customBlockRules.ifBlank { cur.customBlockRules },
                localDns = bundle.localDns.ifBlank { cur.localDns },
                antiSanctionDns = bundle.antiSanctionDns.ifBlank { cur.antiSanctionDns },
                bypassIranEnabled = bundle.bypassIranEnabled,
                bypassPrivateLanEnabled = bundle.bypassPrivateLanEnabled,
                blockAdsEnabled = bundle.blockAdsEnabled,
            )
        }
        runtimeFlags.update {
            it.copy(
                statusMessage = "بکاپ بازیابی شد: ${bundle.profiles.size} سرور و ${bundle.subscriptions.size} اشتراک.",
            )
        }
    }

    fun addSubscription(name: String, url: String) {
        val cleanUrl = url.trim()
        if (!(cleanUrl.startsWith("https://", ignoreCase = true) || cleanUrl.startsWith("http://", ignoreCase = true))) {
            runtimeFlags.value = runtimeFlags.value.copy(
                statusMessage = "Subscription URL must start with http:// or https://",
            )
            return
        }
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            val sub = SubscriptionGroup(
                id = id,
                name = name.ifBlank { "Subscription" },
                url = cleanUrl,
                lastUpdatedEpochMs = System.currentTimeMillis(),
            )
            dataRepo.saveSubscription(sub)
            refreshSingleSubscription(sub)
        }
    }

    fun refreshAllSubscriptions() {
        val subs = uiState.value.subscriptions
        if (subs.isEmpty()) {
            runtimeFlags.value = runtimeFlags.value.copy(statusMessage = "No subscriptions added yet.")
            return
        }
        viewModelScope.launch {
            runtimeFlags.update { it.copy(isRefreshingSubs = true) }
            try {
                subs.forEach { refreshSingleSubscription(it, manageRefreshingFlag = false) }
            } finally {
                runtimeFlags.update { it.copy(isRefreshingSubs = false) }
            }
        }
    }

    private suspend fun refreshSingleSubscription(
        sub: SubscriptionGroup,
        manageRefreshingFlag: Boolean = true,
    ) {
        if (manageRefreshingFlag) {
            runtimeFlags.update { it.copy(isRefreshingSubs = true) }
        }
        try {
            subscriptionClient.fetchSubscriptionProfiles(sub.url, sub.id)
                .onSuccess { list ->
                    if (list.isNotEmpty()) {
                        dataRepo.deleteGroupProfiles(sub.id)
                        dataRepo.saveProfiles(list)
                        dataRepo.saveSubscription(
                            sub.copy(profileCount = list.size, lastUpdatedEpochMs = System.currentTimeMillis()),
                        )
                        val currentActiveId = uiState.value.appSettings.activeProfileId
                        if (currentActiveId.isNullOrBlank() || (uiState.value.activeProfile == null && list.none { it.id == currentActiveId })) {
                            preferencesRepo.updateAppSettings { it.copy(activeProfileId = list.first().id) }
                        }
                        runtimeFlags.update { it.copy(statusMessage = "Synced '${sub.name}': ${list.size} servers.") }
                    } else {
                        runtimeFlags.update { it.copy(statusMessage = "'${sub.name}' returned 0 valid servers.") }
                    }
                }
                .onFailure { err ->
                    runtimeFlags.update { it.copy(statusMessage = "Subscription sync failed (${sub.name}): ${err.message}") }
                }
        } finally {
            if (manageRefreshingFlag) {
                runtimeFlags.update { it.copy(isRefreshingSubs = false) }
            }
        }
    }

    fun testActiveRealPing() {
        if (runtimeFlags.value.isTestingActivePing) return
        viewModelScope.launch {
            runtimeFlags.update { it.copy(isTestingActivePing = true) }
            try {
                val ms = vpnController.refreshActiveRealDelay()
                runtimeFlags.update {
                    it.copy(
                        statusMessage = if (ms != null) "Active tunnel Real Delay: ${ms}ms" else "Active tunnel Real Delay timed out.",
                    )
                }
            } finally {
                runtimeFlags.update { it.copy(isTestingActivePing = false) }
            }
        }
    }

    fun pingProfile(profile: ProxyProfile) {
        viewModelScope.launch {
            val res = runSingleRealPing(profile)
            val msg = when (res) {
                is ProfilePingResult.Success -> "${profile.name}: ${res.latencyMs}ms Real Delay (204)"
                is ProfilePingResult.XrayBusyWithOtherProfile ->
                    "Another Xray server is currently connected. Disconnect first (or test the active server)."
                is ProfilePingResult.Failed -> "${profile.name}: Real Delay failed (${res.reason})"
            }
            runtimeFlags.value = runtimeFlags.value.copy(statusMessage = msg)
        }
    }

    private var pingAllJob: Job? = null

    fun pingAllProfiles(useRealDelay: Boolean = true) {
        if (runtimeFlags.value.isTestingAllPings) {
            pingAllJob?.cancel()
            pingAllJob = null
            runtimeFlags.update {
                it.copy(
                    isTestingAllPings = false,
                    pingingProfileIds = emptySet(),
                    statusMessage = "تست پینگ متوقف شد",
                )
            }
            return
        }
        val targets = uiState.value.profiles
        if (targets.isEmpty()) return
        val modeLabel = if (useRealDelay) "Real Delay 204" else "TCP Ping"
        pingAllJob = viewModelScope.launch {
            runtimeFlags.update {
                it.copy(
                    isTestingAllPings = true,
                    statusMessage = "تست $modeLabel... 0/${targets.size}",
                )
            }
            val reachable = java.util.concurrent.atomic.AtomicInteger(0)
            val doneCount = java.util.concurrent.atomic.AtomicInteger(0)
            var wasCancelled = false
            try {
                val sem = Semaphore(if (useRealDelay) 4 else 10)
                coroutineScope {
                    targets.map { profile ->
                        async {
                            sem.withPermit {
                                if (!isActive) return@withPermit
                                val ok = if (useRealDelay) {
                                    runSingleRealPing(profile) is ProfilePingResult.Success
                                } else {
                                    runSingleTcpPing(profile) != null
                                }
                                if (ok) {
                                    reachable.incrementAndGet()
                                }
                                val done = doneCount.incrementAndGet()
                                if (isActive) {
                                    runtimeFlags.update {
                                        it.copy(statusMessage = "$modeLabel: $done/${targets.size} (${reachable.get()} سالم)")
                                    }
                                }
                            }
                        }
                    }.awaitAll()
                }
            } catch (e: CancellationException) {
                wasCancelled = true
                throw e
            } finally {
                pingAllJob = null
                runtimeFlags.update {
                    it.copy(
                        isTestingAllPings = false,
                        pingingProfileIds = emptySet(),
                        statusMessage = if (wasCancelled) {
                            "تست پینگ متوقف شد"
                        } else {
                            "$modeLabel finished: ${reachable.get()}/${targets.size} servers responsive."
                        },
                    )
                }
            }
        }
    }

    fun sortServersByFastest() {
        val current = uiState.value.profiles
        if (current.isEmpty()) return
        viewModelScope.launch {
            val sorted = ServerListMaintenance.sortByFastestForPersistence(current)
            dataRepo.saveProfiles(sorted)
            runtimeFlags.update {
                it.copy(statusMessage = "سرورها بر اساس سریع‌ترین پینگ مرتب شدند (${sorted.size} سرور).")
            }
        }
    }

    fun removeDeadProfiles() {
        val current = uiState.value.profiles
        if (current.isEmpty()) return
        viewModelScope.launch {
            val all = dataRepo.observeProfiles().first()
            val pruneRes = ServerListMaintenance.partitionDeadProfiles(
                profiles = all,
                activeProfileId = uiState.value.appSettings.activeProfileId,
            )
            if (pruneRes.removed.isEmpty()) {
                runtimeFlags.update {
                    it.copy(statusMessage = "سرور خرابی یافت نشد؛ ابتدا یک تست گروهی اجرا کنید.")
                }
                return@launch
            }
            pruneRes.removed.forEach { dead -> dataRepo.deleteProfile(dead.id) }
            if (pruneRes.nextActiveProfileId != uiState.value.appSettings.activeProfileId) {
                preferencesRepo.updateAppSettings { it.copy(activeProfileId = pruneRes.nextActiveProfileId) }
            }
            runtimeFlags.update {
                it.copy(statusMessage = "تعداد ${pruneRes.removed.size} سرور خراب / Timeout حذف شد.")
            }
        }
    }

    private suspend fun runSingleTcpPing(profile: ProxyProfile): Int? {
        runtimeFlags.update { it.copy(pingingProfileIds = it.pingingProfileIds + profile.id) }
        val ms = try {
            withContext(Dispatchers.IO) {
                ServerListMaintenance.probeTcpConnectMs(profile.address, profile.port)
            }
        } finally {
            runtimeFlags.update { it.copy(pingingProfileIds = it.pingingProfileIds - profile.id) }
        }
        val latest = dataRepo.getProfile(profile.id) ?: profile
        dataRepo.saveProfile(latest.copy(lastPingMs = ms ?: -1))
        return ms
    }

    private suspend fun runSingleRealPing(profile: ProxyProfile): ProfilePingResult {
        runtimeFlags.update { it.copy(pingingProfileIds = it.pingingProfileIds + profile.id) }
        val res = try {
            realDelayProber.measureProfileRealDelayMs(profile, uiState.value.appSettings)
        } finally {
            runtimeFlags.update { it.copy(pingingProfileIds = it.pingingProfileIds - profile.id) }
        }
        when (res) {
            is ProfilePingResult.Success -> {
                val latest = dataRepo.getProfile(profile.id) ?: profile
                dataRepo.saveProfile(latest.copy(lastPingMs = res.latencyMs))
            }
            is ProfilePingResult.Failed -> {
                val latest = dataRepo.getProfile(profile.id) ?: profile
                dataRepo.saveProfile(latest.copy(lastPingMs = -1))
            }
            is ProfilePingResult.XrayBusyWithOtherProfile -> Unit
        }
        return res
    }

    fun updateAetherPsiphonChain(profile: ProxyProfile, enabled: Boolean, exitCountry: String) {
        viewModelScope.launch {
            val updated = ShareLinkParser.withUpdatedAetherPsiphonChain(
                profile = profile,
                psiphonEnabled = enabled,
                exitCountry = exitCountry,
            ) ?: return@launch
            dataRepo.saveProfiles(listOf(updated))
            val regionLabel = if (enabled) updated.pathOrServiceName.ifBlank { "AUTO" } else "OFF"
            runtimeFlags.update {
                it.copy(
                    statusMessage = if (enabled) {
                        "زنجیره سایفون ($regionLabel) روی «${profile.name}» با حفظ تنظیمات ذخیره شد."
                    } else {
                        "زنجیره سایفون روی «${profile.name}» خاموش شد (حالت مستقیم)."
                    },
                )
            }
        }
    }

    fun toggleSoldierSpoof(profile: ProxyProfile) {
        viewModelScope.launch {
            dataRepo.saveProfile(ShareLinkParser.toggleSoldierSniSpoof(profile))
        }
    }

    fun togglePin(profile: ProxyProfile) {
        viewModelScope.launch {
            dataRepo.saveProfile(profile.copy(isPinned = !profile.isPinned))
        }
    }

    fun saveQuickEditedProfile(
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
        viewModelScope.launch {
            val updated = ShareLinkParser.applyQuickEdit(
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
            dataRepo.saveProfile(updated)
            runtimeFlags.value = runtimeFlags.value.copy(
                statusMessage = "Saved edits to '${updated.name}' (SNI=${updated.sni.ifBlank { "auto" }}).",
            )
        }
    }

    fun saveRawJsonEditedProfile(
        existing: ProxyProfile,
        rawJsonText: String,
        onResult: (Result<Unit>) -> Unit,
    ) {
        viewModelScope.launch {
            val res = ShareLinkParser.applyRawJsonEdit(existing, rawJsonText)
            res.onSuccess { updated ->
                dataRepo.saveProfile(updated)
                runtimeFlags.value = runtimeFlags.value.copy(
                    statusMessage = "Updated raw JSON config '${updated.name}'.",
                )
                onResult(Result.success(Unit))
            }.onFailure { err ->
                onResult(Result.failure(err))
            }
        }
    }

    fun deleteProfile(id: String) {
        viewModelScope.launch {
            dataRepo.deleteProfile(id)
            preferencesRepo.updateAppSettings { cur ->
                if (cur.activeProfileId == id) cur.copy(activeProfileId = null) else cur
            }
        }
    }

    fun deleteAllProfiles() {
        viewModelScope.launch {
            val all = dataRepo.observeProfiles().first()
            all.forEach { dataRepo.deleteProfile(it.id) }
            preferencesRepo.updateAppSettings { it.copy(activeProfileId = null) }
            runtimeFlags.value = runtimeFlags.value.copy(
                statusMessage = "Deleted all ${all.size} server profile(s).",
            )
        }
    }

    fun importPublicFreeConfigs() {
        if (runtimeFlags.value.isRefreshingSubs) return
        viewModelScope.launch {
            runtimeFlags.update {
                it.copy(
                    isRefreshingSubs = true,
                    statusMessage = "Testing public servers & selecting top 4 working nodes...",
                )
            }
            try {
                val activeSocksPort = (vpnController.tunnelState.value as? TunnelState.Connected)?.localSocksPort
                val proxy = activeSocksPort?.takeIf { it > 0 }?.let {
                    java.net.Proxy(java.net.Proxy.Type.SOCKS, java.net.InetSocketAddress("127.0.0.1", it))
                }
                val feeds = listOf(
                    "https://raw.githubusercontent.com/barry-far/V2ray-Config/main/Sub1.txt",
                    "https://raw.githubusercontent.com/yebekhe/TVC/main/subscriptions/xray/normal/mix",
                )
                val candidates = mutableListOf<ProxyProfile>()
                for (url in feeds) {
                    subscriptionClient.fetchSubscriptionProfiles(
                        url = url,
                        groupId = "manual",
                        proxy = proxy,
                    ).onSuccess { list ->
                        candidates += list
                    }
                    if (candidates.size >= 30) break
                }
                val top4 = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val unique = candidates
                        .filter { it.address.isNotBlank() && it.port in 1..65535 }
                        .distinctBy { "${it.address}:${it.port}" }
                        .take(28)
                    val alive = kotlinx.coroutines.coroutineScope {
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
                    }
                    alive.sortedBy { it.lastPingMs ?: Int.MAX_VALUE }.take(4)
                }
                if (top4.isEmpty()) {
                    runtimeFlags.update {
                        it.copy(
                            statusMessage = "No responsive public servers found on this network right now. Try again or use Unblock (MASQUE + Psiphon).",
                        )
                    }
                } else {
                    dataRepo.saveProfiles(top4)
                    preferencesRepo.updateAppSettings { it.copy(activeProfileId = top4.first().id) }
                    runtimeFlags.update {
                        it.copy(
                            statusMessage = "Added ${top4.size} verified working servers (fastest: ${top4.first().lastPingMs}ms).",
                        )
                    }
                }
            } finally {
                runtimeFlags.update { it.copy(isRefreshingSubs = false) }
            }
        }
    }

    fun deleteSubscription(id: String) {
        viewModelScope.launch { dataRepo.deleteSubscription(id) }
    }

    fun applyRecoveryAction(action: RecoveryAction, onNavigateScanner: () -> Unit, onNavigateDns: () -> Unit) {
        when (action) {
            RecoveryAction.ENABLE_FRAGMENT -> {
                viewModelScope.launch {
                    preferencesRepo.updateAppSettings {
                        it.copy(transportMode = TransportMode.FRAGMENT)
                    }
                    val st = vpnController.tunnelState.value
                    if (st is TunnelState.Connected || st is TunnelState.Connecting) {
                        vpnController.disconnect()
                        delay(350L)
                    }
                    vpnController.startConnection(ActiveSectionEngine.SERVER)
                }
            }
            RecoveryAction.OPEN_CLOUDFLARE_SCANNER -> onNavigateScanner()
            RecoveryAction.TRY_DNS_TUNNEL -> onNavigateDns()
            else -> Unit
        }
    }

    fun dismissMessage() {
        runtimeFlags.value = runtimeFlags.value.copy(statusMessage = null)
    }

    fun clearLogs() = logRingBuffer.clear()
    fun exportLogs(): String = logRingBuffer.exportPlainText()
}
