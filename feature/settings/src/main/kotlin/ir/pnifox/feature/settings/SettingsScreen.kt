package ir.pnifox.feature.settings

import androidx.compose.foundation.horizontalScroll
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.ui.PnifoxPrimaryButton
import ir.pnifox.core.ui.PnifoxSecondaryButton
import ir.pnifox.core.ui.PnifoxSpatialTokens
import ir.pnifox.core.ui.QrCodeMatrixCanvas
import ir.pnifox.core.ui.SpatialSettingDivider
import ir.pnifox.core.ui.SpatialTechnicalValueRow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.pnifox.core.model.AccentColorPref
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.PnifoxUsageGuideCatalog
import ir.pnifox.core.model.ThemeModePref
import ir.pnifox.core.model.TunnelState
import kotlinx.coroutines.launch
import ir.pnifox.core.model.UpdateCheckState
import ir.pnifox.core.model.UpdateDownloadState
import ir.pnifox.core.vpn.AndroidInAppUpdater
import androidx.compose.ui.text.font.FontFamily
import ir.pnifox.core.ui.CoreLogsModalSheet
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxThemeStudioSection
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.PnifoxSwitchRow
import ir.pnifox.core.ui.R as UiR
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.RulesetsEditorContent
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var expandAdvancedAether by remember { mutableStateOf(false) }
    var expandBinaries by remember { mutableStateOf(true) }
    var expandGuide by remember { mutableStateOf(false) }
    var showLogsSheet by remember { mutableStateOf(false) }
    var showPerAppDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var backupQrToken by remember { mutableStateOf("") }
    var backupJsonText by remember { mutableStateOf("") }
    var backupPasteInput by remember { mutableStateOf("") }
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()

    val backupQrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { viewModel.importBackup(it) }
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().statusBarsPadding(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                    Text(tr("Settings & Guides", "تنظیمات و راهنما"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    IconButton(onClick = viewModel::resetDefaults) { Icon(Icons.Rounded.RestartAlt, contentDescription = "Reset") }
                }
            }

            if (!state.statusBanner.isNullOrBlank()) {
                item {
                    PnifoxCard(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentPadding = 12.dp,
                        modifier = Modifier.clickable { viewModel.dismissBanner() },
                    ) {
                        Text(state.statusBanner.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // 1. Appearance & Language (English default + optional Persian switch)
            item { PnifoxSectionLabel(title = tr("Appearance & Language", "ظاهر و زبان برنامه")) }
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Text(tr("Language", "زبان"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppLanguage.entries.forEach { lang ->
                            FilterChip(
                                selected = state.appSettings.language == lang,
                                onClick = { viewModel.updateApp { it.copy(language = lang) } },
                                label = { Text(lang.displayLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    PnifoxThemeStudioSection(
                        themeMode = state.appSettings.themeMode,
                        accentColor = state.appSettings.accentColor,
                        palette = state.appSettings.themePalette,
                        onSelectPreset = { preset ->
                            viewModel.updateApp { cur ->
                                cur.copy(
                                    themeMode = if (preset.preferLight) ThemeModePref.LIGHT else ThemeModePref.DARK,
                                    accentColor = preset.defaultAccent,
                                    themePalette = cur.themePalette.copy(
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
                        onSelectThemeMode = { mode -> viewModel.setThemeMode(mode) },
                        onSelectAccent = { accent -> viewModel.setAccentColor(accent) },
                        onUpdatePalette = { pal -> viewModel.updateApp { it.copy(themePalette = pal) } },
                    )
                }
            }

            // 2. Global & Routing Card (includes VPN / Proxy Mode moved from Top Bar)
            item { PnifoxSectionLabel(title = tr("Connection Mode & Routing", "حالت اتصال و تنظیمات شبکه")) }
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Text(
                        text = tr("Connection Mode (VPN vs Proxy)", "حالت اتصال (VPN یا پروکسی)"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ir.pnifox.core.model.ConnectionMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.appSettings.connectionMode == mode,
                                onClick = { viewModel.updateApp { it.copy(connectionMode = mode) } },
                                label = { Text(if (isFa) mode.labelFa else mode.labelEn, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    PnifoxSwitchRow(
                        title = tr("Auto-Reconnect on Internet Drop / Change", "اتصال مجدد خودکار هنگام قطع و وصل اینترنت"),
                        subtitle = tr("Automatically refreshes tunnel when Wi-Fi or mobile data reconnects.", "هنگام قطع و وصل شدن اینترنت بدون نیاز به خاموش و روشن دستی، اتصال را رفرش می‌کند."),
                        checked = state.appSettings.autoReconnectOnNetworkChange,
                        onCheckedChange = { c -> viewModel.updateApp { it.copy(autoReconnectOnNetworkChange = c) } },
                    )
                    PnifoxSwitchRow(title = "Chain Proxies", checked = state.appSettings.chainProxies, onCheckedChange = { c -> viewModel.updateApp { it.copy(chainProxies = c) } })
                    PnifoxSwitchRow(title = "Fake DNS", checked = state.appSettings.fakeDnsEnabled, onCheckedChange = { c -> viewModel.updateApp { it.copy(fakeDnsEnabled = c) } })
                    PnifoxSwitchRow(title = "IPv6 Routing", checked = state.appSettings.ipv6Enabled, onCheckedChange = { c -> viewModel.updateApp { it.copy(ipv6Enabled = c) } })
                    PnifoxSwitchRow(title = "Allow LAN", checked = state.appSettings.allowLan, onCheckedChange = { c -> viewModel.updateApp { it.copy(allowLan = c) } })
                    Spacer(Modifier.height(8.dp))
                    Text(
                        tr("Global Foreign DNS (All Cores — IP or DoH)", "DNS خارجی سراسری (کل هسته‌ها — IP یا DoH)"),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ir.pnifox.core.model.GlobalDnsCatalog.foreignPresets.forEach { preset ->
                            FilterChip(
                                selected = state.appSettings.localDns.trim().equals(preset.endpoint, ignoreCase = true),
                                onClick = { viewModel.updateApp { it.copy(localDns = preset.endpoint) } },
                                label = { Text(if (isFa) preset.labelFa else preset.labelEn, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = state.appSettings.localDns,
                            onValueChange = { v -> viewModel.updateApp { it.copy(localDns = v) } },
                            label = { Text(tr("Foreign DNS (IP / DoH)", "DNS خارجی (IP / DoH)")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = state.appSettings.antiSanctionDns,
                            onValueChange = { v -> viewModel.updateApp { it.copy(antiSanctionDns = v) } },
                            label = { Text(tr("Domestic DNS (Iran)", "DNS داخلی (شکن/...)")) },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ir.pnifox.core.model.GlobalDnsCatalog.domesticPresets.forEach { preset ->
                            FilterChip(
                                selected = state.appSettings.antiSanctionDns.trim().equals(preset.endpoint, ignoreCase = true),
                                onClick = { viewModel.updateApp { it.copy(antiSanctionDns = preset.endpoint) } },
                                label = { Text(if (isFa) preset.labelFa else preset.labelEn, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    var expandEngineDns by remember { mutableStateOf(false) }
                    TextButton(onClick = { expandEngineDns = !expandEngineDns }) {
                        Text(
                            tr(
                                if (expandEngineDns) "Hide Per-Engine DNS Overrides" else "Per-Engine DNS Overrides (${state.appSettings.perEngineDnsOverrides.count { it.value.isNotBlank() }} active)",
                                if (expandEngineDns) "بستن تنظیم DNS اختصاصی هر هسته" else "تنظیم DNS اختصاصی برای هر هسته (${state.appSettings.perEngineDnsOverrides.count { it.value.isNotBlank() }} فعال)",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (expandEngineDns) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ir.pnifox.core.model.GlobalDnsCatalog.configurableEngines.forEach { eng ->
                                val curDns = state.appSettings.perEngineDnsOverrides[eng.name].orEmpty()
                                OutlinedTextField(
                                    value = curDns,
                                    onValueChange = { v ->
                                        viewModel.updateApp { cur ->
                                            val next = cur.perEngineDnsOverrides.toMutableMap()
                                            if (v.isBlank()) next.remove(eng.name) else next[eng.name] = v
                                            cur.copy(perEngineDnsOverrides = next)
                                        }
                                    },
                                    label = { Text(if (isFa) "DNS اختصاصی ${eng.titleFa}" else "${eng.titleEn} DNS") },
                                    placeholder = { Text(state.appSettings.localDns.ifBlank { "1.1.1.1" }) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("SOCKS5: 127.0.0.1:${state.aetherSettings.localSocksPort} • HTTP LAN: ${state.appSettings.httpProxyPort} • MTU: ${state.appSettings.mtu}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // 2a-0. Per-App Proxy (Split Tunneling by App)
            item { PnifoxSectionLabel(title = tr("Per-App Proxy (Split Tunneling)", "پروکسی جداگانه برنامه‌ها (Per-App Proxy)")) }
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    val perAppOn = state.appSettings.perAppProxyEnabled
                    val isWl = state.appSettings.perAppWhitelistMode
                    val pkgCount = state.appSettings.perAppPackages.size
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Apps, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Choose Which Apps Use VPN", "انتخاب برنامه‌های مجاز / غیرمجاز برای تونل"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = when {
                                    !perAppOn -> tr("Off — All apps route through VPN", "خاموش — همه برنامه‌ها از VPN رد می‌شوند")
                                    isWl -> tr("Allow Only: $pkgCount apps use VPN", "حالت مجاز: فقط $pkgCount برنامه از VPN رد می‌شوند")
                                    else -> tr("Bypass: $pkgCount apps skip VPN (direct)", "حالت مستثنی: $pkgCount برنامه مستقیم بدون VPN")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (perAppOn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { showPerAppDialog = true },
                            shape = RoundedCornerShape(10.dp),
                        ) {
                            Text(tr("Configure", "انتخاب اپ‌ها"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // 2a. Hotspot / LAN VPN Sharing Card (Share VPN to Laptop & iOS)
            item { PnifoxSectionLabel(title = tr("Hotspot & LAN VPN Sharing", "اشتراک‌گذاری VPN روی لپ‌تاپ و آیفون")) }
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.WifiTethering, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Share Phone VPN over Hotspot / Wi-Fi", "اشتراک‌گذاری اینترنت بدون تحریم به دستگاه‌های دیگر"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            val ipText = if (state.detectedLanIps.isEmpty()) {
                                tr("Turn on Hotspot/Wi-Fi and tap Refresh (usually 192.168.43.1)", "هات‌اسپات را روشن کنید و رفرش بزنید (معمولاً 192.168.43.1)")
                            } else {
                                tr("Detected Phone IP: ${state.detectedLanIps.joinToString(", ")}", "آی‌پی شناسایی‌شده گوشی: ${state.detectedLanIps.joinToString(", ")}")
                            }
                            Text(ipText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        IconButton(onClick = viewModel::refreshLanIps) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Refresh LAN IPs")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    val hostExample = state.detectedLanIps.firstOrNull() ?: "192.168.43.1"
                    SpatialTechnicalValueRow(
                        label = tr("HTTP Proxy (iPhone / Windows)", "پراکسی HTTP (آیفون / ویندوز)"),
                        value = "$hostExample:${state.appSettings.httpProxyPort}",
                    )
                    Spacer(Modifier.height(6.dp))
                    SpatialTechnicalValueRow(
                        label = tr("SOCKS5 Proxy", "پراکسی SOCKS5"),
                        value = "$hostExample:${state.aetherSettings.localSocksPort}",
                    )
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = tr(
                                    "1. Enable 'Allow LAN' above and connect VPN.\n2. iOS (iPhone/iPad): Wi-Fi -> (i) next to Hotspot -> Configure Proxy -> Manual -> Server: $hostExample, Port: ${state.appSettings.httpProxyPort}.\n3. Windows / macOS Laptop: Set HTTP Proxy to $hostExample:${state.appSettings.httpProxyPort} (or SOCKS5 to $hostExample:${state.aetherSettings.localSocksPort}).",
                                    "۱. گزینه Allow LAN بالا را روشن و وی‌پی‌ان را وصل کنید.\n۲. آیفون/آیپد (iOS): وارد Wi-Fi شوید -> آیکون (i) کنار هات‌اسپات -> Configure Proxy -> حالت Manual -> در Server مقدار $hostExample و در Port عدد ${state.appSettings.httpProxyPort} را بزنید.\n۳. لپ‌تاپ (ویندوز/مک): در تنظیمات Proxy، مقدار HTTP را روی $hostExample:${state.appSettings.httpProxyPort} (یا SOCKS5 روی $hostExample:${state.aetherSettings.localSocksPort}) تنظیم کنید.\n(نکته: موتور AETHER فقط SOCKS5 روی پورت ${state.aetherSettings.localSocksPort} و بخش سرورها/MHR هر دو پورت را پشتیبانی می‌کنند.)",
                                ),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }
            }

            // 2a-2. Cross-Platform Backup & Sync (Android <-> Windows JSON & QR)
            item {
                PnifoxSectionLabel(
                    title = tr("Cross-Device Backup (JSON & QR)", "بکاپ و انتقال بین اندروید و ویندوز"),
                    trailing = {
                        PnifoxBadgePill(
                            text = tr(
                                "${state.backupProfileCount} servers · ${state.backupSubscriptionCount} subs",
                                "${state.backupProfileCount} سرور · ${state.backupSubscriptionCount} اشتراک",
                            ),
                        )
                    },
                )
            }
            item {
                PnifoxCard(highlighted = true, contentPadding = metrics.cardPadding) {
                    Text(
                        text = tr(
                            "Transfer all servers, subscriptions, rulesets & DNS settings instantly between Android and Windows via QR code or JSON.",
                            "انتقال سریع تمام سرورها، اشتراک‌ها، قوانین مسیر و DNS بین اندروید و ویندوز با کد QR یا فایل JSON.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    PnifoxPrimaryButton(
                        text = tr("Export Backup (QR & JSON)", "ایجاد بکاپ (کد QR و JSON)"),
                        icon = Icons.Rounded.QrCode2,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            coroutineScope.launch {
                                backupQrToken = viewModel.exportBackupQrToken()
                                backupJsonText = viewModel.exportBackupJson()
                                backupPasteInput = ""
                                showBackupDialog = true
                            }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val qrScanPrompt = tr("Scan pnifox Backup QR", "اسکن QR بکاپ pnifox")
                        PnifoxSecondaryButton(
                            text = tr("Scan QR", "اسکن QR"),
                            icon = Icons.Rounded.QrCodeScanner,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                backupQrLauncher.launch(
                                    ScanOptions().apply {
                                        setPrompt(qrScanPrompt)
                                        setBeepEnabled(false)
                                    },
                                )
                            },
                        )
                        PnifoxSecondaryButton(
                            text = tr("Restore", "بازیابی"),
                            icon = Icons.Rounded.Restore,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                val clip = clipboard.getText()?.text.orEmpty()
                                viewModel.importBackup(clip)
                            },
                        )
                    }
                }
            }

            // 2b. Rulesets (Bypass Iran Websites & AdBlock)
            item { PnifoxSectionLabel(title = tr("Rulesets · Bypass Iran & AdBlock", "قوانین مسیریابی · وایت‌لیست ایران و حذف تبلیغات")) }
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    val isTunnelUp = state.tunnelState is TunnelState.Connected || state.tunnelState is TunnelState.Connecting
                    RulesetsEditorContent(
                        appSettings = state.appSettings,
                        onUpdateApp = viewModel::updateApp,
                        isTunnelConnected = isTunnelUp,
                        onApplyAndReconnect = viewModel::reconnectActiveTunnel,
                    )
                }
            }

            // 3. Native Binaries Inspection Card (Live Verification of jniLibs + pni-core.aar)
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(modifier = Modifier.fillMaxWidth().clickable { expandBinaries = !expandBinaries }, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            val readyCount = state.binaries.count { it.isAvailable }
                            Text(tr("Native Core Binaries (jniLibs)", "وضعیت هسته‌های بومی"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("$readyCount / ${state.binaries.size} native cores installed & verified", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = viewModel::refreshBinaryCheck) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh") }
                        Icon(if (expandBinaries) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandBinaries) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 10.dp)) {
                            state.binaries.forEach { st ->
                                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(st.binary.displayTitle, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                                            Text(st.binary.requiredFor, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        PnifoxBadgePill(
                                            text = if (st.isAvailable) tr("Ready", "آماده") else tr("Missing", "نصب‌نشده"),
                                            containerColor = if (st.isAvailable) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                                            contentColor = if (st.isAvailable) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Collapsible Advanced AETHER Mirror
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(modifier = Modifier.fillMaxWidth().clickable { expandAdvancedAether = !expandAdvancedAether }, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr("Advanced AETHER Parameters", "تنظیمات پیشرفته AETHER"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("Clear Psiphon cache, Exit dialMode, finalMask & CLI preview", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Icon(if (expandAdvancedAether) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandAdvancedAether) {
                        Column {
                            Spacer(Modifier.height(12.dp))
                            AdvancedAetherSection(
                                aether = state.aetherSettings,
                                commandPreview = state.commandPreview,
                                isFetchingKeys = state.isFetchingWarpKeys,
                                onUpdateAether = viewModel::updateAether,
                                onFetchWarpKeys = viewModel::fetchWarpKeys,
                                onClearPsiphonData = viewModel::clearPsiphonData,
                                onCopyCommand = { cmd -> clipboard.setText(AnnotatedString(cmd)) },
                                onOpenLogs = { showLogsSheet = true },
                            )
                        }
                    }
                }
            }

            // 5. Battery & Doze Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSwitchRow(
                        title = tr("Pause stats telemetry when screen is off", "توقف آمار هنگام خاموش بودن صفحه"),
                        subtitle = tr("Reduces battery wakeups and respects Android Doze Mode", "کاهش مصرف باتری و سازگار با Doze Mode"),
                        checked = state.appSettings.pauseTelemetryOnScreenOff,
                        onCheckedChange = { c -> viewModel.updateApp { it.copy(pauseTelemetryOnScreenOff = c) } },
                        icon = Icons.Rounded.BatteryChargingFull,
                    )
                    OutlinedButton(
                        onClick = {
                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS) else Intent(Settings.ACTION_SETTINGS)
                            runCatching { context.startActivity(intent) }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(tr("Open Android Battery Optimization", "تنظیمات صرفه‌جویی باتری اندروید"))
                    }
                }
            }

            // 6. Simple Usage & Operator Guides Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(modifier = Modifier.fillMaxWidth().clickable { expandGuide = !expandGuide }, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("User Guide: Modes, Gaming & Anti-Sanction", "راهنمای ساده استفاده (گیم، رفع تحریم و اپراتورها)"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = tr("When to use Fast WARP, Psiphon, Servers, DNS & Scanner", "توضیح ساده کاربرد هر حالت و نکات مهم"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(if (expandGuide) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                    AnimatedVisibility(visible = expandGuide) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 12.dp)) {
                            PnifoxUsageGuideCatalog.cards.forEach { guide ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        PnifoxBadgePill(text = if (isFa) guide.badgeFa else guide.badgeEn)
                                        Spacer(Modifier.height(6.dp))
                                        Text(if (isFa) guide.titleFa else guide.titleEn, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(2.dp))
                                        Text(if (isFa) guide.whenToUseFa else guide.whenToUseEn, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                                        Spacer(Modifier.height(4.dp))
                                        Text(if (isFa) guide.howToUseFa else guide.howToUseEn, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            IranPresetsCatalog.carrierGuides.forEach { guide ->
                                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline), modifier = Modifier.fillMaxWidth()) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        PnifoxBadgePill(text = guide.carrierTag)
                                        Spacer(Modifier.height(6.dp))
                                        Text(if (isFa) guide.titleFa else guide.titleEn, fontWeight = FontWeight.Bold)
                                        Text(if (isFa) guide.summaryFa else guide.summaryEn, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Spacer(Modifier.height(6.dp))
                                        val steps = if (isFa) guide.stepsFa else guide.stepsEn
                                        steps.forEachIndexed { idx, step ->
                                            Text("${idx + 1}. $step", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(vertical = 2.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 6b. App Update Checker Card
            item { PnifoxSectionLabel(title = tr("App Updates", "به‌روزرسانی برنامه")) }
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSwitchRow(
                        title = tr("Auto-check updates on launch", "بررسی خودکار آپدیت هنگام ورود"),
                        checked = state.appSettings.autoCheckUpdates,
                        onCheckedChange = { c -> viewModel.updateApp { it.copy(autoCheckUpdates = c) } },
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.SystemUpdate, null, tint = MaterialTheme.colorScheme.primary)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr("Installed: v${state.currentVersionName}", "نسخه نصب‌شده: v${state.currentVersionName}"),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                            )
                            val stText = when (val u = state.updateState) {
                                UpdateCheckState.Idle -> tr("Tap Check Now to query GitHub Releases", "برای بررسی نسخه جدید دکمه زیر را بزنید")
                                UpdateCheckState.Checking -> tr("Checking GitHub releases...", "در حال بررسی گیت‌هاب...")
                                is UpdateCheckState.UpToDate -> tr("You are running the latest version ✓", "برنامه به‌روز است ✓")
                                is UpdateCheckState.UpdateAvailable -> tr("New version available: ${u.info.latestTag}", "نسخه جدید موجود است: ${u.info.latestTag}")
                                is UpdateCheckState.Error -> tr("Check failed: ${u.message}", "خطا در بررسی: ${u.message}")
                            }
                            Text(stText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = viewModel::checkForUpdates,
                        enabled = state.updateState !is UpdateCheckState.Checking,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (state.updateState is UpdateCheckState.Checking) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Checking...", "در حال بررسی..."), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            Icon(Icons.Rounded.SystemUpdate, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Check for Updates", "بررسی آپدیت جدید"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    val avail = state.updateState as? UpdateCheckState.UpdateAvailable
                    if (avail != null) {
                        var dlState by remember(avail.info.latestTag) { mutableStateOf<UpdateDownloadState>(UpdateDownloadState.Idle) }
                        val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
                        val isDownloading = dlState is UpdateDownloadState.Downloading
                        Spacer(Modifier.height(8.dp))
                        if (avail.info.changelog.isNotBlank()) {
                            Text(avail.info.changelog.take(300), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.height(8.dp))
                        }
                        when (val st = dlState) {
                            is UpdateDownloadState.Downloading -> {
                                val pct = (st.progress * 100f).toInt()
                                val doneMb = String.format(java.util.Locale.US, "%.1f", st.downloadedBytes / 1048576.0)
                                val totMb = if (st.totalBytes > 0L) String.format(java.util.Locale.US, "%.1f", st.totalBytes / 1048576.0) else "..."
                                androidx.compose.material3.LinearProgressIndicator(
                                    progress = { st.progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    tr("Downloading: $pct% ($doneMb / $totMb MB)", "در حال دانلود مستقیم: $pct% ($doneMb از $totMb مگابایت)"),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                Spacer(Modifier.height(6.dp))
                            }
                            is UpdateDownloadState.Error -> {
                                Text(st.message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                Spacer(Modifier.height(6.dp))
                            }
                            else -> Unit
                        }
                        Button(
                            onClick = { AndroidInAppUpdater.openUpdateInBrowser(context, avail.info) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Download, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Download in Browser (${avail.info.latestTag})", "دانلود نسخه جدید در مرورگر (${avail.info.latestTag})"))
                        }
                    }
                }
            }

            // 7. About pnifox + Clickable Telegram Channel
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(UiR.drawable.pnifox_makima_logo),
                            contentDescription = "pnifox",
                            modifier = Modifier.size(52.dp).clip(CircleShape),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("pnifox", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text("v${state.currentVersionName} • AETHER + Xray + Sing-box + DNSTT + MHR", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(state.appSettings.telegramUrl))) } },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Telegram Channel: https://t.me/otaqe_pni", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    var copiedDiag by remember { mutableStateOf(false) }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(viewModel.buildDiagnosticReport()))
                                copiedDiag = true
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(if (copiedDiag) Icons.Rounded.Check else Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (copiedDiag) tr("Copied ✓", "کپی شد ✓") else tr("Copy Report", "کپی گزارش"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/hiddenpni-maker/pnifox/issues/new/choose"))) } },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr("Report Bug", "گزارش باگ"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }

            // 8. Support & Crypto Donations (BEP-20, TRC-20, Monero XMR + QR Code)
            item {
                var selectedDonateQr by remember { mutableStateOf<ir.pnifox.core.model.CryptoDonationOption?>(null) }
                var copiedDonateId by remember { mutableStateOf<String?>(null) }
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    PnifoxSectionLabel(
                        title = tr("Support pnifox (Crypto Donate)", "حمایت مالی و دونیت کریپتو"),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "Free & open-source forever. Double-check the exact network badge before sending.",
                            "پروژه کاملاً رایگان و متن‌باز است؛ برای جلوگیری از خطا، هنگام ارسال حتماً نام شبکه را دقیق مطابقت دهید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ir.pnifox.core.model.PnifoxDonationCatalog.options.forEach { opt ->
                            val isCopied = copiedDonateId == opt.id
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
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
                                        Text(
                                            text = if (isFa) opt.titleFa else opt.titleEn,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                                            border = BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.45f)),
                                        ) {
                                            Text(
                                                text = opt.networkBadge,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = Color(0xFFF59E0B),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (isFa) opt.networkNoteFa else opt.networkNoteEn,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = opt.address,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                clipboard.setText(AnnotatedString(opt.address))
                                                copiedDonateId = opt.id
                                            },
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            Text(
                                                text = if (isCopied) tr("Copied ✓", "کپی شد ✓") else tr("Copy Address", "کپی آدرس"),
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { selectedDonateQr = opt },
                                            shape = RoundedCornerShape(10.dp),
                                        ) {
                                            Icon(Icons.Rounded.QrCode2, null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("QR", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                selectedDonateQr?.let { opt ->
                    val qrMat = remember(opt.address) {
                        runCatching { ConfigBackupCodec.generateQrMatrix(opt.address, 220) }.getOrNull()
                    }
                    AlertDialog(
                        onDismissRequest = { selectedDonateQr = null },
                        title = {
                            Text(
                                text = "${opt.coinSymbol} • ${opt.networkBadge}",
                                fontWeight = FontWeight.Bold,
                            )
                        },
                        text = {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (qrMat != null) {
                                    QrCodeMatrixCanvas(matrix = qrMat, size = 200.dp)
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
                                clipboard.setText(AnnotatedString(opt.address))
                                copiedDonateId = opt.id
                                selectedDonateQr = null
                            }) {
                                Text(tr("Copy & Close", "کپی و بستن"))
                            }
                        },
                        dismissButton = {
                            OutlinedButton(onClick = { selectedDonateQr = null }) {
                                Text(tr("Close", "بستن"))
                            }
                        },
                    )
                }
            }
        }
    }

    if (showPerAppDialog) {
        PerAppProxyDialog(
            enabled = state.appSettings.perAppProxyEnabled,
            whitelistMode = state.appSettings.perAppWhitelistMode,
            selectedPackages = state.appSettings.perAppPackages,
            onDismiss = { showPerAppDialog = false },
            onSave = { en, wl, pkgs ->
                viewModel.updateApp {
                    it.copy(
                        perAppProxyEnabled = en,
                        perAppWhitelistMode = wl,
                        perAppPackages = pkgs,
                    )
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

    if (showBackupDialog) {
        val qrMatrix = remember(backupQrToken) {
            runCatching { ConfigBackupCodec.generateQrMatrix(backupQrToken, 220) }.getOrNull()
        }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = {
                Text(
                    tr("pnifox Backup (QR & JSON)", "بکاپ همگام‌سازی pnifox"),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (qrMatrix != null && backupQrToken.length <= 2900) {
                        QrCodeMatrixCanvas(matrix = qrMatrix, size = 196.dp)
                        Text(
                            text = tr(
                                "Scan on another pnifox device, or copy the backup token / JSON below.",
                                "این کد QR را با گوشی/ویندوز دیگر اسکن کنید یا توکن / JSON زیر را کپی نمایید.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = tr(
                                "Backup size (${backupJsonText.length} chars) is too large for one QR code — use Copy JSON or Backup Token below.",
                                "حجم بکاپ برای یک کد QR زیاد است؛ از دکمه کپی توکن یا JSON زیر استفاده کنید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = PnifoxSpatialTokens.Warning,
                        )
                    }
                    SpatialTechnicalValueRow(
                        label = tr("Compact Backup Token (pnifox://backup/...)", "توکن فشرده بکاپ"),
                        value = backupQrToken,
                    )
                    PnifoxSecondaryButton(
                        text = tr("Copy Full JSON", "کپی کامل JSON بکاپ"),
                        icon = Icons.Rounded.ContentCopy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { clipboard.setText(AnnotatedString(backupJsonText)) },
                    )
                    SpatialSettingDivider()
                    OutlinedTextField(
                        value = backupPasteInput,
                        onValueChange = { backupPasteInput = it },
                        label = { Text(tr("Paste JSON or pnifox://backup token", "جای‌گذاری JSON یا توکن بکاپ")) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                PnifoxPrimaryButton(
                    text = tr("Restore Pasted", "بازیابی متن"),
                    enabled = backupPasteInput.isNotBlank(),
                    onClick = {
                        viewModel.importBackup(backupPasteInput)
                        showBackupDialog = false
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) {
                    Text(tr("Close", "بستن"))
                }
            },
        )
    }
}
