package ir.pnifox.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.SystemUpdate
import ir.pnifox.desktop.ui.DesktopSpatialTokens
import ir.pnifox.desktop.ui.DesktopThemedBackground
import ir.pnifox.desktop.ui.LocalDesktopDarkMode
import ir.pnifox.desktop.ui.LocalDesktopPalette
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.TunnelState
import ir.pnifox.desktop.core.WindowsPrivilegeHelper
import ir.pnifox.desktop.core.WindowsSecurityHelper
import ir.pnifox.desktop.model.DesktopTab
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.ui.DesktopBadgePill
import ir.pnifox.desktop.ui.DesktopCard
import ir.pnifox.desktop.ui.DesktopScrollableColumn
import ir.pnifox.desktop.ui.DesktopScrollableLazyColumn
import ir.pnifox.desktop.ui.DesktopStateHolder
import ir.pnifox.desktop.ui.DesktopTelemetryBar
import ir.pnifox.desktop.ui.DesktopWindowResizeHandles
import ir.pnifox.desktop.ui.DesktopWindowTitleBar
import ir.pnifox.desktop.ui.syncWindowMaximizedBounds
import ir.pnifox.desktop.ui.PnifoxDesktopTheme
import ir.pnifox.desktop.ui.dtr
import ir.pnifox.desktop.ui.tabs.AetherDesktopTab
import ir.pnifox.desktop.ui.tabs.DnsDesktopTab
import ir.pnifox.desktop.ui.tabs.GamingDesktopTab
import ir.pnifox.desktop.ui.tabs.FirefoxVpnDesktopTab
import ir.pnifox.desktop.ui.tabs.PnifoxCoreDesktopTab
import ir.pnifox.desktop.ui.tabs.OpenRungDesktopTab
import ir.pnifox.desktop.ui.tabs.ProtonDesktopTab
import ir.pnifox.desktop.ui.tabs.TunnelBearDesktopTab
import ir.pnifox.desktop.ui.tabs.MhrDesktopTab
import ir.pnifox.desktop.ui.tabs.ScannerDesktopTab
import ir.pnifox.desktop.ui.tabs.ServersDesktopTab
import ir.pnifox.desktop.ui.tabs.SettingsDesktopTab

fun main(args: Array<String>) {
    if (WindowsPrivilegeHelper.isWindows() &&
        WindowsPrivilegeHelper.isPackagedExe() &&
        !args.contains("--no-auto-elevate") &&
        !args.contains("--elevated-attempt") &&
        !WindowsPrivilegeHelper.isAdministrator()
    ) {
        val elevated = WindowsPrivilegeHelper.relaunchAsAdministrator(
            extraArgs = listOf("--elevated-attempt"),
            waitForUacDecision = true,
        )
        if (elevated.isSuccess) {
            kotlin.system.exitProcess(0)
        }
    }
    application {
    // Acquire single-instance lock BEFORE constructing DesktopStateHolder()/WindowsVpnController(),
    // so a second launch never wipes live temp configs or resets the active instance's system proxy.
    val instanceLock = remember {
        val defaultDir = ir.pnifox.desktop.storage.WindowsStore.defaultDataDir()
        var lock = WindowsSecurityHelper.acquireSingleInstanceLock(defaultDir)
        val isElevatedHandoff = args.contains("--elevated-attempt") ||
            !System.getenv("PNIFOX_ELEVATED_READY_FILE").isNullOrBlank()
        if (lock == null && isElevatedHandoff) {
            repeat(20) {
                if (lock != null) return@repeat
                Thread.sleep(120L)
                lock = WindowsSecurityHelper.acquireSingleInstanceLock(defaultDir)
            }
        }
        if (lock != null) {
            // Signal parent only AFTER acquiring the single-instance lock so handoff never leaves zero instances.
            System.getenv("PNIFOX_ELEVATED_READY_FILE")?.takeIf { it.isNotBlank() }?.let { markerPath ->
                runCatching { java.io.File(markerPath).writeText("ready", Charsets.UTF_8) }
            }
        }
        lock
    }
    if (instanceLock == null) {
        Window(
            onCloseRequest = { exitApplication() },
            title = "pnifox — Already Running",
            state = rememberWindowState(width = 420.dp, height = 210.dp),
        ) {
            AlertDialog(
                onDismissRequest = { exitApplication() },
                title = { Text("pnifox is already running") },
                text = { Text("Another pnifox window is already open (check the system tray near the clock).") },
                confirmButton = { Button(onClick = { exitApplication() }) { Text("OK") } },
            )
        }
        return@application
    }

    val holder = remember { DesktopStateHolder() }
    val state by holder.uiState.collectAsState()
    var windowVisible by remember { mutableStateOf(true) }
    val mainWindowState = rememberWindowState(width = 1120.dp, height = 760.dp)
    var restoreRequestTick by remember { mutableStateOf(0) }
    val restoreMainWindow = {
        windowVisible = true
        mainWindowState.isMinimized = false
        restoreRequestTick++
    }

    val logoPainter = remember {
        val stream = DesktopStateHolder::class.java.classLoader.getResourceAsStream("pnifox_logo.png")
        stream?.use { BitmapPainter(loadImageBitmap(it)) }
    }
    val trayPainters = remember { buildTrayStatusPainters() }
    val activeTrayIcon = when (state.tunnelState) {
        is TunnelState.Connected -> trayPainters.connected ?: logoPainter
        is TunnelState.Connecting -> trayPainters.connecting ?: logoPainter
        is TunnelState.Disconnected, is TunnelState.Error -> trayPainters.disconnected ?: logoPainter
    }

    val isTunnelActive = state.tunnelState is TunnelState.Connected || state.tunnelState is TunnelState.Connecting
    val isTrayAvailable = remember { runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false) }

    if (isTrayAvailable && activeTrayIcon != null) {
        Tray(
            icon = activeTrayIcon,
            tooltip = when (state.tunnelState) {
                is TunnelState.Connected -> "pnifox • Connected ✓"
                is TunnelState.Connecting -> "pnifox • Connecting..."
                else -> "pnifox • Disconnected ✕"
            },
            onAction = { restoreMainWindow() },
            menu = {
                Item(
                    text = if (windowVisible && !mainWindowState.isMinimized) "Minimize Window" else "Show pnifox",
                    onClick = {
                        if (windowVisible && !mainWindowState.isMinimized) {
                            mainWindowState.isMinimized = true
                        } else {
                            restoreMainWindow()
                        }
                    },
                )
                Item(
                    text = if (isTunnelActive) "Disconnect" else "Connect",
                    onClick = { holder.toggleConnect(state.persisted.appSettings.activeSection) },
                )
                Separator()
                Item(
                    text = "Exit",
                    onClick = {
                        windowVisible = false
                        Thread {
                            runCatching { holder.controller.disconnect() }
                            exitApplication()
                        }.apply { isDaemon = true; start() }
                    },
                )
            },
        )
    }

    val requestAppClose: () -> Unit = {
        if (isTunnelActive && isTrayAvailable) {
            // Minimize cleanly so both Taskbar icon click and System Tray restore pnifox without a dead ghost window
            mainWindowState.isMinimized = true
        } else {
            windowVisible = false
            Thread {
                runCatching { holder.controller.disconnect() }
                exitApplication()
            }.apply { isDaemon = true; start() }
        }
    }

    Window(
        visible = windowVisible,
        onCloseRequest = requestAppClose,
        title = if (WindowsPrivilegeHelper.isWindows()) "pnifox — Windows VPN & Anti-Sanction Client" else "pnifox — Linux VPN & Anti-Sanction Client",
        icon = logoPainter,
        state = mainWindowState,
        undecorated = true,
        transparent = true,
        onPreviewKeyEvent = { keyEvent ->
            if (keyEvent.type == KeyEventType.KeyDown) {
                when (keyEvent.key) {
                    Key.F11 -> {
                        mainWindowState.placement = if (mainWindowState.placement == WindowPlacement.Fullscreen) {
                            WindowPlacement.Floating
                        } else {
                            WindowPlacement.Fullscreen
                        }
                        true
                    }
                    Key.Escape -> {
                        if (mainWindowState.placement == WindowPlacement.Fullscreen) {
                            mainWindowState.placement = WindowPlacement.Floating
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            } else {
                false
            }
        },
    ) {
        LaunchedEffect(Unit) {
            window.minimumSize = java.awt.Dimension(1100, 720)
            syncWindowMaximizedBounds(window)
        }
        val toggleMaximize: () -> Unit = {
            if (mainWindowState.placement == WindowPlacement.Floating) {
                syncWindowMaximizedBounds(window)
                mainWindowState.placement = WindowPlacement.Maximized
            } else {
                mainWindowState.placement = WindowPlacement.Floating
            }
        }
        LaunchedEffect(restoreRequestTick) {
            if (restoreRequestTick > 0) {
                window.isVisible = true
                window.extendedState = window.extendedState and java.awt.Frame.ICONIFIED.inv()
                window.toFront()
                window.requestFocus()
            }
        }
        val app = state.persisted.appSettings
        val clipboard = LocalClipboardManager.current

        PnifoxDesktopTheme(
            language = app.language,
            themeMode = app.themeMode,
            accent = app.accentColor,
            themePalette = app.themePalette,
        ) {
            val activePalette = LocalDesktopPalette.current
            val isFloatingWindow = mainWindowState.placement == WindowPlacement.Floating
            val windowShape = if (isFloatingWindow) RoundedCornerShape(16.dp) else RectangleShape
            DesktopThemedBackground(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(windowShape),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                Column(modifier = Modifier.fillMaxSize()) {
                    DesktopWindowTitleBar(
                        appVersion = state.appVersion,
                        tunnelState = state.tunnelState,
                        logoPainter = logoPainter,
                        windowState = mainWindowState,
                        onMinimize = { mainWindowState.isMinimized = true },
                        onToggleMaximize = toggleMaximize,
                        onClose = requestAppClose,
                    )
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    // Futuristic Spatial Left Navigation Rail
                    Surface(
                        modifier = Modifier.width(236.dp).fillMaxHeight(),
                        color = activePalette.drawerBg,
                        border = BorderStroke(1.dp, activePalette.cardBorder.copy(alpha = 0.72f)),
                    ) {
                        DesktopScrollableColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, top = 14.dp, end = 16.dp, bottom = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                                if (logoPainter != null) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                        border = BorderStroke(1.2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Image(
                                            painter = logoPainter,
                                            contentDescription = "pnifox",
                                            modifier = Modifier.fillMaxSize().clip(CircleShape),
                                        )
                                    }
                                    Spacer(Modifier.width(10.dp))
                                }
                                Column {
                                    Text("pnifox", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text("v${state.appVersion} Spatial OS", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                }
                            }

                            val tabs = listOf(
                                DesktopTab.AETHER to Icons.Rounded.Bolt,
                                DesktopTab.SERVERS to Icons.Rounded.Storage,
                                DesktopTab.DNS to Icons.Rounded.Dns,
                                DesktopTab.SCANNER to Icons.Rounded.Radar,
                                DesktopTab.STATS to Icons.Rounded.BarChart,
                                DesktopTab.LOGS to Icons.Rounded.Terminal,
                                DesktopTab.SETTINGS to Icons.Rounded.Settings,
                            )
                            tabs.forEach { (tab, icon) ->
                                val selected = state.selectedTab == tab
                                val isFa = app.language == AppLanguage.PERSIAN
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else Color.Transparent,
                                    border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)) else null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { holder.selectTab(tab) },
                                ) {
                                    Row(
                                        modifier = Modifier.height(IntrinsicSize.Min).padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (selected) {
                                            Box(
                                                modifier = Modifier
                                                    .width(3.dp)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(4.dp))
                                                    .background(
                                                        Brush.verticalGradient(
                                                            listOf(
                                                                MaterialTheme.colorScheme.primary,
                                                                activePalette.iconTint,
                                                            ),
                                                        ),
                                                    ),
                                            )
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Icon(
                                            icon,
                                            contentDescription = null,
                                            tint = if (selected) MaterialTheme.colorScheme.primary else activePalette.iconTint.copy(alpha = 0.82f),
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Text(
                                            text = if (isFa) tab.labelFa else tab.labelEn,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                }
                            }

                            Spacer(Modifier.weight(1f))

                            OutlinedButton(
                                onClick = { holder.openTelegramChannel() },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = dtr("Telegram Channel", "کانال تلگرام"),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, modifier = Modifier.size(14.dp))
                            }

                            val statusColor = when (state.tunnelState) {
                                is TunnelState.Connected -> DesktopSpatialTokens.Success
                                is TunnelState.Connecting -> DesktopSpatialTokens.AccentCyan
                                is TunnelState.Error -> DesktopSpatialTokens.Error
                                TunnelState.Disconnected -> DesktopSpatialTokens.TextDisabled
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                                border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = when (state.tunnelState) {
                                                is TunnelState.Connected -> dtr("Connected", "متصل")
                                                is TunnelState.Connecting -> dtr("Connecting...", "در حال اتصال...")
                                                is TunnelState.Error -> dtr("Error", "خطا")
                                                TunnelState.Disconnected -> dtr("Disconnected", "قطع")
                                            },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = statusColor,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    val modeText = if (app.activeSection == ActiveSectionEngine.MHR && state.persisted.mhrSettings.proxyOnly) {
                                        dtr("MHR Proxy Only", "فقط پروکسی MHR")
                                    } else {
                                        state.persisted.windowsTunnelMode.displayLabel(app.language == AppLanguage.PERSIAN, WindowsPrivilegeHelper.isWindows())
                                    }
                                    Text(
                                        text = modeText,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    val portLabel = if (app.activeSection == ActiveSectionEngine.MHR) {
                                        if (state.persisted.mhrSettings.mode == ir.pnifox.core.model.MhrMode.TUNNEL && state.persisted.mhrSettings.proxyOnly) {
                                            "SOCKS5 :${state.persisted.mhrSettings.socks5Port}"
                                        } else {
                                            "HTTP :${state.persisted.mhrSettings.listenPort}  SOCKS5 :${state.persisted.mhrSettings.socks5Port}"
                                        }
                                    } else {
                                        "SOCKS5 :${state.persisted.aetherSettings.localSocksPort}  HTTP :${app.httpProxyPort}"
                                    }
                                    Text(
                                        text = portLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }

                    // Main Content + Spatial Header Strip + Telemetry + Live Log Panel
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (state.selectedTab == DesktopTab.AETHER || state.selectedTab == DesktopTab.PNIFOX_CORE || state.selectedTab == DesktopTab.GAMING || state.selectedTab == DesktopTab.MHR || state.selectedTab == DesktopTab.FIREFOX_VPN || state.selectedTab == DesktopTab.OPENRUNG || state.selectedTab == DesktopTab.PROTON || state.selectedTab == DesktopTab.TUNNELBEAR) {
                                Column(modifier = Modifier.weight(1f, fill = false)) {
                                    val topTabScroll = rememberScrollState()
                                    val topTabScope = androidx.compose.runtime.rememberCoroutineScope()
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .horizontalScroll(topTabScroll)
                                                .pointerInput(topTabScroll) {
                                                    awaitPointerEventScope {
                                                        while (true) {
                                                            val ev = awaitPointerEvent()
                                                            if (ev.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll) {
                                                                val delta = ev.changes.firstOrNull()?.scrollDelta ?: androidx.compose.ui.geometry.Offset.Zero
                                                                val movePx = (delta.y + delta.x) * 48f
                                                                if (movePx != 0f) {
                                                                    topTabScope.launch {
                                                                        topTabScroll.scrollTo((topTabScroll.value + movePx.toInt()).coerceIn(0, topTabScroll.maxValue))
                                                                    }
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                                .padding(4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            listOf(
                                                DesktopTab.AETHER to dtr("Unblock", "رفع فیلتر"),
                                                DesktopTab.PNIFOX_CORE to dtr("PNIFOX Core", "هسته PNIFOX"),
                                                DesktopTab.OPENRUNG to dtr("OpenRung", "OpenRung"),
                                                DesktopTab.FIREFOX_VPN to dtr("Firefox VPN", "فایرفاکس VPN"),
                                                DesktopTab.PROTON to dtr("Proton VPN", "پروتون VPN"),
                                                DesktopTab.TUNNELBEAR to dtr("TunnelBear", "تانل‌بیر"),
                                                DesktopTab.GAMING to dtr("Gaming", "گیمینگ"),
                                                DesktopTab.MHR to dtr("MHR Relay", "رله MHR"),
                                            ).forEach { (t, lbl) ->
                                                val sel = state.selectedTab == t
                                                Surface(
                                                    onClick = { holder.selectTab(t) },
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = if (sel) MaterialTheme.colorScheme.primary.copy(alpha = 0.24f) else Color.Transparent,
                                                    border = if (sel) BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)) else null,
                                                ) {
                                                    Text(
                                                        text = lbl,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (topTabScroll.maxValue > 0) {
                                        androidx.compose.foundation.HorizontalScrollbar(
                                            adapter = androidx.compose.foundation.rememberScrollbarAdapter(topTabScroll),
                                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, start = 10.dp, end = 10.dp),
                                            style = androidx.compose.foundation.defaultScrollbarStyle().copy(
                                                thickness = 6.dp,
                                                unhoverColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                                                hoverColor = MaterialTheme.colorScheme.primary,
                                            ),
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = if (app.language == AppLanguage.PERSIAN) state.selectedTab.labelFa else state.selectedTab.labelEn,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            val headerConnected = state.tunnelState as? TunnelState.Connected
                            val headerConnecting = state.tunnelState is TunnelState.Connecting
                            if (headerConnected != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = ir.pnifox.desktop.ui.DesktopSpatialTokens.Success.copy(alpha = 0.14f),
                                    border = BorderStroke(1.dp, ir.pnifox.desktop.ui.DesktopSpatialTokens.Success.copy(alpha = 0.45f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    ) {
                                        ir.pnifox.desktop.ui.DesktopCountryFlag(
                                            locationOrCode = headerConnected.exitLocation.ifBlank { headerConnected.activeEndpoint },
                                            width = 20.dp,
                                            height = 14.dp,
                                        )
                                        Text(
                                            text = headerConnected.exitIp ?: dtr("Protected", "متصل و امن"),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = ir.pnifox.desktop.ui.DesktopSpatialTokens.Success,
                                        )
                                    }
                                }
                            } else if (headerConnecting) {
                                ir.pnifox.desktop.ui.DesktopBadgePill(
                                    text = dtr("Connecting...", "در حال اتصال..."),
                                    containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    contentColor = MaterialTheme.colorScheme.primary,
                                )
                            } else {
                                ir.pnifox.desktop.ui.DesktopBadgePill(
                                    text = dtr("Ready", "آماده اتصال"),
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        if (!state.statusBanner.isNullOrBlank()) {
                            DesktopCard(
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                padding = 10.dp,
                                modifier = Modifier.clickable { holder.dismissBanner() },
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = state.statusBanner.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Dismiss",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f),
                                        modifier = Modifier.size(16.dp).clickable { holder.dismissBanner() },
                                    )
                                }
                            }
                        }

                        val connected = state.tunnelState as? TunnelState.Connected
                        val showTelemetryBar = (connected != null || state.tunnelState is TunnelState.Connecting) &&
                            state.selectedTab != DesktopTab.SETTINGS &&
                            state.selectedTab != DesktopTab.STATS &&
                            state.selectedTab != DesktopTab.LOGS
                        if (showTelemetryBar) {
                            DesktopTelemetryBar(
                                rxSpeedBps = state.rxSpeedBps,
                                txSpeedBps = state.txSpeedBps,
                                sessionRxBytes = state.sessionRxBytes,
                                sessionTxBytes = state.sessionTxBytes,
                                pingMs = connected?.pingMs,
                                isConnected = connected != null,
                                isTestingPing = state.isTestingPing,
                                onRetestPing = { holder.testActiveRealPing() },
                                exitIp = connected?.exitIp.orEmpty(),
                                exitLocation = connected?.exitLocation.orEmpty(),
                                networkChangeSummary = connected?.networkChangeSummary.orEmpty(),
                            )
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AnimatedContent(
                                targetState = state.selectedTab,
                                transitionSpec = {
                                    val dir = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                                    (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) { w -> dir * (w / 4) } +
                                        fadeIn(tween(200))) togetherWith
                                        (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { w -> -dir * (w / 4) } +
                                            fadeOut(tween(150)))
                                },
                                modifier = Modifier.fillMaxSize(),
                            ) { activeTab ->
                                when (activeTab) {
                                    DesktopTab.AETHER -> AetherDesktopTab(state, holder)
                                    DesktopTab.PNIFOX_CORE -> PnifoxCoreDesktopTab(state, holder)
                                    DesktopTab.GAMING -> GamingDesktopTab(state, holder)
                                    DesktopTab.SERVERS -> ServersDesktopTab(state, holder)
                                    DesktopTab.MHR -> MhrDesktopTab(state, holder)
                                    DesktopTab.FIREFOX_VPN -> FirefoxVpnDesktopTab(state, holder)
                                    DesktopTab.OPENRUNG -> OpenRungDesktopTab(state, holder)
                                    DesktopTab.PROTON -> ProtonDesktopTab(state, holder)
                                    DesktopTab.TUNNELBEAR -> TunnelBearDesktopTab(state, holder)
                                    DesktopTab.DNS -> DnsDesktopTab(state, holder)
                                    DesktopTab.SCANNER -> ScannerDesktopTab(state, holder)
                                    DesktopTab.STATS -> {
                                        var showIranRadar by remember { mutableStateOf(false) }
                                        LaunchedEffect(showIranRadar) {
                                            if (showIranRadar && state.iranRadar.lastUpdatedEpochMs == 0L && !state.iranRadar.isScanning) {
                                                holder.refreshIranRadar()
                                            }
                                        }
                                        DesktopScrollableLazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            item {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    FilterChip(
                                                        selected = !showIranRadar,
                                                        onClick = { showIranRadar = false },
                                                        label = { Text(dtr("Speed Test & Traffic", "تست سرعت و آمار")) },
                                                    )
                                                    FilterChip(
                                                        selected = showIranRadar,
                                                        onClick = { showIranRadar = true },
                                                        label = { Text(dtr("Iran Internet Radar", "رادار اینترنت ایران")) },
                                                    )
                                                }
                                            }
                                            if (showIranRadar) {
                                                item {
                                                    val radarCopiedMsg = dtr("Iran Radar report copied.", "گزارش رادار اینترنت کپی شد.")
                                                    ir.pnifox.desktop.ui.DesktopIranRadarPanel(
                                                        snap = state.iranRadar,
                                                        onRefresh = holder::refreshIranRadar,
                                                        onCopyReport = { report ->
                                                            clipboard.setText(AnnotatedString(report))
                                                            holder.setBanner(radarCopiedMsg)
                                                        },
                                                    )
                                                }
                                            } else {
                                                item {
                                                    val speedReportCopiedMsg = dtr("Speed test report copied.", "گزارش تست سرعت کپی شد.")
                                                    ir.pnifox.desktop.ui.DesktopSpeedTestCard(
                                                        snap = state.speedTest,
                                                        history = state.speedTestHistory,
                                                        onSelectMode = holder::selectSpeedTestMode,
                                                        onSelectServer = holder::selectSpeedTestServer,
                                                        onSelectHistory = holder::viewSpeedTestHistorySnapshot,
                                                        onClearHistory = holder::clearSpeedTestHistory,
                                                        onCopyReport = { report ->
                                                            clipboard.setText(AnnotatedString(report))
                                                            holder.setBanner(speedReportCopiedMsg)
                                                        },
                                                        onToggleRun = holder::startOrStopSpeedTest,
                                                    )
                                                }
                                                item {
                                                    DesktopCard {
                                                        Text(dtr("Session & Lifetime Traffic", "نمودار و آمار مصرف"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                                        Spacer(Modifier.height(10.dp))
                                                        Text(dtr("Session Download: ", "دانلود نشست فعلی: ") + ir.pnifox.core.model.TrafficFormatters.formatBytes(state.sessionRxBytes))
                                                        Text(dtr("Session Upload: ", "آپلود نشست فعلی: ") + ir.pnifox.core.model.TrafficFormatters.formatBytes(state.sessionTxBytes))
                                                        Spacer(Modifier.height(8.dp))
                                                        Text(dtr("Total Download: ", "کل دانلود ثبت‌شده: ") + ir.pnifox.core.model.TrafficFormatters.formatBytes(state.persisted.totalRxBytes + state.sessionRxBytes))
                                                        Text(dtr("Total Upload: ", "کل آپلود ثبت‌شده: ") + ir.pnifox.core.model.TrafficFormatters.formatBytes(state.persisted.totalTxBytes + state.sessionTxBytes))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    DesktopTab.LOGS -> {
                                        var logLevelFilter by remember { mutableStateOf<LogLevel?>(null) }
                                        val filteredLogs = remember(state.logs, logLevelFilter) {
                                            if (logLevelFilter == null) state.logs else state.logs.filter { it.level == logLevelFilter }
                                        }
                                        val logsCopiedMsg = dtr("Logs copied to clipboard.", "لاگ‌ها کپی شدند.")
                                        Column(
                                            modifier = Modifier.fillMaxSize(),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            @OptIn(ExperimentalLayoutApi::class)
                                            FlowRow(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                FilterChip(
                                                    selected = logLevelFilter == null,
                                                    onClick = { logLevelFilter = null },
                                                    label = { Text(dtr("All (${state.logs.size})", "همه (${state.logs.size})")) },
                                                )
                                                FilterChip(
                                                    selected = logLevelFilter == LogLevel.INFO,
                                                    onClick = { logLevelFilter = LogLevel.INFO },
                                                    label = { Text("INFO") },
                                                )
                                                FilterChip(
                                                    selected = logLevelFilter == LogLevel.WARN,
                                                    onClick = { logLevelFilter = LogLevel.WARN },
                                                    label = { Text("WARN") },
                                                )
                                                FilterChip(
                                                    selected = logLevelFilter == LogLevel.ERROR,
                                                    onClick = { logLevelFilter = LogLevel.ERROR },
                                                    label = { Text("ERROR") },
                                                )
                                                OutlinedButton(
                                                    onClick = {
                                                        clipboard.setText(AnnotatedString(holder.logs.exportPlainText()))
                                                        holder.setBanner(logsCopiedMsg)
                                                    },
                                                    shape = RoundedCornerShape(10.dp),
                                                ) {
                                                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(dtr("Copy All", "کپی همه"))
                                                }
                                                OutlinedButton(
                                                    onClick = { holder.logs.clear() },
                                                    shape = RoundedCornerShape(10.dp),
                                                ) {
                                                    Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(15.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text(dtr("Clear", "پاک کردن"))
                                                }
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = Color(0xFF0A0F18),
                                                border = BorderStroke(1.dp, activePalette.cardBorder.copy(alpha = 0.7f)),
                                                modifier = Modifier.weight(1f).fillMaxWidth(),
                                            ) {
                                                if (filteredLogs.isEmpty()) {
                                                    Box(
                                                        modifier = Modifier.fillMaxSize().padding(20.dp),
                                                        contentAlignment = Alignment.Center,
                                                    ) {
                                                        Text(
                                                            text = dtr(
                                                                "No logs yet. Connect any engine to watch live startup, scanning, and diagnostics here.",
                                                                "هنوز لاگی ثبت نشده. با زدن دکمه اتصال در هر بخش، جزئیات زنده اسکن و اتصال اینجا جمع می‌شود.",
                                                            ),
                                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                                            color = DesktopSpatialTokens.TextDisabled,
                                                        )
                                                    }
                                                } else {
                                                    DesktopScrollableLazyColumn(
                                                        modifier = Modifier.fillMaxSize().padding(12.dp),
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                    ) {
                                                        items(filteredLogs.size) { idx ->
                                                            val entry = filteredLogs[idx]
                                                            val msg = entry.message
                                                            val lineColor = when {
                                                                entry.level == LogLevel.ERROR -> DesktopSpatialTokens.Error
                                                                entry.level == LogLevel.WARN -> Color(0xFFF59E0B)
                                                                msg.contains("[+]") || msg.contains("ready on") -> DesktopSpatialTokens.Success
                                                                msg.contains("Scanning") || msg.contains("RealDelay") -> DesktopSpatialTokens.AccentCyan
                                                                else -> Color(0xFFD6DEEA)
                                                            }
                                                            Text(
                                                                text = "[${entry.timestamp}] ${entry.tag}: $msg",
                                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                                                                color = lineColor,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    DesktopTab.SETTINGS -> SettingsDesktopTab(state, holder)
                                }
                            }
                        }

                        var showUpdateChangelog by remember { mutableStateOf(false) }
                        val activeUpd = state.startupUpdateModal ?: (state.updateState as? ir.pnifox.core.model.UpdateCheckState.UpdateAvailable)?.info?.takeIf {
                            it.latestTag != app.lastDismissedUpdateTag
                        }
                        val dlState = state.updateDownloadState
                        val showMiniUpdate = activeUpd != null || dlState !is ir.pnifox.core.model.UpdateDownloadState.Idle
                        AnimatedVisibility(
                            visible = showMiniUpdate,
                            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(tween(220)),
                            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(tween(180)),
                        ) {
                            DesktopCompactUpdateDock(
                                info = activeUpd,
                                dlState = dlState,
                                onPrimaryClick = { activeUpd?.let { holder.downloadAndInstallUpdate(it) } },
                                onInfoClick = { showUpdateChangelog = true },
                                onCancelOrDismiss = {
                                    if (dlState is ir.pnifox.core.model.UpdateDownloadState.Downloading) {
                                        holder.cancelUpdateDownload()
                                    } else {
                                        holder.dismissStartupUpdate(activeUpd?.latestTag)
                                    }
                                },
                            )
                        }
                        if (showUpdateChangelog && activeUpd != null) {
                            AlertDialog(
                                onDismissRequest = { showUpdateChangelog = false },
                                title = { Text(dtr("Update Available (${activeUpd.latestTag})", "نسخه جدید منتشر شد (${activeUpd.latestTag})")) },
                                text = {
                                    DesktopScrollableColumn(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 360.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = dtr(
                                                "Installed: v${state.appVersion} -> Latest: ${activeUpd.latestTag}",
                                                "نسخه فعلی: v${state.appVersion} • نسخه جدید: ${activeUpd.latestTag}",
                                            ),
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (activeUpd.changelog.isNotBlank()) {
                                            Text(activeUpd.changelog.take(2500), style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                },
                                confirmButton = {
                                    Button(onClick = { showUpdateChangelog = false; holder.downloadAndInstallUpdate(activeUpd) }) {
                                        Text(dtr("Download & Install", "دانلود و نصب"))
                                    }
                                },
                                dismissButton = {
                                    TextButton(onClick = { showUpdateChangelog = false }) { Text(dtr("Close", "بستن")) }
                                },
                            )
                        }


                    }
                    }
                }
                if (isFloatingWindow) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .border(1.dp, activePalette.cardBorder.copy(alpha = 0.85f), windowShape),
                    )
                }
                DesktopWindowResizeHandles(windowState = mainWindowState)
            }

            // First-launch dialogs: Language -> Telegram Channel -> Update Available
            if (!app.hasSelectedLanguage) {
                AlertDialog(
                    onDismissRequest = {},
                    title = { Text("Choose Language • انتخاب زبان", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Please select your preferred app language:\nلطفاً زبان برنامه را انتخاب کنید:")
                            Button(onClick = { holder.pickFirstLaunchLanguage(AppLanguage.PERSIAN) }, modifier = Modifier.fillMaxWidth()) {
                                Text("🇮🇷  فارسی (Persian)")
                            }
                            OutlinedButton(onClick = { holder.pickFirstLaunchLanguage(AppLanguage.ENGLISH) }, modifier = Modifier.fillMaxWidth()) {
                                Text("🇺🇸  English")
                            }
                        }
                    },
                    confirmButton = {},
                )
            } else if (!app.hasPromptedTelegramJoin) {
                val url = app.telegramUrl.ifBlank { "https://t.me/otaqe_pni" }
                AlertDialog(
                    onDismissRequest = { holder.markTelegramPromptSeen() },
                    title = { Text(dtr("Join pnifox Telegram", "عضویت در کانال تلگرام pnifox"), fontWeight = FontWeight.Bold) },
                    text = {
                        Text(
                            dtr(
                                "Join $url for latest Windows, Linux & Android updates, configs, and guides.",
                                "برای دریافت آخرین آپدیت‌های ویندوز، لینوکس و اندروید و کانفیگ‌های جدید در کانال ما عضو شوید:\n$url",
                            ),
                        )
                    },
                    confirmButton = {
                        Button(onClick = {
                            holder.markTelegramPromptSeen()
                            holder.openTelegramChannel()
                        }) { Text(dtr("Join Channel", "عضویت در کانال")) }
                    },
                    dismissButton = {
                        OutlinedButton(onClick = { holder.markTelegramPromptSeen() }) {
                            Text(dtr("OK", "اوکی"))
                        }
                    },
                )
            } else if (false) {
                Unit
            }
        }
        // Seasonal Shab-e Yalda snowfall overlay (active only Dec 20 18:00 - Dec 22 23:59 Tehran time)
        ir.pnifox.desktop.ui.DesktopYaldaSnowfallOverlay()
        }
    }
    }
}

@Composable
private fun DesktopCompactUpdateDock(
    info: ir.pnifox.core.model.AppUpdateInfo?,
    dlState: ir.pnifox.core.model.UpdateDownloadState,
    onPrimaryClick: () -> Unit,
    onInfoClick: () -> Unit,
    onCancelOrDismiss: () -> Unit,
) {
    val bgBrush = when (dlState) {
        is ir.pnifox.core.model.UpdateDownloadState.ReadyToInstall -> Brush.horizontalGradient(listOf(Color(0xFF15803D), Color(0xFF16A34A)))
        is ir.pnifox.core.model.UpdateDownloadState.Error -> Brush.horizontalGradient(listOf(Color(0xFFB91C1C), Color(0xFFDC2626)))
        else -> Brush.horizontalGradient(listOf(Color(0xFF1E7ED0), Color(0xFF229ED9)))
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .clickable(enabled = dlState !is ir.pnifox.core.model.UpdateDownloadState.Downloading) { onPrimaryClick() },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (dlState is ir.pnifox.core.model.UpdateDownloadState.Downloading) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(dlState.progress.coerceIn(0.02f, 1f))
                        .background(Color.White.copy(alpha = 0.16f)),
                )
            }
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                when (dlState) {
                    is ir.pnifox.core.model.UpdateDownloadState.Downloading -> {
                        val pct = (dlState.progress * 100f).toInt().coerceIn(0, 100)
                        val doneMb = String.format(java.util.Locale.US, "%.1f", dlState.downloadedBytes / 1048576.0)
                        val totMb = if (dlState.totalBytes > 0L) String.format(java.util.Locale.US, "%.1f", dlState.totalBytes / 1048576.0) else "..."
                        Box(
                            modifier = Modifier.size(26.dp).clip(CircleShape).clickable { onCancelOrDismiss() },
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                progress = { dlState.progress.coerceIn(0.03f, 1f) },
                                color = Color.White,
                                trackColor = Color.White.copy(alpha = 0.28f),
                                strokeWidth = 2.4.dp,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.size(22.dp),
                            )
                            Icon(Icons.Rounded.Close, contentDescription = "Cancel", tint = Color.White, modifier = Modifier.size(12.dp))
                        }
                        Text(
                            text = dtr("Downloading... $pct% ($doneMb / $totMb MB)", "در حال دانلود... $pct٪ ($doneMb از $totMb MB)"),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.size(26.dp))
                    }
                    is ir.pnifox.core.model.UpdateDownloadState.ReadyToInstall -> {
                        Icon(Icons.Rounded.SystemUpdate, null, tint = Color.White, modifier = Modifier.size(17.dp))
                        Text(
                            text = dtr("Download complete • Click to install ${info?.latestTag.orEmpty()}", "دانلود کامل شد • کلیک برای نصب ${info?.latestTag.orEmpty()}"),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(17.dp).clickable { onCancelOrDismiss() })
                    }
                    is ir.pnifox.core.model.UpdateDownloadState.Error -> {
                        Text(
                            text = dtr("Update download error: ${dlState.message}", "خطا در دانلود آپدیت: ${dlState.message}"),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(17.dp).clickable { onCancelOrDismiss() })
                    }
                    ir.pnifox.core.model.UpdateDownloadState.Idle -> {
                        Icon(Icons.Rounded.Info, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(17.dp).clickable { onInfoClick() })
                        Text(
                            text = dtr(
                                "New update ${info?.latestTag.orEmpty()} available • Click to download & install",
                                "نسخه جدید ${info?.latestTag.orEmpty()} منتشر شد • کلیک برای دانلود مستقیم",
                            ),
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Icon(Icons.Rounded.Close, null, tint = Color.White.copy(alpha = 0.88f), modifier = Modifier.size(17.dp).clickable { onCancelOrDismiss() })
                    }
                }
            }
        }
    }
}


private data class TrayStatusPainters(
    val connecting: BitmapPainter?,
    val connected: BitmapPainter?,
    val disconnected: BitmapPainter?,
)

private fun buildTrayStatusPainters(): TrayStatusPainters {
    val rawBytes = DesktopStateHolder::class.java.classLoader.getResourceAsStream("pnifox_logo.png")?.use { it.readBytes() }
        ?: return TrayStatusPainters(null, null, null)
    val baseImg = runCatching { javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(rawBytes)) }.getOrNull()
        ?: return TrayStatusPainters(null, null, null)

    fun renderVariant(badgeType: Int): BitmapPainter? = runCatching {
        val sz = 64
        val canvas = java.awt.image.BufferedImage(sz, sz, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        val g = canvas.createGraphics()
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON)
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.drawImage(baseImg, 0, 0, sz, sz, null)
        if (badgeType != 0) {
            val bSize = 26
            val bx = sz - bSize - 2
            val by = sz - bSize - 2
            g.color = java.awt.Color(15, 23, 42, 240)
            g.fillOval(bx - 2, by - 2, bSize + 4, bSize + 4)
            g.color = if (badgeType > 0) java.awt.Color(16, 185, 129) else java.awt.Color(239, 68, 68)
            g.fillOval(bx, by, bSize, bSize)
            g.color = java.awt.Color.WHITE
            g.stroke = java.awt.BasicStroke(3.4f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND)
            if (badgeType > 0) {
                // Green checkmark
                g.drawLine(bx + 6, by + 13, bx + 11, by + 18)
                g.drawLine(bx + 11, by + 18, bx + 20, by + 8)
            } else {
                // Red X
                g.drawLine(bx + 7, by + 7, bx + 19, by + 19)
                g.drawLine(bx + 19, by + 7, bx + 7, by + 19)
            }
        }
        g.dispose()
        val out = java.io.ByteArrayOutputStream()
        javax.imageio.ImageIO.write(canvas, "png", out)
        BitmapPainter(loadImageBitmap(java.io.ByteArrayInputStream(out.toByteArray())))
    }.getOrNull()

    return TrayStatusPainters(
        connecting = renderVariant(0),
        connected = renderVariant(1),
        disconnected = renderVariant(-1),
    )
}
