package ir.pnifox.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ChainBridgeSettings
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.vpn.ChainBridgeArgBuilder
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.JvmCdnScanner
import ir.pnifox.core.vpn.MasqueSniProbeResult
import ir.pnifox.core.vpn.MasqueSniScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DropdownOption(
    val id: String,
    val label: String,
    val subtitle: String? = null,
)

/**
 * Clean, tidy dropdown selector row used across all Android tabs instead of scattered chips.
 * Tapping opens a clean scrollable dropdown list with checkmarks.
 */
@Composable
fun PnifoxListDropdown(
    label: String,
    selectedId: String,
    options: List<DropdownOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = options.firstOrNull { it.id.equals(selectedId, ignoreCase = true) }
        ?: options.firstOrNull()

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            border = BorderStroke(
                1.dp,
                if (expanded) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = true },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = selected?.label ?: selectedId,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp),
        ) {
            options.forEach { opt ->
                val isSelected = opt.id.equals(selectedId, ignoreCase = true)
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = opt.label,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (!opt.subtitle.isNullOrBlank()) {
                                Text(
                                    text = opt.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    },
                    trailingIcon = if (isSelected) {
                        { Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)) }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelect(opt.id)
                    },
                )
            }
        }
    }
}

/**
 * Cursor-jump-free LTR OutlinedTextField backed by local state so async DataStore writes
 * never reset the cursor or clobber typed characters in RTL Persian mode.
 */
@Composable
fun LtrSettingTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Ascii,
    modifier: Modifier = Modifier,
) {
    var localText by remember { mutableStateOf(value) }
    var isFocused by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        if (!isFocused && localText != value) {
            localText = value
        }
    }

    OutlinedTextField(
        value = localText,
        onValueChange = { updated ->
            localText = updated
            onValueChange(updated)
        },
        label = {
            Text(
                text = label,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        placeholder = if (placeholder.isNotBlank()) {
            { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        } else null,
        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        modifier = modifier
            .fillMaxWidth()
            .onFocusChanged { st ->
                isFocused = st.isFocused
                if (!st.isFocused && localText != value) {
                    onValueChange(localText)
                }
            },
    )
}

@Composable
fun ChainBridgeSettingsCard(
    bridgeType: String, // "warp" or "openrung"
    settings: ChainBridgeSettings,
    onUpdate: ((ChainBridgeSettings) -> ChainBridgeSettings) -> Unit,
    savedProfiles: List<ProxyProfile> = emptyList(),
    modifier: Modifier = Modifier,
) {
    val isWarp = bridgeType.equals("warp", ignoreCase = true)
    val isManual = if (isWarp) settings.warpManualMode else settings.openRungManualMode
    var expanded by remember(bridgeType) { mutableStateOf(isManual) }
    val eligibleWarpProfiles = remember(savedProfiles, isWarp) {
        if (isWarp) ChainBridgeArgBuilder.filterEligibleWarpProfiles(savedProfiles) else emptyList()
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(
            1.dp,
            if (isManual) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
        ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = if (isWarp) {
                            tr("WARP Hop-1 Settings", "تنظیمات لایه اول WARP")
                        } else {
                            tr("OpenRung Hop-1 Settings", "تنظیمات لایه اول OpenRung")
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Spacer(Modifier.width(6.dp))
                PnifoxBadgePill(
                    text = when {
                        isWarp && isManual && settings.warpSavedProfileName.isNotBlank() -> settings.warpSavedProfileName.take(12)
                        isManual -> tr("Manual", "دستی")
                        else -> tr("Auto", "خودکار")
                    },
                    modifier = Modifier.widthIn(max = 110.dp),
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider()
                    PnifoxListDropdown(
                        label = tr("Configuration Mode", "حالت تنظیمات لایه اول"),
                        selectedId = if (isManual) "manual" else "auto",
                        options = listOf(
                            DropdownOption(
                                id = "auto",
                                label = tr("Auto (Recommended Default)", "خودکار (پیش‌فرض پیشنهادی)"),
                                subtitle = tr("Automatic optimal settings", "انتخاب هوشمند بهترین تنظیمات"),
                            ),
                            DropdownOption(
                                id = "manual",
                                label = tr("Manual (Full Control + Scanners)", "دستی (تنظیم کامل + اسکنر IP و SNI)"),
                                subtitle = tr("Custom IP, SNI, transport & DPI bypass", "آی‌پی، SNI، ترنسپورت و ضد فیلترینگ دستی"),
                            ),
                        ),
                        onSelect = { chosen ->
                            val manual = chosen == "manual"
                            onUpdate {
                                if (isWarp) {
                                    if (!manual) it.copy(warpManualMode = false, warpSavedProfileId = "", warpSavedProfileName = "")
                                    else it.copy(warpManualMode = true)
                                } else {
                                    it.copy(openRungManualMode = manual)
                                }
                            }
                        },
                    )

                    if (isWarp) {
                        val noneLabel = tr("None (Use Auto / Manual above)", "بدون کانفیگ ذخیره شده (تنظیمات بالا)")
                        val noneSubtitle = tr("Manual or Auto defaults", "استفاده از حالت خودکار یا دستی")
                        val autoScanLabel = tr("Auto Scan", "اسکن خودکار")
                        val savedOptions = remember(eligibleWarpProfiles, noneLabel, noneSubtitle, autoScanLabel) {
                            listOf(
                                DropdownOption(
                                    id = "",
                                    label = noneLabel,
                                    subtitle = noneSubtitle,
                                ),
                            ) + eligibleWarpProfiles.map { (prof, payload) ->
                                val epDesc = if (payload.endpointIp.isNotBlank()) "${payload.endpointIp}:${payload.endpointPort}" else autoScanLabel
                                DropdownOption(
                                    id = prof.id,
                                    label = prof.name,
                                    subtitle = "MASQUE ${payload.masqueTransport.name} • $epDesc",
                                )
                            }
                        }
                        PnifoxListDropdown(
                            label = tr("Use Saved AETHER WARP Config (Servers)", "استفاده از کانفیگ WARP ذخیره شده (بخش سرورها)"),
                            selectedId = if (isManual && eligibleWarpProfiles.any { it.first.id == settings.warpSavedProfileId }) settings.warpSavedProfileId else "",
                            options = savedOptions,
                            onSelect = { chosenId ->
                                if (chosenId.isBlank()) {
                                    onUpdate { it.copy(warpSavedProfileId = "", warpSavedProfileName = "") }
                                } else {
                                    val match = eligibleWarpProfiles.firstOrNull { it.first.id == chosenId }
                                    if (match != null) {
                                        onUpdate { cur ->
                                            ChainBridgeArgBuilder.applySavedAetherToWarpBridge(match.first, match.second, cur)
                                        }
                                    }
                                }
                            },
                        )
                        Text(
                            text = if (eligibleWarpProfiles.isEmpty()) {
                                tr(
                                    "No pure WARP/MASQUE configs saved in Servers yet (Psiphon/Tor chained configs are excluded to prevent chain bugs).",
                                    "هنوز کانفیگ WARP خالصی در بخش سرورها ذخیره نشده (کانفیگ‌های دارای سایفون یا تور برای جلوگیری از باگ زنجیره نمایش داده نمی‌شوند).",
                                )
                            } else {
                                tr(
                                    "Only pure WARP/MASQUE configs are listed (Psiphon/Tor configs are safely filtered out).",
                                    "فقط کانفیگ‌های WARP/MASQUE خالص لیست شده‌اند (کانفیگ‌های سایفون و تور برای جلوگیری از باگ حذف شده‌اند).",
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (!isManual) {
                        Text(
                            text = if (isWarp) {
                                tr(
                                    "Auto uses proven defaults: MASQUE Auto, Auto-Pilot endpoint scan, STUN preamble, and TLS record split.",
                                    "حالت خودکار از تنظیمات استاندارد استفاده می‌کند: MASQUE خودکار، اسکن اندپوینت Auto-Pilot، پکت فریب STUN و TLS Record Split.",
                                )
                            } else {
                                tr(
                                    "Auto tries Direct VLESS+REALITY first and automatically falls back to WSS exact-TLS brokers.",
                                    "حالت خودکار ابتدا رله مستقیم VLESS+REALITY را تست می‌کند و در صورت فیلتر بودن خودکار به WSS می‌رود.",
                                )
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (isWarp) {
                        WarpManualControls(settings = settings, onUpdate = onUpdate)
                    } else {
                        OpenRungManualControls(settings = settings, onUpdate = onUpdate)
                    }
                }
            }
        }
    }
}

private val WARP_QUICK_SCAN_IPS = listOf(
    "162.159.198.1", "162.159.198.2", "162.159.199.1", "162.159.199.2",
    "162.159.197.1", "162.159.197.2", "162.159.193.1", "162.159.193.2",
    "162.159.198.2", "162.159.198.10", "162.159.199.1", "162.159.199.2",
    "162.159.195.1", "162.159.195.10", "188.114.96.1", "188.114.96.2",
    "188.114.97.1", "188.114.97.2", "188.114.98.1", "188.114.99.1",
)

@Composable
private fun WarpManualControls(
    settings: ChainBridgeSettings,
    onUpdate: ((ChainBridgeSettings) -> ChainBridgeSettings) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var scanningIp by remember { mutableStateOf(false) }
    var scannedEndpoints by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var ipScanStatus by remember { mutableStateOf<String?>(null) }

    var scanningSni by remember { mutableStateOf(false) }
    var scannedSnis by remember { mutableStateOf<List<MasqueSniProbeResult>>(emptyList()) }
    var sniScanStatus by remember { mutableStateOf<String?>(null) }

    PnifoxListDropdown(
        label = tr("MASQUE Transport", "ترنسپورت MASQUE"),
        selectedId = settings.warpMasqueTransport,
        options = listOf(
            DropdownOption("auto", tr("Auto (H3 → H2)", "خودکار (H3 → H2)"), tr("Tries QUIC H3 then falls back to TCP H2", "تست QUIC و فال‌بک خودکار به TCP")),
            DropdownOption("h3", "HTTP/3 (QUIC / UDP)", tr("Fastest when UDP is open", "سریع‌ترین در صورت باز بودن UDP")),
            DropdownOption("h2", "HTTP/2 (TCP / 443)", tr("Best when UDP is blocked", "مناسب زمان فیلتر بودن UDP")),
        ),
        onSelect = { id -> onUpdate { it.copy(warpMasqueTransport = id) } },
    )

    // Manual Endpoint + Built-in Auto IP Scanner (just like Aether)
    LtrSettingTextField(
        value = settings.warpEndpoint,
        onValueChange = { v -> onUpdate { it.copy(warpEndpoint = v.trim()) } },
        label = tr("Manual MASQUE Endpoint (optional)", "اندپوینت دستی MASQUE (اختیاری)"),
        placeholder = "162.159.198.2:443",
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = {
                if (scanningIp) return@OutlinedButton
                scanningIp = true
                ipScanStatus = null
                scope.launch {
                    val found = withContext(Dispatchers.IO) {
                        val sni = settings.warpSni.trim().ifBlank { MasqueSniScanner.DEFAULT_SNI }
                        JvmCdnScanner.scanCandidates(
                            ips = WARP_QUICK_SCAN_IPS,
                            ports = listOf(443),
                            provider = "cloudflare",
                            sni = sni,
                            testTls = true,
                        ).filter { it.lossPct < 100.0 }
                            .sortedBy { it.latencyMs }
                            .take(10)
                            .map { "${it.ip}:${it.port}" to it.latencyMs }
                    }
                    scannedEndpoints = found
                    scanningIp = false
                    if (found.isNotEmpty()) {
                        val best = found.first()
                        onUpdate { it.copy(warpEndpoint = best.first) }
                        ipScanStatus = "${best.first} (${best.second}ms)"
                    } else {
                        ipScanStatus = "NONE"
                    }
                }
            },
            enabled = !scanningIp,
            modifier = Modifier.weight(1f),
        ) {
            if (scanningIp) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (scanningIp) tr("Scanning IP...", "اسکن IP...") else tr("Auto-Scan IP", "اسکن خودکار IP"),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }

        OutlinedButton(
            onClick = {
                if (scanningSni) return@OutlinedButton
                scanningSni = true
                sniScanStatus = null
                scope.launch {
                    val hostPort = settings.warpEndpoint.trim()
                    val (epIp, epPort) = when {
                        hostPort.startsWith("[") -> {
                            val h = hostPort.substringAfter("[").substringBefore("]")
                            val p = hostPort.substringAfter("]:", "443").toIntOrNull() ?: 443
                            h to p
                        }
                        hostPort.indexOf(':') != -1 && hostPort.indexOf(':') == hostPort.lastIndexOf(':') -> {
                            hostPort.substringBefore(':') to (hostPort.substringAfter(':', "443").toIntOrNull() ?: 443)
                        }
                        hostPort.contains(':') -> hostPort to 443
                        hostPort.contains('.') -> hostPort to 443
                        else -> "" to 443
                    }
                    val results = MasqueSniScanner.scanBestSnis(
                        endpointIp = epIp,
                        endpointPort = epPort,
                        currentSni = settings.warpSni,
                    )
                    scannedSnis = results
                    scanningSni = false
                    val best = results.firstOrNull { it.reachable } ?: results.firstOrNull { it.tlsOnlyReachable }
                    if (best != null) {
                        onUpdate { it.copy(warpSni = best.sni) }
                        sniScanStatus = "${best.sni} (${best.latencyMs ?: 0}ms)"
                    } else {
                        sniScanStatus = "NONE"
                    }
                }
            },
            enabled = !scanningSni,
            modifier = Modifier.weight(1f),
        ) {
            if (scanningSni) {
                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.Search, null, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (scanningSni) tr("Scanning SNI...", "اسکن SNI...") else tr("Auto-Scan SNI", "اسکن خودکار SNI"),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    if (scannedEndpoints.isNotEmpty()) {
        PnifoxListDropdown(
            label = tr("Scanned Clean WARP IPs (${scannedEndpoints.size})", "آی‌پی‌های سالم اسکن‌شده (${scannedEndpoints.size})"),
            selectedId = settings.warpEndpoint,
            options = scannedEndpoints.map { (ep, ms) ->
                DropdownOption(ep, "$ep  •  ${ms}ms")
            },
            onSelect = { ep -> onUpdate { it.copy(warpEndpoint = ep) } },
        )
    } else if (ipScanStatus == "NONE") {
        Text(
            text = tr("No direct clean IP responded — leave empty for Auto-Pilot.", "آی‌پی مستقیم پاسخ نداد — برای اسکن خودکار خالی بگذارید."),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
        )
    }

    // SNI Preset / Scanned Dropdown + Custom LTR TextField
    val autoDefaultLabel = tr("Auto (Default)", "خودکار (پیش‌فرض)")
    val sniOptions = remember(scannedSnis, autoDefaultLabel) {
        if (scannedSnis.isNotEmpty()) {
            listOf(DropdownOption("", autoDefaultLabel)) +
                scannedSnis.take(12).map { r ->
                    val tag = if (r.reachable) "✓ ${r.latencyMs ?: 0}ms" else if (r.tlsOnlyReachable) "TLS ${r.latencyMs ?: 0}ms" else "✗"
                    DropdownOption(r.sni, "${r.sni}  •  $tag", r.statusLabelFa)
                }
        } else {
            listOf(DropdownOption("", autoDefaultLabel)) +
                MasqueSniScanner.defaultSniCandidates.take(12).map { sni ->
                    DropdownOption(sni, sni)
                }
        }
    }
    PnifoxListDropdown(
        label = tr("SNI Preset / Scanned List", "انتخاب SNI از لیست"),
        selectedId = settings.warpSni,
        options = sniOptions,
        onSelect = { chosen -> onUpdate { it.copy(warpSni = chosen) } },
    )

    LtrSettingTextField(
        value = settings.warpSni,
        onValueChange = { v -> onUpdate { it.copy(warpSni = v.trim()) } },
        label = tr("Custom MASQUE SNI Host (optional)", "دامنه SNI دستی برای MASQUE (اختیاری)"),
        placeholder = "grok.com",
    )

    BridgeSwitchRow(
        title = tr("STUN Preamble (Anti-UDP DPI)", "پکت فریب STUN (ضد فیلتر UDP)"),
        checked = settings.warpStunPreamble,
        onCheckedChange = { v -> onUpdate { it.copy(warpStunPreamble = v) } },
    )
    BridgeSwitchRow(
        title = tr("Auto-Pilot Endpoint Scan", "اسکن خودکار Auto-Pilot"),
        checked = settings.warpAutopilot,
        onCheckedChange = { v -> onUpdate { it.copy(warpAutopilot = v) } },
    )
    BridgeSwitchRow(
        title = tr("TLS Record Split", "تکه‌تکه‌سازی TLS Record Split"),
        checked = settings.warpTlsRecordSplit,
        onCheckedChange = { v -> onUpdate { it.copy(warpTlsRecordSplit = v) } },
    )
    BridgeSwitchRow(
        title = tr("TLS ClientHello Fragment", "فرگمنت TLS ClientHello"),
        checked = settings.warpFragment,
        onCheckedChange = { v -> onUpdate { it.copy(warpFragment = v) } },
    )

    if (settings.warpFragment) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LtrSettingTextField(
                value = settings.warpFragMin.toString(),
                onValueChange = { v ->
                    val n = v.filter { it.isDigit() }.toIntOrNull()
                    if (n != null) onUpdate { it.copy(warpFragMin = n.coerceIn(4, 256)) }
                },
                label = tr("Min B", "حداقل"),
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
            LtrSettingTextField(
                value = settings.warpFragMax.toString(),
                onValueChange = { v ->
                    val n = v.filter { it.isDigit() }.toIntOrNull()
                    if (n != null) onUpdate { it.copy(warpFragMax = n.coerceIn(4, 512)) }
                },
                label = tr("Max B", "حداکثر"),
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
            LtrSettingTextField(
                value = settings.warpFragDelayMs.toString(),
                onValueChange = { v ->
                    val n = v.filter { it.isDigit() }.toIntOrNull()
                    if (n != null) onUpdate { it.copy(warpFragDelayMs = n.coerceIn(0, 200)) }
                },
                label = tr("Delay ms", "تاخیر"),
                keyboardType = KeyboardType.Number,
                modifier = Modifier.weight(1f),
            )
        }
    }

    BridgeSwitchRow(
        title = tr("Psiphon CDN Fallback", "فال‌بک خودکار Psiphon CDN"),
        checked = settings.warpPsiphonFallback,
        onCheckedChange = { v -> onUpdate { it.copy(warpPsiphonFallback = v) } },
    )
    BridgeSwitchRow(
        title = tr("MASQUE-in-MASQUE (Double-Hop MiM)", "حالت دو لایه MASQUE-in-MASQUE (MiM)"),
        checked = settings.warpMimEnabled,
        onCheckedChange = { v -> onUpdate { it.copy(warpMimEnabled = v) } },
    )

    if (settings.warpMimEnabled) {
        LtrSettingTextField(
            value = settings.warpMimEndpoint,
            onValueChange = { v -> onUpdate { it.copy(warpMimEndpoint = v.trim()) } },
            label = tr("Inner MiM Endpoint (optional)", "اندپوینت لایه داخلی MiM (اختیاری)"),
            placeholder = "162.159.199.2:443",
        )
    }

    OutlinedButton(
        onClick = {
            onUpdate {
                it.copy(
                    warpMasqueTransport = "auto",
                    warpEndpoint = "",
                    warpSni = "",
                    warpStunPreamble = true,
                    warpAutopilot = true,
                    warpTlsRecordSplit = true,
                    warpFragment = true,
                    warpFragMin = 12,
                    warpFragMax = 36,
                    warpFragDelayMs = 8,
                    warpPsiphonFallback = true,
                    warpMimEnabled = false,
                    warpMimEndpoint = "",
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(tr("Reset WARP Defaults", "بازگشت به پیش‌فرض WARP"), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun OpenRungManualControls(
    settings: ChainBridgeSettings,
    onUpdate: ((ChainBridgeSettings) -> ChainBridgeSettings) -> Unit,
) {
    PnifoxListDropdown(
        label = tr("OpenRung Transport Mode", "ترنسپورت OpenRung"),
        selectedId = settings.openRungMode,
        options = listOf(
            DropdownOption("auto", tr("Auto (Direct → WSS)", "خودکار (Direct → WSS)")),
            DropdownOption("direct", tr("Direct (VLESS+REALITY)", "مستقیم (VLESS+REALITY)")),
            DropdownOption("wss", tr("WSS (WebSocket TLS)", "WSS (WebSocket TLS)")),
        ),
        onSelect = { id -> onUpdate { it.copy(openRungMode = id) } },
    )

    PnifoxListDropdown(
        label = tr("Hop-1 Relay Country", "کشور رله لایه اول"),
        selectedId = settings.openRungCountry,
        options = listOf(
            DropdownOption("AUTO", tr("Auto (Fastest)", "خودکار (سریع‌ترین)")),
            DropdownOption("DE", "🇩🇪 Germany (DE)"),
            DropdownOption("NL", "🇳🇱 Netherlands (NL)"),
            DropdownOption("FI", "🇫🇮 Finland (FI)"),
            DropdownOption("US", "🇺🇸 United States (US)"),
            DropdownOption("GB", "🇬🇧 United Kingdom (GB)"),
            DropdownOption("FR", "🇫🇷 France (FR)"),
            DropdownOption("SE", "🇸🇪 Sweden (SE)"),
            DropdownOption("CA", "🇨🇦 Canada (CA)"),
            DropdownOption("JP", "🇯🇵 Japan (JP)"),
        ),
        onSelect = { cc -> onUpdate { it.copy(openRungCountry = cc) } },
    )

    LtrSettingTextField(
        value = settings.openRungRelayId,
        onValueChange = { v -> onUpdate { it.copy(openRungRelayId = v.trim()) } },
        label = tr("Specific Relay ID / Label (optional)", "شناسه رله خاص (اختیاری)"),
    )

    LtrSettingTextField(
        value = settings.openRungBrokerUrl,
        onValueChange = { v -> onUpdate { it.copy(openRungBrokerUrl = v.trim()) } },
        label = tr("Custom Broker URL (optional)", "آدرس Broker دستی (اختیاری)"),
        placeholder = "https://...",
    )

    OutlinedButton(
        onClick = {
            onUpdate {
                it.copy(
                    openRungMode = "auto",
                    openRungCountry = "AUTO",
                    openRungRelayId = "",
                    openRungBrokerUrl = "",
                )
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(tr("Reset OpenRung Defaults", "بازگشت به پیش‌فرض OpenRung"), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BridgeSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f).padding(end = 8.dp),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
