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
import androidx.compose.ui.text.style.TextOverflow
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
    var totp by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        holder.refreshProtonStatus()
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
                                "Step 1 — Create a free Proton account: Open account.proton.me/signup?plan=free and register a Free plan account. (If blocked in Iran, first connect with WARP/MASQUE or OpenRung in PNI Fox, then open the signup page.)",
                                "مرحله ۱ — ساخت اکانت رایگان پروتون: وارد سایت account.proton.me/signup?plan=free شوید و یک اکانت رایگان بسازید. (اگر سایت فیلتر بود، اول با WARP/MASQUE یا OpenRung همین برنامه وصل شوید و بعد صفحه ثبت‌نام را باز کنید.)",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = dtr(
                                "Step 2 — Sign in below: Enter your Proton username/email and password (plus 6-digit 2FA code if enabled) and click Sign In. PNI Fox automatically routes login through WARP so it works inside Iran; your WireGuard certificate stays locally on your device only.",
                                "مرحله ۲ — ورود داخل PNI Fox: نام کاربری (یا ایمیل) و رمز عبور پروتون را پایین وارد کنید (اگر تایید دو مرحله‌ای دارید کد ۶ رقمی را هم بزنید) و دکمه ورود را کلیک کنید. برنامه به صورت خودکار لاگین را از طریق WARP انجام می‌دهد تا داخل ایران بدون خطا وارد شوید و کلید WireGuard فقط روی سیستم خودتان ذخیره می‌شود.",
                            ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Text(
                            text = dtr(
                                "Step 3 — Choose country & connect: Pick any free country (NL, US, JP, SG, RO, NO, PL, CH, CA, MX) and press Connect. Your traffic uses a fast 2-layer UDP path: WARP MASQUE UDP (DPI bypass) → Proton WireGuard 51820 (clean foreign IP).",
                                "مرحله ۳ — انتخاب کشور و اتصال: یکی از کشورهای رایگان (هلند، آمریکا، ژاپن، سنگاپور، رومانی، نروژ، لهستان، سوئیس، کانادا، مکزیک) را انتخاب کنید و دکمه اتصال را بزنید. ترافیک شما با مسیر ۲ لایه UDP (ابتدا WARP MASQUE برای عبور از فیلترینگ و سپس Proton WireGuard 51820 برای آی‌پی تمیز خارجی) منتقل می‌شود.",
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
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { holder.refreshProtonStatus() }) {
                                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(dtr("Refresh", "به‌روزرسانی"))
                            }
                            OutlinedButton(onClick = { holder.logoutProton() }) {
                                Text(dtr("Sign Out", "خروج از اکانت"))
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text(dtr("Proton Username or Email", "نام کاربری یا ایمیل پروتون")) },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text(dtr("Password", "رمز عبور")) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedTextField(
                                value = totp,
                                onValueChange = { totp = it },
                                label = { Text(dtr("2FA (optional)", "کد 2FA (اختیاری)")) },
                                singleLine = true,
                                modifier = Modifier.width(150.dp),
                            )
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
                                Text(dtr("Signing in via WARP...", "در حال ورود از طریق WARP..."))
                            } else {
                                Text(dtr("Sign In & Fetch Free Servers", "ورود و دریافت سرورهای رایگان"))
                            }
                        }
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
                        Text(
                            text = dtr("Transport Protocol", "پروتکل / ترنسپورت"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                Triple("stealth", "Stealth (TLS 443)", "Stealth (TLS 443)"),
                                Triple("wg", "WireGuard (UDP)", "WireGuard (UDP)"),
                            ).forEach { (id, en, fa) ->
                                FilterChip(
                                    selected = protonProto == id,
                                    onClick = { holder.setProtonProtocol(id) },
                                    label = { Text(dtr(en, fa), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                        Text(
                            text = dtr("Chain / Upstream Bridge (Hop 1)", "چین / پل عبوری (لایه اول)"),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(
                                Triple("openrung", "OpenRung", "OpenRung"),
                                Triple("warp", "WARP / MASQUE", "WARP / MASQUE"),
                                Triple("direct", "Direct", "مستقیم"),
                            ).forEach { (id, en, fa) ->
                                FilterChip(
                                    selected = protonChain == id,
                                    onClick = { holder.setProtonChain(id) },
                                    label = { Text(dtr(en, fa), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                        if (protonChain != "direct") {
                            DesktopChainBridgeSettingsCard(
                                bridgeType = protonChain,
                                settings = app.chainBridgeSettings,
                                onUpdate = { block -> holder.updateChainBridgeSettings(block) },
                            )
                        }
                        HorizontalDivider()
                        val countries = remember(state.protonStatus.countries) {
                            listOf("AUTO") + state.protonStatus.countries.ifEmpty { listOf("NL", "US", "JP", "SG", "RO", "NO", "PL", "CH", "CA", "MX") }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            countries.forEach { cc ->
                                val countryLabel = ir.pnifox.core.model.PnifoxRegionsCatalog.displayLabel(cc, app.language == ir.pnifox.core.model.AppLanguage.PERSIAN)
                                FilterChip(
                                    selected = app.protonCountry.equals(cc, ignoreCase = true),
                                    onClick = { holder.setProtonCountry(cc) },
                                    leadingIcon = {
                                        ir.pnifox.desktop.ui.DesktopCountryFlag(
                                            locationOrCode = cc,
                                            width = 20.dp,
                                            height = 14.dp,
                                        )
                                    },
                                    label = { Text(countryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }
                        if (state.protonServers.isNotEmpty()) {
                            HorizontalDivider()
                            state.protonServers.take(15).forEach { srv ->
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
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "Load: ${srv.load}% • ${srv.entryIp}:51820",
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