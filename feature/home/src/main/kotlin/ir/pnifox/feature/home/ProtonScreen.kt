package ir.pnifox.feature.home

import android.app.Activity
import android.content.Intent
import android.net.Uri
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import ir.pnifox.core.model.ProtonAccountStatus
import ir.pnifox.core.model.ProtonServerInfo
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.FoxEyePrivacyToggle
import ir.pnifox.core.ui.maskEmailForPrivacy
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

data class ProtonUiState(
    val appSettings: AppSettings = AppSettings(),
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val coresReady: Boolean = false,
    val accountStatus: ProtonAccountStatus = ProtonAccountStatus(),
    val servers: List<ProtonServerInfo> = emptyList(),
    val isLoggingIn: Boolean = false,
    val loginError: String = "",
    val isTestingPing: Boolean = false,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val logs: List<LogEntry> = emptyList(),
)

private data class ProtonAuxState(
    val accountStatus: ProtonAccountStatus = ProtonAccountStatus(),
    val servers: List<ProtonServerInfo> = emptyList(),
    val isLoggingIn: Boolean = false,
    val loginError: String = "",
    val isTestingPing: Boolean = false,
)

@HiltViewModel
class ProtonViewModel @Inject constructor(
    private val prefs: PreferencesRepository,
    private val dataRepo: ir.pnifox.core.database.PnifoxDataRepository,
    private val vpnController: VpnController,
    private val processManager: NativeProcessManager,
    private val binaryRegistry: NativeBinaryRegistry,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {
    val savedProfiles: StateFlow<List<ir.pnifox.core.model.ProxyProfile>> = dataRepo.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    private val auxFlow = MutableStateFlow(ProtonAuxState())

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx -> longArrayOf(rx, tx, sRx, sTx) }

    private val cachedBins by lazy { binaryRegistry.inspectAll() }

    val uiState: StateFlow<ProtonUiState> = combine(
        prefs.appSettingsFlow,
        vpnController.tunnelState,
        trafficFlow,
        auxFlow,
        logRingBuffer.logsFlow,
    ) { app, tunnel, traffic, aux, logList ->
        val bins = cachedBins
        val hasProton = bins.any { it.binary == NativeBinaryId.PROTON && it.isAvailable }
        val hasSingBox = bins.any { it.binary == NativeBinaryId.SING_BOX && it.isAvailable }
        val ok = when (app.effectiveProtonChain()) {
            "warp" -> hasProton && hasSingBox && bins.any { it.binary == NativeBinaryId.PNIFOX_CORE && it.isAvailable }
            "direct" -> hasProton && hasSingBox
            else -> hasProton && hasSingBox &&
                bins.any { it.binary == NativeBinaryId.OPENRUNG && it.isAvailable } &&
                bins.any { it.binary == NativeBinaryId.XRAY && it.isAvailable }
        }
        ProtonUiState(
            appSettings = app,
            tunnelState = tunnel,
            coresReady = ok,
            accountStatus = aux.accountStatus,
            servers = aux.servers,
            isLoggingIn = aux.isLoggingIn,
            loginError = aux.loginError,
            isTestingPing = aux.isTestingPing,
            rxSpeedBps = traffic[0],
            txSpeedBps = traffic[1],
            sessionRxBytes = traffic[2],
            sessionTxBytes = traffic[3],
            logs = logList,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), ProtonUiState())

    fun prepareVpnIntent() = vpnController.prepareVpnPermissionIntent()

    fun toggleConnect() {
        viewModelScope.launch { vpnController.connectOrToggle(ActiveSectionEngine.PROTON) }
    }

    fun startAfterPermission() {
        viewModelScope.launch { vpnController.startConnection(ActiveSectionEngine.PROTON) }
    }

    fun testActivePing() {
        if (auxFlow.value.isTestingPing) return
        viewModelScope.launch {
            auxFlow.update { it.copy(isTestingPing = true) }
            runCatching { vpnController.refreshActiveRealDelay() }
            auxFlow.update { it.copy(isTestingPing = false) }
        }
    }

    fun refreshStatus() {
        viewModelScope.launch {
            val st = processManager.getProtonAccountStatus()
            auxFlow.update { it.copy(accountStatus = st) }
            if (st.loggedIn) {
                val c = uiState.value.appSettings.protonCountry
                val srvs = processManager.fetchProtonServers(c).getOrDefault(emptyList())
                auxFlow.update { it.copy(servers = srvs) }
            } else {
                auxFlow.update { it.copy(servers = emptyList()) }
            }
        }
    }

    fun login(username: String, password: String, totp: String) {
        if (auxFlow.value.isLoggingIn) return
        viewModelScope.launch {
            auxFlow.update { it.copy(isLoggingIn = true, loginError = "") }
            val conn = uiState.value.tunnelState as? TunnelState.Connected
            val activePort = conn?.localSocksPort ?: 0
            val res = processManager.loginProtonAccount(username, password, totp, activePort, conn?.section)
            res.fold(
                onSuccess = { st ->
                    val c = uiState.value.appSettings.protonCountry
                    val srvs = processManager.fetchProtonServers(c).getOrDefault(emptyList())
                    auxFlow.update { it.copy(isLoggingIn = false, accountStatus = st, servers = srvs, loginError = "") }
                },
                onFailure = { err ->
                    auxFlow.update { it.copy(isLoggingIn = false, loginError = err.message ?: "Login failed") }
                },
            )
        }
    }

    fun logout() {
        viewModelScope.launch {
            processManager.logoutProtonAccount()
            auxFlow.update { it.copy(accountStatus = ProtonAccountStatus(), servers = emptyList(), loginError = "") }
        }
    }

    fun setCountry(code: String) {
        val cc = code.trim().uppercase().ifBlank { "NL" }
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(protonCountry = cc, protonServerName = "") }
            if (auxFlow.value.accountStatus.loggedIn) {
                val srvs = processManager.fetchProtonServers(cc).getOrDefault(emptyList())
                auxFlow.update { it.copy(servers = srvs) }
            }
        }
    }

    fun setServerName(name: String) {
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(protonServerName = name.trim()) }
        }
    }

    fun setTransportMode(mode: String) {
        val clean = AppSettings.normalizeProtonTransportMode(mode)
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(protonTransportMode = clean) }
        }
    }

    fun setProtonProtocol(protocol: String) {
        viewModelScope.launch {
            prefs.updateAppSettings {
                it.copy(protonTransportMode = AppSettings.combineProtonTransportMode(protocol, it.effectiveProtonChain()))
            }
        }
    }

    fun setProtonChain(chain: String) {
        viewModelScope.launch {
            prefs.updateAppSettings {
                it.copy(protonTransportMode = AppSettings.combineProtonTransportMode(it.effectiveProtonProtocol(), chain))
            }
        }
    }

    fun updateChainBridgeSettings(block: (ir.pnifox.core.model.ChainBridgeSettings) -> ir.pnifox.core.model.ChainBridgeSettings) {
        viewModelScope.launch {
            prefs.updateAppSettings { it.copy(chainBridgeSettings = block(it.chainBridgeSettings)) }
        }
    }

    fun exportLogs(): String = logRingBuffer.exportPlainText()
    fun clearLogs() = logRingBuffer.clear()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProtonRoute(
    viewModel: ProtonViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val app = state.appSettings
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var showLogsSheet by remember { mutableStateOf(false) }
    var showGuide by remember { mutableStateOf(true) }
    var username by remember { mutableStateOf("") }
    var revealAccountEmail by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var totp by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.refreshStatus()
    }

    val vpnPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) viewModel.startAfterPermission()
    }

    val isConnected = state.tunnelState is TunnelState.Connected &&
        (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.PROTON
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.PROTON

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
                            section = ActiveSectionEngine.PROTON,
                            onSuggestionClick = { viewModel.toggleConnect() },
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
                            val pProtoLabel = if (app.effectiveProtonProtocol() == "wg") "WireGuard" else "Stealth"
                            val pHeroBadge = when (app.effectiveProtonChain()) {
                                "warp" -> tr("WARP → Proton $pProtoLabel", "WARP ← Proton $pProtoLabel")
                                "direct" -> tr("Direct Proton $pProtoLabel", "Proton $pProtoLabel مستقیم")
                                else -> tr("OpenRung → Proton $pProtoLabel", "OpenRung ← Proton $pProtoLabel")
                            }
                            PnifoxBadgePill(pHeroBadge)
                            PnifoxBadgePill(
                                text = if (state.coresReady) tr("Cores Ready", "هسته‌ها آماده") else tr("Core Missing", "هسته ناقص"),
                            )
                        }
                    }
                }
            }

            // 2. Live Telemetry
            if (isConnected || isConnecting) {
                item {
                    val connected = (state.tunnelState as? TunnelState.Connected)
                        ?.takeIf { it.section == ActiveSectionEngine.PROTON }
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

            // 3. Step-by-Step Setup Guide Card (FA + EN)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = tr("Step-by-Step Setup Guide", "راهنمای مرحله‌به‌مرحله راه‌اندازی"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            OutlinedButton(onClick = { showGuide = !showGuide }) {
                                Text(if (showGuide) tr("Hide", "بستن") else tr("Show", "نمایش"))
                            }
                        }
                        if (showGuide) {
                            Text(
                                text = tr(
                                    "1. Create a free Proton account at account.proton.me/signup?plan=free. First try without any VPN to see if signup/login works directly on your network; if blocked, use any working VPN (or another section in PNI Fox) to register and sign in.",
                                    "۱. یک اکانت رایگان پروتون در سایت account.proton.me/signup?plan=free بسازید. اول بدون فیلترشکن تست کنید ببینید ثبت‌نام و ورود مستقیم روی اینترنت شما باز می‌شود یا نه؛ اگر فیلتر بود با هر فیلترشکن دیگری (یا بخش‌های دیگر همین برنامه) وصل شوید و ثبت‌نام/ورود را انجام دهید.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = tr(
                                    "2. Enter your Proton username & password below (plus 6-digit 2FA code if enabled) and tap Sign In. Your WireGuard key is generated and stored locally on your device only.",
                                    "۲. نام کاربری و رمز اکانت پروتون (و در صورت فعال بودن، کد ۶ رقمی 2FA) را پایین وارد کنید و دکمه ورود را بزنید. کلید WireGuard فقط روی دستگاه خودتان ساخته و ذخیره می‌شود.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Text(
                                text = tr(
                                    "3. Pick any free country (NL, US, JP, SG, RO, NO, PL, CH, CA, MX) and tap Connect. Chaining Guide: If Direct mode fails or times out on your ISP, open 'Chain / Upstream Bridge (Hop 1)' below and switch to 'Chain via WARP' or 'Chain via OpenRung' so traffic bypasses filtering first and exits with Proton's clean IP.",
                                    "۳. کشور دلخواه را از سرورهای رایگان انتخاب کنید و دکمه اتصال را بزنید. راهنمای زنجیر کردن (Chain): اگر حالت مستقیم (Direct) روی اینترنت شما وصل نشد یا تایم‌اوت خورد، از بخش «چین / پل عبوری (لایه اول)» پایین، حالت را روی «زنجیره با WARP» یا «زنجیره با OpenRung» بگذارید تا اول از فیلترینگ رد شود و بعد آی‌پی تمیز پروتون بگیرید.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://account.proton.me/signup?plan=free")),
                                        )
                                    }
                                },
                            ) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Open Free Proton Signup", "باز کردن صفحه ثبت‌نام رایگان پروتون"))
                            }
                        }
                    }
                }
            }

            // 4. Account Login / Status Card
            item {
                PnifoxCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = tr("Proton Free Account", "اکانت رایگان Proton"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (state.accountStatus.loggedIn) {
                                FoxEyePrivacyToggle(
                                    revealed = revealAccountEmail,
                                    onToggle = { revealAccountEmail = !revealAccountEmail },
                                )
                            }
                        }
                        if (state.accountStatus.loggedIn) {
                            val shownAccount = maskEmailForPrivacy(state.accountStatus.username, revealed = revealAccountEmail)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = tr(
                                        "Signed in as $shownAccount (${state.accountStatus.serverCount} free servers)",
                                        "واردشده با اکانت $shownAccount (${state.accountStatus.serverCount} سرور رایگان)",
                                    ),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (state.accountStatus.certExpiresAt.isNotBlank()) {
                                Text(
                                    text = tr("WireGuard cert valid until: ${state.accountStatus.certExpiresAt}", "اعتبار گواهی WireGuard تا: ${state.accountStatus.certExpiresAt}"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { viewModel.refreshStatus() }) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("Refresh", "به‌روزرسانی"))
                                }
                                OutlinedButton(onClick = { viewModel.logout() }) {
                                    Text(tr("Sign Out", "خروج از اکانت"))
                                }
                            }
                        } else {
                                OutlinedTextField(
                                    value = username,
                                    onValueChange = { username = it },
                                    label = { Text(tr("Proton Username or Email", "نام کاربری یا ایمیل پروتون"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    placeholder = { Text("username@proton.me") },
                                    leadingIcon = { Icon(Icons.Rounded.Person, null, modifier = Modifier.size(18.dp)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = { Text(tr("Password", "رمز عبور"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp)) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                    trailingIcon = {
                                        IconButton(onClick = { showPassword = !showPassword }) {
                                            Icon(
                                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = if (showPassword) tr("Hide password", "مخفی کردن رمز") else tr("Show password", "نمایش رمز"),
                                            )
                                        }
                                    },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = totp,
                                    onValueChange = { totp = it.filter { ch -> ch.isDigit() }.take(6) },
                                    label = { Text(tr("2FA Code (optional)", "کد تایید ۲ مرحله‌ای (اختیاری)"), maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            if (state.loginError.isNotBlank()) {
                                Text(
                                    text = state.loginError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Button(
                                onClick = { viewModel.login(username, password, totp) },
                                enabled = !state.isLoggingIn && username.isNotBlank() && password.isNotBlank(),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (state.isLoggingIn) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Text(tr("Signing in via WARP...", "در حال ورود از طریق WARP..."))
                                } else {
                                    Text(tr("Sign In & Fetch Free Servers", "ورود و دریافت سرورهای رایگان"))
                                }
                            }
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

            // 5. Country & Server Picker
            if (state.accountStatus.loggedIn) {
                item {
                    PnifoxCard {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text(
                                    text = tr("Transport Mode, Country & Server", "روش اتصال، کشور و سرور"),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            val pProto = app.effectiveProtonProtocol()
                            val pChain = app.effectiveProtonChain()
                            PnifoxListDropdown(
                                label = tr("Transport Protocol", "پروتکل / ترنسپورت پروتون"),
                                selectedId = pProto,
                                options = listOf(
                                    DropdownOption("stealth", "Stealth (TLS 443)", tr("Best anti-censorship over TCP 443", "مقاوم‌ترین در برابر فیلترینگ")),
                                    DropdownOption("wg", "WireGuard (UDP)", tr("High-speed UDP tunnel", "پرسرعت‌ترین روی UDP")),
                                ),
                                onSelect = { viewModel.setProtonProtocol(it) },
                            )
                            PnifoxListDropdown(
                                label = tr("Chain / Upstream Bridge (Hop 1)", "چین / پل عبوری (لایه اول)"),
                                selectedId = pChain,
                                options = listOf(
                                    DropdownOption("openrung", "OpenRung", tr("VLESS+REALITY / WSS bridge", "عبور از پل OpenRung")),
                                    DropdownOption("warp", "WARP / MASQUE", tr("Cloudflare MASQUE H3/H2 bridge", "عبور از پل WARP / MASQUE")),
                                    DropdownOption("direct", tr("Direct", "مستقیم"), tr("Connect directly without Hop 1", "اتصال مستقیم بدون لایه اول")),
                                ),
                                onSelect = { viewModel.setProtonChain(it) },
                            )
                            if (pChain != "direct") {
                                val savedProfiles by viewModel.savedProfiles.collectAsStateWithLifecycle()
                                ChainBridgeSettingsCard(
                                    bridgeType = pChain,
                                    settings = app.chainBridgeSettings,
                                    onUpdate = { block -> viewModel.updateChainBridgeSettings(block) },
                                    savedProfiles = savedProfiles,
                                )
                            }
                            HorizontalDivider()
                            val countries = remember(state.accountStatus.countries) {
                                listOf("AUTO") + state.accountStatus.countries.ifEmpty { listOf("NL", "US", "JP", "SG", "RO", "NO", "PL", "CH", "CA", "MX") }
                            }
                            val isFaLang = app.language == ir.pnifox.core.model.AppLanguage.PERSIAN
                            PnifoxListDropdown(
                                label = tr("Country / Exit Location", "کشور خروجی پروتون"),
                                selectedId = app.protonCountry,
                                options = countries.map { cc ->
                                    DropdownOption(
                                        id = cc,
                                        label = ir.pnifox.core.model.PnifoxRegionsCatalog.displayLabel(cc, isFaLang),
                                    )
                                },
                                onSelect = { viewModel.setCountry(it) },
                            )
                            if (state.servers.isNotEmpty()) {
                                HorizontalDivider()
                                state.servers.take(12).forEach { srv ->
                                    val selected = app.protonServerName.equals(srv.name, ignoreCase = true)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ir.pnifox.core.ui.PnifoxCountryFlag(locationOrCode = srv.country, width = 22.dp, height = 15.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${srv.name}${if (srv.city.isNotBlank()) " • ${srv.city}" else ""}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = "Load: ${srv.load}% • ${srv.entryIp}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        FilterChip(
                                            selected = selected,
                                            onClick = { viewModel.setServerName(if (selected) "" else srv.name) },
                                            label = { Text(if (selected) tr("Pinned", "انتخاب‌شده") else tr("Select", "انتخاب")) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6. Live Logs Panel
            item {
                LiveActivityLogPanel(
                    tunnelState = state.tunnelState,
                    section = ActiveSectionEngine.PROTON,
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
            onClear = { viewModel.clearLogs() },
            onDismiss = { showLogsSheet = false },
        )
    }
}