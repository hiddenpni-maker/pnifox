package ir.pnifox.feature.home

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AetherIdentityTarget
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherScanMode
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.IpVersionMode
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.PnifoxRegionsCatalog
import ir.pnifox.core.model.PsiphonCdnCatalog
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.network.ShareLinkParser
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.PnifoxCountryFlag
import ir.pnifox.core.ui.PnifoxDropdownField
import ir.pnifox.core.ui.PnifoxInfoPopupButton
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.PnifoxSwitchRow
import ir.pnifox.core.ui.PnifoxUserGuideSheet
import ir.pnifox.core.ui.R as UiR
import ir.pnifox.core.ui.RegionPickerSheet
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.RulesetsBottomSheet
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.PnifoxSpatialTokens
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.MasqueSniProbeResult
import ir.pnifox.core.vpn.MasqueSniScanner

private enum class HomeExitChainOption(
    val labelEn: String,
    val labelFa: String,
) {
    DIRECT_WARP("WARP Direct (Fast)", "مستقیم WARP (سریع)"),
    CHAIN_PSIPHON("+ Psiphon Exit", "+ زنجیره سایفون"),
    REVERSE_PSIPHON("Psiphon -> WARP", "سایفون به WARP"),
    CHAIN_TOR("+ Tor Network", "+ شبکه تور (Tor)"),
}

@Composable
private fun HomeBeginnerGoalTile(
    title: String,
    subtitle: String,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .heightIn(min = 98.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 11.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    leading()
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HomeRoute(
    onNavigateServers: () -> Unit,
    onNavigateScanner: () -> Unit,
    onNavigateDns: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateStats: () -> Unit = {},
    onNavigateSection: (ActiveSectionEngine) -> Unit = {},
    onOpenTelegram: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current

    var showLogsSheet by remember { mutableStateOf(false) }
    var showRegionPicker by remember { mutableStateOf(false) }
    var showGuideSheet by remember { mutableStateOf(false) }
    var showRulesetsSheet by remember { mutableStateOf(false) }
    var showProtocolGuide by remember { mutableStateOf(false) }
    var expandStep1Api by remember { mutableStateOf(false) }
    var expandStep3Advanced by remember { mutableStateOf(false) }
    var showHomeAdvanced by remember { mutableStateOf(false) }

    val activeRegion = PnifoxRegionsCatalog.findByCode(state.aetherSettings.psiphonExitCountry)
    val isAkamaiStandalone = state.aetherSettings.psiphonEnabled &&
        (state.aetherSettings.psiphonMode == PsiphonChainMode.STANDALONE_CDN || state.appSettings.activePreset == OneTapPreset.PSIPHON_AKAMAI_CDN)
    val isPsiphonChainActive = !isAkamaiStandalone && (
        state.aetherSettings.psiphonEnabled ||
            state.appSettings.exitNode == ExitNode.PSIPHON
        )
    val hasAppliedIp = state.aetherSettings.endpointIp.isNotBlank() ||
        state.aetherSettings.psiphonCdnFrontingIps.isNotBlank()

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startAetherAfterPermission()
        }
    }

    val onConnectAether = {
        val isAetherActive = (state.tunnelState is TunnelState.Connected && (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.AETHER) ||
            (state.tunnelState is TunnelState.Connecting && (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.AETHER)
        if (!isAetherActive && state.appSettings.connectionMode == ConnectionMode.VPN) {
            val perm = viewModel.prepareVpnIntent()
            if (perm != null) {
                val launched = runCatching { vpnPermissionLauncher.launch(perm) }.isSuccess
                if (!launched) {
                    viewModel.toggleAetherConnection()
                }
            } else {
                viewModel.toggleAetherConnection()
            }
        } else {
            viewModel.toggleAetherConnection()
        }
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            // Top Bar
            item {
                AetherTopBar(
                    onOpenTelegram = onOpenTelegram,
                    onOpenGuide = { showGuideSheet = true },
                    onOpenLogs = { showLogsSheet = true },
                    onOpenSettings = onNavigateSettings,
                )
            }

            // Dedicated AETHER Connect Hero Card (Spatial Glass Engine)
            val aetherConnected = state.tunnelState is TunnelState.Connected &&
                (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.AETHER
            val aetherConnecting = state.tunnelState is TunnelState.Connecting &&
                (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.AETHER
            val masqueReady = state.identitiesState.hasMasqueToml || state.aetherSettings.masqueAccountRegistered
            val isGoalFastDaily = !isAkamaiStandalone && !state.aetherSettings.psiphonEnabled &&
                !state.aetherSettings.torEnabled &&
                state.aetherSettings.protocol != AetherProtocol.WIREGUARD_OVER_MASQUE &&
                state.aetherSettings.protocol != AetherProtocol.WARP_IN_WARP &&
                state.aetherSettings.protocol != AetherProtocol.MASQUE_IN_MASQUE
            val isGoalCountryUnblock = !isAkamaiStandalone && state.aetherSettings.psiphonEnabled
            val isGoalDualHop = !isAkamaiStandalone && !state.aetherSettings.psiphonEnabled &&
                !state.aetherSettings.torEnabled && state.aetherSettings.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE
            val isGoalVoiceCall = !isAkamaiStandalone && !state.aetherSettings.psiphonEnabled &&
                !state.aetherSettings.torEnabled && state.aetherSettings.protocol == AetherProtocol.MASQUE_IN_MASQUE

            item {
                val connectedExit = (state.tunnelState as? TunnelState.Connected)?.exitLocation.orEmpty()
                val regionTitle = if (isFa) activeRegion.nameFa else activeRegion.nameEn
                val friendlyHeadline = when {
                    isAkamaiStandalone -> tr("Heavy Anti-Filter", "ضدفیلتر شدید (اکامای)")
                    isGoalCountryUnblock -> tr("Sanctions Bypass", "رفع تحریم و تغییر کشور")
                    isGoalDualHop -> tr("Fast Foreign IP", "آی‌پی ثابت پرسرعت")
                    state.aetherSettings.torEnabled -> tr("Tor Onion Shield", "شبکه امن تور")
                    else -> tr("Fast Daily Unblock", "اتصال سریع روزمره")
                }

                PnifoxCard(
                    highlighted = aetherConnected || aetherConnecting,
                    contentPadding = metrics.cardPadding,
                ) {
                    FoxConnectionMascot(
                        tunnelState = state.tunnelState,
                        section = ActiveSectionEngine.AETHER,
                        onSuggestionClick = { action ->
                            viewModel.applyRecoveryAction(
                                action = action,
                                onNavigateScanner = onNavigateScanner,
                                onNavigateDns = onNavigateDns,
                                onOpenLogs = { showLogsSheet = true },
                            )
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                PnifoxCountryFlag(
                                    locationOrCode = if (connectedExit.isNotBlank()) connectedExit
                                    else if (isGoalCountryUnblock || isAkamaiStandalone) activeRegion.code else "AUTO",
                                    width = 22.dp,
                                    height = 15.dp,
                                )
                                Text(
                                    text = friendlyHeadline,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = when {
                                    isAkamaiStandalone -> tr("No WARP key needed • Best for strict filters", "بدون نیاز به کلید • مناسب نت خیلی محدود")
                                    isGoalCountryUnblock -> tr("Great for ChatGPT, AI apps & region unlock", "مناسب ChatGPT، سایت‌های تحریمی و تغییر کشور")
                                    isGoalDualHop -> tr("High-speed foreign IP without Psiphon lag", "تغییر آی‌پی سریع بدون افت سرعت")
                                    else -> tr("Great for YouTube, Instagram, Telegram & Web", "بهترین گزینه برای یوتیوب، اینستاگرام و تلگرام")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (!isAkamaiStandalone && isPsiphonChainActive) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                        modifier = Modifier.clickable { showRegionPicker = true },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            PnifoxCountryFlag(locationOrCode = activeRegion.code, width = 20.dp, height = 14.dp)
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = regionTitle,
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                            Icon(Icons.Rounded.KeyboardArrowDown, null, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                                if (hasAppliedIp) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                        modifier = Modifier.clickable { viewModel.clearAllAppliedIps() },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Icon(Icons.Rounded.Clear, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text(tr("Clear IP", "حذف IP دستی"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                                val rulesBadge = buildString {
                                    append(tr("Rules", "قوانین"))
                                    if (state.appSettings.bypassIranEnabled) append(" • IR")
                                    if (state.appSettings.blockAdsEnabled) append(" • AdBlock")
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                                    modifier = Modifier.clickable { showRulesetsSheet = true },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(text = rulesBadge, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                var aetherCopied by remember { mutableStateOf(false) }
                                LaunchedEffect(aetherCopied) {
                                    if (aetherCopied) {
                                        kotlinx.coroutines.delay(2_000L)
                                        aetherCopied = false
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                    modifier = Modifier.clickable {
                                        val link = ShareLinkParser.encodeAetherShareUri(state.aetherSettings, state.appSettings)
                                        if (runCatching { clipboard.setText(androidx.compose.ui.text.AnnotatedString(link)) }.isSuccess) {
                                            aetherCopied = true
                                        }
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Share, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = if (aetherCopied) tr("Copied ✓", "کپی شد ✓") else tr("Share Link", "اشتراک لینک"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                var aetherSaved by remember { mutableStateOf(false) }
                                LaunchedEffect(aetherSaved) {
                                    if (aetherSaved) {
                                        kotlinx.coroutines.delay(2_000L)
                                        aetherSaved = false
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                                    modifier = Modifier.clickable {
                                        viewModel.saveCurrentAetherToServers()
                                        aetherSaved = true
                                    },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(14.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = if (aetherSaved) tr("Saved ✓", "ذخیره شد ✓") else tr("Save to Servers", "ذخیره در سرورها"),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.secondary,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        PnifoxConnectButton(
                            isConnected = aetherConnected,
                            isConnecting = aetherConnecting,
                            onClick = { onConnectAether() },
                            size = metrics.heroButtonSize,
                            contentDescription = "Connect AETHER",
                        )
                    }

                    // Friendly first-time key prompt only if not yet created
                    if (!isAkamaiStandalone && !masqueReady) {
                        Spacer(Modifier.height(10.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFFF97316).copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color(0xFFF97316).copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(Icons.Rounded.Key, null, tint = Color(0xFFF97316), modifier = Modifier.size(18.dp))
                                Text(
                                    text = tr("First-time setup: create a free connection key.", "فقط بار اول: یک بار کلید رایگان بسازید."),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                Button(
                                    onClick = viewModel::generateAetherKeys,
                                    enabled = !state.isRegisteringKeys,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(
                                        text = if (state.isRegisteringKeys) tr("Wait...", "صبر...") else tr("Create Key", "ساخت کلید"),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Show live speed telemetry ONLY while connected or connecting to save screen space when idle
            if (aetherConnected || aetherConnecting) {
                item {
                    val connectedState = state.tunnelState as? TunnelState.Connected
                    TunnelTelemetryRow(
                        rxSpeedBps = if (aetherConnected) state.rxSpeedBps else 0L,
                        txSpeedBps = if (aetherConnected) state.txSpeedBps else 0L,
                        sessionRxBytes = if (aetherConnected) state.sessionRxBytes else 0L,
                        sessionTxBytes = if (aetherConnected) state.sessionTxBytes else 0L,
                        pingMs = if (aetherConnected) connectedState?.pingMs else null,
                        modeLabel = if (isFa) state.appSettings.connectionMode.labelFa else state.appSettings.connectionMode.labelEn,
                        isConnectedForSection = aetherConnected,
                        isTestingPing = state.isTestingPing,
                        onRetestPing = viewModel::testActiveRealPing,
                        exitIp = if (aetherConnected) connectedState?.exitIp.orEmpty() else "",
                        exitLocation = if (aetherConnected) connectedState?.exitLocation.orEmpty() else "",
                        networkChangeSummary = if (aetherConnected) connectedState?.networkChangeSummary.orEmpty() else "",
                    )
                }
            }

            // Plain-Language 2x2 Goal Selector for 15-year-old beginners & quick switching
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Text(
                        text = tr("Choose your goal", "چه کاری می‌خوای انجام بدی؟"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HomeBeginnerGoalTile(
                                title = tr("Fast Daily", "اتصال سریع"),
                                subtitle = tr("YouTube, IG & Web", "یوتیوب، اینستاگرام، وب"),
                                accent = Color(0xFFF97316),
                                selected = isGoalFastDaily,
                                onClick = {
                                    viewModel.updateApp { it.copy(activePreset = OneTapPreset.WARP_FAST_MASQUE_H2, exitNode = ExitNode.DEFAULT) }
                                    viewModel.updateAether {
                                        it.copy(
                                            protocol = AetherProtocol.MASQUE,
                                            masqueTransport = MasqueTransport.HTTP3,
                                            noizeProfile = AetherNoizeProfile.FIREWALL,
                                            psiphonEnabled = false,
                                            psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                            torEnabled = false,
                                        )
                                    }
                                },
                                leading = {
                                    Icon(Icons.Rounded.Bolt, null, tint = Color(0xFFF97316), modifier = Modifier.size(18.dp))
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            HomeBeginnerGoalTile(
                                title = tr("Bypass + Flag", "رفع تحریم"),
                                subtitle = tr("ChatGPT & Countries", "ChatGPT و انتخاب پرچم"),
                                accent = Color(0xFF38BDF8),
                                selected = isGoalCountryUnblock,
                                onClick = {
                                    viewModel.updateApp { it.copy(activePreset = OneTapPreset.WARP_TO_PSIPHON, exitNode = ExitNode.PSIPHON) }
                                    viewModel.updateAether {
                                        it.copy(
                                            protocol = AetherProtocol.MASQUE,
                                            masqueTransport = MasqueTransport.HTTP3,
                                            noizeProfile = AetherNoizeProfile.FIREWALL,
                                            psiphonEnabled = true,
                                            psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                            torEnabled = false,
                                        )
                                    }
                                },
                                leading = {
                                    PnifoxCountryFlag(locationOrCode = activeRegion.code, width = 20.dp, height = 14.dp)
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HomeBeginnerGoalTile(
                                title = tr("Fast IP", "آی‌پی ثابت"),
                                subtitle = tr("Foreign IP, zero lag", "دولایه بدون افت سرعت"),
                                accent = Color(0xFF10B981),
                                selected = isGoalDualHop,
                                onClick = {
                                    viewModel.updateApp { it.copy(activePreset = OneTapPreset.WG_OVER_MASQUE, exitNode = ExitNode.DEFAULT) }
                                    viewModel.updateAether {
                                        it.copy(
                                            protocol = AetherProtocol.WIREGUARD_OVER_MASQUE,
                                            masqueTransport = MasqueTransport.HTTP3,
                                            noizeProfile = AetherNoizeProfile.FIREWALL,
                                            psiphonEnabled = false,
                                            psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                            torEnabled = false,
                                        )
                                    }
                                },
                                leading = {
                                    Icon(Icons.Rounded.Shield, null, tint = Color(0xFF10B981), modifier = Modifier.size(18.dp))
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                            HomeBeginnerGoalTile(
                                title = tr("Heavy Bypass", "ضدفیلتر شدید"),
                                subtitle = tr("Akamai • No key", "نت محدود • بدون کلید"),
                                accent = Color(0xFF8B5CF6),
                                selected = isAkamaiStandalone,
                                onClick = {
                                    viewModel.updateApp { it.copy(activePreset = OneTapPreset.PSIPHON_AKAMAI_CDN, exitNode = ExitNode.PSIPHON) }
                                    viewModel.updateAether {
                                        it.copy(
                                            psiphonEnabled = true,
                                            psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                                            torEnabled = false,
                                        )
                                    }
                                },
                                leading = {
                                    Icon(Icons.Rounded.Hub, null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(18.dp))
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight(),
                            )
                        }
                        HomeBeginnerGoalTile(
                            title = tr("Telegram Voice Call (MASQUE x2)", "تماس صوتی تلگرام (MASQUE-in-MASQUE)"),
                            subtitle = tr("MASQUE-in-MASQUE • HTTP/3 (QUIC) + Firewall", "دولایه MASQUE روی HTTP/3 • نویز فایروال"),
                            accent = Color(0xFF06B6D4),
                            selected = isGoalVoiceCall,
                            onClick = {
                                viewModel.updateApp {
                                    it.copy(
                                        activePreset = OneTapPreset.WARP_IN_WARP_UDP,
                                        exitNode = ExitNode.DEFAULT,
                                        mtu = it.mtu.coerceAtMost(1280),
                                    )
                                }
                                viewModel.updateAether {
                                    it.copy(
                                        protocol = AetherProtocol.MASQUE_IN_MASQUE,
                                        masqueTransport = MasqueTransport.HTTP3,
                                        fragmentEnabled = true,
                                        noizeProfile = AetherNoizeProfile.FIREWALL,
                                        psiphonEnabled = false,
                                        psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                        torEnabled = false,
                                    )
                                }
                            },
                            leading = {
                                Icon(Icons.Rounded.Call, null, tint = Color(0xFF06B6D4), modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Quick Colorful Vector Country Flag Strip (always 1 tap!)
            item {
                val quickCodes = remember { listOf("AUTO", "DE", "NL", "US", "GB", "FR", "FI", "SE", "CA") }
                val quickRegions = remember { quickCodes.map { PnifoxRegionsCatalog.findByCode(it) } }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = tr("Exit Country", "انتخاب کشور خروجی"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            val aetherConn = state.tunnelState as? TunnelState.Connected
                            val liveExitIp = aetherConn?.exitIp.orEmpty()
                            val liveExitLoc = aetherConn?.exitLocation.orEmpty()
                            if (aetherConnected && liveExitIp.isNotBlank()) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                    PnifoxCountryFlag(locationOrCode = liveExitLoc.ifBlank { activeRegion.code }, width = 16.dp, height = 11.dp)
                                    Text(
                                        text = ir.pnifox.core.model.CountryFlagHelper.formatExitIpPlain(liveExitIp, liveExitLoc),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PnifoxSpatialTokens.Success,
                                    )
                                }
                            }
                        }
                        Text(
                            text = tr("All ${PnifoxRegionsCatalog.psiphonOnly().size - 1} flags →", "همه ${PnifoxRegionsCatalog.psiphonOnly().size - 1} کشور ←"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showRegionPicker = true }
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(quickRegions, key = { it.code }) { reg ->
                            val isSelected = activeRegion.code.equals(reg.code, ignoreCase = true) && isGoalCountryUnblock && !isAkamaiStandalone
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        viewModel.updateApp {
                                            it.copy(
                                                regionCode = reg.code,
                                                exitNode = ExitNode.PSIPHON,
                                                activePreset = OneTapPreset.WARP_TO_PSIPHON,
                                            )
                                        }
                                        viewModel.updateAether {
                                            it.copy(
                                                psiphonExitCountry = reg.code,
                                                psiphonEnabled = true,
                                                psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                                torEnabled = false,
                                            )
                                        }
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    PnifoxCountryFlag(locationOrCode = reg.code, width = 20.dp, height = 14.dp)
                                    Text(
                                        text = if (isFa) reg.nameFa else reg.nameEn,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Single Collapsible Accordion for Logs & Pro/Manual Engine Knobs
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showHomeAdvanced = !showHomeAdvanced }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Pro Tools & Manual Controls", "تنظیمات تخصصی و کنترل دستی"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            val advSummary = buildList {
                                if (isAkamaiStandalone) {
                                    add("Akamai CDN • Auto Edge")
                                } else {
                                    val usesMasque = state.aetherSettings.protocol == AetherProtocol.MASQUE ||
                                        state.aetherSettings.protocol == AetherProtocol.MASQUE_IN_MASQUE ||
                                        state.aetherSettings.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE
                                    if (usesMasque) {
                                        add("${state.aetherSettings.protocol.label} (${state.aetherSettings.masqueTransport.label})")
                                    } else {
                                        add("${state.aetherSettings.protocol.label} (UDP)")
                                    }
                                    if (state.aetherSettings.fragmentEnabled) add("Fragment")
                                    if (state.aetherSettings.sni.isNotBlank()) add("SNI: ${state.aetherSettings.sni.trim()}")
                                    if (state.aetherSettings.endpointIp.isNotBlank()) add(if (isFa) "IP دستی" else "Manual IP")
                                }
                            }.joinToString(" • ")
                            Text(
                                text = advSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (showHomeAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                        )
                    }
                }
            }

            if (showHomeAdvanced) {
                // Live Inline Scan & Connection Progress Log Panel
// CORE ENGINE CONFIGURATION (Cleanly Separated: WARP vs Akamai)
                item {
                    val activeChain = when {
                        state.aetherSettings.torEnabled || state.appSettings.exitNode == ExitNode.TOR -> HomeExitChainOption.CHAIN_TOR
                        state.aetherSettings.psiphonEnabled && state.aetherSettings.psiphonMode == PsiphonChainMode.PSIPHON_TO_WARP ->
                            HomeExitChainOption.REVERSE_PSIPHON
                        state.aetherSettings.psiphonEnabled -> HomeExitChainOption.CHAIN_PSIPHON
                        else -> HomeExitChainOption.DIRECT_WARP
                    }

                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = tr("Connection Mode", "روش اتصال و پروتکل"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            PnifoxInfoPopupButton(
                                title = tr("AETHER vs Akamai", "توضیحات پروتکل‌ها و Akamai"),
                                body = tr(
                                    "• AETHER (WARP): Pick Protocol + Transport independently, then optionally chain Psiphon & Country.\n• Akamai / Psiphon CDN: Standalone CDN mode with no WARP keys or country lock.",
                                    "• حالت AETHER (WARP): پروتکل و نوع انتقال را جداگانه انتخاب کرده و در صورت نیاز سایفون و کشور خروجی را روی آن فعال کنید.\n• حالت Akamai CDN (مستقل): بدون نیاز به WARP و بدون قفل کشور، مستقیم با CDN اکامای متصل می‌شود.",
                                ),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = !isAkamaiStandalone,
                                onClick = {
                                    viewModel.updateApp { it.copy(activePreset = OneTapPreset.WARP_TO_PSIPHON, exitNode = ExitNode.PSIPHON) }
                                    viewModel.updateAether { it.copy(protocol = AetherProtocol.MASQUE, masqueTransport = MasqueTransport.HTTP3, noizeProfile = AetherNoizeProfile.FIREWALL, psiphonEnabled = true, psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON, torEnabled = false) }
                                },
                                leadingIcon = { ir.pnifox.core.ui.AnimatedProtocolBrandLogo(ir.pnifox.core.ui.BrandLogoKind.MASQUE, size = 18.dp) },
                                label = { Text(tr("Unblock", "رفع فیلتر")) },
                                modifier = Modifier.weight(1f),
                            )
                            FilterChip(
                                selected = isAkamaiStandalone,
                                onClick = {
                                    viewModel.updateApp { it.copy(activePreset = OneTapPreset.PSIPHON_AKAMAI_CDN, exitNode = ExitNode.PSIPHON) }
                                    viewModel.updateAether {
                                        it.copy(
                                            psiphonEnabled = true,
                                            psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                                            torEnabled = false,
                                        )
                                    }
                                },
                                leadingIcon = { ir.pnifox.core.ui.AnimatedProtocolBrandLogo(ir.pnifox.core.ui.BrandLogoKind.AKAMAI_CDN, size = 18.dp) },
                                label = { Text(tr("Akamai / CDN", "اکامای / CDN")) },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        if (isAkamaiStandalone) {
                            val setOptions = listOf("" to tr("All Sets (Auto)", "همه پکیج‌ها (خودکار)")) + PsiphonCdnCatalog.availableCdnSets
                            val activeSet = setOptions.firstOrNull { it.first.equals(state.aetherSettings.psiphonCdnSets.trim(), ignoreCase = true) }
                                ?: setOptions.first()
                            PnifoxDropdownField(
                                label = "CDN Set",
                                selectedText = activeSet.second,
                                options = setOptions,
                                selectedItem = activeSet,
                                optionLabel = { it.second },
                                onSelect = { pair -> viewModel.updateAether { it.copy(psiphonCdnSets = pair.first) } },
                                icon = Icons.Rounded.Cloud,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            val isCdnScanning = state.isScanningAkamai || state.isScanningCdnEdges
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = viewModel::deepScanAkamaiForModem,
                                    enabled = !isCdnScanning,
                                    modifier = Modifier.weight(1.25f),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(
                                        text = if (isCdnScanning) tr("Scanning TLS...", "در حال اسکن TLS...") else tr("Deep Modem Scan", "اسکن عمیق مودم/نت ملی"),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                if (state.aetherSettings.psiphonCdnFrontingIps.isNotBlank()) {
                                    OutlinedButton(
                                        onClick = viewModel::testAndSortPsiphonCdnEdges,
                                        enabled = !isCdnScanning,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(tr("Verify TLS", "تست TLS من"), style = MaterialTheme.typography.labelSmall)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = onNavigateScanner,
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(tr("Full Scanner", "اسکنر کامل"), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            if (state.aetherSettings.lastWorkingCdnIps.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = tr(
                                        "Saved fast edge (${state.aetherSettings.lastWorkingCdnSet.ifBlank { "auto" }}): ${state.aetherSettings.lastWorkingCdnIps.substringBefore(',')}",
                                        "کش سالم مودم (${state.aetherSettings.lastWorkingCdnSet.ifBlank { "auto" }}): ${state.aetherSettings.lastWorkingCdnIps.substringBefore(',')}",
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = state.aetherSettings.psiphonCdnFrontingIps,
                                onValueChange = { v -> viewModel.updateAether { it.copy(psiphonCdnFrontingIps = v) } },
                                label = { Text(tr("CDN Edge IPs / CIDRs", "آی‌پی / رنج‌های اکامای و CDN")) },
                                trailingIcon = if (state.aetherSettings.psiphonCdnFrontingIps.isNotBlank()) {
                                    {
                                        IconButton(onClick = viewModel::clearAppliedCdnIps) {
                                            Icon(Icons.Rounded.Clear, contentDescription = "Clear CDN IPs", modifier = Modifier.size(16.dp))
                                        }
                                    }
                                } else null,
                                minLines = 2,
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = state.aetherSettings.psiphonCdnSniHostnames,
                                onValueChange = { v -> viewModel.updateAether { it.copy(psiphonCdnSniHostnames = v) } },
                                label = { Text(tr("CDN SNI Hostnames (optional)", "SNI فرانتینگ (اختیاری)")) },
                                minLines = 1,
                                maxLines = 2,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                            )
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PnifoxDropdownField(
                                    label = tr("Protocol", "پروتکل"),
                                    selectedText = state.aetherSettings.protocol.label,
                                    options = AetherProtocol.entries,
                                    selectedItem = state.aetherSettings.protocol,
                                    optionLabel = { it.label },
                                    onSelect = { proto ->
                                        viewModel.updateAether { cur ->
                                            val curWg = cur.protocol == AetherProtocol.WIREGUARD || cur.protocol == AetherProtocol.WARP_IN_WARP
                                            val nextWg = proto == AetherProtocol.WIREGUARD || proto == AetherProtocol.WARP_IN_WARP
                                            val clearAutoCache = curWg != nextWg && cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                                            cur.copy(
                                                protocol = proto,
                                                endpointIp = if (clearAutoCache) "" else cur.endpointIp,
                                                lastScannedEndpointIp = if (clearAutoCache) "" else cur.lastScannedEndpointIp,
                                                scanForEndpoint = if (clearAutoCache) true else cur.scanForEndpoint,
                                            )
                                        }
                                        val nextPreset = when (proto) {
                                            AetherProtocol.WIREGUARD_OVER_MASQUE -> OneTapPreset.WG_OVER_MASQUE
                                            AetherProtocol.WARP_IN_WARP -> OneTapPreset.WARP_IN_WARP_UDP
                                            AetherProtocol.MASQUE_IN_MASQUE -> OneTapPreset.MASQUE_IN_MASQUE
                                            else -> OneTapPreset.WARP_FAST_MASQUE_H2
                                        }
                                        viewModel.updateApp {
                                            it.copy(activePreset = if (state.aetherSettings.psiphonEnabled) OneTapPreset.WARP_TO_PSIPHON else nextPreset)
                                        }
                                    },
                                    optionIcon = { proto -> ir.pnifox.core.ui.AnimatedProtocolBrandLogo(ir.pnifox.core.ui.logoForProtocol(proto), size = 18.dp) },
                                    modifier = Modifier.weight(1f),
                                )
                                if (state.aetherSettings.protocol == AetherProtocol.MASQUE ||
                                    state.aetherSettings.protocol == AetherProtocol.MASQUE_IN_MASQUE ||
                                    state.aetherSettings.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE
                                ) {
                                    PnifoxDropdownField(
                                        label = tr("Transport", "انتقال"),
                                        selectedText = state.aetherSettings.masqueTransport.label,
                                        options = MasqueTransport.entries,
                                        selectedItem = state.aetherSettings.masqueTransport,
                                        optionLabel = { it.label },
                                        onSelect = { tr ->
                                            viewModel.updateAether { it.copy(masqueTransport = tr) }
                                        },
                                        optionIcon = { tr -> ir.pnifox.core.ui.AnimatedProtocolBrandLogo(ir.pnifox.core.ui.logoForTransport(tr), size = 18.dp) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PnifoxDropdownField(
                                    label = tr("Chain", "زنجیره"),
                                    selectedText = if (isFa) activeChain.labelFa else activeChain.labelEn,
                                    options = HomeExitChainOption.entries,
                                    selectedItem = activeChain,
                                    optionLabel = { ch -> if (isFa) ch.labelFa else ch.labelEn },
                                    onSelect = { opt ->
                                        when (opt) {
                                            HomeExitChainOption.DIRECT_WARP -> {
                                                viewModel.updateApp { it.copy(exitNode = ExitNode.DEFAULT, activePreset = OneTapPreset.WARP_FAST_MASQUE_H2) }
                                                viewModel.updateAether { it.copy(psiphonEnabled = false, psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON, torEnabled = false) }
                                            }
                                            HomeExitChainOption.CHAIN_PSIPHON -> {
                                                viewModel.updateApp { it.copy(exitNode = ExitNode.PSIPHON, activePreset = OneTapPreset.WARP_TO_PSIPHON) }
                                                viewModel.updateAether { it.copy(psiphonEnabled = true, psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON, torEnabled = false) }
                                            }
                                            HomeExitChainOption.REVERSE_PSIPHON -> {
                                                viewModel.updateApp { it.copy(exitNode = ExitNode.PSIPHON, activePreset = OneTapPreset.WARP_TO_PSIPHON) }
                                                viewModel.updateAether { it.copy(psiphonEnabled = true, psiphonMode = PsiphonChainMode.PSIPHON_TO_WARP, torEnabled = false) }
                                            }
                                            HomeExitChainOption.CHAIN_TOR -> {
                                                viewModel.updateApp { it.copy(exitNode = ExitNode.TOR, activePreset = OneTapPreset.WARP_TO_TOR) }
                                                viewModel.updateAether { it.copy(psiphonEnabled = false, torEnabled = true) }
                                            }
                                        }
                                    },
                                    optionIcon = { ch ->
                                        val kind = when (ch) {
                                            HomeExitChainOption.DIRECT_WARP -> ir.pnifox.core.ui.BrandLogoKind.WARP_DIRECT
                                            HomeExitChainOption.CHAIN_PSIPHON, HomeExitChainOption.REVERSE_PSIPHON -> ir.pnifox.core.ui.BrandLogoKind.PSIPHON
                                            HomeExitChainOption.CHAIN_TOR -> ir.pnifox.core.ui.BrandLogoKind.TOR
                                        }
                                        ir.pnifox.core.ui.AnimatedProtocolBrandLogo(kind, size = 18.dp)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (activeChain == HomeExitChainOption.CHAIN_PSIPHON || activeChain == HomeExitChainOption.REVERSE_PSIPHON) {
                                    OutlinedButton(
                                        onClick = { showRegionPicker = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        PnifoxCountryFlag(locationOrCode = activeRegion.code, width = 20.dp, height = 14.dp)
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (isFa) "کشور خروجی سایفون: ${activeRegion.nameFa}" else "Psiphon Exit Region: ${activeRegion.nameEn}",
                                        )
                                    }
                                }
                            }
                        }

                        if (!state.keyActionMessage.isNullOrBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = state.keyActionMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { viewModel.dismissBanner() },
                            )
                        }
                    }
                }

                if (!isAkamaiStandalone) {
                    // Compact WARP Keys Card
                    item {
                        PnifoxCard(contentPadding = metrics.cardPadding) {
                            PnifoxSectionLabel(title = tr("WARP Keys & Identity", "کلید و هویت WARP"))
                            Spacer(Modifier.height(6.dp))
                            val wgOk = state.identitiesState.hasWgToml || state.aetherSettings.wgAccountRegistered
                            val goolOk = state.identitiesState.hasGoolToml || state.aetherSettings.goolAccountRegistered
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                PnifoxBadgePill(
                                    text = if (masqueReady) "MASQUE ✓" else "MASQUE ○",
                                    containerColor = if (masqueReady) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (masqueReady) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                PnifoxBadgePill(
                                    text = if (wgOk) "WireGuard ✓" else "WireGuard ○",
                                    containerColor = if (wgOk) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (wgOk) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                PnifoxBadgePill(
                                    text = if (goolOk) "Gool ✓" else "Gool ○",
                                    containerColor = if (goolOk) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = if (goolOk) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PnifoxDropdownField(
                                    label = tr("Key", "نوع کلید"),
                                    selectedText = state.selectedKeyTarget.label,
                                    options = AetherIdentityTarget.entries,
                                    selectedItem = state.selectedKeyTarget,
                                    optionLabel = { it.label },
                                    onSelect = viewModel::selectKeyTarget,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Button(
                                    onClick = viewModel::generateAetherKeys,
                                    enabled = !state.isRegisteringKeys,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Icon(Icons.Rounded.Key, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (state.isRegisteringKeys) tr("Working...", "در حال ساخت...")
                                        else tr("Generate Key", "ساخت کلید"),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(
                                onClick = viewModel::resetAetherKeys,
                                enabled = !state.isRegisteringKeys,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    tr("Reset WARP / MASQUE Key", "ریست کلید WARP / MASQUE"),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }

                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandStep1Api = !expandStep1Api },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tr("WARP API Registration Options", "تنظیمات API ثبت کلید"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(if (expandStep1Api) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                            }
                            AnimatedVisibility(visible = expandStep1Api) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    OutlinedTextField(
                                        value = state.aetherSettings.warpApiPrimaryHost,
                                        onValueChange = { v -> viewModel.updateAether { it.copy(warpApiPrimaryHost = v) } },
                                        label = { Text("API Host") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = state.aetherSettings.warpApiCustomAddress,
                                            onValueChange = { v -> viewModel.updateAether { it.copy(warpApiCustomAddress = v) } },
                                            label = { Text("API IP[:Port]") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                        )
                                        OutlinedTextField(
                                            value = state.aetherSettings.warpApiSni,
                                            onValueChange = { v -> viewModel.updateAether { it.copy(warpApiSni = v) } },
                                            label = { Text("API SNI") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                        )
                                    }
                                    PnifoxSwitchRow(
                                        title = tr("Fragment ClientHello for API", "فرگمنت برای API ثبت کلید"),
                                        checked = state.aetherSettings.warpApiUseFragment,
                                        onCheckedChange = { c -> viewModel.updateAether { it.copy(warpApiUseFragment = c) } },
                                    )
                                    PnifoxSwitchRow(
                                        title = tr("ECH for API calls", "ECH برای API ثبت کلید"),
                                        checked = state.aetherSettings.warpApiUseEch,
                                        onCheckedChange = { c -> viewModel.updateAether { it.copy(warpApiUseEch = c) } },
                                    )
                                }
                            }
                        }
                    }

                    // Compact Endpoint & Anti-DPI Card
                    item {
                        PnifoxCard(contentPadding = metrics.cardPadding) {
                            PnifoxSectionLabel(
                                title = tr("Endpoint & Anti-DPI", "اندپوینت و ضد فیلتر"),
                                trailing = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        IconButton(
                                            onClick = {
                                                if (state.appSettings.connectionMode == ConnectionMode.VPN && viewModel.prepareVpnIntent() != null) {
                                                    viewModel.updateAether { it.copy(scanForEndpoint = true) }
                                                    onConnectAether()
                                                } else {
                                                    viewModel.rescanAetherEndpointAndConnect()
                                                }
                                            },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(Icons.Rounded.Refresh, contentDescription = "Re-scan IP", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = onNavigateScanner, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Rounded.Radar, contentDescription = "Scanner", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                },
                            )
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PnifoxDropdownField(
                                    label = tr("Scan", "اسکن"),
                                    selectedText = state.aetherSettings.scanMode.label,
                                    options = AetherScanMode.entries,
                                    selectedItem = state.aetherSettings.scanMode,
                                    optionLabel = { it.label },
                                    onSelect = { sm -> viewModel.updateAether { it.copy(scanMode = sm) } },
                                    icon = Icons.Rounded.Radar,
                                    modifier = Modifier.weight(1f),
                                )
                                PnifoxDropdownField(
                                    label = "IP",
                                    selectedText = state.aetherSettings.ipVersion.label,
                                    options = IpVersionMode.entries,
                                    selectedItem = state.aetherSettings.ipVersion,
                                    optionLabel = { it.label },
                                    onSelect = { ver -> viewModel.updateAether { it.copy(ipVersion = ver) } },
                                    modifier = Modifier.weight(0.85f),
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            PnifoxSwitchRow(
                                title = tr("Auto-Scan Diverse Endpoint", "اسکن خودکار و متنوع اندپوینت"),
                                checked = state.aetherSettings.scanForEndpoint,
                                onCheckedChange = { c -> viewModel.updateAether { it.copy(scanForEndpoint = c) } },
                            )
                            if (!state.aetherSettings.scanForEndpoint || state.aetherSettings.endpointIp.isNotBlank()) {
                                var epIpDraft by remember { mutableStateOf(state.aetherSettings.endpointIp) }
                                LaunchedEffect(state.aetherSettings.endpointIp) {
                                    if (epIpDraft != state.aetherSettings.endpointIp) epIpDraft = state.aetherSettings.endpointIp
                                }
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = epIpDraft,
                                            onValueChange = { v ->
                                                val clean = v.replace(Regex("[\\r\\n\\t ]+"), "").take(128)
                                                epIpDraft = clean
                                                viewModel.updateAether { it.copy(endpointIp = clean, scanForEndpoint = clean.isBlank()) }
                                            },
                                            label = { Text(tr("Saved Endpoint IP", "آی‌پی اندپوینت")) },
                                            trailingIcon = if (epIpDraft.isNotBlank()) {
                                                {
                                                    IconButton(onClick = {
                                                        epIpDraft = ""
                                                        viewModel.clearAppliedEndpointIp()
                                                    }) {
                                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear IP", modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            } else null,
                                            singleLine = true,
                                            modifier = Modifier.weight(2f),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                        )
                                        var epPortDraft by remember(state.aetherSettings.endpointPort) { mutableStateOf(state.aetherSettings.endpointPort.toString()) }
                                        OutlinedTextField(
                                            value = epPortDraft,
                                            onValueChange = { v ->
                                                val digits = v.filter { it.isDigit() }.take(5)
                                                epPortDraft = digits
                                                digits.toIntOrNull()?.coerceIn(1, 65535)?.let { p -> viewModel.updateAether { it.copy(endpointPort = p) } }
                                            },
                                            label = { Text(tr("Port", "پورت")) },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { expandStep3Advanced = !expandStep3Advanced },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = tr("Advanced (Noize, Fragment, ECH) & Command", "تنظیمات پیشرفته (Fragment، ECH، Noize)"),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(if (expandStep3Advanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                            }

                            val sniScanning = state.isScanningMasqueSni
                            val sniStatusMsg = state.masqueSniStatusMsg
                            val sniResults = state.masqueSniResults
                            AnimatedVisibility(visible = expandStep3Advanced) {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                    PnifoxDropdownField(
                                        label = "Noize",
                                        selectedText = state.aetherSettings.noizeProfile.label,
                                        options = AetherNoizeProfile.entries,
                                        selectedItem = state.aetherSettings.noizeProfile,
                                        optionLabel = { it.label },
                                        onSelect = { nz -> viewModel.updateAether { it.copy(noizeProfile = nz) } },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    var sniDraft by remember { mutableStateOf(state.aetherSettings.sni) }
                                    LaunchedEffect(state.aetherSettings.sni) {
                                        if (sniDraft != state.aetherSettings.sni) sniDraft = state.aetherSettings.sni
                                    }
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        OutlinedTextField(
                                            value = sniDraft,
                                            onValueChange = { v ->
                                                val clean = v.replace(Regex("[\\r\\n\\t ]+"), "").take(253)
                                                sniDraft = clean
                                                viewModel.updateAether { it.copy(sni = clean) }
                                            },
                                            label = { Text("MASQUE SNI (--masque-sni)") },
                                            placeholder = { Text(tr("Blank = default (or Auto-Test)", "خالی = پیش‌فرض (یا تست خودکار)")) },
                                            trailingIcon = if (sniDraft.isNotBlank()) {
                                                {
                                                    IconButton(onClick = {
                                                        sniDraft = ""
                                                        viewModel.updateAether { it.copy(sni = "") }
                                                    }) {
                                                        Icon(Icons.Rounded.Close, contentDescription = "Clear SNI")
                                                    }
                                                }
                                            } else null,
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                        )
                                    }
                                    val isMasqueH2 = state.aetherSettings.masqueTransport == MasqueTransport.HTTP2
                                    val transportTag = if (isMasqueH2) "HTTP/2" else "HTTP/3"
                                    OutlinedButton(
                                        onClick = viewModel::scanBestMasqueSnis,
                                        enabled = !sniScanning,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        if (sniScanning) {
                                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text(tr("Live-testing SNIs on $transportTag...", "در حال تست زنده SNI روی $transportTag..."))
                                        } else {
                                            Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(tr("Auto-Test Live SNI ($transportTag)", "تست زنده بهترین SNI روی $transportTag"))
                                        }
                                    }
                                    if (sniResults.isEmpty()) {
                                        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                                        FlowRow(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            ir.pnifox.core.vpn.MasqueSniScanner.quickSniSuggestions.forEach { presetSni ->
                                                FilterChip(
                                                    selected = state.aetherSettings.sni.equals(presetSni, ignoreCase = true),
                                                    onClick = { viewModel.updateAether { it.copy(sni = presetSni) } },
                                                    label = { Text(presetSni, style = MaterialTheme.typography.labelSmall) },
                                                )
                                            }
                                        }
                                    }
                                    if (sniStatusMsg != null) {
                                        val isBlocked = sniStatusMsg == "BLOCKED"
                                        Text(
                                            text = if (isBlocked) {
                                                val isH3 = state.aetherSettings.masqueTransport != ir.pnifox.core.model.MasqueTransport.HTTP2
                                                if (isH3) {
                                                    tr(
                                                        "No clean H3 (QUIC) SNI responded — try HTTP/2 (TCP) or leave SNI blank.",
                                                        "هیچ SNI بازی روی H3 (QUIC) جواب نداد — HTTP/2 (TCP) را امتحان کنید یا SNI را خالی بگذارید.",
                                                    )
                                                } else {
                                                    tr(
                                                        "No clean H2 (TCP) SNI responded — try Fragment or leave SNI blank.",
                                                        "هیچ SNI بازی روی H2 (TCP) جواب نداد — تکه‌سازی TLS را بزنید یا SNI را خالی بگذارید.",
                                                    )
                                                }
                                            } else {
                                                tr("Best SNI applied: $sniStatusMsg", "بهترین SNI اعمال شد: $sniStatusMsg")
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (isBlocked) PnifoxSpatialTokens.Warning else PnifoxSpatialTokens.Success,
                                        )
                                    }
                                    if (sniResults.isNotEmpty()) {
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            items(sniResults) { item ->
                                                FilterChip(
                                                    selected = state.aetherSettings.sni.equals(item.sni, ignoreCase = true),
                                                    onClick = { viewModel.updateAether { it.copy(sni = item.sni) } },
                                                    label = {
                                                        val protoTag = if (item.transport == ir.pnifox.core.vpn.MasqueProbeTransport.HTTP3) "H3" else "H2"
                                                        val tag = when {
                                                            item.reachable -> "${item.sni} ✓ $protoTag ${item.latencyMs}ms"
                                                            item.connectStatusCode != null -> "${item.sni} ✕ CONNECT ${item.connectStatusCode}"
                                                            item.tlsOnlyReachable -> "${item.sni} ⚠ فقط TLS"
                                                            else -> "${item.sni} ✕"
                                                        }
                                                        Text(tag, style = MaterialTheme.typography.labelSmall)
                                                    },
                                                )
                                            }
                                        }
                                    }
                                    PnifoxSwitchRow(
                                        title = tr("Fragment ClientHello (--fragment)", "تکه‌سازی TLS (--fragment)"),
                                        checked = state.aetherSettings.fragmentEnabled,
                                        onCheckedChange = { c -> viewModel.updateAether { it.copy(fragmentEnabled = c) } },
                                    )
                                    if (state.aetherSettings.fragmentEnabled) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = state.aetherSettings.fragmentSizeBytes,
                                                onValueChange = { v ->
                                                    val filtered = v.filter { it.isDigit() || it == '-' }.take(7)
                                                    viewModel.updateAether { it.copy(fragmentSizeBytes = filtered) }
                                                },
                                                label = { Text("Size (8-16)") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                            )
                                            OutlinedTextField(
                                                value = state.aetherSettings.fragmentDelayMs,
                                                onValueChange = { v ->
                                                    val filtered = v.filter { it.isDigit() || it == '-' }.take(7)
                                                    viewModel.updateAether { it.copy(fragmentDelayMs = filtered) }
                                                },
                                                label = { Text("Delay ms") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                            )
                                        }
                                    }
                                    PnifoxSwitchRow(
                                        title = tr("ECH (Default Off)", "فعال‌سازی ECH (پیش‌فرض خاموش)"),
                                        checked = state.aetherSettings.echEnabled,
                                        onCheckedChange = { c -> viewModel.updateAether { it.copy(echEnabled = c) } },
                                    )
                                    if (state.aetherSettings.echEnabled) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedTextField(
                                                value = state.aetherSettings.echDns,
                                                onValueChange = { v -> viewModel.updateAether { it.copy(echDns = v) } },
                                                label = { Text("ECH DNS") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                            )
                                            OutlinedTextField(
                                                value = state.aetherSettings.echDomain,
                                                onValueChange = { v -> viewModel.updateAether { it.copy(echDomain = v) } },
                                                label = { Text("ECH Domain") },
                                                singleLine = true,
                                                modifier = Modifier.weight(1f),
                                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                            )
                                        }
                                        PnifoxSwitchRow(
                                            title = tr("Smart ECH Bootstrap", "دریافت هوشمند ECH"),
                                            checked = state.aetherSettings.smartEchBootstrap,
                                            onCheckedChange = { c -> viewModel.updateAether { it.copy(smartEchBootstrap = c) } },
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            OutlinedButton(
                                                onClick = viewModel::fetchEchConfigNow,
                                                enabled = !state.isFetchingEch,
                                                shape = RoundedCornerShape(10.dp),
                                            ) {
                                                Text(if (state.isFetchingEch) tr("Fetching...", "دریافت...") else tr("Fetch ECH", "دریافت ECH"))
                                            }
                                            if (state.aetherSettings.echBase64Override.isNotBlank()) {
                                                PnifoxBadgePill(
                                                    text = tr("ECH Ready ✓", "کلید آماده ✓"),
                                                    containerColor = Color(0xFF10B981).copy(alpha = 0.16f),
                                                    contentColor = Color(0xFF10B981),
                                                )
                                            }
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.padding(10.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                                Text("Command Preview", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                                OutlinedButton(onClick = { clipboard.setText(AnnotatedString(state.commandPreview)) }) {
                                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Copy")
                                                }
                                            }
                                            Text(
                                                text = state.commandPreview,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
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

    if (showRulesetsSheet) {
        val aetherActive = when (val ts = state.tunnelState) {
            is TunnelState.Connected -> ts.section == ActiveSectionEngine.AETHER
            is TunnelState.Connecting -> ts.section == ActiveSectionEngine.AETHER
            else -> false
        }
        RulesetsBottomSheet(
            appSettings = state.appSettings,
            onUpdateApp = viewModel::updateApp,
            isTunnelConnected = aetherActive,
            onApplyAndReconnect = { showRulesetsSheet = false; viewModel.reconnectAether() },
            onDismiss = { showRulesetsSheet = false },
        )
    }

    if (showRegionPicker) {
        RegionPickerSheet(
            selectedCode = state.aetherSettings.psiphonExitCountry,
            onSelect = { reg -> viewModel.selectRegion(reg.code) },
            onDismiss = { showRegionPicker = false },
            highlightPsiphonAvailability = true,
        )
    }

    if (showGuideSheet) {
        PnifoxUserGuideSheet(
            onDismiss = { showGuideSheet = false },
        )
    }

    if (showProtocolGuide) {
        ProtocolGuideDialog(
            onDismiss = { showProtocolGuide = false },
        )
    }
}

@Composable
private fun AetherTopBar(
    onOpenTelegram: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)),
            modifier = Modifier.size(38.dp),
        ) {
            Image(
                painter = painterResource(UiR.drawable.pnifox_makima_logo),
                contentDescription = "pnifox",
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "pnifox",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                text = tr("Smart Unblock", "ضدتحریم هوشمند"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
            )
        }
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier.clickable(onClick = onOpenTelegram),
        ) {
            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Telegram", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(tr("TG", "تلگرام"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onOpenGuide),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = "Usage Guide", modifier = Modifier.size(19.dp))
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onOpenLogs),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Code, contentDescription = "Logs", modifier = Modifier.size(19.dp))
            }
        }
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
            modifier = Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onOpenSettings),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Settings, contentDescription = "Settings", modifier = Modifier.size(19.dp))
            }
        }
    }
}
