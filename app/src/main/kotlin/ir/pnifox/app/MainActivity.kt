package ir.pnifox.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.service.quicksettings.TileService
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import ir.pnifox.core.database.PnifoxDataRepository
import ir.pnifox.core.database.PreferencesRepository
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.AppSettings
import ir.pnifox.core.model.AppUpdateInfo
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.vpn.LogRingBuffer
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.model.UpdateCheckState
import ir.pnifox.core.model.UpdateDownloadState
import ir.pnifox.core.network.AppUpdateChecker
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.network.ShareLinkParser
import ir.pnifox.core.ui.FullScreenLogsScreen
import ir.pnifox.core.ui.LocalPnifoxDarkMode
import ir.pnifox.core.ui.LocalTouchExplorationEnabled
import ir.pnifox.core.ui.PnifoxRadius
import ir.pnifox.core.ui.LocalPnifoxPalette
import ir.pnifox.core.ui.PnifoxTheme
import ir.pnifox.core.ui.PnifoxThemedBackground
import ir.pnifox.core.ui.R as UiR
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.AndroidInAppUpdater
import ir.pnifox.core.vpn.PniVpnService
import ir.pnifox.core.vpn.VpnController
import ir.pnifox.feature.dns.DnsRoute
import ir.pnifox.feature.home.FirefoxVpnRoute
import ir.pnifox.feature.home.PnifoxCoreRoute
import ir.pnifox.feature.home.OpenRungRoute
import ir.pnifox.feature.home.ProtonRoute
import ir.pnifox.feature.home.TunnelBearRoute
import ir.pnifox.feature.home.GamingRoute
import ir.pnifox.feature.home.HomeRoute
import ir.pnifox.feature.mhr.MhrRoute
import ir.pnifox.feature.scanner.ScannerRoute
import ir.pnifox.feature.servers.ServersRoute
import ir.pnifox.feature.settings.SettingsRoute
import ir.pnifox.feature.stats.StatsRoute
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

private enum class BottomTab(
    val route: String,
    val labelEn: String,
    val labelFa: String,
    val icon: ImageVector,
) {
    HUB("hub", "Connect", "اتصال", Icons.Rounded.Bolt),
    SERVERS("servers", "Servers", "سرورها", Icons.Rounded.Storage),
    DNS("dns", "DNS", "DNS", Icons.Rounded.Dns),
    STATS("stats", "Stats", "آمار", Icons.Rounded.BarChart),
    LOGS("logs", "Logs", "لاگ‌ها", Icons.Rounded.Terminal),
    SETTINGS("settings", "Settings", "تنظیمات", Icons.Rounded.Settings),
}

private enum class HubSubSection(
    val labelEn: String,
    val labelFa: String,
    val icon: ImageVector,
) {
    UNBLOCK("Unblock", "رفع فیلتر", Icons.Rounded.Bolt),
    PNIFOX_CORE("PNIFOX", "هسته PNIFOX", Icons.Rounded.AutoAwesome),
    OPENRUNG("OpenRung", "OpenRung", Icons.Rounded.Public),
    FIREFOX_VPN("Firefox", "فایرفاکس", Icons.Rounded.Public),
    PROTON("Proton", "پروتون VPN", Icons.Rounded.Shield),
    TUNNELBEAR("TunnelBear", "تانل‌بیر", Icons.Rounded.Lock),
    GAMING("Gaming", "گیمینگ", Icons.Rounded.SportsEsports),
    MHR("MHR", "MHR", Icons.Rounded.Shield),
}

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var preferencesRepo: PreferencesRepository
    @Inject lateinit var dataRepo: PnifoxDataRepository
    @Inject lateinit var vpnController: VpnController
    @Inject lateinit var logRingBuffer: LogRingBuffer

    private var updateDownloadJob: Job? = null
    private var qsTileJumpNonce by mutableIntStateOf(0)
    private var notifTargetSection by mutableStateOf<ActiveSectionEngine?>(null)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* handled gracefully; PniVpnService posts speed updates when granted */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            handleIncomingShareIntent(intent)
            handleQsTilePreferencesIntent(intent)
            handleNotificationTargetIntent(intent)
        }
        requestNotificationPermissionIfNeeded()

        val navPrefs = rememberNavPrefs()
        val savedInitialTab = rememberSavedBottomTab(navPrefs)
        val savedInitialHub = rememberSavedHubSubSection(navPrefs)

        setContent {
            val loadedSettings by preferencesRepo.appSettingsFlow.collectAsStateWithLifecycle(initialValue = null)
            val appSettings = loadedSettings ?: AppSettings()
            val showLanguageDialog = loadedSettings?.hasSelectedLanguage == false
            val showTelegramJoinDialog = loadedSettings != null &&
                loadedSettings?.hasSelectedLanguage == true &&
                loadedSettings?.hasPromptedTelegramJoin == false
            var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
            var dlState by remember { mutableStateOf<UpdateDownloadState>(UpdateDownloadState.Idle) }
            var showChangelogDialog by remember { mutableStateOf(false) }

            val installedVersion = remember {
                runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: BuildConfig.VERSION_NAME }
                    .getOrDefault(BuildConfig.VERSION_NAME)
            }

            val updateChecker = remember { AppUpdateChecker() }
            LaunchedEffect(loadedSettings?.autoCheckUpdates) {
                if (loadedSettings?.autoCheckUpdates == true) {
                    val activeSocksPort = (vpnController.tunnelState.value as? TunnelState.Connected)
                        ?.localSocksPort
                        ?.takeIf { it > 0 }
                    val state = updateChecker.checkLatestRelease(
                        currentVersionName = installedVersion,
                        supportedAbis = Build.SUPPORTED_ABIS.toList(),
                        socksPort = activeSocksPort,
                    )
                    if (state is UpdateCheckState.UpdateAvailable &&
                        state.info.latestTag != loadedSettings?.lastDismissedUpdateTag
                    ) {
                        availableUpdate = state.info
                    }
                }
            }

            val startInAppUpdate: (AppUpdateInfo) -> Unit = { upd ->
                val opened = AndroidInAppUpdater.openUpdateInBrowser(this@MainActivity, upd)
                dlState = if (opened) {
                    UpdateDownloadState.Idle
                } else {
                    UpdateDownloadState.Error("No browser found to open update link")
                }
            }

            PnifoxTheme(
                language = appSettings.language,
                themeMode = appSettings.themeMode,
                accentColor = appSettings.accentColor,
                themePalette = appSettings.themePalette,
            ) {
                val view = LocalView.current
                val touchExploration = LocalTouchExplorationEnabled.current
                val currentTunnelState by vpnController.tunnelState.collectAsStateWithLifecycle()
                val allLogs by logRingBuffer.logsFlow.collectAsStateWithLifecycle()
                val isFaLang = appSettings.language == AppLanguage.PERSIAN
                val announceKey = when (val st = currentTunnelState) {
                    TunnelState.Disconnected -> "disconnected"
                    is TunnelState.Connecting -> "connecting_${st.section.name}"
                    is TunnelState.Connected -> "connected_${st.section.name}"
                    is TunnelState.Error -> "error_${st.section.name}_${st.error::class.simpleName}"
                }
                val lastAnnounceKey = remember { mutableStateOf<String?>(null) }
                LaunchedEffect(announceKey, touchExploration, isFaLang) {
                    val prev = lastAnnounceKey.value
                    lastAnnounceKey.value = announceKey
                    if (!touchExploration || prev == null || prev == announceKey) return@LaunchedEffect
                    val msg = when (val st = currentTunnelState) {
                        TunnelState.Disconnected -> if (isFaLang) "اتصال قطع شد" else "Disconnected"
                        is TunnelState.Connecting -> if (isFaLang) {
                            "در حال اتصال به ${st.section.titleFa}"
                        } else {
                            "Connecting to ${st.section.titleEn}"
                        }
                        is TunnelState.Connected -> if (isFaLang) {
                            "متصل شد به ${st.section.titleFa}"
                        } else {
                            "Connected to ${st.section.titleEn}"
                        }
                        is TunnelState.Error -> if (isFaLang) {
                            "خطای اتصال: ${st.error.titleFa}"
                        } else {
                            "Connection error: ${st.error.titleEn}"
                        }
                    }
                    @Suppress("DEPRECATION")
                    view.announceForAccessibility(msg)
                }
                val qsTileTargetSection: ActiveSectionEngine? = loadedSettings?.let { settings ->
                    when (val st = currentTunnelState) {
                        is TunnelState.Connected -> st.section
                        is TunnelState.Connecting -> st.section
                        is TunnelState.Error -> st.section
                        TunnelState.Disconnected -> settings.activeSection
                    }
                }
                PnifoxRootScreen(
                    language = appSettings.language,
                    initialTab = savedInitialTab,
                    initialHubSection = savedInitialHub,
                    onPersistNavigation = { tab, hub ->
                        navPrefs.edit()
                            .putString("last_bottom_tab", tab.name)
                            .putString("last_hub_sub", hub.name)
                            .apply()
                    },
                    qsTileJumpNonce = qsTileJumpNonce,
                    qsTileTargetSection = qsTileTargetSection,
                    notifTargetSection = notifTargetSection,
                    onNotifTargetConsumed = { notifTargetSection = null },
                    availableUpdate = availableUpdate,
                    dlState = dlState,
                    allLogs = allLogs,
                    tunnelState = currentTunnelState,
                    onExportLogs = { logRingBuffer.exportPlainText() },
                    onClearLogs = { logRingBuffer.clear() },
                    onOpenTelegram = { openTelegramAndMarkJoined(appSettings.telegramUrl) },
                    onStartOrInstallUpdate = { upd -> startInAppUpdate(upd) },
                    onOpenUpdateDetails = { showChangelogDialog = true },
                    onCancelOrDismissUpdate = {
                        val tag = availableUpdate?.latestTag
                        availableUpdate = null
                        dlState = UpdateDownloadState.Idle
                        if (!tag.isNullOrBlank()) {
                            lifecycleScope.launch {
                                preferencesRepo.updateAppSettings { it.copy(lastDismissedUpdateTag = tag) }
                            }
                        }
                    },
                )

                if (showLanguageDialog) {
                    FirstLaunchLanguageDialog(
                        onPickLanguage = { lang ->
                            lifecycleScope.launch {
                                preferencesRepo.updateAppSettings {
                                    it.copy(language = lang, hasSelectedLanguage = true)
                                }
                            }
                        },
                    )
                } else if (showTelegramJoinDialog) {
                    FirstLaunchTelegramDialog(
                        channelUrl = appSettings.telegramUrl,
                        onOpenAndComplete = { openTelegramAndMarkJoined(appSettings.telegramUrl) },
                        onDismissOnly = { markTelegramPromptSeen() },
                    )
                }

                if (showChangelogDialog && availableUpdate != null) {
                    val upd = availableUpdate!!
                    AlertDialog(
                        onDismissRequest = { showChangelogDialog = false },
                        title = {
                            Text(
                                text = tr("Update Available (${upd.latestTag})", "نسخه جدید (${upd.latestTag})"),
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        text = {
                            Column(
                                modifier = Modifier
                                    .heightIn(max = 320.dp)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = tr(
                                        "Current: $installedVersion -> New: ${upd.versionName}",
                                        "نسخه فعلی: $installedVersion • نسخه جدید: ${upd.versionName}",
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (upd.changelog.isNotBlank()) {
                                    Text(text = upd.changelog.take(2500), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        },
                        confirmButton = {
                            Button(onClick = { showChangelogDialog = false; startInAppUpdate(upd) }) {
                                Text(tr("Download in Browser", "دانلود در مرورگر"))
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showChangelogDialog = false }) {
                                Text(tr("Close", "بستن"))
                            }
                        },
                    )
                }
            }
        }
    }

    private fun rememberNavPrefs() = getSharedPreferences("pnifox_nav_prefs", MODE_PRIVATE)

    private fun rememberSavedBottomTab(prefs: android.content.SharedPreferences): BottomTab {
        val raw = prefs.getString("last_bottom_tab", null) ?: return BottomTab.HUB
        return BottomTab.entries.firstOrNull { it.name == raw } ?: BottomTab.HUB
    }

    private fun rememberSavedHubSubSection(prefs: android.content.SharedPreferences): HubSubSection {
        val raw = prefs.getString("last_hub_sub", null) ?: return HubSubSection.UNBLOCK
        return HubSubSection.entries.firstOrNull { it.name == raw } ?: HubSubSection.UNBLOCK
    }

    private fun markTelegramPromptSeen() {
        lifecycleScope.launch {
            preferencesRepo.updateAppSettings { it.copy(hasPromptedTelegramJoin = true) }
        }
    }

    private fun openTelegramAndMarkJoined(channelUrl: String) {
        markTelegramPromptSeen()
        val tgHandle = channelUrl.substringAfterLast('/').trim().removePrefix("@").ifBlank { "otaqe_pni" }
        val tgIntent = Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=$tgHandle"))
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(channelUrl.ifBlank { "https://t.me/otaqe_pni" }))
        runCatching { startActivity(tgIntent) }
            .onFailure { runCatching { startActivity(webIntent) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingShareIntent(intent)
        handleQsTilePreferencesIntent(intent)
        handleNotificationTargetIntent(intent)
    }

    private fun handleQsTilePreferencesIntent(intent: Intent?) {
        if (intent?.action == TileService.ACTION_QS_TILE_PREFERENCES) {
            qsTileJumpNonce += 1
        }
    }

    private fun handleNotificationTargetIntent(intent: Intent?) {
        val raw = intent?.getStringExtra(PniVpnService.EXTRA_TARGET_SECTION) ?: return
        val sec = runCatching { ActiveSectionEngine.valueOf(raw) }.getOrNull() ?: return
        notifTargetSection = sec
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                runCatching { notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    private fun handleIncomingShareIntent(intent: Intent?) {
        val rawUri = intent?.dataString ?: return
        if (rawUri.startsWith("pnifox://backup/", ignoreCase = true)) {
            ConfigBackupCodec.parseBackup(rawUri).onSuccess { bundle ->
                lifecycleScope.launch {
                    if (bundle.profiles.isNotEmpty()) dataRepo.saveProfiles(bundle.profiles)
                    bundle.subscriptions.forEach { dataRepo.saveSubscription(it) }
                    preferencesRepo.updateAppSettings { cur ->
                        cur.copy(activeProfileId = cur.activeProfileId ?: bundle.profiles.firstOrNull()?.id)
                    }
                    Toast.makeText(
                        this@MainActivity,
                        "پشتیبان وارد شد (${bundle.profiles.size} سرور، ${bundle.subscriptions.size} اشتراک)",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }.onFailure { err ->
                Toast.makeText(
                    this@MainActivity,
                    "خطا در وارد کردن پشتیبان: ${err.message ?: "فرمت نامعتبر"}",
                    Toast.LENGTH_LONG,
                ).show()
            }
            return
        }
        if (rawUri.startsWith("sub://http://", ignoreCase = true) || rawUri.startsWith("sub://https://", ignoreCase = true)) {
            val subUrl = rawUri.substringAfter("sub://").substringBefore("#").trim()
            val subName = rawUri.substringAfter("#", "").trim().ifBlank { "Imported Subscription" }
            lifecycleScope.launch {
                dataRepo.saveSubscription(
                    ir.pnifox.core.model.SubscriptionGroup(
                        id = java.util.UUID.randomUUID().toString(),
                        name = subName,
                        url = subUrl,
                    ),
                )
                Toast.makeText(
                    this@MainActivity,
                    "اشتراک اضافه شد: $subName (از تب سرورها به‌روزرسانی کنید)",
                    Toast.LENGTH_SHORT,
                ).show()
            }
            return
        }
        val profiles = ShareLinkParser.parseBatch(rawUri)
        if (profiles.isEmpty()) {
            Toast.makeText(
                this@MainActivity,
                "لینک ورودی قابل شناسایی نبود",
                Toast.LENGTH_SHORT,
            ).show()
            return
        }
        lifecycleScope.launch {
            dataRepo.saveProfiles(profiles)
            Toast.makeText(
                this@MainActivity,
                "${profiles.size} سرور با موفقیت وارد شد",
                Toast.LENGTH_SHORT,
            ).show()
        }
    }
}

@Composable
private fun PnifoxRootScreen(
    language: AppLanguage,
    initialTab: BottomTab,
    initialHubSection: HubSubSection,
    onPersistNavigation: (BottomTab, HubSubSection) -> Unit,
    qsTileJumpNonce: Int,
    qsTileTargetSection: ActiveSectionEngine?,
    notifTargetSection: ActiveSectionEngine?,
    onNotifTargetConsumed: () -> Unit,
    availableUpdate: AppUpdateInfo?,
    dlState: UpdateDownloadState,
    allLogs: List<LogEntry>,
    tunnelState: TunnelState,
    onExportLogs: () -> String,
    onClearLogs: () -> Unit,
    onOpenTelegram: () -> Unit,
    onStartOrInstallUpdate: (AppUpdateInfo) -> Unit,
    onOpenUpdateDetails: () -> Unit,
    onCancelOrDismissUpdate: () -> Unit,
) {
    val tabs = BottomTab.entries
    val pagerState = rememberPagerState(initialPage = initialTab.ordinal, pageCount = { tabs.size })
    val uiScope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var activeHubSection by rememberSaveable { mutableStateOf(initialHubSection) }
    var showScanner by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(pagerState.currentPage, activeHubSection) {
        val curTab = tabs.getOrElse(pagerState.currentPage) { BottomTab.HUB }
        onPersistNavigation(curTab, activeHubSection)
    }

    BackHandler(enabled = showScanner || drawerState.isOpen) {
        if (drawerState.isOpen) {
            uiScope.launch { drawerState.close() }
        } else {
            showScanner = false
        }
    }

    val navigateToTab: (BottomTab) -> Unit = { tab ->
        showScanner = false
        uiScope.launch {
            if (drawerState.isOpen) drawerState.close()
            pagerState.animateScrollToPage(
                page = tab.ordinal,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing),
            )
        }
    }

    val navigateBySection: (ActiveSectionEngine) -> Unit = { sec ->
        when (sec) {
            ActiveSectionEngine.AETHER -> {
                activeHubSection = HubSubSection.UNBLOCK
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.GAMING -> {
                activeHubSection = HubSubSection.GAMING
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.MHR -> {
                activeHubSection = HubSubSection.MHR
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.FIREFOX_VPN -> {
                activeHubSection = HubSubSection.FIREFOX_VPN
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.PROTON -> {
                activeHubSection = HubSubSection.PROTON
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.TUNNELBEAR -> {
                activeHubSection = HubSubSection.TUNNELBEAR
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.OPENRUNG -> {
                activeHubSection = HubSubSection.OPENRUNG
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.PNIFOX_CORE -> {
                activeHubSection = HubSubSection.PNIFOX_CORE
                navigateToTab(BottomTab.HUB)
            }
            ActiveSectionEngine.SERVER -> navigateToTab(BottomTab.SERVERS)
            ActiveSectionEngine.DNS -> navigateToTab(BottomTab.DNS)
        }
    }

    var lastHandledQsNonce by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(qsTileJumpNonce, qsTileTargetSection) {
        if (qsTileJumpNonce > lastHandledQsNonce && qsTileTargetSection != null) {
            lastHandledQsNonce = qsTileJumpNonce
            navigateBySection(qsTileTargetSection)
        }
    }
    LaunchedEffect(notifTargetSection) {
        val target = notifTargetSection
        if (target != null) {
            navigateBySection(target)
            onNotifTargetConsumed()
        }
    }

    val hasBottomUpdate = availableUpdate != null || dlState !is UpdateDownloadState.Idle

    val activePalette = LocalPnifoxPalette.current
    val drawerItemColors = androidx.compose.material3.NavigationDrawerItemDefaults.colors(
        selectedContainerColor = activePalette.primary.copy(alpha = 0.18f),
        selectedIconColor = activePalette.primary,
        selectedTextColor = activePalette.primary,
        unselectedIconColor = activePalette.iconTint,
        unselectedTextColor = activePalette.textPrimary,
    )
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                modifier = Modifier.width(290.dp),
                drawerContainerColor = activePalette.drawerBg,
                drawerContentColor = activePalette.textPrimary,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "PNIFOX",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                    Text(
                        text = tr("Quick Engine & Tool Menu", "دسترسی سریع به موتورها و ابزارها"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp),
                    )
                    Spacer(Modifier.height(6.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(6.dp))
                    HubSubSection.entries.forEach { sub ->
                        val isSel = tabs.getOrNull(pagerState.currentPage) == BottomTab.HUB && activeHubSection == sub && !showScanner
                        NavigationDrawerItem(
                            colors = drawerItemColors,
                            icon = { Icon(sub.icon, null, modifier = Modifier.size(20.dp)) },
                            label = { Text(if (language == AppLanguage.PERSIAN) sub.labelFa else sub.labelEn) },
                            selected = isSel,
                            onClick = {
                                activeHubSection = sub
                                navigateToTab(BottomTab.HUB)
                            },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    NavigationDrawerItem(
                            colors = drawerItemColors,
                        icon = { Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(20.dp)) },
                        label = { Text(tr("IP Scanner", "اسکنر آی‌پی کلودفلر")) },
                        selected = showScanner,
                        onClick = {
                            uiScope.launch { drawerState.close() }
                            showScanner = true
                        },
                    )
                    NavigationDrawerItem(
                            colors = drawerItemColors,
                        icon = { Icon(Icons.Rounded.Storage, null, modifier = Modifier.size(20.dp)) },
                        label = { Text(tr("Servers", "سرورها")) },
                        selected = !showScanner && tabs.getOrNull(pagerState.currentPage) == BottomTab.SERVERS,
                        onClick = { navigateToTab(BottomTab.SERVERS) },
                    )
                    NavigationDrawerItem(
                            colors = drawerItemColors,
                        icon = { Icon(Icons.Rounded.Dns, null, modifier = Modifier.size(20.dp)) },
                        label = { Text(tr("DNS Tunnel", "تونل DNS")) },
                        selected = !showScanner && tabs.getOrNull(pagerState.currentPage) == BottomTab.DNS,
                        onClick = { navigateToTab(BottomTab.DNS) },
                    )
                    NavigationDrawerItem(
                            colors = drawerItemColors,
                        icon = { Icon(Icons.Rounded.BarChart, null, modifier = Modifier.size(20.dp)) },
                        label = { Text(tr("Stats & Speed Test", "آمار و تست سرعت")) },
                        selected = !showScanner && tabs.getOrNull(pagerState.currentPage) == BottomTab.STATS,
                        onClick = { navigateToTab(BottomTab.STATS) },
                    )
                    NavigationDrawerItem(
                            colors = drawerItemColors,
                        icon = { Icon(Icons.Rounded.Terminal, null, modifier = Modifier.size(20.dp)) },
                        label = { Text(tr("Connection Logs", "لاگ‌های اتصال")) },
                        selected = !showScanner && tabs.getOrNull(pagerState.currentPage) == BottomTab.LOGS,
                        onClick = { navigateToTab(BottomTab.LOGS) },
                    )
                    NavigationDrawerItem(
                            colors = drawerItemColors,
                        icon = { Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(20.dp)) },
                        label = { Text(tr("Settings", "تنظیمات")) },
                        selected = !showScanner && tabs.getOrNull(pagerState.currentPage) == BottomTab.SETTINGS,
                        onClick = { navigateToTab(BottomTab.SETTINGS) },
                    )
                    HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                    NavigationDrawerItem(
                            colors = drawerItemColors,
                        icon = { Icon(Icons.Rounded.Info, null, modifier = Modifier.size(20.dp)) },
                        label = { Text(tr("Telegram Channel", "کانال تلگرام @otaqe_pni")) },
                        selected = false,
                        onClick = {
                            uiScope.launch { drawerState.close() }
                            onOpenTelegram()
                        },
                    )
                }
            }
        },
    ) {
    PnifoxThemedBackground(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!showScanner) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TelegramGlassBottomBar(
                            tabs = tabs,
                            pagerState = pagerState,
                            language = language,
                            onSelectTab = navigateToTab,
                        )
                        AnimatedVisibility(
                            visible = hasBottomUpdate,
                            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(220)),
                            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(180)),
                        ) {
                            TelegramCompactUpdateDock(
                                info = availableUpdate,
                                dlState = dlState,
                                onPrimaryClick = { availableUpdate?.let(onStartOrInstallUpdate) },
                                onInfoClick = onOpenUpdateDetails,
                                onCancelOrDismiss = onCancelOrDismissUpdate,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) { pageIndex ->
                when (tabs[pageIndex]) {
                    BottomTab.HUB -> Column(modifier = Modifier.fillMaxSize()) {
                        // Telegram-style frosted capsule Hub section switcher
                        val isDark = LocalPnifoxDarkMode.current
                        Surface(
                            color = if (isDark) Color(0xCC161F2C) else MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, if (isDark) Color.White.copy(alpha = 0.12f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            shape = RoundedCornerShape(PnifoxRadius.pill),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 5.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(
                                    onClick = { uiScope.launch { drawerState.open() } },
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.Menu,
                                        contentDescription = tr("Menu", "منو"),
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                val hubTouchExploration = LocalTouchExplorationEnabled.current
                                HubSubSection.entries.forEach { sub ->
                                    val isSelected = activeHubSection == sub
                                    val lbl = if (language == AppLanguage.PERSIAN) sub.labelFa else sub.labelEn
                                    val scaleState = animateFloatAsState(
                                        targetValue = if (isSelected && !hubTouchExploration) 1.03f else 1f,
                                        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMedium),
                                        label = "hub_chip_scale",
                                    )
                                    Surface(
                                        onClick = { activeHubSection = sub },
                                        shape = RoundedCornerShape(PnifoxRadius.pill),
                                        color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else Color.Transparent,
                                        border = if (isSelected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null,
                                        modifier = Modifier
                                            .heightIn(min = 34.dp)
                                            .graphicsLayer {
                                                val s = scaleState.value
                                                scaleX = s
                                                scaleY = s
                                            }
                                            .semantics {
                                                role = Role.Tab
                                                selected = isSelected
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        ) {
                                            Icon(
                                                sub.icon,
                                                null,
                                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Text(
                                                lbl,
                                                maxLines = 1,
                                                softWrap = false,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        AnimatedContent(
                            targetState = activeHubSection,
                            transitionSpec = {
                                val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { w -> dir * (w / 3) } +
                                    fadeIn(tween(200))) togetherWith
                                    (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { w -> -dir * (w / 3) } +
                                        fadeOut(tween(150)))
                            },
                            label = "hub_subsection_slide",
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                        ) { targetSub ->
                            when (targetSub) {
                                HubSubSection.UNBLOCK -> HomeRoute(
                                    onNavigateServers = { navigateToTab(BottomTab.SERVERS) },
                                    onNavigateScanner = { showScanner = true },
                                    onNavigateDns = { navigateToTab(BottomTab.DNS) },
                                    onNavigateSettings = { navigateToTab(BottomTab.SETTINGS) },
                                    onNavigateStats = { navigateToTab(BottomTab.STATS) },
                                    onNavigateSection = navigateBySection,
                                    onOpenTelegram = onOpenTelegram,
                                )
                                HubSubSection.GAMING -> GamingRoute(
                                    onNavigateSection = navigateBySection,
                                    onNavigateServers = { navigateToTab(BottomTab.SERVERS) },
                                    onNavigateSettings = { navigateToTab(BottomTab.SETTINGS) },
                                    onOpenTelegram = onOpenTelegram,
                                )
                                HubSubSection.MHR -> MhrRoute()
                                HubSubSection.FIREFOX_VPN -> FirefoxVpnRoute()
                                HubSubSection.PNIFOX_CORE -> PnifoxCoreRoute()
                                HubSubSection.OPENRUNG -> OpenRungRoute()
                                HubSubSection.PROTON -> ProtonRoute()
                                HubSubSection.TUNNELBEAR -> TunnelBearRoute()
                            }
                        }
                    }
                    BottomTab.SERVERS -> ServersRoute(
                        onNavigateScanner = { showScanner = true },
                        onNavigateDns = { navigateToTab(BottomTab.DNS) },
                    )
                    BottomTab.DNS -> DnsRoute(onNavigateScanner = { showScanner = true })
                    BottomTab.STATS -> StatsRoute()
                    BottomTab.LOGS -> {
                        val logsClipboard = LocalClipboardManager.current
                        FullScreenLogsScreen(
                            logs = allLogs,
                            tunnelState = tunnelState,
                            onCopy = { logsClipboard.setText(AnnotatedString(onExportLogs())) },
                            onClear = onClearLogs,
                        )
                    }
                    BottomTab.SETTINGS -> SettingsRoute(onBack = { navigateToTab(BottomTab.HUB) })
                }
            }
        }

        // Smooth slide-in IP Scanner overlay (contextual tool reachable from any IP field or Drawer)
        AnimatedVisibility(
            visible = showScanner,
            enter = slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(200)),
            exit = slideOutHorizontally(tween(230, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(160)),
        ) {
            Surface(
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = tr("Cloudflare IP Scanner", "اسکنر آی‌پی کلودفلر"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        IconButton(onClick = { showScanner = false }) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Close", "بستن"))
                        }
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        ScannerRoute()
                    }
                }
            }
        }

        // Seasonal Shab-e Yalda snowfall overlay (active only Dec 20 18:00 - Dec 22 23:59 Tehran time)
        ir.pnifox.core.ui.YaldaSnowfallOverlay()
    }
    }
}

@Composable
private fun TelegramGlassBottomBar(
    tabs: List<BottomTab>,
    pagerState: PagerState,
    language: AppLanguage,
    onSelectTab: (BottomTab) -> Unit,
) {
    val isDark = LocalPnifoxDarkMode.current
    val glassBg = if (isDark) Color(0xEB131B27) else Color(0xF2FFFFFF)
    val glassBorder = if (isDark) Color.White.copy(alpha = 0.14f) else Color(0xFFCBD5E1)
    val primary = MaterialTheme.colorScheme.primary
    val accentBlue = Color(0xFF38BDF8)

    Surface(
        shape = RoundedCornerShape(32.dp),
        color = glassBg,
        border = BorderStroke(1.dp, glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .height(66.dp)
            .shadow(
                elevation = 16.dp,
                shape = RoundedCornerShape(32.dp),
                ambientColor = Color.Black.copy(alpha = 0.45f),
                spotColor = primary.copy(alpha = 0.25f),
            ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
        ) {
            val slotWidth = maxWidth / tabs.size.toFloat()
            val continuousPage = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, (tabs.size - 1).toFloat())

            // Smooth gliding translucent capsule behind the active tab
            Box(
                modifier = Modifier
                    .offset { IntOffset((slotWidth.toPx() * continuousPage).roundToInt(), 0) }
                    .width(slotWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(28.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = if (isDark) {
                                listOf(primary.copy(alpha = 0.28f), accentBlue.copy(alpha = 0.14f))
                            } else {
                                listOf(primary.copy(alpha = 0.18f), accentBlue.copy(alpha = 0.10f))
                            },
                        ),
                    ),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                val navTouchExploration = LocalTouchExplorationEnabled.current
                tabs.forEachIndexed { idx, tab ->
                    val selected = pagerState.currentPage == idx
                    val label = if (language == AppLanguage.PERSIAN) tab.labelFa else tab.labelEn
                    val iconScaleState = animateFloatAsState(
                        targetValue = if (selected && !navTouchExploration) 1.12f else 1.0f,
                        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow),
                        label = "tab_icon_scale_$idx",
                    )
                    val contentColor = when {
                        selected && isDark -> accentBlue
                        selected -> primary
                        isDark -> Color(0xFFB8C4D4)
                        else -> Color(0xFF475569)
                    }
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(28.dp))
                            .clickable(
                                role = Role.Tab,
                                onClickLabel = label,
                                onClick = { onSelectTab(tab) },
                            )
                            .clearAndSetSemantics {
                                contentDescription = label
                                role = Role.Tab
                                this.selected = selected
                                onClick(label = label) {
                                    onSelectTab(tab)
                                    true
                                }
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(21.dp).graphicsLayer {
                                val s = iconScaleState.value
                                scaleX = s
                                scaleY = s
                            },
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = label,
                            color = contentColor,
                            fontSize = 9.5.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelegramCompactUpdateDock(
    info: AppUpdateInfo?,
    dlState: UpdateDownloadState,
    onPrimaryClick: () -> Unit,
    onInfoClick: () -> Unit,
    onCancelOrDismiss: () -> Unit,
) {
    val tgBlueStart = Color(0xFF1E7ED0)
    val tgBlueEnd = Color(0xFF229ED9)
    val bgBrush = when (dlState) {
        is UpdateDownloadState.ReadyToInstall -> Brush.horizontalGradient(listOf(Color(0xFF15803D), Color(0xFF16A34A)))
        is UpdateDownloadState.Error -> Brush.horizontalGradient(listOf(Color(0xFFB91C1C), Color(0xFFDC2626)))
        else -> Brush.horizontalGradient(listOf(tgBlueStart, tgBlueEnd))
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(bgBrush)
            .clickable(enabled = dlState !is UpdateDownloadState.Downloading) { onPrimaryClick() },
    ) {
        if (dlState is UpdateDownloadState.Downloading) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(dlState.progress.coerceIn(0.02f, 1f))
                    .background(Color.White.copy(alpha = 0.16f)),
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            when (dlState) {
                is UpdateDownloadState.Downloading -> {
                    val pct = (dlState.progress * 100f).toInt().coerceIn(0, 100)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { onCancelOrDismiss() },
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            progress = { dlState.progress.coerceIn(0.03f, 1f) },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.28f),
                            strokeWidth = 2.4.dp,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.size(24.dp),
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    Text(
                        text = tr("Downloading... $pct%", "در حال دانلود... $pct٪"),
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Spacer(Modifier.size(28.dp))
                }
                is UpdateDownloadState.ReadyToInstall -> {
                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Text(
                        text = tr("Download complete • Tap to install ${info?.latestTag.orEmpty()}", "دانلود کامل شد • لمس برای نصب ${info?.latestTag.orEmpty()}"),
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close",
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp).clickable { onCancelOrDismiss() },
                    )
                }
                is UpdateDownloadState.Error -> {
                    Text(
                        text = tr("Update error — Tap to retry", "خطای آپدیت — لمس برای تلاش مجدد"),
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp).clickable { onCancelOrDismiss() },
                    )
                }
                UpdateDownloadState.Idle -> {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Changelog",
                        tint = Color.White.copy(alpha = 0.92f),
                        modifier = Modifier.size(19.dp).clickable { onInfoClick() },
                    )
                    Text(
                        text = tr(
                            "New update ${info?.latestTag.orEmpty()} • Tap to download",
                            "آپدیت جدید ${info?.latestTag.orEmpty()} منتشر شد • لمس برای دانلود",
                        ),
                        color = Color.White,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dismiss",
                        tint = Color.White.copy(alpha = 0.88f),
                        modifier = Modifier.size(18.dp).clickable { onCancelOrDismiss() },
                    )
                }
            }
        }
    }
}

@Composable
private fun FirstLaunchTelegramDialog(
    channelUrl: String,
    onOpenAndComplete: () -> Unit,
    onDismissOnly: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissOnly,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(UiR.drawable.pnifox_makima_logo),
                    contentDescription = "pnifox",
                    modifier = Modifier.size(36.dp).clip(CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = tr("Join pnifox Telegram", "عضویت در کانال تلگرام pnifox"),
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = tr(
                        "Welcome to pnifox! Join our Telegram channel for latest app updates, MASQUE/VLESS configs, and guides:",
                        "به pnifox خوش آمدید! برای دریافت آخرین نسخه‌ها، کانفیگ‌های جدید (MASQUE / VLESS) و آموزش‌ها، در کانال تلگرام ما عضو شوید:",
                    ),
                )
                Text(
                    text = channelUrl.ifBlank { "https://t.me/otaqe_pni" },
                    fontWeight = FontWeight.Bold,
                )
            }
        },
        confirmButton = {
            Button(onClick = onOpenAndComplete) {
                Text(tr("Join Channel", "جوین در کانال"))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismissOnly) {
                Text(tr("OK", "اوکی"))
            }
        },
    )
}

@Composable
private fun FirstLaunchLanguageDialog(
    onPickLanguage: (AppLanguage) -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(UiR.drawable.pnifox_makima_logo),
                    contentDescription = "pnifox",
                    modifier = Modifier.size(36.dp).clip(CircleShape),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Choose Language • انتخاب زبان",
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Please select your preferred app language:\nلطفاً زبان برنامه را انتخاب کنید:")
                Button(
                    onClick = { onPickLanguage(AppLanguage.PERSIAN) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("🇮🇷  فارسی (Persian)")
                }
                OutlinedButton(
                    onClick = { onPickLanguage(AppLanguage.ENGLISH) },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("🇺🇸  English")
                }
            }
        },
        confirmButton = {},
    )
}
