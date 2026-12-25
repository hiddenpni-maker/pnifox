package ir.pnifox.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ChainBridgeSettings
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChainBridgeSettingsCard(
    bridgeType: String, // "warp" or "openrung"
    settings: ChainBridgeSettings,
    onUpdate: ((ChainBridgeSettings) -> ChainBridgeSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isWarp = bridgeType.equals("warp", ignoreCase = true)
    val isManual = if (isWarp) settings.warpManualMode else settings.openRungManualMode
    var expanded by remember(bridgeType) { mutableStateOf(isManual) }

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
                    )
                }
                PnifoxBadgePill(
                    if (isManual) tr("Manual", "دستی") else tr("Auto", "خودکار"),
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
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilterChip(
                            selected = !isManual,
                            onClick = {
                                onUpdate {
                                    if (isWarp) it.copy(warpManualMode = false)
                                    else it.copy(openRungManualMode = false)
                                }
                            },
                            label = { Text(tr("Auto (Default)", "خودکار (پیش‌فرض)")) },
                        )
                        FilterChip(
                            selected = isManual,
                            onClick = {
                                onUpdate {
                                    if (isWarp) it.copy(warpManualMode = true)
                                    else it.copy(openRungManualMode = true)
                                }
                            },
                            label = { Text(tr("Manual (Full Control)", "دستی (تنظیم کامل)")) },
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WarpManualControls(
    settings: ChainBridgeSettings,
    onUpdate: ((ChainBridgeSettings) -> ChainBridgeSettings) -> Unit,
) {
    Text(
        text = tr("MASQUE Transport", "ترنسپورت MASQUE"),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            Triple("auto", "Auto (H3 → H2)", "خودکار (H3 → H2)"),
            Triple("h3", "HTTP/3 (QUIC)", "HTTP/3 (QUIC)"),
            Triple("h2", "HTTP/2 (TCP)", "HTTP/2 (TCP)"),
        ).forEach { (id, en, fa) ->
            FilterChip(
                selected = settings.warpMasqueTransport.equals(id, ignoreCase = true),
                onClick = { onUpdate { it.copy(warpMasqueTransport = id) } },
                label = { Text(tr(en, fa)) },
            )
        }
    }

    OutlinedTextField(
        value = settings.warpEndpoint,
        onValueChange = { v -> onUpdate { it.copy(warpEndpoint = v) } },
        label = { Text(tr("Manual MASQUE Endpoint (optional)", "اندپوینت دستی MASQUE (اختیاری)")) },
        placeholder = { Text("162.159.198.1:443") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    OutlinedTextField(
        value = settings.warpSni,
        onValueChange = { v -> onUpdate { it.copy(warpSni = v) } },
        label = { Text(tr("MASQUE SNI Host (optional)", "دامنه SNI برای MASQUE (اختیاری)")) },
        placeholder = { Text("consumer-masque.cloudflareclient.com") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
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
            OutlinedTextField(
                value = settings.warpFragMin.toString(),
                onValueChange = { v ->
                    val n = v.filter { it.isDigit() }.toIntOrNull()
                    if (n != null) onUpdate { it.copy(warpFragMin = n.coerceIn(4, 256)) }
                },
                label = { Text(tr("Min B", "حداقل")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = settings.warpFragMax.toString(),
                onValueChange = { v ->
                    val n = v.filter { it.isDigit() }.toIntOrNull()
                    if (n != null) onUpdate { it.copy(warpFragMax = n.coerceIn(4, 512)) }
                },
                label = { Text(tr("Max B", "حداکثر")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = settings.warpFragDelayMs.toString(),
                onValueChange = { v ->
                    val n = v.filter { it.isDigit() }.toIntOrNull()
                    if (n != null) onUpdate { it.copy(warpFragDelayMs = n.coerceIn(0, 200)) }
                },
                label = { Text(tr("Delay ms", "تاخیر")) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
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
        OutlinedTextField(
            value = settings.warpMimEndpoint,
            onValueChange = { v -> onUpdate { it.copy(warpMimEndpoint = v) } },
            label = { Text(tr("Inner MiM Endpoint (optional)", "اندپوینت لایه داخلی MiM (اختیاری)")) },
            placeholder = { Text("162.159.199.2:443") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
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
        Text(tr("Reset WARP Defaults", "بازگشت به پیش‌فرض WARP"))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OpenRungManualControls(
    settings: ChainBridgeSettings,
    onUpdate: ((ChainBridgeSettings) -> ChainBridgeSettings) -> Unit,
) {
    Text(
        text = tr("OpenRung Transport Mode", "ترنسپورت OpenRung"),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            Triple("auto", "Auto (Direct → WSS)", "خودکار (Direct → WSS)"),
            Triple("direct", "Direct (VLESS+REALITY)", "مستقیم (VLESS+REALITY)"),
            Triple("wss", "WSS (WebSocket TLS)", "WSS (WebSocket TLS)"),
        ).forEach { (id, en, fa) ->
            FilterChip(
                selected = settings.openRungMode.equals(id, ignoreCase = true),
                onClick = { onUpdate { it.copy(openRungMode = id) } },
                label = { Text(tr(en, fa)) },
            )
        }
    }

    Text(
        text = tr("Hop-1 Relay Country", "کشور رله لایه اول"),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf("AUTO", "DE", "NL", "FI", "US", "GB", "FR", "SE", "CA", "JP").forEach { cc ->
            FilterChip(
                selected = settings.openRungCountry.equals(cc, ignoreCase = true),
                onClick = { onUpdate { it.copy(openRungCountry = cc) } },
                label = { Text(if (cc == "AUTO") tr("Auto", "خودکار") else cc) },
            )
        }
    }

    OutlinedTextField(
        value = settings.openRungRelayId,
        onValueChange = { v -> onUpdate { it.copy(openRungRelayId = v) } },
        label = { Text(tr("Specific Relay ID / Label (optional)", "شناسه رله خاص (اختیاری)")) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )

    OutlinedTextField(
        value = settings.openRungBrokerUrl,
        onValueChange = { v -> onUpdate { it.copy(openRungBrokerUrl = v) } },
        label = { Text(tr("Custom Broker URL (optional)", "آدرس Broker دستی (اختیاری)")) },
        placeholder = { Text("https://...") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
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
        Text(tr("Reset OpenRung Defaults", "بازگشت به پیش‌فرض OpenRung"))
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
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
