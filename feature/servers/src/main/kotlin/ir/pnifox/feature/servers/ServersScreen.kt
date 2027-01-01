package ir.pnifox.feature.servers

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.network.ConfigShareExporter
import ir.pnifox.core.ui.PnifoxPrimaryButton
import ir.pnifox.core.ui.PnifoxSecondaryButton
import ir.pnifox.core.ui.PnifoxSpatialTokens
import ir.pnifox.core.ui.QrCodeMatrixCanvas
import ir.pnifox.core.ui.SpatialEmptyState
import ir.pnifox.core.ui.SpatialSettingDivider
import ir.pnifox.core.ui.SpatialTechnicalValueRow
import kotlinx.coroutines.launch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import ir.pnifox.core.network.ShareLinkParser
import ir.pnifox.core.ui.PnifoxSwitchRow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionMode
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import ir.pnifox.core.model.TransportMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.FoxConnectionMascot
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxConnectButton
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.RulesetsBottomSheet
import ir.pnifox.core.ui.TunnelTelemetryRow
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr

@Composable
fun ServersRoute(
    onNavigateScanner: () -> Unit = {},
    onNavigateDns: () -> Unit = {},
    viewModel: ServersViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    var showImportDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showRulesetsSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var editingProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var sharingProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var backupQrToken by remember { mutableStateOf("") }
    var backupJsonText by remember { mutableStateOf("") }
    var backupPasteInput by remember { mutableStateOf("") }
    val coroutineScope = rememberCoroutineScope()

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { viewModel.importShareLinks(it) }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.startServerAfterPermission()
        }
    }

    val onConnectServer = {
        val isServerActive = (state.tunnelState is TunnelState.Connected && (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.SERVER) ||
            (state.tunnelState is TunnelState.Connecting && (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.SERVER)
        if (!isServerActive && state.appSettings.connectionMode == ConnectionMode.VPN) {
            val perm = viewModel.prepareVpnIntent()
            if (perm != null) {
                val launched = runCatching { vpnPermissionLauncher.launch(perm) }.isSuccess
                if (!launched) viewModel.toggleServerConnection()
            } else {
                viewModel.toggleServerConnection()
            }
        } else {
            viewModel.toggleServerConnection()
        }
    }

    val srvConnected = state.tunnelState is TunnelState.Connected && (state.tunnelState as TunnelState.Connected).section == ActiveSectionEngine.SERVER
    val srvConnecting = state.tunnelState is TunnelState.Connecting && (state.tunnelState as TunnelState.Connecting).section == ActiveSectionEngine.SERVER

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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = tr("Custom Servers", "اتصال با سرور دلخواه"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)),
                        modifier = Modifier.clickable { showRulesetsSheet = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Shield, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Rules", "قوانین"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    FilterChip(
                        selected = state.appSettings.transportMode == TransportMode.FRAGMENT,
                        onClick = viewModel::toggleFragmentMode,
                        label = { Text("Fragment") },
                    )
                }
            }

            // Dedicated Server Connection Card
            item {
                PnifoxCard(highlighted = srvConnected || srvConnecting, contentPadding = metrics.cardPadding) {
                    FoxConnectionMascot(
                        tunnelState = state.tunnelState,
                        section = ActiveSectionEngine.SERVER,
                        onSuggestionClick = { action ->
                            viewModel.applyRecoveryAction(action, onNavigateScanner, onNavigateDns)
                        },
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = state.activeProfile?.name ?: tr("No server selected", "هیچ سروری انتخاب نشده"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = state.activeProfile?.let { "${it.protocol.displayName} • ${it.address}:${it.port}" }
                                    ?: tr("Import a VLESS / VMess / Trojan / Hy2 / MASQUE config below", "یک لینک یا فایل JSON کانفیگ وارد و انتخاب کنید"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        PnifoxConnectButton(
                            isConnected = srvConnected,
                            isConnecting = srvConnecting,
                            onClick = { onConnectServer() },
                            size = 76.dp,
                            contentDescription = "Connect Server",
                        )
                    }
                }
            }

            // Live Download / Upload Speed + Real Delay Ping Row
            item {
                val livePing = if (srvConnected) {
                    (state.tunnelState as? TunnelState.Connected)?.pingMs ?: state.activeProfile?.lastPingMs
                } else {
                    state.activeProfile?.lastPingMs
                }
                val srvConn = (state.tunnelState as? TunnelState.Connected)?.takeIf {
                    it.section == ActiveSectionEngine.SERVER
                }
                TunnelTelemetryRow(
                    rxSpeedBps = if (srvConnected) state.rxSpeedBps else 0L,
                    txSpeedBps = if (srvConnected) state.txSpeedBps else 0L,
                    sessionRxBytes = if (srvConnected) state.sessionRxBytes else 0L,
                    sessionTxBytes = if (srvConnected) state.sessionTxBytes else 0L,
                    pingMs = livePing,
                    modeLabel = if (isFa) state.appSettings.connectionMode.labelFa else state.appSettings.connectionMode.labelEn,
                    isConnectedForSection = srvConnected,
                    isTestingPing = state.isTestingActivePing,
                    onRetestPing = viewModel::testActiveRealPing,
                    exitIp = if (srvConnected) srvConn?.exitIp.orEmpty() else "",
                    exitLocation = if (srvConnected) srvConn?.exitLocation.orEmpty() else "",
                    networkChangeSummary = if (srvConnected) srvConn?.networkChangeSummary.orEmpty() else "",
                )
            }

            // Live Core Log Viewer for Servers Tab
// Clean Labeled Action Dock (zero overlapping icon-only buttons)
            item {
                PnifoxCard(contentPadding = 12.dp) {
                    val compactPad = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PnifoxPrimaryButton(
                            text = tr("Add", "افزودن"),
                            icon = Icons.Rounded.Add,
                            onClick = { showImportDialog = true },
                            modifier = Modifier.weight(1f),
                        )
                        val qrPrompt = tr("Scan Config or Backup QR", "اسکن QR کانفیگ یا بکاپ")
                        PnifoxSecondaryButton(
                            text = tr("Scan QR", "اسکن QR"),
                            icon = Icons.Rounded.QrCodeScanner,
                            onClick = {
                                runCatching {
                                    qrLauncher.launch(ScanOptions().apply {
                                        setPrompt(qrPrompt)
                                        setBeepEnabled(false)
                                    })
                                }.onFailure { err ->
                                    android.widget.Toast.makeText(
                                        context,
                                        err.message ?: "QR scanner unavailable",
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedButton(
                            onClick = { showSubDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = compactPad,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Link, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Subscription", "اشتراک"), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        OutlinedButton(
                            onClick = viewModel::refreshAllSubscriptions,
                            enabled = !state.isRefreshingSubs,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = compactPad,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Sync Subs", "بروزرسانی"), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        OutlinedButton(
                            onClick = {
                                coroutineScope.launch {
                                    backupQrToken = viewModel.exportBackupQrToken()
                                    backupJsonText = viewModel.exportBackupJson()
                                    backupPasteInput = ""
                                    showBackupDialog = true
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = compactPad,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.QrCode2, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Backup", "بکاپ"), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PnifoxSecondaryButton(
                            text = tr("TCP Ping", "پینگ TCP"),
                            icon = Icons.Rounded.NetworkCheck,
                            enabled = !state.isTestingAllPings && state.profiles.isNotEmpty(),
                            onClick = { viewModel.pingAllProfiles(useRealDelay = false) },
                            modifier = Modifier.weight(1f),
                        )
                        PnifoxSecondaryButton(
                            text = if (state.isTestingAllPings) tr("Stop", "توقف") else tr("Real Ping", "پینگ واقعی"),
                            icon = Icons.Rounded.Speed,
                            enabled = state.profiles.isNotEmpty(),
                            accentTint = if (state.isTestingAllPings) PnifoxSpatialTokens.Warning else MaterialTheme.colorScheme.secondary,
                            onClick = { viewModel.pingAllProfiles(useRealDelay = true) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::sortServersByFastest,
                            enabled = state.profiles.size > 1,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = compactPad,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.SwapVert, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Sort Fastest", "مرتب‌سازی سریع"), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                        OutlinedButton(
                            onClick = viewModel::removeDeadProfiles,
                            enabled = state.profiles.any { (it.lastPingMs ?: 0) < 0 },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = compactPad,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.CleaningServices, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Remove Dead", "حذف خراب‌ها"), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = viewModel::importPublicFreeConfigs,
                            enabled = !state.isRefreshingSubs,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = compactPad,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Dns, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (state.isRefreshingSubs) tr("Testing...", "در حال تست...") else tr("4 Free Servers", "۴ سرور رایگان"),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                        OutlinedButton(
                            onClick = { confirmDeleteAll = true },
                            enabled = state.profiles.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = compactPad,
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Delete All", "حذف همه"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            if (!state.statusMessage.isNullOrBlank()) {
                item {
                    PnifoxCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentPadding = 12.dp,
                        modifier = Modifier.clickable { viewModel.dismissMessage() },
                    ) {
                        Text(state.statusMessage.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ServerCategory.entries) { category ->
                        FilterChip(
                            selected = state.selectedCategory == category,
                            onClick = { viewModel.selectCategory(category) },
                            label = { Text(if (isFa) category.labelFa else category.labelEn) },
                        )
                    }
                }
            }

            if (state.selectedCategory == ServerCategory.SUBSCRIPTIONS && state.subscriptions.isNotEmpty()) {
                item { PnifoxSectionLabel(title = "Subscriptions (${state.subscriptions.size})") }
                items(state.subscriptions, key = { "sub_${it.id}" }) { sub ->
                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${sub.name} (${sub.profileCount})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(sub.url, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { viewModel.deleteSubscription(sub.id) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
                            }
                        }
                    }
                }
            }

            if (state.profiles.isEmpty()) {
                item {
                    SpatialEmptyState(
                        icon = Icons.Rounded.Dns,
                        title = tr("No server profiles added yet", "هنوز سروری اضافه نشده است"),
                        subtitle = tr(
                            "Tap Import, Scan QR, or restore a pnifox cross-device JSON/QR backup to add VLESS, Reality, VMess, Trojan, Hy2, or WireGuard configs.",
                            "از دکمه افزودن، اسکن QR یا بازیابی بکاپ JSON/QR برای وارد کردن کانفیگ‌ها (VLESS / MASQUE / Hy2 / WG) استفاده کنید.",
                        ),
                        actionLabel = tr("Import Configs", "افزودن کانفیگ"),
                        onAction = { showImportDialog = true },
                    )
                }
            } else {
                items(state.profiles, key = { it.id }) { profile ->
                    val isSelected = profile.id == state.activeProfile?.id
                    val isTestingThis = profile.id in state.pingingProfileIds
                    ServerProfileCard(
                        profile = profile,
                        selected = isSelected,
                        isTestingPing = isTestingThis,
                        cardPadding = metrics.cardPadding,
                        onSelect = { viewModel.selectProfile(profile) },
                        onPing = { viewModel.pingProfile(profile) },
                        onShare = { sharingProfile = profile },
                        onEdit = { editingProfile = profile },
                        onToggleSpoof = { viewModel.toggleSoldierSpoof(profile) },
                        onUpdateAetherPsiphon = { enabled, country ->
                            viewModel.updateAetherPsiphonChain(profile, enabled, country)
                        },
                        onTogglePin = { viewModel.togglePin(profile) },
                        onDelete = { viewModel.deleteProfile(profile.id) },
                    )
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
        RulesetsBottomSheet(
            appSettings = state.appSettings,
            onUpdateApp = viewModel::updateApp,
            isTunnelConnected = srvConnected || srvConnecting,
            onApplyAndReconnect = { showRulesetsSheet = false; viewModel.reconnectServer() },
            onDismiss = { showRulesetsSheet = false },
        )
    }

    if (showImportDialog) {
        var rawInput by remember { mutableStateOf(clipboard.getText()?.text.orEmpty()) }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(tr("Import Configs (URI / Base64 / JSON)", "ورود کانفیگ (لینک یا JSON)")) },
            text = {
                OutlinedTextField(
                    value = rawInput,
                    onValueChange = { rawInput = it },
                    label = { Text("vless://  vmess://  trojan://  hy2://  or {\"outbounds\":...}") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.importShareLinks(rawInput); showImportDialog = false }) {
                    Text(tr("Save Servers", "ثبت سرورها"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) { Text(tr("Cancel", "انصراف")) }
            },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text(tr("Delete all servers?", "حذف همه سرورها؟")) },
            text = { Text(tr("All ${state.profiles.size} imported server profiles will be permanently removed.", "تمام ${state.profiles.size} سرور موجود در لیست به صورت همزمان حذف خواهند شد.")) },
            confirmButton = {
                Button(onClick = { viewModel.deleteAllProfiles(); confirmDeleteAll = false }) {
                    Text(tr("Delete All", "حذف همه"))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAll = false }) { Text(tr("Cancel", "انصراف")) }
            },
        )
    }

    if (showSubDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSubDialog = false },
            title = { Text(tr("Add Subscription URL", "افزودن لینک اشتراک")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(tr("Name", "نام اشتراک")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("https://...") }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.addSubscription(name, url); showSubDialog = false }) {
                    Text(tr("Save & Sync", "ذخیره و همگام‌سازی"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubDialog = false }) { Text(tr("Cancel", "انصراف")) }
            },
        )
    }

    sharingProfile?.let { profile ->
        var shareTab by remember(profile.id) { mutableStateOf(0) } // 0=URI, 1=QR, 2=JSON
        val shareUri = remember(profile) { ConfigShareExporter.exportUri(profile) }
        val exportedJson = remember(profile, state.appSettings) { ConfigShareExporter.exportCoreJson(profile, state.appSettings) }
        val qrMatrix = remember(shareUri) {
            if (shareUri.length <= 2400) runCatching { ConfigBackupCodec.generateQrMatrix(shareUri, 240) }.getOrNull() else null
        }
        val shareTextViaIntent: (String, String) -> Unit = { title, payload ->
            runCatching {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, title)
                    putExtra(Intent.EXTRA_TEXT, payload)
                }
                context.startActivity(Intent.createChooser(intent, title))
            }
        }
        AlertDialog(
            onDismissRequest = { sharingProfile = null },
            title = {
                Text(
                    text = tr("Share / Export: ${profile.name}", "اشتراک‌گذاری: ${profile.name}"),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = shareTab == 0,
                            onClick = { shareTab = 0 },
                            label = { Text(tr("URI Link", "لینک"), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = shareTab == 1,
                            onClick = { shareTab = 1 },
                            label = { Text(tr("QR Code", "کد QR"), style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = shareTab == 2,
                            onClick = { shareTab = 2 },
                            label = { Text("JSON", style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    when (shareTab) {
                        0 -> {
                            Text(
                                text = tr(
                                    "Standard link compatible with all major proxy clients.",
                                    "لینک استاندارد قابل ایمپورت در همه کلاینت‌های پروکسی.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = shareUri,
                                onValueChange = {},
                                readOnly = true,
                                minLines = 3,
                                maxLines = 6,
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(shareUri))
                                        sharingProfile = null
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("Copy", "کپی لینک"))
                                }
                                OutlinedButton(
                                    onClick = { shareTextViaIntent(profile.name, shareUri) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("Send", "ارسال"))
                                }
                            }
                        }
                        1 -> {
                            if (qrMatrix != null) {
                                QrCodeMatrixCanvas(matrix = qrMatrix, size = 210.dp)
                                Text(
                                    text = tr("Scan with another phone to import this server directly.", "با گوشی دوستت اسکن کن تا کانفیگ مستقیم اضافه بشه."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                Text(
                                    text = tr("Config is too long for QR — use URI Link or JSON tab.", "طول این کانفیگ برای QR زیاده؛ از تب لینک یا JSON استفاده کن."),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = PnifoxSpatialTokens.Warning,
                                )
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { clipboard.setText(AnnotatedString(shareUri)) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("Copy URI", "کپی لینک"))
                                }
                                OutlinedButton(
                                    onClick = { shareTextViaIntent(profile.name, shareUri) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("Send", "ارسال"))
                                }
                            }
                        }
                        else -> {
                            Text(
                                text = tr(
                                    "Full ${exportedJson.engineLabel} configuration ready to paste or share.",
                                    "خروجی کامل ${exportedJson.engineLabel} آماده کپی یا ارسال برای کلاینت‌های دیگر.",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            OutlinedTextField(
                                value = exportedJson.json,
                                onValueChange = {},
                                readOnly = true,
                                minLines = 5,
                                maxLines = 9,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(exportedJson.json))
                                        sharingProfile = null
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Code, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("Copy JSON", "کپی JSON"))
                                }
                                OutlinedButton(
                                    onClick = { shareTextViaIntent(ConfigShareExporter.suggestedFilename(profile, "json"), exportedJson.json) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr("Send JSON", "ارسال"))
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { sharingProfile = null }) {
                    Text(tr("Close", "بستن"))
                }
            },
        )
    }

    editingProfile?.let { targetProfile ->
        EditServerProfileDialog(
            profile = targetProfile,
            onSaveQuick = { name, addr, port, secret, sni, transport, path, fp, pubKey, shortId, frag, spoof, fakeSni ->
                viewModel.saveQuickEditedProfile(
                    existing = targetProfile,
                    name = name,
                    address = addr,
                    port = port,
                    secret = secret,
                    sni = sni,
                    transport = transport,
                    pathOrServiceName = path,
                    tlsFingerprint = fp,
                    realityPublicKey = pubKey,
                    realityShortId = shortId,
                    fragmentEnabled = frag,
                    spoofLocalhost40443 = spoof,
                    spoofFakeSni = fakeSni,
                )
                editingProfile = null
            },
            onSaveRawJson = { jsonText, onResult ->
                viewModel.saveRawJsonEditedProfile(targetProfile, jsonText) { res ->
                    onResult(res)
                    if (res.isSuccess) editingProfile = null
                }
            },
            onDismiss = { editingProfile = null },
        )
    }

    if (showBackupDialog) {
        val qrMatrix = remember(backupQrToken) {
            runCatching { ConfigBackupCodec.generateQrMatrix(backupQrToken, 220) }.getOrNull()
        }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(tr("Cross-Device Backup (QR / JSON)", "بکاپ و انتقال سرورها (QR / JSON)"), fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (qrMatrix != null && backupQrToken.length <= 2900) {
                        QrCodeMatrixCanvas(matrix = qrMatrix, size = 196.dp)
                        Text(
                            text = tr("Scan with another pnifox phone/PC, or copy token/JSON below.", "با گوشی یا ویندوز pnifox اسکن کنید یا توکن/JSON زیر را کپی کنید."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = tr("Too large for a single QR code; copy full JSON or compact token below.", "به دلیل تعداد زیاد سرورها، از توکن یا فایل متنی JSON زیر استفاده کنید."),
                            style = MaterialTheme.typography.bodySmall,
                            color = PnifoxSpatialTokens.Warning,
                        )
                    }
                    SpatialTechnicalValueRow(
                        label = tr("Share Token (pnifox://backup/...)", "توکن فشرده بکاپ"),
                        value = backupQrToken,
                    )
                    PnifoxSecondaryButton(
                        text = tr("Copy Full JSON", "کپی کامل JSON"),
                        icon = Icons.Rounded.ContentCopy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { clipboard.setText(AnnotatedString(backupJsonText)) },
                    )
                    SpatialSettingDivider()
                    OutlinedTextField(
                        value = backupPasteInput,
                        onValueChange = { backupPasteInput = it },
                        label = { Text(tr("Paste JSON or pnifox://backup token", "جای‌گذاری بکاپ JSON یا توکن")) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                    )
                }
            },
            confirmButton = {
                PnifoxPrimaryButton(
                    text = tr("Restore Backup", "بازیابی بکاپ"),
                    enabled = backupPasteInput.isNotBlank(),
                    onClick = {
                        viewModel.importBackup(backupPasteInput)
                        showBackupDialog = false
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text(tr("Close", "بستن")) }
            },
        )
    }
}

@Composable
private fun EditServerProfileDialog(
    profile: ProxyProfile,
    onSaveQuick: (
        name: String,
        address: String,
        port: Int,
        secret: String,
        sni: String,
        transport: String,
        pathOrServiceName: String,
        tlsFingerprint: String,
        realityPublicKey: String,
        realityShortId: String,
        fragmentEnabled: Boolean,
        spoofLocalhost40443: Boolean,
        spoofFakeSni: String,
    ) -> Unit,
    onSaveRawJson: (String, (Result<Unit>) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    val isJsonConfig = remember(profile.id, profile.rawUri) { profile.rawUri.trimStart().startsWith("{") }
    var useRawTab by remember { mutableStateOf(false) }

    var name by remember(profile.id) { mutableStateOf(profile.name) }
    var address by remember(profile.id) { mutableStateOf(profile.address) }
    var portText by remember(profile.id) { mutableStateOf(profile.port.toString()) }
    var secret by remember(profile.id) { mutableStateOf(profile.secret) }
    var sni by remember(profile.id) { mutableStateOf(profile.sni) }
    var transport by remember(profile.id) { mutableStateOf(profile.transport) }
    var path by remember(profile.id) { mutableStateOf(profile.pathOrServiceName) }
    var fingerprint by remember(profile.id) { mutableStateOf(profile.tlsFingerprint) }
    var realityPub by remember(profile.id) { mutableStateOf(profile.realityPublicKey) }
    var realitySid by remember(profile.id) { mutableStateOf(profile.realityShortId) }
    var fragmentEnabled by remember(profile.id) { mutableStateOf(profile.fragmentEnabled) }
    var spoofEnabled by remember(profile.id) { mutableStateOf(profile.spoofLocalhost40443) }
    var spoofFakeSni by remember(profile.id) { mutableStateOf(profile.spoofFakeSni) }
    var rawJsonText by remember(profile.id) {
        mutableStateOf(if (isJsonConfig) ShareLinkParser.formatPrettyJson(profile.rawUri) else "")
    }
    var jsonError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Edit Server & SNI Config", "ویرایش سرور و تنظیمات SNI"), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isJsonConfig) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !useRawTab,
                            onClick = { useRawTab = false },
                            label = { Text(tr("Quick Fields", "ویرایش سریع")) },
                            modifier = Modifier.weight(1f),
                        )
                        FilterChip(
                            selected = useRawTab,
                            onClick = { useRawTab = true },
                            label = { Text("Raw JSON") },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (isJsonConfig && useRawTab) {
                    OutlinedTextField(
                        value = rawJsonText,
                        onValueChange = { rawJsonText = it; jsonError = null },
                        label = { Text("Xray / MASQUE JSON") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        minLines = 10,
                        maxLines = 16,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (!jsonError.isNullOrBlank()) {
                        Text(
                            text = jsonError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                } else {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(tr("Name / Remarks", "نام سرور")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(tr("Address / IP", "آدرس / آی‌پی")) }, singleLine = true, modifier = Modifier.weight(1.7f), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                        OutlinedTextField(value = portText, onValueChange = { portText = it.filter(Char::isDigit) }, label = { Text(tr("Port", "پورت")) }, singleLine = true, modifier = Modifier.weight(0.9f), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                    }
                    OutlinedTextField(value = sni, onValueChange = { sni = it }, label = { Text("SNI / ServerName") }, placeholder = { Text("www.cloudflare.com") }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                    if (spoofEnabled || !isJsonConfig) {
                        OutlinedTextField(
                            value = spoofFakeSni,
                            onValueChange = { spoofFakeSni = it },
                            label = { Text(tr("SNI Spoof 40443 Fake SNI (optional)", "SNI جعلی برای تونل 40443 (اختیاری)")) },
                            placeholder = { Text(sni.ifBlank { "www.cloudflare.com" }) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                        )
                    }
                    OutlinedTextField(value = secret, onValueChange = { secret = it }, label = { Text(tr("UUID / Password / Key", "کد UUID یا رمز")) }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = transport, onValueChange = { transport = it }, label = { Text(tr("Transport", "انتقال")) }, singleLine = true, modifier = Modifier.weight(1f), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                        OutlinedTextField(value = fingerprint, onValueChange = { fingerprint = it }, label = { Text(tr("Fingerprint", "اثرانگشت")) }, singleLine = true, modifier = Modifier.weight(1f), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                    }
                    OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text(tr("Path / ServiceName", "مسیر WS یا gRPC")) }, singleLine = true, modifier = Modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                    if (realityPub.isNotBlank() || transport.equals("tcp", ignoreCase = true) || profile.protocol.name == "VLESS") {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = realityPub, onValueChange = { realityPub = it }, label = { Text("Reality PubKey") }, singleLine = true, modifier = Modifier.weight(1.4f), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                            OutlinedTextField(value = realitySid, onValueChange = { realitySid = it }, label = { Text("ShortId") }, singleLine = true, modifier = Modifier.weight(0.8f), textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr))
                        }
                    }
                    PnifoxSwitchRow(
                        title = tr("TLS Fragment", "قطعه‌قطعه کردن TLS"),
                        checked = fragmentEnabled,
                        onCheckedChange = { fragmentEnabled = it },
                    )
                    if (!isJsonConfig) {
                        PnifoxSwitchRow(
                            title = tr("Enable SNI Spoof (127.0.0.1:40443)", "فعال‌سازی SNI Spoof روی پورت 40443"),
                            checked = spoofEnabled,
                            onCheckedChange = { spoofEnabled = it },
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (isJsonConfig && useRawTab) {
                        onSaveRawJson(rawJsonText) { res ->
                            res.onFailure { jsonError = it.message ?: "Invalid JSON config" }
                        }
                    } else {
                        val parsedPort = portText.toIntOrNull()?.coerceIn(1, 65535) ?: profile.port
                        onSaveQuick(
                            name,
                            address,
                            parsedPort,
                            secret,
                            sni,
                            transport,
                            path,
                            fingerprint,
                            realityPub,
                            realitySid,
                            fragmentEnabled,
                            spoofEnabled,
                            spoofFakeSni,
                        )
                    }
                },
            ) {
                Text(tr("Save Changes", "ذخیره تغییرات"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "انصراف")) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ServerProfileCard(
    profile: ProxyProfile,
    selected: Boolean,
    isTestingPing: Boolean,
    cardPadding: androidx.compose.ui.unit.Dp,
    onSelect: () -> Unit,
    onPing: () -> Unit,
    onShare: () -> Unit,
    onEdit: () -> Unit,
    onToggleSpoof: () -> Unit,
    onUpdateAetherPsiphon: (Boolean, String) -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit,
) {
    val aetherPayload = remember(profile.protocol, profile.rawUri) {
        if (profile.protocol == ProxyProtocol.AETHER) {
            ShareLinkParser.decodeAetherSharePayload(profile.rawUri)
        } else {
            null
        }
    }
    var showCountryDialog by remember(profile.id) { mutableStateOf(false) }
    PnifoxCard(
        highlighted = selected,
        containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.11f) else PnifoxSpatialTokens.GlassSurface,
        contentPadding = cardPadding,
        modifier = Modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary,
                                    PnifoxSpatialTokens.AccentCyan,
                                ),
                            ),
                        ),
                )
                Spacer(Modifier.width(10.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val detectedCountry = remember(profile.name) {
                        ir.pnifox.core.model.CountryFlagHelper.extractCountryCode(profile.name)
                    }
                    if (detectedCountry != null) {
                        ir.pnifox.core.ui.PnifoxCountryFlag(
                            locationOrCode = detectedCountry,
                            width = 22.dp,
                            height = 16.dp,
                        )
                    }
                    PnifoxBadgePill(
                        text = profile.protocol.displayName,
                        containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    val pingLabel = when {
                        isTestingPing -> tr("Testing...", "تست...")
                        profile.lastPingMs == null -> if (selected) tr("Selected", "فعال") else tr("Select", "انتخاب")
                        profile.lastPingMs!! < 0 -> tr("Timeout", "تایم‌اوت")
                        else -> "\u2066${profile.lastPingMs} ms\u2069"
                    }
                    val pingColor = when {
                        profile.lastPingMs != null && profile.lastPingMs!! in 1..250 -> PnifoxSpatialTokens.Success
                        profile.lastPingMs != null && profile.lastPingMs!! > 250 -> PnifoxSpatialTokens.Warning
                        profile.lastPingMs != null && profile.lastPingMs!! < 0 -> PnifoxSpatialTokens.Error
                        else -> MaterialTheme.colorScheme.primary
                    }
                    PnifoxBadgePill(
                        text = pingLabel,
                        containerColor = pingColor.copy(alpha = 0.16f),
                        contentColor = pingColor,
                    )
                }

                val hostPort = if (profile.address.contains(':') && !profile.address.startsWith("[")) {
                    "[${profile.address}]:${profile.port}"
                } else {
                    "${profile.address}:${profile.port}"
                }
                Text(
                    text = if (profile.spoofLocalhost40443) {
                        "\u2066127.0.0.1:40443 (SNI Spoof) <- $hostPort\u2069"
                    } else {
                        "\u2066$hostPort • ${profile.transport.uppercase()}\u2069"
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontFeatureSettings = "tnum",
                        textDirection = androidx.compose.ui.text.style.TextDirection.Ltr,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                if (aetherPayload != null && !aetherPayload.psiphonMode.isStandalone) {
                    val isFaCard = LocalAppLanguage.current == AppLanguage.PERSIAN
                    val activeRegion = ir.pnifox.core.model.PnifoxRegionsCatalog.findByCode(aetherPayload.psiphonExitCountry)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        FilterChip(
                            selected = aetherPayload.psiphonEnabled,
                            onClick = {
                                onUpdateAetherPsiphon(
                                    !aetherPayload.psiphonEnabled,
                                    aetherPayload.psiphonExitCountry.ifBlank { "AUTO" },
                                )
                            },
                            label = {
                                Text(
                                    text = if (aetherPayload.psiphonEnabled) {
                                        tr("Psiphon Chain: ON", "زنجیره سایفون: روشن")
                                    } else {
                                        tr("+ Chain Psiphon", "+ زنجیره سایفون")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                        if (aetherPayload.psiphonEnabled) {
                            FilterChip(
                                selected = true,
                                onClick = { showCountryDialog = true },
                                leadingIcon = {
                                    ir.pnifox.core.ui.PnifoxCountryFlag(
                                        locationOrCode = activeRegion.code,
                                        width = 18.dp,
                                        height = 13.dp,
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (isFaCard) "${activeRegion.nameFa} (${activeRegion.code})" else "${activeRegion.nameEn} (${activeRegion.code})",
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }
                    }
                }

                val btnPad = PaddingValues(horizontal = 8.dp, vertical = 6.dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = profile.spoofLocalhost40443,
                        onClick = onToggleSpoof,
                        label = { Text("Spoof 40443", style = MaterialTheme.typography.labelSmall) },
                    )
                    OutlinedButton(
                        onClick = onShare,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Share", "اشتراک"), style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = onPing,
                        enabled = !isTestingPing,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f),
                    ) {
                        if (isTestingPing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(14.dp))
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Ping", "پینگ"), style = MaterialTheme.typography.labelSmall)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onEdit,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Edit, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Edit", "ویرایش"), style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = onTogglePin,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Rounded.PushPin,
                            null,
                            tint = if (profile.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (profile.isPinned) tr("Pinned", "پین‌شده") else tr("Pin", "پین"),
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    OutlinedButton(
                        onClick = onDelete,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = btnPad,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Delete", "حذف"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }

    if (showCountryDialog && aetherPayload != null) {
        val isFaDlg = LocalAppLanguage.current == AppLanguage.PERSIAN
        val regions = ir.pnifox.core.model.PnifoxRegionsCatalog.psiphonOnly()
        AlertDialog(
            onDismissRequest = { showCountryDialog = false },
            title = {
                Text(
                    text = tr("Exit Country for ${profile.name}", "کشور خروجی برای ${profile.name}"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    regions.forEach { reg ->
                        val isCurrent = reg.code.equals(aetherPayload.psiphonExitCountry, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onUpdateAetherPsiphon(true, reg.code)
                                    showCountryDialog = false
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ir.pnifox.core.ui.PnifoxCountryFlag(locationOrCode = reg.code, width = 24.dp, height = 17.dp)
                                Text(
                                    text = if (isFaDlg) reg.nameFa else reg.nameEn,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = reg.code,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCountryDialog = false }) {
                    Text(tr("Close", "بستن"))
                }
            },
        )
    }
}
