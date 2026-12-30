package ir.pnifox.desktop.ui.tabs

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.clickable
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.GamingGuideCatalog
import ir.pnifox.core.model.GamingMode
import ir.pnifox.core.model.IranPresetsCatalog
import ir.pnifox.core.model.PnifoxScenarioCatalog
import ir.pnifox.core.model.ProtocolExplainerCatalog
import ir.pnifox.core.model.TunnelState
import ir.pnifox.desktop.core.WindowsPrivilegeHelper
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.ui.DesktopBadgePill
import ir.pnifox.desktop.ui.DesktopCard
import ir.pnifox.desktop.ui.DesktopScrollableLazyColumn
import ir.pnifox.desktop.ui.DesktopScrollableColumn
import ir.pnifox.desktop.ui.DesktopConnectButton
import ir.pnifox.desktop.ui.DesktopDropdownButton
import ir.pnifox.desktop.ui.DesktopFoxMascot
import ir.pnifox.desktop.ui.DesktopInfoPopupButton
import ir.pnifox.desktop.ui.DesktopSpatialTokens
import ir.pnifox.desktop.ui.DesktopStateHolder
import ir.pnifox.desktop.ui.DesktopSwitchRow
import ir.pnifox.desktop.ui.DesktopUiState
import ir.pnifox.desktop.ui.LocalDesktopLanguage
import ir.pnifox.desktop.ui.dtr

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GamingDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val gaming = state.persisted.gamingSettings
    val tunMode = state.persisted.windowsTunnelMode
    val isWin = WindowsPrivilegeHelper.isWindows()
    val isConnected = state.tunnelState is TunnelState.Connected && state.tunnelState.section == ActiveSectionEngine.GAMING
    val isConnecting = state.tunnelState is TunnelState.Connecting && state.tunnelState.section == ActiveSectionEngine.GAMING
    val showTunSuggestion = tunMode == WindowsTunnelMode.SYSTEM_PROXY && !state.persisted.tunPromptDismissed
    var customGameHost by remember { mutableStateOf("") }

    val gamePresets = remember { IranPresetsCatalog.gameDnsPresets }
    val cleanSelectedDns = IranPresetsCatalog.sanitizeGamingDnsIp(gaming.selectedDnsIp)
    val selectedDnsPreset = gamePresets.firstOrNull {
        IranPresetsCatalog.extractDnsHostOrIp(it.address) == cleanSelectedDns
    }

    val gamingInfoBody = remember(isFa) {
        GamingMode.entries.joinToString("\n\n") { gm ->
            val title = if (isFa) gm.titleFa else gm.titleEn
            val sub = if (isFa) gm.subtitleFa else gm.subtitleEn
            "• $title\n$sub"
        }
    }

    DesktopScrollableLazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Hero + Connect
        item {
            DesktopCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopFoxMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.GAMING,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.GAMING) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunSuggestion,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.GAMING) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (isFa) gaming.mode.titleFa else gaming.mode.titleEn,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.GAMING) },
                    )
                }

                if (tunMode == WindowsTunnelMode.SYSTEM_PROXY) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = dtr(
                                    if (isWin) "Online games (.exe) require TUN Mode to capture direct UDP/TCP traffic."
                                    else "Online games require TUN Mode to capture direct UDP/TCP traffic.",
                                    if (isWin) "برای عبور ترافیک مستقیم بازی‌ها (.exe)، روشن کردن TUN Mode پیشنهاد می‌شود."
                                    else "برای عبور ترافیک مستقیم بازی‌ها، روشن کردن TUN Mode پیشنهاد می‌شود.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f, fill = false),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            OutlinedButton(
                                onClick = { holder.enableTunAndReconnect(ActiveSectionEngine.GAMING) },
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text(dtr("Enable TUN Mode", "روشن کردن TUN Mode"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // 1b. Step-by-Step Gaming User Guide
        item {
            var showStepGuide by remember { mutableStateOf(true) }
            DesktopCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showStepGuide = !showStepGuide },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dtr("Honest Gaming & DNS Guide + FAQ", "راهنمای صادقانه گیمینگ و DNS + سوالات پرتکرار"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = dtr("What DNS really does (and doesn't do), every tool explained + FAQ", "واقعیت DNS و پینگ، توضیح تک‌تک ابزارها با مثال واقعی + پرسش و پاسخ"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(onClick = { showStepGuide = !showStepGuide }) {
                        Text(if (showStepGuide) dtr("Hide", "بستن") else dtr("Show Steps", "نمایش مراحل"))
                    }
                }
                if (showStepGuide) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        GamingGuideCatalog.steps.forEach { step ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(7.dp),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    ) {
                                        Text(
                                            text = step.stepNumber.toString(),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = if (isFa) step.titleFa else step.titleEn,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = if (isFa) step.bodyFa else step.bodyEn,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Compact Dropdowns for Gaming Method & Anti-Sanction DNS
        item {
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        dtr("Gaming Engine & DNS", "موتور گیم و DNS ضدتحریم"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    DesktopInfoPopupButton(
                        title = dtr("Gaming Connection Methods", "توضیحات روش‌های اتصال گیمینگ"),
                        body = gamingInfoBody,
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DesktopDropdownButton(
                        label = dtr("Method", "روش"),
                        selectedText = if (isFa) gaming.mode.titleFa else gaming.mode.titleEn,
                        options = GamingMode.entries,
                        selectedItem = gaming.mode,
                        optionLabel = { gm -> if (isFa) gm.titleFa else gm.titleEn },
                        onSelect = { gm -> holder.updateGaming { it.copy(mode = gm) } },
                        icon = Icons.Rounded.SportsEsports,
                    )
                    DesktopDropdownButton(
                        label = dtr("Game DNS", "DNS گیم"),
                        selectedText = selectedDnsPreset?.let { preset ->
                            val ip = IranPresetsCatalog.extractDnsHostOrIp(preset.address)
                            val pStr = if (state.gamingPingResults.containsKey(ip)) {
                                state.gamingPingResults[ip]?.let { " (${it}ms)" } ?: " (✗)"
                            } else ""
                            "${if (isFa) preset.titleFa else preset.titleEn}$pStr"
                        } ?: cleanSelectedDns,
                        options = gamePresets,
                        selectedItem = selectedDnsPreset,
                        optionLabel = { preset ->
                            val ip = IranPresetsCatalog.extractDnsHostOrIp(preset.address)
                            val pStr = if (state.gamingPingResults.containsKey(ip)) {
                                state.gamingPingResults[ip]?.let { " • ${it}ms" } ?: " • ✗"
                            } else ""
                            "${if (isFa) preset.titleFa else preset.titleEn}$pStr"
                        },
                        onSelect = { preset ->
                            val ip = IranPresetsCatalog.sanitizeGamingDnsIp(preset.address)
                            holder.updateGaming { it.copy(selectedDnsIp = ip) }
                        },
                        icon = Icons.Rounded.Dns,
                    )
                    OutlinedButton(
                        onClick = { holder.testGamingPings() },
                        enabled = !state.isTestingGamingPings,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        if (state.isTestingGamingPings) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(dtr("Ping DNS", "تست پینگ"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    var customGameDnsInput by remember(gaming.selectedDnsIp) { mutableStateOf(cleanSelectedDns) }
                    OutlinedTextField(
                        value = customGameDnsInput,
                        onValueChange = { raw ->
                            customGameDnsInput = raw
                            val host = IranPresetsCatalog.extractDnsHostOrIp(raw)
                            if (IranPresetsCatalog.isValidIpv4(host)) {
                                holder.updateGaming { g -> g.copy(selectedDnsIp = host) }
                            }
                        },
                        label = { Text(dtr("Custom Gaming DNS IP (Auto Secondary Failover)", "آی‌پی DNS دلخواه گیم (پشتیبان دوم خودکار)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (gaming.mode == GamingMode.DNS_ANTI_SANCTION && state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = dtr(
                            if (WindowsPrivilegeHelper.isWindows()) "Note: PC games ignore Windows System Proxy. Switch to WinTUN (Admin) so Anti-Sanction DNS applies to your games."
                            else "Note: PC games ignore Desktop System Proxy. Switch to Linux TUN (root / sudo) so Anti-Sanction DNS applies to your games.",
                            if (WindowsPrivilegeHelper.isWindows()) "نکته مهم: بازی‌های کامپیوتر از System Proxy رد نمی‌شوند؛ برای اثرگذاری DNS گیم روی بازی‌ها، حتماً حالت WinTUN (اجرا با ادمین) را فعال کنید."
                            else "نکته مهم: بازی‌ها از System Proxy رد نمی‌شوند؛ برای اثرگذاری DNS گیم روی بازی‌ها، حالت Linux TUN (اجرا با دسترسی روت) را فعال کنید.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = DesktopSpatialTokens.Warning,
                    )
                }
            }
        }

        // 3. Compact Tuning
        item {
            DesktopCard {
                Text(
                    dtr("Gaming Tuning", "تنظیمات گیمینگ"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(6.dp))
                if (gaming.mode == GamingMode.LOCAL_DPI_DESYNC) {
                    Text(
                        dtr("TLS Fragment Chunk: ${gaming.desyncChunkLen} bytes", "اندازه تکه‌سازی TLS: ${gaming.desyncChunkLen} بایت"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Slider(
                        value = gaming.desyncChunkLen.toFloat(),
                        onValueChange = { v -> holder.updateGaming { it.copy(desyncChunkLen = v.toInt().coerceIn(2, 16)) } },
                        valueRange = 2f..16f,
                        steps = 13,
                    )
                }
                DesktopSwitchRow(
                    title = dtr("Bypass Iranian Game Servers", "عبور مستقیم سرورهای گیم داخلی"),
                    checked = gaming.bypassIranGameTraffic,
                    onCheckedChange = { c -> holder.updateGaming { it.copy(bypassIranGameTraffic = c) } },
                )
                DesktopSwitchRow(
                    title = dtr("QUIC v2 & 0-RTT (AETHER UDP)", "فعال‌سازی QUIC v2 در تانل UDP"),
                    checked = gaming.preferQuicV2H3,
                    onCheckedChange = { c -> holder.updateGaming { it.copy(preferQuicV2H3 = c) } },
                )
                DesktopSwitchRow(
                    title = dtr("Block UDP/443 QUIC in Local Desync", "بستن QUIC پورت ۴۴۳ در ضدDPI محلی"),
                    checked = gaming.blockQuicUdp443,
                    onCheckedChange = { c -> holder.updateGaming { it.copy(blockQuicUdp443 = c) } },
                )
            }
        }
        // 4. WhiteGame DNS Spy & Hijack Guard (36+ DNS) + Live 1x-RTT Game Region & Server Ping Catalog
        item {
            val connectedTunnel = state.tunnelState as? TunnelState.Connected
            val isDnsOnlyActive = connectedTunnel != null && IranPresetsCatalog.isDnsOnlyTunnel(
                section = connectedTunnel.section,
                dnsSettings = state.persisted.dnsSettings,
                gamingSettings = gaming,
            )
            DesktopCard {
                Text(
                    text = dtr("pnifox Gaming Diagnostics (DNS Spy & Lobby/Region Check — Not Match Ping)", "تست و تشخیص گیمینگ pnifox (DNS Spy و تست لاگین/لابی — نه پینگ وسط مچ)"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = when {
                        connectedTunnel != null && !isDnsOnlyActive -> dtr(
                            "Active Route: Through ${connectedTunnel.section.titleEn} Tunnel (SOCKS5 :${connectedTunnel.localSocksPort})",
                            "مسیر تست فعلی: از داخل تونل ${connectedTunnel.section.titleFa} (پورت :${connectedTunnel.localSocksPort})",
                        )
                        isDnsOnlyActive -> dtr(
                            "Active Route: Anti-Sanction DNS Mode ($cleanSelectedDns) — Direct Low-Ping",
                            "مسیر تست فعلی: حالت DNS ضدتحریم ($cleanSelectedDns) — مستقیم بدون افت پینگ",
                        )
                        else -> dtr(
                            "Active Route: Direct via Gaming DNS ($cleanSelectedDns)",
                            "مسیر تست فعلی: مستقیم با DNS گیم ($cleanSelectedDns)",
                        )
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (connectedTunnel != null) Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    OutlinedButton(
                        onClick = { holder.runDnsSpyOptimizer() },
                        enabled = !state.isRunningDnsSpy && !state.isAutoOptimizingDns,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(if (state.isRunningDnsSpy) dtr("Scanning DNS...", "در حال اسکن...") else dtr("Run DNS Spy Scan", "اسکن DNS Spy"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { holder.autoPickBestGamingDns() },
                        enabled = !state.isAutoOptimizingDns && !state.isRunningDnsSpy,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        if (state.isAutoOptimizingDns) {
                            CircularProgressIndicator(modifier = Modifier.size(13.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(if (state.isAutoOptimizingDns) dtr("Auto-Picking...", "در حال انتخاب...") else dtr("Auto Best DNS", "انتخاب خودکار بهترین DNS"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = { holder.runGameCatalogPing() },
                        enabled = !state.isProbingGames,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(if (state.isProbingGames) dtr("Testing Games...", "در حال تست بازی‌ها...") else dtr("Test Games & Regions", "تست بازی‌ها و سرورها"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button(
                        onClick = { holder.verifyActiveGamingDns() },
                        enabled = !state.isVerifyingActiveDns,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            if (state.isVerifyingActiveDns) dtr("Checking Active DNS...", "در حال تست DNS فعلی...") else dtr("Verify DNS After Connect", "تست DNS پس از اتصال"),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = { holder.checkStunNatType() },
                        enabled = !state.isCheckingNat,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(
                            if (state.isCheckingNat) dtr("Checking NAT...", "تشخیص NAT...") else dtr("NAT Type (STUN)", "تست NAT Type (STUN)"),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                state.stunNatResult?.let { nat ->
                    val natColor = when (nat.natType) {
                        ir.pnifox.core.vpn.StunNatType.OPEN, ir.pnifox.core.vpn.StunNatType.MODERATE_CONE -> Color(0xFF10B981)
                        ir.pnifox.core.vpn.StunNatType.STRICT_SYMMETRIC, ir.pnifox.core.vpn.StunNatType.UNKNOWN -> Color(0xFFF59E0B)
                        ir.pnifox.core.vpn.StunNatType.UDP_BLOCKED -> MaterialTheme.colorScheme.error
                    }
                    Spacer(Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = natColor.copy(alpha = 0.13f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = if (isFa) nat.natType.titleFa else nat.natType.titleEn,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = natColor,
                            )
                            Text(
                                text = if (isFa) nat.natType.gamingNoteFa else nat.natType.gamingNoteEn,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            nat.publicIp?.let { pubIp ->
                                val rttPart = nat.udpRttMs?.let { " • UDP ${it}ms" } ?: ""
                                val portPart = nat.publicPortPrimary?.let { ":$it" } ?: ""
                                Text(
                                    text = "STUN: $pubIp$portPart$rttPart",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
                state.autoOptimizeNote?.let { note ->
                    Spacer(Modifier.height(6.dp))
                    Text(note, style = MaterialTheme.typography.labelMedium, color = Color(0xFF10B981))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customGameHost,
                        onValueChange = { customGameHost = it },
                        label = { Text(dtr("Custom Game Server IP / Domain (:port)", "آی‌پی یا دامنه سرور دلخواه گیم (:پورت)")) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedButton(
                        onClick = { holder.probeCustomGameTarget(customGameHost) },
                        enabled = !state.isProbingCustomGame && customGameHost.isNotBlank(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text(if (state.isProbingCustomGame) dtr("Pinging...", "در حال پینگ...") else dtr("Ping Target", "تست پینگ"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                state.customGamePingResult?.let { customRes ->
                    Spacer(Modifier.height(6.dp))
                    DesktopGamePingRow(g = customRes, isFa = isFa)
                }
                state.activeDnsReport?.let { rep ->
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (rep.isEffective) Color(0xFF10B981).copy(alpha = 0.14f) else MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = if (isFa) rep.summaryFa else rep.summaryEn,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Bold,
                                color = if (rep.isEffective) Color(0xFF10B981) else MaterialTheme.colorScheme.error,
                            )
                            val routeLine = if (isFa) rep.routeSummaryFa else rep.routeSummaryEn
                            if (routeLine.isNotBlank()) {
                                Text(routeLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            rep.items.forEach { itx ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${itx.serviceName} (${itx.resolvedIp.ifBlank { "—" }})", style = MaterialTheme.typography.labelSmall)
                                    Text(
                                        text = when {
                                            itx.isHijacked -> dtr("Hijacked!", "جعل DNS!")
                                            itx.isReachable -> "✅ ${itx.latencyMs}ms"
                                            else -> itx.detailNote.ifBlank { dtr("Blocked", "مسدود") }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (itx.isHijacked) MaterialTheme.colorScheme.error else if (itx.isReachable) Color(0xFF10B981) else Color(0xFFF59E0B),
                                    )
                                }
                            }
                        }
                    }
                }
                if (state.dnsSpyResults.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        state.dnsSpyResults.take(18).forEach { r ->
                            val statusColor = when {
                                r.hijacked || r.latencyMs == null -> MaterialTheme.colorScheme.error
                                r.unlockedAuth || !r.resolver.dohUrl.isNullOrBlank() -> Color(0xFF10B981)
                                else -> Color(0xFFF59E0B)
                            }
                            val latencyPill = when {
                                r.hijacked -> dtr("Hijacked", "جعل DNS")
                                r.latencyMs != null -> "${r.latencyMs}ms"
                                else -> dtr("Timeout", "قطع")
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "${if (isFa) r.resolver.nameFa else r.resolver.nameEn} (${r.resolver.ip}) • ${r.transportLabel}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (isFa) r.statusNoteFa else r.statusNoteEn,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = statusColor.copy(alpha = 0.14f),
                                    ) {
                                        Text(
                                            text = latencyPill,
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                            fontWeight = FontWeight.Bold,
                                            color = statusColor,
                                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                        )
                                    }
                                    if (!r.hijacked && r.latencyMs != null && r.resolver.dohUrl.isNullOrBlank()) {
                                        OutlinedButton(
                                            onClick = {
                                                holder.updateGaming { it.copy(selectedDnsIp = r.resolver.ip) }
                                                holder.setBanner(if (isFa) "DNS ${r.resolver.ip} اعمال شد." else "Applied ${r.resolver.ip} to Gaming DNS.")
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                        ) {
                                            Text(dtr("Use", "اعمال"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.gameCatalogResults.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        state.gameCatalogResults.forEach { g ->
                            DesktopGamePingRow(g = g, isFa = isFa)
                        }
                    }
                }
            }
        }

        // PS5 / Xbox Console VPN & Internet Sharing Guide
        item {
            var expandedPs5 by remember { mutableStateOf(false) }
            DesktopCard {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { expandedPs5 = !expandedPs5 },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dtr("Share VPN to PS5 / Xbox Consoles", "آموزش اشتراک اینترنت و VPN برای PS5 و Xbox"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = dtr("Full TCP + UDP online matches (WinTUN + Hotspot ICS), PSN Proxy & Anti-Sanction DNS", "مچ آنلاین (WinTUN + Hotspot و NAT Type 2)، استور PSN و DNS ضدتحریم"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { expandedPs5 = !expandedPs5 }) {
                        Text(if (expandedPs5) dtr("Hide", "بستن") else dtr("Guide", "مشاهده آموزش"))
                    }
                }
                if (expandedPs5) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (isWin) {
                            dtr(
                                "• Method 1 — Best for Online Matches (Full TCP + UDP & NAT Type 2) via Windows Laptop:\n" +
                                    "  1) Connect pnifox in WinTUN mode using a UDP-capable server (Personal VLESS/WG or Aether WARP).\n" +
                                    "  2) Turn ON Windows Mobile Hotspot (or connect PS5 via LAN cable).\n" +
                                    "  3) Open ncpa.cpl -> right-click pnifox/WinTUN adapter -> Properties -> Sharing -> check 'Allow other network users to connect' -> select the Hotspot/Ethernet adapter.\n" +
                                    "  4) Connect PS5 to the laptop Hotspot — all online matches & voice chat route through VPN automatically.\n\n" +
                                    "• Method 2 — Quick LAN Proxy (PSN Login, Store & Downloads):\n" +
                                    "  Enable 'Allow LAN' in Settings, then on PS5 go to Network -> Advanced -> Proxy Server -> Use and enter this PC's LAN IP & HTTP port (TCP-only; not for UDP matches).\n\n" +
                                    "• Method 3 — Sanctioned-Only Games & Non-Gaming Downloads:\n" +
                                    "  Set an Anti-Sanction DNS (Electro/Radar/Shecan/403) directly in PS5 Manual DNS for zero ping overhead. (Note: DNS mode bypasses sanctions only, not DPI-blocked apps like Telegram.)",
                                "• روش ۱ — بهترین روش برای خودِ مچ آنلاین (TCP + UDP کامل و NAT Type 2) با لپ‌تاپ ویندوز:\n" +
                                    "  ۱) pnifox را در حالت WinTUN با یک اتصال دارای UDP (سرور شخصی VLESS/WG یا Aether WARP) وصل کنید.\n" +
                                    "  ۲) Mobile Hotspot ویندوز را روشن کنید (یا PS5 را با کابل شبکه وصل کنید).\n" +
                                    "  ۳) در ویندوز ncpa.cpl را باز کنید -> روی کارت شبکه WinTUN کلیک راست -> Properties -> تب Sharing -> تیک Allow other network users to connect را بزنید و کارت Hotspot/LAN را انتخاب کنید.\n" +
                                    "  ۴) PS5 را به هات‌اسپات لپ‌تاپ وصل کنید؛ کل بازی آنلاین و ویس‌چت خودکار از VPN رد می‌شود.\n\n" +
                                    "• روش ۲ — سریع‌ترین روش با پراکسی LAN (مخصوص PSN، استور و دانلود بازی):\n" +
                                    "  در تنظیمات گزینه Allow LAN را روشن کنید و در PS5 (بخش Proxy Server) آی‌پی شبکه همین سیستم و پورت HTTP را وارد کنید (فقط TCP است و مچ‌های UDP را رد نمی‌کند).\n\n" +
                                    "• روش ۳ — بازی‌های فقط تحریمی و استفاده‌های غیرگیمینگ:\n" +
                                    "  اگر بازی یا استور فقط تحریم است، یکی از DNSهای ضدتحریم بالا را مستقیم در DNS دستی PS5 بگذارید. (نکته: حالت DNS فیلترشکن کامل نیست و فقط تحریم‌ها را با کمترین پینگ رد می‌کند.)",
                            )
                        } else {
                            dtr(
                                "• Method 1 — Best for Online Matches (Full TCP + UDP & NAT Type 2) via Linux Hotspot / Ethernet:\n" +
                                    "  1) Connect pnifox in Linux TUN mode using a UDP-capable server (Personal VLESS/WG or Aether WARP).\n" +
                                    "  2) Enable Wi-Fi Hotspot (or share Ethernet in NetworkManager: IPv4 -> Shared to other computers).\n" +
                                    "  3) Connect PS5 to the shared hotspot/LAN — traffic routes through the active TUN interface automatically.\n\n" +
                                    "• Method 2 — Quick LAN Proxy (PSN Login, Store & Downloads):\n" +
                                    "  Enable 'Allow LAN' in Settings, then on PS5 go to Network -> Advanced -> Proxy Server -> Use and enter this PC's LAN IP & HTTP port (TCP-only; not for UDP matches).\n\n" +
                                    "• Method 3 — Sanctioned-Only Games & Non-Gaming Downloads:\n" +
                                    "  Set an Anti-Sanction DNS (Electro/Radar/Shecan/403) directly in PS5 Manual DNS for zero ping overhead. (Note: DNS mode bypasses sanctions only, not DPI-blocked apps like Telegram.)",
                                "• روش ۱ — بهترین روش برای خودِ مچ آنلاین (TCP + UDP کامل و NAT Type 2) با هات‌اسپات/کابل لینوکس:\n" +
                                    "  ۱) pnifox را در حالت Linux TUN با یک اتصال دارای UDP (سرور شخصی VLESS/WG یا Aether WARP) وصل کنید.\n" +
                                    "  ۲) هات‌اسپات وای‌فای را روشن کنید یا در NetworkManager گزینه Shared to other computers را برای کابل شبکه فعال کنید.\n" +
                                    "  ۳) PS5 را به هات‌اسپات/شبکه وصل کنید؛ کل بازی آنلاین و ویس‌چت از تونل TUN رد می‌شود.\n\n" +
                                    "• روش ۲ — سریع‌ترین روش با پراکسی LAN (مخصوص PSN، استور و دانلود بازی):\n" +
                                    "  در تنظیمات گزینه Allow LAN را روشن کنید و در PS5 (بخش Proxy Server) آی‌پی شبکه همین سیستم و پورت HTTP را وارد کنید (فقط TCP است و مچ‌های UDP را رد نمی‌کند).\n\n" +
                                    "• روش ۳ — بازی‌های فقط تحریمی و استفاده‌های غیرگیمینگ:\n" +
                                    "  اگر بازی یا استور فقط تحریم است، یکی از DNSهای ضدتحریم بالا را مستقیم در DNS دستی PS5 بگذارید. (نکته: حالت DNS فیلترشکن کامل نیست و فقط تحریم‌ها را با کمترین پینگ رد می‌کند.)",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScenarioPresetsDesktopCard(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    var showGuideDialog by remember { mutableStateOf(false) }
    val selectedProfile = PnifoxScenarioCatalog.scenarios.firstOrNull { it.id == state.persisted.selectedScenarioId }
        ?: PnifoxScenarioCatalog.scenarios.first()

    DesktopCard(padding = 12.dp) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DesktopDropdownButton(
                label = dtr("Use Case", "کاربری آماده"),
                selectedText = if (isFa) selectedProfile.id.titleFa else selectedProfile.id.titleEn,
                options = PnifoxScenarioCatalog.scenarios,
                selectedItem = selectedProfile,
                optionLabel = { p -> if (isFa) p.id.titleFa else p.id.titleEn },
                onSelect = { p -> holder.applyScenario(p, autoConnect = false) },
                icon = Icons.Rounded.Tune,
            )
            Button(
                onClick = { holder.applyScenario(selectedProfile, autoConnect = true) },
                shape = RoundedCornerShape(10.dp),
            ) {
                Icon(Icons.Rounded.Bolt, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(dtr("Connect", "اتصال سریع"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
                onClick = { showGuideDialog = true },
                shape = RoundedCornerShape(10.dp),
            ) {
                Icon(Icons.Rounded.Info, null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(dtr("Guide", "توضیحات"), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (isFa) selectedProfile.subtitleFa else selectedProfile.subtitleEn,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = if (isFa) selectedProfile.tradeOffFa else selectedProfile.tradeOffEn,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showGuideDialog) {
        AlertDialog(
            onDismissRequest = { showGuideDialog = false },
            title = {
                Text(
                    dtr("Use Cases & Protocols Guide", "توضیحات روش‌های اتصال و کاربری‌ها"),
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                DesktopScrollableColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        dtr("Scenarios", "حالت‌های کاربری"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    PnifoxScenarioCatalog.scenarios.forEach { profile ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (isFa) profile.id.titleFa else profile.id.titleEn,
                                        fontWeight = FontWeight.Bold,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DesktopBadgePill(if (isFa) profile.badgeFa else profile.badgeEn)
                                }
                                Text(if (isFa) profile.explanationFa else profile.explanationEn, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = if (isFa) profile.tradeOffFa else profile.tradeOffEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text(
                        dtr("Connection Protocols", "مقایسه پروتکل‌ها"),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    ProtocolExplainerCatalog.items.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(if (isFa) item.nameFa else item.nameEn, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    DesktopBadgePill(item.badge)
                                }
                                Text(if (isFa) item.summaryFa else item.summaryEn, style = MaterialTheme.typography.bodySmall)
                                Text(
                                    text = if (isFa) "کاربرد: ${item.bestForFa}" else "Best for: ${item.bestForEn}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showGuideDialog = false }) {
                    Text(dtr("Close", "بستن"))
                }
            },
        )
    }
}

@Composable
private fun DesktopGamePingRow(
    g: ir.pnifox.core.vpn.GameLivePingResult,
    isFa: Boolean,
) {
    val metricColor = when {
        g.sanctionBlocked || g.latencyMs == null || g.lossPct > 0 -> MaterialTheme.colorScheme.error
        g.isGoodForGaming -> Color(0xFF10B981)
        else -> Color(0xFFF59E0B)
    }
    val jitterStr = g.jitterMs?.let { " ±${it}ms" } ?: ""
    val rightText = when {
        g.latencyMs != null -> "${g.latencyMs}ms$jitterStr • Loss ${g.lossPct}%"
        g.sanctionBlocked -> if (isFa) "مسدود/جعل" else "Blocked"
        else -> if (isFa) "غیرقابل دسترس" else "Unreachable"
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(g.game.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    text = "${g.game.genre} • ${g.routeLabel} • ${g.methodLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val note = if (isFa) g.statusNoteFa else g.statusNoteEn
                if (note.isNotBlank()) {
                    Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = metricColor,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = rightText,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
                fontWeight = FontWeight.Bold,
                color = metricColor,
                textAlign = TextAlign.End,
                maxLines = 2,
            )
        }
    }
}
