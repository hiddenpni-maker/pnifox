package ir.pnifox.feature.dns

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
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.DnsEducationCatalog
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsOptionGuide
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.LiveActivityLogPanel
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.PnifoxSwitchRow
import ir.pnifox.core.ui.QrCodeMatrixCanvas
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.RulesetsBottomSheet
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.BlackoutDiagnosisLevel
import ir.pnifox.core.vpn.DnsLeakStatus
import ir.pnifox.core.vpn.DnsRangePresetId
import ir.pnifox.core.vpn.DnsScanGoal
import ir.pnifox.core.vpn.DnsScanProtocol
import ir.pnifox.core.vpn.TelegramProxyToolkit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnsRoute(
    onNavigateScanner: () -> Unit = {},
    viewModel: DnsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var showServerPicker by remember { mutableStateOf(false) }
    var showFreqDialog by remember { mutableStateOf(false) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showRulesetsSheet by remember { mutableStateOf(false) }
    var showDnsGuideDialog by remember { mutableStateOf(false) }
    var expandRescueGuide by remember { mutableStateOf(true) }
    var expandTelegramRescue by remember { mutableStateOf(true) }
    var expandHotspotShare by remember { mutableStateOf(false) }
    var slipnetPasteInput by remember { mutableStateOf("") }
    var tgProxyPasteInput by remember { mutableStateOf("") }
    var showLanQrDialog by remember { mutableStateOf(false) }

    val openTelegramDeepLink: (String) -> Unit = { uri ->
        val launched = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(uri)))
        }.isSuccess
        if (!launched) {
            clipboard.setText(AnnotatedString(uri))
        }
    }

    val selectedPreset = IranPresetsCatalog.findMatchingDnsPreset(
        resolverAddress = state.settings.resolverAddress,
        selectedPresetId = state.settings.selectedPresetId,
    )

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startDnsAfterPermission()
        }
    }

    val onConnectDns = {
        val isDnsActive = (state.tunnelState is TunnelState.Connected && (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.DNS) ||
            (state.tunnelState is TunnelState.Connecting && (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.DNS)
        if (!isDnsActive && state.appSettings.connectionMode == ConnectionMode.VPN) {
            val perm = viewModel.prepareVpnIntent()
            if (perm != null) {
                val launched = runCatching { vpnPermissionLauncher.launch(perm) }.isSuccess
                if (!launched) viewModel.toggleDnsConnection()
            } else {
                viewModel.toggleDnsConnection()
            }
        } else {
            viewModel.toggleDnsConnection()
        }
    }

    val dnsConnected = state.tunnelState is TunnelState.Connected && (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.DNS
    val dnsConnecting = state.tunnelState is TunnelState.Connecting && (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.DNS

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = tr("DNS Tunnel & Resolver", "تونل و تغییر DNS"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.clickable { showDnsGuideDialog = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Info, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Guide", "توضیحات"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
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
                            Text(tr("Rules", "قوانین"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // Dedicated DNS Connection Hero Card
            item {
                val heroTitle = when (state.settings.engineType) {
                    DnsEngineType.AUTO_TUNNEL -> tr("1-Tap Auto DNS Tunnel", "تونل DNS خودکار (بدون نیاز به کلید)")
                    DnsEngineType.DNS_CHANGER -> tr("Anti-Sanction DNS Changer", "تغییر DNS ضدتحریم (بدون افت سرعت)")
                    DnsEngineType.CUSTOM_DNSTT -> state.settings.nameserver.ifBlank { tr("Custom DNSTT Tunnel", "تونل اختصاصی DNSTT") }
                }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    FoxConnectionMascot(
                        tunnelState = state.tunnelState,
                        section = ActiveSectionEngine.DNS,
                        onSuggestionClick = { onNavigateScanner() },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = heroTitle,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${state.settings.mode.label} • ${state.settings.resolverAddress}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        PnifoxConnectButton(
                            isConnected = dnsConnected,
                            isConnecting = dnsConnecting,
                            onClick = { onConnectDns() },
                            size = 76.dp,
                            contentDescription = "Connect DNS",
                        )
                    }
                }
            }

            // Live Download / Upload Speed + Real Ping Row
            item {
                val dConnected = state.tunnelState as? TunnelState.Connected
                TunnelTelemetryRow(
                    rxSpeedBps = if (dnsConnected) state.rxSpeedBps else 0L,
                    txSpeedBps = if (dnsConnected) state.txSpeedBps else 0L,
                    sessionRxBytes = if (dnsConnected) state.sessionRxBytes else 0L,
                    sessionTxBytes = if (dnsConnected) state.sessionTxBytes else 0L,
                    pingMs = if (dnsConnected) dConnected?.pingMs else null,
                    modeLabel = if (isFa) state.settings.engineType.labelFa else state.settings.engineType.labelEn,
                    isConnectedForSection = dnsConnected,
                    isTestingPing = state.isTestingPing,
                    onRetestPing = viewModel::testActiveRealPing,
                    exitIp = if (dnsConnected) dConnected?.exitIp.orEmpty() else "",
                    exitLocation = if (dnsConnected) dConnected?.exitLocation.orEmpty() else "",
                    networkChangeSummary = if (dnsConnected) dConnected?.networkChangeSummary.orEmpty() else "",
                )
            }

            // Live Core Log Viewer for DNS Tab
            item {
                LiveActivityLogPanel(
                    tunnelState = state.tunnelState,
                    section = ActiveSectionEngine.DNS,
                    logs = state.logs,
                    onCopy = { clipboard.setText(AnnotatedString(viewModel.exportLogs())) },
                    onExpandAll = { showLogsSheet = true },
                    cardPadding = metrics.cardPadding,
                )
            }

            // 1-Tap DNS Mode Selector (No Nameserver/Key needed by default!)
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSectionLabel(
                        title = tr("DNS Connection Mode", "نوع اتصال DNS (پیش‌فرض بدون کلید)"),
                    )
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DnsEngineType.entries.filter { it != DnsEngineType.CUSTOM_DNSTT }.forEach { type ->
                            val selected = state.settings.engineType == type
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.setEngineType(type) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isFa) type.labelFa else type.labelEn,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (isFa) type.subtitleFa else type.subtitleEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (selected) {
                                        Spacer(Modifier.width(8.dp))
                                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }

                    if (state.settings.engineType == DnsEngineType.AUTO_TUNNEL) {
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF10B981).copy(alpha = 0.12f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = tr(
                                    "1-Tap Ready: No Nameserver or Server Public Key needed. Pick any DNS below and tap Connect.",
                                    "آماده اتصال فوری با یک کلیک! نیازی به Nameserver یا کلید عمومی سرور نیست — فقط سرور DNS را انتخاب کرده و متصل شوید.",
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = Color(0xFF10B981),
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DnsOptionGuidePanel(
                        guide = DnsEducationCatalog.guideForEngine(state.settings.engineType),
                        isFa = isFa,
                    )
                }
            }

            // Resolver Selector (Auto Select Server)
            item {
                PnifoxCard(
                    contentPadding = metrics.cardPadding,
                    modifier = Modifier.clickable { showServerPicker = true },
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Dns, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedPreset?.let { if (isFa) it.titleFa else it.titleEn } ?: tr("Custom DNS Resolver", "سرور DNS سفارشی"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (state.settings.engineType == DnsEngineType.CUSTOM_DNSTT) {
                                    "${state.settings.resolverAddress} • ${tr("Channels", "کانال موازی")}: ${state.settings.tunnelFrequency}"
                                } else {
                                    state.settings.resolverAddress
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        PnifoxBadgePill(text = state.settings.mode.label)
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showServerPicker = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text(tr("Auto Select Server", "انتخاب سرور DNS"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (state.settings.engineType == DnsEngineType.CUSTOM_DNSTT) {
                            OutlinedButton(
                                onClick = { showFreqDialog = true },
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("${tr("Channels", "فرکانس")}: ${state.settings.tunnelFrequency}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }

            // Consolidated DNS Protocol List (UDP / SuperDNS / FastDNS / PDoQ / DoH / DoT)
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSectionLabel(title = tr("DNS Protocol List", "لیست پروتکل‌های DNS (UDP / SuperDNS / DoH)"))
                    Spacer(Modifier.height(8.dp))
                    ir.pnifox.core.ui.PnifoxDropdownField(
                        label = tr("Protocol", "پروتکل DNS"),
                        selectedText = "${state.settings.mode.label} — ${if (isFa) state.settings.mode.subtitleFa else state.settings.mode.subtitleEn}",
                        options = DnsTunnelMode.entries,
                        selectedItem = state.settings.mode,
                        optionLabel = { m -> "${m.label} — ${if (isFa) m.subtitleFa else m.subtitleEn}" },
                        onSelect = viewModel::setMode,
                        icon = Icons.Rounded.Dns,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    DnsOptionGuidePanel(
                        guide = DnsEducationCatalog.guideForProtocol(state.settings.mode),
                        isFa = isFa,
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = state.settings.resolverAddress,
                        onValueChange = viewModel::setResolverAddress,
                        label = { Text(tr("Primary DNS / Resolver (e.g. 178.22.122.100:53 or DoH)", "DNS اول / اصلی (مثلاً 178.22.122.100:53 یا DoH)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = state.settings.secondaryResolverAddress,
                        onValueChange = viewModel::setSecondaryResolverAddress,
                        label = { Text(tr("Alternate / Secondary DNS (Optional failover)", "DNS دوم / جایگزین (پشتیبان اختیاری، مثلاً 185.51.200.2:53)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = viewModel::runPort53Probe,
                        enabled = !state.isProbing,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(if (state.isProbing) tr("Probing Port 53...", "در حال تست پورت ۵۳...") else tr("Test Real UDP Port 53", "تست واقعی پورت ۵۳"))
                    }
                    if (!state.probeStatus.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(state.probeStatus.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            // 1. Step-by-Step Blackout & Telegram Rescue Assistant
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandRescueGuide = !expandRescueGuide },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.Info, null, tint = Color(0xFFF97316), modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Step-by-Step Blackout Rescue Guide", "راهنمای قدم‌به‌قدم نجات در قطعی و نت ملی"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                            )
                            Text(
                                text = tr("Where to get links, how to test your line, and what each status means", "از کجا لینک بگیرم، چطور نت را تست کنم و معنی هر وضعیت چیه؟"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                        Icon(if (expandRescueGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandRescueGuide) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF0EA5E9).copy(alpha = 0.12f),
                                border = BorderStroke(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = tr(
                                        "Step 1 — Check your network first:\nTap 'Scan Port-53 Leak' below. The app tests Iranian ISP & global DNS servers and tells you honestly whether Port-53 external leak is open (ready for DNSTT/Slipnet), domestic-only, or completely cut.",
                                        "قدم ۱ — اول وضعیت نتت را بفهم:\nپایین دکمه «اسکن نشتی پورت ۵۳» را بزن. برنامه در چند ثانیه رِزالورهای مخابرات، شاتل، رادار، الکترو و جهانی را تست می‌کند و صریح می‌گوید پورت ۵۳ باز است یا کل خروج قطع شده.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFFF97316).copy(alpha = 0.11f),
                                border = BorderStroke(1.dp, Color(0xFFF97316).copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = tr(
                                        "Step 2 — Where do links/configs come from?\n• Normal/filtered net: No link needed! Use 'Unblock' tab or 'Auto Tunnel' above.\n• Port-53 Leak Open (blackout): Get a slipnet:// link or DNSTT credentials (Nameserver + PubKey) from your own VPS with NS record or panels like OpenTunnel, paste below, then tap Connect.\n• Total UDP/53 Cut: Get a Telegram tg://proxy link with 'ee...' secret hosted on an inside-Iran whitelisted relay IP and test it below.",
                                        "قدم ۲ — لینک یا کانفیگ را از کجا بیاورم؟\n• نت عادی یا اختلال معمولی: نیازی به هیچ لینکی نداری؛ از تب «رفع فیلتر» یا «اتصال خودکار» بالا وصل شو.\n• وقتی اسکن نشتی پورت ۵۳ باز بود: لینک آماده ‎slipnet://‎ یا ‎dnstt://‎ (یا دامنه NS + کلید عمومی سرور شخصی / پنل‌هایی مثل OpenTunnel) را از منبع مطمئن بگیر، پایین Paste کن و وصل شو.\n• وقتی پورت ۵۳ هم کامل قطع است: لینک پروکسی تلگرام با سکرت ee (ترجیحاً روی IP واسط داخل ایران با اینترنت وایت‌لیست) را پایین Paste کن و تست FakeTLS بگیر تا مطمئن شوی واقعی است.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color(0xFF10B981).copy(alpha = 0.11f),
                                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = tr(
                                        "Step 3 — Connect Telegram & share with family:\nWhenever ANY tunnel connects, tap 'Set Direct in Telegram (tg://socks)' below. To share with family phones on Hotspot/Wi-Fi, enable 'Allow LAN' and let them scan the QR code.",
                                        "قدم ۳ — اتصال فوری تلگرام و هات‌اسپات خانواده:\nهر وقت هر تونلی متصل شد، پایین دکمه «ست مستقیم روی تلگرام (tg://socks)» را بزن. برای بقیه گوشی‌های خانه هم سوییچ «اشتراک هات‌اسپات» را روشن کن تا کد QR را اسکن کنند.",
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(10.dp),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Quick slipnet:// / dnstt:// Link Importer
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSectionLabel(title = tr("Import slipnet:// or dnstt:// Config", "ورود سریع لینک ‎slipnet://‎ یا ‎dnstt://‎"))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "Automatically extracts Nameserver, Public Key, DNS Resolver and SSH fields for DNSTT blackout tunnels.",
                            "مشخصات دامنه NS، کلید عمومی و رِزالور را خودکار از لینک استخراج و روی DNSTT تنظیم می‌کند.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = slipnetPasteInput,
                        onValueChange = { slipnetPasteInput = it },
                        label = { Text(tr("Paste slipnet:// or dnstt:// link", "جای‌گذاری لینک ‎slipnet://‎ یا ‎dnstt://‎")) },
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val clip = clipboard.getText()?.text.orEmpty()
                                if (clip.isNotBlank()) {
                                    slipnetPasteInput = clip
                                    viewModel.importSlipnetLink(clip, isFa)
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Link, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                tr("Paste & Apply", "پیست از کلیپ‌بورد"),
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        Button(
                            onClick = { viewModel.importSlipnetLink(slipnetPasteInput, isFa) },
                            enabled = slipnetPasteInput.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                tr("Apply Link", "اعمال لینک"),
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    state.slipnetImportFeedback?.let { fb ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(fb, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                        }
                    }
                }
            }

            // 3. SlipNet-Grade Pro DNS & CIDR Leak Scanner + Plain-Language Diagnosis
            item {
                var customScanCsv by remember { mutableStateOf("") }
                var customTestDomain by remember { mutableStateOf("") }
                var selectedRange by remember { mutableStateOf(DnsRangePresetId.RECOMMENDED_ALL) }
                var selectedProtocol by remember { mutableStateOf(DnsScanProtocol.UDP_53) }
                var selectedGoal by remember { mutableStateOf(DnsScanGoal.BLACKOUT_NS_LEAK) }
                var onlyCleanResults by remember { mutableStateOf(false) }

                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            PnifoxSectionLabel(
                                title = tr("SlipNet Pro DNS & CIDR Scanner", "اسکنر حرفه‌ای DNS و رنج‌های آماده (الگوی SlipNet)"),
                            )
                            Text(
                                text = tr(
                                    "Scan ISP/Anycast CIDR presets over UDP/53, DoH, or DoT; detect 10.10.34.x poisoning & external NS leaks.",
                                    "اسکن رنج‌های آماده اپراتور، گیم و کلودفلر روی UDP/53، DoH یا DoT همراه با تشخیص مسموم‌سازی و نشتی واقعی.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                viewModel.runE2eDnsScan(
                                    extraCsv = customScanCsv,
                                    rangePreset = selectedRange,
                                    scanGoal = selectedGoal,
                                    protocol = selectedProtocol,
                                    customProbeDomain = customTestDomain,
                                )
                            },
                            enabled = !state.isScanningE2e,
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            if (state.isScanningE2e) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (state.isScanningE2e) tr("Scanning", "اسکن...") else tr("Start Scan", "شروع اسکن"),
                                maxLines = 2,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr("Scan Protocol & Purpose:", "پروتکل و هدف اسکن:"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DnsScanProtocol.entries.forEach { proto ->
                            FilterChip(
                                selected = selectedProtocol == proto,
                                onClick = { selectedProtocol = proto },
                                label = { Text(if (isFa) proto.labelFa else proto.labelEn, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                        DnsScanGoal.entries.forEach { goal ->
                            FilterChip(
                                selected = selectedGoal == goal,
                                onClick = { selectedGoal = goal },
                                label = { Text(if (isFa) goal.labelFa else goal.labelEn, style = MaterialTheme.typography.labelSmall) },
                            )
                        }
                    }
                    if (selectedProtocol == DnsScanProtocol.UDP_53) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tr("Ready IP Ranges (1-Tap):", "رنج‌های آی‌پی آماده (تک‌کلیک):"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            DnsRangePresetId.entries.forEach { preset ->
                                FilterChip(
                                    selected = selectedRange == preset,
                                    onClick = { selectedRange = preset },
                                    label = { Text(if (isFa) preset.labelFa else preset.labelEn, style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                        Text(
                            text = if (isFa) selectedRange.hintFa else selectedRange.hintEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customScanCsv,
                        onValueChange = { customScanCsv = it },
                        label = {
                            Text(
                                tr(
                                    "Extra IPs / CIDR / Range (e.g. 178.22.122.0/24 or 10.202.10.1-50)",
                                    "IP یا رنج دلخواه (مثلاً 178.22.122.0/24 یا 10.202.10.1-50)",
                                ),
                            )
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = customTestDomain,
                        onValueChange = { customTestDomain = it },
                        label = { Text(tr("Custom Test Domain (Optional, e.g. youtube.com)", "دامنه تست دلخواه (اختیاری، مثلاً youtube.com)")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                    if (state.e2eScanProgress.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(state.e2eScanProgress, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    state.blackoutDiagnosis?.let { diag ->
                        val diagColor = when (diag.level) {
                            BlackoutDiagnosisLevel.READY_LEAK_OPEN -> Color(0xFF10B981)
                            BlackoutDiagnosisLevel.LIMITED_RETRY_OR_RELAY -> Color(0xFFF59E0B)
                            BlackoutDiagnosisLevel.BLOCKED_NEED_RELAY -> Color(0xFFEF4444)
                        }
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = diagColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, diagColor.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (isFa) diag.titleFa else diag.titleEn,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = diagColor,
                                )
                                Text(
                                    text = if (isFa) diag.detailFa else diag.detailEn,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                diag.bestLeakIp?.let { bestIp ->
                                    Button(
                                        onClick = { viewModel.applyScannedDnsIp(bestIp, protocol = selectedProtocol) },
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Text(tr("Apply Best DNS ($bestIp)", "اعمال بهترین DNS ($bestIp)"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                    if (state.e2eResults.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        val displayed = remember(state.e2eResults, onlyCleanResults) {
                            val list = if (onlyCleanResults) state.e2eResults.filter { it.isReachable && !it.isPoisoned } else state.e2eResults
                            list.take(60)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            FilterChip(
                                selected = onlyCleanResults,
                                onClick = { onlyCleanResults = !onlyCleanResults },
                                label = { Text(tr("Clean / Open Only (${state.e2eResults.count { it.isReachable && !it.isPoisoned }})", "فقط سالم / باز (${state.e2eResults.count { it.isReachable && !it.isPoisoned }})"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = tr("Showing ${displayed.size}/${state.e2eResults.size}", "نمایش ${displayed.size} از ${state.e2eResults.size}"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            displayed.forEach { res ->
                                val statusColor = when {
                                    res.isPoisoned || res.leakStatus == DnsLeakStatus.TIMEOUT -> Color(0xFFEF4444)
                                    res.nsLeakVerified -> Color(0xFF10B981)
                                    res.isReachable -> Color(0xFFF59E0B)
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                                                Text(
                                                    "${res.label} (${res.ip})",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                                Text(
                                                    text = if (isFa) res.statusNoteFa else res.statusNoteEn,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = statusColor,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                            if (res.isReachable) {
                                                Spacer(Modifier.width(8.dp))
                                                Text("${res.latencyMs}ms", style = MaterialTheme.typography.labelMedium, color = statusColor, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        if (res.isReachable && !res.isPoisoned) {
                                            val rowProto = when {
                                                res.ip.startsWith("https://", ignoreCase = true) -> DnsScanProtocol.DOH_HTTPS
                                                res.ip.startsWith("tls://", ignoreCase = true) || res.ip.endsWith(":853") -> DnsScanProtocol.DOT_853
                                                else -> DnsScanProtocol.UDP_53
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                OutlinedButton(
                                                    onClick = { viewModel.applyScannedDnsIp(res.ip, protocol = rowProto, asSecondary = false) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Text(tr("Set 1st", "ثبت اول"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                OutlinedButton(
                                                    onClick = { viewModel.applyScannedDnsIp(res.ip, protocol = rowProto, asSecondary = true) },
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Text(tr("Set 2nd", "ثبت دوم"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

            // 4. Telegram Rescue (1-Tap tg://socks + MTProto ee FakeTLS Checker)
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandTelegramRescue = !expandTelegramRescue },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Telegram Rescue (tg://socks & ee Proxy Tester)", "نجات تلگرام (اتصال tg://socks + تستر پروکسی ee)"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                            )
                            Text(
                                text = tr("Connect Telegram straight to active SOCKS5 tunnel, or verify ee FakeTLS proxies", "اتصال مستقیم تلگرام به تونل فعلی، یا تست واقعی پروکسی‌های ee وایت‌لیست"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                        Icon(if (expandTelegramRescue) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandTelegramRescue) {
                        val localSocksUri = TelegramProxyToolkit.buildTgSocksUri("127.0.0.1", state.localSocksPort)
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = { openTelegramDeepLink(localSocksUri) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("Open tg://socks", "ست مستقیم روی تلگرام"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { clipboard.setText(AnnotatedString(localSocksUri)) },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("Copy", "کپی"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Text(
                                text = tr(
                                    "First tap Connect on ANY tab (Unblock, MHR or DNSTT), then tap 'Open tg://socks' above to route Telegram even if full-device VPN is slow.",
                                    "نکته: ابتدا در هر کدام از تب‌ها (رفع فیلتر، MHR یا همین تب DNS) متصل شوید و بعد دکمه «ست مستقیم روی تلگرام» را بزنید تا فقط خود تلگرام با لینک tg://socks روی پورت ${state.localSocksPort} باز شود.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedTextField(
                                value = tgProxyPasteInput,
                                onValueChange = { tgProxyPasteInput = it },
                                label = { Text(tr("Paste tg://proxy?... or t.me/proxy?... (supports multiple links)", "جای‌گذاری لینک یا لیست پروکسی تلگرام (tg://proxy با سکرت ee)")) },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        viewModel.importTelegramProxies(tgProxyPasteInput, probeImmediately = true)
                                        tgProxyPasteInput = ""
                                    },
                                    enabled = tgProxyPasteInput.isNotBlank() && !state.isProbingTelegramProxies,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(tr("Add & Test FakeTLS", "افزودن و تست واقعی"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = viewModel::probeAllTelegramProxies,
                                    enabled = state.settings.telegramProxies.isNotEmpty() && !state.isProbingTelegramProxies,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (state.isProbingTelegramProxies) {
                                        CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                    } else {
                                        Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp))
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("Re-test", "تست مجدد"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            state.settings.telegramProxies.forEach { proxy ->
                                val pColor = when (proxy.isReachable) {
                                    true -> Color(0xFF10B981)
                                    false -> Color(0xFFEF4444)
                                    null -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${proxy.server}:${proxy.port}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                )
                                                if (proxy.domainSni.isNotBlank()) {
                                                    Text(
                                                        text = "ee FakeTLS • SNI: ${proxy.domainSni}",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = Color(0xFF38BDF8),
                                                    )
                                                }
                                            }
                                            proxy.lastPingMs?.let { ms ->
                                                PnifoxBadgePill(
                                                    text = if (ms > 0) "${ms}ms" else tr("Dead", "قطع"),
                                                    containerColor = pColor.copy(alpha = 0.16f),
                                                    contentColor = pColor,
                                                )
                                            }
                                        }
                                        if (proxy.diagnosisFa.isNotBlank() || proxy.diagnosisEn.isNotBlank()) {
                                            Text(
                                                text = if (isFa) proxy.diagnosisFa else proxy.diagnosisEn,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = pColor,
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Button(
                                                onClick = { openTelegramDeepLink(TelegramProxyToolkit.buildTgProxyUri(proxy)) },
                                                shape = RoundedCornerShape(8.dp),
                                                modifier = Modifier.weight(1f),
                                            ) {
                                                Text(tr("Open in Telegram", "اتصال در تلگرام"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                            }
                                            IconButton(onClick = { viewModel.deleteTelegramProxy(proxy.id) }) {
                                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete proxy")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Family Hotspot / LAN Sharing Card (Allow LAN 0.0.0.0 + QR)
            item {
                val lanIp = state.lanIps.firstOrNull().orEmpty()
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { expandHotspotShare = !expandHotspotShare },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Rounded.WifiTethering, null, tint = Color(0xFF10B981), modifier = Modifier.size(20.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Family Hotspot Share (Allow LAN)", "اشتراک هات‌اسپات خانواده (Allow LAN)"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                            )
                            Text(
                                text = if (state.appSettings.allowLan) {
                                    tr("Listening on 0.0.0.0 (${lanIp.ifBlank { "Turn on Hotspot" }})", "روشن (0.0.0.0) • آی‌پی شما: ${lanIp.ifBlank { "هات‌اسپات را روشن کنید" }}")
                                } else {
                                    tr("Share this device's tunnel with family phones over Wi-Fi / Hotspot", "اینترنت همین گوشی را با هات‌اسپات به گوشی‌های دیگر خانواده بدهید")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (state.appSettings.allowLan) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                            )
                        }
                        Icon(if (expandHotspotShare) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandHotspotShare) {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            PnifoxSwitchRow(
                                title = tr("Allow LAN / Hotspot (Bind 0.0.0.0)", "باز کردن پورت روی هات‌اسپات (0.0.0.0)"),
                                checked = state.appSettings.allowLan,
                                onCheckedChange = viewModel::setAllowLan,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedButton(onClick = viewModel::refreshLanIps, shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(tr("Refresh IP", "بروزرسانی IP"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                }
                                if (lanIp.isNotBlank()) {
                                    val shareTg = TelegramProxyToolkit.buildTgSocksUri(lanIp, state.localSocksPort)
                                    Button(
                                        onClick = { showLanQrDialog = true },
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(Icons.Rounded.QrCode2, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(tr("Show QR & tg://socks", "نمایش QR تلگرام"), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                    }
                                    OutlinedButton(
                                        onClick = { clipboard.setText(AnnotatedString(shareTg)) },
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }
                            Text(
                                text = if (lanIp.isNotBlank()) {
                                    tr(
                                        "On family phone connected to your Hotspot: set Wi-Fi Proxy -> Manual -> $lanIp : ${state.appSettings.httpProxyPort}, OR scan the Telegram tg://socks QR ($lanIp:${state.localSocksPort}). After toggling Allow LAN, reconnect once.",
                                        "روی گوشی خانواده (متصل به هات‌اسپات شما): یا در تنظیمات وای‌فای گوشی دوم Proxy Manual با آدرس $lanIp پورت ${state.appSettings.httpProxyPort} بزنید، یا QR لینک tg://socks را برای تلگرام اسکن کنید. پس از روشن کردن Allow LAN، یک‌بار قطع و وصل کنید.",
                                    )
                                } else {
                                    tr("Turn on mobile Hotspot or connect to Wi-Fi, then tap 'Refresh IP'.", "ابتدا هات‌اسپات گوشی را روشن کنید یا به وای‌فای وصل شوید، سپس «بروزرسانی IP» را بزنید.")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Custom SlowDNS / DNSTT Configuration (Only expanded when CUSTOM_DNSTT is chosen)
            if (state.settings.engineType == DnsEngineType.CUSTOM_DNSTT) {
                item {
                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        PnifoxSectionLabel(title = tr("Custom SlowDNS / DNSTT Settings", "تنظیمات DNSTT اختصاصی (سرور شخصی)"))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tr(
                                "Note: Nameserver & PubKey are issued by your own VPS or SlowDNS provider (e.g. OpenTunnel). For keyless 1-tap connect, pick 'One-Tap Auto Tunnel' above.",
                                "نکته: دامنه Nameserver و کلید عمومی متعلق به سرور شما (یا اکانت OpenTunnel / SlowDNS) است. برای اتصال بدون کلید، از بالا «اتصال خودکار» را انتخاب کنید.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = state.settings.nameserver,
                            onValueChange = viewModel::setNameserver,
                            label = { Text("Nameserver Domain (e.g. ns1.example.com)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = state.settings.publicKeyHex,
                            onValueChange = viewModel::setPublicKey,
                            label = { Text("Server Public Key (Hex)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = tr("Inner Tunnel Protocol (behind DNSTT):", "پروتکل داخلی پشت تونل DNS:"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DnsInnerProtocol.entries.forEach { inner ->
                                FilterChip(
                                    selected = state.settings.innerProtocol == inner,
                                    onClick = { viewModel.setInnerProtocol(inner) },
                                    label = { Text(inner.label) },
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        DnsOptionGuidePanel(
                            guide = DnsEducationCatalog.guideForInnerProtocol(state.settings.innerProtocol),
                            isFa = isFa,
                        )

                        AnimatedVisibility(visible = state.settings.innerProtocol == DnsInnerProtocol.SSH) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                                OutlinedTextField(
                                    value = state.settings.sshUsername,
                                    onValueChange = viewModel::setSshUsername,
                                    label = { Text(tr("SSH Username (e.g. from OpenTunnel)", "نام کاربری SSH")) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                )
                                OutlinedTextField(
                                    value = state.settings.sshPassword,
                                    onValueChange = viewModel::setSshPassword,
                                    label = { Text(tr("SSH Password", "رمز عبور SSH")) },
                                    visualTransformation = PasswordVisualTransformation(),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                )
                            }
                        }

                        AnimatedVisibility(visible = state.settings.innerProtocol == DnsInnerProtocol.VLESS) {
                            Column(modifier = Modifier.padding(top = 8.dp)) {
                                OutlinedTextField(
                                    value = state.settings.vlessUri,
                                    onValueChange = viewModel::setVlessUri,
                                    label = { Text("VLESS Link (vless://...)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                )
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

    if (showDnsGuideDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDnsGuideDialog = false },
            title = { Text(tr("DNS Modes & Scanner Guide", "راهنمای بخش DNS و اسکنر")) },
            text = {
                Text(
                    text = tr(
                        "• Auto DNS Firewall Tunnel: Connects automatically via built-in DoH/DoT/AETHER without needing a custom DNSTT server.\n\n• DNSTT Anti-Censorship Tunnel: Tunnels traffic inside encrypted DNS queries (Port 53) for severe shutdowns; use Multi-Frequency (1-8 channels) for better throughput.\n\n• Anti-Sanction DNS Changer: Changes system DNS only (zero speed drop) to bypass sanctions & games (Shecan, Electro, 403, Radar). Does NOT unblock filtered sites like YouTube/Telegram.\n\n• Port-53 Scanner: In DNS Changer mode it ranks real UDP/53 latency for anti-sanction DNSes; in Tunnel modes it detects ISP 10.10.34.x poisoning on filtered domains.",
                        "• نکته کاملاً صادقانه درباره DNS و گیم: تغییر DNS قرار نیست پینگ وسط مچ شما را پایین بیاورد! وقتی وارد مچ می‌شوید، ترافیک بازی مستقیم از مسیر اینترنت و اپراتور خودتان می‌رود. کاربرد واقعی DNS در گیم، دور زدن تحریم لاگین، لانچر، استور و لابی (مثل EA، ولورانت، وارزون، استیم، PSN و Xbox) بدون افت سرعت VPN است.\n\n• فقط تغییر DNS ضدتحریم: بدون VPN و بدون افت سرعت فقط DNS را عوض می‌کند تا تحریم بازی‌ها، هوش مصنوعی و سایت‌های تحریمی باز شود (سایت‌های فیلتر مثل یوتیوب و تلگرام را باز نمی‌کند).\n\n• تونل از فایروال DNS (خودکار) و DNSTT: مخصوص زمان‌های محدودیت شدید اینترنت؛ ترافیک را داخل کوئری‌های DNS رمزنگاری‌شده (پورت ۵۳) می‌فرستد (در DNSTT می‌توانید چندفرکانسه ۱ تا ۸ کانال را فعال کنید).\n\n• اسکنر پورت ۵۳: سرعت پاسخ‌دهی DNSهای ضدتحریم (شکن، الکترو، ۴۰۳، رادار، بگذر...) را رتبه‌بندی می‌کند و مسموم‌سازی اپراتور (10.10.34.x) را هم تشخیص می‌دهد.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showDnsGuideDialog = false }) {
                    Text(tr("Got it", "متوجه شدم"))
                }
            },
        )
    }

    if (showRulesetsSheet) {
        RulesetsBottomSheet(
            appSettings = state.appSettings,
            onUpdateApp = viewModel::updateApp,
            isTunnelConnected = dnsConnected || dnsConnecting,
            onApplyAndReconnect = { showRulesetsSheet = false; viewModel.reconnectDns() },
            onDismiss = { showRulesetsSheet = false },
        )
    }

    if (showServerPicker) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(search, state.presets) {
            val q = search.trim()
            if (q.isEmpty()) state.presets
            else state.presets.filter {
                it.titleEn.contains(q, ignoreCase = true) || it.titleFa.contains(q, ignoreCase = true) ||
                    it.ispHintEn.contains(q, ignoreCase = true) || it.address.contains(q, ignoreCase = true)
            }
        }
        AlertDialog(
            onDismissRequest = { showServerPicker = false },
            title = { Text(tr("Auto Select DNS Server", "انتخاب سرور و اپراتور DNS")) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        leadingIcon = { Icon(Icons.Rounded.Search, null) },
                        label = { Text(tr("Search Network / ISP", "جستجوی شبکه یا سرور")) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyColumn(modifier = Modifier.fillMaxWidth().height(280.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered, key = { it.id }) { preset ->
                            PnifoxCard(
                                contentPadding = 10.dp,
                                containerColor = if (preset.id == state.settings.selectedPresetId) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.clickable {
                                    viewModel.applyPreset(preset)
                                    showServerPicker = false
                                    if (state.settings.engineType == DnsEngineType.CUSTOM_DNSTT) {
                                        showFreqDialog = true
                                    }
                                },
                            ) {
                                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(if (isFa) preset.titleFa else preset.titleEn, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("${if (isFa) preset.ispHintFa else preset.ispHintEn} • ${preset.address}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                    PnifoxBadgePill(text = preset.badge)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showServerPicker = false }) { Text("Close") } },
        )
    }

    if (showFreqDialog) {
        var freq by remember(state.settings.tunnelFrequency) { mutableIntStateOf(state.settings.tunnelFrequency) }
        AlertDialog(
            onDismissRequest = { showFreqDialog = false },
            title = { Text(tr("Number of Tunnel Frequency", "تعداد فرکانس تونل")) },
            text = {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = tr(
                            "Opens parallel DNSTT tunnel channels behind a local TCP load balancer (1–8).",
                            "تعداد کانال‌های موازی واقعی DNSTT را با لودبالانسر محلی تنظیم می‌کند (۱ تا ۸ کانال).",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            IconButton(onClick = { freq = (freq - 1).coerceAtLeast(1) }) { Icon(Icons.Rounded.Remove, contentDescription = "-") }
                            Text(freq.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.width(40.dp))
                            IconButton(onClick = { freq = (freq + 1).coerceAtMost(8) }) { Icon(Icons.Rounded.Add, contentDescription = "+") }
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { viewModel.setTunnelFrequency(freq); showFreqDialog = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { showFreqDialog = false }) { Text("Cancel") } },
        )
    }

    if (showLanQrDialog) {
        val lanIp = state.lanIps.firstOrNull().orEmpty()
        val tgUri = TelegramProxyToolkit.buildTgSocksUri(lanIp.ifBlank { "192.168.43.1" }, state.localSocksPort)
        val qrMatrix = remember(tgUri) { runCatching { ConfigBackupCodec.generateQrMatrix(tgUri, 220) }.getOrNull() }
        AlertDialog(
            onDismissRequest = { showLanQrDialog = false },
            title = { Text(tr("Telegram Hotspot QR (tg://socks)", "کد QR تلگرام برای گوشی خانواده"), fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    if (qrMatrix != null) {
                        QrCodeMatrixCanvas(matrix = qrMatrix, size = 200.dp)
                    }
                    Text(
                        text = tgUri,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = tr(
                            "Scan with another phone's camera (while connected to your Hotspot) or paste this link in Telegram.",
                            "گوشی دوم را به هات‌اسپات وصل کنید و این QR را اسکن کنید یا لینک زیر را داخل تلگرام گوشی دوم بفرستید و لمس کنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                Button(onClick = { clipboard.setText(AnnotatedString(tgUri)); showLanQrDialog = false }) {
                    Text(tr("Copy Link", "کپی لینک"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLanQrDialog = false }) {
                    Text(tr("Close", "بستن"))
                }
            },
        )
    }
}

@Composable
private fun DnsOptionGuidePanel(
    guide: DnsOptionGuide,
    isFa: Boolean,
) {
    var expanded by remember(guide.titleEn) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {},
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Info, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Text(
                        text = if (isFa) "${guide.titleFa}: ${guide.bestForFa}" else "${guide.titleEn}: ${guide.bestForEn}",
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = if (expanded) 5 else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = tr("Toggle guide details", "باز و بسته کردن راهنما"),
                    modifier = Modifier.size(18.dp),
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).semantics(mergeDescendants = true) {},
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = if (isFa) "• چه زمانی به کارت نمی‌آید: ${guide.notForFa}" else "• When NOT needed: ${guide.notForEn}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFF59E0B),
                    )
                    Text(
                        text = if (isFa) "• مزایا: ${guide.prosFa}" else "• Pros: ${guide.prosEn}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF10B981),
                    )
                    Text(
                        text = if (isFa) "• معایب: ${guide.consFa}" else "• Cons: ${guide.consEn}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
