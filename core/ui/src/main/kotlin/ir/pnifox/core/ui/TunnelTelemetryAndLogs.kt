package ir.pnifox.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.TunnelState

/**
 * Spatial 3-Metric Telemetry Dock shared across AETHER, Custom Servers, and DNS screens:
 * - Download (Emerald #35C98A)
 * - Upload (Cyan #32D5EE)
 * - Clickable Real HTTP 204 Delay (Electric Blue #278CFF)
 * Plus copyable Connected Exit IP & Network Changes strip.
 */
@Composable
fun TunnelTelemetryRow(
    rxSpeedBps: Long,
    txSpeedBps: Long,
    sessionRxBytes: Long,
    sessionTxBytes: Long,
    pingMs: Int?,
    modeLabel: String,
    isConnectedForSection: Boolean,
    isTestingPing: Boolean = false,
    onRetestPing: (() -> Unit)? = null,
    exitIp: String = "",
    exitLocation: String = "",
    networkChangeSummary: String = "",
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TelemetryMetricTile(
                title = tr("Download", "دانلود"),
                value = "\u2066${formatSpeedBps(rxSpeedBps)}\u2069",
                sub = "\u2066${formatBytes(sessionRxBytes)}\u2069",
                icon = Icons.Rounded.ArrowDownward,
                tint = PnifoxSpatialTokens.Success,
                modifier = Modifier.weight(1f),
            )
            TelemetryMetricTile(
                title = tr("Upload", "آپلود"),
                value = "\u2066${formatSpeedBps(txSpeedBps)}\u2069",
                sub = "\u2066${formatBytes(sessionTxBytes)}\u2069",
                icon = Icons.Rounded.ArrowUpward,
                tint = PnifoxSpatialTokens.AccentCyan,
                modifier = Modifier.weight(1f),
            )
            val pingValue = when {
                isTestingPing -> tr("Testing...", "تست...")
                isConnectedForSection && pingMs != null && pingMs > 0 -> "\u2066$pingMs ms\u2069"
                isConnectedForSection && pingMs != null && pingMs < 0 -> tr("Timeout", "تایم‌اوت")
                isConnectedForSection -> tr("Test", "تست پینگ")
                pingMs != null && pingMs > 0 -> "\u2066$pingMs ms\u2069"
                else -> "—"
            }
            val pingSub = if (isConnectedForSection) {
                tr("Tap to retest", "لمس برای تست")
            } else {
                modeLabel
            }
            val pingTint = when {
                pingMs != null && pingMs > 0 && pingMs <= 280 -> PnifoxSpatialTokens.Success
                pingMs != null && pingMs > 280 -> PnifoxSpatialTokens.Warning
                pingMs != null && pingMs < 0 -> PnifoxSpatialTokens.Error
                else -> PnifoxSpatialTokens.AccentBlue
            }
            TelemetryMetricTile(
                title = tr("Latency", "تأخیر شبکه"),
                value = pingValue,
                sub = pingSub,
                icon = Icons.Rounded.Speed,
                tint = pingTint,
                highlighted = isConnectedForSection,
                onClick = if (isConnectedForSection && !isTestingPing) onRetestPing else null,
                modifier = Modifier.weight(1f),
            )
        }
        if (isConnectedForSection && (exitIp.isNotBlank() || networkChangeSummary.isNotBlank())) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (exitIp.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (exitLocation.isNotBlank()) {
                            PnifoxCountryFlag(locationOrCode = exitLocation, width = 30.dp, height = 21.dp)
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            SpatialTechnicalValueRow(
                                label = tr("Connected Exit IP", "آی‌پی خروجی متصل"),
                                value = CountryFlagHelper.formatExitIpPlain(exitIp, exitLocation),
                                valueColor = PnifoxSpatialTokens.Success,
                            )
                        }
                    }
                }
                if (networkChangeSummary.isNotBlank()) {
                    PnifoxCard(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                        contentPadding = 10.dp,
                    ) {
                        Text(
                            text = tr("Network path: $networkChangeSummary", "تغییرات شبکه: $networkChangeSummary"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryMetricTile(
    title: String,
    value: String,
    sub: String,
    icon: ImageVector,
    tint: Color,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    PnifoxCard(
        modifier = modifier
            .heightIn(min = 84.dp)
            .let { m -> if (onClick != null) m.clip(RoundedCornerShape(PnifoxRadius.lg)).clickable(onClick = onClick) else m }
            .semantics(mergeDescendants = true) {
                if (onClick != null) role = Role.Button
            },
        highlighted = highlighted,
        contentPadding = 12.dp,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = CircleShape,
                color = tint.copy(alpha = 0.16f),
                modifier = Modifier.size(20.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(12.dp))
                }
            }
            Spacer(Modifier.width(5.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = sub,
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Inline live execution & scan log monitor card shared across AETHER, Custom Servers, and DNS screens.
 */
@Composable
fun LiveActivityLogPanel(
    tunnelState: TunnelState,
    section: ActiveSectionEngine,
    logs: List<LogEntry>,
    onCopy: () -> Unit,
    onExpandAll: () -> Unit,
    cardPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val touchExploration = LocalTouchExplorationEnabled.current
    val recent = remember(logs) { logs.takeLast(25) }
    val listState = rememberLazyListState()
    LaunchedEffect(recent.size, touchExploration) {
        if (!touchExploration && recent.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(recent.lastIndex) }
        }
    }

    val stageLine = when (tunnelState) {
        is TunnelState.Connecting -> if (tunnelState.section == section) {
            if (isFa) tunnelState.stageLabelFa else tunnelState.stageLabelEn
        } else {
            tr("Other core connecting...", "هسته دیگری در حال اتصال...")
        }
        is TunnelState.Connected -> if (tunnelState.section == section) {
            tr("Connected • ${tunnelState.activeEndpoint}", "متصل • ${tunnelState.activeEndpoint}")
        } else {
            tr("Active on ${tunnelState.section.titleEn}", "متصل روی ${tunnelState.section.titleFa}")
        }
        is TunnelState.Error -> if (tunnelState.section == section) {
            tr("Connection stopped", "خطا در اتصال")
        } else {
            tr("Idle — live core log monitor", "آماده — نمایشگر زنده لاگ")
        }
        TunnelState.Disconnected -> tr("Idle — ready to connect", "آماده — گزارش زنده اتصال")
    }
    val dotColor = when (tunnelState) {
        is TunnelState.Connected -> if (tunnelState.section == section) PnifoxSpatialTokens.Success else PnifoxSpatialTokens.AccentCyan
        is TunnelState.Connecting -> PnifoxSpatialTokens.AccentBlue
        is TunnelState.Error -> if (tunnelState.section == section) PnifoxSpatialTokens.Error else PnifoxSpatialTokens.TextDisabled
        TunnelState.Disconnected -> PnifoxSpatialTokens.TextDisabled
    }

    PnifoxCard(
        modifier = modifier,
        contentPadding = cardPadding,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Spacer(Modifier.width(8.dp))
            Icon(Icons.Rounded.Terminal, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Live Core & Connection Monitor", "نمایش زنده مراحل اتصال و لاگ"),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = stageLine,
                    style = MaterialTheme.typography.labelSmall,
                    color = dotColor,
                )
            }
            IconButton(onClick = onCopy, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Copy Logs", "کپی لاگ"), modifier = Modifier.size(17.dp))
            }
            IconButton(onClick = onExpandAll, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Rounded.OpenInFull, contentDescription = tr("Open Full Logs", "باز کردن لاگ کامل"), modifier = Modifier.size(17.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        val latestLogSummary = recent.lastOrNull()?.let { "${it.tag}: ${it.message}" }.orEmpty()
        val consoleTalkBackDesc = if (latestLogSummary.isNotBlank()) {
            tr("Live core log window. Latest: $latestLogSummary", "پنجره لاگ زنده. آخرین وضعیت: $latestLogSummary")
        } else {
            tr("Live core log window. No log entries yet.", "پنجره لاگ زنده. هنوز پیامی ثبت نشده است.")
        }
        Surface(
            shape = RoundedCornerShape(PnifoxRadius.md),
            color = PnifoxSpatialTokens.ConsoleBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .height(138.dp)
                .let { m ->
                    if (touchExploration) m.clearAndSetSemantics { contentDescription = consoleTalkBackDesc } else m
                },
        ) {
            if (recent.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = tr(
                            "Tap Connect to watch live core startup, delay tests, and tunnel diagnostics here...",
                            "پس از زدن اتصال، جزئیات راه‌اندازی هسته، تست پینگ واقعی و وضعیت تونل اینجا نمایش داده می‌شود...",
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = PnifoxSpatialTokens.TextDisabled,
                    )
                }
            } else {
                val keyedRecent = remember(recent) {
                    val counts = HashMap<String, Int>(recent.size)
                    recent.map { entry ->
                        val base = "${entry.timestamp}_${entry.tag}_${entry.message.hashCode()}"
                        val occ = (counts[base] ?: 0) + 1
                        counts[base] = occ
                        "${base}#$occ" to entry
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(
                        items = keyedRecent,
                        key = { _, (stableKey, _) -> stableKey },
                    ) { _, (_, entry) ->
                        val msg = entry.message
                        val lineColor = when {
                            entry.level == LogLevel.ERROR -> PnifoxSpatialTokens.Error
                            entry.level == LogLevel.WARN -> PnifoxSpatialTokens.Warning
                            msg.contains("[+]") || msg.contains("confirmed ready") -> PnifoxSpatialTokens.Success
                            msg.contains("candidate ok") || msg.contains("RealDelay") -> PnifoxSpatialTokens.AccentCyan
                            else -> Color(0xFFD1D8E4)
                        }
                        Text(
                            text = "[${entry.timestamp}] ${entry.tag}: $msg",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = lineColor,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CoreLogsModalSheet(
    logs: List<LogEntry>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = tr("Core & Execution Logs", "لاگ کامل هسته و عیب‌یابی"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                )
                Row {
                    TextButton(onClick = onCopy) { Text(tr("Copy", "کپی")) }
                    TextButton(onClick = onClear) { Text(tr("Clear", "پاک کردن")) }
                }
            }
            Spacer(Modifier.height(8.dp))
            if (logs.isEmpty()) {
                Text(
                    text = tr("No events logged yet.", "هنوز رویدادی ثبت نشده است."),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 20.dp),
                )
            } else {
                val keyedLogs = remember(logs) {
                    val counts = HashMap<String, Int>(logs.size)
                    logs.map { e ->
                        val base = "${e.timestamp}-${e.tag}-${e.message.hashCode()}"
                        val occ = (counts[base] ?: 0) + 1
                        counts[base] = occ
                        "${base}#$occ" to e
                    }
                }
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(
                        items = keyedLogs,
                        key = { _, (stableKey, _) -> stableKey },
                    ) { _, (_, entry) ->
                        val color = when (entry.level) {
                            LogLevel.ERROR -> PnifoxSpatialTokens.Error
                            LogLevel.WARN -> PnifoxSpatialTokens.Warning
                            LogLevel.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Text(
                            text = "[${entry.timestamp}] ${entry.tag}: ${entry.message}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = color,
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}


@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullScreenLogsScreen(
    logs: List<LogEntry>,
    tunnelState: TunnelState,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    var selectedLevel by remember { mutableStateOf<LogLevel?>(null) }
    val filtered = remember(logs, selectedLevel) {
        if (selectedLevel == null) logs else logs.filter { it.level == selectedLevel }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(filtered.size) {
        if (filtered.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(filtered.lastIndex) }
        }
    }

    val statusColor = when (tunnelState) {
        is TunnelState.Connected -> PnifoxSpatialTokens.Success
        is TunnelState.Connecting -> PnifoxSpatialTokens.AccentCyan
        is TunnelState.Error -> PnifoxSpatialTokens.Error
        TunnelState.Disconnected -> PnifoxSpatialTokens.TextDisabled
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Terminal,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = tr("Connection Logs", "لاگ‌های اتصال"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = tr("${filtered.size} entries", "${filtered.size} خط لاگ"),
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                )
            }
            IconButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Copy All", "کپی همه"))
            }
            IconButton(onClick = onClear) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = tr("Clear Logs", "پاک کردن"))
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FilterChip(
                selected = selectedLevel == null,
                onClick = { selectedLevel = null },
                label = { Text(tr("All", "همه")) },
            )
            FilterChip(
                selected = selectedLevel == LogLevel.INFO,
                onClick = { selectedLevel = LogLevel.INFO },
                label = { Text("INFO") },
            )
            FilterChip(
                selected = selectedLevel == LogLevel.WARN,
                onClick = { selectedLevel = LogLevel.WARN },
                label = { Text("WARN") },
            )
            FilterChip(
                selected = selectedLevel == LogLevel.ERROR,
                onClick = { selectedLevel = LogLevel.ERROR },
                label = { Text("ERROR") },
            )
        }

        Surface(
            shape = RoundedCornerShape(PnifoxRadius.lg),
            color = PnifoxSpatialTokens.ConsoleBg,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr(
                            "No logs yet. Connect any engine to watch live startup, scanning, and diagnostics here.",
                            "هنوز لاگی ثبت نشده. با زدن دکمه اتصال در هر بخش، جزئیات زنده اسکن و اتصال اینجا جمع می‌شود.",
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = PnifoxSpatialTokens.TextDisabled,
                    )
                }
            } else {
                val keyedLogs = remember(filtered) {
                    val counts = HashMap<String, Int>(filtered.size)
                    filtered.map { entry ->
                        val base = "${entry.timestamp}_${entry.tag}_${entry.message.hashCode()}"
                        val occ = (counts[base] ?: 0) + 1
                        counts[base] = occ
                        "${base}#$occ" to entry
                    }
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    itemsIndexed(
                        items = keyedLogs,
                        key = { _, (stableKey, _) -> stableKey },
                    ) { _, (_, entry) ->
                        val msg = entry.message
                        val lineColor = when {
                            entry.level == LogLevel.ERROR -> PnifoxSpatialTokens.Error
                            entry.level == LogLevel.WARN -> PnifoxSpatialTokens.Warning
                            msg.contains("[+]") || msg.contains("confirmed ready") || msg.contains("ready on") -> PnifoxSpatialTokens.Success
                            msg.contains("Scanning") || msg.contains("candidate ok") || msg.contains("RealDelay") -> PnifoxSpatialTokens.AccentCyan
                            else -> Color(0xFFD6DEEA)
                        }
                        Text(
                            text = "[${entry.timestamp}] ${entry.tag}: $msg",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = lineColor,
                        )
                    }
                }
            }
        }
    }
}
