package ir.pnifox.feature.home

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.GamingGuideCatalog
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.LiveActivityLogPanel
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.PnifoxDropdownField
import ir.pnifox.core.ui.PnifoxInfoPopupButton
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.PnifoxSwitchRow
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GamingRoute(
    onNavigateSection: (ActiveSectionEngine) -> Unit,
    onNavigateServers: () -> Unit,
    onNavigateSettings: () -> Unit,
    onOpenTelegram: () -> Unit,
    viewModel: GamingViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    var showLogsSheet by remember { mutableStateOf(false) }

    val vpnLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            viewModel.startGamingAfterPermission()
        }
    }

    val onConnectGaming = {
        val active = (state.tunnelState is TunnelState.Connected && (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.GAMING) ||
            (state.tunnelState is TunnelState.Connecting && (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.GAMING)
        if (!active && state.appSettings.connectionMode == ConnectionMode.VPN) {
            val perm = viewModel.prepareVpnIntent()
            if (perm != null) {
                val launched = runCatching { vpnLauncher.launch(perm) }.isSuccess
                if (!launched) viewModel.toggleGamingConnection()
            } else {
                viewModel.toggleGamingConnection()
            }
        } else {
            viewModel.toggleGamingConnection()
        }
    }

    val gamingConnected = state.tunnelState is TunnelState.Connected &&
        (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.GAMING
    val gamingConnecting = state.tunnelState is TunnelState.Connecting &&
        (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.GAMING

    val gameDnsPresets = remember { IranPresetsCatalog.gameDnsPresets }
    val cleanSelectedDns = IranPresetsCatalog.sanitizeGamingDnsIp(state.gaming.selectedDnsIp)
    val selectedDnsPreset = gameDnsPresets.firstOrNull {
        IranPresetsCatalog.extractDnsHostOrIp(it.address) == cleanSelectedDns
    }

    val gamingMethodsHelp = remember(isFa) {
        GamingMode.entries.joinToString("\n\n") { gm ->
            "• ${if (isFa) gm.titleFa else gm.titleEn}\n${if (isFa) gm.subtitleFa else gm.subtitleEn}"
        }
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            // Top bar with corner Telegram button
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.SportsEsports, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = tr("Gaming", "گیمینگ"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.clickable(onClick = onOpenTelegram),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("TG", "تلگرام"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(onClick = { showLogsSheet = true }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Code, contentDescription = "Logs")
                    }
                    IconButton(onClick = onNavigateSettings, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                    }
                }
            }

            // Connect Hero
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    FoxConnectionMascot(
                        tunnelState = state.tunnelState,
                        section = ActiveSectionEngine.GAMING,
                        onSuggestionClick = { showLogsSheet = true },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isFa) state.gaming.mode.titleFa else state.gaming.mode.titleEn,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (state.gaming.mode == GamingMode.CUSTOM_SERVER) {
                                Text(
                                    text = state.activeProfile?.let { prof ->
                                        val formattedHost = if (prof.address.contains(':') && !prof.address.startsWith("[")) {
                                            "[${prof.address}]"
                                        } else {
                                            prof.address
                                        }
                                        "${prof.name} ($formattedHost:${prof.port})"
                                    } ?: tr("Pick a server in Servers tab", "یک سرور در تب سرورها انتخاب کنید"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        PnifoxConnectButton(
                            isConnected = gamingConnected,
                            isConnecting = gamingConnecting,
                            onClick = onConnectGaming,
                        )
                    }
                }
            }

            // Telemetry + Connected IP & Active Network Changes
            item {
                val gConnected = state.tunnelState as? TunnelState.Connected
                TunnelTelemetryRow(
                    rxSpeedBps = if (gamingConnected) state.rxSpeedBps else 0L,
                    txSpeedBps = if (gamingConnected) state.txSpeedBps else 0L,
                    sessionRxBytes = if (gamingConnected) state.sessionRxBytes else 0L,
                    sessionTxBytes = if (gamingConnected) state.sessionTxBytes else 0L,
                    pingMs = if (gamingConnected) gConnected?.pingMs else null,
                    modeLabel = if (isFa) state.appSettings.connectionMode.labelFa else state.appSettings.connectionMode.labelEn,
                    isConnectedForSection = gamingConnected,
                    isTestingPing = state.isTestingActivePing,
                    onRetestPing = viewModel::testActivePing,
                    exitIp = if (gamingConnected) gConnected?.exitIp.orEmpty() else "",
                    exitLocation = if (gamingConnected) gConnected?.exitLocation.orEmpty() else "",
                    networkChangeSummary = if (gamingConnected) gConnected?.networkChangeSummary.orEmpty() else "",
                )
            }

            // Live Activity Logs
            item {
                LiveActivityLogPanel(
                    tunnelState = state.tunnelState,
                    section = ActiveSectionEngine.GAMING,
                    logs = state.logs,
                    onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
                    onExpandAll = { showLogsSheet = true },
                    cardPadding = metrics.cardPadding,
                )
            }

            // Step-by-Step Gaming User Guide
            item {
                var showStepGuide by remember { mutableStateOf(true) }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showStepGuide = !showStepGuide },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Honest Gaming & DNS Guide + FAQ", "راهنمای صادقانه گیمینگ و DNS + سوالات پرتکرار"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = tr("What DNS really does (and doesn't do), every tool explained + FAQ", "واقعیت DNS و پینگ، توضیح تک‌تک ابزارها با مثال واقعی + پرسش و پاسخ"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        TextButton(onClick = { showStepGuide = !showStepGuide }) {
                            Text(if (showStepGuide) tr("Hide", "بستن") else tr("Show Steps", "نمایش مراحل"))
                        }
                    }
                    if (showStepGuide) {
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            GamingGuideCatalog.steps.forEach { step ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top,
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        ) {
                                            Text(
                                                text = step.stepNumber.toString(),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = if (isFa) step.titleFa else step.titleEn,
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Text(
                                                text = if (isFa) step.bodyFa else step.bodyEn,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Compact Gaming Method & DNS Selectors
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        PnifoxSectionLabel(
                            title = tr("Gaming Method & DNS", "روش اتصال گیم و DNS"),
                            modifier = Modifier.weight(1f),
                        )
                        PnifoxInfoPopupButton(
                            title = tr("Gaming Methods", "توضیحات روش‌های گیمینگ"),
                            body = gamingMethodsHelp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    PnifoxDropdownField(
                        label = tr("Method", "روش"),
                        selectedText = if (isFa) state.gaming.mode.titleFa else state.gaming.mode.titleEn,
                        options = GamingMode.entries,
                        selectedItem = state.gaming.mode,
                        optionLabel = { gm -> if (isFa) gm.titleFa else gm.titleEn },
                        onSelect = { gm ->
                            viewModel.updateGaming { it.copy(mode = gm) }
                            if (gm == GamingMode.CUSTOM_SERVER && state.activeProfile == null) {
                                onNavigateServers()
                            }
                        },
                        icon = Icons.Rounded.SportsEsports,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        PnifoxDropdownField(
                            label = "DNS",
                            selectedText = selectedDnsPreset?.let { preset ->
                                val ip = IranPresetsCatalog.extractDnsHostOrIp(preset.address)
                                val pStr = if (state.dnsPingMap.containsKey(ip)) {
                                    state.dnsPingMap[ip]?.let { " (${it}ms)" } ?: " (✗)"
                                } else ""
                                "${if (isFa) preset.titleFa else preset.titleEn}$pStr"
                            } ?: cleanSelectedDns,
                            options = gameDnsPresets,
                            selectedItem = selectedDnsPreset,
                            optionLabel = { preset ->
                                val ip = IranPresetsCatalog.extractDnsHostOrIp(preset.address)
                                val pStr = if (state.dnsPingMap.containsKey(ip)) {
                                    state.dnsPingMap[ip]?.let { " • ${it}ms" } ?: " • ✗"
                                } else ""
                                "${if (isFa) preset.titleFa else preset.titleEn}$pStr"
                            },
                            onSelect = { preset ->
                                val ip = IranPresetsCatalog.sanitizeGamingDnsIp(preset.address)
                                viewModel.updateGaming { it.copy(selectedDnsIp = ip) }
                            },
                            icon = Icons.Rounded.Dns,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = viewModel::testGamingDnsPings,
                            enabled = !state.isTestingDnsPing,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (state.isTestingDnsPing) "..." else tr("Ping", "پینگ"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    var customGameDnsInput by remember { mutableStateOf(cleanSelectedDns) }
                    androidx.compose.runtime.LaunchedEffect(cleanSelectedDns) {
                        if (IranPresetsCatalog.extractDnsHostOrIp(customGameDnsInput) != cleanSelectedDns) {
                            customGameDnsInput = cleanSelectedDns
                        }
                    }
                    OutlinedTextField(
                        value = customGameDnsInput,
                        onValueChange = { raw ->
                            customGameDnsInput = raw
                            val host = IranPresetsCatalog.extractDnsHostOrIp(raw)
                            if (IranPresetsCatalog.isValidIpv4(host)) {
                                viewModel.updateGaming { it.copy(selectedDnsIp = host) }
                            }
                        },
                        label = { Text(tr("Custom Gaming DNS IP (Auto Secondary Failover)", "آی‌پی DNS دلخواه گیم (پشتیبان دوم خودکار)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                }
            }

            // Tuning & Local Desync Fragment slider
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSectionLabel(title = tr("Gaming Tuning", "تنظیمات گیمینگ"))
                    Spacer(Modifier.height(6.dp))
                    if (state.gaming.mode == GamingMode.LOCAL_DPI_DESYNC) {
                        Text(
                            text = tr("TLS Fragment Chunk Size: ${state.gaming.desyncChunkLen} bytes", "اندازه تکه‌سازی TLS: ${state.gaming.desyncChunkLen} بایت"),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Slider(
                            value = state.gaming.desyncChunkLen.toFloat(),
                            onValueChange = { v -> viewModel.updateGaming { it.copy(desyncChunkLen = v.toInt().coerceIn(2, 16)) } },
                            valueRange = 2f..16f,
                            steps = 13,
                        )
                    }
                    PnifoxSwitchRow(
                        title = tr("Bypass Iranian Game Servers", "عبور مستقیم سرورهای گیم داخلی"),
                        checked = state.gaming.bypassIranGameTraffic,
                        onCheckedChange = { c -> viewModel.updateGaming { it.copy(bypassIranGameTraffic = c) } },
                    )
                    PnifoxSwitchRow(
                        title = tr("DNS Spy & Hijack Guard", "محافظ ضدجعل DNS حین بازی"),
                        checked = state.gaming.enableDnsSpyOptimizer,
                        onCheckedChange = { c -> viewModel.updateGaming { it.copy(enableDnsSpyOptimizer = c) } },
                    )
                    PnifoxSwitchRow(
                        title = tr("Private DNS (No IP Registration)", "استفاده از DNS پرایوت بدون ثبت IP"),
                        checked = state.gaming.usePrivateDnsNoReg,
                        onCheckedChange = { c -> viewModel.updateGaming { it.copy(usePrivateDnsNoReg = c) } },
                    )
                }
            }

            // WhiteGame-inspired DNS Spy Optimizer, Auto Best DNS, Region Pings & Custom IP Checker
            item {
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val connectedTunnel = state.tunnelState as? TunnelState.Connected
                var customGameHost by remember { mutableStateOf("") }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSectionLabel(
                        title = tr("pnifox Gaming Diagnostics (DNS Spy & Lobby/Region Check — Not Match Ping)", "تست و تشخیص گیمینگ pnifox (DNS Spy و تست لاگین/لابی — نه پینگ وسط مچ)"),
                        trailing = {
                            PnifoxInfoPopupButton(
                                title = tr("How to Use Game Optimizer", "راهنمای استفاده از بهینه‌ساز بازی"),
                                body = tr(
                                    "1. 'DNS Spy' checks UDP/53, DoH, ISP DNS poisoning, and whether a DNS actually unlocks sanctions.\n2. 'Auto Best DNS' picks the fastest clean Anti-Sanction DNS (remember: DNS unlocks login/lobby sanctions, it does NOT lower in-match ping).\n3. 'Test Games & Regions' checks login/lobby reachability & TCP RTT + Jitter — it is NOT live in-match UDP ping.\n4. 'NAT Type (STUN)' tests whether your line is healthy for P2P lobbies and in-game voice chat.",
                                    "۱. «اسکن DNS Spy» سلامت UDP/53، DoH، جعل DNS اپراتور و باز شدن واقعی تحریم را بررسی می‌کند.\n۲. «بهترین DNS خودکار» سریع‌ترین DNS ضدتحریم سالم را انتخاب می‌کند (یادآوری صادقانه: DNS برای رفع تحریم لاگین/لابی است و پینگ وسط مچ را کم نمی‌کند).\n۳. «تست بازی‌ها و سرورها» فقط دسترس‌پذیری و تاخیر TCP سرورهای لاگین/لابی را می‌سنجد و تست پینگ وسط مچ واقعی نیست!\n۴. «تست NAT Type» وضعیت نت شما برای پارتی و ویس‌چت را نشان می‌دهد.",
                                ),
                            )
                        },
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when {
                            connectedTunnel != null && !state.isDnsOnlyActive -> tr(
                                "Active Route: Through ${connectedTunnel.section.titleEn} Tunnel (SOCKS5 :${connectedTunnel.localSocksPort})",
                                "مسیر تست فعلی: از داخل تونل ${connectedTunnel.section.titleFa} (پورت :${connectedTunnel.localSocksPort})",
                            )
                            state.isDnsOnlyActive -> tr(
                                "Active Route: Anti-Sanction DNS Mode ($cleanSelectedDns) — Direct Low-Ping",
                                "مسیر تست فعلی: حالت DNS ضدتحریم ($cleanSelectedDns) — مستقیم بدون افت پینگ",
                            )
                            else -> tr(
                                "Active Route: Direct via Gaming DNS ($cleanSelectedDns)",
                                "مسیر تست فعلی: مستقیم با DNS گیم ($cleanSelectedDns)",
                            )
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (connectedTunnel != null) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = viewModel::runDnsSpyOptimizer,
                            enabled = !state.isRunningDnsSpy && !state.isAutoOptimizingDns,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (state.isRunningDnsSpy) tr("Scanning...", "در حال اسکن...") else tr("DNS Spy", "اسکن DNS Spy"),
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        OutlinedButton(
                            onClick = viewModel::autoPickBestGamingDns,
                            enabled = !state.isAutoOptimizingDns && !state.isRunningDnsSpy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (state.isAutoOptimizingDns) {
                                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(4.dp))
                            }
                            Text(
                                text = if (state.isAutoOptimizingDns) tr("Picking...", "در حال انتخاب...") else tr("Auto Best DNS", "بهترین DNS خودکار"),
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    state.autoOptimizeNote?.let { note ->
                        Spacer(Modifier.height(6.dp))
                        Text(note, style = MaterialTheme.typography.labelSmall, color = Color(0xFF10B981))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = viewModel::runGameCatalogPing,
                            enabled = !state.isProbingGames,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (state.isProbingGames) tr("Testing...", "در حال تست...") else tr("Test Games & Regions", "تست بازی‌ها و سرورها"),
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Button(
                            onClick = viewModel::verifyActiveGamingDns,
                            enabled = !state.isVerifyingActiveDns,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (state.isVerifyingActiveDns) tr("Checking...", "در حال بررسی...") else tr("Verify Active DNS", "تست DNS فعلی"),
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = viewModel::checkStunNatType,
                        enabled = !state.isCheckingNat,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (state.isCheckingNat) tr("Checking NAT Type (STUN)...", "در حال تشخیص NAT Type (STUN)...") else tr("Check NAT Type & UDP (STUN)", "تست NAT Type و سلامت UDP (STUN)"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    state.stunNatResult?.let { nat ->
                        val natOk = nat.natType == ir.pnifox.core.vpn.StunNatType.OPEN || nat.natType == ir.pnifox.core.vpn.StunNatType.MODERATE_CONE
                        val natColor = when (nat.natType) {
                            ir.pnifox.core.vpn.StunNatType.OPEN, ir.pnifox.core.vpn.StunNatType.MODERATE_CONE -> Color(0xFF10B981)
                            ir.pnifox.core.vpn.StunNatType.STRICT_SYMMETRIC, ir.pnifox.core.vpn.StunNatType.UNKNOWN -> Color(0xFFF59E0B)
                            ir.pnifox.core.vpn.StunNatType.UDP_BLOCKED -> MaterialTheme.colorScheme.error
                        }
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = natColor.copy(alpha = if (natOk) 0.14f else 0.12f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isFa) nat.natType.titleFa else nat.natType.titleEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = natColor,
                                )
                                Text(
                                    text = if (isFa) nat.natType.gamingNoteFa else nat.natType.gamingNoteEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                nat.publicIp?.let { pubIp ->
                                    val rttPart = nat.udpRttMs?.let { " • UDP ${it}ms" } ?: ""
                                    val portPart = nat.publicPortPrimary?.let { ":$it" } ?: ""
                                    Text(
                                        text = "STUN: $pubIp$portPart$rttPart",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = customGameHost,
                            onValueChange = { customGameHost = it },
                            label = { Text(tr("Custom Game IP / Host (:port)", "آی‌پی یا دامنه دلخواه گیم (:پورت)")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        )
                        OutlinedButton(
                            onClick = { viewModel.probeCustomGameTarget(customGameHost) },
                            enabled = !state.isProbingCustomGame && customGameHost.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(
                                text = if (state.isProbingCustomGame) "..." else tr("Ping", "پینگ"),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    state.customGamePingResult?.let { customRes ->
                        Spacer(Modifier.height(6.dp))
                        GamePingResultCard(res = customRes, isFa = isFa)
                    }
                    state.activeDnsReport?.let { rep ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (rep.isEffective) Color(0xFF10B981).copy(alpha = 0.14f) else MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = if (isFa) rep.summaryFa else rep.summaryEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (rep.isEffective) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                                )
                                val routeLine = if (isFa) rep.routeSummaryFa else rep.routeSummaryEn
                                if (routeLine.isNotBlank()) {
                                    Text(routeLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                rep.items.forEach { itx ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${itx.serviceName} (${itx.resolvedIp.ifBlank { "—" }})",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Text(
                                            text = when {
                                                itx.isHijacked -> tr("Hijacked!", "جعل DNS!")
                                                itx.isReachable -> "✅ ${itx.latencyMs}ms"
                                                else -> itx.detailNote.ifBlank { tr("Blocked", "مسدود") }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            textAlign = TextAlign.End,
                                            color = when {
                                                itx.isHijacked -> MaterialTheme.colorScheme.error
                                                itx.isReachable -> Color(0xFF10B981)
                                                else -> Color(0xFFF59E0B)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val batteryFallbackMsg = tr(
                        "Open Battery settings manually to disable restrictions for pnifox.",
                        "تنظیمات باتری را به‌صورت دستی باز کنید و محدودیت pnifox را بردارید.",
                    )
                    OutlinedButton(
                        onClick = {
                            val opened = runCatching {
                                val intent = android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = android.net.Uri.parse("package:${ctx.packageName}")
                                }
                                ctx.startActivity(intent)
                                true
                            }.getOrElse {
                                runCatching {
                                    ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                    true
                                }.getOrDefault(false)
                            }
                            if (!opened) {
                                android.widget.Toast.makeText(ctx, batteryFallbackMsg, android.widget.Toast.LENGTH_SHORT).show()
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = tr("Ignore Battery Restrictions (Android Booster)", "نادیده گرفتن محدودیت باتری (پایداری حین بازی)"),
                            maxLines = 2,
                            textAlign = TextAlign.Center,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    if (state.dnsSpyResults.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            state.dnsSpyResults.take(20).forEach { r ->
                                val statusColor = when {
                                    r.hijacked || r.latencyMs == null -> MaterialTheme.colorScheme.error
                                    r.unlockedAuth || !r.resolver.dohUrl.isNullOrBlank() -> Color(0xFF10B981)
                                    else -> Color(0xFFF59E0B)
                                }
                                val latencyPill = when {
                                    r.hijacked -> tr("Hijacked", "جعل DNS")
                                    r.latencyMs != null -> "${r.latencyMs}ms"
                                    else -> tr("Timeout", "قطع")
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = "${if (isFa) r.resolver.nameFa else r.resolver.nameEn} (${r.resolver.ip}) • ${r.transportLabel}",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = if (isFa) r.statusNoteFa else r.statusNoteEn,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = statusColor,
                                                maxLines = 3,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.End,
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = statusColor.copy(alpha = 0.14f),
                                            ) {
                                                Text(
                                                    text = latencyPill,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                                    fontWeight = FontWeight.Bold,
                                                    color = statusColor,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                )
                                            }
                                            if (!r.hijacked && r.latencyMs != null && r.resolver.dohUrl.isNullOrBlank()) {
                                                OutlinedButton(
                                                    onClick = { viewModel.updateGaming { it.copy(selectedDnsIp = r.resolver.ip) } },
                                                    shape = RoundedCornerShape(8.dp),
                                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                                ) {
                                                    Text(tr("Use", "اعمال"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.gameCatalogResults.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            state.gameCatalogResults.forEach { g ->
                                GamePingResultCard(res = g, isFa = isFa)
                            }
                        }
                    }
                }
            }

            // PS5 / Xbox Console VPN & Internet Sharing Guide
            item {
                var expandedPs5 by remember { mutableStateOf(false) }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandedPs5 = !expandedPs5 },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Share VPN to PS5 / Xbox Consoles", "آموزش اشتراک اینترنت و VPN برای PS5 و Xbox"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr("Online matches (UDP + NAT Type 2), PSN Store & Anti-Sanction DNS", "مچ آنلاین (UDP و NAT Type 2)، استور PSN و DNS ضدتحریم"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(onClick = { expandedPs5 = !expandedPs5 }) {
                            Text(if (expandedPs5) tr("Hide", "بستن") else tr("Guide", "مشاهده آموزش"))
                        }
                    }
                    if (expandedPs5) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tr(
                                "• Method 1 — Best for Online Matches (Full TCP + UDP & NAT Type 2) via Windows Laptop:\n" +
                                    "  1) Connect pnifox on Windows in WinTUN mode with a UDP-capable server (Personal VLESS/WG or Aether WARP).\n" +
                                    "  2) Turn ON Windows Mobile Hotspot (or connect PS5 with a LAN cable).\n" +
                                    "  3) Open ncpa.cpl -> right-click pnifox/WinTUN -> Properties -> Sharing -> check 'Allow other network users to connect' -> pick the Hotspot/Ethernet adapter.\n" +
                                    "  4) Connect PS5 to the laptop Hotspot — all online matches & voice chat pass through VPN automatically.\n\n" +
                                    "• Method 2 — Quick LAN Proxy (Phone or Laptop) for PSN Login, Store & Downloads:\n" +
                                    "  1) Turn ON 'Allow LAN' in pnifox Settings and put both devices on the same Wi-Fi/Hotspot.\n" +
                                    "  2) On PS5: Settings -> Network -> Advanced Settings -> Proxy Server -> Use -> enter pnifox IP & HTTP port.\n" +
                                    "  (Note: PS5 HTTP Proxy is TCP-only — ideal for Store/PSN/downloads, NOT UDP online matches.)\n\n" +
                                    "• Method 3 — Sanctioned-Only Games & Non-Gaming Downloads:\n" +
                                    "  Set an Anti-Sanction DNS (Electro/Radar/Shecan/403 from above) directly in PS5 Manual DNS settings for lowest ping. Note: Anti-Sanction DNS is NOT a full VPN (doesn't unblock Instagram/Telegram), it only bypasses sanctions at full speed.",
                                "• روش ۱ — بهترین روش برای خودِ مچ آنلاین (TCP + UDP کامل و NAT Type 2) با لپ‌تاپ ویندوز:\n" +
                                    "  ۱) روی لپ‌تاپ، pnifox را در حالت WinTUN با یک اتصال دارای UDP (سرور شخصی VLESS/WG یا Aether WARP) وصل کنید.\n" +
                                    "  ۲) Mobile Hotspot ویندوز را روشن کنید (یا PS5 را با کابل LAN وصل کنید).\n" +
                                    "  ۳) در ویندوز ncpa.cpl را باز کنید -> روی کارت شبکه WinTUN کلیک راست -> Properties -> تب Sharing -> تیک Allow other network users to connect را بزنید و کارت Hotspot/LAN را انتخاب کنید.\n" +
                                    "  ۴) PS5 را به هات‌اسپات لپ‌تاپ وصل کنید؛ کل بازی آنلاین و ویس‌چت خودکار از VPN رد می‌شود.\n\n" +
                                    "• روش ۲ — سریع‌ترین روش با گوشی یا لپ‌تاپ (مخصوص ورود PSN، استور و دانلود بازی):\n" +
                                    "  ۱) در تنظیمات pnifox گزینه Allow LAN را روشن کنید و هر دو دستگاه را روی یک وای‌فای/هات‌اسپات بگذارید.\n" +
                                    "  ۲) در PS5 بروید به Settings -> Network -> Advanced Settings -> Proxy Server -> Use و آی‌پی و پورت HTTP را بزنید.\n" +
                                    "  (نکته: پراکسی PS5 فقط TCP است؛ برای استور و دانلود عالی است ولی مچ‌های UDP را رد نمی‌کند.)\n\n" +
                                    "• روش ۳ — بازی‌های فقط تحریمی و استفاده‌های غیرگیمینگ:\n" +
                                    "  اگر بازی یا استور فقط تحریم است، مستقیم یکی از DNSهای ضدتحریم بالا را در DNS دستی PS5 وارد کنید. نکته: حالت DNS ضدتحریم فیلترشکن کامل نیست (تلگرام/اینستاگرام را باز نمی‌کند) اما برای رفع تحریم استور، سایت‌های برنامه‌نویسی و کنسول با کمترین پینگ عالی است.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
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
}

@Composable
private fun GamePingResultCard(
    res: ir.pnifox.core.vpn.GameLivePingResult,
    isFa: Boolean,
) {
    val metricColor = when {
        res.sanctionBlocked || res.latencyMs == null || res.lossPct > 0 -> MaterialTheme.colorScheme.error
        res.isGoodForGaming -> Color(0xFF10B981)
        else -> Color(0xFFF59E0B)
    }
    val jitterStr = res.jitterMs?.let { " ±${it}ms" } ?: ""
    val rightText = when {
        res.latencyMs != null -> "${res.latencyMs}ms$jitterStr • ${res.lossPct}%"
        res.sanctionBlocked -> if (isFa) "تحریم/جعل" else "Blocked"
        else -> if (isFa) "قطع" else "Timeout"
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = res.game.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${res.game.genre} • ${res.routeLabel} • ${res.methodLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val note = if (isFa) res.statusNoteFa else res.statusNoteEn
                if (note.isNotBlank()) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = metricColor,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = rightText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Bold,
                color = metricColor,
                textAlign = TextAlign.End,
                maxLines = 2,
            )
        }
    }
}
