package ir.pnifox.feature.scanner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ScanCategoryFilter
import ir.pnifox.core.model.ScanProvider
import ir.pnifox.core.model.ScanSortBy
import ir.pnifox.core.model.ScanSpeedTier
import ir.pnifox.core.model.ScanStyle
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.PnifoxBadgePill
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxDropdownField
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.PnifoxSwitchRow
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScannerRoute(
    viewModel: ScannerViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    var showCleanIpDialog by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            item {
                Text(
                    text = tr("Pro Multi-Metric IP Scanner", "اسکنر حرفه‌ای چندمعیاره IP"),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Provider & Scan Style Compact Dropdowns
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PnifoxDropdownField(
                        label = "CDN",
                        selectedText = if (isFa) state.provider.labelFa else state.provider.labelEn,
                        options = ScanProvider.entries,
                        selectedItem = state.provider,
                        optionLabel = { if (isFa) it.labelFa else it.labelEn },
                        onSelect = viewModel::selectProvider,
                        icon = Icons.Rounded.Radar,
                        modifier = Modifier.weight(1f),
                    )
                    PnifoxDropdownField(
                        label = tr("Style", "سبک"),
                        selectedText = if (isFa) state.scanStyle.labelFa else state.scanStyle.labelEn,
                        options = ScanStyle.entries,
                        selectedItem = state.scanStyle,
                        optionLabel = { if (isFa) it.labelFa else it.labelEn },
                        onSelect = viewModel::setScanStyle,
                        icon = Icons.Rounded.Tune,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.hasAppliedIps) {
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = viewModel::clearAllAppliedIps,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Clear, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr("Clear Applied IPs", "پاک کردن IPهای اعمال‌شده"))
                    }
                }
            }

            // Scanner Config Card
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.provider != ScanProvider.AKAMAI) {
                                OutlinedTextField(
                                    value = state.portText,
                                    onValueChange = viewModel::setPort,
                                    label = { Text(tr("Port", "پورت")) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    modifier = Modifier.weight(1f),
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                )
                            }
                            OutlinedTextField(
                                value = state.candidateCountText,
                                onValueChange = viewModel::setCandidateCountText,
                                label = { Text(tr("Samples", "تعداد")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                            )
                            OutlinedButton(
                                onClick = { showCleanIpDialog = true },
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.EditNote, null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = state.sniHost,
                            onValueChange = { viewModel.setSniHost(it.replace(Regex("[\\r\\n\\t ]+"), "")) },
                            label = { Text("TLS / SNI Hostname") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    PnifoxSwitchRow(
                        title = tr("TLS Handshake & Speed Test (KB/s)", "تست TLS و سرعت دانلود"),
                        subtitle = tr("Measures SNI TLS latency, Colo, and HTTP throughput", "سنجش دست‌دهی TLS، دیتاسنتر و سرعت دانلود واقعی"),
                        checked = state.enableTlsAndSpeedTest,
                        onCheckedChange = viewModel::toggleTlsAndSpeed,
                    )
                    PnifoxSwitchRow(
                        title = tr("Gentle ISP Mode (6 workers)", "حالت ملایم ضدبلاک اپراتور"),
                        checked = state.gentleMode,
                        onCheckedChange = viewModel::toggleGentle,
                    )

                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = viewModel::startOrStopScan,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(if (state.isScanning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow, null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (state.isScanning) tr("Stop Scanner", "توقف اسکن")
                            else tr("Start Pro Multi-Metric Scan", "شروع اسکن حرفه‌ای"),
                        )
                    }
                    if (state.isScanning) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    if (state.progressLabel.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(state.progressLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    val topHealthy = state.filteredResults.filter { it.packetLossPct <= 35 }.take(25).map { it.ip }
                    if (topHealthy.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (state.provider == ScanProvider.AKAMAI) {
                                OutlinedButton(onClick = { viewModel.applyIpsToPsiphonCdn(topHealthy, state.provider) }) {
                                    Text(tr("Apply Top ${topHealthy.size} to Akamai", "اعمال ${topHealthy.size} IP به اکامای"), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            OutlinedButton(onClick = {
                                clipboard.setText(AnnotatedString(topHealthy.joinToString("\n")))
                            }) {
                                Text(tr("Copy TXT", "کپی TXT"), style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(onClick = {
                                val csv = buildString {
                                    appendLine("IP,Port,PingMs,JitterMs,LossPct,SpeedKbps")
                                    state.filteredResults.take(50).forEach { r ->
                                        appendLine("${r.ip},${r.port},${r.latencyMs},${r.jitterMs},${r.packetLossPct},${r.downloadSpeedKbps}")
                                    }
                                }
                                clipboard.setText(AnnotatedString(csv))
                            }) {
                                Text(tr("Copy CSV", "کپی CSV"), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Real Live Endpoint / Custom IP Ping Tester
            item {
                PnifoxCard(contentPadding = metrics.cardPadding) {
                    Text(
                        text = tr("Real Endpoint & IP Tester (TCP + TLS + QUIC)", "تست پینگ واقعی اندپوینت و آی‌پی (TCP + TLS + QUIC)"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(
                            "4 real TCP pings + real TLS(SNI) handshake + real UDP/QUIC probe. Catches fake DPI TCP answers.",
                            "۴ پینگ واقعی TCP + هندشیک واقعی TLS با SNI + تست UDP/QUIC. هیچ تست فیکی ندارد.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        OutlinedTextField(
                            value = state.endpointTarget,
                            onValueChange = viewModel::setEndpointTarget,
                            label = { Text(tr("IP, IP:Port or Domain", "آی‌پی، IP:Port یا دامنه")) },
                            placeholder = { Text("162.159.198.2:443") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = viewModel::probeRealEndpoint,
                            enabled = !state.isProbingEndpoint && state.endpointTarget.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = if (state.isProbingEndpoint) tr("Testing...", "در حال تست...") else tr("Run Real Test", "تست واقعی"),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (state.activeEndpointHint.isNotBlank()) {
                            OutlinedButton(
                                onClick = viewModel::loadActiveEndpoint,
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text(
                                    text = tr("Active IP", "اندپوینت فعلی"),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    val probe = state.endpointProbeResult
                    if (probe != null) {
                        Spacer(Modifier.height(8.dp))
                        val okColor = if (probe.isGenuinelyHealthy) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = okColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, okColor.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = tr(probe.summaryEn, probe.summaryFa),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = okColor,
                                )
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            text = "TCP: " + (if (probe.tcpAvgMs != null) "${probe.tcpAvgMs}ms (min ${probe.tcpMinMs}ms, jitter ${probe.tcpJitterMs}ms, loss ${probe.tcpLossPct}%)" else "FAIL (100% loss)"),
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr),
                                            softWrap = true,
                                        )
                                        Text(
                                            text = "TLS(${probe.sni}): " + (if (probe.tlsMs != null) "${probe.tlsMs}ms (${probe.tlsProtocol})" else "FAILED") +
                                                " • QUIC: " + (if (probe.quicUdpMs != null) "${probe.quicUdpMs}ms" else "BLOCKED"),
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

            if (!state.statusNote.isNullOrBlank()) {
                item {
                    PnifoxCard(containerColor = MaterialTheme.colorScheme.primaryContainer, contentPadding = 12.dp) {
                        Text(state.statusNote.orEmpty(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }

            // Category Filter, Sort & Clear Previous IPs Header
            item {
                PnifoxSectionLabel(
                    title = tr("Scanned Results (${state.filteredResults.size}/${state.allResults.size})", "نتایج اسکن (${state.filteredResults.size} از ${state.allResults.size})"),
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { sortMenuExpanded = true },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Sort, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isFa) state.sortBy.labelFa else state.sortBy.labelEn)
                        }
                        DropdownMenu(expanded = sortMenuExpanded, onDismissRequest = { sortMenuExpanded = false }) {
                            ScanSortBy.entries.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(if (isFa) s.labelFa else s.labelEn) },
                                    onClick = { viewModel.selectSortBy(s); sortMenuExpanded = false },
                                )
                            }
                        }
                    }
                    if (state.allResults.isNotEmpty()) {
                        OutlinedButton(
                            onClick = viewModel::clearPreviousScanResults,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = tr("Clear Old IPs", "حذف آی‌پی‌های قبلی"),
                                color = MaterialTheme.colorScheme.error,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ScanCategoryFilter.entries) { cat ->
                        FilterChip(
                            selected = state.categoryFilter == cat,
                            onClick = { viewModel.selectCategoryFilter(cat) },
                            label = { Text(if (isFa) cat.labelFa else cat.labelEn) },
                        )
                    }
                }
            }

            if (state.filteredResults.isEmpty()) {
                item {
                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        Text(
                            tr("No IPs match this category yet. Start a scan or switch to 'All Ranked'.", "آی‌پی در این دسته نیست؛ اسکن را شروع کنید یا فیلتر را تغییر دهید."),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(state.filteredResults, key = { it.id }) { row ->
                    val tierColor = when (row.tier) {
                        ScanSpeedTier.S_PLUS -> Color(0xFF10B981)
                        ScanSpeedTier.A -> Color(0xFF38BDF8)
                        ScanSpeedTier.B -> Color(0xFFF59E0B)
                        ScanSpeedTier.C -> Color(0xFF94A3B8)
                    }
                    PnifoxCard(contentPadding = 12.dp) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            PnifoxBadgePill(
                                text = "${row.tier.badge} · ${row.stabilityScore}%",
                                containerColor = tierColor.copy(alpha = 0.18f),
                                contentColor = tierColor,
                            )
                            Spacer(Modifier.width(8.dp))
                            val formattedEndpoint = if (row.ip.contains(':') && !row.ip.startsWith("[")) {
                                "[${row.ip}]:${row.port}"
                            } else {
                                "${row.ip}:${row.port}"
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(formattedEndpoint, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                val details = buildString {
                                    append("Ping ${row.latencyMs}ms (min ${row.minLatencyMs}) · Jitter ${row.jitterMs}ms · Loss ${row.packetLossPct}%")
                                    row.tlsHandshakeMs?.let { append(" · TLS ${it}ms") }
                                    if (row.downloadSpeedKbps > 0) append(" · ↓ ${row.downloadSpeedKbps} KB/s")
                                    if (row.colo.isNotBlank()) append(" · ${row.colo}")
                                }
                                Text(details, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            OutlinedButton(onClick = { viewModel.applyToAether(row) }) {
                                Text(tr("Use in Unblock", "اعمال به رفع فیلتر"), style = MaterialTheme.typography.labelSmall)
                            }
                            if (row.provider == ScanProvider.AKAMAI) {
                                OutlinedButton(onClick = { viewModel.applyIpsToPsiphonCdn(listOf(row.ip), row.provider) }) {
                                    Text(tr("Akamai CDN", "اکامای CDN"), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            OutlinedButton(onClick = { viewModel.applyToActiveServer(row) }) {
                                Text(tr("Use in Server", "اعمال به سرور"), style = MaterialTheme.typography.labelSmall)
                            }
                            val copyEndpoint = if (row.ip.contains(':') && !row.ip.startsWith("[")) "[${row.ip}]:${row.port}" else "${row.ip}:${row.port}"
                            TextButton(onClick = { clipboard.setText(AnnotatedString(copyEndpoint)) }) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCleanIpDialog) {
        var draft by remember(state.cleanIpsMultiline) { mutableStateOf(state.cleanIpsMultiline) }
        AlertDialog(
            onDismissRequest = { showCleanIpDialog = false },
            title = { Text(tr("Custom IPs / CIDRs", "ویرایش رنج و IP دلخواه")) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("One IP or CIDR per line") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Ltr),
                )
            },
            confirmButton = {
                Button(onClick = { viewModel.saveCleanIpsMultiline(draft); showCleanIpDialog = false }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showCleanIpDialog = false }) { Text("Close") }
            },
        )
    }
}
