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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.vpn.PnifoxCoreControlClient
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
fun PnifoxCoreDesktopTab(state: DesktopUiState, holder: DesktopStateHolder) {
    val app = state.persisted.appSettings
    val isConnected = state.tunnelState is TunnelState.Connected &&
        state.tunnelState.section == ActiveSectionEngine.PNIFOX_CORE
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        state.tunnelState.section == ActiveSectionEngine.PNIFOX_CORE
    val coreReady = state.binaries.firstOrNull { it.name.startsWith("pnifox-core") }?.available == true
    val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY &&
        !state.persisted.tunPromptDismissed

    val isWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(isConnected, isWindowFocused) {
        if (isConnected && isWindowFocused) {
            holder.refreshPnifoxCoreStatus()
            kotlinx.coroutines.delay(7_000L)
            while (true) {
                holder.refreshPnifoxCoreStatus()
                kotlinx.coroutines.delay(45_000L)
            }
        }
    }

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
                            section = ActiveSectionEngine.PNIFOX_CORE,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.PNIFOX_CORE) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.PNIFOX_CORE) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                            onRecoveryAction = holder::applyRecoveryAction,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            DesktopBadgePill(dtr("pnifox-core v1.0.1 • Turbo 3-Lane", "هسته اختصاصی pnifox-core v1.0.1 • توربو ۳-مسیره"))
                            DesktopBadgePill(
                                text = if (coreReady) dtr("Binary Ready", "هسته آماده است") else dtr("Binary Missing", "فایل هسته موجود نیست"),
                                containerColor = if (coreReady) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.errorContainer,
                                contentColor = if (coreReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.PNIFOX_CORE) },
                    )
                }
            }
        }

        // 1B. One-Tap Service Exit Switcher (Authenticated Local Control API)
        if (isConnected) {
            item {
                DesktopCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Column {
                                Text(
                                    text = dtr("Service Exit Switcher", "سوییچ سریع خروجی سرویس‌ها"),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = dtr(
                                        "Service blocked or slow? Click Next Exit to pin another exit for 2 hours",
                                        "سرویسی باز نشد؟ با یک کلیک به خروجی بعدی سوییچ کن (۲ ساعت)",
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        IconButton(
                            onClick = { holder.refreshPnifoxCoreStatus() },
                            enabled = !state.pnifoxCoreStatusBusy,
                        ) {
                            if (state.pnifoxCoreStatusBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Refresh, contentDescription = dtr("Refresh", "بروزرسانی"))
                            }
                        }
                    }

                    val snap = state.pnifoxCoreStatus
                    if (snap != null) {
                        if (snap.exits.isNotEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                snap.exits.forEach { ex ->
                                    val isReady = ex.state.equals("READY", ignoreCase = true)
                                    val locPart = if (ex.loc.isNotBlank()) " • ${ex.loc}" else ""
                                    DesktopBadgePill(
                                        text = "${PnifoxCoreControlClient.exitDisplayName(ex.name)}: ${ex.state}$locPart",
                                        containerColor = if (isReady) {
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant
                                        },
                                        contentColor = if (isReady) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    )
                                }
                            }
                        }
                        if (state.pnifoxCoreOverrideFeedback.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = state.pnifoxCoreOverrideFeedback,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        snap.services.forEachIndexed { idx, svc ->
                            if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))
                            val isPinned = !svc.pinnedExit.isNullOrBlank() && svc.pinRemainingSec > 0L
                            val remMin = ((svc.pinRemainingSec + 59L) / 60L).coerceAtLeast(1L)
                            val canSwitch = svc.preferExits.size > 1 && svc.probeType != "none"
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                    Text(
                                        text = dtr(
                                            PnifoxCoreControlClient.serviceDisplayName(svc.id, persian = false),
                                            PnifoxCoreControlClient.serviceDisplayName(svc.id, persian = true),
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = buildString {
                                            append(dtr("Exit: ", "خروجی: "))
                                            append(PnifoxCoreControlClient.exitDisplayName(svc.currentExit))
                                            if (isPinned) {
                                                append(dtr(" • Pinned (${remMin}m)", " • قفل موقت ($remMin دقیقه)"))
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                if (canSwitch) {
                                    OutlinedButton(
                                        onClick = { holder.switchPnifoxServiceNextExit(svc.id) },
                                        enabled = !state.pnifoxCoreStatusBusy,
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        Icon(Icons.Rounded.SwapHoriz, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text(dtr("Next Exit", "خروجی بعدی"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text(
                                            text = dtr("Locked", "قفل امن"),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (state.pnifoxCoreStatusError.isNotBlank()) {
                                state.pnifoxCoreStatusError
                            } else {
                                dtr(
                                    "Click Refresh to inspect active service exits.",
                                    "برای مشاهده وضعیت خروجی سرویس‌ها دکمه بروزرسانی را بزنید.",
                                )
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (state.pnifoxCoreStatusError.isNotBlank()) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    if (snap != null && state.pnifoxCoreStatusError.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = state.pnifoxCoreStatusError,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        // 2. Live Auto-Pilot & ALPN h2 Edge Scanner
        item {
            DesktopCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Speed, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(
                        text = dtr("Live ISP DPI Auto-Pilot & Edge Scanner", "تست زنده DPI اپراتور و اسکنر اختصاصی ALPN h2"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val autopilotBusy = state.pnifoxCoreDiagBusy && state.pnifoxCoreDiagKind != "scan"
                    val scanBusy = state.pnifoxCoreDiagBusy && state.pnifoxCoreDiagKind == "scan"
                    Button(
                        onClick = { holder.runPnifoxCoreAutopilot() },
                        enabled = !state.pnifoxCoreDiagBusy && coreReady,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        if (autopilotBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.Shield, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(dtr("Run Auto-Pilot (3s)", "تست هوشمند DPI (۳ ثانیه)"))
                    }
                    OutlinedButton(
                        onClick = { holder.runPnifoxCoreScan() },
                        enabled = !state.pnifoxCoreDiagBusy && coreReady,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        if (scanBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                        } else {
                            Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(dtr("ALPN h2 Edge Scan", "اسکن سریع کلودفلر (ALPN h2)"))
                    }
                }
                if (state.pnifoxCoreDiagOutput.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = state.pnifoxCoreDiagOutput,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(10.dp),
                        )
                    }
                }
            }
        }

        // 3. Anti-DPI & Pre-Freeze Settings
        item {
            DesktopCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(
                        text = dtr("Anti-DPI & Pre-Freeze Rotation Settings", "تنظیمات ضد-DPI و چرخش ضد‌فریز"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(dtr("Turbo 3-Lane (Max Speed + Clean Foreign IP)", "حالت توربو ۳-مسیره (پرسرعت‌ترین + بازگشایی سایت‌های حساس به IP)"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(
                            dtr("Iran Direct (1ms) • YouTube/Downloads via Fast MASQUE • ChatGPT/Gemini/Spotify/Steam/Binance via Opera VPN (EU/AM/AS) + Psiphon fallback", "سایت ایرانی مستقیم (۱ms) • یوتیوب/دانلود با سرعت کامل MASQUE • ChatGPT/Gemini/Spotify/Steam/Binance با Opera VPN (EU/AM/AS) + فالبک Psiphon"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = app.pnifoxCoreTurboDualExit,
                        onCheckedChange = { checked -> holder.updateApp { it.copy(pnifoxCoreTurboDualExit = checked) } },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(dtr("Global Foreign IP (All Sites)", "آی‌پی خارجی برای همه سایت‌ها"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(
                            dtr("Forces a clean non-Iran foreign IP on EVERY site (browserleaks, ChatGPT, Gemini, Spotify, Steam, etc.)", "روی تمام سایت‌ها (از جمله browserleaks، ChatGPT، Gemini، Spotify و...) آی‌پی کشور خارجی می‌اندازد"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = app.pnifoxCoreGlobalForeignIp,
                        onCheckedChange = { checked -> holder.updateApp { it.copy(pnifoxCoreGlobalForeignIp = checked) } },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = dtr("Clean Foreign-IP Engine", "موتور آی‌پی خارجی"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = dtr(
                        "Auto uses Opera VPN for domains + Psiphon for raw IPs & backup; or lock strictly to Psiphon or Opera VPN.",
                        "در حالت خودکار بهترین مسیر خارجی (اپرا و سایفون) هوشمند انتخاب می‌شود؛ یا می‌توانید یکی را ثابت کنید.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        "AUTO" to dtr("Auto (Opera + Psiphon)", "خودکار (اپرا + سایفون)"),
                        "PSIPHON" to dtr("Psiphon Only", "فقط سایفون"),
                        "OPERA" to dtr("Opera VPN Only", "فقط اپرا"),
                        "NONE" to dtr("No Chain (Direct MASQUE)", "بدون زنجیره (فقط MASQUE)"),
                    ).forEach { (engineCode, label) ->
                        FilterChip(
                            selected = app.pnifoxCoreCleanExitEngine.equals(engineCode, ignoreCase = true),
                            onClick = { holder.updateApp { it.copy(pnifoxCoreCleanExitEngine = engineCode) } },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                val isNoChain = app.pnifoxCoreCleanExitEngine.equals("NONE", ignoreCase = true)
                if (isNoChain) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = dtr(
                            "Direct Native MASQUE mode: Opera VPN and Psiphon are completely disabled (zero chaining, lowest latency & battery use).",
                            "حالت مستقیم بدون زنجیره: اپرا و سایفون کاملاً خاموش‌اند و کل ترافیک مستقیم از تونل Native MASQUE عبور می‌کند (کمترین پینگ و مصرف باتری).",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = dtr("Foreign Exit Country", "کشور آی‌پی خارجی"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = dtr(
                        "Opera VPN uses 3 official regions (EU / AM / AS) auto-matched to your selection; Psiphon fallback uses the exact country.",
                        "کشور دلخواه را انتخاب کنید. اپرا نزدیک‌ترین منطقه (اروپا، آمریکا یا آسیا) و سایفون دقیقاً همان کشور را می‌دهد.",
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(6.dp))
                val isOperaOnly = app.pnifoxCoreCleanExitEngine.equals("OPERA", ignoreCase = true)
                if (isOperaOnly) {
                    Text(
                        text = dtr(
                            "Opera VPN supports 3 regions (Europe/Sweden, Americas/US, Asia/Singapore). Switch engine to Auto or Psiphon Only for exact countries like Germany or France.",
                            "موتور اپرا فقط ۳ منطقه (اروپا/سوئد، آمریکا، آسیا/سنگاپور) دارد. برای انتخاب کشور دقیق مثل آلمان، فرانسه یا انگلیس، موتور را روی «خودکار» یا «فقط سایفون» بگذارید.",
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                }
                val regionItems = if (isOperaOnly) {
                    listOf(
                        Triple("SE", "EU", dtr("Europe (Sweden/EU)", "اروپا (سوئد / EU)")),
                        Triple("US", "US", dtr("Americas (US)", "آمریکا (AM)")),
                        Triple("SG", "SG", dtr("Asia (Singapore)", "آسیا — سنگاپور (AS)")),
                    )
                } else {
                    listOf(
                        Triple("AUTO", "AUTO", dtr("Auto", "خودکار")),
                        Triple("DE", "DE", dtr("Germany", "آلمان")),
                        Triple("NL", "NL", dtr("Netherlands", "هلند")),
                        Triple("US", "US", dtr("United States", "آمریکا")),
                        Triple("CA", "CA", dtr("Canada", "کانادا")),
                        Triple("GB", "GB", dtr("UK", "انگلیس")),
                        Triple("FR", "FR", dtr("France", "فرانسه")),
                        Triple("FI", "FI", dtr("Finland", "فنلاند")),
                        Triple("JP", "JP", dtr("Japan", "ژاپن")),
                        Triple("SG", "SG", dtr("Singapore", "سنگاپور")),
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    regionItems.forEach { (flagCode, code, label) ->
                        val currentCc = app.pnifoxCoreExitCountry.uppercase()
                        val isSelected = if (isOperaOnly) {
                            when (code) {
                                "EU" -> currentCc in setOf("", "AUTO", "EU", "SE", "DE", "NL", "FR", "GB", "FI")
                                "US" -> currentCc in setOf("US", "CA")
                                "SG" -> currentCc in setOf("SG", "JP")
                                else -> currentCc == code
                            }
                        } else {
                            currentCc == code
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = { holder.updateApp { it.copy(pnifoxCoreExitCountry = code) } },
                            leadingIcon = {
                                ir.pnifox.desktop.ui.DesktopCountryFlag(
                                    locationOrCode = flagCode,
                                    width = 20.dp,
                                    height = 14.dp,
                                )
                            },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(dtr("Auto-Pilot DPI on Connect", "تنظیم خودکار عبور از فیلترینگ"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            dtr("Fingerprints ISP in 3 seconds and automatically tunes fragmentation", "در ۳ ثانیه بهترین روش اتصال را برای اینترنت شما به‌طور خودکار انتخاب می‌کند."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = app.pnifoxCoreAutoPilot,
                        onCheckedChange = { checked -> holder.updateApp { it.copy(pnifoxCoreAutoPilot = checked) } },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(dtr("Multi-Record TLS ClientHello Split", "شکست چندرکوردی TLS ClientHello"), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            dtr("Splits ClientHello across valid RFC TLS records to defeat SNI DPI", "پکت ClientHello را به چند رکورد استاندارد TLS می‌شکند تا فیلتر SNI دور زده شود"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = app.pnifoxCoreTlsRecordSplit,
                        onCheckedChange = { checked -> holder.updateApp { it.copy(pnifoxCoreTlsRecordSplit = checked) } },
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Text(
                    text = dtr("Pre-Freeze Connection Pool TTL", "بازه چرخش پیش‌دستانه استخر اتصال (Pre-Freeze TTL)"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(6 to "6s", 9 to "9s", 12 to "12s", 0 to dtr("Off", "خاموش")).forEach { (sec, label) ->
                        FilterChip(
                            selected = app.pnifoxCorePrewarmTtlSec == sec,
                            onClick = { holder.updateApp { it.copy(pnifoxCorePrewarmTtlSec = sec) } },
                            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            leadingIcon = if (app.pnifoxCorePrewarmTtlSec == sec) {
                                { Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.size(16.dp)) }
                            } else null,
                        )
                    }
                }
            }
        }
    }
}
