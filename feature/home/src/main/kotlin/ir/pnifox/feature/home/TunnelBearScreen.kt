package ir.pnifox.feature.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.NativeBinaryId
import ir.pnifox.core.model.TunnelBearServerOption
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.FoxEyePrivacyToggle
import ir.pnifox.core.ui.LiveActivityLogPanel
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.PnifoxCountryFlag
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.maskEmailForPrivacy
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
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class TunnelBearUiState(
    val appSettings: AppSettings = AppSettings(),
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val singBoxReady: Boolean = false,
    val servers: List<TunnelBearServerOption> = emptyList(),
    val savedEmail: String = "",
    val hasSavedPassword: Boolean = false,
    val isDownloadingZip: Boolean = false,
    val isVerifyingAccount: Boolean = false,
    val statusMessage: String = "",
    val statusIsError: Boolean = false,
    val isTestingPing: Boolean = false,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val logs: List<LogEntry> = emptyList(),
)

private data class TunnelBearAuxState(
    val servers: List<TunnelBearServerOption> = emptyList(),
    val savedEmail: String = "",
    val hasSavedPassword: Boolean = false,
    val isDownloadingZip: Boolean = false,
    val isVerifyingAccount: Boolean = false,
    val statusMessage: String = "",
    val statusIsError: Boolean = false,
    val isTestingPing: Boolean = false,
)

@HiltViewModel
class TunnelBearViewModel @Inject constructor(
    private val prefs: PreferencesRepository,
    private val dataRepo: ir.pnifox.core.database.PnifoxDataRepository,
    private val vpnController: VpnController,
    private val processManager: NativeProcessManager,
    private val binaryRegistry: NativeBinaryRegistry,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {
    val savedProfiles: StateFlow<List<ir.pnifox.core.model.ProxyProfile>> = dataRepo.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val auxFlow = MutableStateFlow(TunnelBearAuxState())

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx -> longArrayOf(rx, tx, sRx, sTx) }

    private val hasSingBoxCached: Boolean by lazy {
        binaryRegistry.inspectAll().any { it.binary == NativeBinaryId.SING_BOX && it.isAvailable }
    }

    val uiState: StateFlow<TunnelBearUiState> = combine(
        prefs.appSettingsFlow,
        vpnController.tunnelState,
        trafficFlow,
        auxFlow,
        logRingBuffer.logsFlow,
    ) { app, tunnel, traffic, aux, logList ->
        val hasSingBox = hasSingBoxCached
        TunnelBearUiState(
            appSettings = app,
            tunnelState = tunnel,
            singBoxReady = hasSingBox,
            servers = aux.servers,
            savedEmail = aux.savedEmail,
            hasSavedPassword = aux.hasSavedPassword,
            isDownloadingZip = aux.isDownloadingZip,
            isVerifyingAccount = aux.isVerifyingAccount,
            statusMessage = aux.statusMessage,
            statusIsError = aux.statusIsError,
            isTestingPing = aux.isTestingPing,
            rxSpeedBps = traffic[0],
            txSpeedBps = traffic[1],
            sessionRxBytes = traffic[2],
            sessionTxBytes = traffic[3],
            logs = logList,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), TunnelBearUiState())

    fun refreshLocalState() {
        val srvs = processManager.listTunnelBearServers()
        val (email, pass) = processManager.loadTunnelBearCredentials()
        auxFlow.update {
            it.copy(
                servers = srvs,
                savedEmail = email,
                hasSavedPassword = pass.isNotBlank(),
            )
        }
    }

    fun prepareVpnIntent() = vpnController.prepareVpnPermissionIntent()

    fun toggleConnect() {
        viewModelScope.launch { vpnController.connectOrToggle(ActiveSectionEngine.TUNNELBEAR) }
    }

    fun startAfterPermission() {
        viewModelScope.launch { vpnController.startConnection(ActiveSectionEngine.TUNNELBEAR) }
    }

    fun testActivePing() {
        if (auxFlow.value.isTestingPing) return
        viewModelScope.launch {
            auxFlow.update { it.copy(isTestingPing = true) }
            runCatching { vpnController.refreshActiveRealDelay() }
            auxFlow.update { it.copy(isTestingPing = false) }
        }
    }

    fun saveCredentials(email: String, password: String, onVerifiedSaved: () -> Unit = {}) {
        if (auxFlow.value.isVerifyingAccount) return
        val cleanEmail = email.trim()
        val emailPattern = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\$")
        if (!emailPattern.matches(cleanEmail)) {
            auxFlow.update {
                it.copy(
                    statusMessage = "فرمت ایمیل معتبر نیست! لطفاً ایمیل واقعی اکانت TunnelBear را وارد کنید (مثلاً user@gmail.com).",
                    statusIsError = true,
                )
            }
            return
        }
        if (password.length < 4 || password.isBlank()) {
            auxFlow.update {
                it.copy(
                    statusMessage = "رمز عبور باید حداقل ۴ کاراکتر باشد.",
                    statusIsError = true,
                )
            }
            return
        }
        viewModelScope.launch {
            auxFlow.update {
                it.copy(
                    isVerifyingAccount = true,
                    statusMessage = "در حال بررسی واقعی ایمیل و رمز با سرور TunnelBear...",
                    statusIsError = false,
                )
            }
            val activePort = (uiState.value.tunnelState as? TunnelState.Connected)?.localSocksPort
            val res = processManager.verifyTunnelBearCredentials(
                email = cleanEmail,
                password = password,
                appSettings = uiState.value.appSettings,
                activeTunnelSocksPort = activePort,
            )
            res.fold(
                onSuccess = { msg ->
                    processManager.saveTunnelBearCredentials(cleanEmail, password)
                    auxFlow.update {
                        it.copy(
                            isVerifyingAccount = false,
                            savedEmail = cleanEmail,
                            hasSavedPassword = true,
                            statusMessage = msg,
                            statusIsError = false,
                        )
                    }
                    onVerifiedSaved()
                },
                onFailure = { err ->
                    auxFlow.update {
                        it.copy(
                            isVerifyingAccount = false,
                            statusMessage = err.message ?: "تایید اکانت توسط سرور TunnelBear ناموفق بود — اکانت ذخیره نشد.",
                            statusIsError = true,
                        )
                    }
                },
            )
        }
    }

    fun clearCredentials() {
        processManager.clearTunnelBearCredentials()
        auxFlow.update {
            it.copy(
                savedEmail = "",
                hasSavedPassword = false,
                statusMessage = "اطلاعات ذخیره شده حذف شد.",
                statusIsError = false,
            )
        }
    }

    fun clearConfigs() {
        processManager.clearTunnelBearConfigs()
        auxFlow.update {
            it.copy(
                servers = emptyList(),
                statusMessage = "پروفایل‌های OpenVPN پاک شدند.",
                statusIsError = false,
            )
        }
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(tunnelBearServerId = "", tunnelBearCountry = "AUTO") }
        }
    }

    fun downloadOfficialZip() {
        if (auxFlow.value.isDownloadingZip) return
        viewModelScope.launch {
            auxFlow.update { it.copy(isDownloadingZip = true, statusMessage = "", statusIsError = false) }
            val activePort = (uiState.value.tunnelState as? TunnelState.Connected)?.localSocksPort
            val res = processManager.downloadTunnelBearZip(socksPortOverride = activePort)
            res.fold(
                onSuccess = { list ->
                    auxFlow.update {
                        it.copy(
                            isDownloadingZip = false,
                            servers = list,
                            statusMessage = "${list.size} سرور رسمی TunnelBear دریافت و آماده شد!",
                            statusIsError = false,
                        )
                    }
                    pickDefaultServerIfUnset(list)
                },
                onFailure = { err ->
                    auxFlow.update {
                        it.copy(
                            isDownloadingZip = false,
                            statusMessage = "دانلود مستقیم ناموفق بود (${err.message ?: "خطای شبکه"}). اگر فیلتر است اول با رفع فیلتر/OpenRung وصل شوید یا فایل openvpn.zip را دستی انتخاب کنید.",
                            statusIsError = true,
                        )
                    }
                },
            )
        }
    }

    fun importFileBytes(fileName: String, bytes: ByteArray) {
        viewModelScope.launch {
            val isZip = fileName.endsWith(".zip", ignoreCase = true) ||
                (bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte())
            val res = if (isZip) {
                processManager.importTunnelBearZipBytes(bytes)
            } else {
                processManager.importSingleOvpnText(fileName, bytes.toString(Charsets.UTF_8))
            }
            res.fold(
                onSuccess = { list ->
                    auxFlow.update {
                        it.copy(
                            servers = list,
                            statusMessage = "${list.size} پروفایل OpenVPN با موفقیت ایمپورت شد!",
                            statusIsError = false,
                        )
                    }
                    pickDefaultServerIfUnset(list)
                },
                onFailure = { err ->
                    auxFlow.update {
                        it.copy(
                            statusMessage = err.message ?: "خطا در خواندن فایل انتخابی",
                            statusIsError = true,
                        )
                    }
                },
            )
        }
    }

    private fun pickDefaultServerIfUnset(list: List<TunnelBearServerOption>) {
        if (list.isEmpty()) return
        val curId = uiState.value.appSettings.tunnelBearServerId
        if (curId.isNotBlank() && list.any { it.id == curId }) return
        val preferred = list.firstOrNull { it.countryCode.equals("DE", ignoreCase = true) }
            ?: list.firstOrNull { it.countryCode.equals("NL", ignoreCase = true) }
            ?: list.first()
        selectServer(preferred)
    }

    fun selectServer(server: TunnelBearServerOption) {
        viewModelScope.launch {
            prefs.updateAppSettings {
                it.copy(
                    tunnelBearServerId = server.id,
                    tunnelBearCountry = server.countryCode.ifBlank { "AUTO" },
                )
            }
        }
    }

    fun setTransportMode(mode: String) {
        val clean = when (mode.trim().lowercase()) {
            "direct" -> "direct"
            "warp" -> "warp"
            else -> "openrung"
        }
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(tunnelBearTransportMode = clean) }
        }
    }

    fun setProtocolOverride(proto: String) {
        val clean = when (proto.trim().lowercase()) {
            "tcp" -> "tcp"
            "udp" -> "udp"
            else -> "auto"
        }
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(tunnelBearProtocolOverride = clean) }
        }
    }

    fun updateChainBridgeSettings(block: (ir.pnifox.core.model.ChainBridgeSettings) -> ir.pnifox.core.model.ChainBridgeSettings) {
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(chainBridgeSettings = block(it.chainBridgeSettings)) }
        }
    }

    fun reportError(msg: String) {
        auxFlow.update { it.copy(statusMessage = msg, statusIsError = true) }
    }

    fun exportLogs(): String = logRingBuffer.exportPlainText()
    fun clearLogs() = logRingBuffer.clear()
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TunnelBearRoute(
    viewModel: TunnelBearViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val app = state.appSettings
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ioScope = rememberCoroutineScope()

    var showLogsSheet by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(true) }
    var showCredsCard by remember { mutableStateOf(true) }
    var showServerSheet by remember { mutableStateOf(false) }
    var revealAccountEmail by remember { mutableStateOf(false) }
    var showPassword by remember { mutableStateOf(false) }
    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.refreshLocalState()
    }
    LaunchedEffect(state.servers.size, state.hasSavedPassword) {
        if (state.servers.isNotEmpty() && state.hasSavedPassword) {
            showGuide = false
        }
    }

    val vpnPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) viewModel.startAfterPermission()
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        ioScope.launch {
            runCatching {
                val name = uri.lastPathSegment?.substringAfterLast('/') ?: "tunnelbear.ovpn"
                val maxBytes = 12 * 1024 * 1024
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val out = java.io.ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = stream.read(buf)
                            if (n <= 0) break
                            if (out.size() + n > maxBytes) error("حجم فایل بیشتر از ۱۲ مگابایت است.")
                            out.write(buf, 0, n)
                        }
                        out.toByteArray()
                    } ?: error("امکان خواندن فایل انتخاب‌شده وجود نداشت.")
                }
                viewModel.importFileBytes(name, bytes)
            }.onFailure { err ->
                viewModel.reportError(err.message ?: "خطا در باز کردن فایل")
            }
        }
    }

    val isConnected = state.tunnelState is TunnelState.Connected &&
        (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.TUNNELBEAR
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.TUNNELBEAR

    fun onConnectTap() {
        if (isConnected || isConnecting) {
            viewModel.toggleConnect()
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

    val selectedServer = state.servers.firstOrNull { it.id == app.tunnelBearServerId }
        ?: state.servers.firstOrNull { it.countryCode.equals(app.tunnelBearCountry, ignoreCase = true) }
        ?: state.servers.firstOrNull()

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
                            section = ActiveSectionEngine.TUNNELBEAR,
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
                            val tbProtoTag = when (app.tunnelBearProtocolOverride.trim().lowercase()) {
                                "tcp" -> "TCP"
                                "udp" -> "UDP"
                                else -> "Auto"
                            }
                            PnifoxBadgePill(
                                when (app.tunnelBearTransportMode.lowercase()) {
                                    "direct" -> tr("Direct OpenVPN ($tbProtoTag)", "OpenVPN مستقیم ($tbProtoTag)")
                                    "warp" -> tr("WARP → OpenVPN ($tbProtoTag)", "WARP ← OpenVPN ($tbProtoTag)")
                                    else -> tr("OpenRung → OpenVPN ($tbProtoTag)", "OpenRung ← OpenVPN ($tbProtoTag)")
                                },
                            )
                            PnifoxBadgePill(
                                text = if (state.servers.isNotEmpty() && state.hasSavedPassword && state.singBoxReady) {
                                    tr("Ready", "آماده اتصال")
                                } else {
                                    tr("Setup Needed", "نیازمند تنظیم اولیه")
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
                        ?.takeIf { it.section == ActiveSectionEngine.TUNNELBEAR }
                    TunnelTelemetryRow(
                        rxSpeedBps = state.rxSpeedBps,
                        txSpeedBps = state.txSpeedBps,
                        sessionRxBytes = state.sessionRxBytes,
                        sessionTxBytes = state.sessionTxBytes,
                        pingMs = connected?.pingMs,
                        modeLabel = if (app.connectionMode == ConnectionMode.VPN) "VPN" else tr("Proxy", "پروکسی"),
                        isConnectedForSection = isConnected,
                        isTestingPing = state.isTestingPing,
                        onRetestPing = { viewModel.testActivePing() },
                        exitIp = connected?.exitIp.orEmpty(),
                        exitLocation = connected?.exitLocation.orEmpty(),
                        networkChangeSummary = connected?.networkChangeSummary.orEmpty(),
                    )
                }
            }

            // Status Banner
            if (state.statusMessage.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (state.statusIsError) MaterialTheme.colorScheme.errorContainer
                        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.statusIsError) MaterialTheme.colorScheme.onErrorContainer
                            else MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
            }

            // 3. Accordion Step-by-Step Setup Guide
            item {
                PnifoxCard(highlighted = !state.hasSavedPassword || state.servers.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showGuide = !showGuide },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text(
                                text = tr("How to Use TunnelBear (Free 10GB/mo in Iran)", "راهنمای کامل شروع کار با تانل‌بیر (۱۰ گیگ رایگان)"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(if (showGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = showGuide) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider()
                            Text(
                                text = tr(
                                    "TunnelBear gives clean commercial exit IPs that usually open Gemini, ChatGPT, and foreign services smoothly. Users in Iran typically receive 10GB/month free on their anti-censorship tier.",
                                    "تانل‌بیر آی‌پی‌های خروجی تمیز و تجاری می‌ده که معمولاً سرویس‌هایی مثل Gemini و ChatGPT رو راحت باز می‌کنن. اکانت رایگان عادی ۲ گیگ هست ولی طبق طرح ضدسانسور TunnelBear، کاربران ایران معمولاً ماهی ۱۰ گیگ رایگان می‌گیرن.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = tr(
                                    "1) Tap 'Sign Up / Login on TunnelBear' below. First test without any VPN to see if signup/login works directly on your network; if blocked, use any working VPN (or another section in PNI Fox) to create your account.\n" +
                                        "2) Enter your email & a password (min 8 chars), tap Create Account, then open the confirmation email in your inbox to activate your account. (Already have one? Tap 'Or use an existing account'.)\n" +
                                        "3) In Step 1 below, tap 'Download Official Pack' to load all countries automatically (or import a .zip / .ovpn manually).\n" +
                                        "4) In Step 2 below, enter that exact same email & password and tap 'Save Securely'.\n" +
                                        "5) Pick a country and tap Connect! Chaining Guide: If Direct OpenVPN (try TCP 443 first) doesn't connect on your ISP, switch 'Chain / Upstream Bridge (Hop 1)' below to 'Chain via WARP' or 'Chain via OpenRung' so traffic tunnels through the bridge first and exits cleanly from TunnelBear.",
                                    "۱) روی دکمه «ثبت‌نام / ورود به حساب TunnelBear» زیر بزنید. اول بدون فیلترشکن تست کنید ببینید صفحه ثبت‌نام و ورود روی اینترنت شما باز می‌شود یا نه؛ اگر فیلتر بود با هر فیلترشکن دیگری (یا بخش‌های دیگر همین برنامه) وصل شوید و اکانت بسازید.\n" +
                                        "۲) ایمیل و رمز عبور (حداقل ۸ کاراکتر) وارد کنید و Create Account را بزنید، بعد حتماً لینک تایید ایمیل TunnelBear را باز کنید تا اکانت فعال شود. (اگر از قبل اکانت دارید، روی Or use an existing account بزنید.)\n" +
                                        "۳) در مرحله ۱ پایین روی «دانلود بسته رسمی openvpn.zip» بزنید تا همه کشورها خودکار اضافه شوند (یا فایل .zip / .ovpn را دستی وارد کنید).\n" +
                                        "۴) در مرحله ۲ پایین همان ایمیل و رمز اکانت را وارد و «ذخیره امن» کنید.\n" +
                                        "۵) کشور دلخواه را انتخاب و وصل شوید! راهنمای زنجیر کردن (Chain): اگر حالت مستقیم (اول TCP 443 را تست کنید) روی اینترنت شما وصل نشد، در بخش «چین / پل عبوری (لایه اول)» پایین، حالت را روی «زنجیره با WARP» یا «زنجیره با OpenRung» بگذارید تا اول از فیلترینگ عبور کند و سپس آی‌پی تمیز TunnelBear بگیرید.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(
                                                Intent.ACTION_VIEW,
                                                Uri.parse("https://www.tunnelbear.com/account/signup"),
                                            ),
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(tr("Sign Up / Login on TunnelBear", "ثبت‌نام / ورود به حساب TunnelBear"))
                            }
                        }
                    }
                }
            }

            // 4. Config Bundle Import / Download Card
            item {
                PnifoxCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Step 1 • OpenVPN Configs", "مرحله ۱ • فایل‌های کانفیگ OpenVPN"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = if (state.servers.isEmpty()) {
                                    tr("No configs imported yet", "هنوز هیچ کانفیگی اضافه نشده")
                                } else {
                                    tr("${state.servers.size} servers loaded", "${state.servers.size} کشور/سرور آماده است")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (state.servers.isEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (state.servers.isNotEmpty()) {
                            OutlinedButton(onClick = { viewModel.clearConfigs() }) {
                                Text(tr("Clear", "حذف"))
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Button(
                            onClick = { viewModel.downloadOfficialZip() },
                            enabled = !state.isDownloadingZip,
                        ) {
                            if (state.isDownloadingZip) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                            } else {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(tr("Download Official Pack", "دانلود بسته رسمی openvpn.zip"))
                        }
                        OutlinedButton(
                            onClick = { filePickerLauncher.launch(arrayOf("application/zip", "application/x-openvpn-profile", "*/*")) },
                        ) {
                            Icon(Icons.Rounded.Public, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Import .zip / .ovpn", "ایمپورت فایل .zip / .ovpn"))
                        }
                    }
                }
            }

            // 5. Accordion Credentials Card
            item {
                PnifoxCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCredsCard = !showCredsCard },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text(
                                text = tr("Step 2 • Account Email & Password", "مرحله ۲ • ایمیل و رمز اکانت TunnelBear"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (state.hasSavedPassword) {
                            Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Icon(if (showCredsCard) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = showCredsCard) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.savedEmail.isNotBlank() && state.hasSavedPassword) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.CheckCircle,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    text = tr("Saved Credentials (Verified on Connect)", "اکانت ذخیره شده (تایید هنگام اتصال)"),
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                )
                                            }
                                            FoxEyePrivacyToggle(
                                                revealed = revealAccountEmail,
                                                onToggle = { revealAccountEmail = !revealAccountEmail },
                                            )
                                        }
                                        Text(
                                            text = maskEmailForPrivacy(state.savedEmail, revealed = revealAccountEmail),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = tr("Verified by TunnelBear server on connect", "صحت رمز هنگام اتصال به سرور بررسی می‌شود"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.weight(1f),
                                            )
                                            OutlinedButton(
                                                onClick = { viewModel.clearCredentials() },
                                            ) {
                                                Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text(tr("Remove", "حذف اکانت"))
                                            }
                                        }
                                    }
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                Text(
                                    text = tr("Replace with another account:", "ثبت یا جایگزینی با اکانت جدید:"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            val tbEmailRegex = remember { Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\$") }
                            val emailValid = tbEmailRegex.matches(emailInput.trim())
                            val showEmailErr = emailInput.isNotBlank() && !emailValid
                            val passValid = passwordInput.length >= 4
                            val showPassErr = passwordInput.isNotBlank() && !passValid

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = { emailInput = it },
                                label = { Text(tr("TunnelBear Email", "ایمیل اکانت TunnelBear"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                placeholder = { Text("name@example.com") },
                                leadingIcon = { Icon(Icons.Rounded.Email, null, modifier = Modifier.size(18.dp)) },
                                isError = showEmailErr,
                                supportingText = if (showEmailErr) {
                                    { Text(tr("Enter a valid email address", "فرمت ایمیل صحیح نیست (مثال: name@gmail.com)")) }
                                } else null,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text(tr("TunnelBear Password", "رمز عبور اکانت TunnelBear"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = { Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp)) },
                                isError = showPassErr,
                                supportingText = if (showPassErr) {
                                    { Text(tr("Password must be at least 4 characters", "رمز عبور باید حداقل ۴ کاراکتر باشد")) }
                                } else null,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showPassword) tr("Hide password", "مخفی کردن رمز") else tr("Show password", "نمایش رمز"),
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    viewModel.saveCredentials(emailInput, passwordInput) {
                                        emailInput = ""
                                        passwordInput = ""
                                        showPassword = false
                                    }
                                },
                                enabled = emailValid && passValid && !state.isVerifyingAccount,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    when {
                                        state.isVerifyingAccount -> tr("Verifying with TunnelBear...", "در حال بررسی اکانت با سرور...")
                                        state.hasSavedPassword -> tr("Verify & Save New Account", "بررسی و ذخیره اکانت جدید")
                                        else -> tr("Verify & Save Account", "بررسی و ذخیره اکانت")
                                    },
                                )
                            }
                            Text(
                                text = tr(
                                    "Saved only inside private app storage (0600). Never passed on command-line arguments.",
                                    "فقط داخل حافظه خصوصی برنامه (سطح دسترسی ۰۶۰۰) نگهداری می‌شود و هرگز در آرگومان‌ها یا لاگ چاپ نمی‌شود.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = tr(
                                    "Tip: If you couldn't register or sign in without a VPN, connect to a VPN first and then register your account.",
                                    "نکته: اگر بدون فیلترشکن موفق به ثبت یا ورود به اکانت نشدید، ابتدا با یک VPN متصل شوید و سپس اکانت را ثبت کنید.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // 6. Country / Server Picker + Transport Mode
            item {
                PnifoxCard {
                    Text(
                        text = tr("Step 3 • Country & Transport Mode", "مرحله ۳ • انتخاب کشور و حالت عبور"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        onClick = { if (state.servers.isNotEmpty()) showServerSheet = true },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (selectedServer != null) {
                                PnifoxCountryFlag(
                                    locationOrCode = selectedServer.countryCode.ifBlank { selectedServer.name },
                                    width = 26.dp,
                                    height = 18.dp,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(selectedServer.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        "${selectedServer.host}:${selectedServer.port} (${selectedServer.proto.uppercase()})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(tr("Change", "تغییر"), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                            } else {
                                Text(
                                    tr("Import configs in Step 1 to pick a country", "ابتدا در مرحله ۱ کانفیگ‌ها را دریافت یا ایمپورت کنید"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    PnifoxListDropdown(
                        label = tr("OpenVPN Transport Protocol", "پروتکل / ترنسپورت OpenVPN"),
                        selectedId = app.tunnelBearProtocolOverride,
                        options = listOf(
                            DropdownOption("auto", tr("Auto", "خودکار (Auto)"), tr("Automatically picks TCP or UDP", "انتخاب هوشمند TCP یا UDP")),
                            DropdownOption("tcp", "TCP 443", tr("Stable over OpenRung & strict firewalls", "پایدار روی OpenRung و شبکه‌های محدود")),
                            DropdownOption("udp", "UDP 443", tr("Fastest over WARP / Direct", "سریع‌ترین روی WARP و مستقیم")),
                        ),
                        onSelect = { viewModel.setProtocolOverride(it) },
                    )

                    Spacer(Modifier.height(8.dp))
                    PnifoxListDropdown(
                        label = tr("Chain / Upstream Bridge (Hop 1)", "چین / پل عبوری (لایه اول)"),
                        selectedId = app.tunnelBearTransportMode,
                        options = listOf(
                            DropdownOption("openrung", "OpenRung", tr("VLESS+REALITY / WSS bridge", "عبور از پل OpenRung")),
                            DropdownOption("warp", "WARP / MASQUE", tr("Cloudflare MASQUE H3/H2 bridge", "عبور از پل WARP / MASQUE")),
                            DropdownOption("direct", tr("Direct", "مستقیم"), tr("Connect directly without Hop 1", "اتصال مستقیم بدون لایه اول")),
                        ),
                        onSelect = { viewModel.setTransportMode(it) },
                    )
                    if (!app.tunnelBearTransportMode.equals("direct", ignoreCase = true)) {
                        Spacer(Modifier.height(10.dp))
                        val savedProfiles by viewModel.savedProfiles.collectAsStateWithLifecycle()
                        ChainBridgeSettingsCard(
                            bridgeType = app.tunnelBearTransportMode,
                            settings = app.chainBridgeSettings,
                            onUpdate = { block -> viewModel.updateChainBridgeSettings(block) },
                            savedProfiles = savedProfiles,
                        )
                    }
                }
            }

            // 7. Live Logs Panel
            item {
                LiveActivityLogPanel(
                    tunnelState = state.tunnelState,
                    section = ActiveSectionEngine.TUNNELBEAR,
                    logs = state.logs,
                    onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
                    onExpandAll = { showLogsSheet = true },
                    cardPadding = metrics.cardPadding,
                )
            }
        }
    }

    if (showServerSheet) {
        var query by remember { mutableStateOf("") }
        val filtered = remember(query, state.servers) {
            val q = query.trim()
            if (q.isEmpty()) state.servers
            else state.servers.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.countryCode.contains(q, ignoreCase = true) ||
                    it.host.contains(q, ignoreCase = true)
            }
        }
        ModalBottomSheet(onDismissRequest = { showServerSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = tr("Select TunnelBear Server", "انتخاب کشور و سرور تانل‌بیر"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                    )
                    IconButton(onClick = { showServerSheet = false }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close")
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    placeholder = { Text(tr("Search country (Germany, US...)", "جستجوی کشور...")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(10.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.id }) { srv ->
                        val isSel = srv.id == selectedServer?.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.selectServer(srv)
                                    showServerSheet = false
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PnifoxCountryFlag(
                                    locationOrCode = srv.countryCode.ifBlank { srv.name },
                                    width = 28.dp,
                                    height = 20.dp,
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isFa && srv.countryCode.isNotBlank()) "${srv.name} (${srv.countryCode})" else srv.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    )
                                    Text(
                                        text = "${srv.host}:${srv.port} • ${srv.proto.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (isSel) {
                                    Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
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
