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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.PnifoxRegionsCatalog
import ir.pnifox.core.model.TunnelState
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.ui.DesktopBadgePill
import ir.pnifox.desktop.ui.DesktopCard
import ir.pnifox.desktop.ui.DesktopConnectButton
import ir.pnifox.desktop.ui.DesktopCountryFlag
import ir.pnifox.desktop.ui.DesktopFoxEyePrivacyToggle
import ir.pnifox.desktop.ui.DesktopFoxMascot
import ir.pnifox.desktop.ui.DesktopScrollableLazyColumn
import ir.pnifox.desktop.ui.DesktopStateHolder
import ir.pnifox.desktop.ui.DesktopUiState
import ir.pnifox.desktop.ui.dtr
import ir.pnifox.desktop.ui.maskDesktopEmailForPrivacy
import java.awt.FileDialog
import java.awt.Frame
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TunnelBearDesktopTab(state: DesktopUiState, holder: DesktopStateHolder) {
    val app = state.persisted.appSettings
    val isConnected = state.tunnelState is TunnelState.Connected &&
        state.tunnelState.section == ActiveSectionEngine.TUNNELBEAR
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        state.tunnelState.section == ActiveSectionEngine.TUNNELBEAR

    val mode = when (app.tunnelBearTransportMode.trim().lowercase()) {
        "direct" -> "direct"
        "warp" -> "warp"
        else -> "openrung"
    }
    val protoOverride = when (app.tunnelBearProtocolOverride.trim().lowercase()) {
        "tcp" -> "tcp"
        "udp" -> "udp"
        else -> "auto"
    }

    val sbOvpnReady = state.binaries.firstOrNull { it.name.startsWith("pnisingbox") }?.available == true
    val warpReady = state.binaries.firstOrNull { it.name.startsWith("pnifox-core") }?.available == true
    val openRungReady = state.binaries.firstOrNull { it.name.startsWith("openrung-bridge") }?.available == true
    val xrayReady = state.binaries.firstOrNull { it.name.startsWith("xray") }?.available == true
    val coresReady = sbOvpnReady && when (mode) {
        "warp" -> warpReady
        "direct" -> true
        else -> openRungReady && xrayReady
    }
    val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY &&
        !state.persisted.tunPromptDismissed

    var emailInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var revealSavedEmail by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        holder.refreshTunnelBearState()
    }
    LaunchedEffect(state.tunnelBearEmail) {
        if (emailInput.isBlank() && state.tunnelBearEmail.isNotBlank()) {
            emailInput = state.tunnelBearEmail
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
                            section = ActiveSectionEngine.TUNNELBEAR,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.TUNNELBEAR) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.TUNNELBEAR) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val modeBadge = when (mode) {
                                "warp" -> dtr("TunnelBear • WARP → OpenVPN", "تانل‌بیر • WARP ← OpenVPN")
                                "direct" -> dtr("TunnelBear • Direct OpenVPN", "تانل‌بیر • OpenVPN مستقیم")
                                else -> dtr("TunnelBear • OpenRung → OpenVPN TCP", "تانل‌بیر • OpenRung ← OpenVPN TCP")
                            }
                            DesktopBadgePill(modeBadge)
                            DesktopBadgePill(
                                text = if (coresReady) dtr("Cores Ready", "هسته‌ها آماده") else dtr("Core Missing", "فایل هسته ناقص"),
                                containerColor = if (coresReady) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.errorContainer,
                                contentColor = if (coresReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onErrorContainer,
                            )
                            if (state.tunnelBearServers.isNotEmpty()) {
                                DesktopBadgePill(
                                    text = dtr("${state.tunnelBearServers.size} Servers", "${state.tunnelBearServers.size} سرور"),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.TUNNELBEAR) },
                    )
                }
            }
        }

        // 2. Quick Guide & Account Credentials
        item {
            DesktopCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = dtr("TunnelBear OpenVPN Account", "اکانت OpenVPN تانل‌بیر"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (state.tunnelBearHasCredentials) {
                                DesktopFoxEyePrivacyToggle(
                                    revealed = revealSavedEmail,
                                    onToggle = { revealSavedEmail = !revealSavedEmail },
                                )
                            }
                            OutlinedButton(onClick = { holder.openExternal("https://www.tunnelbear.com/account/signup") }) {
                                Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(dtr("TunnelBear Site", "سایت تانل‌بیر"))
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = dtr(
                                "First try signing up / logging in at TunnelBear without any VPN to see if it works directly; if blocked, use any working VPN (or another section in PNI Fox). Use email + password (not Google one-tap) and verify your email. Chaining Guide: If Direct OpenVPN (try TCP 443 first) doesn't connect on your ISP, switch the Bridge / Chain mode below to WARP or OpenRung.",
                                "برای ساخت اکانت و ورود در سایت تانل‌بیر، اول بدون فیلترشکن تست کنید ببینید مستقیم باز می‌شود یا نه؛ اگر فیلتر بود با هر فیلترشکن دیگری (یا بخش‌های دیگر همین برنامه) ثبت‌نام کنید. از ایمیل و رمز عبور (نه ورود مستقیم با گوگل) استفاده و ایمیل را تایید کنید. راهنمای زنجیر کردن (Chain): اگر اتصال مستقیم (اول TCP 443 را تست کنید) وصل نشد، حالت پل عبوری پایین را روی زنجیره با WARP یا OpenRung بگذارید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (state.tunnelBearHasCredentials) {
                        val shownEmail = maskDesktopEmailForPrivacy(state.tunnelBearEmail, revealed = revealSavedEmail)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Text(
                                    text = dtr("Saved account: $shownEmail", "اکانت ذخیره‌شده: $shownEmail"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            OutlinedButton(onClick = {
                                holder.clearTunnelBearCredentials()
                                emailInput = ""
                                passwordInput = ""
                                revealSavedEmail = false
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(dtr("Clear", "حذف"))
                            }
                        }
                    }

                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = { emailInput = it },
                                label = { Text(dtr("TunnelBear Email", "ایمیل تانل‌بیر")) },
                                placeholder = { Text("name@example.com") },
                                leadingIcon = { Icon(Icons.Rounded.Person, null, modifier = Modifier.size(18.dp)) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = { passwordInput = it },
                                label = { Text(dtr("Password", "رمز عبور")) },
                                leadingIcon = { Icon(Icons.Rounded.Lock, null, modifier = Modifier.size(18.dp)) },
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showPassword) dtr("Hide password", "مخفی کردن رمز") else dtr("Show password", "نمایش رمز"),
                                        )
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                holder.saveTunnelBearCredentials(emailInput, passwordInput)
                                passwordInput = ""
                            },
                            enabled = emailInput.isNotBlank() && passwordInput.isNotBlank(),
                        ) {
                            Text(
                                if (state.tunnelBearHasCredentials) {
                                    dtr("Update Credentials", "به‌روزرسانی اکانت")
                                } else {
                                    dtr("Save Credentials", "ذخیره ایمیل و رمز")
                                },
                            )
                        }
                    }
                }
            }
        }

        // 3. OpenVPN Config Bundle Card
        item {
            DesktopCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.CloudDownload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = dtr("OpenVPN Config Bundle (.zip / .ovpn)", "بسته کانفیگ OpenVPN (.zip / .ovpn)"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Text(
                        text = dtr(
                            "Download the official TunnelBear Linux OpenVPN bundle (includes mTLS PrivateKey.key) or import a local openvpn.zip / .ovpn file.",
                            "بسته رسمی OpenVPN تانل‌بیر را مستقیم دانلود کنید (شامل کلید mTLS) یا فایل محلی openvpn.zip / .ovpn را ایمپورت کنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { holder.downloadTunnelBearBundle() },
                            enabled = !state.tunnelBearBusy,
                        ) {
                            if (state.tunnelBearBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(dtr("Downloading...", "در حال دانلود..."))
                            } else {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(dtr("Download Official Bundle", "دانلود بسته رسمی تانل‌بیر"))
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                val dialog = FileDialog(null as Frame?, "Select openvpn.zip or .ovpn", FileDialog.LOAD)
                                dialog.setFilenameFilter { _, name ->
                                    name.endsWith(".zip", ignoreCase = true) || name.endsWith(".ovpn", ignoreCase = true)
                                }
                                dialog.isVisible = true
                                val dir = dialog.directory
                                val file = dialog.file
                                if (!dir.isNullOrBlank() && !file.isNullOrBlank()) {
                                    holder.importTunnelBearFile(File(dir, file))
                                }
                            },
                            enabled = !state.tunnelBearBusy,
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Import .zip / .ovpn", "ایمپورت فایل .zip / .ovpn"))
                        }
                        if (state.tunnelBearServers.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { holder.clearTunnelBearConfigs() },
                                enabled = !state.tunnelBearBusy,
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(dtr("Clear Configs", "پاک کردن کانفیگ‌ها"))
                            }
                        }
                    }
                    if (state.tunnelBearMessage.isNotBlank()) {
                        Text(
                            text = state.tunnelBearMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (state.tunnelBearError.isNotBlank()) {
                        Text(
                            text = state.tunnelBearError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        // 4. Transport & Chaining Settings Card (WARP / OpenRung / Direct)
        item {
            DesktopCard {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = dtr("Chain Bridge & OpenVPN Protocol", "چین عبوری و پروتکل OpenVPN"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    DesktopListDropdown(
                        label = dtr("Chain / Upstream Bridge (Hop 1)", "چین / پل عبوری (لایه اول)"),
                        selectedId = mode,
                        options = listOf(
                            DesktopDropdownOption(
                                id = "openrung",
                                label = "OpenRung (VLESS Reality / WSS)",
                                subtitle = dtr("Recommended in Iran • auto-uses OpenVPN TCP over OpenRung", "پیشنهادی در ایران • اتصال خودکار OpenVPN روی TCP از پل OpenRung"),
                            ),
                            DesktopDropdownOption(
                                id = "warp",
                                label = "WARP / MASQUE (UDP + TCP)",
                                subtitle = dtr("Cloudflare MASQUE H3/H2 bridge with SOCKS5 UDP + DoH pre-resolve", "پل کلودفلر MASQUE با پشتیبانی کامل UDP و پیش‌رزولو DoH"),
                            ),
                            DesktopDropdownOption(
                                id = "direct",
                                label = dtr("Direct (No Chain)", "مستقیم (بدون چین)"),
                                subtitle = dtr("Connect directly to TunnelBear with encrypted DoH pre-resolve", "اتصال مستقیم به تانل‌بیر با پیش‌رزولو رمزنگاری‌شده DoH"),
                            ),
                        ),
                        onSelect = { holder.setTunnelBearTransportMode(it) },
                    )

                    if (mode != "direct") {
                        DesktopChainBridgeSettingsCard(
                            bridgeType = mode,
                            settings = app.chainBridgeSettings,
                            onUpdate = { block -> holder.updateChainBridgeSettings(block) },
                            savedProfiles = state.persisted.profiles,
                        )
                    }

                    DesktopListDropdown(
                        label = dtr("OpenVPN Transport Protocol", "پروتکل انتقال OpenVPN"),
                        selectedId = protoOverride,
                        options = listOf(
                            DesktopDropdownOption(
                                id = "auto",
                                label = dtr("Auto (Recommended)", "خودکار (پیشنهادی)"),
                                subtitle = dtr("TCP over OpenRung; profile default (UDP) over WARP/Direct", "روی OpenRung خودکار TCP؛ روی WARP و مستقیم مطابق پروفایل (UDP)"),
                            ),
                            DesktopDropdownOption(
                                id = "tcp",
                                label = "TCP (Port 443)",
                                subtitle = dtr("Most reliable on restrictive networks & relays", "پایدارترین روی شبکه‌های محدود و رله‌ها"),
                            ),
                            DesktopDropdownOption(
                                id = "udp",
                                label = "UDP (Port 443)",
                                subtitle = dtr("Lower latency over WARP / Direct (OpenRung forces TCP)", "پینگ کمتر روی WARP و مستقیم (روی OpenRung خودکار TCP می‌شود)"),
                            ),
                        ),
                        onSelect = { holder.setTunnelBearProtocolOverride(it) },
                    )
                }
            }
        }

        // 5. Country & Server Picker Card
        if (state.tunnelBearServers.isNotEmpty()) {
            item {
                DesktopCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val isFaLang = app.language == AppLanguage.PERSIAN
                        val availableCountries = remember(state.tunnelBearServers) {
                            listOf("AUTO") + state.tunnelBearServers
                                .mapNotNull { it.countryCode.trim().uppercase().takeIf { cc -> cc.isNotBlank() } }
                                .distinct()
                                .sorted()
                        }
                        DesktopListDropdown(
                            label = dtr("Country / Exit Location", "کشور خروجی تانل‌بیر"),
                            selectedId = app.tunnelBearCountry,
                            options = availableCountries.map { cc ->
                                DesktopDropdownOption(
                                    id = cc,
                                    label = PnifoxRegionsCatalog.displayLabel(cc, isFaLang),
                                )
                            },
                            onSelect = { holder.setTunnelBearCountry(it) },
                        )

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text(dtr("Search server or country", "جستجوی سرور یا کشور")) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        val filtered = remember(state.tunnelBearServers, app.tunnelBearCountry, searchQuery) {
                            val q = searchQuery.trim().lowercase()
                            state.tunnelBearServers.filter { srv ->
                                val countryMatch = app.tunnelBearCountry.equals("AUTO", ignoreCase = true) ||
                                    app.tunnelBearCountry.isBlank() ||
                                    srv.countryCode.equals(app.tunnelBearCountry, ignoreCase = true)
                                val queryMatch = q.isBlank() ||
                                    srv.name.lowercase().contains(q) ||
                                    srv.countryCode.lowercase().contains(q) ||
                                    srv.host.lowercase().contains(q)
                                countryMatch && queryMatch
                            }
                        }

                        HorizontalDivider()
                        filtered.forEach { srv ->
                            val selected = app.tunnelBearServerId == srv.id
                            val effProto = when {
                                mode == "openrung" -> "TCP"
                                protoOverride.equals("tcp", ignoreCase = true) -> "TCP"
                                protoOverride.equals("udp", ignoreCase = true) -> "UDP"
                                else -> srv.proto.uppercase()
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (srv.countryCode.isNotBlank()) {
                                    DesktopCountryFlag(locationOrCode = srv.countryCode, width = 22.dp, height = 15.dp)
                                    Spacer(Modifier.width(8.dp))
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = srv.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = "${srv.host}:${srv.port} • $effProto${if (srv.keyPem.isNotBlank()) " • mTLS" else ""}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilterChip(
                                    selected = selected,
                                    onClick = { holder.selectTunnelBearServer(if (selected) "" else srv.id) },
                                    label = { Text(if (selected) dtr("Pinned", "انتخاب‌شده") else dtr("Select", "انتخاب")) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
