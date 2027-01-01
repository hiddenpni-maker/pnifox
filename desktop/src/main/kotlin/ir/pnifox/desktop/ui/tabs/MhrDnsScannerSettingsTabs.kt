package ir.pnifox.desktop.ui.tabs

import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.rounded.Dns
import ir.pnifox.core.model.GlobalDnsCatalog
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.desktop.ui.DesktopPrimaryButton
import ir.pnifox.desktop.ui.DesktopQrMatrixCanvas
import ir.pnifox.desktop.ui.DesktopSecondaryButton
import ir.pnifox.desktop.ui.DesktopSettingDivider
import ir.pnifox.desktop.ui.DesktopSpatialTokens
import ir.pnifox.desktop.ui.DesktopThemeStudioSection
import ir.pnifox.desktop.ui.DesktopTechnicalCopyRow
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.AccentColorPref
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.DnsEducationCatalog
import ir.pnifox.core.model.DnsEngineType
import ir.pnifox.core.model.DnsInnerProtocol
import ir.pnifox.core.model.DnsOptionGuide
import ir.pnifox.core.model.DnsTunnelMode
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.MhrDefaultSniPool
import ir.pnifox.core.model.MhrMode
import ir.pnifox.core.model.PnifoxUsageGuideCatalog
import ir.pnifox.core.model.ScanStyle
import ir.pnifox.core.model.ThemeModePref
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.model.UpdateCheckState
import ir.pnifox.desktop.core.WindowsPrivilegeHelper
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.ui.DesktopBadgePill
import ir.pnifox.desktop.ui.DesktopCard
import ir.pnifox.desktop.ui.DesktopScrollableLazyColumn
import ir.pnifox.desktop.ui.DesktopScrollableColumn
import ir.pnifox.desktop.ui.DesktopConnectButton
import ir.pnifox.desktop.ui.DesktopDropdownButton
import ir.pnifox.desktop.ui.DesktopFoxMascot
import ir.pnifox.desktop.ui.DesktopStateHolder
import ir.pnifox.desktop.ui.DesktopSwitchRow
import ir.pnifox.core.vpn.BlackoutDiagnosisLevel
import ir.pnifox.core.vpn.DnsLeakStatus
import ir.pnifox.core.vpn.DnsRangePresetId
import ir.pnifox.core.vpn.DnsScanGoal
import ir.pnifox.core.vpn.DnsScanProtocol
import ir.pnifox.core.vpn.MhrConfigBuilder
import ir.pnifox.core.vpn.TelegramProxyToolkit
import ir.pnifox.desktop.ui.DesktopUiState
import ir.pnifox.desktop.ui.LocalDesktopLanguage
import ir.pnifox.desktop.ui.dtr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MhrDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    val mhr = state.persisted.mhrSettings
    val isConnected = state.tunnelState is TunnelState.Connected && state.tunnelState.section == ActiveSectionEngine.MHR
    val isConnecting = state.tunnelState is TunnelState.Connecting && state.tunnelState.section == ActiveSectionEngine.MHR

    var scriptInput by remember { mutableStateOf("") }
    var customSni by remember { mutableStateOf("") }
    var showImportDialog by remember { mutableStateOf(false) }

    DesktopScrollableLazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY &&
                !mhr.proxyOnly &&
                !state.persisted.tunPromptDismissed
            DesktopCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopFoxMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.MHR,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.MHR) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.MHR) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            MhrMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = mhr.mode == mode,
                                    onClick = { holder.updateMhr { it.copy(mode = mode) } },
                                    label = { Text(if (isFa) mode.labelFa else mode.labelEn) },
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(if (isFa) mhr.mode.descFa else mhr.mode.descEn, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.MHR) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { showImportDialog = true }, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.ContentPaste, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("Import mhrv-rs://", "ورود کانفیگ"))
                    }
                    val shareCopiedMsg = dtr("Copied mhrv-rs:// share link.", "لینک mhrv-rs:// کپی شد.")
                    OutlinedButton(onClick = {
                        runCatching { clipboard.setText(AnnotatedString(holder.exportMhrShareLink())) }
                        holder.setBanner(shareCopiedMsg)
                    }, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("Copy Share Link", "کپی لینک اشتراک"))
                    }
                    if (mhr.mode == MhrMode.TUNNEL) {
                        DesktopBadgePill(
                            text = dtr("Zero-CA Tunnel ✓", "تونل بدون نیاز به گواهی ✓"),
                            containerColor = Color(0xFF10B981).copy(alpha = 0.16f),
                            contentColor = Color(0xFF10B981),
                        )
                    }
                    DesktopBadgePill(
                        text = if (state.isMhrCaInstalled) dtr("MITM CA Installed ✓", "گواهی CA نصب است ✓") else dtr("CA Not Installed", "گواهی نصب نیست"),
                        containerColor = if (state.isMhrCaInstalled) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (state.isMhrCaInstalled) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(onClick = { holder.installMhrCaCert() }, enabled = !state.isCaActionRunning, shape = RoundedCornerShape(10.dp)) {
                        if (state.isCaActionRunning) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.LockOpen, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("Install CA Cert", "نصب گواهی CA"))
                    }
                    OutlinedButton(onClick = { holder.removeMhrCaCert() }, enabled = !state.isCaActionRunning, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("Remove CA Cert", "حذف گواهی CA"), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        // MHR Proxy & Network Settings (HTTP + SOCKS5 ports, Proxy Only vs System Proxy, Share on LAN)
        item {
            DesktopCard {
                Text(dtr("MHR Proxy & Network Settings", "پروکسی و تنظیمات شبکه MHR"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = !mhr.proxyOnly,
                        onClick = { holder.updateMhr { it.copy(proxyOnly = false) } },
                        label = { Text(dtr("System Proxy / TUN + Speed Meter", "پروکسی سیستم / TUN + نمایش سرعت")) },
                    )
                    FilterChip(
                        selected = mhr.proxyOnly,
                        onClick = { holder.updateMhr { it.copy(proxyOnly = true) } },
                        label = { Text(dtr("Proxy Only (Manual HTTP & SOCKS5)", "فقط پروکسی (تنظیم دستی مرورگر/تلگرام)")) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                var listenPortDraft by remember { mutableStateOf(mhr.listenPort.toString()) }
                var socks5PortDraft by remember { mutableStateOf(mhr.socks5Port.toString()) }
                LaunchedEffect(mhr.listenPort) {
                    if (listenPortDraft.toIntOrNull() != mhr.listenPort) {
                        listenPortDraft = mhr.listenPort.toString()
                    }
                }
                LaunchedEffect(mhr.socks5Port) {
                    if (socks5PortDraft.toIntOrNull() != mhr.socks5Port) {
                        socks5PortDraft = mhr.socks5Port.toString()
                    }
                }
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = listenPortDraft,
                            onValueChange = { txt ->
                                val digits = txt.filter(Char::isDigit).take(5)
                                listenPortDraft = digits
                                digits.toIntOrNull()?.takeIf { it in 1024..65535 }?.let { p ->
                                    holder.updateMhr { it.copy(listenPort = p) }
                                }
                            },
                            label = { Text(dtr("HTTP Proxy Port", "پورت پروکسی HTTP")) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = socks5PortDraft,
                            onValueChange = { txt ->
                                val digits = txt.filter(Char::isDigit).take(5)
                                socks5PortDraft = digits
                                digits.toIntOrNull()?.takeIf { it in 1024..65535 }?.let { p ->
                                    holder.updateMhr { it.copy(socks5Port = p) }
                                }
                            },
                            label = { Text(dtr("SOCKS5 Proxy Port", "پورت پروکسی SOCKS5")) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (mhr.listenPort == mhr.socks5Port) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = dtr("HTTP and SOCKS5 ports differ automatically if equal; pick distinct ports (e.g. 8085 & 8086).", "پورت HTTP و SOCKS5 باید متفاوت باشند (مثلاً 8085 و 8086)."),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                Spacer(Modifier.height(6.dp))
                DesktopSwitchRow(
                    title = dtr("Share MHR proxy with other devices on my Wi-Fi / network", "اشتراک‌گذاری پروکسی MHR با گوشی/آیفون روی همین شبکه وای‌فای"),
                    subtitle = dtr("Binds MHR HTTP/SOCKS5 on 0.0.0.0 when ON; strictly 127.0.0.1 (safer) when OFF.", "در صورت روشن بودن روی 0.0.0.0 باز می‌شود؛ در حالت خاموش فقط روی localhost امن باقی می‌ماند."),
                    checked = mhr.shareOnLan,
                    onCheckedChange = { c -> holder.updateMhr { it.copy(shareOnLan = c) } },
                )
                val lanIp = state.lanIps.firstOrNull() ?: "127.0.0.1"
                val displayHost = if (mhr.shareOnLan || state.persisted.appSettings.allowLan) lanIp else "127.0.0.1"
                val httpAddr = "$displayHost:${mhr.listenPort}"
                val socksAddr = "$displayHost:${mhr.socks5Port}"
                val tgSocksUri = TelegramProxyToolkit.buildTgSocksUri(displayHost, mhr.socks5Port)
                val httpCopied = dtr("Copied HTTP proxy $httpAddr", "پروکسی HTTP کپی شد: $httpAddr")
                val socksCopied = dtr("Copied SOCKS5 proxy $socksAddr", "پروکسی SOCKS5 کپی شد: $socksAddr")
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { holder.openTelegramUri(tgSocksUri) },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = dtr("Open in Telegram (:${mhr.socks5Port})", "ست مستقیم روی تلگرام (:${mhr.socks5Port})"),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = { runCatching { clipboard.setText(AnnotatedString(socksAddr)) }; holder.setBanner(socksCopied) },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("SOCKS5: $socksAddr", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (mhr.mode != MhrMode.TUNNEL) {
                        OutlinedButton(
                            onClick = { runCatching { clipboard.setText(AnnotatedString(httpAddr)) }; holder.setBanner(httpCopied) },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("HTTP: $httpAddr", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }

        if (mhr.mode != MhrMode.DIRECT) {
            item {
                DesktopCard {
                    Text(dtr("Google Apps Script Relay", "تنظیمات رله گوگل اسکریپت"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(modifier = Modifier.weight(1f)) {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                OutlinedTextField(
                                    value = scriptInput,
                                    onValueChange = { scriptInput = it },
                                    label = { Text(dtr("Deployment URL(s) or Script ID(s)", "لینک یا ID دیپلویمنت")) },
                                    minLines = 2,
                                    maxLines = 3,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        Button(onClick = { holder.addMhrScriptIds(scriptInput); scriptInput = "" }, shape = RoundedCornerShape(10.dp)) {
                            Icon(Icons.Rounded.Add, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(dtr("Add", "افزودن"))
                        }
                    }
                    if (mhr.scriptIds.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            mhr.scriptIds.forEachIndexed { i, id ->
                                Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                                    Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("#${i + 1} ${id.take(18)}...", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
                                        Spacer(Modifier.width(4.dp))
                                        Icon(Icons.Rounded.Close, null, modifier = Modifier.size(15.dp).clickable {
                                            holder.updateMhr { cur -> cur.copy(scriptIds = cur.scriptIds.filterNot { it == id }) }
                                        })
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (mhr.mode == MhrMode.TUNNEL) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = mhr.tunnelAppKey,
                                onValueChange = { v -> holder.updateMhr { it.copy(tunnelAppKey = v) } },
                                label = { Text(dtr("APP_KEY (Worker secret encryption key)", "کلید APP_KEY (رمز مشترک Worker)")) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        val derivedGateKey = remember(mhr.tunnelAppKey) {
                            MhrConfigBuilder.deriveTunnelGateKey(mhr.tunnelAppKey)
                        }
                        if (derivedGateKey.isNotBlank()) {
                            val gateCopiedMsg = dtr("Copied GATE_KEY: $derivedGateKey", "کلید GATE_KEY کپی شد: $derivedGateKey")
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DesktopBadgePill(
                                    text = "GATE_KEY (Code.gs): $derivedGateKey",
                                    containerColor = Color(0xFF10B981).copy(alpha = 0.16f),
                                    contentColor = Color(0xFF10B981),
                                )
                                OutlinedButton(
                                    onClick = {
                                        runCatching { clipboard.setText(AnnotatedString(derivedGateKey)) }
                                        holder.setBanner(gateCopiedMsg)
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(dtr("Copy GATE_KEY", "کپی GATE_KEY"))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = mhr.tunnelDirectWorker,
                                onValueChange = { v -> holder.updateMhr { it.copy(tunnelDirectWorker = v) } },
                                label = { Text(dtr("Direct Worker URL (optional)", "لینک مستقیم Worker (اختیاری)"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                supportingText = { Text(dtr("Leave blank to route through Google Apps Script", "برای عبور از گوگل اسکریپت خالی بگذارید"), style = MaterialTheme.typography.labelSmall) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    } else {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = mhr.authKey,
                                onValueChange = { v -> holder.updateMhr { it.copy(authKey = v) } },
                                label = { Text(dtr("auth_key (shared secret inside Code.gs)", "کلید امنیتی (auth_key داخل اسکریپت)")) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        item {
            DesktopCard {
                Text(dtr("Google Fronting IP & SNI Tester", "آی‌پی گوگل و تستر SNI"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = mhr.googleIp,
                                onValueChange = { v -> holder.updateMhr { it.copy(googleIp = v) } },
                                label = { Text("google_ip") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = mhr.frontDomain,
                                onValueChange = { v -> holder.updateMhr { it.copy(frontDomain = v) } },
                                label = { Text("front_domain") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    OutlinedButton(onClick = { holder.autoDetectGoogleIp() }, enabled = !state.isDetectingGoogleIp, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.AutoFixHigh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("Auto IP", "تشخیص IP"))
                    }
                    Button(onClick = { holder.testAllSnis() }, enabled = !state.isTestingAllSnis, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isTestingAllSnis) dtr("Probing...", "تست...") else dtr("Test SNIs", "تست SNIها"))
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            OutlinedTextField(
                                value = customSni,
                                onValueChange = { customSni = it },
                                label = { Text(dtr("Add Custom SNI", "افزودن SNI دلخواه")) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    OutlinedButton(onClick = {
                        val s = customSni.trim()
                        if (s.isNotBlank()) holder.updateMhr { it.copy(sniHosts = (it.sniHosts + s).distinct()) }
                        customSni = ""
                    }) { Text(dtr("Add SNI", "افزودن")) }
                    OutlinedButton(onClick = { holder.updateMhr { it.copy(sniHosts = MhrDefaultSniPool.defaults) } }) {
                        Text(dtr("Reset Pool", "بازنشانی"))
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    mhr.sniHosts.forEach { sni ->
                        val res = state.sniTestResults[sni]
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { holder.updateMhr { it.copy(frontDomain = sni) } },
                        ) {
                            Row(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(sni, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace))
                                if (res != null) {
                                    Spacer(Modifier.width(6.dp))
                                    DesktopBadgePill(
                                        text = if (res.ok) "${res.latencyMs}ms" else "Fail",
                                        containerColor = if (res.ok) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                                        contentColor = if (res.ok) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                                    )
                                }
                                IconButton(onClick = { holder.testSingleSni(sni) }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(14.dp))
                                }
                                IconButton(onClick = { holder.updateMhr { cur -> cur.copy(sniHosts = cur.sniHosts.filterNot { it == sni }) } }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Rounded.Close, null, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            DesktopCard(highlighted = mhr.scriptIds.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.AutoFixHigh, null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            dtr("3-Step Easy MHR Setup (Auto Random AUTH_KEY)", "راه‌اندازی آسان MHR در ۳ قدم (تولید خودکار AUTH_KEY)"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            dtr(
                                "Works even during severe shutdowns. Clicking Copy automatically generates a unique random AUTH_KEY, embeds it in the script, and fills it above!",
                                "حتی در اختلالات شدید کار می‌کند. با زدن دکمه کپی، یک کلید امن تصادفی ساخته می‌شود، داخل کد قرار می‌گیرد و خودکار در فیلد بالا پر می‌شود!",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (mhr.authKey.isNotBlank()) {
                        DesktopBadgePill(
                            text = "KEY: ${mhr.authKey.take(10)}…",
                            containerColor = Color(0xFF10B981).copy(alpha = 0.16f),
                            contentColor = Color(0xFF10B981),
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                var desktopGuideCloudflare by remember(mhr.mode) {
                    mutableStateOf(mhr.mode == MhrMode.TUNNEL)
                }
                Text(
                    text = dtr(
                        "You don't need a Cloudflare account to use MHR — choose the simple Google-only path below, or switch to the optional Cloudflare MHR-Tunnel tab for a zero-CA full-device encrypted tunnel.",
                        "برای استفاده از MHR اصلاً نیازی به ساخت اکانت کلادفلر نیست! می‌توانید از مسیر ساده «بدون کلادفلر» استفاده کنید، یا هر وقت خواستید از آپشن اختیاری «با کلادفلر (MHR-Tunnel)» برای تانل کامل بدون گواهی CA بهره ببرید.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !desktopGuideCloudflare,
                        onClick = { desktopGuideCloudflare = false },
                        label = { Text(dtr("Without Cloudflare (Simple & Free)", "بدون کلادفلر (ساده و سریع)")) },
                    )
                    FilterChip(
                        selected = desktopGuideCloudflare,
                        onClick = { desktopGuideCloudflare = true },
                        label = { Text(dtr("With Cloudflare (Optional Pro • MHR-Tunnel)", "با کلادفلر (آپشن پیشرفته MHR-Tunnel)")) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                if (desktopGuideCloudflare) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = dtr(
                                "Optional Pro Mode (MHR-Tunnel — zero CA cert, full E2E tunnel for all apps):\n" +
                                    "1. Click 'Create Ready Cloudflare Bundle' below — PNIFOX builds the folder with your APP_KEY already inside. Just double-click DEPLOY.bat (or deploy.sh) and copy your workers.dev link.\n" +
                                    "2. Paste the workers.dev link in Direct Worker URL above, then click 'Copy Ready Code.gs' (your link & key are embedded automatically).\n" +
                                    "3. Click 'New Google Script' -> Paste -> Deploy -> New deployment -> Web app (Anyone) -> paste the /exec link above and Connect!",
                                "آپشن اختیاری (MHR-Tunnel — بدون گواهی CA، تانل کامل برای همه برنامه‌ها):\n" +
                                    "۱. دکمه «ساخت بسته آماده کلادفلر» رو بزن — خود برنامه پوشه و کلید APP_KEY رو آماده می‌کنه و باز می‌کنه. فقط روی DEPLOY.bat دابل‌کلیک کن و لینک workers.dev رو کپی کن.\n" +
                                    "۲. لینک workers.dev رو بالا توی کادر Worker URL بذار و دکمه «کپی کد آماده Code.gs» رو بزن (لینک و کلیدت خودکار داخل کد ست می‌شه).\n" +
                                    "۳. دکمه «ساخت اسکریپت گوگل» رو بزن ← کد قبلی رو پاک کن و Paste کن ← Deploy ← Web app ← Anyone ← لینک /exec رو بالا وارد کن و وصل شو!",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                holder.exportReadyMhrWorkerBundle()
                                    .onSuccess { dir ->
                                        val isWin = ir.pnifox.desktop.core.WindowsPrivilegeHelper.isWindows()
                                        val scriptName = if (isWin) "DEPLOY.bat" else "deploy.sh"
                                        holder.setBanner(
                                            if (isFa) {
                                                if (isWin) "پوشه آماده روی سیستم ساخته و باز شد (${dir.name}) — فقط روی $scriptName دابل‌کلیک کن!"
                                                else "پوشه آماده روی سیستم ساخته و باز شد (${dir.name}) — داخل ترمینال ./$scriptName رو اجرا کن!"
                                            } else {
                                                if (isWin) "Ready bundle created & opened (${dir.name}) — just double-click $scriptName!"
                                                else "Ready bundle created & opened (${dir.name}) — run ./$scriptName in terminal!"
                                            }
                                        )
                                    }
                                    .onFailure { ex ->
                                        holder.setBanner(
                                            if (isFa) "خطا در ساخت بسته آماده: ${ex.message}"
                                            else "Failed to create bundle: ${ex.message}"
                                        )
                                    }
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Create Ready Cloudflare Bundle", "ساخت بسته آماده کلادفلر (۱-کلیک)"))
                        }
                        OutlinedButton(
                            onClick = {
                                val (appKey, gateKey, code) = holder.generateAndCopyMhrTunnelCodeGs()
                                runCatching { clipboard.setText(AnnotatedString(code)) }
                                holder.setBanner(
                                    if (isFa) "کد آماده Code.gs با کلید شما کپی شد (GATE_KEY=$gateKey)"
                                    else "Copied ready Code.gs (GATE_KEY=$gateKey, APP_KEY=$appKey)"
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Copy Ready Code.gs", "کپی کد آماده Code.gs"))
                        }
                        FilledTonalButton(
                            onClick = { holder.openExternal("https://script.google.com/home/projects/create") },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("New Google Script", "ساخت اسکریپت گوگل"))
                        }
                        FilledTonalButton(
                            onClick = { holder.openExternal("https://dash.cloudflare.com/") },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Cloudflare Dash", "داشبورد کلادفلر"))
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.09f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = dtr(
                                "Simple & Free (No Cloudflare needed — or use Direct mode with zero scripts):\n" +
                                    "1. Click 'Copy Ready Code.gs' below (your random AUTH_KEY is embedded and saved automatically; use CodeFull.gs if you don't want a CA cert).\n" +
                                    "2. Click 'New Google Script' -> clear existing code -> Paste -> Deploy -> New deployment -> Web app (Who has access: Anyone) -> Authorize (Advanced -> Allow).\n" +
                                    "3. Copy the /exec URL, paste it above, and hit Connect!",
                                "مسیر ساده (بدون نیاز به کلادفلر — در حالت مستقیم حتی به اسکریپت هم نیاز نیست):\n" +
                                    "۱. دکمه «کپی کد آماده» زیر رو بزن تا کلید امن خودکار داخل کد و برنامه ست بشه (برای حالت بدون گواهی CA از CodeFull.gs استفاده کن).\n" +
                                    "۲. دکمه «ساخت اسکریپت گوگل» رو بزن ← کد قبلی رو پاک کن و Paste کن ← Deploy ← New deployment ← Web app ← روی Anyone بذار ← Deploy (اگه اجازه خواست: Authorize ← Advanced ← Allow).\n" +
                                    "۳. لینک /exec رو بالا وارد کن و دکمه اتصال رو بزن!",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val (key, code) = holder.generateAndCopyMhrScript(fullTunnel = false)
                                runCatching { clipboard.setText(AnnotatedString(code)) }
                                holder.setBanner(
                                    if (isFa) "کد آماده Code.gs با کلید رندوم ($key) کپی و ذخیره شد!"
                                    else "Copied ready Code.gs with random AUTH_KEY ($key)!"
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Copy Ready Code.gs", "کپی کد آماده Code.gs"))
                        }
                        OutlinedButton(
                            onClick = {
                                val (key, code) = holder.generateAndCopyMhrScript(fullTunnel = true)
                                runCatching { clipboard.setText(AnnotatedString(code)) }
                                holder.setBanner(
                                    if (isFa) "کد آماده CodeFull.gs با کلید رندوم ($key) کپی و ذخیره شد!"
                                    else "Copied ready CodeFull.gs with random AUTH_KEY ($key)!"
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Copy CodeFull.gs (No Cert)", "کپی CodeFull.gs (بدون گواهی)"))
                        }
                        FilledTonalButton(
                            onClick = { holder.openExternal("https://script.google.com/home/projects/create") },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("New Google Script", "ساخت اسکریپت گوگل"))
                        }
                    }
                }
            }
        }

        // Which Apps Work with MHR & How to Connect Them
        item {
            var expandedMhrApps by remember { mutableStateOf(false) }
            val httpPort = mhr.listenPort.coerceIn(1024, 65535)
            val socksPort = mhr.socks5Port.coerceIn(1024, 65535)
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expandedMhrApps = !expandedMhrApps },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dtr("How to Connect Apps to MHR", "کدام اپ‌ها و چطور به MHR وصل شوند؟"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = dtr("Telegram (SOCKS5 :$socksPort), Browsers/IDM (HTTP :$httpPort) & System WinTUN", "تلگرام (SOCKS5 :$socksPort)، مرورگرها/IDM (HTTP :$httpPort) و حالت WinTUN"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { expandedMhrApps = !expandedMhrApps }) {
                        Text(if (expandedMhrApps) dtr("Hide", "بستن") else dtr("Guide", "راهنما"))
                    }
                }
                if (expandedMhrApps) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = dtr(
                            "• System Proxy / WinTUN Mode: Chrome, Edge and Windows apps route through MHR automatically (install the CA certificate once when using Apps Script MITM mode).\n\n" +
                                "• Telegram Desktop (Direct Proxy):\n" +
                                "  Settings -> Advanced -> Connection type -> Use custom proxy -> SOCKS5 -> Hostname: 127.0.0.1 , Port: $socksPort\n\n" +
                                "• Firefox / IDM / Git / Curl / Other Apps:\n" +
                                "  Set Manual HTTP Proxy to 127.0.0.1 , Port: $httpPort (or SOCKS5 127.0.0.1:$socksPort).\n\n" +
                                "• Best for: Web browsing, Telegram, and escaping harsh firewalls when standard VPNs time out (not for UDP gaming).",
                            "• حالت System Proxy یا WinTUN: کروم، اج و برنامه‌های ویندوز خودکار از MHR رد می‌شوند (در حالت Apps Script MITM یک‌بار گواهی CA را نصب کنید).\n\n" +
                                "• تلگرام دسکتاپ (پراکسی مستقیم بدون نیاز به VPN سیستم):\n" +
                                "  Settings -> Advanced -> Connection type -> Use custom proxy -> SOCKS5 -> آدرس: 127.0.0.1 و پورت: $socksPort\n\n" +
                                "• فایرفاکس، دانلود منیجر (IDM)، گیت و سایر اپ‌ها:\n" +
                                "  تنظیم HTTP Proxy روی 127.0.0.1 و پورت $httpPort (یا SOCKS5 روی پورت $socksPort).\n\n" +
                                "• کاربرد MHR: عبور از فایروال‌های سخت برای وب‌گردی و تلگرام وقتی بقیه پروتکل‌ها وصل نمی‌شوند (مناسب بازی UDP نیست).",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (showImportDialog) {
        var raw by remember { mutableStateOf(runCatching { clipboard.getText()?.text }.getOrNull().orEmpty()) }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import mhrv-rs://") },
            text = { OutlinedTextField(value = raw, onValueChange = { raw = it }, minLines = 3, modifier = Modifier.fillMaxWidth()) },
            confirmButton = { Button(onClick = { holder.importMhrShareLink(raw); showImportDialog = false }) { Text(dtr("Import", "ورود")) } },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text(dtr("Cancel", "انصراف")) } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DnsDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    val dns = state.persisted.dnsSettings
    val isConnected = state.tunnelState is TunnelState.Connected && state.tunnelState.section == ActiveSectionEngine.DNS
    val isConnecting = state.tunnelState is TunnelState.Connecting && state.tunnelState.section == ActiveSectionEngine.DNS
    var customScanIps by remember { mutableStateOf("") }
    var slipnetPasteInput by remember { mutableStateOf("") }
    var tgProxyPasteInput by remember { mutableStateOf("") }
    var expandRescueGuide by remember { mutableStateOf(true) }
    var expandTelegramRescue by remember { mutableStateOf(true) }
    var expandHotspotShare by remember { mutableStateOf(false) }
    var showLanQrDialog by remember { mutableStateOf(false) }
    var selectedRange by remember { mutableStateOf(DnsRangePresetId.RECOMMENDED_ALL) }
    var selectedProtocol by remember { mutableStateOf(DnsScanProtocol.UDP_53) }
    var selectedGoal by remember { mutableStateOf(DnsScanGoal.BLACKOUT_NS_LEAK) }
    var customProbeDomain by remember { mutableStateOf("") }
    var onlyCleanResults by remember { mutableStateOf(false) }
    val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY && !state.persisted.tunPromptDismissed

    DesktopScrollableLazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            DesktopCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopFoxMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.DNS,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.DNS) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.DNS) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DnsEngineType.entries.forEach { et ->
                                FilterChip(
                                    selected = dns.engineType == et,
                                    onClick = { holder.updateDns { it.copy(engineType = et) } },
                                    label = { Text(if (isFa) et.labelFa else et.labelEn) },
                                )
                            }
                            ir.pnifox.desktop.ui.DesktopInfoPopupButton(
                                title = dtr("DNS Modes & Scanner Guide", "راهنمای بخش DNS و اسکنر"),
                                body = dtr(
                                    "• Honest Note on Gaming DNS: Changing DNS will NOT magically lower your in-match ping! Once you're inside a match, game packets travel directly over your ISP's route. In gaming, Anti-Sanction DNS is specifically for bypassing region blocks on logins, launchers, stores, and lobbies (e.g. EA App, Valorant/Riot, Warzone, Steam, PSN/Xbox) without VPN speed loss.\n\n• Anti-Sanction DNS Changer: Switches only DNS (Shecan, Electro, 403, Radar, Begzar) for sanctioned games & dev tools — does NOT unblock filtered apps like Telegram/YouTube.\n\n• Auto DNS Firewall Tunnel & DNSTT: For severe internet restrictions; tunnels traffic over encrypted DNS queries (Port 53) with 1-8 multi-frequency channels.\n\n• Port-53 Scanner: Ranks clean anti-sanction DNSes by UDP/53 response speed and detects ISP DNS poisoning (10.10.34.x).",
                                    "• نکته کاملاً صادقانه درباره DNS و گیم: تغییر DNS قرار نیست پینگ وسط مچ شما را پایین بیاورد! وقتی وارد مچ می‌شوید، ترافیک بازی مستقیم از مسیر اینترنت خودتان می‌رود. کاربرد واقعی DNS در گیم، دور زدن تحریم لاگین، لانچر، استور و لابی (مثل EA، ولورانت، وارزون، استیم، PSN و Xbox) بدون افت سرعت VPN است.\n\n• فقط تغییر DNS ضدتحریم: بدون VPN و بدون افت سرعت فقط DNS را عوض می‌کند تا تحریم بازی‌ها، هوش مصنوعی و سایت‌های برنامه‌نویسی باز شود (سایت‌های فیلتر مثل تلگرام و یوتیوب را باز نمی‌کند).\n\n• تونل خودکار DNS و DNSTT: مخصوص شرایط محدودیت شدید اینترنت؛ ترافیک را داخل کوئری‌های DNS رمزنگاری‌شده (پورت ۵۳) می‌فرستد.\n\n• اسکنر پورت ۵۳: سرعت پاسخ‌دهی DNSهای ضدتحریم (شکن، الکترو، ۴۰۳، رادار، بگذر...) را می‌سنجد و جعل DNS اپراتور (10.10.34.x) را تشخیص می‌دهد.",
                                ),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        DesktopDnsGuideBox(
                            guide = DnsEducationCatalog.guideForEngine(dns.engineType),
                            isFa = isFa,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.DNS) },
                    )
                }
            }
        }

        item {
            DesktopCard {
                Text(dtr("DNS Resolver Presets", "پیش‌تنظیم‌های سرور DNS"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                val activePreset = IranPresetsCatalog.findMatchingDnsPreset(dns.resolverAddress, dns.selectedPresetId)
                DesktopDropdownButton(
                    label = dtr("DNS Server List", "لیست سرورهای DNS"),
                    selectedText = activePreset?.let { "${if (isFa) it.titleFa else it.titleEn} (${it.address})" }
                        ?: dtr("Custom (${dns.resolverAddress.ifBlank { "1.1.1.1" }})", "DNS سفارشی (${dns.resolverAddress.ifBlank { "1.1.1.1" }})"),
                    options = IranPresetsCatalog.dnsPresets,
                    selectedItem = activePreset,
                    optionLabel = { p -> "${if (isFa) p.titleFa else p.titleEn} (${p.address})" },
                    onSelect = { preset ->
                        holder.updateDns {
                            it.copy(
                                selectedPresetId = preset.id,
                                mode = preset.mode,
                                resolverAddress = preset.address,
                                secondaryResolverAddress = ir.pnifox.core.vpn.DnsE2EScanner.pairedSecondaryFor(preset.address),
                            )
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                DesktopDropdownButton(
                    label = dtr("DNS Protocol", "پروتکل DNS"),
                    selectedText = "${dns.mode.label} — ${if (isFa) dns.mode.subtitleFa else dns.mode.subtitleEn}",
                    options = DnsTunnelMode.entries,
                    selectedItem = dns.mode,
                    optionLabel = { m -> "${m.label} — ${if (isFa) m.subtitleFa else m.subtitleEn}" },
                    onSelect = { m -> holder.updateDns { it.copy(mode = m) } },
                )
                Spacer(Modifier.height(8.dp))
                DesktopDnsGuideBox(
                    guide = DnsEducationCatalog.guideForProtocol(dns.mode),
                    isFa = isFa,
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = dns.resolverAddress,
                        onValueChange = { v ->
                            holder.updateDns {
                                it.copy(
                                    resolverAddress = v,
                                    selectedPresetId = IranPresetsCatalog.findMatchingDnsPreset(v)?.id.orEmpty(),
                                )
                            }
                        },
                        label = { Text(dtr("Primary DNS (Preferred)", "DNS اول / اصلی")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = dns.secondaryResolverAddress,
                        onValueChange = { v -> holder.updateDns { it.copy(secondaryResolverAddress = v) } },
                        label = { Text(dtr("Alternate DNS (Failover, Optional)", "DNS دوم / جایگزین (پشتیبان اختیاری)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (dns.engineType == DnsEngineType.CUSTOM_DNSTT) {
            item {
                DesktopCard {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(dtr("Custom DNSTT / SlowDNS Credentials", "مشخصات سرور DNSTT / SlowDNS"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(dtr("Channels:", "کانال موازی:"), style = MaterialTheme.typography.labelMedium)
                            OutlinedButton(
                                onClick = { holder.updateDns { it.copy(tunnelFrequency = (it.tunnelFrequency - 1).coerceAtLeast(1)) } },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("-") }
                            Text(dns.tunnelFrequency.toString(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            OutlinedButton(
                                onClick = { holder.updateDns { it.copy(tunnelFrequency = (it.tunnelFrequency + 1).coerceAtMost(8)) } },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            ) { Text("+") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = dns.nameserver,
                            onValueChange = { v -> holder.updateDns { it.copy(nameserver = v) } },
                            label = { Text("Nameserver Domain") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = dns.publicKeyHex,
                            onValueChange = { v -> holder.updateDns { it.copy(publicKeyHex = v) } },
                            label = { Text("Public Key (Hex)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DnsInnerProtocol.entries.forEach { proto ->
                            FilterChip(
                                selected = dns.innerProtocol == proto,
                                onClick = { holder.updateDns { it.copy(innerProtocol = proto) } },
                                label = { Text(proto.label) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    DesktopDnsGuideBox(
                        guide = DnsEducationCatalog.guideForInnerProtocol(dns.innerProtocol),
                        isFa = isFa,
                    )
                    if (dns.innerProtocol == DnsInnerProtocol.SSH) {
                        var showSshPassword by remember { mutableStateOf(false) }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = dns.sshUsername, onValueChange = { v -> holder.updateDns { it.copy(sshUsername = v) } }, label = { Text("SSH Username") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(
                                value = dns.sshPassword,
                                onValueChange = { v -> holder.updateDns { it.copy(sshPassword = v) } },
                                label = { Text("SSH Password") },
                                visualTransformation = if (showSshPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showSshPassword = !showSshPassword }) {
                                        Icon(
                                            imageVector = if (showSshPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showSshPassword) "Hide password" else "Show password",
                                        )
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(onClick = { holder.testPort53AndTxt() }, enabled = !state.isProbingDns) {
                            Text(if (state.isProbingDns) dtr("Probing...", "در حال تست...") else dtr("Test UDP/53 & TXT", "تست پورت ۵۳ و TXT"))
                        }
                        if (state.dnsProbeStatus.isNotBlank()) {
                            Text(state.dnsProbeStatus, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }

        // 1. Step-by-Step Blackout Rescue Guide
        item {
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expandRescueGuide = !expandRescueGuide },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Info, null, tint = Color(0xFFF97316), modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            dtr("Step-by-Step Blackout Rescue Guide", "راهنمای قدم‌به‌قدم نجات در قطعی و نت ملی"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            dtr("Where to find configs, how to test UDP/53 leaks, and what every status means", "از کجا لینک بگیرم، چطور نشتی پورت ۵۳ را تست کنم و معنی هر وضعیت چیه؟"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(if (expandRescueGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                AnimatedVisibility(visible = expandRescueGuide) {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF0EA5E9).copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, Color(0xFF0EA5E9).copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = dtr(
                                    "Step 1 — Diagnose your connection: Tap 'Scan Port-53 Leak' below. pnifox tests Iranian ISPs (TCI, Shatel, Radar, Electro...) and tells you honestly whether external UDP/53 forwarding is open, domestic-only, or fully cut.",
                                    "قدم ۱ — اول وضعیت نتت را بفهم:\nپایین دکمه «اسکن نشتی پورت ۵۳» را بزن. برنامه DNSهای مخابرات، شاتل، رادار، الکترو و جهانی را بررسی می‌کند و صریح می‌گوید پورت ۵۳ به خارج نشتی دارد یا خیر.",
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
                                text = dtr(
                                    "Step 2 — Where to get configs:\n• Normal/limited net: No config needed! Use Unblock or Auto DNS Tunnel.\n• Port-53 Leak Open: Paste a slipnet:// / dnstt:// link (or Nameserver + PubKey from your own VPS with NS record or panels like OpenTunnel) below and tap Apply.\n• Total Port-53 Cut: Paste a Telegram tg://proxy link with 'ee...' secret hosted on an inside-Iran whitelisted relay IP and verify FakeTLS reachability below.",
                                    "قدم ۲ — لینک یا کانفیگ را از کجا بیاورم؟\n• نت عادی یا نیمه‌محدود: بدون نیاز به لینک از تب «رفع فیلتر» یا «اتصال خودکار» بالا وصل شو.\n• وقتی نشتی پورت ۵۳ باز است: لینک آماده slipnet:// یا dnstt:// (یا دامنه NS + کلید سرور شخصی / پنل‌هایی مثل OpenTunnel) را پایین Paste کن و دکمه اتصال DNSTT را بزن.\n• وقتی پورت ۵۳ هم کامل قطع است: لینک پروکسی تلگرام tg://proxy با سکرت ee (روی IP واسط داخل ایران دارای اینترنت وایت‌لیست) را پایین وارد کن و تست واقعی FakeTLS بگیر.",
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
                                text = dtr(
                                    "Step 3 — Open in Telegram & Share Hotspot:\nWhen ANY tunnel is connected, tap 'Open tg://socks' below to connect Telegram Desktop straight to :${state.persisted.aetherSettings.localSocksPort}. Enable 'Allow LAN (0.0.0.0)' below to share with phones via Wi-Fi / ${if (WindowsPrivilegeHelper.isWindows()) "Windows Mobile Hotspot" else "Hotspot"} + QR.",
                                    "قدم ۳ — اتصال مستقیم به تلگرام و اشتراک خانواده:\nبعد از وصل شدن هر تونل، دکمه «ست مستقیم روی تلگرام (tg://socks)» را بزن. برای گوشی‌های دیگر خانه هم سوییچ «Allow LAN» را روشن کن تا کد QR و آی‌پی آماده برای تلگرام گوشی بسازد.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(10.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2. Quick slipnet:// / dnstt:// Importer
        item {
            DesktopCard {
                Text(dtr("Import slipnet:// or dnstt:// Link", "ورود سریع لینک slipnet:// یا dnstt://"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(
                    dtr("Decodes Base64 JSON / query parameters and fills Nameserver, Public Key & Resolver automatically.", "اطلاعات دامنه NS، کلید عمومی و رِزالور را خودکار از لینک استخراج کرده و حالت DNSTT را آماده می‌کند."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = slipnetPasteInput,
                        onValueChange = { slipnetPasteInput = it },
                        label = { Text(dtr("Paste slipnet:// or dnstt:// link", "جای‌گذاری لینک slipnet:// یا dnstt://")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = {
                            val clip = runCatching { clipboard.getText()?.text }.getOrNull().orEmpty()
                            if (clip.isNotBlank()) {
                                slipnetPasteInput = clip
                                holder.importSlipnetLink(clip, isFa)
                            }
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.Link, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(dtr("Paste & Apply", "پیست از کلیپ‌بورد"))
                    }
                    Button(
                        onClick = { holder.importSlipnetLink(slipnetPasteInput, isFa) },
                        enabled = slipnetPasteInput.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(dtr("Apply Link", "اعمال لینک"))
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

        // 3. SlipNet-Grade Pro DNS & CIDR Leak Scanner + Diagnosis
        item {
            DesktopCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            dtr("SlipNet Pro DNS & CIDR Scanner", "اسکنر حرفه‌ای DNS و رنج‌های آماده (الگوی SlipNet)"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            dtr(
                                "Sweeps ready ISP/Anycast CIDR ranges over UDP/53, DoH, or DoT; rejects ISP 10.10.34.x poisoning & detects NS leaks.",
                                "اسکن رنج‌های آماده اپراتور، گیم و کلودفلر روی UDP/53، DoH یا DoT همراه با تشخیص مسموم‌سازی و نشتی واقعی.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = {
                            holder.runDnsE2EScan(
                                extraCsv = customScanIps,
                                rangePreset = selectedRange,
                                scanGoal = selectedGoal,
                                protocol = selectedProtocol,
                                customProbeDomain = customProbeDomain,
                            )
                        },
                        enabled = !state.isScanningDnsE2e,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        if (state.isScanningDnsE2e) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isScanningDnsE2e) dtr("Scanning...", "در حال اسکن...") else dtr("Start Pro Scan", "شروع اسکن حرفه‌ای"))
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    DnsScanProtocol.entries.forEach { proto ->
                        FilterChip(
                            selected = selectedProtocol == proto,
                            onClick = { selectedProtocol = proto },
                            label = { Text(if (isFa) proto.labelFa else proto.labelEn) },
                        )
                    }
                    DnsScanGoal.entries.forEach { goal ->
                        FilterChip(
                            selected = selectedGoal == goal,
                            onClick = { selectedGoal = goal },
                            label = { Text(if (isFa) goal.labelFa else goal.labelEn) },
                        )
                    }
                }
                if (selectedProtocol == DnsScanProtocol.UDP_53) {
                    Spacer(Modifier.height(6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        DnsRangePresetId.entries.forEach { preset ->
                            FilterChip(
                                selected = selectedRange == preset,
                                onClick = { selectedRange = preset },
                                label = { Text(if (isFa) preset.labelFa else preset.labelEn) },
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customScanIps,
                        onValueChange = { customScanIps = it },
                        label = { Text(dtr("Extra IPs / CIDR / Range (e.g. 178.22.122.0/24 or 10.202.10.1-50)", "IP یا رنج دلخواه (مثلاً 178.22.122.0/24 یا 10.202.10.1-50)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f),
                    )
                    OutlinedTextField(
                        value = customProbeDomain,
                        onValueChange = { customProbeDomain = it },
                        label = { Text(dtr("Test Domain (optional)", "دامنه تست (اختیاری)")) },
                        singleLine = true,
                        modifier = Modifier.weight(0.9f),
                    )
                }
                if (state.dnsE2eProgressText.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(state.dnsE2eProgressText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                state.dnsBlackoutDiagnosis?.let { diag ->
                    val diagColor = when (diag.level) {
                        BlackoutDiagnosisLevel.READY_LEAK_OPEN -> Color(0xFF10B981)
                        BlackoutDiagnosisLevel.LIMITED_RETRY_OR_RELAY -> Color(0xFFF59E0B)
                        BlackoutDiagnosisLevel.BLOCKED_NEED_RELAY -> Color(0xFFEF4444)
                    }
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = diagColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, diagColor.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(if (isFa) diag.titleFa else diag.titleEn, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = diagColor)
                                Text(if (isFa) diag.detailFa else diag.detailEn, style = MaterialTheme.typography.bodySmall)
                            }
                            diag.bestLeakIp?.let { bestIp ->
                                Button(
                                    onClick = { holder.applyScannedDnsResolver(bestIp, protocol = selectedProtocol) },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(dtr("Apply Best ($bestIp)", "اعمال بهترین ($bestIp)"))
                                }
                            }
                        }
                    }
                }
                if (state.dnsE2eResults.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    val displayed = remember(state.dnsE2eResults, onlyCleanResults) {
                        val list = if (onlyCleanResults) state.dnsE2eResults.filter { it.isReachable && !it.isPoisoned } else state.dnsE2eResults
                        list.take(80)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = onlyCleanResults,
                            onClick = { onlyCleanResults = !onlyCleanResults },
                            label = { Text(dtr("Clean / Open Only (${state.dnsE2eResults.count { it.isReachable && !it.isPoisoned }})", "فقط سالم / باز (${state.dnsE2eResults.count { it.isReachable && !it.isPoisoned }})")) },
                        )
                        Text(
                            text = dtr("Showing ${displayed.size} of ${state.dnsE2eResults.size}", "نمایش ${displayed.size} از ${state.dnsE2eResults.size}"),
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
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("${res.label} (${res.ip})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = if (isFa) res.statusNoteFa else res.statusNoteEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor,
                                        )
                                    }
                                    if (res.isReachable) {
                                        Text("${res.latencyMs}ms", style = MaterialTheme.typography.labelMedium, color = statusColor, fontWeight = FontWeight.Bold)
                                    }
                                    if (res.isReachable && !res.isPoisoned) {
                                        val rowProto = when {
                                            res.ip.startsWith("https://", ignoreCase = true) -> DnsScanProtocol.DOH_HTTPS
                                            res.ip.startsWith("tls://", ignoreCase = true) || res.ip.endsWith(":853") -> DnsScanProtocol.DOT_853
                                            else -> DnsScanProtocol.UDP_53
                                        }
                                        OutlinedButton(
                                            onClick = { holder.applyScannedDnsResolver(res.ip, protocol = rowProto, asSecondary = false) },
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(dtr("1st", "اول"), style = MaterialTheme.typography.labelSmall)
                                        }
                                        OutlinedButton(
                                            onClick = { holder.applyScannedDnsResolver(res.ip, protocol = rowProto, asSecondary = true) },
                                            shape = RoundedCornerShape(8.dp),
                                        ) {
                                            Text(dtr("2nd", "دوم"), style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Telegram Rescue (tg://socks + MTProto ee FakeTLS Checker)
        item {
            val localSocksPort = state.persisted.aetherSettings.localSocksPort
            val localSocksUri = TelegramProxyToolkit.buildTgSocksUri("127.0.0.1", localSocksPort)
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expandTelegramRescue = !expandTelegramRescue },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, null, tint = Color(0xFF38BDF8), modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dtr("Telegram Rescue (tg://socks & ee Proxy Tester)", "نجات تلگرام (اتصال tg://socks + تستر پروکسی ee)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            dtr("Apply active SOCKS5 tunnel straight to Telegram Desktop, or verify FakeTLS (ee) proxies", "اتصال مستقیم تلگرام دسکتاپ به تونل فعلی، یا تست واقعی پروکسی‌های ee وایت‌لیست"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(if (expandTelegramRescue) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                AnimatedVisibility(visible = expandTelegramRescue) {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { holder.openTelegramUri(localSocksUri) }, shape = RoundedCornerShape(10.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(dtr("Open tg://socks in Telegram ($localSocksPort)", "ست مستقیم روی تلگرام (پورت $localSocksPort)"))
                            }
                            OutlinedButton(onClick = { runCatching { clipboard.setText(AnnotatedString(localSocksUri)) }; holder.setBanner(localSocksUri) }, shape = RoundedCornerShape(10.dp)) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(dtr("Copy tg://socks", "کپی لینک"))
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = tgProxyPasteInput,
                                onValueChange = { tgProxyPasteInput = it },
                                label = { Text(dtr("Paste tg://proxy?... or t.me/proxy?... (supports multiple links)", "جای‌گذاری لینک یا لیست پروکسی تلگرام (tg://proxy با سکرت ee)")) },
                                minLines = 2,
                                maxLines = 3,
                                modifier = Modifier.weight(1f),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Button(
                                    onClick = {
                                        holder.importTelegramProxies(tgProxyPasteInput, probeImmediately = true)
                                        tgProxyPasteInput = ""
                                    },
                                    enabled = tgProxyPasteInput.isNotBlank() && !state.isProbingTelegramProxies,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(dtr("Add & Test ee", "افزودن و تست FakeTLS"))
                                }
                                OutlinedButton(
                                    onClick = { holder.probeAllTelegramProxies() },
                                    enabled = dns.telegramProxies.isNotEmpty() && !state.isProbingTelegramProxies,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(if (state.isProbingTelegramProxies) dtr("Probing...", "در حال تست...") else dtr("Re-test All", "تست مجدد همه"))
                                }
                            }
                        }
                        dns.telegramProxies.forEach { proxy ->
                            val pColor = when (proxy.isReachable) {
                                true -> Color(0xFF10B981)
                                false -> Color(0xFFEF4444)
                                null -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text("${proxy.server}:${proxy.port}${if (proxy.domainSni.isNotBlank()) " • SNI: ${proxy.domainSni}" else ""}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
                                        if (proxy.diagnosisFa.isNotBlank() || proxy.diagnosisEn.isNotBlank()) {
                                            Text(if (isFa) proxy.diagnosisFa else proxy.diagnosisEn, style = MaterialTheme.typography.labelSmall, color = pColor)
                                        }
                                    }
                                    proxy.lastPingMs?.let { ms ->
                                        DesktopBadgePill(
                                            text = if (ms > 0) "${ms}ms" else dtr("Dead", "قطع"),
                                            containerColor = pColor.copy(alpha = 0.16f),
                                            contentColor = pColor,
                                        )
                                    }
                                    Button(onClick = { holder.openTelegramUri(TelegramProxyToolkit.buildTgProxyUri(proxy)) }, shape = RoundedCornerShape(8.dp)) {
                                        Text(dtr("Open", "اتصال در تلگرام"), style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton(onClick = { holder.deleteTelegramProxy(proxy.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Family Hotspot / LAN Share Card (Allow LAN 0.0.0.0 + QR)
        item {
            val lanIp = state.lanIps.firstOrNull().orEmpty()
            val app = state.persisted.appSettings
            val socksPort = state.persisted.aetherSettings.localSocksPort
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expandHotspotShare = !expandHotspotShare },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.WifiTethering, null, tint = Color(0xFF10B981), modifier = Modifier.size(20.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dtr("Family Hotspot Share (Allow LAN)", "اشتراک هات‌اسپات خانواده (Allow LAN)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (app.allowLan) dtr("Exposed on 0.0.0.0 (${lanIp.ifBlank { "Turn on Wi-Fi / Hotspot" }})", "روشن روی 0.0.0.0 • IP شبکه: ${lanIp.ifBlank { "وای‌فای یا هات‌اسپات را روشن کنید" }}")
                            else dtr(
                                if (WindowsPrivilegeHelper.isWindows()) "Share PC tunnel with phones via Windows Mobile Hotspot / Wi-Fi"
                                else "Share PC tunnel with phones via Wi-Fi / Hotspot",
                                "اشتراک اینترنت لپ‌تاپ/کامپیوتر روی موبایل‌های خانه با وای‌فای یا هات‌اسپات",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (app.allowLan) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(if (expandHotspotShare) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                }
                AnimatedVisibility(visible = expandHotspotShare) {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DesktopSwitchRow(
                            title = dtr("Allow LAN / Hotspot Connections (Bind 0.0.0.0)", "باز کردن پورت روی شبکه محلی و هات‌اسپات (0.0.0.0)"),
                            checked = app.allowLan,
                            onCheckedChange = { c ->
                                holder.updateApp { it.copy(allowLan = c) }
                                holder.refreshLanIps()
                            },
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { holder.refreshLanIps() }, shape = RoundedCornerShape(10.dp)) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(dtr("Refresh PC IP", "بروزرسانی IP"))
                            }
                            if (lanIp.isNotBlank()) {
                                val tgShareUri = TelegramProxyToolkit.buildTgSocksUri(lanIp, socksPort)
                                Button(onClick = { showLanQrDialog = true }, shape = RoundedCornerShape(10.dp)) {
                                    Icon(Icons.Rounded.QrCode2, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(dtr("Show QR for Phone", "نمایش QR تلگرام گوشی"))
                                }
                                OutlinedButton(onClick = { runCatching { clipboard.setText(AnnotatedString(tgShareUri)) }; holder.setBanner("Copied $tgShareUri") }, shape = RoundedCornerShape(10.dp)) {
                                    Text("SOCKS5: $lanIp:$socksPort")
                                }
                                OutlinedButton(onClick = { runCatching { clipboard.setText(AnnotatedString("$lanIp:${app.httpProxyPort}")) }; holder.setBanner("Copied $lanIp:${app.httpProxyPort}") }, shape = RoundedCornerShape(10.dp)) {
                                    Text("HTTP: $lanIp:${app.httpProxyPort}")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showLanQrDialog) {
        val isWin = WindowsPrivilegeHelper.isWindows()
        val lanIp = state.lanIps.firstOrNull().orEmpty().ifBlank { if (isWin) "192.168.137.1" else "192.168.1.1" }
        val tgShareUri = TelegramProxyToolkit.buildTgSocksUri(lanIp, state.persisted.aetherSettings.localSocksPort)
        val qrMatrix by produceState<List<BooleanArray>?>(initialValue = null, tgShareUri) {
            value = withContext(Dispatchers.Default) {
                runCatching { ConfigBackupCodec.generateQrMatrix(tgShareUri, 220) }.getOrNull()
            }
        }
        AlertDialog(
            onDismissRequest = { showLanQrDialog = false },
            title = { Text(dtr("Phone Telegram Hotspot QR", "کد QR تلگرام برای گوشی"), fontWeight = FontWeight.Bold) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    val renderedQr = qrMatrix
                    if (renderedQr != null) {
                        DesktopQrMatrixCanvas(matrix = renderedQr, size = 200.dp)
                    }
                    Text(tgShareUri, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(
                        dtr(
                            if (isWin) "Enable Windows Mobile Hotspot, turn on Allow LAN above, reconnect tunnel once, then scan this QR from your phone."
                            else "Connect your phone to the same Wi-Fi or hotspot, turn on Allow LAN above, reconnect tunnel once, then scan this QR.",
                            if (isWin) "هات‌اسپات ویندوز را روشن کنید، سوییچ Allow LAN را فعال و یک‌بار قطع و وصل کنید، سپس این کد QR را با گوشی اسکن کنید."
                            else "گوشی را به همین وای‌فای یا هات‌اسپات وصل کنید، سوییچ Allow LAN را فعال و یک‌بار قطع و وصل کنید، سپس این کد QR را اسکن کنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                Button(onClick = { runCatching { clipboard.setText(AnnotatedString(tgShareUri)) }; showLanQrDialog = false }) {
                    Text(dtr("Copy Link", "کپی لینک"))
                }
            },
            dismissButton = {
                TextButton(onClick = { showLanQrDialog = false }) {
                    Text(dtr("Close", "بستن"))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    var provider by remember { mutableStateOf("cloudflare" to "cf_v4.txt") }
    var scanStyle by remember { mutableStateOf(ScanStyle.TURBO_FAST) }
    var sni by remember { mutableStateOf("speed.cloudflare.com") }
    var customTargets by remember { mutableStateOf("") }
    var countFloat by remember { mutableStateOf(80f) }
    var gentleMode by remember { mutableStateOf(true) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    val providers = listOf(
        "cloudflare" to "cf_v4.txt",
        "warp" to "warp_cidrs.txt",
        "fastly" to "fastly_v4.txt",
        "gcore" to "gcore_v4.txt",
        "akamai" to "akamai_v4.txt",
        "ipv6" to "cf_v6.txt",
    )

    val aether = state.persisted.aetherSettings
    val hasAppliedIp = aether.endpointIp.isNotBlank() || aether.psiphonCdnFrontingIps.isNotBlank()

    DesktopScrollableLazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            DesktopCard {
                Text(dtr("Multi-CDN Clean IP Scanner", "اسکنر آی‌پی تمیز (وارپ / کلودفلر / اکامای)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopDropdownButton(
                        label = "CDN",
                        selectedText = provider.first.uppercase(),
                        options = providers,
                        selectedItem = provider,
                        optionLabel = { it.first.uppercase() },
                        onSelect = {
                            provider = it
                            sni = when (it.first) {
                                "akamai" -> "www.akamai.com"
                                "fastly" -> "www.fastly.com"
                                "gcore" -> "gcore.com"
                                "warp" -> "consumer-masque.cloudflareclient.com"
                                else -> "speed.cloudflare.com"
                            }
                        },
                        icon = Icons.Rounded.Radar,
                    )
                    DesktopDropdownButton(
                        label = dtr("Style", "سبک اسکن"),
                        selectedText = if (isFa) scanStyle.labelFa else scanStyle.labelEn,
                        options = ScanStyle.entries,
                        selectedItem = scanStyle,
                        optionLabel = { if (isFa) it.labelFa else it.labelEn },
                        onSelect = { scanStyle = it },
                    )
                    if (hasAppliedIp) {
                        OutlinedButton(
                            onClick = { holder.clearAllAppliedIps() },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Icon(Icons.Rounded.Close, null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(dtr("Clear Applied IPs", "پاک کردن IPهای اعمال‌شده"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = sni,
                            onValueChange = { sni = it.replace(Regex("[\\r\\n\\t ]+"), "") },
                            label = { Text("TLS SNI") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = customTargets,
                            onValueChange = { customTargets = it },
                            label = { Text(dtr("Custom IPs / CIDRs (optional)", "رنج IP دلخواه (اختیاری)")) },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.weight(1.4f),
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(dtr("Diverse Sample IPs: ${countFloat.toInt()}", "تعداد تست متنوع: ${countFloat.toInt()}"), style = MaterialTheme.typography.labelMedium)
                Slider(value = countFloat, onValueChange = { countFloat = it }, valueRange = 20f..250f)
                DesktopSwitchRow(
                    title = dtr("Gentle ISP Mode (6 workers)", "حالت ملایم ضدبلاک اپراتور"),
                    checked = gentleMode,
                    onCheckedChange = { gentleMode = it },
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!state.isScanning) {
                        Button(onClick = { holder.startScan(provider.first, provider.second, customTargets, sni, countFloat.toInt(), scanStyle, gentleMode) }) {
                            Icon(Icons.Rounded.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(dtr("Start Scan", "شروع اسکن"))
                        }
                    } else {
                        Button(onClick = { holder.stopScan() }) {
                            Icon(Icons.Rounded.Stop, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(dtr("Stop", "توقف"))
                        }
                    }
                    if (state.scanProgressText.isNotBlank()) {
                        Text(state.scanProgressText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    val healthyIps = state.scanResults.filter { it.lossPct <= 35.0 }.take(25).map { it.ip }
                    if (healthyIps.isNotEmpty()) {
                        if (provider.first.equals("akamai", ignoreCase = true)) {
                            OutlinedButton(
                                onClick = { holder.applyScannedIpsToPsiphonCdn(healthyIps, provider.first) },
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(dtr("Apply Top ${healthyIps.size} to Akamai", "اعمال ${healthyIps.size} IP به اکامای"))
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching { clipboard.setText(androidx.compose.ui.text.AnnotatedString(healthyIps.joinToString("\n"))) }
                                holder.setBanner(if (isFa) "لیست TXT کپی شد." else "Copied TXT IP list.")
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(dtr("Copy TXT", "کپی TXT"))
                        }
                        OutlinedButton(
                            onClick = {
                                val csv = ir.pnifox.core.vpn.JvmCdnScanner.exportResultsCsv(state.scanResults.take(50))
                                runCatching { clipboard.setText(androidx.compose.ui.text.AnnotatedString(csv)) }
                                holder.setBanner(if (isFa) "خروجی CSV کپی شد." else "Copied CSV results.")
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(dtr("Copy CSV", "کپی CSV"))
                        }
                    }
                    if (state.scanResults.isNotEmpty() && !state.isScanning) {
                        OutlinedButton(
                            onClick = { holder.clearScanResults() },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(dtr("Clear Old IPs", "حذف آی‌پی‌های قبلی"), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        item {
            var epTarget by remember {
                mutableStateOf(
                    if (aether.endpointIp.isNotBlank()) "${aether.endpointIp}:${aether.endpointPort}" else "162.159.198.2:443",
                )
            }
            var epSni by remember { mutableStateOf(aether.sni.ifBlank { "chess.com" }) }
            DesktopCard {
                Text(
                    dtr("Real Live Endpoint & IP Ping Tester (TCP + TLS + QUIC)", "تست پینگ واقعی اندپوینت و آی‌پی (TCP + TLS + QUIC)"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    dtr(
                        "Runs 4 real TCP connects, a real TLS+SNI handshake, and a real UDP QUIC probe — never fakes green on DPI-spoofed TCP.",
                        "۴ تست واقعی TCP، هندشیک واقعی TLS با SNI و تست واقعی UDP/QUIC می‌گیرد — هیچ تست فیکی ندارد و پاسخ جعلی DPI را تشخیص می‌دهد.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = epTarget,
                            onValueChange = { epTarget = it.replace(Regex("[\\r\\n\\t ]+"), "") },
                            label = { Text(dtr("IP, IP:Port or Domain", "آی‌پی، IP:Port یا دامنه")) },
                            placeholder = { Text("162.159.198.2:443") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.weight(1.3f),
                        )
                        OutlinedTextField(
                            value = epSni,
                            onValueChange = { epSni = it.replace(Regex("[\\r\\n\\t ]+"), "") },
                            label = { Text("TLS SNI") },
                            placeholder = { Text("chess.com") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            modifier = Modifier.weight(0.9f),
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { holder.probeCustomEndpoint(epTarget, epSni) },
                        enabled = !state.isProbingEndpoint && epTarget.isNotBlank(),
                    ) {
                        if (state.isProbingEndpoint) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.isProbingEndpoint) dtr("Testing...", "در حال تست...") else dtr("Run Real Test", "شروع تست واقعی"))
                    }
                    if (aether.endpointIp.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                epTarget = "${aether.endpointIp}:${aether.endpointPort}"
                                if (aether.sni.isNotBlank()) epSni = aether.sni
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(dtr("Load Active Endpoint", "بارگذاری اندپوینت فعلی"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                val probe = state.endpointProbeResult
                if (probe != null) {
                    Spacer(Modifier.height(10.dp))
                    val okColor = if (probe.isGenuinelyHealthy) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = okColor.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, okColor.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isFa) probe.summaryFa else probe.summaryEn,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = okColor,
                            )
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = buildString {
                                            append("IP: ${probe.resolvedIp.ifBlank { "-" }}:${probe.port}")
                                            append("  •  TCP: ")
                                            append(if (probe.tcpAvgMs != null) "${probe.tcpAvgMs}ms (min ${probe.tcpMinMs}ms, jitter ${probe.tcpJitterMs}ms, loss ${probe.tcpLossPct}%)" else "FAIL (100% loss)")
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                        softWrap = true,
                                    )
                                    Text(
                                        text = buildString {
                                            append("TLS(${probe.sni}): ")
                                            append(if (probe.tlsMs != null) "${probe.tlsMs}ms (${probe.tlsProtocol})" else "FAILED (${probe.tlsError.ifBlank { "timeout/reset" }})")
                                            append("  •  UDP/QUIC: ")
                                            append(if (probe.quicUdpMs != null) "${probe.quicUdpMs}ms" else "BLOCKED/TIMEOUT")
                                            if (probe.httpStatus != null) append("  •  HTTP ${probe.httpStatus}")
                                            if (probe.colo.isNotBlank()) append(" (${probe.colo})")
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                        softWrap = true,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        items(state.scanResults.take(40)) { res ->
            DesktopCard(padding = 10.dp) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    DesktopBadgePill(
                        text = res.grade,
                        containerColor = if (res.grade in listOf("S+", "A")) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (res.grade in listOf("S+", "A")) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(
                                text = "${res.ip}:${res.port}",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${res.latencyMs}ms • Loss ${res.lossPct.toInt()}% • Jitter ${res.jitterMs}ms",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    OutlinedButton(onClick = { holder.applyScannedIp(res.ip, res.port) }, shape = RoundedCornerShape(8.dp)) {
                        Text(dtr("Apply IP", "اعمال IP"), style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
                    }
                    if (provider.first.equals("akamai", ignoreCase = true)) {
                        Spacer(Modifier.width(6.dp))
                        OutlinedButton(onClick = { holder.applyScannedIpsToPsiphonCdn(listOf(res.ip), provider.first) }, shape = RoundedCornerShape(8.dp)) {
                            Text(dtr("Akamai", "اکامای"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val app = state.persisted.appSettings
    val clipboard = LocalClipboardManager.current
    var showBackupDialog by remember { mutableStateOf(false) }
    var backupQrToken by remember { mutableStateOf("") }
    var backupJsonText by remember { mutableStateOf("") }
    var backupPasteInput by remember { mutableStateOf("") }
    val settingsScope = rememberCoroutineScope()

    DesktopScrollableLazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Desktop Connection Mode (System Proxy vs TUN)
        item {
            val isWin = WindowsPrivilegeHelper.isWindows()
            DesktopCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isWin) dtr("Windows Connection Mode", "نحوه اتصال در ویندوز")
                        else dtr("Linux Connection Mode", "نحوه اتصال در لینوکس"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    DesktopBadgePill(
                        text = if (state.isAdmin) {
                            if (isWin) dtr("Running as Admin ✓", "اجرا با دسترسی ادمین ✓")
                            else dtr("Running as Root ✓", "اجرا با دسترسی روت ✓")
                        } else dtr("Standard User", "کاربر عادی"),
                        containerColor = if (state.isAdmin) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant,
                        contentColor = if (state.isAdmin) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WindowsTunnelMode.entries.forEach { m ->
                        FilterChip(
                            selected = state.persisted.windowsTunnelMode == m,
                            onClick = { holder.setWindowsTunnelMode(m) },
                            label = { Text(m.displayLabel(isFa, isWin)) },
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = state.persisted.windowsTunnelMode.displayDesc(isFa, isWin),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.persisted.windowsTunnelMode == WindowsTunnelMode.TUN_WINTUN && !state.isAdmin) {
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { holder.relaunchAsAdmin() }, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.AdminPanelSettings, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isWin) dtr("Restart pnifox as Administrator", "اجرای مجدد به عنوان ادمین")
                            else dtr("Restart pnifox as Root (pkexec)", "اجرای مجدد با دسترسی روت"),
                        )
                    }
                }
            }
        }

        // 2. Language, Full Theme Studio & Appearance
        item {
            DesktopCard {
                Text(dtr("Language, Theme Studio & Appearance", "زبان، استودیوی تم و ظاهر برنامه"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopDropdownButton(
                        label = dtr("Language", "زبان"),
                        selectedText = app.language.displayLabel,
                        options = AppLanguage.entries,
                        selectedItem = app.language,
                        optionLabel = { it.displayLabel },
                        onSelect = { lang -> holder.updateApp { it.copy(language = lang, hasSelectedLanguage = true) } },
                    )
                    val themeOpts = ThemeModePref.entries.filter { it != ThemeModePref.SYSTEM }
                    DesktopDropdownButton(
                        label = dtr("Theme Mode", "حالت روشن/تاریک"),
                        selectedText = if (isFa) app.themeMode.labelFa else app.themeMode.labelEn,
                        options = themeOpts,
                        selectedItem = app.themeMode,
                        optionLabel = { if (isFa) it.labelFa else it.labelEn },
                        onSelect = { tm -> holder.updateApp { it.copy(themeMode = tm) } },
                    )
                }
                Spacer(Modifier.height(12.dp))
                DesktopThemeStudioSection(
                    accentColor = app.accentColor,
                    palette = app.themePalette,
                    onSelectPreset = { preset ->
                        holder.updateApp {
                            it.copy(
                                themeMode = if (preset.preferLight) ThemeModePref.LIGHT else ThemeModePref.DARK,
                                accentColor = preset.defaultAccent,
                                themePalette = it.themePalette.copy(
                                    preset = preset,
                                    customBgHex = 0L,
                                    customCardHex = 0L,
                                    customDrawerHex = 0L,
                                    customIconHex = 0L,
                                    customBorderHex = 0L,
                                ),
                            )
                        }
                    },
                    onSelectAccent = { ac -> holder.updateApp { it.copy(accentColor = ac) } },
                    onUpdatePalette = { pal -> holder.updateApp { it.copy(themePalette = pal) } },
                )
            }
        }

        // 3. Rulesets
        item {
            DesktopCard {
                Text(dtr("Rulesets · Whitelist Iran & AdBlock", "قوانین مسیریابی · وایت‌لیست ایران و AdBlock"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                DesktopSwitchRow(
                    title = dtr("Auto-Reconnect on Internet Drop / Network Change", "اتصال مجدد خودکار هنگام قطع و وصل اینترنت"),
                    subtitle = dtr("Automatically refreshes the tunnel when Wi-Fi/hotspot reconnects without manual Off/On.", "اگر اینترنت قطع و دوباره وصل شد، برنامه خودش اتصال را رفرش و مجددا برقرار می‌کند."),
                    checked = app.autoReconnectOnNetworkChange,
                    onCheckedChange = { c -> holder.updateApp { it.copy(autoReconnectOnNetworkChange = c) } },
                )
                DesktopSwitchRow(dtr("Whitelist Iran Sites (Bypass VPN)", "عبور مستقیم سایت‌های ایرانی و بانکی"), checked = app.bypassIranEnabled, onCheckedChange = { c -> holder.updateApp { it.copy(bypassIranEnabled = c) } })
                DesktopSwitchRow(dtr("Block Ads & Trackers (AdBlock)", "بلاک کردن تبلیغات"), checked = app.blockAdsEnabled, onCheckedChange = { c -> holder.updateApp { it.copy(blockAdsEnabled = c) } })
                DesktopSwitchRow(dtr("Bypass Private LAN / Router", "عبور مستقیم شبکه محلی و مودم"), checked = app.bypassPrivateLanEnabled, onCheckedChange = { c -> holder.updateApp { it.copy(bypassPrivateLanEnabled = c) } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = app.customDirectRules, onValueChange = { v -> holder.updateApp { it.copy(customDirectRules = v) } }, label = { Text(dtr("Custom Direct Rules", "دامنه/IP مستقیم")) }, minLines = 2, maxLines = 4, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = app.customBlockRules, onValueChange = { v -> holder.updateApp { it.copy(customBlockRules = v) } }, label = { Text(dtr("Custom Block Rules", "دامنه/IP مسدود")) }, minLines = 2, maxLines = 4, modifier = Modifier.weight(1f))
                }
            }
        }

        // 3b. Per-App Proxy (Desktop TUN Split Tunneling by Process Name)
        item {
            val isWin = WindowsPrivilegeHelper.isWindows()
            var procSearch by remember { mutableStateOf("") }
            var manualProc by remember { mutableStateOf("") }
            var runningProcs by remember { mutableStateOf<List<String>>(emptyList()) }
            fun loadRunningProcsAsync() {
                settingsScope.launch {
                    runningProcs = withContext(Dispatchers.IO) {
                        runCatching {
                            ProcessHandle.allProcesses()
                                .map { it.info().command().orElse("") }
                                .filter { it.isNotBlank() }
                                .map { java.io.File(it).name }
                                .filter { if (isWin) it.endsWith(".exe", ignoreCase = true) else it.isNotBlank() }
                                .distinct()
                                .sorted()
                                .toList()
                        }.getOrDefault(emptyList())
                    }
                }
            }
            LaunchedEffect(Unit) { loadRunningProcsAsync() }
            DesktopCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Apps, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(if (isWin) dtr("Per-App Proxy (WinTUN Split Tunneling)", "پروکسی جداگانه برنامه‌ها (Per-App Proxy در WinTUN)") else dtr("Per-App Proxy (Linux TUN Split Tunneling)", "پروکسی جداگانه برنامه‌ها (Per-App Proxy در Linux TUN)"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { loadRunningProcsAsync() }) { Icon(Icons.Rounded.Refresh, null) }
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !app.perAppProxyEnabled,
                        onClick = { holder.updateApp { it.copy(perAppProxyEnabled = false) } },
                        label = { Text(dtr("Off (All Apps)", "خاموش (همه)")) },
                    )
                    FilterChip(
                        selected = app.perAppProxyEnabled && app.perAppWhitelistMode,
                        onClick = { holder.updateApp { it.copy(perAppProxyEnabled = true, perAppWhitelistMode = true) } },
                        label = { Text(dtr("Allow Only (Tunnel)", "فقط مجازها (تونل)")) },
                    )
                    FilterChip(
                        selected = app.perAppProxyEnabled && !app.perAppWhitelistMode,
                        onClick = { holder.updateApp { it.copy(perAppProxyEnabled = true, perAppWhitelistMode = false) } },
                        label = { Text(dtr("Bypass (Direct)", "مستثنی (مستقیم)")) },
                    )
                }
                if (app.perAppProxyEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = procSearch,
                            onValueChange = { procSearch = it },
                            label = { Text(dtr(if (isWin) "Search running apps (.exe)..." else "Search running apps...", "جستجوی برنامه در حال اجرا...")) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(16.dp)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = manualProc,
                            onValueChange = { manualProc = it },
                            label = { Text(dtr(if (isWin) "Add .exe (e.g. chrome.exe)" else "Add process (e.g. firefox)", if (isWin) "افزودن دستی (مثلاً chrome.exe)" else "افزودن دستی (مثلاً firefox)")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = {
                                val clean = manualProc.trim().trim('"', '\'').trim()
                                if (clean.isNotBlank()) {
                                    holder.updateApp { it.copy(perAppPackages = it.perAppPackages + clean) }
                                    manualProc = ""
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                        ) { Text(dtr("Add", "افزودن")) }
                    }
                    if (app.perAppPackages.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            app.perAppPackages.sorted().forEach { proc ->
                                FilterChip(
                                    selected = true,
                                    onClick = { holder.updateApp { it.copy(perAppPackages = it.perAppPackages - proc) } },
                                    label = { Text("$proc ×", style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                            TextButton(onClick = { holder.updateApp { it.copy(perAppPackages = emptySet()) } }) {
                                Text(dtr("Clear All", "پاک کردن همه"), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                    val filteredProcs = remember(runningProcs, procSearch, app.perAppPackages) {
                        val q = procSearch.trim().lowercase()
                        runningProcs
                            .filter { it !in app.perAppPackages && (q.isEmpty() || it.lowercase().contains(q)) }
                            .take(18)
                    }
                    if (filteredProcs.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            filteredProcs.forEach { proc ->
                                FilterChip(
                                    selected = false,
                                    onClick = { holder.updateApp { it.copy(perAppPackages = it.perAppPackages + proc) } },
                                    label = { Text("+ $proc", style = MaterialTheme.typography.labelSmall) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3b. Global & Per-Engine DNS Settings (DoH + IP, Domestic + Foreign)
        item {
            var expandPerEngineDns by remember { mutableStateOf(false) }
            DesktopCard(highlighted = true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Dns, null, tint = MaterialTheme.colorScheme.primary)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            dtr("Global & Per-Engine DNS (All Cores)", "تنظیمات DNS سراسری و اختصاصی هر هسته"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            dtr(
                                "Set global foreign DNS (DoH or IP, e.g. AdGuard / Cloudflare) + domestic Iran DNS (e.g. Shecan), or override per engine.",
                                "تنظیم DNS خارجی (به‌صورت DoH یا IP مثل AdGuard و کلادفلر) و DNS داخلی (مثل شکن)، با امکان تعیین DNS جداگانه برای هر هسته.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(dtr("Foreign / Tunnel DNS (Global Default)", "DNS خارجی / تونل (پیش‌فرض کل هسته‌ها)"), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlobalDnsCatalog.foreignPresets.forEach { preset ->
                        FilterChip(
                            selected = app.localDns.trim().equals(preset.endpoint, ignoreCase = true),
                            onClick = { holder.updateApp { it.copy(localDns = preset.endpoint) } },
                            label = { Text(if (isFa) preset.labelFa else preset.labelEn, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = app.localDns,
                        onValueChange = { v -> holder.updateApp { it.copy(localDns = v) } },
                        label = { Text(dtr("Global Foreign DNS (IP or https:// DoH)", "DNS خارجی سراسری (IP یا لینک https:// DoH)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = app.antiSanctionDns,
                        onValueChange = { v -> holder.updateApp { it.copy(antiSanctionDns = v) } },
                        label = { Text(dtr("Domestic / Anti-Sanction DNS (Iran)", "DNS داخلی / ضدتحریم (ایران)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GlobalDnsCatalog.domesticPresets.forEach { preset ->
                        FilterChip(
                            selected = app.antiSanctionDns.trim().equals(preset.endpoint, ignoreCase = true),
                            onClick = { holder.updateApp { it.copy(antiSanctionDns = preset.endpoint) } },
                            label = { Text(if (isFa) preset.labelFa else preset.labelEn, style = MaterialTheme.typography.labelSmall) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expandPerEngineDns = !expandPerEngineDns },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        dtr(
                            "Per-Engine DNS Overrides (${app.perEngineDnsOverrides.count { it.value.isNotBlank() }} active)",
                            "تنظیم DNS اختصاصی برای هر هسته (${app.perEngineDnsOverrides.count { it.value.isNotBlank() }} مورد فعال)",
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(if (expandPerEngineDns) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = MaterialTheme.colorScheme.primary)
                }
                if (expandPerEngineDns) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlobalDnsCatalog.configurableEngines.forEach { eng ->
                            val currentVal = app.perEngineDnsOverrides[eng.name].orEmpty()
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = if (isFa) eng.titleFa else eng.titleEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.width(140.dp),
                                )
                                OutlinedTextField(
                                    value = currentVal,
                                    onValueChange = { v ->
                                        holder.updateApp { cur ->
                                            val next = cur.perEngineDnsOverrides.toMutableMap()
                                            if (v.isBlank()) next.remove(eng.name) else next[eng.name] = v
                                            cur.copy(perEngineDnsOverrides = next)
                                        }
                                    },
                                    placeholder = { Text(dtr("Inherit global (${app.localDns.ifBlank { "1.1.1.1" }})", "پیش‌فرض سراسری (${app.localDns.ifBlank { "1.1.1.1" }})")) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                FilterChip(
                                    selected = currentVal.contains("adguard", ignoreCase = true),
                                    onClick = {
                                        holder.updateApp { cur ->
                                            cur.copy(perEngineDnsOverrides = cur.perEngineDnsOverrides + (eng.name to "https://dns.adguard-dns.com/dns-query"))
                                        }
                                    },
                                    label = { Text("AdGuard", style = MaterialTheme.typography.labelSmall) },
                                )
                                FilterChip(
                                    selected = currentVal == "https://1.1.1.1/dns-query",
                                    onClick = {
                                        holder.updateApp { cur ->
                                            cur.copy(perEngineDnsOverrides = cur.perEngineDnsOverrides + (eng.name to "https://1.1.1.1/dns-query"))
                                        }
                                    },
                                    label = { Text("CF DoH", style = MaterialTheme.typography.labelSmall) },
                                )
                                if (currentVal.isNotBlank()) {
                                    IconButton(onClick = {
                                        holder.updateApp { cur ->
                                            cur.copy(perEngineDnsOverrides = cur.perEngineDnsOverrides - eng.name)
                                        }
                                    }) {
                                        Icon(Icons.Rounded.Close, null, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Hotspot / LAN Sharing
        item {
            DesktopCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.WifiTethering, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(dtr("Allow LAN / Share Desktop VPN to Phone/iPhone", "اشتراک VPN کامپیوتر روی گوشی و آیفون"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = { holder.refreshLanIps() }) { Icon(Icons.Rounded.Refresh, null) }
                }
                DesktopSwitchRow(dtr("Allow LAN Connections (0.0.0.0)", "باز کردن پورت روی شبکه محلی (Allow LAN)"), checked = app.allowLan, onCheckedChange = { c -> holder.updateApp { it.copy(allowLan = c) } })
                Spacer(Modifier.height(6.dp))
                val ip = state.lanIps.firstOrNull() ?: "192.168.x.x"
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopTechnicalCopyRow(
                        label = dtr("HTTP Proxy (Phone / iOS)", "پراکسی HTTP (موبایل / آیفون)"),
                        value = "$ip:${app.httpProxyPort}",
                        modifier = Modifier.weight(1f),
                    )
                    DesktopTechnicalCopyRow(
                        label = dtr("SOCKS5 Proxy", "پراکسی SOCKS5"),
                        value = "$ip:${state.persisted.aetherSettings.localSocksPort}",
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = dtr(
                        "Detected PC LAN IPs: ${state.lanIps.joinToString(", ").ifBlank { "Turn on Wi-Fi / Hotspot" }}",
                        "IP شناسایی‌شده کامپیوتر در شبکه: ${state.lanIps.joinToString(", ").ifBlank { "به وای‌فای یا هات‌اسپات وصل شوید" }}",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 4b. Cross-Device Backup & QR Sync (Windows <-> Android)
        item {
            DesktopCard(highlighted = true) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.QrCode2, null, tint = MaterialTheme.colorScheme.secondary)
                    Text(
                        text = if (WindowsPrivilegeHelper.isWindows()) dtr("Cross-Device Backup (Windows <-> Android)", "بکاپ و انتقال بین ویندوز و اندروید") else dtr("Cross-Device Backup (Linux <-> Android)", "بکاپ و انتقال بین لینوکس و اندروید"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    DesktopBadgePill("${state.persisted.profiles.size} servers · ${state.persisted.subscriptions.size} subs")
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = dtr(
                        "Export servers, subscriptions, rulesets & DNS settings to a scannable QR code or JSON file to transfer directly to Android pnifox.",
                        "انتقال سریع سرورها، اشتراک‌ها، قوانین و تنظیمات DNS از ویندوز به اندروید با کد QR یا فایل JSON.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopPrimaryButton(
                        text = dtr("Export Backup (QR & JSON)", "ایجاد بکاپ (کد QR و JSON)"),
                        icon = Icons.Rounded.QrCode2,
                        onClick = {
                            backupPasteInput = ""
                            showBackupDialog = true
                            settingsScope.launch {
                                val (token, jsonStr) = withContext(Dispatchers.Default) {
                                    holder.exportBackupQrToken() to holder.exportBackupJson()
                                }
                                backupQrToken = token
                                backupJsonText = jsonStr
                            }
                        },
                    )
                    DesktopSecondaryButton(
                        text = dtr("Restore from Clipboard", "بازیابی از کلیپ‌بورد"),
                        icon = Icons.Rounded.Restore,
                        onClick = {
                            val raw = runCatching { clipboard.getText()?.text }.getOrNull().orEmpty()
                            holder.importBackup(raw)
                        },
                    )
                }
            }
        }

        // 5. App Updates & Telegram
        item {
            DesktopCard {
                Text(dtr("App Updates & Community", "به‌روزرسانی برنامه و کانال تلگرام"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                DesktopSwitchRow(dtr("Auto-check updates on launch", "بررسی خودکار آپدیت هنگام باز شدن"), checked = app.autoCheckUpdates, onCheckedChange = { c -> holder.updateApp { it.copy(autoCheckUpdates = c) } })
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(dtr("Installed: v${state.appVersion}", "نسخه نصب‌شده: v${state.appVersion}"), modifier = Modifier.weight(1f))
                    val stMsg = when (val u = state.updateState) {
                        is UpdateCheckState.UpToDate -> dtr("Up to date ✓", "به‌روز است ✓")
                        is UpdateCheckState.UpdateAvailable -> dtr("New release: ${u.info.latestTag}", "نسخه جدید: ${u.info.latestTag}")
                        is UpdateCheckState.Checking -> dtr("Checking...", "در حال بررسی...")
                        is UpdateCheckState.Error -> u.message
                        UpdateCheckState.Idle -> ""
                    }
                    if (stMsg.isNotBlank()) DesktopBadgePill(stMsg)
                    Button(onClick = { holder.checkForUpdates() }, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.SystemUpdate, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("Check Updates", "بررسی آپدیت"))
                    }
                    OutlinedButton(onClick = { holder.openTelegramChannel() }, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("@otaqe_pni")
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(14.dp))
                    }
                    val copiedDiagBanner = dtr("Redacted diagnostics report copied to clipboard.", "گزارش عیب‌یابی (بدون کلیدهای محرمانه) کپی شد.")
                    OutlinedButton(
                        onClick = {
                            runCatching { clipboard.setText(AnnotatedString(holder.buildDiagnosticReport())) }
                            holder.setBanner(copiedDiagBanner)
                        },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("Copy Diagnostics", "کپی گزارش خطا"))
                    }
                    OutlinedButton(onClick = { holder.openGitHubIssues() }, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(dtr("GitHub Issues", "گزارش باگ"))
                    }
                }
                val avail = state.updateState as? UpdateCheckState.UpdateAvailable
                if (avail != null) {
                    val dl = state.updateDownloadState
                    val isDownloading = dl is ir.pnifox.core.model.UpdateDownloadState.Downloading
                    Spacer(Modifier.height(8.dp))
                    when (dl) {
                        is ir.pnifox.core.model.UpdateDownloadState.Downloading -> {
                            val pct = (dl.progress * 100f).toInt()
                            val doneMb = String.format(java.util.Locale.US, "%.1f", dl.downloadedBytes / 1048576.0)
                            val totMb = if (dl.totalBytes > 0L) String.format(java.util.Locale.US, "%.1f", dl.totalBytes / 1048576.0) else "..."
                            LinearProgressIndicator(progress = { dl.progress }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Text(dtr("Downloading: $pct% ($doneMb / $totMb MB)", "در حال دانلود مستقیم: $pct% ($doneMb از $totMb مگابایت)"), style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(6.dp))
                        }
                        is ir.pnifox.core.model.UpdateDownloadState.Error -> {
                            Text(dl.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                            Spacer(Modifier.height(6.dp))
                        }
                        else -> Unit
                    }
                    Button(
                        enabled = !isDownloading,
                        onClick = { holder.downloadAndInstallUpdate(avail.info) },
                    ) {
                        Icon(Icons.Rounded.Download, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isDownloading) dtr("Downloading...", "در حال دانلود...") else dtr("Download & Install ${avail.info.latestTag}", "دانلود و نصب مستقیم ${avail.info.latestTag}"))
                    }
                }
            }
        }

        // Support & Crypto Donations (BEP-20, TRC-20, Monero XMR + QR Code)
        item {
            var donateQrOpt by remember { mutableStateOf<ir.pnifox.core.model.CryptoDonationOption?>(null) }
            DesktopCard {
                Text(
                    text = dtr("Support pnifox (Crypto Donate)", "حمایت مالی از توسعه و سرورها (دونیت کریپتو)"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = dtr(
                        "Free & open-source forever. Double-check the exact network badge before sending.",
                        "پروژه کاملاً رایگان و متن‌باز است؛ هنگام انتقال حتماً نام شبکه را دقیق مطابق برچسب انتخاب کنید.",
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ir.pnifox.core.model.PnifoxDonationCatalog.options.forEach { opt ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            text = if (isFa) opt.titleFa else opt.titleEn,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        DesktopBadgePill(
                                            text = opt.networkBadge,
                                            containerColor = Color(0xFFF59E0B).copy(alpha = 0.16f),
                                            contentColor = Color(0xFFF59E0B),
                                        )
                                    }
                                    Text(
                                        text = opt.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    Text(
                                        text = if (isFa) opt.networkNoteFa else opt.networkNoteEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        runCatching { clipboard.setText(AnnotatedString(opt.address)) }
                                        holder.setBanner(
                                            if (isFa) {
                                                "آدرس ${opt.coinSymbol} (${opt.networkBadge}) کپی شد ✓"
                                            } else {
                                                "Copied ${opt.coinSymbol} (${opt.networkBadge}) address ✓"
                                            },
                                        )
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(dtr("Copy", "کپی"))
                                }
                                OutlinedButton(
                                    onClick = { donateQrOpt = opt },
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Icon(Icons.Rounded.QrCode2, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("QR")
                                }
                            }
                        }
                    }
                }
            }
            donateQrOpt?.let { opt ->
                val qrMat = remember(opt.address) {
                    runCatching { ConfigBackupCodec.generateQrMatrix(opt.address, 220) }.getOrNull()
                }
                AlertDialog(
                    onDismissRequest = { donateQrOpt = null },
                    title = { Text("${opt.coinSymbol} • ${opt.networkBadge}", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (qrMat != null) {
                                DesktopQrMatrixCanvas(matrix = qrMat, size = 200.dp)
                            }
                            Text(
                                text = opt.address,
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            )
                            Text(
                                text = if (isFa) opt.networkNoteFa else opt.networkNoteEn,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFF59E0B),
                            )
                        }
                    },
                    confirmButton = {
                        Button(onClick = {
                            runCatching { clipboard.setText(AnnotatedString(opt.address)) }
                            holder.setBanner(
                                if (isFa) {
                                    "آدرس ${opt.coinSymbol} کپی شد ✓"
                                } else {
                                    "Copied ${opt.coinSymbol} (${opt.networkBadge}) ✓"
                                },
                            )
                            donateQrOpt = null
                        }) {
                            Text(dtr("Copy & Close", "کپی و بستن"))
                        }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = { donateQrOpt = null }) {
                            Text(dtr("Close", "بستن"))
                        }
                    },
                )
            }
        }

        // Security Protection Summary Card
        item {
            DesktopCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, tint = Color(0xFF10B981))
                    Spacer(Modifier.width(8.dp))
                    Text(dtr("Security & Privacy Protection", "تضمین امنیت و حریم خصوصی"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (WindowsPrivilegeHelper.isWindows()) dtr(
                        "• User-only NTFS ACLs on %APPDATA%\\pnifox\n• Zero-byte wipe of temporary configs on disconnect\n• Strict 127.0.0.1 bind unless Allow LAN is explicitly enabled\n• Random per-session Bearer secret on internal Controller API\n• Secret redaction in Live Core Logs & strict TLS verification",
                        "• محدودسازی دسترسی پوشه %APPDATA%\\pnifox فقط به کاربر فعلی ویندوز\n• پاکسازی امن فایل‌های موقت تنظیمات هنگام قطع اتصال\n• باز نشدن پورت روی شبکه مگر با روشن کردن صریح Allow LAN\n• توکن تصادفی هر نشست برای کنترلر داخلی\n• سانسور خودکار کلیدها و پسوردها در کنسول لاگ",
                    ) else dtr(
                        "• User-only POSIX permissions (chmod 700) on ~/pnifox\n• Zero-byte wipe of temporary configs on disconnect\n• Strict 127.0.0.1 bind unless Allow LAN is explicitly enabled\n• Random per-session Bearer secret on internal Controller API\n• Secret redaction in Live Core Logs & strict TLS verification",
                        "• محدودسازی دسترسی پوشه ~/pnifox (chmod 700) فقط به کاربر فعلی لینوکس\n• پاکسازی امن فایل‌های موقت تنظیمات هنگام قطع اتصال\n• باز نشدن پورت روی شبکه مگر با روشن کردن صریح Allow LAN\n• توکن تصادفی هر نشست برای کنترلر داخلی\n• سانسور خودکار کلیدها و پسوردها در کنسول لاگ",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 6. Bundled Core Binaries Status
        item {
            DesktopCard {
                Text(if (WindowsPrivilegeHelper.isWindows()) dtr("Windows Native Cores Status", "وضعیت فایل‌های هسته ویندوز") else dtr("Linux Native Cores Status", "وضعیت فایل‌های هسته لینوکس"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                state.binaries.forEach { bin ->
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(bin.name, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            Text(bin.role, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        DesktopBadgePill(
                            text = if (bin.available) dtr("Ready", "آماده") else dtr("Missing", "یافت نشد"),
                            containerColor = if (bin.available) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                            contentColor = if (bin.available) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        // 7. Usage Guides
        item {
            DesktopCard {
                Text(dtr("Simple Usage Guides", "آموزش ساده استفاده از بخش‌ها"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                PnifoxUsageGuideCatalog.cards.forEachIndexed { idx, card ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                DesktopBadgePill(
                                    text = "%02d".format(idx + 1),
                                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                                    contentColor = MaterialTheme.colorScheme.primary,
                                )
                                DesktopBadgePill(if (isFa) card.badgeFa else card.badgeEn)
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(if (isFa) card.titleFa else card.titleEn, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(3.dp))
                            Text(if (isFa) card.howToUseFa else card.howToUseEn, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showBackupDialog) {
        val qrMatrix by produceState<List<BooleanArray>?>(initialValue = null, backupQrToken) {
            value = if (backupQrToken.isBlank() || backupQrToken.length > 2900) {
                null
            } else {
                withContext(Dispatchers.Default) {
                    runCatching { ConfigBackupCodec.generateQrMatrix(backupQrToken, 220) }.getOrNull()
                }
            }
        }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(dtr("pnifox Backup (QR & JSON)", "بکاپ همگام‌سازی pnifox"), fontWeight = FontWeight.Bold) },
            text = {
                DesktopScrollableColumn(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val renderedQr = qrMatrix
                    if (renderedQr != null && backupQrToken.length <= 2900) {
                        DesktopQrMatrixCanvas(matrix = renderedQr, size = 196.dp)
                        Text(
                            text = dtr("Scan this QR on Android pnifox -> Settings -> Backup -> Scan QR.", "این کد QR را در pnifox اندروید اسکن کنید."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = dtr("Backup is large for 1 QR code; copy token or JSON below.", "حجم بکاپ برای یک QR زیاد است؛ از توکن یا JSON زیر استفاده کنید."),
                            style = MaterialTheme.typography.labelSmall,
                            color = DesktopSpatialTokens.Warning,
                        )
                    }
                    DesktopTechnicalCopyRow(
                        label = dtr("Share Token (pnifox://backup/...)", "توکن فشرده بکاپ"),
                        value = backupQrToken,
                    )
                    val jsonCopiedBanner = dtr("Full JSON backup copied to clipboard.", "بکاپ JSON کپی شد.")
                    DesktopSecondaryButton(
                        text = dtr("Copy Full JSON", "کپی کامل JSON بکاپ"),
                        icon = Icons.Rounded.ContentCopy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            runCatching { clipboard.setText(AnnotatedString(backupJsonText)) }
                            holder.setBanner(jsonCopiedBanner)
                        },
                    )
                    DesktopSettingDivider()
                    OutlinedTextField(
                        value = backupPasteInput,
                        onValueChange = { backupPasteInput = it },
                        label = { Text(dtr("Paste JSON or pnifox://backup token", "جای‌گذاری JSON یا توکن بکاپ")) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                DesktopPrimaryButton(
                    text = dtr("Restore Pasted", "بازیابی متن"),
                    enabled = backupPasteInput.isNotBlank(),
                    onClick = {
                        holder.importBackup(backupPasteInput)
                        showBackupDialog = false
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text(dtr("Close", "بستن")) }
            },
        )
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FirefoxVpnDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val ff = state.firefox
    val isConnected = state.tunnelState is TunnelState.Connected && state.tunnelState.section == ActiveSectionEngine.FIREFOX_VPN
    val isConnecting = state.tunnelState is TunnelState.Connecting && state.tunnelState.section == ActiveSectionEngine.FIREFOX_VPN
    val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY && !state.persisted.tunPromptDismissed

    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var challengeInput by remember { mutableStateOf("") }
    var locationSearch by remember { mutableStateOf("") }
    var showAllLocations by remember { mutableStateOf(false) }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        holder.initFirefoxPanel()
    }
    val isWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    androidx.compose.runtime.LaunchedEffect(isConnected, isWindowFocused) {
        while (isConnected && isWindowFocused) {
            kotlinx.coroutines.delay(25_000L)
            holder.refreshFirefoxQuotaAndStatus()
        }
    }
    androidx.compose.runtime.LaunchedEffect(ff.signIn?.step) {
        challengeInput = ""
        if (ff.signIn?.step == "done" || ff.signIn?.step == "cancelled") {
            passwordInput = ""
        }
    }

    val currentSelectionLabel = when {
        ff.status.selection.equals("fastest", ignoreCase = true) -> dtr("Auto (Fastest)", "خودکار (سریع‌ترین)")
        ff.status.selection.isBlank() -> dtr("Auto (Recommended)", "خودکار (پیشنهادی)")
        else -> {
            val flag = ir.pnifox.core.network.FirefoxPanelClient.countryFlagEmoji(ff.status.selection)
            val name = ff.status.selectionName.ifBlank { ff.status.selection.uppercase() }
            "$flag $name"
        }
    }

    DesktopScrollableLazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Hero Connect Card
        item {
            DesktopCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopFoxMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.FIREFOX_VPN,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.FIREFOX_VPN) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.FIREFOX_VPN) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DesktopBadgePill(currentSelectionLabel)
                            DesktopBadgePill(dtr("50 GB/mo Free (${ff.coreSettings.transport.uppercase()})", "۵۰ گیگ رایگان • ${ff.coreSettings.transport.uppercase()}"))
                            ir.pnifox.desktop.ui.DesktopInfoPopupButton(
                                title = dtr("Firefox VPN Guide", "راهنمای فایرفاکس VPN (موزیلا)"),
                                body = dtr(
                                    "• Uses Mozilla's built-in Firefox VPN (IP Protection) over Fastly HTTP/2 & HTTP/3 — no VPS required.\n• Free 50 GB/month per Mozilla account (promo unlimited until Jan 31, 2027), with automatic multi-account rotation.\n• Sign in with your Mozilla email & password right here inside pnifox (or click Create Account), pick any country, test real ping, and click Connect.\n• Supports web & app ports (TCP 80/443/8080/8443 & UDP 80/443/3478/8080/8443/49152-65534).",
                                    "• از سرورهای Fastly سرویس رایگان فایرفاکس (موزیلا) با تونل رمزنگاری‌شده HTTP/2 و HTTP/3 استفاده می‌کند و نیازی به خرید سرور ندارد.\n• هر حساب رایگان موزیلا ماهانه ۵۰ گیگ حجم دارد (تا ۳۱ ژانویه ۲۰۲۷ موقتاً نامحدود است) و می‌توانید چند اکانت اضافه کنید تا خودکار جابه‌جا شوند.\n• ایمیل و رمز موزیلا را همین‌جا داخل pnifox وارد کنید (یا روی «ساخت حساب» بزنید)، کشور دلخواه را انتخاب کنید و دکمه اتصال را بزنید.\n• مناسب وب‌گردی، تلگرام، یوتیوب و هوش مصنوعی (پورت‌های 80/443/8080/8443) همراه با Bypass Iran و Per-App Proxy.",
                                ),
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.FIREFOX_VPN) },
                    )
                }
            }
        }

        // Banner
        if (ff.bannerMessage.isNotBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (ff.bannerIsError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = ff.bannerMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (ff.bannerIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
            }
        }

        // 1B. Step-by-Step Firefox VPN Setup Guide
        item {
            DesktopCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        text = dtr("Step-by-Step Firefox VPN Guide", "راهنمای مرحله‌به‌مرحله اتصال به فایرفاکس VPN"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = dtr(
                            "1. Create or Sign In: If you don't have a Mozilla account, click \"Create Account\" below (or register free at accounts.firefox.com). Otherwise enter your Mozilla email & password below and click Sign In.",
                            "۱. ساخت یا ورود به حساب موزیلا: اگر حساب ندارید روی «ساخت حساب» بزنید (یا رایگان در accounts.firefox.com بسازید). در غیر این صورت ایمیل و رمز موزیلا را پایین وارد کنید و دکمه ورود را بزنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = dtr(
                            "2. Verify Email Code (if asked): If Mozilla sends a 6-digit verification code to your email, enter it in the verification box right here. Each free account gives 50 GB/month and you can add multiple accounts.",
                            "۲. تأیید کد ایمیل (در صورت نیاز): اگر موزیلا کد ۶ رقمی به ایمیلتان فرستاد، همان کد را در کادر پایین وارد کنید. هر حساب رایگان ۵۰ گیگ ماهانه دارد و می‌توانید چند حساب اضافه کنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = dtr(
                            "3. Choose Location & Connect: Select Auto (Fastest) or your preferred country below, then click Connect at the top to tunnel over Mozilla's Fastly servers.",
                            "۳. انتخاب کشور و اتصال: از بخش کشورها گزینه خودکار (سریع‌ترین) یا کشور دلخواه را انتخاب کنید و سپس دکمه «اتصال» در بالای صفحه را بزنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = dtr(
                            "Sign-in & Chaining Tip: First test Mozilla signup/login without any VPN to see if it works directly; if blocked, sign in using any working VPN (or another section in PNI Fox). After sign-in, if Direct connection fails on your ISP, switch 'Chain Mode (Upstream Bridge)' below to 'Chain via WARP' or 'Chain via OpenRung'.",
                            "نکته ورود و زنجیر کردن (Chain): اول بدون فیلترشکن تست کنید ببینید ثبت‌نام و ورود موزیلا روی اینترنت شما باز می‌شود یا نه؛ اگر باز نشد با هر فیلترشکن دیگری (یا بخش‌های دیگر همین برنامه) لاگین شوید. بعد از ورود هم اگر اتصال مستقیم (Direct) روی اینترنت شما وصل نشد، از بخش «اتصال زنجیره‌ای (پل عبوری)» پایین گزینه «زنجیره با WARP» یا «زنجیره با OpenRung» را انتخاب کنید.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // 2. Native In-App Mozilla Accounts & Login Card
        item {
            var revealAccountEmails by remember { mutableStateOf(false) }
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.AccountCircle, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = dtr("Mozilla Accounts (In-App Sign-In)", "حساب‌های فایرفاکس (ورود داخل برنامه)"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (ff.accounts.isNotEmpty()) {
                            ir.pnifox.desktop.ui.DesktopFoxEyePrivacyToggle(
                                revealed = revealAccountEmails,
                                onToggle = { revealAccountEmails = !revealAccountEmails },
                            )
                        }
                        IconButton(onClick = { holder.refreshFirefoxPanel() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                        }
                    }
                }

                if (ff.accounts.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ff.accounts.forEach { acc ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (acc.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = ir.pnifox.desktop.ui.maskDesktopEmailForPrivacy(acc.email.ifBlank { acc.id }, revealed = revealAccountEmails),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            val quotaLabel = if (isFa) {
                                                ir.pnifox.core.network.FirefoxPanelClient.formatQuotaFa(acc)
                                            } else {
                                                when {
                                                    acc.unlimited -> "Unlimited (Mozilla Premium)"
                                                    acc.limitBytes <= 0L -> "Quota unknown"
                                                    else -> String.format(
                                                        java.util.Locale.US,
                                                        "%.1f / %.0f GB remaining",
                                                        acc.remainingBytes / (1024.0 * 1024.0 * 1024.0),
                                                        acc.limitBytes / (1024.0 * 1024.0 * 1024.0),
                                                    )
                                                }
                                            }
                                            Text(
                                                text = quotaLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        DesktopBadgePill(
                                            when {
                                                acc.active -> dtr("Active", "فعال")
                                                acc.status.equals("ready", true) -> dtr("Ready", "آماده")
                                                else -> acc.status.ifBlank { "OK" }
                                            },
                                        )
                                    }
                                    if (!acc.unlimited && acc.limitBytes > 0L) {
                                        val frac = (acc.usedPercent / 100.0).toFloat().coerceIn(0f, 1f)
                                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (!acc.active) {
                                            TextButton(onClick = { holder.activateFirefoxAccount(acc.id) }) {
                                                Text(dtr("Use Now", "انتخاب این حساب"))
                                            }
                                        }
                                        TextButton(onClick = { holder.refreshFirefoxAccountQuota(acc.id) }) {
                                            Text(dtr("Refresh Quota", "بروزرسانی حجم"))
                                        }
                                        Spacer(Modifier.weight(1f))
                                        IconButton(onClick = { holder.removeFirefoxAccount(acc.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                    Spacer(Modifier.height(10.dp))
                }

                val signIn = ff.signIn
                if (signIn != null && !signIn.isTerminal) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = when (signIn.step) {
                                "need_email_code" -> dtr("Enter Email Verification Code", "کد تایید ارسال‌شده به ایمیل را وارد کنید")
                                "need_totp" -> dtr("Enter Authenticator (TOTP) Code", "کد ۶ رقمی Authenticator را وارد کنید")
                                "need_unblock_code" -> dtr("Enter Mozilla Unblock Code", "کد Unblock ارسال‌شده به ایمیل را وارد کنید")
                                "need_captcha" -> dtr("Solve Security CAPTCHA", "کد تصویر امنیتی (کپچا) را وارد کنید")
                                "need_email_link" -> dtr("Open the confirmation link sent to your email...", "لینک تایید ارسال‌شده به ایمیلتان را باز کنید...")
                                else -> dtr("Signing in to Mozilla...", "در حال ارتباط با حساب موزیلا...")
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        if (signIn.error.isNotBlank()) {
                            Text(
                                text = if (isFa) ir.pnifox.core.network.FirefoxPanelClient.translateSignInErrorFa(signIn) else signIn.error,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (signIn.step == "need_captcha" && signIn.captchaDataUrl.isNotBlank()) {
                            val bmp by produceState<androidx.compose.ui.graphics.ImageBitmap?>(initialValue = null, signIn.captchaDataUrl) {
                                value = withContext(Dispatchers.Default) {
                                    runCatching {
                                        val b64 = signIn.captchaDataUrl.substringAfter("base64,", signIn.captchaDataUrl)
                                        val bytes = java.util.Base64.getDecoder().decode(b64)
                                        org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
                                    }.getOrNull()
                                }
                            }
                            val captchaBmp = bmp
                            if (captchaBmp != null) {
                                androidx.compose.foundation.Image(
                                    bitmap = captchaBmp,
                                    contentDescription = "CAPTCHA",
                                    modifier = Modifier.fillMaxWidth().height(90.dp),
                                )
                            }
                        }
                        if (signIn.isWaitingForInput) {
                            OutlinedTextField(
                                value = challengeInput,
                                onValueChange = { challengeInput = it },
                                label = { Text(dtr("Verification Code", "کد تایید")) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    enabled = !ff.isSubmittingSignIn && challengeInput.isNotBlank(),
                                    onClick = { holder.submitFirefoxSignInAnswer(challengeInput) },
                                ) {
                                    Text(dtr("Verify", "تایید کد"))
                                }
                                OutlinedButton(onClick = { holder.cancelFirefoxSignIn() }) {
                                    Text(dtr("Cancel", "انصراف"))
                                }
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Text(signIn.message.ifBlank { dtr("Waiting for Mozilla...", "منتظر پاسخ موزیلا...") }, style = MaterialTheme.typography.bodySmall)
                                Spacer(Modifier.weight(1f))
                                TextButton(onClick = { holder.cancelFirefoxSignIn() }) { Text(dtr("Cancel", "لغو")) }
                            }
                        }
                    }
                } else {
                    Text(
                        text = dtr(
                            "Enter your free Mozilla / Firefox account email and password right here — no browser needed.",
                            "ایمیل و رمز حساب رایگان موزیلا (فایرفاکس) را همین‌جا وارد کنید؛ اگر حساب ندارید روی «ساخت حساب» بزنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            label = { Text(dtr("Mozilla Email", "ایمیل حساب موزیلا")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = passwordInput,
                            onValueChange = { passwordInput = it },
                            label = { Text(dtr("Password", "رمز عبور")) },
                            singleLine = true,
                            visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else androidx.compose.ui.text.input.PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showPassword = !showPassword }) {
                                    Icon(
                                        imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = "Toggle password",
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = !ff.isSubmittingSignIn && emailInput.isNotBlank() && passwordInput.isNotBlank(),
                            onClick = { holder.startFirefoxSignIn(emailInput, passwordInput) },
                        ) {
                            if (ff.isSubmittingSignIn) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text(dtr("Sign In", "ورود به حساب"))
                            }
                        }
                        OutlinedButton(onClick = { holder.openMozillaCreateAccount() }) {
                            Text(dtr("Create Mozilla Account", "ساخت حساب جدید موزیلا"))
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(14.dp))
                        }
                        OutlinedButton(onClick = { holder.openExternal("https://accounts.firefox.com/settings") }) {
                            Text(dtr("Google/Apple Account? Set Password", "حساب گوگل/اپل دارید؟ (تنظیم رمز)"))
                        }
                        if (signIn?.isBotBlocked == true) {
                            OutlinedButton(onClick = { holder.openFirefoxAccountPanel() }) {
                                Text(dtr("Fallback: Browser Panel", "ورود جایگزین مرورگر"))
                            }
                        }
                    }
                }
            }
        }

        // 3. Native In-App Countries & Servers Card
        item {
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.Public, null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = dtr("Countries & Servers", "کشورها و سرورهای فایرفاکس"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    OutlinedButton(
                        enabled = !ff.isPingingLocations,
                        onClick = { holder.pingAllFirefoxLocations() },
                    ) {
                        if (ff.isPingingLocations) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Testing...", "در حال تست پینگ..."))
                        } else {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Test All Pings", "تست پینگ کشورها"))
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val autoRecommendedLbl = dtr("Auto (Recommended)", "خودکار (پیشنهادی)")
                    val autoFastestLbl = dtr("Auto (Fastest)", "خودکار (سریع‌ترین)")
                    FilterChip(
                        selected = ff.status.selection.isBlank(),
                        onClick = { holder.selectFirefoxLocation("", autoRecommendedLbl) },
                        label = { Text(autoRecommendedLbl) },
                    )
                    FilterChip(
                        selected = ff.status.selection.equals("fastest", ignoreCase = true),
                        onClick = { holder.selectFirefoxLocation("fastest", autoFastestLbl) },
                        label = { Text(autoFastestLbl) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = locationSearch,
                    onValueChange = { locationSearch = it },
                    placeholder = { Text(dtr("Search country...", "جستجوی کشور (مثلاً Germany یا DE)...")) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, modifier = Modifier.size(18.dp)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))

                val filtered = remember(ff.locations, locationSearch) {
                    val q = locationSearch.trim()
                    val list = if (q.isBlank()) ff.locations else ff.locations.filter {
                        it.name.contains(q, true) || it.code.contains(q, true) || it.city.contains(q, true)
                    }
                    list.sortedWith(
                        compareBy<ir.pnifox.core.network.FirefoxLocationInfo>(
                            { when { it.pingMs > 0L -> 0; it.pingError.isBlank() -> 1; else -> 2 } },
                            { if (it.pingMs > 0L) it.pingMs else Long.MAX_VALUE },
                            { it.name },
                        ),
                    )
                }
                if (filtered.isEmpty()) {
                    Text(
                        text = if (ff.isLoading) dtr("Loading countries...", "در حال دریافت لیست کشورها...") else dtr("No countries loaded yet. Click Refresh.", "لیست کشورها هنوز لود نشده؛ دکمه بروزرسانی بالا را بزنید."),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    val visible = if (showAllLocations || locationSearch.isNotBlank()) filtered else filtered.take(12)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        visible.forEach { loc ->
                            val isSelected = ff.status.selection.equals(loc.code, ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                ),
                                modifier = Modifier.fillMaxWidth().clickable {
                                    holder.selectFirefoxLocation(loc.code, "${loc.flagEmoji} ${loc.name}")
                                },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ir.pnifox.desktop.ui.DesktopCountryFlag(locationOrCode = loc.code, width = 26.dp, height = 18.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(loc.name.ifBlank { loc.code }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                        val sub = listOf(loc.city, loc.code).filter { it.isNotBlank() }.joinToString(" • ")
                                        if (sub.isNotBlank()) {
                                            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    if (loc.pingMs > 0L) {
                                        DesktopBadgePill("${loc.pingMs} ms")
                                        Spacer(Modifier.width(6.dp))
                                    } else if (loc.pingError.isNotBlank()) {
                                        DesktopBadgePill(dtr("Err", "خطا"))
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    if (isSelected) {
                                        Icon(Icons.Rounded.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                    if (locationSearch.isBlank() && filtered.size > 12) {
                        Spacer(Modifier.height(6.dp))
                        TextButton(onClick = { showAllLocations = !showAllLocations }, modifier = Modifier.fillMaxWidth()) {
                            Text(if (showAllLocations) dtr("Show fewer countries", "نمایش کمتر") else dtr("Show all ${filtered.size} countries", "نمایش همه ${filtered.size} کشور"))
                        }
                    }
                }
            }
        }

        // 4. Native In-App Protocol & Anti-Censorship Settings Card
        item {
            DesktopCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary)
                    Text(dtr("Connection & Protocol Settings", "تنظیمات پروتکل و دور زدن فیلترینگ"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                Text(dtr("Transport Protocol", "پروتکل اتصال"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("h3" to "HTTP/3 (QUIC)", "h2" to "HTTP/2 (TCP)", "h1" to "HTTP/1.1").forEach { (key, label) ->
                        FilterChip(
                            selected = ff.coreSettings.transport.equals(key, true),
                            enabled = !ff.isSavingSettings,
                            onClick = { holder.updateFirefoxCoreSettings(key, ff.coreSettings.ipVersion, ff.coreSettings.helloSplit) },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(dtr("TLS Fragmentation (Hello Split)", "تکه‌تکه‌سازی TLS (ضدفیلتر)"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("off" to dtr("Off", "خاموش"), "sni" to "SNI", "record" to "Record", "first-byte" to "First-Byte").forEach { (key, label) ->
                        FilterChip(
                            selected = ff.coreSettings.helloSplit.equals(key, true),
                            enabled = !ff.isSavingSettings,
                            onClick = { holder.updateFirefoxCoreSettings(ff.coreSettings.transport, ff.coreSettings.ipVersion, key) },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(dtr("IP Version", "نسخه IP"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to dtr("Auto", "خودکار"), "ipv4" to "IPv4", "ipv6" to "IPv6", "dual" to "Dual").forEach { (key, label) ->
                        FilterChip(
                            selected = ff.coreSettings.ipVersion.equals(key, true),
                            enabled = !ff.isSavingSettings,
                            onClick = { holder.updateFirefoxCoreSettings(ff.coreSettings.transport, key, ff.coreSettings.helloSplit) },
                            label = { Text(label) },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                Spacer(Modifier.height(10.dp))
                val ffBridgeMode = state.persisted.appSettings.effectiveFirefoxBridgeMode()
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (ffBridgeMode != "direct") {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = dtr("Chain Mode (Upstream Bridge)", "اتصال زنجیره‌ای (پل عبوری)"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = dtr(
                                "On restricted networks (like Irancell), chain Firefox VPN through built-in WARP or OpenRung while keeping Mozilla's clean IP.",
                                "در شبکه‌های محدود (مثل ایرانسل) می‌توانید فایرفاکس VPN را از طریق WARP یا OpenRung زنجیره کنید و همچنان آی‌پی تمیز موزیلا بگیرید.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        DesktopListDropdown(
                            label = dtr("Upstream Bridge Mode", "حالت پل عبوری (لایه اول)"),
                            selectedId = ffBridgeMode,
                            options = listOf(
                                DesktopDropdownOption("direct", dtr("Direct", "مستقیم"), dtr("Connect directly to Mozilla Fastly", "اتصال مستقیم بدون پل")),
                                DesktopDropdownOption("warp", dtr("Chain via WARP", "زنجیره با WARP"), dtr("Tunnel through Cloudflare WARP MASQUE", "عبور از پل WARP / MASQUE")),
                                DesktopDropdownOption("openrung", dtr("Chain via OpenRung", "زنجیره با OpenRung"), dtr("Tunnel through OpenRung relay", "عبور از پل OpenRung")),
                            ),
                            onSelect = { modeId ->
                                holder.updateApp {
                                    it.copy(
                                        firefoxBridgeMode = modeId,
                                        firefoxIrancellBridgeEnabled = (modeId == "warp"),
                                    )
                                }
                                if (isConnected) holder.reconnectActive()
                            },
                        )
                        if (ffBridgeMode != "direct") {
                            DesktopChainBridgeSettingsCard(
                                bridgeType = ffBridgeMode,
                                settings = state.persisted.appSettings.chainBridgeSettings,
                                onUpdate = { block -> holder.updateChainBridgeSettings(block) },
                                savedProfiles = state.persisted.profiles,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                var edgeIpInput by remember(ff.coreSettings.edge) { mutableStateOf(ff.coreSettings.edge) }
                Text(
                    text = dtr("Clean Fastly Edge IP (Optional)", "آی‌پی تمیز Fastly (اختیاری - Edge IP)"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = dtr(
                        "Optional: Enter a clean Fastly IP or CIDR to override default server IPs. Leave blank for normal use.",
                        "اختیاری: اگر آی‌پی تمیز Fastly دارید اینجا وارد کنید تا جایگزین آی‌پی پیش‌فرض شود. در حالت عادی خالی بگذارید.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                OutlinedTextField(
                    value = edgeIpInput,
                    onValueChange = { edgeIpInput = it },
                    label = { Text(dtr("e.g. 151.101.1.91 (leave blank for Auto)", "مثلاً 151.101.1.91 (در حالت عادی خالی بگذارید)")) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(8.dp))
                val trimmedEdge = edgeIpInput.trim()
                val edgeValid = trimmedEdge.isEmpty() ||
                    trimmedEdge.matches(Regex("""^(\d{1,3}\.){3}\d{1,3}(/\d{1,2})?$""")) ||
                    trimmedEdge.contains(':')
                Button(
                    enabled = !ff.isSavingSettings && edgeValid,
                    onClick = {
                        holder.updateFirefoxRelaySettings(
                            apiRelay = ff.coreSettings.apiRelay,
                            apiRelayEnabled = ff.coreSettings.apiRelayEnabled,
                            sharedRelayEnabled = ff.coreSettings.sharedRelayEnabled,
                            apiRelayEch = ff.coreSettings.apiRelayEch,
                            edge = trimmedEdge,
                        )
                    },
                ) { Text(dtr("Save Fastly IP", "ذخیره آی‌پی Fastly")) }
            }
        }

        // 5. Step-by-Step Firefox VPN Guide Card
        item {
            var expandedGuide by remember { mutableStateOf(false) }
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expandedGuide = !expandedGuide },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dtr("Firefox VPN Features & Step-by-Step Guide", "آموزش گام‌به‌گام و ویژگی‌های فایرفاکس VPN"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = dtr("Clean Fastly IP for IP-sensitive sites, 50 GB/mo free, multi-account & port limits", "آی‌پی تمیز برای سایت‌های حساس، ۵۰ گیگ رایگان، چند اکانت و محدودیت پورت‌ها"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { expandedGuide = !expandedGuide }) {
                        Text(if (expandedGuide) dtr("Hide", "بستن") else dtr("Guide", "مشاهده آموزش"))
                    }
                }
                if (expandedGuide) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = dtr(
                            "• Why Tier 1: Uses Mozilla's Fastly HTTP/2 & HTTP/3 servers with clean, low-CAPTCHA IPs — passes Gemini, ChatGPT, Claude, Spotify, Telegram & YouTube.\n" +
                                "• Quota: Free 50 GB/month per Mozilla account (promo unlimited until Jan 31, 2027), and you can add multiple accounts for automatic rotation.\n" +
                                "• How to Connect:\n" +
                                "  1) Click 'Create Mozilla Account' if you don't have one (accounts.firefox.com), register for free, and return here.\n" +
                                "  2) Enter your Mozilla email & password above (any email code, TOTP, or CAPTCHA is handled right inside pnifox).\n" +
                                "  3) Pick 'Auto (Recommended)', 'Auto (Fastest)', or any country (run 'Test All Pings' after signing in).\n" +
                                "  4) Click Connect!\n" +
                                "• Port Limits: Supports TCP 80/443/8080/8443 and UDP 80/443/3478/8080/8443/49152-65534 (ideal for web/apps/voice; not for SSH/22 or custom-port games).",
                            "• چرا سطح ۱؟ از سرورهای Fastly موزیلا با آی‌پی بسیار تمیز و بدون کپچا استفاده می‌کند و همه تحریم‌ها و سایت‌های حساس (جمنای، ChatGPT، کلود، اسپاتیفای، تلگرام، یوتیوب) را رد می‌کند.\n" +
                                "• حجم رایگان: هر حساب موزیلا ماهانه ۵۰ گیگ رایگان دارد (تا ۳۱ ژانویه ۲۰۲۷ موقتاً نامحدود است) و می‌توانید چند اکانت اضافه کنید.\n" +
                                "• مراحل اتصال:\n" +
                                "  ۱) اگر حساب ندارید روی «ساخت حساب جدید موزیلا» بزنید. اگر با جیمیل گوگل ثبت‌نام کرده‌اید، در مرورگر وارد accounts.firefox.com/settings شوید، با گوگل لاگین کنید، در بخش Security -> Password یک رمز بسازید و بعد برگردید.\n" +
                                "  ۲) ایمیل و رمز موزیلا را بالا وارد کنید (کد ایمیل، TOTP و کپچا همین‌جا داخل pnifox پرسیده می‌شود).\n" +
                                "  ۳) کشور دلخواه یا «خودکار (سریع‌ترین)» را انتخاب کنید (تست پینگ بعد از اضافه کردن حساب فعال است).\n" +
                                "  ۴) دکمه اتصال را بزنید!\n" +
                                "• محدودیت پورت: مخصوص وب، اپ‌ها و تماس صوتی (پورت‌های 80/443/8080/8443)؛ برای SSH/22 یا بازی‌های با پورت خاص نیست.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun DesktopDnsGuideBox(
    guide: DnsOptionGuide,
    isFa: Boolean,
) {
    var expanded by remember(guide.titleEn) { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = if (isFa) "${guide.titleFa}: ${guide.bestForFa}" else "${guide.titleEn}: ${guide.bestForEn}",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = if (expanded) 4 else 2,
                )
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, modifier = Modifier.size(18.dp))
            }
            if (expanded) {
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
