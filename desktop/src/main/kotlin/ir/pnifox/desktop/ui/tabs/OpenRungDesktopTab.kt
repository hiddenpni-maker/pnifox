package ir.pnifox.desktop.ui.tabs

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.TunnelState
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.ui.DesktopBadgePill
import ir.pnifox.desktop.ui.DesktopCard
import ir.pnifox.desktop.ui.DesktopScrollableLazyColumn
import ir.pnifox.desktop.ui.DesktopConnectButton
import ir.pnifox.desktop.ui.DesktopFoxMascot
import ir.pnifox.desktop.ui.DesktopStateHolder
import ir.pnifox.desktop.ui.DesktopUiState
import ir.pnifox.desktop.ui.dtr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun OpenRungDesktopTab(state: DesktopUiState, holder: DesktopStateHolder) {
    val app = state.persisted.appSettings
    val isConnected = state.tunnelState is TunnelState.Connected &&
        state.tunnelState.section == ActiveSectionEngine.OPENRUNG
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        state.tunnelState.section == ActiveSectionEngine.OPENRUNG
    val bridgeReady = state.binaries.firstOrNull { it.name.startsWith("openrung-bridge") }?.available == true
    val xrayReady = state.binaries.firstOrNull { it.name.startsWith("xray") }?.available == true
    val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY &&
        !state.persisted.tunPromptDismissed

    DesktopScrollableLazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Hero Connect Card
        item {
            DesktopCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        DesktopFoxMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.OPENRUNG,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.OPENRUNG) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.OPENRUNG) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                            onRecoveryAction = holder::applyRecoveryAction,
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            DesktopBadgePill(dtr("OpenRung • VLESS Reality + WSS/CDN", "موتور OpenRung • VLESS Reality + WSS"))
                            DesktopBadgePill(
                                text = if (bridgeReady && xrayReady) dtr("Cores Ready", "هسته‌ها آماده") else dtr("Core Missing", "فایل هسته ناقص"),
                                containerColor = if (bridgeReady && xrayReady) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.errorContainer,
                                contentColor = if (bridgeReady && xrayReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.OPENRUNG) },
                    )
                }
            }
        }

        // 2. Mandatory UDP / Voice Call / Gaming Warning Card
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = dtr("Best For & Known Limitation (TCP-Only)", "کاربرد و محدودیت مهم OpenRung"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = dtr(
                                "Free, zero-account signed VLESS+REALITY relay network with automatic WSS/CDN fallback. Great for fast web browsing, YouTube, AI tools, and Telegram chat.",
                                "شبکه رله رایگان و بدون نیاز به اکانت با پروتکل VLESS+REALITY و پشتیبانی خودکار WSS/CDN. عالی و سریع برای وب‌گردی، یوتیوب، ابزارهای هوش مصنوعی و چت تلگرام.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = dtr(
                                "Note: OpenRung relays block UDP, so it is NOT suitable for Telegram voice/video calls or online gaming. Use PNIFOX Core for calls and gaming.",
                                "توجه مهم: رله‌های OpenRung ترافیک UDP را مسدود می‌کنند؛ بنابراین برای تماس صوتی/تصویری تلگرام یا گیم آنلاین مناسب نیست. برای تماس و گیم از «هسته PNIFOX» استفاده کنید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        // 3. Country & Transport Selector
        item {
            DesktopCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = dtr("Relay Region & Transport", "منطقه رله و روش اتصال"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    val countries = listOf(
                        "AUTO" to dtr("Auto (Fastest)", "خودکار (سریع‌ترین)"),
                        "DE" to dtr("Germany", "آلمان"),
                        "US" to dtr("United States", "آمریکا"),
                        "JP" to dtr("Japan", "ژاپن"),
                        "KR" to dtr("South Korea", "کره جنوبی"),
                        "AU" to dtr("Australia", "استرالیا"),
                        "BG" to dtr("Bulgaria", "بلغارستان"),
                        "FI" to dtr("Finland", "فنلاند"),
                        "NL" to dtr("Netherlands", "هلند"),
                        "FR" to dtr("France", "فرانسه"),
                        "GB" to dtr("UK", "انگلیس"),
                    )
                    DesktopListDropdown(
                        label = dtr("Relay Country", "کشور رله خروجی"),
                        selectedId = app.openRungCountry,
                        options = countries.map { (code, label) -> DesktopDropdownOption(code, label) },
                        onSelect = { code -> holder.setOpenRungCountry(code) },
                    )

                    val transports = listOf(
                        "auto" to dtr("Auto (REALITY → WSS)", "خودکار (REALITY ← WSS)"),
                        "direct" to dtr("REALITY Direct", "مستقیم REALITY"),
                        "wss" to dtr("WSS CDN Only", "فقط WSS روی CDN"),
                    )
                    val normalizedTransportId = when (app.openRungTransportMode.trim().lowercase()) {
                        "reality", "direct" -> "direct"
                        "wss" -> "wss"
                        else -> "auto"
                    }
                    DesktopListDropdown(
                        label = dtr("Transport Mode", "روش اتصال / ترنسپورت"),
                        selectedId = normalizedTransportId,
                        options = transports.map { (mode, label) -> DesktopDropdownOption(mode, label) },
                        onSelect = { mode -> holder.setOpenRungTransportMode(mode) },
                    )
                }
            }
        }

        // 4. Signed Relay Explorer
        item {
            DesktopCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = dtr("Signed Relay Explorer", "لیست رله‌های امضاشده"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        OutlinedButton(
                            onClick = { holder.refreshOpenRungRelays() },
                            enabled = !state.isProbingOpenRung,
                        ) {
                            if (state.isProbingOpenRung) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Scan Relays", "اسکن رله‌ها"))
                        }
                    }

                    if (app.openRungRelayId.isNotBlank()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = dtr("Pinned Relay: ${app.openRungRelayId}", "رله انتخابی: ${app.openRungRelayId}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f).padding(end = 8.dp),
                            )
                            OutlinedButton(onClick = { holder.setOpenRungRelayId("") }) {
                                Text(dtr("Reset Auto", "بازگشت به خودکار"))
                            }
                        }
                    }

                    if (state.openRungProbeError.isNotBlank()) {
                        val cleanProbeErr = state.openRungProbeError
                            .replace("openrung-bridge.exe", "OpenRung bridge", ignoreCase = true)
                            .replace("openrung-bridge", "OpenRung bridge", ignoreCase = true)
                        Text(
                            text = cleanProbeErr,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    if (state.openRungRelays.isEmpty() && !state.isProbingOpenRung) {
                        Text(
                            text = dtr(
                                "Click Connect for automatic fastest relay selection, or Scan Relays to inspect live latency.",
                                "برای انتخاب خودکار سریع‌ترین رله مستقیماً روی اتصال بزنید، یا برای مشاهده پینگ رله‌ها «اسکن رله‌ها» را بزنید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        var showAllRelays by remember(state.openRungRelays) { mutableStateOf(false) }
                        val visibleRelays = if (showAllRelays) state.openRungRelays else state.openRungRelays.take(12)
                        if (state.openRungRelays.size > 12) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = if (showAllRelays) {
                                        dtr("Showing all ${state.openRungRelays.size} relays", "نمایش همه ${state.openRungRelays.size} رله")
                                    } else {
                                        dtr("Showing 12 of ${state.openRungRelays.size} relays", "نمایش ۱۲ از ${state.openRungRelays.size} رله")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = { showAllRelays = !showAllRelays }) {
                                    Text(
                                        text = if (showAllRelays) dtr("Show top 12", "نمایش ۱۲ مورد اول") else dtr("Show all", "نمایش همه"),
                                    )
                                }
                            }
                        }
                        visibleRelays.forEach { r ->
                            val pinned = app.openRungRelayId == r.id
                            Surface(
                                onClick = { holder.setOpenRungRelayId(if (pinned) "" else r.id) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (pinned) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    if (r.country.isNotBlank()) {
                                        ir.pnifox.desktop.ui.DesktopCountryFlag(
                                            locationOrCode = r.country,
                                            width = 22.dp,
                                            height = 16.dp,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${r.id} (${r.country.ifBlank { "?" }})",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        val caps = buildList {
                                            if (r.hasReality) add("REALITY")
                                            if (r.hasWss) add("WSS")
                                            if (r.city.isNotBlank()) add(r.city)
                                        }.joinToString(" • ")
                                        Text(
                                            text = caps,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        text = if (r.latencyMs > 0) "${r.latencyMs} ms" else "—",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (r.latencyMs in 1..220) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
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