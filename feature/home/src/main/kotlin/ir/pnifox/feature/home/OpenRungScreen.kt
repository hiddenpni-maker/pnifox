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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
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
import ir.pnifox.core.model.OpenRungRelayInfo
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.NativeBinaryRegistry
import ir.pnifox.core.vpn.NativeProcessManager
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class OpenRungUiState(
    val appSettings: AppSettings = AppSettings(),
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val bridgeReady: Boolean = false,
    val xrayReady: Boolean = false,
    val isTestingPing: Boolean = false,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val probingRelays: Boolean = false,
    val relays: List<OpenRungRelayInfo> = emptyList(),
    val probeError: String = "",
    val logs: List<LogEntry> = emptyList(),
)

private data class OpenRungAuxState(
    val isTestingPing: Boolean = false,
    val probingRelays: Boolean = false,
    val relays: List<OpenRungRelayInfo> = emptyList(),
    val probeError: String = "",
)

@HiltViewModel
class OpenRungViewModel @Inject constructor(
    private val prefs: PreferencesRepository,
    private val vpnController: VpnController,
    private val processManager: NativeProcessManager,
    private val binaryRegistry: NativeBinaryRegistry,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {

    private val auxFlow = MutableStateFlow(OpenRungAuxState())

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx -> longArrayOf(rx, tx, sRx, sTx) }

    private val binsFlow = MutableStateFlow(binaryRegistry.inspectAll())
    private var probeJob: kotlinx.coroutines.Job? = null
    private val probeGen = java.util.concurrent.atomic.AtomicLong(0L)

    fun refreshBinaries() {
        binsFlow.value = binaryRegistry.inspectAll()
    }

    val uiState: StateFlow<OpenRungUiState> = combine(
        prefs.appSettingsFlow,
        vpnController.tunnelState,
        trafficFlow,
        auxFlow,
        logRingBuffer.logsFlow,
    ) { app, tunnel, traffic, aux, logList ->
        val bins = binsFlow.value
        val bridgeOk = bins.firstOrNull { it.binary == NativeBinaryId.OPENRUNG }?.isAvailable ?: false
        val xrayOk = bins.firstOrNull { it.binary == NativeBinaryId.XRAY }?.isAvailable ?: false
        OpenRungUiState(
            appSettings = app,
            tunnelState = tunnel,
            bridgeReady = bridgeOk,
            xrayReady = xrayOk,
            isTestingPing = aux.isTestingPing,
            rxSpeedBps = traffic[0],
            txSpeedBps = traffic[1],
            sessionRxBytes = traffic[2],
            sessionTxBytes = traffic[3],
            probingRelays = aux.probingRelays,
            relays = aux.relays,
            probeError = aux.probeError,
            logs = logList,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OpenRungUiState())

    fun prepareVpnIntent() = vpnController.prepareVpnPermissionIntent()

    fun toggleConnect() {
        viewModelScope.launch { vpnController.connectOrToggle(ActiveSectionEngine.OPENRUNG) }
    }

    fun startAfterPermission() {
        viewModelScope.launch { vpnController.startConnection(ActiveSectionEngine.OPENRUNG) }
    }

    fun testActivePing() {
        if (auxFlow.value.isTestingPing) return
        viewModelScope.launch {
            auxFlow.update { it.copy(isTestingPing = true) }
            runCatching { vpnController.refreshActiveRealDelay() }
            auxFlow.update { it.copy(isTestingPing = false) }
        }
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { prefs.updateAppSettings(transform) }
    }

    fun selectCountry(code: String) {
        probeJob?.cancel()
        probeGen.incrementAndGet()
        auxFlow.update { it.copy(probingRelays = false, relays = emptyList(), probeError = "") }
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(openRungCountry = code.trim().uppercase().ifBlank { "AUTO" }, openRungRelayId = "") }
        }
    }

    fun probeRelays() {
        probeJob?.cancel()
        val gen = probeGen.incrementAndGet()
        val country = uiState.value.appSettings.openRungCountry
        probeJob = viewModelScope.launch {
            auxFlow.update { it.copy(probingRelays = true, probeError = "") }
            val res = processManager.fetchOpenRungRelays(country)
            if (probeGen.get() != gen) return@launch
            auxFlow.update { cur ->
                res.fold(
                    onSuccess = { list -> cur.copy(probingRelays = false, relays = list, probeError = "") },
                    onFailure = { err -> cur.copy(probingRelays = false, probeError = err.message ?: "Probe failed") },
                )
            }
        }
    }

    fun exportLogs(): String = logRingBuffer.exportPlainText()
    fun clearLogs() = logRingBuffer.clear()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenRungRoute(viewModel: OpenRungViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val app = state.appSettings
    val clipboard = LocalClipboardManager.current
    var showLogsSheet by remember { mutableStateOf(false) }

    val vpnPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) viewModel.startAfterPermission()
    }

    val isConnected = state.tunnelState is TunnelState.Connected &&
        (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.OPENRUNG
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.OPENRUNG

    fun onConnectTap() {
        if (isConnected || isConnecting) {
            viewModel.toggleConnect()
            return
        }
        if (!state.bridgeReady || !state.xrayReady) {
            viewModel.refreshBinaries()
            return
        }
        if (app.connectionMode == ConnectionMode.VPN) {
            val intent = viewModel.prepareVpnIntent()
            if (intent != null) {
                vpnPermLauncher.launch(intent)
                return
            }
        }
        viewModel.toggleConnect()
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Hero Connect Card
            item {
                PnifoxCard {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        FoxConnectionMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.OPENRUNG,
                            onSuggestionClick = { onConnectTap() },
                        )
                        Spacer(Modifier.height(10.dp))
                        PnifoxConnectButton(
                            isConnected = isConnected,
                            isConnecting = isConnecting,
                            onClick = { onConnectTap() },
                        )
                        Spacer(Modifier.height(10.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PnifoxBadgePill(tr("VLESS Reality + WSS/CDN", "موتور VLESS Reality + WSS"))
                            PnifoxBadgePill(
                                text = if (state.bridgeReady && state.xrayReady) {
                                    tr("Cores Ready", "هسته آماده")
                                } else {
                                    tr("Core Missing", "هسته ناقص")
                                },
                            )
                        }
                    }
                }
            }

            // 2. Live Telemetry
            if (isConnected || isConnecting) {
                item {
                    val connected = (state.tunnelState as? TunnelState.Connected)
                        ?.takeIf { it.section == ActiveSectionEngine.OPENRUNG }
                    TunnelTelemetryRow(
                        rxSpeedBps = state.rxSpeedBps,
                        txSpeedBps = state.txSpeedBps,
                        sessionRxBytes = state.sessionRxBytes,
                        sessionTxBytes = state.sessionTxBytes,
                        pingMs = connected?.pingMs,
                        modeLabel = if (app.connectionMode == ConnectionMode.VPN) tr("VPN", "VPN") else tr("Proxy", "پروکسی"),
                        isConnectedForSection = isConnected,
                        isTestingPing = state.isTestingPing,
                        onRetestPing = { viewModel.testActivePing() },
                        exitIp = connected?.exitIp.orEmpty(),
                        exitLocation = connected?.exitLocation.orEmpty(),
                        networkChangeSummary = connected?.networkChangeSummary.orEmpty(),
                    )
                }
            }

            // 3. Mandatory UDP / Voice Call / Gaming Notice Card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = tr("Best For & Known Limitation (TCP-Only)", "کاربرد و محدودیت مهم OpenRung"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr(
                                    "Free, zero-account VLESS+REALITY relay network with automatic WSS/CDN fallback. Great for fast web browsing, YouTube, AI tools, and Telegram chat.",
                                    "شبکه رله رایگان و بدون نیاز به اکانت با پروتکل VLESS+REALITY و پشتیبانی خودکار WSS/CDN. عالی و سریع برای وب‌گردی، یوتیوب، ابزارهای هوش مصنوعی و چت تلگرام.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = tr(
                                    "Note: OpenRung relays block UDP, so it is NOT suitable for Telegram voice/video calls or online gaming. Use PNIFOX Core for calls and gaming.",
                                    "توجه مهم: رله‌های OpenRung ترافیک UDP را مسدود می‌کنند؛ بنابراین برای تماس صوتی/تصویری تلگرام یا گیم آنلاین مناسب نیست. برای تماس و گیم از «هسته PNIFOX» استفاده کنید.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            // 4. Country & Transport Settings
            item {
                PnifoxCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = tr("Relay Region & Transport", "منطقه رله و روش اتصال"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        val countries = listOf(
                            "AUTO" to tr("Auto (Fastest)", "خودکار (سریع‌ترین)"),
                            "DE" to tr("Germany", "آلمان"),
                            "US" to tr("United States", "آمریکا"),
                            "JP" to tr("Japan", "ژاپن"),
                            "KR" to tr("South Korea", "کره جنوبی"),
                            "AU" to tr("Australia", "استرالیا"),
                            "BG" to tr("Bulgaria", "بلغارستان"),
                            "FI" to tr("Finland", "فنلاند"),
                            "NL" to tr("Netherlands", "هلند"),
                            "FR" to tr("France", "فرانسه"),
                            "GB" to tr("UK", "انگلیس"),
                        )
                        PnifoxListDropdown(
                            label = tr("Relay Country", "کشور رله خروجی"),
                            selectedId = app.openRungCountry,
                            options = countries.map { (code, label) -> DropdownOption(code, label) },
                            onSelect = { code -> viewModel.selectCountry(code) },
                        )

                        val transports = listOf(
                            "auto" to tr("Auto (REALITY → WSS)", "خودکار (REALITY ← WSS)"),
                            "reality" to tr("REALITY Direct", "مستقیم REALITY"),
                            "wss" to tr("WSS CDN Only", "فقط WSS روی CDN"),
                        )
                        PnifoxListDropdown(
                            label = tr("Transport Mode", "روش اتصال / ترنسپورت"),
                            selectedId = app.openRungTransportMode,
                            options = transports.map { (mode, label) -> DropdownOption(mode, label) },
                            onSelect = { mode -> viewModel.updateApp { it.copy(openRungTransportMode = mode) } },
                        )
                    }
                }
            }

            // 5. Relay Explorer
            item {
                PnifoxCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr("Signed Relay Explorer", "لیست رله‌های امضاشده"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            OutlinedButton(
                                onClick = { viewModel.probeRelays() },
                                enabled = !state.probingRelays,
                            ) {
                                if (state.probingRelays) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Scan Relays", "اسکن رله‌ها"))
                            }
                        }

                        if (app.openRungRelayId.isNotBlank()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = tr("Pinned: ${app.openRungRelayId}", "رله انتخابی: ${app.openRungRelayId}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                                OutlinedButton(onClick = { viewModel.updateApp { it.copy(openRungRelayId = "") } }) {
                                    Text(tr("Reset Auto", "بازگشت به خودکار"))
                                }
                            }
                        }

                        if (state.probeError.isNotBlank()) {
                            Text(
                                text = state.probeError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }

                        if (state.relays.isEmpty() && !state.probingRelays) {
                            Text(
                                text = tr(
                                    "Tap Connect for automatic fastest relay selection, or Scan Relays to inspect live latency.",
                                    "برای انتخاب خودکار سریع‌ترین رله مستقیماً روی اتصال بزنید، یا برای مشاهده پینگ رله‌ها «اسکن رله‌ها» را بزنید.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            var showAllRelays by remember(state.relays) { mutableStateOf(false) }
                            val visibleRelays = if (showAllRelays) state.relays else state.relays.take(12)
                            if (state.relays.size > 12) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (showAllRelays) {
                                            tr("Showing all ${state.relays.size} relays", "نمایش همه ${state.relays.size} رله")
                                        } else {
                                            tr("Showing 12 of ${state.relays.size} relays", "نمایش ۱۲ از ${state.relays.size} رله")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedButton(onClick = { showAllRelays = !showAllRelays }) {
                                        Text(if (showAllRelays) tr("Show top 12", "۱۲ مورد اول") else tr("Show all", "نمایش همه"))
                                    }
                                }
                            }
                            visibleRelays.forEach { r ->
                                val pinned = app.openRungRelayId == r.id
                                Surface(
                                    onClick = { viewModel.updateApp { it.copy(openRungRelayId = if (pinned) "" else r.id) } },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (pinned) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        if (r.country.isNotBlank()) {
                                            ir.pnifox.core.ui.PnifoxCountryFlag(
                                                locationOrCode = r.country,
                                                width = 22.dp,
                                                height = 16.dp,
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        val shortId = if (r.id.length > 18) "${r.id.take(10)}…${r.id.takeLast(4)}" else r.id
                                        val countryTag = r.country.ifBlank { "?" }
                                        val primaryTitle = if (r.city.isNotBlank()) {
                                            "${r.city} ($countryTag)"
                                        } else {
                                            "\u2066$shortId\u2069 ($countryTag)"
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = primaryTitle,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            val caps = buildList {
                                                if (r.hasReality) add("REALITY")
                                                if (r.hasWss) add("WSS")
                                                if (r.city.isNotBlank()) add("\u2066$shortId\u2069")
                                            }.joinToString(" • ")
                                            Text(
                                                text = caps,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        Text(
                                            text = if (r.latencyMs > 0) "\u2066${r.latencyMs} ms\u2069" else "—",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = if (r.latencyMs in 1..220) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Live Logs
}
    }

    if (showLogsSheet) {
        CoreLogsModalSheet(
            logs = state.logs,
            onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
            onClear = { viewModel.clearLogs() },
            onDismiss = { showLogsSheet = false },
        )
    }
}