package ir.pnifox.feature.home

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.NativeBinaryId
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.LiveActivityLogPanel
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.NativeBinaryRegistry
import ir.pnifox.core.vpn.ControlStatusSnapshot
import ir.pnifox.core.vpn.NativeProcessManager
import ir.pnifox.core.vpn.PnifoxCoreControlClient
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PnifoxCoreUiState(
    val appSettings: AppSettings = AppSettings(),
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val coreBinaryReady: Boolean = false,
    val isTestingPing: Boolean = false,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val diagBusy: Boolean = false,
    val diagOutput: String = "",
    val serviceStatus: ControlStatusSnapshot? = null,
    val serviceStatusBusy: Boolean = false,
    val serviceOverrideFeedback: String = "",
    val logs: List<LogEntry> = emptyList(),
)

private data class PnifoxCoreDiagTuple(
    val busy: Boolean = false,
    val output: String = "",
    val isTestingPing: Boolean = false,
    val serviceStatus: ControlStatusSnapshot? = null,
    val serviceStatusBusy: Boolean = false,
    val serviceOverrideFeedback: String = "",
)

@HiltViewModel
class PnifoxCoreViewModel @Inject constructor(
    private val prefs: PreferencesRepository,
    private val vpnController: VpnController,
    private val processManager: NativeProcessManager,
    private val binaryRegistry: NativeBinaryRegistry,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {

    private val diagFlow = MutableStateFlow(PnifoxCoreDiagTuple())
    private val coreBinaryReadyFlow = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            coreBinaryReadyFlow.value = withContext(Dispatchers.IO) {
                binaryRegistry.inspectAll()
                    .firstOrNull { it.binary == NativeBinaryId.PNIFOX_CORE }
                    ?.isAvailable ?: false
            }
        }
    }

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx -> longArrayOf(rx, tx, sRx, sTx) }

    val uiState: StateFlow<PnifoxCoreUiState> = combine(
        prefs.appSettingsFlow,
        vpnController.tunnelState,
        trafficFlow,
        diagFlow,
        logRingBuffer.logsFlow,
        coreBinaryReadyFlow,
    ) { values ->
        val app = values[0] as AppSettings
        val tunnel = values[1] as TunnelState
        val traffic = values[2] as LongArray
        val diag = values[3] as PnifoxCoreDiagTuple
        @Suppress("UNCHECKED_CAST")
        val logList = values[4] as List<LogEntry>
        val ready = values[5] as Boolean
        PnifoxCoreUiState(
            appSettings = app,
            tunnelState = tunnel,
            coreBinaryReady = ready,
            isTestingPing = diag.isTestingPing,
            rxSpeedBps = traffic[0],
            txSpeedBps = traffic[1],
            sessionRxBytes = traffic[2],
            sessionTxBytes = traffic[3],
            diagBusy = diag.busy,
            diagOutput = diag.output,
            serviceStatus = diag.serviceStatus,
            serviceStatusBusy = diag.serviceStatusBusy,
            serviceOverrideFeedback = diag.serviceOverrideFeedback,
            logs = logList,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PnifoxCoreUiState())

    fun prepareVpnIntent() = vpnController.prepareVpnPermissionIntent()

    fun toggleConnect() {
        viewModelScope.launch {
            vpnController.connectOrToggle(ActiveSectionEngine.PNIFOX_CORE)
        }
    }

    fun startAfterPermission() {
        viewModelScope.launch {
            vpnController.startConnection(ActiveSectionEngine.PNIFOX_CORE)
        }
    }

    fun testActivePing() {
        if (diagFlow.value.isTestingPing) return
        viewModelScope.launch {
            diagFlow.update { it.copy(isTestingPing = true) }
            runCatching { vpnController.refreshActiveRealDelay() }
            diagFlow.update { it.copy(isTestingPing = false) }
        }
    }

    fun exportLogs(): String = logRingBuffer.exportPlainText()

    fun clearLogs() = logRingBuffer.clear()

    fun updateApp(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { prefs.updateAppSettings(transform) }
    }

    fun runAutopilotProbe() {
        if (diagFlow.value.busy) return
        viewModelScope.launch {
            diagFlow.update { it.copy(busy = true, output = "") }
            val res = processManager.runPnifoxCoreAutopilotOnce()
            diagFlow.update {
                it.copy(
                    busy = false,
                    output = res.getOrElse { err -> err.message ?: "Auto-Pilot failed" },
                )
            }
        }
    }

    fun runAlpnScan() {
        if (diagFlow.value.busy) return
        viewModelScope.launch {
            diagFlow.update { it.copy(busy = true, output = "") }
            val res = processManager.runPnifoxCoreScanOnce()
            diagFlow.update {
                it.copy(
                    busy = false,
                    output = res.getOrElse { err -> err.message ?: "Scan failed" },
                )
            }
        }
    }

    fun refreshServiceStatus() {
        if (diagFlow.value.serviceStatusBusy) return
        viewModelScope.launch {
            diagFlow.update { it.copy(serviceStatusBusy = true) }
            val res = PnifoxCoreControlClient.fetchStatus()
            diagFlow.update { cur ->
                res.fold(
                    onSuccess = { snap -> cur.copy(serviceStatusBusy = false, serviceStatus = snap) },
                    onFailure = { cur.copy(serviceStatusBusy = false) },
                )
            }
        }
    }

    fun switchServiceNextExit(serviceId: String, ttlMin: Int = 120) {
        if (diagFlow.value.serviceStatusBusy) return
        viewModelScope.launch {
            diagFlow.update { it.copy(serviceStatusBusy = true, serviceOverrideFeedback = "") }
            val res = PnifoxCoreControlClient.cycleNextExit(serviceId = serviceId, ttlMin = ttlMin)
            val refreshed = PnifoxCoreControlClient.fetchStatus().getOrNull()
            diagFlow.update { cur ->
                res.fold(
                    onSuccess = { ov ->
                        cur.copy(
                            serviceStatusBusy = false,
                            serviceStatus = refreshed ?: cur.serviceStatus,
                            serviceOverrideFeedback = "${PnifoxCoreControlClient.serviceDisplayName(ov.service, persian = false)} → ${PnifoxCoreControlClient.exitDisplayName(ov.pinnedExit)} (${ov.ttlMin}m)",
                        )
                    },
                    onFailure = { err ->
                        cur.copy(
                            serviceStatusBusy = false,
                            serviceStatus = refreshed ?: cur.serviceStatus,
                            serviceOverrideFeedback = err.message ?: "Override failed",
                        )
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PnifoxCoreRoute(
    viewModel: PnifoxCoreViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    var showLogsSheet by remember { mutableStateOf(false) }
    val vpnPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            viewModel.startAfterPermission()
        }
    }

    val isConnected = state.tunnelState is TunnelState.Connected &&
        (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.PNIFOX_CORE
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.PNIFOX_CORE

    LaunchedEffect(isConnected) {
        if (isConnected) {
            viewModel.refreshServiceStatus()
            kotlinx.coroutines.delay(7_000L)
            viewModel.refreshServiceStatus()
        }
    }

    val onConnect: () -> Unit = {
        if (isConnected || isConnecting) {
            viewModel.toggleConnect()
        } else if (state.appSettings.connectionMode == ConnectionMode.VPN) {
            val intent = viewModel.prepareVpnIntent()
            if (intent != null) {
                val launched = runCatching { vpnPermLauncher.launch(intent) }.isSuccess
                if (!launched) viewModel.toggleConnect()
            } else {
                viewModel.toggleConnect()
            }
        } else {
            viewModel.toggleConnect()
        }
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            // 1. Header & Status Badge
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tr("PNIFOX Proprietary Core", "هسته اختصاصی PNIFOX Core"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = tr(
                                        "v1.0.1 • Turbo 3-Lane (Max Speed + Clean Foreign IP for AI/Sanctions)",
                                        "نسخه ۱.۰.۱ • توربو ۳-مسیره (حداکثر سرعت + آی‌پی خارجی تمیز ضدتحریم)",
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        PnifoxBadgePill(
                            text = if (state.coreBinaryReady) tr("Ready", "آماده") else tr("Missing", "نصب نشده"),
                            containerColor = if (state.coreBinaryReady) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                            contentColor = if (state.coreBinaryReady) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                        )
                    }
                }
            }

            // 2. Hero Connect Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    FoxConnectionMascot(
                        tunnelState = state.tunnelState,
                        section = ActiveSectionEngine.PNIFOX_CORE,
                        onSuggestionClick = { _ -> viewModel.runAutopilotProbe() },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(
                                text = tr("PNIFOX Core (Auto-Pilot)", "هسته PNIFOX (Auto-Pilot)"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = when {
                                    isConnected -> tr(
                                        "Active • TLS Record Split=${state.appSettings.pnifoxCoreTlsRecordSplit} • TTL=${state.appSettings.pnifoxCorePrewarmTtlSec}s",
                                        "متصل • شکست رکورد TLS=${if (state.appSettings.pnifoxCoreTlsRecordSplit) "روشن" else "خاموش"} • چرخش ${state.appSettings.pnifoxCorePrewarmTtlSec}s",
                                    )
                                    else -> tr(
                                        "100% pure Go engine built for Iranian ISPs — tap Connect",
                                        "هسته اختصاصی Go ویژه اینترنت ایران — برای اتصال دکمه را بزنید",
                                    )
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        PnifoxConnectButton(
                            isConnected = isConnected,
                            isConnecting = isConnecting,
                            onClick = onConnect,
                        )
                    }
                }
            }

            // 3. Telemetry Row
            item {
                val connected = (state.tunnelState as? TunnelState.Connected)
                    ?.takeIf { it.section == ActiveSectionEngine.PNIFOX_CORE }
                TunnelTelemetryRow(
                    rxSpeedBps = state.rxSpeedBps,
                    txSpeedBps = state.txSpeedBps,
                    sessionRxBytes = state.sessionRxBytes,
                    sessionTxBytes = state.sessionTxBytes,
                    pingMs = connected?.pingMs,
                    modeLabel = if (state.appSettings.pnifoxCoreTurboDualExit) "pnifox-core v1.0.1 Turbo" else "pnifox-core v1.0.1",
                    isConnectedForSection = connected != null,
                    isTestingPing = state.isTestingPing,
                    onRetestPing = viewModel::testActivePing,
                    exitIp = connected?.exitIp.orEmpty(),
                    exitLocation = connected?.exitLocation.orEmpty(),
                )
            }

            // 3B. One-Tap Service Exit Switcher (Authenticated Local Control API)
            if (isConnected) {
                item {
                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                Column {
                                    Text(
                                        text = tr("Service Exit Switcher", "سوییچ سریع خروجی سرویس‌ها"),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = tr(
                                            "Not working? Tap Next Exit to pin another exit for 2 hours",
                                            "سرویسی باز نشد؟ با یک لمس به خروجی بعدی سوییچ کن (۲ ساعت)",
                                        ),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            IconButton(
                                onClick = viewModel::refreshServiceStatus,
                                enabled = !state.serviceStatusBusy,
                            ) {
                                if (state.serviceStatusBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = tr("Refresh", "بروزرسانی"))
                                }
                            }
                        }

                        val snap = state.serviceStatus
                        if (snap != null) {
                            if (snap.exits.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    snap.exits.forEach { ex ->
                                        val isReady = ex.state.equals("READY", ignoreCase = true)
                                        val locPart = if (ex.loc.isNotBlank()) " • ${ex.loc}" else ""
                                        PnifoxBadgePill(
                                            text = "${PnifoxCoreControlClient.exitDisplayName(ex.name)}: ${ex.state}$locPart",
                                            containerColor = if (isReady) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            },
                                            contentColor = if (isReady) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                        )
                                    }
                                }
                            }
                            if (state.serviceOverrideFeedback.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = state.serviceOverrideFeedback,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            snap.services.forEachIndexed { idx, svc ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                                val isPinned = !svc.pinnedExit.isNullOrBlank() && svc.pinRemainingSec > 0L
                                val remMin = ((svc.pinRemainingSec + 59L) / 60L).coerceAtLeast(1L)
                                val canSwitch = svc.preferExits.size > 1 && svc.probeType != "none"
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                        Text(
                                            text = tr(
                                                PnifoxCoreControlClient.serviceDisplayName(svc.id, persian = false),
                                                PnifoxCoreControlClient.serviceDisplayName(svc.id, persian = true),
                                            ),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = buildString {
                                                append(tr("Exit: ", "خروجی: "))
                                                append(PnifoxCoreControlClient.exitDisplayName(svc.currentExit))
                                                if (isPinned) {
                                                    append(tr(" • Pinned (${remMin}m)", " • قفل موقت ($remMin دقیقه)"))
                                                }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    if (canSwitch) {
                                        OutlinedButton(
                                            onClick = { viewModel.switchServiceNextExit(svc.id) },
                                            enabled = !state.serviceStatusBusy,
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Icon(Icons.Rounded.SwapHoriz, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(tr("Next Exit", "خروجی بعدی"), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    } else {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(
                                                text = tr("Locked", "قفل امن"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = tr(
                                    "Tap Refresh to inspect active service exits.",
                                    "برای مشاهده وضعیت خروجی سرویس‌ها دکمه بروزرسانی را بزنید.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // 4. Live Diagnostics (Auto-Pilot & ALPN h2 Scanner)
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Speed, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(
                            text = tr("Live ISP DPI Auto-Pilot & Edge Scanner", "تست زنده DPI اپراتور و اسکنر اختصاصی"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = viewModel::runAutopilotProbe,
                            enabled = !state.diagBusy && state.coreBinaryReady,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (state.diagBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Rounded.Shield, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(tr("Auto-Pilot (3s)", "تست DPI (۳ث)"), maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        OutlinedButton(
                            onClick = viewModel::runAlpnScan,
                            enabled = !state.diagBusy && state.coreBinaryReady,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("ALPN h2 Scan", "اسکن ALPN h2"))
                        }
                    }
                    if (state.diagOutput.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = state.diagOutput,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }

            // 5. Anti-DPI & Pre-Freeze Engine Controls
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text(
                            text = tr("Anti-DPI & Pre-Freeze Settings", "تنظیمات ضد-DPI و ضد‌فریز"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(tr("Turbo 3-Lane (Max Speed + Clean IP)", "حالت توربو ۳-مسیره (پرسرعت + بازگشایی سایت‌های تحریمی)"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Text(
                                tr("Iran Direct (1ms) • YouTube/Downloads via Fast MASQUE • ChatGPT/Gemini/Spotify/Steam via Opera VPN (EU/AM/AS) + Psiphon fallback", "سایت ایرانی مستقیم (۱ms) • یوتیوب و دانلود با سرعت کامل MASQUE • ChatGPT/Gemini/Spotify/Steam با Opera VPN (EU/AM/AS) + فالبک Psiphon"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.appSettings.pnifoxCoreTurboDualExit,
                            onCheckedChange = { checked -> viewModel.updateApp { it.copy(pnifoxCoreTurboDualExit = checked) } },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(tr("Global Foreign IP (All Sites)", "آی‌پی خارجی برای همه سایت‌ها"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Text(
                                tr("Forces a non-Iran foreign IP on EVERY site (browserleaks, ChatGPT, Gemini, Spotify, Steam, etc.)", "آی‌پی شما در همه سایت‌ها (چت‌جی‌پی‌تی، جمینای، اسپاتیفای و...) خارجی نمایش داده می‌شود."),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.appSettings.pnifoxCoreGlobalForeignIp,
                            onCheckedChange = { checked -> viewModel.updateApp { it.copy(pnifoxCoreGlobalForeignIp = checked) } },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = tr("Clean Foreign-IP Engine", "موتور آی‌پی خارجی"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = tr(
                            "Auto uses Opera VPN for domains + Psiphon for raw IPs & backup; or lock strictly to Psiphon or Opera VPN.",
                            "در حالت خودکار بهترین مسیر خارجی (اپرا و سایفون) هوشمند انتخاب می‌شود؛ یا می‌توانید یکی را ثابت کنید.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "AUTO" to tr("Auto (Opera + Psiphon)", "خودکار (اپرا + سایفون)"),
                            "PSIPHON" to tr("Psiphon Only", "فقط سایفون"),
                            "OPERA" to tr("Opera VPN Only", "فقط اپرا"),
                            "NONE" to tr("No Chain (Direct MASQUE)", "بدون زنجیره (فقط MASQUE)"),
                        ).forEach { (engineCode, label) ->
                            FilterChip(
                                selected = state.appSettings.pnifoxCoreCleanExitEngine.equals(engineCode, ignoreCase = true),
                                onClick = { viewModel.updateApp { it.copy(pnifoxCoreCleanExitEngine = engineCode) } },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                    val isNoChain = state.appSettings.pnifoxCoreCleanExitEngine.equals("NONE", ignoreCase = true)
                    if (isNoChain) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tr(
                                "Direct Native MASQUE mode: Opera VPN and Psiphon are completely disabled (zero chaining, lowest latency & battery use).",
                                "حالت مستقیم بدون زنجیره: اپرا و سایفون کاملاً خاموش‌اند و کل ترافیک مستقیم از تونل Native MASQUE عبور می‌کند (کمترین پینگ و مصرف باتری).",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = tr("Foreign Exit Country", "کشور آی‌پی خارجی"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = tr(
                            "Opera VPN uses 3 official regions (EU / AM / AS) auto-matched to your selection; Psiphon fallback uses the exact country.",
                            "کشور دلخواه را انتخاب کنید. اپرا نزدیک‌ترین منطقه (اروپا، آمریکا یا آسیا) و سایفون دقیقاً همان کشور را می‌دهد.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    val isOperaOnly = state.appSettings.pnifoxCoreCleanExitEngine.equals("OPERA", ignoreCase = true)
                    if (isOperaOnly) {
                        Text(
                            text = tr(
                                "Opera VPN supports 3 regions (Europe/Sweden, Americas/US, Asia/Singapore). Switch engine to Auto or Psiphon Only for exact countries like Germany or France.",
                                "موتور اپرا فقط ۳ منطقه (اروپا/سوئد، آمریکا، آسیا/سنگاپور) دارد. برای انتخاب کشور دقیق مثل آلمان، فرانسه یا انگلیس، موتور را روی «خودکار» یا «فقط سایفون» بگذارید.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                    val regionItems = if (isOperaOnly) {
                        listOf(
                            Triple("SE", "EU", tr("Europe (Sweden/EU)", "اروپا (سوئد / EU)")),
                            Triple("US", "US", tr("Americas (US)", "آمریکا (AM)")),
                            Triple("SG", "SG", tr("Asia (Singapore)", "آسیا — سنگاپور (AS)")),
                        )
                    } else {
                        listOf(
                            Triple("AUTO", "AUTO", tr("Auto", "خودکار")),
                            Triple("DE", "DE", tr("Germany", "آلمان")),
                            Triple("NL", "NL", tr("Netherlands", "هلند")),
                            Triple("US", "US", tr("United States", "آمریکا")),
                            Triple("CA", "CA", tr("Canada", "کانادا")),
                            Triple("GB", "GB", tr("UK", "انگلیس")),
                            Triple("FR", "FR", tr("France", "فرانسه")),
                            Triple("FI", "FI", tr("Finland", "فنلاند")),
                            Triple("JP", "JP", tr("Japan", "ژاپن")),
                            Triple("SG", "SG", tr("Singapore", "سنگاپور")),
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        regionItems.forEach { (flagCode, code, label) ->
                            val isSelected = if (isOperaOnly && code == "EU") {
                                state.appSettings.pnifoxCoreExitCountry.uppercase() in setOf("", "AUTO", "EU", "SE", "DE", "NL", "FR", "GB", "FI")
                            } else {
                                state.appSettings.pnifoxCoreExitCountry.equals(code, ignoreCase = true)
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = { viewModel.updateApp { it.copy(pnifoxCoreExitCountry = code) } },
                                leadingIcon = {
                                    ir.pnifox.core.ui.PnifoxCountryFlag(
                                        locationOrCode = flagCode,
                                        width = 20.dp,
                                        height = 14.dp,
                                    )
                                },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(tr("Auto-Pilot on Connect", "تنظیم خودکار عبور از فیلترینگ"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                tr("Fingerprints ISP in 3s and picks optimal anti-DPI strategy", "در ۳ ثانیه بهترین روش اتصال را برای اینترنت شما به‌طور خودکار انتخاب می‌کند."),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.appSettings.pnifoxCoreAutoPilot,
                            onCheckedChange = { checked -> viewModel.updateApp { it.copy(pnifoxCoreAutoPilot = checked) } },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Text(tr("Multi-Record TLS ClientHello Split", "شکست چندرکوردی TLS ClientHello"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                tr("Splits ClientHello into multiple RFC TLS records to defeat SNI DPI", "پکت ClientHello را به چند رکورد استاندارد TLS می‌شکند تا DPI نتواند SNI را بخواند"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = state.appSettings.pnifoxCoreTlsRecordSplit,
                            onCheckedChange = { checked -> viewModel.updateApp { it.copy(pnifoxCoreTlsRecordSplit = checked) } },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    Text(
                        text = tr("Pre-Freeze Connection Rotation TTL", "بازه چرخش پیش‌دستانه ضد‌فریز (Pre-Freeze TTL)"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(6 to "6s", 9 to "9s", 12 to "12s", 0 to tr("Off", "خاموش")).forEach { (sec, label) ->
                            FilterChip(
                                selected = state.appSettings.pnifoxCorePrewarmTtlSec == sec,
                                onClick = { viewModel.updateApp { it.copy(pnifoxCorePrewarmTtlSec = sec) } },
                                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = if (state.appSettings.pnifoxCorePrewarmTtlSec == sec) {
                                    { Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp)) }
                                } else null,
                            )
                        }
                    }
                }
            }

            // 6. Live Logs
            item {
                LiveActivityLogPanel(
                    tunnelState = state.tunnelState,
                    section = ActiveSectionEngine.PNIFOX_CORE,
                    logs = state.logs,
                    onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
                    onExpandAll = { showLogsSheet = true },
                    cardPadding = metrics.cardPadding,
                )
            }
        }
    }

    if (showLogsSheet) {
        CoreLogsModalSheet(
            logs = state.logs,
            onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
            onClear = viewModel::clearLogs,
            onDismiss = { showLogsSheet = false },
        )
    }
}
