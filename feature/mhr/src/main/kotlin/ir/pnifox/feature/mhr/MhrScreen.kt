package ir.pnifox.feature.mhr

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.MhrMode
import ir.pnifox.core.vpn.MhrConfigBuilder
import ir.pnifox.core.vpn.TelegramProxyToolkit
import ir.pnifox.core.model.TrafficFormatters
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.PnifoxSwitchRow
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.RulesetsBottomSheet
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MhrRoute(
    viewModel: MhrViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var scriptInput by remember { mutableStateOf("") }
    var customSniInput by remember { mutableStateOf("") }
    var expandSniPool by remember { mutableStateOf(false) }
    var expandAdvanced by remember { mutableStateOf(false) }
    var expandGuide by remember { mutableStateOf(state.settings.scriptIds.isEmpty()) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showRulesetsSheet by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var showCaInstallDialog by remember { mutableStateOf(false) }
    var caSavedPathNotice by remember { mutableStateOf<String?>(null) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startMhrAfterPermission()
        }
    }

    val mhrConnected = state.tunnelState is TunnelState.Connected &&
        (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.MHR
    val mhrConnecting = state.tunnelState is TunnelState.Connecting &&
        (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.MHR

    val onConnectMhr = {
        val active = mhrConnected || mhrConnecting
        if (!active && state.appSettings.connectionMode == ConnectionMode.VPN) {
            val perm = viewModel.prepareVpnIntent()
            if (perm != null) {
                val launched = runCatching { vpnPermissionLauncher.launch(perm) }.isSuccess
                if (!launched) viewModel.toggleMhrConnection()
            } else {
                viewModel.toggleMhrConnection()
            }
        } else {
            viewModel.toggleMhrConnection()
        }
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            // 1. Header Bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = tr("MasterHttpRelay", "رله هوشمند MHR"),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            PnifoxBadgePill(text = "v${state.mhrVersion}")
                        }
                        Text(
                            text = "mhrv-rs • Google Fronting & Apps Script",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { showImportDialog = true }) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = "Import mhrv-rs://")
                    }
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(viewModel.exportShareUri()))
                        },
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share mhrv-rs://")
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.clickable { showRulesetsSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shield, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Rules", "قوانین"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (!state.statusMessage.isNullOrBlank()) {
                item {
                    PnifoxCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentPadding = 12.dp,
                        modifier = Modifier.clickable { viewModel.dismissBanner() },
                    ) {
                        Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // 2. Hero Connection Card + Mode Switcher
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    FoxConnectionMascot(
                        tunnelState = state.tunnelState,
                        section = ActiveSectionEngine.MHR,
                        onSuggestionClick = { _ -> viewModel.autoDetectGoogleIp() },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isFa) state.settings.mode.labelFa else state.settings.mode.labelEn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "${state.settings.googleIp} • ${state.settings.frontDomain}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = tr(
                                    "Deployments: ${state.settings.scriptIds.size} • SNIs: ${state.settings.sniHosts.size}",
                                    "رله‌های فعال: ${state.settings.scriptIds.size} • pool SNI: ${state.settings.sniHosts.size}",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        PnifoxConnectButton(
                            isConnected = mhrConnected,
                            isConnecting = mhrConnecting,
                            onClick = onConnectMhr,
                            size = 76.dp,
                            contentDescription = "Connect MHR",
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = tr("Relay Operating Mode", "حالت عملکرد رله MHR"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MhrMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.settings.mode == mode,
                                onClick = { viewModel.setMode(mode) },
                                label = { Text(if (isFa) mode.labelFa else mode.labelEn) },
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (isFa) state.settings.mode.descFa else state.settings.mode.descEn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // 3. Shared Speed + Real Ping Telemetry Row
            item {
                val mhrConn = (state.tunnelState as? TunnelState.Connected)?.takeIf {
                    it.section == ActiveSectionEngine.MHR
                }
                TunnelTelemetryRow(
                    rxSpeedBps = state.rxSpeedBps,
                    txSpeedBps = state.txSpeedBps,
                    sessionRxBytes = state.sessionRxBytes,
                    sessionTxBytes = state.sessionTxBytes,
                    pingMs = mhrConn?.pingMs,
                    modeLabel = if (isFa) state.settings.mode.labelFa else state.settings.mode.labelEn,
                    isConnectedForSection = mhrConnected,
                    isTestingPing = state.isTestingPing,
                    onRetestPing = { viewModel.testActiveRealPing() },
                    exitIp = if (mhrConnected) mhrConn?.exitIp.orEmpty() else "",
                    exitLocation = if (mhrConnected) mhrConn?.exitLocation.orEmpty() else "",
                    networkChangeSummary = if (mhrConnected) mhrConn?.networkChangeSummary.orEmpty() else "",
                )
            }

            // 3a. Telegram & Local Proxy (SOCKS5 / HTTP) quick card
            item {
                val socksPort = state.localSocksPort.coerceIn(1024, 65535)
                val httpPort = state.settings.listenPort.coerceIn(1024, 65535)
                val socksAddr = "127.0.0.1:$socksPort"
                val httpAddr = "127.0.0.1:$httpPort"
                val tgSocksUri = TelegramProxyToolkit.buildTgSocksUri("127.0.0.1", socksPort)
                val copiedSocksMsg = tr("Copied SOCKS5: $socksAddr", "پروکسی SOCKS5 کپی شد: $socksAddr")
                val copiedHttpMsg = tr("Copied HTTP: $httpAddr", "پروکسی HTTP کپی شد: $httpAddr")
                val tgFallbackMsg = tr(
                    "Telegram not found — copied tg://socks link",
                    "تلگرام باز نشد — لینک tg://socks کپی شد",
                )
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Text(
                        text = tr("Telegram & Local Proxy", "پروکسی تلگرام و پورت محلی MHR"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "Connect MHR first, then set Telegram directly or copy the local IP and port.",
                            "بعد از اتصال MHR می‌توانید مستقیم روی تلگرام ست کنید یا آی‌پی و پورت محلی را کپی کنید.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            PnifoxBadgePill(text = "SOCKS5: $socksAddr")
                            if (state.settings.mode != MhrMode.TUNNEL) {
                                PnifoxBadgePill(text = "HTTP: $httpAddr")
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val launched = runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(tgSocksUri)))
                                }.isSuccess
                                if (!launched) {
                                    clipboard.setText(AnnotatedString(tgSocksUri))
                                    Toast.makeText(context, tgFallbackMsg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = tr("Set in Telegram", "ست مستقیم روی تلگرام"),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(socksAddr))
                                Toast.makeText(context, copiedSocksMsg, Toast.LENGTH_SHORT).show()
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = tr("Copy SOCKS5", "کپی SOCKS5"),
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (state.settings.mode != MhrMode.TUNNEL) {
                            OutlinedButton(
                                onClick = {
                                    clipboard.setText(AnnotatedString(httpAddr))
                                    Toast.makeText(context, copiedHttpMsg, Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = tr("Copy HTTP", "کپی HTTP"),
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            // 3b. Apps Script Quota Counter (visible when running in APPS_SCRIPT / FULL mode)
            if (mhrConnected && state.mhrStats != null) {
                val st = state.mhrStats!!
                val pct = (st.todayCalls.toDouble() / st.freeQuotaPerDay.coerceAtLeast(1L)) * 100.0
                item {
                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        Text(
                            text = tr("Apps Script Relay Usage Today", "مصرف امروز رله گوگل اسکریپت"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr("Requests:", "درخواست‌ها:"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "${st.todayCalls} / ${st.freeQuotaPerDay} (${String.format("%.1f", pct)}%)",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = tr("Relay Data:", "حجم مصرفی رله:"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = TrafficFormatters.formatBytes(st.todayBytes),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            // 4. Apps Script Relay Card
            if (state.settings.mode != MhrMode.DIRECT) {
                item { PnifoxSectionLabel(title = tr("Apps Script Relay", "تنظیمات رله گوگل اسکریپت")) }
                item {
                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    OutlinedTextField(
                                        value = scriptInput,
                                        onValueChange = { scriptInput = it },
                                        label = { Text(tr("Deployment URL(s) or Script ID(s)", "لینک / ID دیپلویمنت")) },
                                        placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                                        minLines = 2,
                                        maxLines = 4,
                                        modifier = Modifier.fillMaxWidth(),
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    if (viewModel.addScriptIds(scriptInput)) {
                                        scriptInput = ""
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("Add", "افزودن"))
                            }
                        }

                        if (state.settings.scriptIds.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                state.settings.scriptIds.forEachIndexed { idx, id ->
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "#${idx + 1} ${id.take(16)}...",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                Icons.Rounded.Close,
                                                contentDescription = "Remove",
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable { viewModel.removeScriptId(id) },
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = tr(
                                    "Multiple IDs rotate round-robin automatically. Need script.google.com access? Connect with Mode = Direct first!",
                                    "می‌توانید چند ID را هم‌زمان وارد کنید تا ترافیک بین آن‌ها تقسیم شود. برای ساخت اسکریپت، ابتدا با حالت «مستقیم» وصل شوید.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        if (state.settings.mode == MhrMode.TUNNEL) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = state.settings.tunnelAppKey,
                                    onValueChange = viewModel::setTunnelAppKey,
                                    label = { Text(tr("APP_KEY (Worker secret encryption key)", "کلید APP_KEY (رمز مشترک Worker)")) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                )
                            }
                            val derivedGateKey = remember(state.settings.tunnelAppKey) {
                                MhrConfigBuilder.deriveTunnelGateKey(state.settings.tunnelAppKey)
                            }
                            if (derivedGateKey.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF10B981).copy(alpha = 0.12f),
                                    border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = tr("GATE_KEY for Code.gs", "کلید GATE_KEY برای Code.gs"),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = Color(0xFF10B981),
                                            )
                                            Text(
                                                text = derivedGateKey,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.Bold,
                                                ),
                                            )
                                        }
                                        IconButton(onClick = { clipboard.setText(AnnotatedString(derivedGateKey)) }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy GATE_KEY", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = state.settings.tunnelDirectWorker,
                                    onValueChange = viewModel::setTunnelDirectWorker,
                                    label = { Text(tr("Direct Worker URL (optional)", "لینک مستقیم Worker (اختیاری)"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    supportingText = { Text(tr("Leave blank to route through Google Apps Script", "برای عبور از گوگل اسکریپت خالی بگذارید"), style = MaterialTheme.typography.labelSmall) },
                                    placeholder = { Text("https://mhr-tunnel-worker.<user>.workers.dev", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                )
                            }
                        } else {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = state.settings.authKey,
                                    onValueChange = viewModel::setAuthKey,
                                    label = { Text(tr("auth_key (Shared secret in Code.gs)", "کلید امنیتی (auth_key داخل اسکریپت)")) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                )
                            }
                        }
                    }
                }
            }

            // 5. Network & Edge IP Card + MITM Certificate Button
            item { PnifoxSectionLabel(title = tr("Google Fronting & Certificate", "آی‌پی گوگل و گواهی MITM")) }
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = state.settings.googleIp,
                                onValueChange = viewModel::setGoogleIp,
                                label = { Text("google_ip") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            )
                            OutlinedTextField(
                                value = state.settings.frontDomain,
                                onValueChange = viewModel::setFrontDomain,
                                label = { Text("front_domain") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = viewModel::autoDetectGoogleIp,
                            enabled = !state.isDetectingIp,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            if (state.isDetectingIp) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(
                                tr("Auto-detect IP", "تشخیص خودکار IP"),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }

                        Button(
                            onClick = { showCaInstallDialog = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(
                                if (state.caStatus.isTrustedInstalled) Icons.Rounded.VerifiedUser else Icons.Rounded.LockOpen,
                                null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                if (state.caStatus.isTrustedInstalled) tr("CA Trusted ✓", "گواهی نصب است ✓")
                                else tr("MITM CA Cert", "نصب گواهی CA"),
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }

            // 6. Collapsible SNI Pool + Real Native Probe Tester
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { expandSniPool = !expandSniPool },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("SNI Rotation Pool & Native Tester", "لیست SNI و تست پینگ بومی"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr("${state.settings.sniHosts.size} SNIs configured", "${state.settings.sniHosts.size} دامنه SNI در صف چرخش"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(if (expandSniPool) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandSniPool) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                Button(
                                    onClick = viewModel::testAllSnis,
                                    enabled = !state.isTestingSnis,
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (state.isTestingSnis) tr("Testing...", "در حال تست...") else tr("Test All SNIs", "تست همه SNIها"))
                                }
                                OutlinedButton(onClick = viewModel::resetSniPool, shape = RoundedCornerShape(10.dp)) {
                                    Text(tr("Reset Pool", "بازنشانی"))
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = customSniInput,
                                    onValueChange = { customSniInput = it },
                                    label = { Text(tr("Add Custom SNI", "افزودن SNI دلخواه")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                )
                                IconButton(
                                    onClick = {
                                        viewModel.addSniHost(customSniInput)
                                        customSniInput = ""
                                    },
                                ) { Icon(Icons.Rounded.Add, null) }
                            }
                            state.settings.sniHosts.forEach { sni ->
                                val res = state.sniResults[sni]
                                val testingThis = state.testingSniHost == sni
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = sni,
                                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (res != null) {
                                                Spacer(Modifier.width(6.dp))
                                                PnifoxBadgePill(
                                                    text = if (res.ok) "${res.latencyMs}ms" else "Fail",
                                                    containerColor = if (res.ok) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                                                    contentColor = if (res.ok) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.End,
                                        ) {
                                            TextButton(onClick = { viewModel.setFrontDomain(sni) }) {
                                                Text(tr("Use", "انتخاب"), style = MaterialTheme.typography.labelSmall)
                                            }
                                            IconButton(onClick = { viewModel.testSingleSni(sni) }, enabled = state.testingSniHost == null) {
                                                if (testingThis) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                                else Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp))
                                            }
                                            IconButton(onClick = { viewModel.removeSniHost(sni) }) {
                                                Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 7. Advanced Settings Accordion
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { expandAdvanced = !expandAdvanced },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = tr("Advanced MHR Parameters", "تنظیمات پیشرفته رله"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(if (expandAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandAdvanced) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 8.dp)) {
                            Text(
                                text = tr("Parallel Relay Concurrency: ${state.settings.parallelRelay}", "تعداد کانال هم‌زمان رله: ${state.settings.parallelRelay}"),
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Slider(
                                value = state.settings.parallelRelay.toFloat(),
                                onValueChange = { v -> viewModel.updateMhr { it.copy(parallelRelay = v.toInt().coerceIn(1, 8)) } },
                                valueRange = 1f..8f,
                                steps = 6,
                            )
                            PnifoxSwitchRow(title = tr("Verify Upstream SSL", "بررسی گواهی SSL مقصد"), checked = state.settings.verifySsl, onCheckedChange = { c -> viewModel.updateMhr { it.copy(verifySsl = c) } })
                            PnifoxSwitchRow(title = tr("Force HTTP/1.1 (Disable H2)", "اجبار به HTTP/1.1"), checked = state.settings.forceHttp1, onCheckedChange = { c -> viewModel.updateMhr { it.copy(forceHttp1 = c) } })
                            PnifoxSwitchRow(title = tr("Block QUIC (UDP/443)", "مسدودسازی QUIC برای پایداری"), checked = state.settings.blockQuic, onCheckedChange = { c -> viewModel.updateMhr { it.copy(blockQuic = c) } })
                            PnifoxSwitchRow(title = tr("Block STUN / WebRTC Leaks", "مسدودسازی STUN"), checked = state.settings.blockStun, onCheckedChange = { c -> viewModel.updateMhr { it.copy(blockStun = c) } })
                            PnifoxSwitchRow(title = tr("Tunnel DoH Requests", "تونل درخواست‌های DoH"), checked = state.settings.tunnelDoh, onCheckedChange = { c -> viewModel.updateMhr { it.copy(tunnelDoh = c) } })
                            PnifoxSwitchRow(title = tr("Block Direct DoH", "بلاک DoH پیش‌فرض مرورگرها"), checked = state.settings.blockDoh, onCheckedChange = { c -> viewModel.updateMhr { it.copy(blockDoh = c) } })
                            PnifoxSwitchRow(title = tr("Route YouTube via Relay", "عبور یوتیوب از رله اسکریپت"), checked = state.settings.youtubeViaRelay, onCheckedChange = { c -> viewModel.updateMhr { it.copy(youtubeViaRelay = c) } })
                            OutlinedTextField(
                                value = state.settings.upstreamSocks5,
                                onValueChange = { v -> viewModel.updateMhr { it.copy(upstreamSocks5 = v) } },
                                label = { Text("Upstream SOCKS5 (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                            )
                        }
                    }
                }
            }

            // 8. Complete Beginner Guide & Script Copy Box (Separated: Without Cloudflare vs Optional Cloudflare MHR-Tunnel)
            item {
                var guideTabCloudflare by remember(state.settings.mode) {
                    mutableStateOf(state.settings.mode == MhrMode.TUNNEL)
                }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { expandGuide = !expandGuide },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr(
                                    "MHR Setup Guide (Without Cloudflare • Optional Cloudflare)",
                                    "راهنمای راه‌اندازی MHR (بدون کلادفلر و با کلادفلر)",
                                ),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr(
                                    "No Cloudflare account required! Use Google-only for fast setup, or add Cloudflare as an optional pro upgrade.",
                                    "ساخت اکانت کلادفلر اجباری نیست! فقط با گوگل سریع وصل شوید، یا از آپشن اختیاری کلادفلر برای تانل کامل استفاده کنید.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(if (expandGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandGuide) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                            var lastCopyNotice by remember { mutableStateOf("") }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                FilterChip(
                                    selected = !guideTabCloudflare,
                                    onClick = { guideTabCloudflare = false },
                                    modifier = Modifier.weight(1f),
                                    label = {
                                        Text(
                                            tr("Without Cloudflare (Easy)", "بدون کلادفلر (ساده)"),
                                        )
                                    },
                                )
                                FilterChip(
                                    selected = guideTabCloudflare,
                                    onClick = { guideTabCloudflare = true },
                                    modifier = Modifier.weight(1f),
                                    label = {
                                        Text(
                                            tr("With Cloudflare (Optional)", "با کلادفلر (آپشن پیشرفته)"),
                                        )
                                    },
                                )
                            }
                            if (guideTabCloudflare) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = tr(
                                            "Optional Pro Mode (MHR-Tunnel): Zero CA cert, full E2E encrypted tunnel for Telegram, WhatsApp & all apps. No manual folder or config editing needed!",
                                            "آپشن اختیاری (MHR-Tunnel): بدون گواهی CA و تانل کامل برای تلگرام و همه برنامه‌ها — همه فایل‌ها و کلیدها خودکار آماده می‌شن!",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                                val tunnelSteps = if (isFa) {
                                    listOf(
                                        "۱. دکمه «ذخیره بسته آماده کلادفلر (ZIP)» رو بزن تا کل فایل‌ها با کلید APP_KEY اختصاصی شما توی Downloads ذخیره بشه (روی کامپیوتر بازش کن و فقط روی DEPLOY.bat دابل‌کلیک کن تا لینک workers.dev بهت بده).",
                                        "۲. لینک workers.dev رو بالا توی Worker URL بذار و دکمه «کپی کد آماده Code.gs» رو بزن (لینک و کلیدت خودکار داخل کد ست می‌شه).",
                                        "۳. دکمه «ساخت اسکریپت گوگل» رو بزن ← کد قبلی رو پاک کن و Paste کن ← Deploy ← New deployment ← Web app ← روی Anyone بذار ← لینک /exec رو بالا وارد کن و وصل شو!",
                                    )
                                } else {
                                    listOf(
                                        "1. Tap 'Save Ready Cloudflare ZIP' — PNIFOX packages everything with your APP_KEY into Downloads (unzip on PC and double-click DEPLOY.bat to get your workers.dev URL).",
                                        "2. Paste your workers.dev URL in Direct Worker URL above, then tap 'Copy Ready Code.gs' (your URL & key are embedded automatically).",
                                        "3. Tap 'New Google Script' -> Paste -> Deploy -> New deployment -> Web app (Anyone) -> paste the /exec URL above and tap Connect!",
                                    )
                                }
                                tunnelSteps.forEach { step ->
                                    Text(step, style = MaterialTheme.typography.bodySmall)
                                }
                                if (lastCopyNotice.isNotBlank()) {
                                    Text(
                                        text = lastCopyNotice,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF10B981),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Button(
                                    onClick = {
                                        viewModel.exportReadyMhrWorkerZipAsync(context) { res ->
                                            res.onSuccess { savedPath ->
                                                lastCopyNotice = if (isFa) {
                                                    "✓ بسته آماده ذخیره شد: $savedPath (فقط بازش کن و DEPLOY.bat رو بزن)"
                                                } else {
                                                    "✓ Saved ready bundle: $savedPath (unzip & run DEPLOY.bat)"
                                                }
                                            }.onFailure { ex ->
                                                lastCopyNotice = if (isFa) "خطا در ذخیره ZIP: ${ex.message}" else "ZIP export failed: ${ex.message}"
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        tr("Save Ready Cloudflare ZIP (1-Tap)", "ذخیره بسته آماده کلادفلر (ZIP)"),
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.generateAndPrepareTunnelCodeGsAsync { appKey, gateKey, code ->
                                            clipboard.setText(AnnotatedString(code))
                                            lastCopyNotice = if (isFa) {
                                                "✓ کد آماده Code.gs کپی شد! (GATE_KEY=$gateKey)"
                                            } else {
                                                "✓ Copied ready Code.gs (GATE_KEY=$gateKey, APP_KEY=$appKey)"
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        tr("Copy Ready Code.gs (Auto Keys)", "کپی کد آماده Code.gs (با کلید خودکار)"),
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    androidx.compose.material3.FilledTonalButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    android.content.Intent(
                                                        android.content.Intent.ACTION_VIEW,
                                                        android.net.Uri.parse("https://script.google.com/home/projects/create"),
                                                    )
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(
                                            tr("New Google Script", "ساخت اسکریپت گوگل"),
                                        )
                                    }
                                    androidx.compose.material3.FilledTonalButton(
                                        onClick = {
                                            runCatching {
                                                context.startActivity(
                                                    android.content.Intent(
                                                        android.content.Intent.ACTION_VIEW,
                                                        android.net.Uri.parse("https://dash.cloudflare.com/"),
                                                    )
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(
                                            tr("Cloudflare Dash", "داشبورد کلادفلر"),
                                        )
                                    }
                                }
                            } else {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFF10B981).copy(alpha = 0.09f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = tr(
                                            "Simple & Free (No Cloudflare Needed): Ready in 2 minutes with Gmail only — or use Direct mode with zero scripts!",
                                            "ساده و رایگان (بدون کلادفلر): فقط با جیمیل در ۲ دقیقه وصل شو — در حالت مستقیم حتی اسکریپت هم لازم نیست!",
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                                val steps = if (isFa) {
                                    listOf(
                                        "۱. دکمه «کپی کد آماده Code.gs» زیر رو بزن تا کلید امن خودکار داخل کد و برنامه ست بشه (برای حالت بدون گواهی CA از CodeFull.gs استفاده کن).",
                                        "۲. دکمه «ساخت اسکریپت گوگل» رو بزن ← کد قبلی رو پاک کن و Paste کن ← Deploy ← New deployment ← Web app ← روی Anyone بذار ← Deploy (اگه اجازه خواست: Authorize ← Advanced ← Allow).",
                                        "۳. لینک /exec رو بالا وارد کن (فقط در حالت MITM یک‌بار گواهی CA رو نصب کن) و دکمه اتصال رو بزن!",
                                    )
                                } else {
                                    listOf(
                                        "1. Tap 'Copy Ready Code.gs' below — your random AUTH_KEY is embedded & saved automatically (use CodeFull.gs for Full Tunnel without CA cert).",
                                        "2. Tap 'New Google Script' -> clear existing code -> Paste -> Deploy -> New deployment -> Web app (Who has access: Anyone) -> Authorize (Advanced -> Allow).",
                                        "3. Paste the /exec URL above (install CA cert once for MITM only) and tap Connect!",
                                    )
                                }
                                steps.forEach { step ->
                                    Text(step, style = MaterialTheme.typography.bodySmall)
                                }
                                if (lastCopyNotice.isNotBlank()) {
                                    Text(
                                        text = lastCopyNotice,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF10B981),
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Button(
                                    onClick = {
                                        viewModel.generateAndPrepareCodeGsAsync(fullTunnel = false) { k, code ->
                                            lastCopyNotice = if (isFa) "✓ کد آماده با کلید رندوم کپی و ذخیره شد: $k" else "✓ Ready Code.gs copied & saved: $k"
                                            clipboard.setText(AnnotatedString(code))
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        tr("Copy Ready Code.gs", "کپی کد آماده Code.gs"),
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.generateAndPrepareCodeGsAsync(fullTunnel = true) { k, code ->
                                                lastCopyNotice = if (isFa) "✓ CodeFull.gs با کلید رندوم کپی شد: $k" else "✓ Ready CodeFull.gs copied: $k"
                                                clipboard.setText(AnnotatedString(code))
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            tr("CodeFull.gs", "CodeFull.gs"),
                                        )
                                    }
                                    androidx.compose.material3.FilledTonalButton(
                                        onClick = {
                                            runCatching {
                                                val intent = android.content.Intent(
                                                    android.content.Intent.ACTION_VIEW,
                                                    android.net.Uri.parse("https://script.google.com/home/projects/create"),
                                                )
                                                context.startActivity(intent)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(
                                            tr("New Google Script", "ساخت اسکریپت گوگل"),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 8b. Which Apps Work with MHR & How to Connect Them
            item {
                var expandedMhrApps by remember { mutableStateOf(false) }
                val httpPort = state.settings.listenPort.coerceIn(1024, 65535)
                val socksPort = state.localSocksPort.coerceIn(1024, 65535)
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedMhrApps = !expandedMhrApps },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("How to Connect Apps to MHR", "کدام اپ‌ها و چطور به MHR وصل شوند؟"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr("Telegram (SOCKS5 :$socksPort), Browsers (HTTP :$httpPort) & System VPN", "تلگرام (SOCKS5 :$socksPort)، مرورگرها (HTTP :$httpPort) و حالت VPN سیستم"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { expandedMhrApps = !expandedMhrApps }) {
                            Text(if (expandedMhrApps) tr("Hide", "بستن") else tr("Guide", "راهنما"))
                        }
                    }
                    if (expandedMhrApps) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tr(
                                "• System VPN Mode (Automatic): Turn ON VPN mode in pnifox — browsers and standard apps route through MHR automatically (in Apps Script MITM mode, install the CA certificate first; in Direct or Full Tunnel mode, no CA cert is needed).\n\n" +
                                    "• Telegram (Direct Proxy — works even without System VPN):\n" +
                                    "  Settings -> Data and Storage -> Proxy Settings -> Add Proxy -> SOCKS5 -> Server: 127.0.0.1 , Port: $socksPort\n\n" +
                                    "• Browsers (Firefox / Kiwi / Chrome on PC) & Download Managers:\n" +
                                    "  Set Manual HTTP Proxy to 127.0.0.1 , Port: $httpPort\n\n" +
                                    "• What MHR is best for: Web browsing, Telegram, messaging, and bypassing strict firewalls when normal VPNs fail. (Not designed for UDP online gaming.)",
                                "• حالت VPN کل سیستم (خودکار): اگر pnifox در حالت VPN وصل باشد، مرورگرها و اپ‌های معمولی خودکار از MHR رد می‌شوند (در حالت Apps Script MITM ابتدا گواهی CA را نصب کنید؛ حالت Direct و Full Tunnel نیاز به گواهی ندارند).\n\n" +
                                    "• اتصال مستقیم تلگرام (حتی بدون VPN سیستم و برای اپ‌هایی که Pinning دارند):\n" +
                                    "  Settings -> Data & Storage -> Proxy Settings -> Add Proxy -> SOCKS5 -> سرور: 127.0.0.1 و پورت: $socksPort\n\n" +
                                    "• مرورگرها (فایرفاکس، کروم) و کلاینت‌های پراکسی / دانلود منیجر:\n" +
                                    "  تنظیم HTTP Proxy روی آدرس 127.0.0.1 و پورت $httpPort\n\n" +
                                    "• ویژگی و کاربرد MHR: عبور از فایروال‌های بسیار سخت برای وب‌گردی و تلگرام وقتی بقیه روش‌ها قطع می‌شوند (برای بازی‌های UDP طراحی نشده است).",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // 9. Shared Live Log Panel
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
        RulesetsBottomSheet(
            appSettings = state.appSettings,
            onUpdateApp = viewModel::updateApp,
            isTunnelConnected = mhrConnected || mhrConnecting,
            onApplyAndReconnect = { showRulesetsSheet = false; viewModel.reconnectMhr() },
            onDismiss = { showRulesetsSheet = false },
        )
    }

    if (showImportDialog) {
        var rawShare by remember {
            val clip = clipboard.getText()?.text.orEmpty().trim()
            mutableStateOf(if (clip.startsWith("mhrv-rs://", ignoreCase = true)) clip else "")
        }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(tr("Import mhrv-rs:// Config", "ورود کانفیگ mhrv-rs://")) },
            text = {
                OutlinedTextField(
                    value = rawShare,
                    onValueChange = { rawShare = it },
                    label = { Text("mhrv-rs://...") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.importShareUri(rawShare); showImportDialog = false }) {
                    Text(tr("Import", "ورود"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text(tr("Cancel", "انصراف")) }
            },
        )
    }

    if (showCaInstallDialog) {
        AlertDialog(
            onDismissRequest = { showCaInstallDialog = false },
            title = { Text(tr("MITM CA Certificate Setup", "نصب گواهی امنیتی MITM CA")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                    PnifoxBadgePill(
                        text = if (state.caStatus.isTrustedInstalled) tr("Status: Installed & Trusted ✓", "وضعیت: نصب و تایید شده ✓")
                        else tr("Status: Not Installed Yet", "وضعیت: هنوز نصب نشده"),
                        containerColor = if (state.caStatus.isTrustedInstalled) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (state.caStatus.isTrustedInstalled) Color(0xFF10B981) else MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    state.caStatus.subjectCn?.let { cn ->
                        Text("CN: $cn", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                    state.caStatus.fingerprintHex?.let { fp ->
                        Text(
                            text = "SHA-256: $fp",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!caSavedPathNotice.isNullOrBlank()) {
                        Text(
                            text = tr("Saved to: $caSavedPathNotice", "مسیر فایل ذخیره شده: $caSavedPathNotice"),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF10B981),
                        )
                    }
                    Text(
                        text = tr(
                            "Android 11+ requires installing CA certificates from System Settings:\n1) Tap 'Export & Open Settings' below.\n2) In Settings search bar type: CA certificate.\n3) Tap 'CA certificate' -> 'Install anyway' -> pick pnifox-mhr-ca.crt from Downloads.\n4) Return and tap Refresh.",
                            "در اندروید ۱۱ و بالاتر، گواهی باید از تنظیمات گوشی نصب شود:\n۱) دکمه «ذخیره و باز کردن تنظیمات» زیر را بزنید.\n۲) در نوار جستجوی تنظیمات عبارت CA certificate را تایپ کنید.\n۳) گزینه CA certificate را بزنید <- Install anyway <- فایل pnifox-mhr-ca.crt را از پوشه Downloads انتخاب کنید.\n۴) برگردید و بررسی وضعیت را بزنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.exportCaAndGetSettingsIntent { intent, st ->
                            caSavedPathNotice = st.savedLocationLabel
                            runCatching { context.startActivity(intent) }
                        }
                    },
                ) {
                    Icon(Icons.Rounded.Settings, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Export & Open Settings", "ذخیره و باز کردن تنظیمات"))
                }
            },
            dismissButton = {
                Row {
                    IconButton(onClick = viewModel::refreshCaStatus) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-check")
                    }
                    TextButton(onClick = { showCaInstallDialog = false }) { Text(tr("Close", "بستن")) }
                }
            },
        )
    }
}
