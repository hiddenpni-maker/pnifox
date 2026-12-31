package ir.pnifox.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherScanMode
import ir.pnifox.core.model.AetherSettings
import ir.pnifox.core.model.ExitDialMode
import ir.pnifox.core.model.IpVersionMode
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.PsiphonCdnCatalog
import ir.pnifox.core.model.PsiphonChainMode
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxDropdownField
import ir.pnifox.core.ui.PnifoxSwitchRow
import ir.pnifox.core.ui.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvancedAetherSection(
    aether: AetherSettings,
    commandPreview: String,
    isFetchingKeys: Boolean,
    onUpdateAether: ((AetherSettings) -> AetherSettings) -> Unit,
    onFetchWarpKeys: (String) -> Unit,
    onClearPsiphonData: () -> Unit,
    onCopyCommand: (String) -> Unit,
    onOpenLogs: () -> Unit,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val fragRangeRegex = Regex("^\\d{1,3}(-\\d{1,3})?$")
    val fragSizeInvalid = aether.fragmentSizeBytes.isNotBlank() && (
        !fragRangeRegex.matches(aether.fragmentSizeBytes.trim()) ||
            aether.fragmentSizeBytes.trim().split('-').mapNotNull { it.toIntOrNull() }.let { pts ->
                pts.isEmpty() || pts.any { it !in 4..512 } || (pts.size == 2 && pts[0] > pts[1])
            }
        )
    val fragDelayInvalid = aether.fragmentDelayMs.isNotBlank() && (
        !fragRangeRegex.matches(aether.fragmentDelayMs.trim()) ||
            aether.fragmentDelayMs.trim().split('-').mapNotNull { it.toIntOrNull() }.let { pts ->
                pts.isEmpty() || pts.any { it !in 0..200 } || (pts.size == 2 && pts[0] > pts[1])
            }
        )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(tr("WARP Key API Overrides", "تنظیمات API کلید WARP"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onFetchWarpKeys("ALL") },
                enabled = !isFetchingKeys,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    if (isFetchingKeys) tr("Registering...", "در حال ثبت...") else tr("API Key Fallback", "دریافت کلید از API"),
                )
            }
            OutlinedButton(
                onClick = { onFetchWarpKeys("MASQUE") },
                enabled = !isFetchingKeys,
            ) {
                Text("MASQUE")
            }
        }
        OutlinedTextField(
            value = aether.warpApiPrimaryHost,
            onValueChange = { v ->
                val clean = v.replace(Regex("[\\r\\n\\t ]+"), "").take(253)
                onUpdateAether { it.copy(warpApiPrimaryHost = clean) }
            },
            label = { Text(tr("Primary Host (Fallback: ${aether.warpApiFallbackHost})", "میزبان اصلی (جایگزین: ${aether.warpApiFallbackHost})")) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
        )
        PnifoxSwitchRow(
            title = tr("Fragment ClientHello for API calls", "تکه‌سازی ClientHello برای درخواست‌های API"),
            checked = aether.warpApiUseFragment,
            onCheckedChange = { c -> onUpdateAether { it.copy(warpApiUseFragment = c) } },
        )
        PnifoxSwitchRow(
            title = tr("Use ECH for API calls", "استفاده از ECH برای درخواست‌های API"),
            checked = aether.warpApiUseEch,
            onCheckedChange = { c -> onUpdateAether { it.copy(warpApiUseEch = c) } },
        )

        HorizontalDivider()
        Text(tr("Protocol & Obfuscation", "پروتکل و مبهم‌سازی"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PnifoxDropdownField(
                label = tr("Protocol", "پروتکل"),
                selectedText = aether.protocol.label,
                options = AetherProtocol.entries,
                selectedItem = aether.protocol,
                optionLabel = { it.label },
                onSelect = { proto ->
                    onUpdateAether { cur ->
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
                },
                icon = Icons.Rounded.Router,
                modifier = Modifier.weight(1f),
            )
            PnifoxDropdownField(
                label = tr("Transport", "ترنسپورت"),
                selectedText = aether.masqueTransport.label,
                options = MasqueTransport.entries,
                selectedItem = aether.masqueTransport,
                optionLabel = { it.label },
                onSelect = { trMode -> onUpdateAether { it.copy(masqueTransport = trMode) } },
                icon = Icons.Rounded.SwapHoriz,
                modifier = Modifier.weight(0.9f),
            )
        }
        PnifoxDropdownField(
            label = tr("Noize", "نویز UDP"),
            selectedText = aether.noizeProfile.label,
            options = AetherNoizeProfile.entries,
            selectedItem = aether.noizeProfile,
            optionLabel = { it.label },
            onSelect = { nz -> onUpdateAether { it.copy(noizeProfile = nz) } },
            icon = Icons.Rounded.Shield,
            modifier = Modifier.fillMaxWidth(),
        )

        HorizontalDivider()
        Text(tr("Fragment & ECH", "تکه‌سازی (Fragment) و ECH"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        PnifoxSwitchRow(
            title = tr("Fragment ClientHello", "تکه‌سازی ClientHello"),
            checked = aether.fragmentEnabled,
            onCheckedChange = { c -> onUpdateAether { it.copy(fragmentEnabled = c) } },
        )
        if (aether.fragmentEnabled) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = aether.fragmentSizeBytes,
                    onValueChange = { v ->
                        val filtered = v.filter { it.isDigit() || it == '-' }.take(7)
                        onUpdateAether { it.copy(fragmentSizeBytes = filtered) }
                    },
                    label = { Text(tr("Size (8-16)", "اندازه (8-16)")) },
                    isError = fragSizeInvalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
                OutlinedTextField(
                    value = aether.fragmentDelayMs,
                    onValueChange = { v ->
                        val filtered = v.filter { it.isDigit() || it == '-' }.take(7)
                        onUpdateAether { it.copy(fragmentDelayMs = filtered) }
                    },
                    label = { Text(tr("Delay ms (2-10)", "تأخیر ms (2-10)")) },
                    isError = fragDelayInvalid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
            }
        }
        PnifoxSwitchRow(
            title = tr("ECH (Default Off)", "ECH (پیش‌فرض خاموش)"),
            checked = aether.echEnabled,
            onCheckedChange = { c -> onUpdateAether { it.copy(echEnabled = c) } },
        )
        if (aether.echEnabled) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = aether.echDns,
                    onValueChange = { v ->
                        val clean = v.replace(Regex("[\\r\\n\\t ]+"), "").take(253)
                        onUpdateAether { it.copy(echDns = clean) }
                    },
                    label = { Text(tr("ECH DNS", "DNS برای ECH")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
                OutlinedTextField(
                    value = aether.echDomain,
                    onValueChange = { v ->
                        val clean = v.replace(Regex("[\\r\\n\\t ]+"), "").take(253)
                        onUpdateAether { it.copy(echDomain = clean) }
                    },
                    label = { Text(tr("ECH domain", "دامنه ECH")) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
            }
        }

        HorizontalDivider()
        Text(tr("Scan Mode & IP Stack", "حالت اسکن و نسخه IP"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        PnifoxSwitchRow(
            title = tr("Scan for Endpoint", "اسکن خودکار Endpoint"),
            checked = aether.scanForEndpoint,
            onCheckedChange = { c -> onUpdateAether { it.copy(scanForEndpoint = c) } },
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PnifoxDropdownField(
                label = tr("Scan", "اسکن"),
                selectedText = aether.scanMode.label,
                options = AetherScanMode.entries,
                selectedItem = aether.scanMode,
                optionLabel = { it.label },
                onSelect = { sm -> onUpdateAether { it.copy(scanMode = sm) } },
                icon = Icons.Rounded.Radar,
                modifier = Modifier.weight(1f),
            )
            PnifoxDropdownField(
                label = "IP",
                selectedText = aether.ipVersion.label,
                options = IpVersionMode.entries,
                selectedItem = aether.ipVersion,
                optionLabel = { it.label },
                onSelect = { iv -> onUpdateAether { it.copy(ipVersion = iv) } },
                modifier = Modifier.weight(0.85f),
            )
        }

        HorizontalDivider()
        Text(tr("Exit-Node, Psiphon & Tor", "گره خروجی، سایفون و تور"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        PnifoxDropdownField(
            label = tr("Dial Mode", "حالت شماره‌گیری (dialMode)"),
            selectedText = aether.exitDialMode.label,
            options = ExitDialMode.entries,
            selectedItem = aether.exitDialMode,
            optionLabel = { it.label },
            onSelect = { dial -> onUpdateAether { it.copy(exitDialMode = dial) } },
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = aether.finalMaskRawJson,
            onValueChange = {},
            enabled = false,
            label = { Text(tr("finalMask Raw JSON (Not supported in current core)", "finalMask (در نسخه فعلی هسته پشتیبانی نمی‌شود)")) },
            minLines = 1,
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
        )
        PnifoxSwitchRow(
            title = tr("Enable Psiphon Exit", "فعال‌سازی خروجی سایفون"),
            checked = aether.psiphonEnabled,
            onCheckedChange = { c -> onUpdateAether { it.copy(psiphonEnabled = c) } },
        )
        val setOptions = listOf("" to tr("All Sets (Auto)", "همه پکیج‌ها (خودکار)")) + PsiphonCdnCatalog.availableCdnSets
        val activeSet = setOptions.firstOrNull { it.first.equals(aether.psiphonCdnSets.trim(), ignoreCase = true) } ?: setOptions.first()
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PnifoxDropdownField(
                label = tr("Mode", "حالت"),
                selectedText = if (isFa) aether.psiphonMode.labelFa else aether.psiphonMode.labelEn,
                options = PsiphonChainMode.entries,
                selectedItem = aether.psiphonMode,
                optionLabel = { if (isFa) it.labelFa else it.labelEn },
                onSelect = { mode -> onUpdateAether { it.copy(psiphonMode = mode) } },
                modifier = Modifier.weight(1f),
            )
            PnifoxDropdownField(
                label = tr("CDN Set", "پکیج CDN"),
                selectedText = activeSet.second,
                options = setOptions,
                selectedItem = activeSet,
                optionLabel = { it.second },
                onSelect = { pair -> onUpdateAether { it.copy(psiphonCdnSets = pair.first) } },
                icon = Icons.Rounded.Cloud,
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = aether.psiphonCdnFrontingIps,
            onValueChange = { v -> onUpdateAether { it.copy(psiphonCdnFrontingIps = v) } },
            label = { Text(tr("CDN Edge IPs / CIDRs (Akamai, Cloudflare)", "آی‌پی‌ها / CIDRهای لبه CDN (اکامای، کلودفلر)")) },
            trailingIcon = if (aether.psiphonCdnFrontingIps.isNotBlank()) {
                {
                    IconButton(onClick = { onUpdateAether { it.copy(psiphonCdnFrontingIps = "") } }) {
                        Icon(Icons.Rounded.Clear, contentDescription = tr("Clear CDN IPs", "پاک کردن آی‌پی‌های CDN"), modifier = Modifier.size(16.dp))
                    }
                }
            } else null,
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
        )
        OutlinedTextField(
            value = aether.psiphonCdnSniHostnames,
            onValueChange = { v -> onUpdateAether { it.copy(psiphonCdnSniHostnames = v) } },
            label = { Text(tr("CDN SNI Hostnames (comma/space/newline)", "دامنه‌های SNI برای CDN (با کاما/فاصله/خط جدید)")) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
        )
        PnifoxSwitchRow(
            title = tr("Start from bundled psiphon_servers.dat", "شروع از فایل داخلی psiphon_servers.dat"),
            checked = aether.psiphonUseBundledServersDat,
            onCheckedChange = { c -> onUpdateAether { it.copy(psiphonUseBundledServersDat = c) } },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onClearPsiphonData) { Text(tr("Clear Psiphon Data", "پاک کردن دیتای سایفون")) }
            FilterChip(
                selected = aether.torEnabled,
                onClick = { onUpdateAether { it.copy(torEnabled = !it.torEnabled) } },
                label = { Text(tr("Tor Exit", "خروجی تور (Tor)")) },
            )
        }

        HorizontalDivider()
        Text(tr("Command Preview", "پیش‌نمایش دستور اجرا"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Text(text = commandPreview, style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), modifier = Modifier.padding(10.dp))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onCopyCommand(commandPreview) }, modifier = Modifier.weight(1f)) { Text(tr("Copy", "کپی")) }
            OutlinedButton(onClick = onOpenLogs, modifier = Modifier.weight(1f)) { Text(tr("View Logs", "مشاهده لاگ‌ها")) }
        }
    }
}
