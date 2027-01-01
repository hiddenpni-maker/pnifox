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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
fun ProtonDesktopTab(state: DesktopUiState, holder: DesktopStateHolder) {
    val app = state.persisted.appSettings
    val isConnected = state.tunnelState is TunnelState.Connected &&
        state.tunnelState.section == ActiveSectionEngine.PROTON
    val isConnecting = state.tunnelState is TunnelState.Connecting &&
        state.tunnelState.section == ActiveSectionEngine.PROTON
    val bridgeReady = state.binaries.firstOrNull { it.name.startsWith("proton-bridge") }?.available == true
    val warpReady = state.binaries.firstOrNull { it.name.startsWith("pnifox-core") }?.available == true
    val openRungReady = state.binaries.firstOrNull { it.name.startsWith("openrung-bridge") }?.available == true
    val xrayReady = state.binaries.firstOrNull { it.name.startsWith("xray") }?.available == true
    val sbReady = state.binaries.firstOrNull { it.name.startsWith("sing-box") }?.available == true
    val protonProto = app.effectiveProtonProtocol()
    val protonChain = app.effectiveProtonChain()
    val coresReady = bridgeReady && sbReady && when (protonChain) {
        "warp" -> warpReady
        "direct" -> true
        else -> openRungReady && xrayReady
    }
    val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY &&
        !state.persisted.tunPromptDismissed

    var showGuide by remember { mutableStateOf(true) }
    var username by remember { mutableStateOf("") }
    var revealAccountEmail by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var totp by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        holder.refreshProtonStatus()
    }
    LaunchedEffect(state.protonStatus.loggedIn) {
        if (state.protonStatus.loggedIn) {
            password = ""
            totp = ""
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
                            section = ActiveSectionEngine.PROTON,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.PROTON) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.PROTON) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                        )
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val protoTitle = if (protonProto == "wg") "WireGuard" else "Stealth"
                            val modeBadge = when (protonChain) {
                                "warp" -> dtr("Proton VPN • WARP → $protoTitle", "پروتون VPN • WARP ← $protoTitle")
                                "direct" -> dtr("Proton VPN • Direct $protoTitle", "پروتون VPN • $protoTitle مستقیم")
                                else -> dtr("Proton VPN • OpenRung → $protoTitle", "پروتون VPN • OpenRung ← $protoTitle")
                            }
                            DesktopBadgePill(modeBadge)
                            DesktopBadgePill(
                                text = if (coresReady) dtr("Cores Ready", "هسته‌ها آماده") else dtr("Core Missing", "فایل هسته ناقص"),
                                containerColor = if (coresReady) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.errorContainer,
                                contentColor = if (coresReady) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.PROTON) },
                    )
                }
            }
        }

        // 2. Step-by-Step Setup Guide Card (FA + EN)
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = dtr("Step-by-Step Setup Guide (Free Proton Account)", "راهنمای مرحله‌به‌مرحله راه‌اندازی Proton VPN رایگان"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        OutlinedButton(onClick = { showGuide = !showGuide }) {
                            Text(if (showGuide) dtr("Hide", "بستن") else dtr("Show", "نمایش"))
                        }
                    }
                    if (showGuide) {
                        Text(
                            text = dtr(
                                "Step 1 — Create a free Proton account: Open account.proton.me/signup?plan=free. First try without any VPN to see if signup/login works directly on your network; if blocked, use any working VPN (or another section in PNI Fox) to register and sign in.",
                                "مرحله ۱ — ساخت اکانت رایگان پروتون: وارد account.proton.me/signup?plan=free شوید. اول بدون فیلترشکن تست کنید ببینید ثبت‌نام و ورود مستقیم روی اینترنت شما کار می‌کند یا نه؛ اگر فیلتر بود با هر فیلترشکن دیگری (یا بخش‌های دیگر همین برنامه) وصل شوید و اکانت بسازید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = dtr(
                                "Step 2 — Sign in below: Enter your Proton username/email and password (plus 6-digit 2FA code if enabled) and click Sign In. Your WireGuard certificate stays locally on your device only.",
                                "مرحله ۲ — ورود داخل PNI Fox: نام کاربری (یا ایمیل) و رمز عبور پروتون (و در صورت فعال بودن کد ۶ رقمی 2FA) را پایین وارد کنید و دکمه ورود را بزنید. کلید WireGuard فقط روی سیستم خودتان ذخیره می‌شود.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = dtr(
                                "Step 3 — Choose country & connect (Chaining Guide): Pick any free country and press Connect. If Direct mode fails or times out on your ISP, switch the Chain / Upstream Bridge option below to 'Chain via WARP' or 'Chain via OpenRung' so traffic bypasses filtering first and exits with Proton's clean IP.",
                                "مرحله ۳ — انتخاب کشور و راهنمای زنجیر کردن (Chain): کشور دلخواه را انتخاب و وصل شوید. اگر حالت مستقیم (Direct) روی اینترنت شما وصل نشد یا تایم‌اوت خورد، از بخش «چین / پل عبوری» پایین حالت را روی «زنجیره با WARP» یا «زنجیره با OpenRung» بگذارید تا اول از فیلترینگ رد شود و سپس آی‌پی تمیز پروتون بگیرید.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedButton(onClick = { holder.openExternal("https://account.proton.me/signup?plan=free") }) {
                            Icon(Icons.Rounded.OpenInBrowser, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(dtr("Open Free Proton Signup", "باز کردن صفحه ثبت‌نام رایگان پروتون"))
                        }
                    }
                }
            }
        }

        // 3. Account Login / Status Card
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
                                text = dtr("Proton Free Account", "اکانت رایگان Proton"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        if (state.protonStatus.loggedIn) {
                            ir.pnifox.desktop.ui.DesktopFoxEyePrivacyToggle(
                                revealed = revealAccountEmail,
                                onToggle = { revealAccountEmail = !revealAccountEmail },
                            )
                        }
                    }
                    if (state.protonStatus.loggedIn) {
                        val shownAccount = ir.pnifox.desktop.ui.maskDesktopEmailForPrivacy(state.protonStatus.username, revealed = revealAccountEmail)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = dtr(
                                    "Signed in as $shownAccount • ${state.protonStatus.serverCount} free servers ready",
                                    "واردشده با اکانت $shownAccount • ${state.protonStatus.serverCount} سرور رایگان آماده",
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        if (state.protonStatus.certExpiresAt.isNotBlank()) {
                            Text(
                                text = dtr(
                                    "WireGuard certificate valid until: ${state.protonStatus.certExpiresAt}",
                                    "اعتبار گواهی WireGuard تا: ${state.protonStatus.certExpiresAt}",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { holder.refreshProtonStatus(forceNetwork = true) },
                                enabled = !state.isRefreshingProton,
                            ) {
                                if (state.isRefreshingProton) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(6.dp))
                                Text(if (state.isRefreshingProton) dtr("Refreshing...", "در حال به‌روزرسانی...") else dtr("Refresh", "به‌روزرسانی"))
                            }
                            OutlinedButton(onClick = { holder.logoutProton() }) {
                                Text(dtr("Sign Out", "خروج از اکانت"))
                            }
                        }
                    } else {
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                OutlinedTextField(
                                    value = username,
                                    onValueChange = { username = it },
                                    label = { Text(dtr("Proton Username or Email", "نام کاربری یا ایمیل پروتون")) },
                                    placeholder = { Text("username@proton.me") },
                                    leadingIcon = { Icon(Icons.Rounded.Person, null, modifier = Modifier.size(18.dp)) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = password,
                                    onValueChange = { password = it },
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
                                OutlinedTextField(
                                    value = totp,
                                    onValueChange = { totp = it.filter { ch -> ch.isDigit() }.take(6) },
                                    label = { Text(dtr("2FA (optional)", "کد 2FA (اختیاری)")) },
                                    singleLine = true,
                                    modifier = Modifier.width(150.dp),
                                )
                            }
                        }
                        if (state.protonLoginError.isNotBlank()) {
                            Text(
                                text = state.protonLoginError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Button(
                            onClick = { holder.loginProton(username, password, totp) },
                            enabled = !state.isLoggingInProton && username.isNotBlank() && password.isNotBlank(),
                        ) {
                            if (state.isLoggingInProton) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(dtr("Signing in...", "در حال ورود به حساب پروتون..."))
                            } else {
                                Text(dtr("Sign In & Fetch Free Servers", "ورود و دریافت سرورهای رایگان"))
                            }
                        }
                        Text(
                            text = dtr(
                                "Tip: If you couldn't register or sign in without a VPN, connect to a VPN first and then register your account.",
                                "نکته: اگر بدون فیلترشکن موفق به ثبت یا ورود به اکانت نشدید، ابتدا با یک VPN متصل شوید و سپس اکانت را ثبت کنید.",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }

        // 4. Country & Server Picker
        if (state.protonStatus.loggedIn) {
            item {
                DesktopCard {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = dtr("Transport Mode, Country & Server", "روش اتصال، کشور خروجی و سرور"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        DesktopListDropdown(
                            label = dtr("Transport Protocol", "پروتکل / ترنسپورت پروتون"),
                            selectedId = protonProto,
                            options = listOf(
                                DesktopDropdownOption("stealth", "Stealth (TLS 443)", dtr("Best anti-censorship over TCP 443", "مقاوم‌ترین در برابر فیلترینگ")),
                                DesktopDropdownOption("wg", "WireGuard (UDP)", dtr("High-speed UDP tunnel", "پرسرعت‌ترین روی UDP")),
                            ),
                            onSelect = { holder.setProtonProtocol(it) },
                        )
                        DesktopListDropdown(
                            label = dtr("Chain / Upstream Bridge (Hop 1)", "چین / پل عبوری (لایه اول)"),
                            selectedId = protonChain,
                            options = listOf(
                                DesktopDropdownOption("openrung", "OpenRung", dtr("VLESS+REALITY / WSS bridge", "عبور از پل OpenRung")),
                                DesktopDropdownOption("warp", "WARP / MASQUE", dtr("Cloudflare MASQUE H3/H2 bridge", "عبور از پل WARP / MASQUE")),
                                DesktopDropdownOption("direct", dtr("Direct", "مستقیم"), dtr("Connect directly without Hop 1", "اتصال مستقیم بدون لایه اول")),
                            ),
                            onSelect = { holder.setProtonChain(it) },
                        )
                        if (protonChain != "direct") {
                            DesktopChainBridgeSettingsCard(
                                bridgeType = protonChain,
                                settings = app.chainBridgeSettings,
                                onUpdate = { block -> holder.updateChainBridgeSettings(block) },
                                savedProfiles = state.persisted.profiles,
                            )
                        }
                        HorizontalDivider()
                        val countries = remember(state.protonStatus.countries) {
                            listOf("AUTO") + state.protonStatus.countries.ifEmpty { listOf("NL", "US", "JP", "SG", "RO", "NO", "PL", "CH", "CA", "MX") }
                        }
                        val isFaLang = app.language == ir.pnifox.core.model.AppLanguage.PERSIAN
                        DesktopListDropdown(
                            label = dtr("Country / Exit Location", "کشور خروجی پروتون"),
                            selectedId = app.protonCountry,
                            options = countries.map { cc ->
                                DesktopDropdownOption(
                                    id = cc,
                                    label = ir.pnifox.core.model.PnifoxRegionsCatalog.displayLabel(cc, isFaLang),
                                )
                            },
                            onSelect = { holder.setProtonCountry(it) },
                        )
                        if (state.protonServers.isNotEmpty()) {
                            HorizontalDivider()
                            state.protonServers.forEach { srv ->
                                val selected = app.protonServerName.equals(srv.name, ignoreCase = true)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    ir.pnifox.desktop.ui.DesktopCountryFlag(locationOrCode = srv.country, width = 22.dp, height = 15.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${srv.name}${if (srv.city.isNotBlank()) " • ${srv.city}" else ""}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        val displayPort = if (protonProto == "stealth") "443 (TLS)" else "51820"
                                        Text(
                                            text = "Load: ${srv.load}% • ${srv.entryIp}:$displayPort",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    FilterChip(
                                        selected = selected,
                                        onClick = { holder.setProtonServerName(if (selected) "" else srv.name) },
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
}