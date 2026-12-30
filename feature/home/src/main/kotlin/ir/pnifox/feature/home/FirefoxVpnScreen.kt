package ir.pnifox.feature.home

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.layout.PaddingValues
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.NativeBinaryId
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.network.FirefoxAccountInfo
import ir.pnifox.core.network.FirefoxCoreSettings
import ir.pnifox.core.network.FirefoxLocationInfo
import ir.pnifox.core.network.FirefoxPanelClient
import ir.pnifox.core.network.FirefoxSignInState
import ir.pnifox.core.network.FirefoxStatusSnapshot
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.FoxEyePrivacyToggle
import ir.pnifox.core.ui.maskEmailForPrivacy
import ir.pnifox.core.ui.LiveActivityLogPanel
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.RulesetsBottomSheet
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.vpn.NativeBinaryRegistry
import ir.pnifox.core.vpn.NativeProcessManager
import ir.pnifox.core.vpn.VpnController
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class FirefoxTrafficTuple(
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
)

private data class FirefoxPanelRuntimeState(
    val daemonReady: Boolean = false,
    val isLoading: Boolean = false,
    val isPingingLocations: Boolean = false,
    val isSavingSettings: Boolean = false,
    val status: FirefoxStatusSnapshot = FirefoxStatusSnapshot(),
    val accounts: List<FirefoxAccountInfo> = emptyList(),
    val locations: List<FirefoxLocationInfo> = emptyList(),
    val coreSettings: FirefoxCoreSettings = FirefoxCoreSettings(),
    val signIn: FirefoxSignInState? = null,
    val isSubmittingSignIn: Boolean = false,
    val bannerMessage: String = "",
    val bannerIsError: Boolean = false,
)

data class FirefoxVpnUiState(
    val appSettings: AppSettings = AppSettings(),
    val tunnelState: TunnelState = TunnelState.Disconnected,
    val rxSpeedBps: Long = 0L,
    val txSpeedBps: Long = 0L,
    val sessionRxBytes: Long = 0L,
    val sessionTxBytes: Long = 0L,
    val logs: List<LogEntry> = emptyList(),
    val isTestingPing: Boolean = false,
    val isCoreAvailable: Boolean = true,
    val daemonReady: Boolean = false,
    val isLoadingPanel: Boolean = false,
    val isPingingLocations: Boolean = false,
    val isSavingSettings: Boolean = false,
    val status: FirefoxStatusSnapshot = FirefoxStatusSnapshot(),
    val accounts: List<FirefoxAccountInfo> = emptyList(),
    val locations: List<FirefoxLocationInfo> = emptyList(),
    val coreSettings: FirefoxCoreSettings = FirefoxCoreSettings(),
    val signIn: FirefoxSignInState? = null,
    val isSubmittingSignIn: Boolean = false,
    val bannerMessage: String = "",
    val bannerIsError: Boolean = false,
)

@HiltViewModel
class FirefoxVpnViewModel @Inject constructor(
    private val preferencesRepo: PreferencesRepository,
    private val dataRepo: ir.pnifox.core.database.PnifoxDataRepository,
    private val vpnController: VpnController,
    private val processManager: NativeProcessManager,
    private val binaryRegistry: NativeBinaryRegistry,
    private val logRingBuffer: LogRingBuffer,
) : ViewModel() {
    val savedProfiles: StateFlow<List<ir.pnifox.core.model.ProxyProfile>> = dataRepo.observeProfiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val panelClient = FirefoxPanelClient(
        dataDirProvider = { processManager.firefoxDataDir() },
    )

    private val isTestingPingFlow = MutableStateFlow(false)
    private val panelStateFlow = MutableStateFlow(FirefoxPanelRuntimeState())
    private var signInPollJob: Job? = null

    private val trafficFlow = combine(
        vpnController.rxSpeedBps,
        vpnController.txSpeedBps,
        vpnController.sessionRxBytes,
        vpnController.sessionTxBytes,
    ) { rx, tx, sRx, sTx ->
        FirefoxTrafficTuple(rx, tx, sRx, sTx)
    }

    private val coreOkCached: Boolean by lazy {
        binaryRegistry.inspectAll().firstOrNull { it.binary == NativeBinaryId.FIREFOX_VPN }?.isAvailable ?: false
    }

    val uiState: StateFlow<FirefoxVpnUiState> = combine(
        preferencesRepo.appSettingsFlow,
        vpnController.tunnelState,
        trafficFlow,
        logRingBuffer.logsFlow,
        combine(isTestingPingFlow, panelStateFlow) { p, ps -> p to ps },
    ) { app, tunnel, traffic, logs, extra ->
        val coreOk = coreOkCached
        val ps = extra.second
        FirefoxVpnUiState(
            appSettings = app,
            tunnelState = tunnel,
            rxSpeedBps = traffic.rxSpeedBps,
            txSpeedBps = traffic.txSpeedBps,
            sessionRxBytes = traffic.sessionRxBytes,
            sessionTxBytes = traffic.sessionTxBytes,
            logs = logs.takeLast(80),
            isTestingPing = extra.first,
            isCoreAvailable = coreOk,
            daemonReady = ps.daemonReady,
            isLoadingPanel = ps.isLoading,
            isPingingLocations = ps.isPingingLocations,
            isSavingSettings = ps.isSavingSettings,
            status = ps.status,
            accounts = ps.accounts,
            locations = ps.locations,
            coreSettings = ps.coreSettings,
            signIn = ps.signIn,
            isSubmittingSignIn = ps.isSubmittingSignIn,
            bannerMessage = ps.bannerMessage,
            bannerIsError = ps.bannerIsError,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FirefoxVpnUiState())

    fun initializeAndRefresh() {
        viewModelScope.launch {
            panelStateFlow.update { it.copy(isLoading = true) }
            val ok = processManager.ensureFirefoxPanelDaemon()
            if (!ok) {
                val otherConnected = vpnController.tunnelState.value is TunnelState.Connected ||
                    vpnController.tunnelState.value is TunnelState.Connecting
                val msg = if (otherConnected) {
                    "پورت 10820 در اختیار اتصال فعال دیگر است؛ برای مدیریت حساب فایرفاکس ابتدا اتصال فعلی را قطع کنید."
                } else {
                    "هسته فایرفاکس وی‌پی‌ان (libfirefoxvpn.so) در این بیلد پیدا نشد."
                }
                panelStateFlow.update {
                    it.copy(
                        daemonReady = false,
                        isLoading = false,
                        bannerMessage = msg,
                        bannerIsError = true,
                    )
                }
                return@launch
            }
            panelStateFlow.update { it.copy(daemonReady = true) }
            refreshAllInternal()
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            panelStateFlow.update { it.copy(isLoading = true) }
            processManager.ensureFirefoxPanelDaemon()
            refreshAllInternal()
        }
    }

    private suspend fun refreshAllInternal() {
        val st = panelClient.getStatus().getOrNull()
        val accs = panelClient.getAccounts().getOrNull()
        val locs = panelClient.getLocations().getOrNull()
        val cfg = panelClient.getSettings().getOrNull()
        panelStateFlow.update { cur ->
            cur.copy(
                daemonReady = st != null || accs != null || locs != null || cur.daemonReady,
                isLoading = false,
                status = st ?: cur.status,
                accounts = accs ?: cur.accounts,
                locations = locs ?: cur.locations,
                coreSettings = cfg ?: cur.coreSettings,
            )
        }
    }

    fun refreshStatusAndQuota() {
        viewModelScope.launch {
            val st = panelClient.getStatus().getOrNull()
            val accs = panelClient.getAccounts().getOrNull()
            if (st != null || accs != null) {
                panelStateFlow.update { cur ->
                    cur.copy(
                        status = st ?: cur.status,
                        accounts = accs ?: cur.accounts,
                    )
                }
            }
        }
    }

    fun startSignIn(email: String, password: String) {
        if (email.isBlank() || password.isBlank()) {
            panelStateFlow.update {
                it.copy(bannerMessage = "ایمیل و رمز عبور موزیلا را وارد کنید.", bannerIsError = true)
            }
            return
        }
        viewModelScope.launch {
            panelStateFlow.update { it.copy(isSubmittingSignIn = true, bannerMessage = "", bannerIsError = false) }
            val panelOk = processManager.ensureFirefoxPanelDaemon()
            if (!panelOk) {
                panelStateFlow.update {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = "پنل داخلی فایرفاکس آماده نیست (اگر به هسته دیگری وصل هستید ابتدا آن را قطع کنید).",
                        bannerIsError = true,
                    )
                }
                return@launch
            }
            val res = panelClient.startSignIn(email, password)
            res.onSuccess { session ->
                panelStateFlow.update { it.copy(isSubmittingSignIn = false, signIn = session) }
                pollSignInUntilPausedOrDone(session.id)
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = err.message ?: "خطا در شروع ورود به حساب موزیلا",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun startBrowserSignIn(email: String, sessionToken: String) {
        viewModelScope.launch {
            panelStateFlow.update {
                it.copy(
                    isSubmittingSignIn = true,
                    bannerMessage = "توکن ورود گوگل/موزیلا دریافت شد؛ در حال تکمیل ورود...",
                    bannerIsError = false,
                )
            }
            val panelOk = processManager.ensureFirefoxPanelDaemon()
            if (!panelOk) {
                panelStateFlow.update {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = "پنل داخلی فایرفاکس آماده نیست (اگر به هسته دیگری وصل هستید ابتدا آن را قطع کنید).",
                        bannerIsError = true,
                    )
                }
                return@launch
            }
            panelClient.startBrowserSignIn(email, sessionToken).onSuccess { session ->
                panelStateFlow.update { it.copy(isSubmittingSignIn = false, signIn = session) }
                pollSignInUntilPausedOrDone(session.id)
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = err.message ?: "خطا در تکمیل ورود مرورگر",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun submitSignInAnswer(value: String) {
        val currentId = panelStateFlow.value.signIn?.id.orEmpty()
        if (currentId.isBlank() || value.isBlank()) return
        viewModelScope.launch {
            panelStateFlow.update { it.copy(isSubmittingSignIn = true) }
            val res = panelClient.answerSignIn(currentId, value)
            res.onSuccess { session ->
                panelStateFlow.update { it.copy(isSubmittingSignIn = false, signIn = session) }
                pollSignInUntilPausedOrDone(session.id)
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(
                        isSubmittingSignIn = false,
                        bannerMessage = err.message ?: "خطا در ارسال کد تایید",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun cancelSignIn() {
        val currentId = panelStateFlow.value.signIn?.id.orEmpty()
        signInPollJob?.cancel()
        panelStateFlow.update { it.copy(signIn = null, isSubmittingSignIn = false) }
        if (currentId.isNotBlank()) {
            viewModelScope.launch { panelClient.cancelSignIn(currentId) }
        }
    }

    private fun pollSignInUntilPausedOrDone(id: String) {
        signInPollJob?.cancel()
        signInPollJob = viewModelScope.launch {
            var consecutiveErrors = 0
            repeat(180) {
                delay(900L)
                val next = panelClient.getSignIn(id).getOrNull()
                if (next == null) {
                    consecutiveErrors++
                    if (consecutiveErrors >= 3) {
                        panelStateFlow.update {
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
                panelStateFlow.update { it.copy(signIn = next) }
                when (next.step) {
                    "done" -> {
                        panelStateFlow.update {
                            it.copy(
                                signIn = null,
                                bannerMessage = "حساب موزیلا با موفقیت اضافه شد!",
                                bannerIsError = false,
                            )
                        }
                        refreshAllInternal()
                        return@launch
                    }
                    "failed" -> {
                        panelStateFlow.update {
                            it.copy(
                                bannerMessage = FirefoxPanelClient.translateSignInErrorFa(next),
                                bannerIsError = true,
                            )
                        }
                        return@launch
                    }
                    "cancelled" -> {
                        panelStateFlow.update { it.copy(signIn = null) }
                        return@launch
                    }
                    "need_email_code", "need_totp", "need_unblock_code", "need_captcha" -> {
                        // Pause polling until user submits answer
                        return@launch
                    }
                }
            }
        }
    }

    fun activateAccount(id: String) {
        viewModelScope.launch {
            panelClient.activateAccount(id).onSuccess {
                panelStateFlow.update { it.copy(bannerMessage = "حساب فعال تغییر کرد.", bannerIsError = false) }
                refreshAllInternal()
            }.onFailure { err ->
                panelStateFlow.update { it.copy(bannerMessage = err.message ?: "خطا در تغییر حساب", bannerIsError = true) }
            }
        }
    }

    fun refreshAccountQuota(id: String) {
        viewModelScope.launch {
            panelClient.refreshAccount(id).onSuccess {
                panelStateFlow.update { it.copy(bannerMessage = "حجم حساب بروزرسانی شد.", bannerIsError = false) }
                refreshAllInternal()
            }.onFailure { err ->
                panelStateFlow.update { it.copy(bannerMessage = err.message ?: "خطا در بروزرسانی حجم", bannerIsError = true) }
            }
        }
    }

    fun removeAccount(id: String) {
        viewModelScope.launch {
            panelClient.removeAccount(id).onSuccess {
                panelStateFlow.update { it.copy(bannerMessage = "حساب حذف شد.", bannerIsError = false) }
                refreshAllInternal()
            }.onFailure { err ->
                panelStateFlow.update { it.copy(bannerMessage = err.message ?: "خطا در حذف حساب", bannerIsError = true) }
            }
        }
    }

    fun selectLocation(countryCodeOrMode: String, displayLabel: String) {
        viewModelScope.launch {
            panelClient.setLocation(countryCodeOrMode).onSuccess {
                panelStateFlow.update {
                    it.copy(
                        bannerMessage = "کشور روی «$displayLabel» تنظیم شد.",
                        bannerIsError = false,
                    )
                }
                delay(400L)
                refreshAllInternal()
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(bannerMessage = err.message ?: "خطا در تغییر کشور", bannerIsError = true)
                }
            }
        }
    }

    fun pingAllLocations() {
        if (panelStateFlow.value.isPingingLocations) return
        if (panelStateFlow.value.accounts.isEmpty()) {
            panelStateFlow.update {
                it.copy(
                    bannerMessage = "برای تست پینگ سرورها ابتدا یک حساب موزیلا اضافه کنید.",
                    bannerIsError = true,
                )
            }
            return
        }
        viewModelScope.launch {
            panelStateFlow.update {
                it.copy(
                    isPingingLocations = true,
                    bannerMessage = "در حال تست پینگ واقعی همه کشورها...",
                    bannerIsError = false,
                )
            }
            panelClient.pingAllLocations(fresh = true).onSuccess { locs ->
                val sorted = locs.sortedWith(
                    compareBy<FirefoxLocationInfo>(
                        { if (it.pingMs > 0L && it.pingError.isBlank()) 0 else if (it.pingError.isBlank()) 1 else 2 },
                        { if (it.pingMs > 0L) it.pingMs else Long.MAX_VALUE },
                        { it.name },
                    ),
                )
                val working = sorted.filter { it.pingMs > 0L && it.pingError.isBlank() }
                val best = working.firstOrNull()
                if (best != null) {
                    panelClient.setLocation(best.code)
                }
                panelStateFlow.update {
                    it.copy(
                        isPingingLocations = false,
                        locations = if (sorted.isNotEmpty()) sorted else it.locations,
                        bannerMessage = if (best != null) {
                            "سالم‌ترین کشور برای نت شما خودکار انتخاب شد: ${best.flagEmoji} ${best.name} (${best.pingMs} ms) • ${working.size} کشور سالم پیدا شد."
                        } else {
                            "تست پینگ انجام شد اما کشوری مستقیم جواب نداد. کلید «حالت ایرانسل (پل خودکار Aether)» را روشن کنید."
                        },
                        bannerIsError = best == null,
                    )
                }
                if (best != null) {
                    delay(350L)
                    refreshAllInternal()
                }
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(
                        isPingingLocations = false,
                        bannerMessage = err.message ?: "برای تست پینگ، ابتدا یک بار اتصال را برقرار کنید یا حساب را چک کنید.",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun updateCoreSettings(transport: String, ipVersion: String, helloSplit: String) {
        viewModelScope.launch {
            panelStateFlow.update { it.copy(isSavingSettings = true) }
            panelClient.updateSettings(transport, ipVersion, helloSplit).onSuccess {
                panelStateFlow.update {
                    it.copy(
                        isSavingSettings = false,
                        coreSettings = it.coreSettings.copy(
                            transport = transport,
                            ipVersion = ipVersion,
                            helloSplit = helloSplit,
                        ),
                        bannerMessage = "تنظیمات اتصال فایرفاکس ذخیره و اعمال شد.",
                        bannerIsError = false,
                    )
                }
                delay(300L)
                refreshAllInternal()
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = err.message ?: "خطا در ذخیره تنظیمات",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun updateRelaySettings(
        apiRelay: String,
        apiRelayEnabled: Boolean,
        sharedRelayEnabled: Boolean,
        apiRelayEch: String = panelStateFlow.value.coreSettings.apiRelayEch,
        edge: String = panelStateFlow.value.coreSettings.edge,
    ) {
        val cur = panelStateFlow.value.coreSettings
        viewModelScope.launch {
            panelStateFlow.update { it.copy(isSavingSettings = true) }
            panelClient.updateSettings(
                transport = cur.transport,
                ipVersion = cur.ipVersion,
                helloSplit = cur.helloSplit,
                apiRelay = apiRelay,
                apiRelayEnabled = apiRelayEnabled,
                sharedRelayEnabled = sharedRelayEnabled,
                apiRelayEch = apiRelayEch,
                edge = edge,
            ).onSuccess {
                panelStateFlow.update {
                    it.copy(
                        isSavingSettings = false,
                        coreSettings = cur.copy(
                            apiRelay = apiRelay.trim(),
                            apiRelayEnabled = apiRelayEnabled,
                            sharedRelayEnabled = sharedRelayEnabled,
                            apiRelayEch = apiRelayEch.trim().ifBlank { "on" },
                            edge = edge.trim(),
                        ),
                        bannerMessage = "تنظیمات رله و آی‌پی تمیز ذخیره شد.",
                        bannerIsError = false,
                    )
                }
                delay(300L)
                refreshAllInternal()
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = err.message ?: "خطا در ذخیره رله شخصی",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun testPersonalRelay(url: String) {
        viewModelScope.launch {
            panelStateFlow.update { it.copy(isSavingSettings = true, bannerMessage = "در حال تست رله شخصی...", bannerIsError = false) }
            panelClient.testRelay(url.ifBlank { null }).onSuccess { msg ->
                panelStateFlow.update {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = msg,
                        bannerIsError = msg.contains("ناموفق"),
                    )
                }
            }.onFailure { err ->
                panelStateFlow.update {
                    it.copy(
                        isSavingSettings = false,
                        bannerMessage = err.message ?: "خطا در تست رله",
                        bannerIsError = true,
                    )
                }
            }
        }
    }

    fun openFallbackBrowserPanel(onOpenUrl: (String) -> Unit) {
        viewModelScope.launch {
            val ok = processManager.ensureFirefoxPanelDaemon()
            if (ok) {
                onOpenUrl("http://127.0.0.1:10820/app/")
            }
        }
    }

    fun prepareVpnIntent(): Intent? = vpnController.prepareVpnPermissionIntent()

    fun toggleConnect() {
        viewModelScope.launch {
            panelStateFlow.update { it.copy(bannerMessage = "", bannerIsError = false) }
            vpnController.connectOrToggle(ActiveSectionEngine.FIREFOX_VPN)
            delay(1600L)
            refreshAllInternal()
        }
    }

    fun startAfterPermission() {
        viewModelScope.launch {
            panelStateFlow.update { it.copy(bannerMessage = "", bannerIsError = false) }
            vpnController.startConnection(ActiveSectionEngine.FIREFOX_VPN)
            delay(1600L)
            refreshAllInternal()
        }
    }

    fun testActivePing() {
        if (isTestingPingFlow.value) return
        viewModelScope.launch {
            isTestingPingFlow.value = true
            vpnController.refreshActiveRealDelay()
            isTestingPingFlow.value = false
        }
    }

    fun updateApp(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { preferencesRepo.updateAppSettings(transform) }
    }

    fun reconnect() {
        viewModelScope.launch { vpnController.startConnection(ActiveSectionEngine.FIREFOX_VPN) }
    }

    fun clearLogs() = logRingBuffer.clear()
    fun exportLogs(): String = logRingBuffer.exportPlainText()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirefoxVpnRoute(
    viewModel: FirefoxVpnViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var showGuideDialog by remember { mutableStateOf(false) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showRulesetsSheet by remember { mutableStateOf(false) }

    var emailInput by remember { mutableStateOf("") }
    var revealAccountEmails by remember { mutableStateOf(false) }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var challengeInput by remember { mutableStateOf("") }
    var locationSearch by remember { mutableStateOf("") }
    var showAllLocations by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.initializeAndRefresh()
    }

    LaunchedEffect(state.signIn?.step) {
        challengeInput = ""
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startAfterPermission()
        }
    }

    val isConnected = state.tunnelState is TunnelState.Connected &&
        (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.FIREFOX_VPN
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.FIREFOX_VPN

    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(isConnected, lifecycleOwner) {
        if (!isConnected) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            while (true) {
                kotlinx.coroutines.delay(25_000L)
                viewModel.refreshStatusAndQuota()
            }
        }
    }

    val onConnect = {
        if (!isConnected && !isConnecting && state.appSettings.connectionMode == ConnectionMode.VPN) {
            val perm = viewModel.prepareVpnIntent()
            if (perm != null) {
                vpnPermissionLauncher.launch(perm)
            } else {
                viewModel.toggleConnect()
            }
        } else {
            viewModel.toggleConnect()
        }
    }

    val currentSelectionLabel = when {
        state.status.selection.equals("fastest", ignoreCase = true) -> tr("Auto (Fastest)", "خودکار (سریع‌ترین)")
        state.status.selection.isBlank() -> tr("Auto (Recommended)", "خودکار (پیشنهادی)")
        else -> {
            val flag = FirefoxPanelClient.countryFlagEmoji(state.status.selection)
            val name = state.status.selectionName.ifBlank { state.status.selection.uppercase() }
            "$flag $name"
        }
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            // 1. Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = tr("Firefox VPN (Mozilla)", "فایرفاکس VPN (موزیلا)"),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            PnifoxBadgePill(text = "50GB / Fastly")
                        }
                        Text(
                            text = tr("In-App Mozilla Login • Countries • HTTP/2 & HTTP/3", "ورود، انتخاب کشور و تنظیمات یکپارچه در pnifox"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.clickable { showGuideDialog = true },
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Info, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Guide", "توضیحات"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.clickable { showRulesetsSheet = true },
                    ) {
                        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Shield, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Rules", "قوانین"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            // Status / Error Banner
            if (state.bannerMessage.isNotBlank()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (state.bannerIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.bannerMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.bannerIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            // 2. Hero Connect Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    FoxConnectionMascot(
                        tunnelState = state.tunnelState,
                        section = ActiveSectionEngine.FIREFOX_VPN,
                        onSuggestionClick = { _ -> viewModel.refreshAll() },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = currentSelectionLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = when {
                                    isConnected -> tr(
                                        "Connected • ${state.coreSettings.transport.uppercase()} • ${state.accounts.size} account(s)",
                                        "متصل • ${state.coreSettings.transport.uppercase()} • ${state.accounts.size} حساب فعال",
                                    )
                                    state.accounts.isEmpty() -> tr(
                                        "Sign in with your Mozilla account below, then tap Connect",
                                        "ایمیل و رمز موزیلا را پایین وارد کنید، سپس دکمه اتصال را بزنید",
                                    )
                                    else -> tr(
                                        "Ready • ${state.accounts.size} account(s) • Tap Connect",
                                        "آماده اتصال • ${state.accounts.size} حساب ثبت‌شده",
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
                val connected = (state.tunnelState as? TunnelState.Connected)?.takeIf { it.section == ActiveSectionEngine.FIREFOX_VPN }
                TunnelTelemetryRow(
                    rxSpeedBps = state.rxSpeedBps,
                    txSpeedBps = state.txSpeedBps,
                    sessionRxBytes = state.sessionRxBytes,
                    sessionTxBytes = state.sessionTxBytes,
                    pingMs = connected?.pingMs,
                    modeLabel = "Fastly ${state.coreSettings.transport.uppercase()}",
                    isConnectedForSection = connected != null,
                    isTestingPing = state.isTestingPing,
                    onRetestPing = viewModel::testActivePing,
                    exitIp = connected?.exitIp.orEmpty().ifBlank { state.status.exitIpv4 },
                    exitLocation = connected?.exitLocation.orEmpty().ifBlank {
                        listOf(state.status.exitCountryCode, state.status.exitCity).filter { it.isNotBlank() }.joinToString(" • ")
                    },
                    networkChangeSummary = connected?.networkChangeSummary.orEmpty(),
                )
            }

            // 3B. Step-by-Step Firefox VPN Setup Guide
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Text(
                            text = tr("Step-by-Step Firefox VPN Guide", "راهنمای مرحله‌به‌مرحله اتصال به فایرفاکس VPN"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tr(
                                "1. Create or Sign In: Tap \"Create Account\" below if you don't have a Mozilla account (free at accounts.firefox.com), or enter your Mozilla email & password below and tap Sign In.",
                                "۱. ساخت یا ورود به حساب موزیلا: اگر حساب ندارید روی «ساخت حساب» بزنید (رایگان در accounts.firefox.com)، یا ایمیل و رمز موزیلا را پایین وارد کنید و دکمه ورود را بزنید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = tr(
                                "2. Verify Email Code (if asked): Enter the 6-digit code sent to your email if prompted. Each free account includes 50 GB/month and supports multi-account rotation.",
                                "۲. تأیید کد ایمیل (در صورت نیاز): اگر موزیلا کد ۶ رقمی به ایمیلتان فرستاد، همان را اینجا وارد کنید. هر حساب ۵۰ گیگ رایگان ماهانه دارد و چند حساب پشتیبانی می‌شود.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = tr(
                                "3. Pick Country & Connect: Choose Auto (Fastest) or any country below, then tap Connect at the top.",
                                "۳. انتخاب کشور و اتصال: از پایین کشور دلخواه یا خودکار (سریع‌ترین) را انتخاب کنید و سپس دکمه «اتصال» در بالای صفحه را بزنید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = tr(
                                "Sign-in & Chaining Tip: First test signup/login without any VPN to see if Mozilla opens directly on your network; if blocked, sign in using any working VPN (or another section in this app). If Direct connection fails after login, open 'Chain Mode (Upstream Bridge)' below and switch to 'Chain via WARP' or 'Chain via OpenRung'.",
                                "نکته ورود و زنجیر کردن (Chain): اول بدون فیلترشکن تست کنید ببینید ثبت‌نام و ورود موزیلا روی اینترنت شما باز می‌شود یا نه؛ اگر باز نشد با هر فیلترشکن دیگری (یا بخش‌های دیگر همین برنامه) لاگین شوید. بعد از ورود هم اگر اتصال مستقیم (Direct) روی اپراتور شما وصل نشد، از بخش «اتصال زنجیره‌ای (پل عبوری)» پایین گزینه «زنجیره با WARP» یا «زنجیره با OpenRung» را انتخاب کنید.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            // 4. Native In-App Mozilla Account & Login Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.AccountCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = tr("Mozilla Accounts", "حساب‌های فایرفاکس (موزیلا)"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (state.accounts.isNotEmpty()) {
                                FoxEyePrivacyToggle(
                                    revealed = revealAccountEmails,
                                    onToggle = { revealAccountEmails = !revealAccountEmails },
                                )
                            }
                            IconButton(onClick = { viewModel.refreshAll() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", modifier = Modifier.size(20.dp))
                            }
                        }
                    }

                    // Existing signed-in accounts
                    if (state.accounts.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.accounts.forEach { acc ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    border = BorderStroke(
                                        1.dp,
                                        if (acc.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = maskEmailForPrivacy(acc.email.ifBlank { acc.id }, revealed = revealAccountEmails),
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = FirefoxPanelClient.formatQuotaFa(acc),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            PnifoxBadgePill(
                                                text = when {
                                                    acc.active -> tr("Active", "فعال")
                                                    acc.status.equals("ready", true) -> tr("Ready", "آماده")
                                                    else -> acc.status.ifBlank { "OK" }
                                                },
                                            )
                                        }
                                        if (!acc.unlimited && acc.limitBytes > 0L) {
                                            val frac = (acc.usedPercent / 100.0).toFloat().coerceIn(0f, 1f)
                                            LinearProgressIndicator(
                                                progress = { frac },
                                                modifier = Modifier.fillMaxWidth(),
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (!acc.active) {
                                                TextButton(onClick = { viewModel.activateAccount(acc.id) }) {
                                                    Text(tr("Use Now", "انتخاب این حساب"))
                                                }
                                            }
                                            TextButton(onClick = { viewModel.refreshAccountQuota(acc.id) }) {
                                                Text(tr("Refresh Quota", "بروزرسانی حجم"))
                                            }
                                            Spacer(Modifier.weight(1f))
                                            IconButton(onClick = { viewModel.removeAccount(acc.id) }) {
                                                Icon(
                                                    Icons.Rounded.Delete,
                                                    contentDescription = "Remove",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        Spacer(Modifier.height(10.dp))
                    }

                    // Active Sign-In Verification Challenge OR Email/Password Form
                    val signIn = state.signIn
                    if (signIn != null && !signIn.isTerminal) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = when (signIn.step) {
                                    "need_email_code" -> tr("Enter Email Verification Code", "کد تایید ارسال‌شده به ایمیل را وارد کنید")
                                    "need_totp" -> tr("Enter Authenticator (TOTP) Code", "کد ۶ رقمی برنامه Authenticator را وارد کنید")
                                    "need_unblock_code" -> tr("Enter Mozilla Unblock Code", "کد Unblock ارسال‌شده به ایمیل را وارد کنید")
                                    "need_captcha" -> tr("Solve Security CAPTCHA", "کد تصویر امنیتی (کپچا) را وارد کنید")
                                    "need_email_link" -> tr("Open the confirmation link sent to your email...", "لینک تایید ارسال‌شده به ایمیلتان را باز کنید...")
                                    else -> tr("Signing in to Mozilla...", "در حال ارتباط با حساب موزیلا...")
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            if (signIn.error.isNotBlank()) {
                                Text(
                                    text = FirefoxPanelClient.translateSignInErrorFa(signIn),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            if (signIn.step == "need_captcha" && signIn.captchaDataUrl.isNotBlank()) {
                                val bmp = remember(signIn.captchaDataUrl) {
                                    runCatching {
                                        val b64 = signIn.captchaDataUrl.substringAfter("base64,", signIn.captchaDataUrl)
                                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                                    }.getOrNull()
                                }
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = "CAPTCHA",
                                        modifier = Modifier.fillMaxWidth().height(90.dp),
                                    )
                                }
                            }
                            if (signIn.isWaitingForInput) {
                                OutlinedTextField(
                                    value = challengeInput,
                                    onValueChange = { challengeInput = it },
                                    label = { Text(tr("Verification Code", "کد تایید")) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = !state.isSubmittingSignIn && challengeInput.isNotBlank(),
                                        onClick = { viewModel.submitSignInAnswer(challengeInput) },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(tr("Verify", "تایید کد"))
                                    }
                                    OutlinedButton(onClick = { viewModel.cancelSignIn() }) {
                                        Text(tr("Cancel", "انصراف"))
                                    }
                                }
                            } else {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text(
                                        text = signIn.message.ifBlank { tr("Waiting for Mozilla...", "منتظر پاسخ موزیلا...") },
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = { viewModel.cancelSignIn() }) {
                                        Text(tr("Cancel", "لغو"))
                                    }
                                }
                            }
                        }
                    } else {
                        Text(
                            text = if (state.accounts.isEmpty()) {
                                tr("Sign in with your free Mozilla / Firefox account (50 GB/mo free)", "با ایمیل و رمز حساب رایگان موزیلا (فایرفاکس) وارد شوید")
                            } else {
                                tr("Add another Mozilla account for automatic quota rotation", "افزودن حساب موزیلای دیگر (برای افزایش حجم)")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text(tr("Mozilla Email", "ایمیل حساب موزیلا")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text(tr("Password", "رمز عبور")) },
                            singleLine = true,
                            visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password",
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                enabled = !state.isSubmittingSignIn && emailInput.isNotBlank() && passwordInput.isNotBlank(),
                                onClick = { viewModel.startSignIn(emailInput, passwordInput) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                if (state.isSubmittingSignIn) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(tr("Sign In", "ورود به حساب"))
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://accounts.firefox.com/")))
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(tr("Create Account", "ساخت حساب"))
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(14.dp))
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://accounts.firefox.com/settings")))
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Signed up with Google? Set Password in Browser", "حساب گوگل دارید؟ تنظیم رمز عبور در مرورگر"), maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tr(
                                "Tip: If you couldn't register or sign in without a VPN, connect to a VPN first and then register your account.",
                                "نکته: اگر بدون فیلترشکن موفق به ثبت یا ورود به اکانت نشدید، ابتدا با یک VPN متصل شوید و سپس اکانت را ثبت کنید.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )

                        // Fallback browser login ONLY when Fastly bot check rejects direct login
                        if (signIn?.isBotBlocked == true) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = {
                                    viewModel.openFallbackBrowserPanel { url ->
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.Public, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Fallback: Sign In via Local Browser Panel", "ورود جایگزین از طریق پنل مرورگر"))
                            }
                        }
                    }
                }
            }

            // 5. Native In-App Countries & Server Selector Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Public, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = tr("Countries & Servers", "کشورها و سرورها"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            enabled = !state.isPingingLocations,
                            onClick = { viewModel.pingAllLocations() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            if (state.isPingingLocations) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text(tr("Testing...", "در حال تست..."), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                            } else {
                                Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("Test Ping", "تست پینگ"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = state.status.selection.isBlank(),
                            onClick = { viewModel.selectLocation("", "خودکار (پیشنهادی)") },
                            label = { Text(tr("Auto (Recommended)", "خودکار (پیشنهادی)")) },
                        )
                        FilterChip(
                            selected = state.status.selection.equals("fastest", ignoreCase = true),
                            onClick = { viewModel.selectLocation("fastest", "خودکار (سریع‌ترین)") },
                            label = { Text(tr("Auto (Fastest)", "خودکار (سریع‌ترین)")) },
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = locationSearch,
                        onValueChange = { locationSearch = it },
                        placeholder = { Text(tr("Search country...", "جستجوی کشور (مثلاً Germany یا DE)...")) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))

                    val filtered = remember(state.locations, locationSearch) {
                        val q = locationSearch.trim()
                        val list = if (q.isBlank()) {
                            state.locations
                        } else {
                            state.locations.filter {
                                it.name.contains(q, ignoreCase = true) ||
                                    it.code.contains(q, ignoreCase = true) ||
                                    it.city.contains(q, ignoreCase = true)
                            }
                        }
                        list.sortedWith(
                            compareBy<FirefoxLocationInfo>(
                                { if (it.pingMs > 0L) 0 else 1 },
                                { if (it.pingMs > 0L) it.pingMs else Long.MAX_VALUE },
                                { it.name },
                            ),
                        )
                    }

                    if (filtered.isEmpty()) {
                        Text(
                            text = if (state.isLoadingPanel) {
                                tr("Loading server list...", "در حال دریافت لیست کشورها...")
                            } else {
                                tr("No countries loaded yet. Tap Refresh above.", "لیست کشورها هنوز لود نشده؛ دکمه بروزرسانی بالا را بزنید.")
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        val visible = if (showAllLocations || locationSearch.isNotBlank()) filtered else filtered.take(10)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            visible.forEach { loc ->
                                val isSelected = state.status.selection.equals(loc.code, ignoreCase = true)
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { viewModel.selectLocation(loc.code, "${loc.flagEmoji} ${loc.name}") },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        ir.pnifox.core.ui.PnifoxCountryFlag(locationOrCode = loc.code, width = 28.dp, height = 20.dp)
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = loc.name.ifBlank { loc.code },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val sub = listOf(loc.city, loc.code).filter { it.isNotBlank() }.joinToString(" • ")
                                            if (sub.isNotBlank()) {
                                                Text(
                                                    text = sub,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        if (loc.pingMs > 0L) {
                                            PnifoxBadgePill(text = "${loc.pingMs} ms")
                                            Spacer(Modifier.width(6.dp))
                                        } else if (loc.pingError.isNotBlank()) {
                                            Text(
                                                text = "×",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                            Spacer(Modifier.width(6.dp))
                                        }
                                        if (isSelected) {
                                            Icon(
                                                Icons.Rounded.CheckCircle,
                                                contentDescription = "Selected",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (locationSearch.isBlank() && filtered.size > 10) {
                            Spacer(Modifier.height(6.dp))
                            TextButton(
                                onClick = { showAllLocations = !showAllLocations },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    if (showAllLocations) {
                                        tr("Show fewer countries", "نمایش کمتر")
                                    } else {
                                        tr("Show all ${filtered.size} countries", "نمایش همه ${filtered.size} کشور")
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 6. Native In-App Protocol & Anti-Censorship Settings Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = tr("Connection & Protocol Settings", "تنظیمات پروتکل و دور زدن فیلترینگ"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("Transport Protocol", "پروتکل اتصال"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("h3" to "HTTP/3 (QUIC)", "h2" to "HTTP/2 (TCP)", "h1" to "HTTP/1.1").forEach { (key, label) ->
                            FilterChip(
                                selected = state.coreSettings.transport.equals(key, ignoreCase = true),
                                enabled = !state.isSavingSettings,
                                onClick = {
                                    viewModel.updateCoreSettings(
                                        transport = key,
                                        ipVersion = state.coreSettings.ipVersion,
                                        helloSplit = state.coreSettings.helloSplit,
                                    )
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("TLS Fragmentation (Hello Split)", "تکه‌تکه‌سازی TLS (ضدفیلتر)"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("off" to tr("Off", "خاموش"), "sni" to "SNI", "record" to "Record", "first-byte" to "First-Byte").forEach { (key, label) ->
                            FilterChip(
                                selected = state.coreSettings.helloSplit.equals(key, ignoreCase = true),
                                enabled = !state.isSavingSettings,
                                onClick = {
                                    viewModel.updateCoreSettings(
                                        transport = state.coreSettings.transport,
                                        ipVersion = state.coreSettings.ipVersion,
                                        helloSplit = key,
                                    )
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr("IP Version", "نسخه IP"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto" to tr("Auto", "خودکار"), "ipv4" to "IPv4", "ipv6" to "IPv6", "dual" to "Dual").forEach { (key, label) ->
                            FilterChip(
                                selected = state.coreSettings.ipVersion.equals(key, ignoreCase = true),
                                enabled = !state.isSavingSettings,
                                onClick = {
                                    viewModel.updateCoreSettings(
                                        transport = state.coreSettings.transport,
                                        ipVersion = key,
                                        helloSplit = state.coreSettings.helloSplit,
                                    )
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Spacer(Modifier.height(10.dp))

                    // Chain Mode (Direct / WARP / OpenRung)
                    val ffBridgeMode = state.appSettings.effectiveFirefoxBridgeMode()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (ffBridgeMode != "direct") {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (ffBridgeMode != "direct") {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                            } else {
                                MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = tr("Chain Mode (Upstream Bridge)", "اتصال زنجیره‌ای (پل عبوری)"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr(
                                    "On restricted networks (like Irancell), chain Firefox VPN through built-in WARP or OpenRung while keeping Mozilla's clean IP.",
                                    "در شبکه‌های محدود (مثل ایرانسل) می‌توانید فایرفاکس VPN را از طریق WARP یا OpenRung زنجیره کنید و همچنان آی‌پی تمیز موزیلا بگیرید.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            PnifoxListDropdown(
                                label = tr("Upstream Bridge Mode", "حالت پل عبوری (لایه اول)"),
                                selectedId = ffBridgeMode,
                                options = listOf(
                                    DropdownOption("direct", tr("Direct", "مستقیم"), tr("Connect directly to Mozilla Fastly", "اتصال مستقیم بدون پل")),
                                    DropdownOption("warp", tr("Chain via WARP", "زنجیره با WARP"), tr("Tunnel through Cloudflare WARP MASQUE", "عبور از پل WARP / MASQUE")),
                                    DropdownOption("openrung", tr("Chain via OpenRung", "زنجیره با OpenRung"), tr("Tunnel through OpenRung relay", "عبور از پل OpenRung")),
                                ),
                                onSelect = { modeId ->
                                    viewModel.updateApp {
                                        it.copy(
                                            firefoxBridgeMode = modeId,
                                            firefoxIrancellBridgeEnabled = (modeId == "warp"),
                                        )
                                    }
                                    if (isConnected) viewModel.reconnect()
                                },
                            )
                            if (ffBridgeMode != "direct") {
                                val savedProfiles by viewModel.savedProfiles.collectAsStateWithLifecycle()
                                ChainBridgeSettingsCard(
                                    bridgeType = ffBridgeMode,
                                    settings = state.appSettings.chainBridgeSettings,
                                    onUpdate = { block ->
                                        viewModel.updateApp { it.copy(chainBridgeSettings = block(it.chainBridgeSettings)) }
                                    },
                                    savedProfiles = savedProfiles,
                                )
                                Text(
                                    text = if (ffBridgeMode == "openrung") {
                                        tr(
                                            "Active: Starts built-in OpenRung on 127.0.0.1:10815 first, then chains Firefox VPN through it.",
                                            "فعال: ابتدا رله داخلی OpenRung بالا می‌آید و فایرفاکس از طریق آن به موزیلا وصل می‌شود.",
                                        )
                                    } else {
                                        tr(
                                            "Active: Starts built-in WARP (Aether) on 127.0.0.1:10815 first, then chains Firefox VPN through it.",
                                            "فعال: ابتدا تونل داخلی WARP (Aether) بالا می‌آید و فایرفاکس از طریق آن به موزیلا وصل می‌شود.",
                                        )
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Spacer(Modifier.height(10.dp))

                    // Optional Clean Fastly Edge IP
                    var edgeIpInput by remember(state.coreSettings.edge) { mutableStateOf(state.coreSettings.edge) }
                    Text(
                        text = tr("Clean Fastly Edge IP (Optional)", "آی‌پی تمیز Fastly (اختیاری - Edge IP)"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr(
                            "Optional: Enter a clean Fastly IP or CIDR to override default server IPs. Leave empty for normal use.",
                            "اختیاری: اگر آی‌پی تمیز Fastly دارید اینجا وارد کنید تا جایگزین آی‌پی پیش‌فرض شود. در حالت عادی خالی بگذارید.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = edgeIpInput,
                        onValueChange = { edgeIpInput = it },
                        label = { Text(tr("e.g. 151.101.1.91 (leave blank for Auto)", "مثلاً 151.101.1.91 (برای خودکار خالی بگذارید)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )

                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Spacer(Modifier.height(10.dp))
                    var relayUrlInput by remember(state.coreSettings.apiRelay) { mutableStateOf(state.coreSettings.apiRelay) }
                    Text(
                        text = tr("Personal Relay (Optional • Advanced)", "رله شخصی موزیلا (اختیاری • پیشرفته)"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = tr(
                            "Routes only the small Mozilla login/token request through your Cloudflare Worker or PHP relay; actual VPN traffic still goes directly via Fastly.",
                            "فقط درخواست کوتاه تایید حساب به vpn.mozilla.org را از طریق Cloudflare Worker یا رله شخصی شما رد می‌کند؛ ترافیک اصلی مستقیم از Fastly می‌رود.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = relayUrlInput,
                        onValueChange = { relayUrlInput = it },
                        label = { Text(tr("Relay URL (https://.../?secret=...)", "آدرس رله شخصی (Cloudflare Worker / PHP)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = state.coreSettings.apiRelayEnabled,
                            enabled = !state.isSavingSettings,
                            onClick = {
                                viewModel.updateRelaySettings(
                                    apiRelay = relayUrlInput,
                                    apiRelayEnabled = !state.coreSettings.apiRelayEnabled,
                                    sharedRelayEnabled = state.coreSettings.sharedRelayEnabled,
                                    apiRelayEch = state.coreSettings.apiRelayEch,
                                    edge = edgeIpInput,
                                )
                            },
                            label = { Text(tr("Personal Relay: ${if (state.coreSettings.apiRelayEnabled) "ON" else "OFF"}", "رله شخصی: ${if (state.coreSettings.apiRelayEnabled) "روشن" else "خاموش"}")) },
                        )
                        FilterChip(
                            selected = state.coreSettings.sharedRelayEnabled,
                            enabled = !state.isSavingSettings,
                            onClick = {
                                viewModel.updateRelaySettings(
                                    apiRelay = relayUrlInput,
                                    apiRelayEnabled = state.coreSettings.apiRelayEnabled,
                                    sharedRelayEnabled = !state.coreSettings.sharedRelayEnabled,
                                    apiRelayEch = state.coreSettings.apiRelayEch,
                                    edge = edgeIpInput,
                                )
                            },
                            label = { Text(tr("Shared Relay: ${if (state.coreSettings.sharedRelayEnabled) "ON" else "OFF"}", "رله مشترک: ${if (state.coreSettings.sharedRelayEnabled) "روشن" else "خاموش"}")) },
                        )
                        val echIsOn = !state.coreSettings.apiRelayEch.equals("off", ignoreCase = true)
                        FilterChip(
                            selected = echIsOn,
                            enabled = !state.isSavingSettings,
                            onClick = {
                                viewModel.updateRelaySettings(
                                    apiRelay = relayUrlInput,
                                    apiRelayEnabled = state.coreSettings.apiRelayEnabled,
                                    sharedRelayEnabled = state.coreSettings.sharedRelayEnabled,
                                    apiRelayEch = if (echIsOn) "off" else "on",
                                    edge = edgeIpInput,
                                )
                            },
                            label = { Text(tr("Relay ECH: ${if (echIsOn) "ON" else "OFF"}", "رمزنگاری ECH رله: ${if (echIsOn) "روشن" else "خاموش"}")) },
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            enabled = !state.isSavingSettings,
                            onClick = {
                                viewModel.updateRelaySettings(
                                    apiRelay = relayUrlInput,
                                    apiRelayEnabled = relayUrlInput.isNotBlank(),
                                    sharedRelayEnabled = state.coreSettings.sharedRelayEnabled,
                                    apiRelayEch = state.coreSettings.apiRelayEch,
                                    edge = edgeIpInput,
                                )
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(tr("Save Advanced", "ذخیره رله و آی‌پی"))
                        }
                        OutlinedButton(
                            enabled = !state.isSavingSettings && relayUrlInput.isNotBlank(),
                            onClick = { viewModel.testPersonalRelay(relayUrlInput) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(tr("Test Relay", "تست رله"))
                        }
                    }
                }
            }

            // 6b. Step-by-Step Firefox VPN Guide Card
            item {
                var expandedGuide by remember { mutableStateOf(false) }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedGuide = !expandedGuide },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Firefox VPN Features & Step-by-Step Guide", "آموزش گام‌به‌گام و ویژگی‌های فایرفاکس VPN"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr("Clean Fastly IP for sensitive sites, 50 GB/mo free & port limits", "آی‌پی تمیز برای سایت‌های حساس، ۵۰ گیگ رایگان و محدودیت پورت‌ها"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { expandedGuide = !expandedGuide }) {
                            Text(if (expandedGuide) tr("Hide", "بستن") else tr("Guide", "مشاهده آموزش"))
                        }
                    }
                    if (expandedGuide) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tr(
                                "• Why Tier 1: Uses Mozilla's Fastly HTTP/2 & HTTP/3 servers with clean, low-CAPTCHA IPs — passes Gemini, ChatGPT, Claude, Spotify, Telegram & YouTube.\n" +
                                    "• Quota: Free 50 GB/month per Mozilla account (promo unlimited until Jan 31, 2027), with automatic multi-account rotation.\n" +
                                    "• How to Connect:\n" +
                                    "  1) Tap 'Create Account' if needed. If you sign in with Google (Gmail), open accounts.firefox.com/settings in your browser, log in with Google, create a password under Security -> Password, then return here.\n" +
                                    "  2) Enter your Mozilla email & password above (email code, TOTP, or CAPTCHA are handled right inside pnifox).\n" +
                                    "  3) Pick 'Auto (Recommended)', 'Auto (Fastest)', or any country (Test Ping works after signing in).\n" +
                                    "  4) Tap Connect!\n" +
                                    "• Port Limits: Supports web/app/voice ports (80/443/8080/8443); not for SSH/22 or custom-port games.",
                                "• چرا سطح ۱؟ از سرورهای Fastly موزیلا با آی‌پی بسیار تمیز و بدون کپچا استفاده می‌کند و همه تحریم‌ها و سایت‌های حساس (جمنای، ChatGPT، کلود، اسپاتیفای، تلگرام، یوتیوب) را رد می‌کند.\n" +
                                    "• حجم رایگان: هر حساب موزیلا ماهانه ۵۰ گیگ رایگان دارد (تا ۳۱ ژانویه ۲۰۲۷ موقتاً نامحدود است) و می‌توانید چند اکانت اضافه کنید.\n" +
                                    "• مراحل اتصال:\n" +
                                    "  ۱) اگر حساب ندارید روی «ساخت حساب» بزنید. اگر با جیمیل گوگل ثبت‌نام می‌کنید، در مرورگر وارد accounts.firefox.com/settings شوید، با گوگل لاگین کنید، در بخش Security -> Password یک رمز بسازید و بعد برگردید.\n" +
                                    "  ۲) ایمیل و رمز موزیلا را بالا وارد کنید (کد ایمیل، TOTP و کپچا همین‌جا داخل pnifox پرسیده می‌شود).\n" +
                                    "  ۳) کشور دلخواه یا «خودکار (سریع‌ترین)» را انتخاب کنید (تست پینگ بعد از اضافه کردن حساب فعال است).\n" +
                                    "  ۴) اگر روی ایرانسل یا نت محدود وصل نشد، از منوی «حالت پل ورودی (Upstream Bridge Mode)» گزینه «زنجیره با WARP» یا «زنجیره با OpenRung» را انتخاب کنید و دکمه اتصال را بزنید!\n" +
                                    "• محدودیت پورت: مخصوص وب، اپ‌ها و تماس صوتی (پورت‌های 80/443/8080/8443)؛ برای SSH/22 یا بازی‌های با پورت خاص نیست.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 7. Live Activity Log Panel
            item {
                LiveActivityLogPanel(
                    tunnelState = state.tunnelState,
                    section = ActiveSectionEngine.FIREFOX_VPN,
                    logs = state.logs,
                    onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
                    onExpandAll = { showLogsSheet = true },
                    cardPadding = metrics.cardPadding,
                )
            }
        }
    }

    if (showGuideDialog) {
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            title = { Text(tr("Firefox VPN Guide", "راهنمای فایرفاکس VPN (موزیلا)")) },
            text = {
                Text(
                    text = tr(
                        "• Uses Mozilla's built-in Firefox VPN (IP Protection) over Fastly HTTP/2 & HTTP/3 servers — no VPS needed.\n• Free 50 GB/month per Mozilla account (currently unlimited promo until Jan 31, 2027), with automatic multi-account rotation.\n• Sign in with your Mozilla email & password right here inside pnifox (or tap Create Account to make a free one), pick any country, test real ping, and tap Connect.\n• Supports web & app ports (TCP 80/443/8080/8443 and UDP 80/443/3478/8080/8443/49152-65534). Bypass Iran & Per-App Proxy apply automatically.",
                        "• از سرورهای Fastly سرویس رایگان فایرفاکس (موزیلا) با تونل رمزنگاری‌شده HTTP/2 و HTTP/3 استفاده می‌کند و نیازی به خرید سرور ندارد.\n• هر حساب رایگان موزیلا ماهانه ۵۰ گیگابایت حجم دارد (و تا ۳۱ ژانویه ۲۰۲۷ موقتاً نامحدود است) و می‌توانید چند اکانت اضافه کنید تا خودکار جابه‌جا شوند.\n• ایمیل و رمز موزیلا را همین‌جا داخل pnifox وارد کنید (اگر حساب ندارید روی «ساخت حساب» بزنید)، کشور دلخواه را انتخاب کنید و دکمه اتصال را بزنید.\n• مناسب وب‌گردی، تلگرام، یوتیوب و هوش مصنوعی (پورت‌های 80/443/8080/8443)؛ Bypass Iran و Per-App Proxy خودکار روی آن اعمال می‌شود.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(onClick = { showGuideDialog = false }) {
                    Text(tr("Got it", "متوجه شدم"))
                }
            },
        )
    }

    if (showLogsSheet) {
        CoreLogsModalSheet(
            logs = state.logs,
            onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
            onClear = viewModel::clearLogs,
            onDismiss = { showLogsSheet = false },
        )
    }

    if (showRulesetsSheet) {
        RulesetsBottomSheet(
            appSettings = state.appSettings,
            onUpdateApp = viewModel::updateApp,
            isTunnelConnected = isConnected || isConnecting,
            onApplyAndReconnect = { showRulesetsSheet = false; viewModel.reconnect() },
            onDismiss = { showRulesetsSheet = false },
        )
    }

}
