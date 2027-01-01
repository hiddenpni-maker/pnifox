package ir.pnifox.desktop.ui.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Surface
import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.desktop.ui.DesktopCountryFlag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.AnnotatedString
import ir.pnifox.core.network.ConfigBackupCodec
import ir.pnifox.core.network.ConfigShareExporter
import ir.pnifox.core.vpn.MasqueSniProbeResult
import ir.pnifox.core.vpn.MasqueSniScanner
import ir.pnifox.desktop.ui.DesktopEmptyState
import ir.pnifox.desktop.ui.DesktopPrimaryButton
import ir.pnifox.desktop.ui.DesktopQrMatrixCanvas
import ir.pnifox.desktop.ui.DesktopSecondaryButton
import ir.pnifox.desktop.ui.DesktopSettingDivider
import ir.pnifox.desktop.ui.DesktopSpatialTokens
import ir.pnifox.desktop.ui.DesktopTechnicalCopyRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AetherIdentityTarget
import ir.pnifox.core.model.AetherNoizeProfile
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.AetherScanMode
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ExitNode
import ir.pnifox.core.model.IpVersionMode
import ir.pnifox.core.model.MasqueTransport
import ir.pnifox.core.model.OneTapPreset
import ir.pnifox.core.model.PnifoxRegionsCatalog
import ir.pnifox.core.model.ProxyProfile
import ir.pnifox.core.model.ProxyProtocol
import androidx.compose.ui.text.style.TextOverflow
import ir.pnifox.core.model.PsiphonCdnCatalog
import ir.pnifox.core.model.PsiphonChainMode
import ir.pnifox.core.model.TunnelState
import ir.pnifox.core.network.ShareLinkParser
import ir.pnifox.desktop.model.DesktopTab
import ir.pnifox.desktop.model.WindowsTunnelMode
import ir.pnifox.desktop.ui.DesktopBadgePill
import ir.pnifox.desktop.ui.DesktopCard
import ir.pnifox.desktop.ui.DesktopScrollableLazyColumn
import ir.pnifox.desktop.ui.DesktopScrollableColumn
import ir.pnifox.desktop.ui.DesktopConnectButton
import ir.pnifox.desktop.ui.DesktopDropdownButton
import ir.pnifox.desktop.ui.DesktopFoxMascot
import ir.pnifox.desktop.ui.DesktopInfoPopupButton
import ir.pnifox.desktop.ui.DesktopStateHolder
import ir.pnifox.desktop.ui.DesktopSwitchRow
import ir.pnifox.desktop.ui.DesktopUiState
import ir.pnifox.desktop.ui.LocalDesktopLanguage
import ir.pnifox.desktop.ui.dtr

private enum class DesktopExitChainOption(
    val labelEn: String,
    val labelFa: String,
) {
    DIRECT_WARP("WARP Direct (Fast)", "مستقیم WARP (سریع)"),
    CHAIN_PSIPHON("+ Psiphon Exit", "+ زنجیره سایفون"),
    REVERSE_PSIPHON("Psiphon -> WARP", "سایفون به WARP"),
    CHAIN_TOR("+ Tor Exit", "+ زنجیره Tor"),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AetherDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val app = state.persisted.appSettings
    val aether = state.persisted.aetherSettings
    val isConnected = state.tunnelState is TunnelState.Connected && state.tunnelState.section == ActiveSectionEngine.AETHER
    val isConnecting = state.tunnelState is TunnelState.Connecting && state.tunnelState.section == ActiveSectionEngine.AETHER

    val isAkamaiStandalone = aether.psiphonEnabled &&
        (aether.psiphonMode == PsiphonChainMode.STANDALONE_CDN || app.activePreset == OneTapPreset.PSIPHON_AKAMAI_CDN)

    val activeChain = when {
        aether.torEnabled || app.exitNode == ExitNode.TOR -> DesktopExitChainOption.CHAIN_TOR
        aether.psiphonEnabled && aether.psiphonMode == PsiphonChainMode.PSIPHON_TO_WARP -> DesktopExitChainOption.REVERSE_PSIPHON
        aether.psiphonEnabled -> DesktopExitChainOption.CHAIN_PSIPHON
        else -> DesktopExitChainOption.DIRECT_WARP
    }
    val activeRegion = PnifoxRegionsCatalog.findByCode(aether.psiphonExitCountry)
    val hasAppliedIp = aether.endpointIp.isNotBlank() || aether.psiphonCdnFrontingIps.isNotBlank()
    val connectedExit = (state.tunnelState as? TunnelState.Connected)?.exitLocation.orEmpty()
    var showAdvanced by remember { mutableStateOf(false) }
    var sniScanning by remember { mutableStateOf(false) }
    var sniStatusMsg by remember { mutableStateOf<String?>(null) }
    var sniResults by remember { mutableStateOf<List<MasqueSniProbeResult>>(emptyList()) }
    val sniScope = rememberCoroutineScope()

    val isGoalFastDaily = !isAkamaiStandalone && !aether.psiphonEnabled && !aether.torEnabled &&
        aether.protocol != AetherProtocol.WIREGUARD_OVER_MASQUE &&
        aether.protocol != AetherProtocol.WARP_IN_WARP
    val isGoalCountryUnblock = !isAkamaiStandalone && aether.psiphonEnabled
    val isGoalDualHop = !isAkamaiStandalone && !aether.psiphonEnabled && !aether.torEnabled &&
        aether.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE
    val isGoalVoiceCall = !isAkamaiStandalone && !aether.psiphonEnabled && !aether.torEnabled &&
        aether.protocol == AetherProtocol.MASQUE_IN_MASQUE

    DesktopScrollableLazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Hero Connect Card (Uncluttered: Orange Fox + Red/Green Orb + 1-Line Active Route Pill)
        item {
            val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY && !state.persisted.tunPromptDismissed
            DesktopCard(highlighted = isConnected || isConnecting) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopFoxMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.AETHER,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.AETHER) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.AETHER) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                            onRecoveryAction = holder::applyRecoveryAction,
                        )
                        Spacer(Modifier.height(10.dp))
                        val regionLabel = if (isFa) activeRegion.nameFa else activeRegion.nameEn
                        val friendlySummary = when {
                            isAkamaiStandalone -> dtr("Heavy Anti-Filter (Akamai CDN)", "حالت ضدفیلتر شدید (اکامای • بدون نیاز به کلید)")
                            isGoalCountryUnblock -> dtr("Sanctions Bypass • Exit: $regionLabel", "تغییر کشور و رفع تحریم • مقصد: $regionLabel")
                            isGoalDualHop -> dtr("Dual-Hop Fast Foreign IP", "تغییر IP پرسرعت (دولایه وایرگارد)")
                            aether.torEnabled -> dtr("Anonymous Tor Onion Chain", "اتصال امن با شبکه Tor")
                            else -> dtr("Fast Daily Unblock (YouTube, Instagram, Web)", "اتصال سریع روزمره (یوتیوب، اینستاگرام، وب)")
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DesktopCountryFlag(
                                locationOrCode = if (connectedExit.isNotBlank()) connectedExit
                                else if (isGoalCountryUnblock) activeRegion.code else "AUTO",
                                width = 22.dp,
                                height = 15.dp,
                            )
                            Text(
                                text = friendlySummary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        var aetherShareCopied by remember(aether, app) { mutableStateOf(false) }
                        var aetherSavedToServers by remember(aether, app) { mutableStateOf(false) }
                        LaunchedEffect(aetherShareCopied) {
                            if (aetherShareCopied) {
                                delay(2_500L)
                                aetherShareCopied = false
                            }
                        }
                        LaunchedEffect(aetherSavedToServers) {
                            if (aetherSavedToServers) {
                                delay(2_500L)
                                aetherSavedToServers = false
                            }
                        }
                        val aetherClip = LocalClipboardManager.current
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val link = ShareLinkParser.encodeAetherShareUri(aether, app)
                                    runCatching { aetherClip.setText(androidx.compose.ui.text.AnnotatedString(link)) }
                                    aetherShareCopied = true
                                },
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Share, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (aetherShareCopied) dtr("Link Copied ✓", "لینک اشتراک کپی شد ✓") else dtr("Copy Aether Link", "کپی لینک اشتراک Aether"),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    if (holder.saveCurrentAetherToServers()) {
                                        aetherSavedToServers = true
                                    }
                                },
                                shape = RoundedCornerShape(999.dp),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Icon(Icons.Rounded.Add, null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (aetherSavedToServers) dtr("Saved to Servers ✓", "در سرورها ذخیره شد ✓") else dtr("Save to Servers", "ذخیره در بخش سرورها"),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.AETHER) },
                    )
                }

                // Only prompt first-time users for free WARP keys when not yet registered
                if (!isAkamaiStandalone && !aether.masqueAccountRegistered) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFFF97316).copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, Color(0xFFF97316).copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.Key, null, tint = Color(0xFFF97316), modifier = Modifier.size(18.dp))
                            Text(
                                text = dtr(
                                    "First-time setup: create a free connection key before tapping Connect.",
                                    "فقط برای بار اول: یک بار دکمه «ساخت کلید رایگان» را بزنید و بعد وصل شوید.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = { holder.registerAetherKeys(AetherIdentityTarget.ALL) },
                                enabled = !state.isRegisteringWarp,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                if (state.isRegisteringWarp) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                else Icon(Icons.Rounded.Key, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(dtr("Create Free Key", "ساخت کلید رایگان"))
                            }
                        }
                    }
                }
            }
        }

        // 2. Plain-Language Beginner Goal Grid (2x2 Cards)
        item {
            DesktopCard {
                Text(
                    text = dtr("What do you want to do?", "چه کاری می‌خوای انجام بدی؟ (یه گزینه انتخاب کن)"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DesktopBeginnerGoalTile(
                            title = dtr("Fast Daily Internet", "اتصال سریع روزمره (پیشنهادی)"),
                            subtitle = dtr("Best for YouTube, Instagram, Telegram & browsing", "عالی برای یوتیوب، اینستاگرام، تلگرام و وب‌گردی"),
                            accent = Color(0xFFF97316),
                            selected = isGoalFastDaily,
                            onClick = {
                                holder.updateApp { it.copy(activePreset = OneTapPreset.WARP_FAST_MASQUE_H2, exitNode = ExitNode.DEFAULT) }
                                holder.updateAether {
                                    it.copy(
                                        protocol = AetherProtocol.MASQUE,
                                        masqueTransport = MasqueTransport.HTTP3,
                                        noizeProfile = AetherNoizeProfile.FIREWALL,
                                        psiphonEnabled = false,
                                        psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                        torEnabled = false,
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Bolt, null, tint = Color(0xFFF97316), modifier = Modifier.size(20.dp))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        DesktopBeginnerGoalTile(
                            title = dtr("Bypass Sanctions + Country", "رفع تحریم و تغییر کشور"),
                            subtitle = dtr("Best for ChatGPT, AI apps & choosing a country flag", "مناسب ChatGPT، هوش مصنوعی و انتخاب پرچم کشور دلخواه"),
                            accent = DesktopSpatialTokens.AccentCyan,
                            selected = isGoalCountryUnblock,
                            onClick = {
                                holder.updateApp { it.copy(activePreset = OneTapPreset.WARP_TO_PSIPHON, exitNode = ExitNode.PSIPHON) }
                                holder.updateAether {
                                    it.copy(
                                        protocol = AetherProtocol.MASQUE,
                                        masqueTransport = MasqueTransport.HTTP3,
                                        noizeProfile = AetherNoizeProfile.FIREWALL,
                                        psiphonEnabled = true,
                                        psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                        torEnabled = false,
                                    )
                                }
                            },
                            leadingIcon = {
                                DesktopCountryFlag(locationOrCode = activeRegion.code, width = 26.dp, height = 18.dp)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DesktopBeginnerGoalTile(
                            title = dtr("Fast Foreign IP (2-Hop)", "تغییر IP پرسرعت (دولایه)"),
                            subtitle = dtr("Clean foreign IP without Psiphon slowdown", "تغییر آی‌پی سریع بدون افت سرعت برای سایت‌های حساس"),
                            accent = DesktopSpatialTokens.Success,
                            selected = isGoalDualHop,
                            onClick = {
                                holder.updateApp { it.copy(activePreset = OneTapPreset.WG_OVER_MASQUE, exitNode = ExitNode.DEFAULT) }
                                holder.updateAether {
                                    it.copy(
                                        protocol = AetherProtocol.WIREGUARD_OVER_MASQUE,
                                        masqueTransport = MasqueTransport.HTTP3,
                                        noizeProfile = AetherNoizeProfile.FIREWALL,
                                        psiphonEnabled = false,
                                        psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                        torEnabled = false,
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Shield, null, tint = DesktopSpatialTokens.Success, modifier = Modifier.size(20.dp))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        DesktopBeginnerGoalTile(
                            title = dtr("Extreme Anti-Filter (Akamai)", "ضدفیلتر شدید (نت خیلی محدود)"),
                            subtitle = dtr("Works without WARP keys when other modes fail", "وقتی هیچ روشی وصل نمی‌شود • بدون نیاز به کلید"),
                            accent = Color(0xFF8B5CF6),
                            selected = isAkamaiStandalone,
                            onClick = {
                                holder.updateApp { it.copy(activePreset = OneTapPreset.PSIPHON_AKAMAI_CDN, exitNode = ExitNode.PSIPHON) }
                                holder.updateAether {
                                    it.copy(
                                        psiphonEnabled = true,
                                        psiphonMode = PsiphonChainMode.STANDALONE_CDN,
                                        torEnabled = false,
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Rounded.Hub, null, tint = Color(0xFF8B5CF6), modifier = Modifier.size(20.dp))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    DesktopBeginnerGoalTile(
                        title = dtr("Telegram & WhatsApp Voice Call (MASQUE-in-MASQUE)", "تماس صوتی تلگرام و واتساپ (MASQUE-in-MASQUE)"),
                        subtitle = dtr("Dual MASQUE (--mim) • HTTP/3 + Firewall noise • Auto ${if (ir.pnifox.desktop.core.WindowsPrivilegeHelper.isWindows()) "WinTUN" else "Linux TUN"}", "دولایه MASQUE روی HTTP/3 + نویز فایروال • فعال‌سازی خودکار TUN"),
                        accent = Color(0xFF06B6D4),
                        selected = isGoalVoiceCall,
                        onClick = {
                            holder.updateApp {
                                it.copy(
                                    activePreset = OneTapPreset.WARP_IN_WARP_UDP,
                                    exitNode = ExitNode.DEFAULT,
                                    mtu = it.mtu.coerceAtMost(1280),
                                )
                            }
                            holder.updateAether {
                                it.copy(
                                    protocol = AetherProtocol.MASQUE_IN_MASQUE,
                                    masqueTransport = MasqueTransport.HTTP3,
                                    fragmentEnabled = true,
                                    noizeProfile = AetherNoizeProfile.FIREWALL,
                                    psiphonEnabled = false,
                                    psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                    torEnabled = false,
                                )
                            }
                            if (state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY) {
                                holder.setWindowsTunnelMode(WindowsTunnelMode.TUN_WINTUN)
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Call, null, tint = Color(0xFF06B6D4), modifier = Modifier.size(20.dp))
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        // 3. Quick One-Tap Country Flag Strip (always colorful vector flags!)
        item {
            val quickCodes = remember { listOf("AUTO", "DE", "NL", "US", "GB", "FR", "FI", "SE", "CA", "CH") }
            val quickRegions = remember { quickCodes.map { PnifoxRegionsCatalog.findByCode(it) }.distinctBy { it.code } }
            DesktopCard(padding = 12.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = dtr("Exit Country (All ${PnifoxRegionsCatalog.psiphonOnly().size - 1} flags)", "انتخاب کشور خروجی (${PnifoxRegionsCatalog.psiphonOnly().size - 1} کشور)"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        val liveExitIp = (state.tunnelState as? TunnelState.Connected)?.exitIp.orEmpty()
                        val liveExitLoc = (state.tunnelState as? TunnelState.Connected)?.exitLocation.orEmpty()
                        if (liveExitIp.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DesktopCountryFlag(locationOrCode = liveExitLoc.ifBlank { activeRegion.code }, width = 16.dp, height = 11.dp)
                                Text(
                                    text = CountryFlagHelper.formatExitIpPlain(liveExitIp, liveExitLoc),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DesktopSpatialTokens.Success,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                        }
                    }
                    DesktopDropdownButton(
                        label = dtr("All Countries", "همه کشورها"),
                        selectedText = if (isFa) activeRegion.nameFa else activeRegion.nameEn,
                        options = PnifoxRegionsCatalog.psiphonOnly(),
                        selectedItem = activeRegion,
                        optionLabel = { r -> if (isFa) r.nameFa else r.nameEn },
                        onSelect = { reg ->
                            holder.updateApp {
                                it.copy(
                                    regionCode = reg.code,
                                    exitNode = ExitNode.PSIPHON,
                                    activePreset = OneTapPreset.WARP_TO_PSIPHON,
                                )
                            }
                            holder.updateAether {
                                it.copy(
                                    psiphonExitCountry = reg.code,
                                    psiphonEnabled = true,
                                    psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                    torEnabled = false,
                                )
                            }
                        },
                        optionIcon = { reg -> DesktopCountryFlag(locationOrCode = reg.code, width = 22.dp, height = 15.dp) },
                    )
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickRegions.forEach { reg ->
                        val isFlagSelected = activeRegion.code.equals(reg.code, ignoreCase = true) && isGoalCountryUnblock && !isAkamaiStandalone
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isFlagSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(
                                1.dp,
                                if (isFlagSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    holder.updateApp {
                                        it.copy(
                                            regionCode = reg.code,
                                            exitNode = ExitNode.PSIPHON,
                                            activePreset = OneTapPreset.WARP_TO_PSIPHON,
                                        )
                                    }
                                    holder.updateAether {
                                        it.copy(
                                            psiphonExitCountry = reg.code,
                                            psiphonEnabled = true,
                                            psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON,
                                            torEnabled = false,
                                        )
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                DesktopCountryFlag(locationOrCode = reg.code, width = 20.dp, height = 14.dp)
                                Text(
                                    text = if (isFa) reg.nameFa else reg.nameEn,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isFlagSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isFlagSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Single Collapsible Pro / Advanced Tuning Accordion
        item {
            DesktopCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Tune, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dtr("Advanced & Manual Engine Controls", "تنظیمات تخصصی و دستی (مخصوص حرفه‌ای‌ها)"),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isAkamaiStandalone) "Akamai CDN • Auto Edge"
                            else {
                                val usesMasque = aether.protocol == AetherProtocol.MASQUE ||
                                    aether.protocol == AetherProtocol.MASQUE_IN_MASQUE ||
                                    aether.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE
                                if (usesMasque) {
                                    "${aether.protocol.label} (${aether.masqueTransport.label}) • ${aether.scanMode.label}"
                                } else {
                                    "${aether.protocol.label} (UDP) • ${aether.scanMode.label}"
                                }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Icon(
                        imageVector = if (showAdvanced) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Maintenance action bar (moved cleanly out of Hero!)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isAkamaiStandalone) {
                                Button(
                                    onClick = { holder.registerAetherKeys(AetherIdentityTarget.ALL) },
                                    enabled = !state.isRegisteringWarp,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (state.isRegisteringWarp) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                    else Icon(Icons.Rounded.Key, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(
                                        if (aether.masqueAccountRegistered) dtr("Refresh WARP Keys", "ساخت مجدد کلید WARP")
                                        else dtr("Generate WARP Keys", "ساخت کلید WARP"),
                                    )
                                }
                                OutlinedButton(
                                    onClick = { holder.rescanAndReconnectAether() },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.Search, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(dtr("Re-scan IP", "اسکن مجدد"))
                                }
                            }
                            if (hasAppliedIp) {
                                OutlinedButton(
                                    onClick = { holder.clearAllAppliedIps() },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Rounded.Clear, null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text(dtr("Clear Applied IPs", "پاک کردن IPها"))
                                }
                            }
                            OutlinedButton(
                                onClick = { holder.clearAetherCache() },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(dtr("Clear Cache", "پاکسازی کش"))
                            }
                            OutlinedButton(
                                onClick = { holder.resetAetherKeys() },
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(dtr("Reset WARP Key", "ریست کلید وارپ"))
                            }
                        }

                        DesktopSettingDivider()

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                dtr("Connection Core & Protocol", "نوع هسته و پروتکل"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            DesktopInfoPopupButton(
                                title = dtr("AETHER & Akamai Guide", "توضیحات پروتکل‌ها و Akamai"),
                                body = dtr(
                                    "• AETHER (WARP): Pick Protocol (MASQUE/WireGuard) + Transport (HTTP/2 or HTTP/3) independently, then optionally chain Psiphon & exit country on top.\n• Akamai / Psiphon CDN: Runs standalone without WARP keys or country lock so reachable Akamai CDN nodes connect cleanly.",
                                    "• حالت AETHER (WARP): پروتکل (MASQUE یا WireGuard) و نوع انتقال (HTTP/2 یا HTTP/3) را جداگانه انتخاب کنید.\n• حالت Akamai CDN: بدون نیاز به WARP مستقیم از طریق CDNهای اکامای متصل می‌شود.",
                                ),
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = !isAkamaiStandalone,
                                onClick = {
                                    holder.updateApp { it.copy(activePreset = OneTapPreset.WARP_FAST_MASQUE_H2, exitNode = ExitNode.DEFAULT) }
                                    holder.updateAether { it.copy(psiphonEnabled = false, psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON, torEnabled = false) }
                                },
                                label = { Text(dtr("AETHER (WARP / MASQUE)", "AETHER (وارپ و زنجیره)")) },
                            )
                            FilterChip(
                                selected = isAkamaiStandalone,
                                onClick = {
                                    holder.updateApp { it.copy(activePreset = OneTapPreset.PSIPHON_AKAMAI_CDN, exitNode = ExitNode.PSIPHON) }
                                    holder.updateAether { it.copy(psiphonEnabled = true, psiphonMode = PsiphonChainMode.STANDALONE_CDN, torEnabled = false) }
                                },
                                label = { Text(dtr("Akamai / Psiphon CDN", "اکامای / سایفون CDN")) },
                            )
                        }

                        if (isAkamaiStandalone) {
                            val setOptions = listOf("" to dtr("All Sets (Auto)", "همه پکیج‌ها (خودکار)")) + PsiphonCdnCatalog.availableCdnSets
                            val activeSet = setOptions.firstOrNull { it.first.equals(aether.psiphonCdnSets.trim(), ignoreCase = true) }
                                ?: setOptions.first()
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DesktopDropdownButton(
                                    label = "CDN Set",
                                    selectedText = activeSet.second,
                                    options = setOptions,
                                    selectedItem = activeSet,
                                    optionLabel = { it.second },
                                    onSelect = { pair -> holder.updateAether { it.copy(psiphonCdnSets = pair.first) } },
                                    icon = Icons.Rounded.Cloud,
                                )
                                OutlinedButton(
                                    onClick = { holder.deepScanAkamaiForModem() },
                                    enabled = !state.isScanning,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(
                                        text = if (state.isScanning) dtr("Scanning TLS...", "اسکن TLS...") else dtr("Deep Modem Scan", "اسکن عمیق مودم / نت ملی"),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                                OutlinedButton(
                                    onClick = { holder.testAndSortPsiphonCdnEdges() },
                                    enabled = !state.isScanning && aether.psiphonCdnFrontingIps.isNotBlank(),
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(dtr("Verify TLS IPs", "تست TLS من"), style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { holder.selectTab(DesktopTab.SCANNER) },
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Text(dtr("Full Scanner", "اسکنر کامل"), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (aether.lastWorkingCdnIps.isNotBlank()) {
                                Text(
                                    text = dtr(
                                        "Saved fast edge (${aether.lastWorkingCdnSet.ifBlank { "auto" }}): ${aether.lastWorkingCdnIps.substringBefore(',')}",
                                        "کش سالم مودم (${aether.lastWorkingCdnSet.ifBlank { "auto" }}): ${aether.lastWorkingCdnIps.substringBefore(',')}",
                                    ),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = aether.psiphonCdnFrontingIps,
                                        onValueChange = { v -> holder.updateAether { it.copy(psiphonCdnFrontingIps = v) } },
                                        label = { Text(dtr("CDN Edge IPs / CIDRs", "آی‌پی / رنج‌های Akamai و CDN")) },
                                        trailingIcon = if (aether.psiphonCdnFrontingIps.isNotBlank()) {
                                            {
                                                IconButton(onClick = { holder.clearAppliedCdnIps() }) {
                                                    Icon(Icons.Rounded.Clear, contentDescription = "Clear CDN IPs", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        } else null,
                                        minLines = 2,
                                        maxLines = 3,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                        modifier = Modifier.weight(1.2f),
                                    )
                                    OutlinedTextField(
                                        value = aether.psiphonCdnSniHostnames,
                                        onValueChange = { v -> holder.updateAether { it.copy(psiphonCdnSniHostnames = v) } },
                                        label = { Text(dtr("CDN SNI Hostnames (optional)", "SNIهای فرانتینگ (اختیاری)")) },
                                        minLines = 2,
                                        maxLines = 3,
                                        textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        } else {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DesktopDropdownButton(
                                    label = dtr("Protocol", "پروتکل"),
                                    selectedText = aether.protocol.label,
                                    options = AetherProtocol.entries,
                                    selectedItem = aether.protocol,
                                    optionLabel = { it.label },
                                    onSelect = { proto ->
                                        val nextPreset = when (proto) {
                                            AetherProtocol.WIREGUARD_OVER_MASQUE -> OneTapPreset.WG_OVER_MASQUE
                                            AetherProtocol.WARP_IN_WARP -> OneTapPreset.WARP_IN_WARP_UDP
                                            AetherProtocol.MASQUE_IN_MASQUE -> OneTapPreset.MASQUE_IN_MASQUE
                                            else -> OneTapPreset.WARP_FAST_MASQUE_H2
                                        }
                                        holder.updateApp { it.copy(activePreset = if (aether.psiphonEnabled) OneTapPreset.WARP_TO_PSIPHON else nextPreset) }
                                        holder.updateAether { cur ->
                                            val curWg = cur.protocol == AetherProtocol.WIREGUARD || cur.protocol == AetherProtocol.WARP_IN_WARP
                                            val nextWg = proto == AetherProtocol.WIREGUARD || proto == AetherProtocol.WARP_IN_WARP
                                            val clearAutoCache = curWg != nextWg && cur.endpointIp.isNotBlank() && cur.endpointIp == cur.lastScannedEndpointIp
                                            cur.copy(
                                                protocol = proto,
                                                endpointIp = if (clearAutoCache) "" else cur.endpointIp,
                                                lastScannedEndpointIp = if (clearAutoCache) "" else cur.lastScannedEndpointIp,
                                                scanForEndpoint = if (clearAutoCache) true else cur.scanForEndpoint,
                                            )
                                        }
                                    },
                                    optionIcon = { proto -> ir.pnifox.desktop.ui.AnimatedProtocolBrandLogo(ir.pnifox.desktop.ui.logoForProtocol(proto), size = 18.dp, animate = false) },
                                )
                                if (aether.protocol == AetherProtocol.MASQUE ||
                                    aether.protocol == AetherProtocol.MASQUE_IN_MASQUE ||
                                    aether.protocol == AetherProtocol.WIREGUARD_OVER_MASQUE
                                ) {
                                    DesktopDropdownButton(
                                        label = dtr("Transport", "انتقال"),
                                        selectedText = aether.masqueTransport.label,
                                        options = MasqueTransport.entries,
                                        selectedItem = aether.masqueTransport,
                                        optionLabel = { it.label },
                                        onSelect = { tr ->
                                            sniResults = emptyList()
                                            sniStatusMsg = null
                                            holder.updateAether { it.copy(masqueTransport = tr) }
                                        },
                                        optionIcon = { tr -> ir.pnifox.desktop.ui.AnimatedProtocolBrandLogo(ir.pnifox.desktop.ui.logoForTransport(tr), size = 18.dp, animate = false) },
                                    )
                                }
                                DesktopDropdownButton(
                                    label = dtr("Chain", "زنجیره"),
                                    selectedText = if (isFa) activeChain.labelFa else activeChain.labelEn,
                                    options = DesktopExitChainOption.entries,
                                    selectedItem = activeChain,
                                    optionLabel = { ch -> if (isFa) ch.labelFa else ch.labelEn },
                                    onSelect = { opt ->
                                        when (opt) {
                                            DesktopExitChainOption.DIRECT_WARP -> {
                                                holder.updateApp { it.copy(exitNode = ExitNode.DEFAULT, activePreset = OneTapPreset.WARP_FAST_MASQUE_H2) }
                                                holder.updateAether { it.copy(psiphonEnabled = false, torEnabled = false) }
                                            }
                                            DesktopExitChainOption.CHAIN_PSIPHON -> {
                                                holder.updateApp { it.copy(exitNode = ExitNode.PSIPHON, activePreset = OneTapPreset.WARP_TO_PSIPHON) }
                                                holder.updateAether { it.copy(psiphonEnabled = true, psiphonMode = PsiphonChainMode.WARP_TO_PSIPHON, torEnabled = false) }
                                            }
                                            DesktopExitChainOption.REVERSE_PSIPHON -> {
                                                holder.updateApp { it.copy(exitNode = ExitNode.PSIPHON, activePreset = OneTapPreset.WARP_TO_PSIPHON) }
                                                holder.updateAether { it.copy(psiphonEnabled = true, psiphonMode = PsiphonChainMode.PSIPHON_TO_WARP, torEnabled = false) }
                                            }
                                            DesktopExitChainOption.CHAIN_TOR -> {
                                                holder.updateApp { it.copy(exitNode = ExitNode.TOR, activePreset = OneTapPreset.WARP_TO_TOR) }
                                                holder.updateAether { it.copy(psiphonEnabled = false, torEnabled = true) }
                                            }
                                        }
                                    },
                                    optionIcon = { ch ->
                                        val kind = when (ch) {
                                            DesktopExitChainOption.DIRECT_WARP -> ir.pnifox.desktop.ui.BrandLogoKind.WARP_DIRECT
                                            DesktopExitChainOption.CHAIN_PSIPHON, DesktopExitChainOption.REVERSE_PSIPHON -> ir.pnifox.desktop.ui.BrandLogoKind.PSIPHON
                                            DesktopExitChainOption.CHAIN_TOR -> ir.pnifox.desktop.ui.BrandLogoKind.TOR
                                        }
                                        ir.pnifox.desktop.ui.AnimatedProtocolBrandLogo(kind, size = 18.dp, animate = false)
                                    },
                                )
                                if (activeChain == DesktopExitChainOption.CHAIN_PSIPHON || activeChain == DesktopExitChainOption.REVERSE_PSIPHON) {
                                    DesktopDropdownButton(
                                        label = dtr("Country", "کشور"),
                                        selectedText = if (isFa) activeRegion.nameFa else activeRegion.nameEn,
                                        options = PnifoxRegionsCatalog.psiphonOnly(),
                                        selectedItem = activeRegion,
                                        optionLabel = { r -> if (isFa) r.nameFa else r.nameEn },
                                        onSelect = { reg ->
                                            holder.updateApp { it.copy(regionCode = reg.code) }
                                            holder.updateAether { it.copy(psiphonExitCountry = reg.code) }
                                        },
                                        optionIcon = { reg -> DesktopCountryFlag(locationOrCode = reg.code, width = 20.dp, height = 14.dp) },
                                    )
                                }
                            }

                            DesktopSettingDivider()
                            Text(
                                dtr("Endpoint & Anti-DPI", "اندپوینت و ضد فیلتر"),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DesktopDropdownButton(
                                    label = dtr("Scan", "سبک اسکن"),
                                    selectedText = aether.scanMode.label,
                                    options = AetherScanMode.entries,
                                    selectedItem = aether.scanMode,
                                    optionLabel = { it.label },
                                    onSelect = { sm -> holder.updateAether { it.copy(scanMode = sm) } },
                                    icon = Icons.Rounded.Radar,
                                )
                                DesktopDropdownButton(
                                    label = "IP",
                                    selectedText = aether.ipVersion.label,
                                    options = IpVersionMode.entries,
                                    selectedItem = aether.ipVersion,
                                    optionLabel = { it.label },
                                    onSelect = { iv -> holder.updateAether { it.copy(ipVersion = iv) } },
                                )
                                DesktopDropdownButton(
                                    label = "Noize",
                                    selectedText = aether.noizeProfile.label,
                                    options = AetherNoizeProfile.entries,
                                    selectedItem = aether.noizeProfile,
                                    optionLabel = { it.label },
                                    onSelect = { nz -> holder.updateAether { it.copy(noizeProfile = nz) } },
                                    icon = Icons.Rounded.Shield,
                                )
                            }
                            DesktopSwitchRow(
                                title = dtr("Auto-Scan Diverse Endpoint", "اسکن خودکار و متنوع اندپوینت"),
                                checked = aether.scanForEndpoint,
                                onCheckedChange = { c -> holder.updateAether { it.copy(scanForEndpoint = c) } },
                            )
                            if (!aether.scanForEndpoint || aether.endpointIp.isNotBlank()) {
                                var endpointIpDraft by remember { mutableStateOf(aether.endpointIp) }
                                LaunchedEffect(aether.endpointIp) {
                                    if (endpointIpDraft != aether.endpointIp) endpointIpDraft = aether.endpointIp
                                }
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = endpointIpDraft,
                                            onValueChange = { v ->
                                                val clean = v.replace(Regex("[\\r\\n\\t ]+"), "").take(128)
                                                endpointIpDraft = clean
                                                holder.updateAether { it.copy(endpointIp = clean, scanForEndpoint = clean.isBlank()) }
                                            },
                                            label = { Text(dtr("Saved Endpoint IP", "آی‌پی اندپوینت")) },
                                            trailingIcon = if (endpointIpDraft.isNotBlank()) {
                                                {
                                                    IconButton(onClick = {
                                                        endpointIpDraft = ""
                                                        holder.clearAppliedEndpointIp()
                                                    }) {
                                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear IP", modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                            } else null,
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                            modifier = Modifier.weight(1.5f),
                                        )
                                        var endpointPortDraft by remember { mutableStateOf(aether.endpointPort.toString()) }
                                        LaunchedEffect(aether.endpointPort) {
                                            if (endpointPortDraft.toIntOrNull() != aether.endpointPort) {
                                                endpointPortDraft = aether.endpointPort.toString()
                                            }
                                        }
                                        OutlinedTextField(
                                            value = endpointPortDraft,
                                            onValueChange = { v ->
                                                val digits = v.filter(Char::isDigit).take(5)
                                                endpointPortDraft = digits
                                                digits.toIntOrNull()?.takeIf { it in 1..65535 }?.let { p ->
                                                    holder.updateAether { it.copy(endpointPort = p) }
                                                }
                                            },
                                            label = { Text(dtr("Port", "پورت")) },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                            modifier = Modifier.weight(0.7f),
                                        )
                                    }
                                }
                            }

                            var masqueSniDraft by remember { mutableStateOf(aether.sni) }
                            LaunchedEffect(aether.sni) {
                                if (masqueSniDraft != aether.sni) masqueSniDraft = aether.sni
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(modifier = Modifier.weight(1.3f)) {
                                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                        OutlinedTextField(
                                            value = masqueSniDraft,
                                            onValueChange = { v ->
                                                val clean = v.replace(Regex("[\\r\\n\\t ]+"), "").take(253)
                                                masqueSniDraft = clean
                                                holder.updateAether { it.copy(sni = clean) }
                                            },
                                            label = { Text("MASQUE SNI (--masque-sni)") },
                                            placeholder = { Text("grok.com / chess.com") },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Ltr),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = {
                                        if (sniScanning) return@OutlinedButton
                                        sniScanning = true
                                        sniStatusMsg = null
                                        sniScope.launch {
                                            try {
                                                val targetIp = aether.endpointIp.ifBlank { aether.lastScannedEndpointIp }
                                                val probeTransport = if (aether.masqueTransport == MasqueTransport.HTTP2) {
                                                    ir.pnifox.core.vpn.MasqueProbeTransport.HTTP2
                                                } else {
                                                    ir.pnifox.core.vpn.MasqueProbeTransport.HTTP3
                                                }
                                                val results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    MasqueSniScanner.scanBestSnis(
                                                        endpointIp = targetIp,
                                                        endpointPort = aether.endpointPort,
                                                        currentSni = aether.sni,
                                                        transport = probeTransport,
                                                    )
                                                }
                                                sniResults = results
                                                val best = results.firstOrNull { it.reachable }
                                                if (best != null) {
                                                    holder.updateAether { it.copy(sni = best.sni) }
                                                    sniStatusMsg = "${best.sni} (${best.latencyMs}ms)"
                                                } else {
                                                    sniStatusMsg = "BLOCKED"
                                                }
                                            } catch (e: CancellationException) {
                                                throw e
                                            } catch (_: Throwable) {
                                                sniStatusMsg = "BLOCKED"
                                            } finally {
                                                sniScanning = false
                                            }
                                        }
                                    },
                                    enabled = !sniScanning,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    if (sniScanning) {
                                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(dtr("Testing...", "در حال تست..."))
                                    } else {
                                        Icon(Icons.Rounded.Radar, null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(dtr("Auto-Test SNI", "تست خودکار SNI"))
                                    }
                                }
                            }
                            if (sniResults.isEmpty()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    MasqueSniScanner.quickSniSuggestions.forEach { presetSni ->
                                        FilterChip(
                                            selected = aether.sni.equals(presetSni, ignoreCase = true),
                                            onClick = { holder.updateAether { it.copy(sni = presetSni) } },
                                            label = { Text(presetSni, style = MaterialTheme.typography.labelSmall) },
                                        )
                                    }
                                }
                            }
                            if (sniStatusMsg != null) {
                                val isBlocked = sniStatusMsg == "BLOCKED"
                                Text(
                                    text = if (isBlocked) { val isH3 = aether.masqueTransport != MasqueTransport.HTTP2; if (isH3) dtr("No clean H3 (QUIC) SNI responded — try HTTP/2 (TCP).", "هیچ SNI بازی روی H3 (QUIC) جواب نداد — HTTP/2 (TCP) را امتحان کنید.") else dtr("No clean H2 (TCP) SNI responded.", "هیچ SNI بازی روی H2 (TCP) جواب نداد.") } else dtr("Best SNI: $sniStatusMsg", "بهترین SNI: $sniStatusMsg"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isBlocked) DesktopSpatialTokens.Warning else DesktopSpatialTokens.Success,
                                )
                            }
                            if (sniResults.isNotEmpty()) {
                                FlowRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    sniResults.take(5).forEach { item ->
                                        FilterChip(
                                            selected = aether.sni.equals(item.sni, ignoreCase = true),
                                            onClick = { holder.updateAether { it.copy(sni = item.sni) } },
                                            label = {
                                                val protoTag = if (item.transport == ir.pnifox.core.vpn.MasqueProbeTransport.HTTP3) "H3" else "H2"
                                                val lbl = when {
                                                    item.reachable -> "${item.sni} ✓ $protoTag ${item.latencyMs}ms"
                                                    item.connectStatusCode != null -> "${item.sni} ✕ CONNECT ${item.connectStatusCode}"
                                                    item.tlsOnlyReachable -> "${item.sni} ⚠ فقط TLS"
                                                    else -> "${item.sni} ✕"
                                                }
                                                Text(lbl, style = MaterialTheme.typography.labelSmall)
                                            },
                                        )
                                    }
                                }
                            }
                            DesktopSwitchRow(
                                title = dtr("Fragment TLS ClientHello", "تکه‌تکه کردن TLS (Fragment)"),
                                checked = aether.fragmentEnabled,
                                onCheckedChange = { c -> holder.updateAether { it.copy(fragmentEnabled = c) } },
                            )
                            DesktopSwitchRow(
                                title = dtr("Enable ECH (Default Off)", "فعال‌سازی ECH (پیش‌فرض خاموش)"),
                                checked = aether.echEnabled,
                                onCheckedChange = { c -> holder.updateAether { it.copy(echEnabled = c) } },
                            )
                            if (aether.echEnabled) {
                                DesktopSwitchRow(
                                    title = dtr("Smart ECH Bootstrap (DoH/DoT/53)", "دریافت هوشمند ECH"),
                                    checked = aether.smartEchBootstrap,
                                    onCheckedChange = { c -> holder.updateAether { it.copy(smartEchBootstrap = c) } },
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedButton(
                                        onClick = { holder.fetchEchConfigNow() },
                                        enabled = !state.isFetchingEch,
                                        shape = RoundedCornerShape(10.dp),
                                    ) {
                                        if (state.isFetchingEch) CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text(dtr("Fetch ECH Now", "دریافت ECH"))
                                    }
                                    if (aether.echBase64Override.isNotBlank()) {
                                        DesktopBadgePill(
                                            text = dtr("ECH Ready ✓", "ECH آماده ✓"),
                                            containerColor = Color(0xFF10B981).copy(alpha = 0.16f),
                                            contentColor = Color(0xFF10B981),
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
}

@Composable
private fun DesktopBeginnerGoalTile(
    title: String,
    subtitle: String,
    accent: Color,
    selected: Boolean,
    onClick: () -> Unit,
    leadingIcon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(
            width = if (selected) 1.6.dp else 1.dp,
            color = if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                leadingIcon()
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ServersDesktopTab(
    state: DesktopUiState,
    holder: DesktopStateHolder,
) {
    val clipboard = LocalClipboardManager.current
    val persisted = state.persisted
    val app = persisted.appSettings
    val activeProfile = persisted.profiles.firstOrNull { it.id == app.activeProfileId }
    val isConnected = state.tunnelState is TunnelState.Connected && state.tunnelState.section == ActiveSectionEngine.SERVER
    val isConnecting = state.tunnelState is TunnelState.Connecting && state.tunnelState.section == ActiveSectionEngine.SERVER

    var showImportDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var psiphonCountryProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var sharingProfile by remember { mutableStateOf<ProxyProfile?>(null) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var backupQrToken by remember { mutableStateOf("") }
    var backupJsonText by remember { mutableStateOf("") }
    var backupPasteInput by remember { mutableStateOf("") }
    val serversScope = rememberCoroutineScope()

    DesktopScrollableLazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            val showTunHint = state.persisted.windowsTunnelMode == WindowsTunnelMode.SYSTEM_PROXY && !state.persisted.tunPromptDismissed
            DesktopCard(highlighted = isConnected || isConnecting) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        DesktopFoxMascot(
                            tunnelState = state.tunnelState,
                            section = ActiveSectionEngine.SERVER,
                            onFallbackSystemProxy = { holder.connectViaSystemProxyFallback(ActiveSectionEngine.SERVER) },
                            onRestartAdmin = { holder.relaunchAsAdmin() },
                            showTunSuggestion = showTunHint,
                            onEnableTunMode = { holder.enableTunAndReconnect(ActiveSectionEngine.SERVER) },
                            onDismissTunSuggestion = { holder.dismissTunSuggestion() },
                            onRecoveryAction = holder::applyRecoveryAction,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = activeProfile?.let { "${it.name} (${it.address}:${it.port})" }
                                ?: dtr("No server selected", "سروری انتخاب نشده است"),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Spacer(Modifier.width(16.dp))
                    DesktopConnectButton(
                        isConnected = isConnected,
                        isConnecting = isConnecting,
                        onClick = { holder.toggleConnect(ActiveSectionEngine.SERVER) },
                    )
                }
                Spacer(Modifier.height(10.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopPrimaryButton(
                        text = dtr("Import Config", "ورود کانفیگ"),
                        icon = Icons.Rounded.Add,
                        onClick = { showImportDialog = true },
                    )
                    DesktopSecondaryButton(
                        text = dtr("Backup / QR", "بکاپ QR / JSON"),
                        icon = Icons.Rounded.QrCode2,
                        accentTint = DesktopSpatialTokens.AccentCyan,
                        onClick = {
                            backupPasteInput = ""
                            showBackupDialog = true
                            serversScope.launch {
                                val (token, jsonStr) = withContext(Dispatchers.Default) {
                                    holder.exportBackupQrToken() to holder.exportBackupJson()
                                }
                                backupQrToken = token
                                backupJsonText = jsonStr
                            }
                        },
                    )
                    OutlinedButton(onClick = { showSubDialog = true }, shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.Link, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(dtr("Add Sub", "افزودن ساب"))
                    }
                    OutlinedButton(onClick = { holder.refreshAllSubscriptions() }, enabled = !state.isSyncingSubs, shape = RoundedCornerShape(10.dp)) {
                        if (state.isSyncingSubs) CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(if (state.isSyncingSubs) dtr("Syncing...", "دریافت...") else dtr("Sync Subs", "بروزرسانی ساب"))
                    }
                    OutlinedButton(
                        onClick = { holder.pingAllProfiles(useRealDelay = false) },
                        enabled = !state.isTestingAllServers && persisted.profiles.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.NetworkCheck, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(dtr("TCP Ping", "پینگ TCP"))
                    }
                    OutlinedButton(
                        onClick = { holder.pingAllProfiles(useRealDelay = true) },
                        enabled = persisted.profiles.isNotEmpty(),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        if (state.isTestingAllServers) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Speed, null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(if (state.isTestingAllServers) dtr("Stop Test", "توقف تست") else dtr("Real Delay 204", "پینگ واقعی ۲۰۴"))
                    }
                    OutlinedButton(
                        onClick = { holder.sortProfilesByFastest() },
                        enabled = persisted.profiles.size > 1,
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.SwapVert, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(dtr("Sort Fast", "مرتب‌سازی"))
                    }
                    OutlinedButton(
                        onClick = { holder.removeDeadProfiles() },
                        enabled = persisted.profiles.any { (it.lastPingMs ?: 0) < 0 },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(dtr("Prune Dead", "حذف خراب‌ها"))
                    }
                    OutlinedButton(onClick = { holder.importPublicFreeConfigs() }, enabled = !state.isSyncingSubs, shape = RoundedCornerShape(10.dp)) {
                        Text(dtr("4 Working Servers", "۴ سرور سالم"))
                    }
                    OutlinedButton(onClick = { holder.deleteAllProfiles() }, enabled = persisted.profiles.isNotEmpty(), shape = RoundedCornerShape(10.dp)) {
                        Icon(Icons.Rounded.DeleteOutline, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(dtr("Delete All", "حذف همه"), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        if (persisted.subscriptions.isNotEmpty()) {
            item {
                DesktopCard(padding = 10.dp) {
                    Text(dtr("Subscriptions (${persisted.subscriptions.size})", "لینک‌های اشتراک (${persisted.subscriptions.size})"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    persisted.subscriptions.forEach { sub ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(sub.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text("${sub.profileCount} servers • ${sub.url}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { holder.syncSingleSubscription(sub) }, enabled = !state.isSyncingSubs, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.Refresh, contentDescription = "Sync Subscription", modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { holder.deleteSubscription(sub.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete Subscription", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        if (persisted.profiles.isEmpty()) {
            item {
                DesktopEmptyState(
                    icon = Icons.Rounded.Dns,
                    title = dtr("No server configs yet", "هنوز سروری اضافه نشده است"),
                    subtitle = dtr(
                        "Click 'Import Config' or restore a pnifox cross-device JSON/QR backup to add VLESS, Reality, VMess, Trojan, Hy2, WireGuard, or JSON.",
                        "روی «ورود کانفیگ» کلیک کنید یا بکاپ JSON/QR خود را از اندروید بازیابی نمایید.",
                    ),
                    actionLabel = dtr("Import Config", "ورود کانفیگ"),
                    onAction = { showImportDialog = true },
                )
            }
        } else {
            items(persisted.profiles, key = { it.id }) { profile ->
                val selected = profile.id == app.activeProfileId
                val isPinging = profile.id in state.pingingProfileIds
                DesktopCard(
                    highlighted = selected,
                    containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else DesktopSpatialTokens.GlassSurface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { holder.selectProfile(profile) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .width(3.5.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                MaterialTheme.colorScheme.primary,
                                                DesktopSpatialTokens.AccentCyan,
                                            ),
                                        ),
                                    ),
                            )
                            Spacer(Modifier.width(10.dp))
                        }
                        val serverCountry = remember(profile.name) {
                            CountryFlagHelper.extractCountryCode(profile.name)
                        }
                        if (serverCountry != null) {
                            DesktopCountryFlag(
                                locationOrCode = serverCountry,
                                width = 22.dp,
                                height = 15.dp,
                            )
                            Spacer(Modifier.width(7.dp))
                        }
                        DesktopBadgePill(
                            text = profile.protocol.displayName,
                            containerColor = if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(profile.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                text = if (profile.spoofLocalhost40443) {
                                    "127.0.0.1:40443 <- ${profile.address}:${profile.port}"
                                } else {
                                    "${profile.address}:${profile.port} • ${profile.transport.uppercase()}"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        val pingLabel = when {
                            isPinging -> dtr("Testing...", "در حال تست...")
                            profile.lastPingMs == null -> if (selected) dtr("Active", "فعال") else ""
                            profile.lastPingMs!! < 0 -> dtr("Timeout", "تایم‌اوت")
                            else -> "${profile.lastPingMs} ms"
                        }
                        if (pingLabel.isNotBlank()) {
                            val pingColor = when {
                                isPinging -> DesktopSpatialTokens.AccentCyan
                                (profile.lastPingMs ?: 0) in 1..250 -> DesktopSpatialTokens.Success
                                (profile.lastPingMs ?: 0) > 250 -> DesktopSpatialTokens.Warning
                                (profile.lastPingMs ?: 0) < 0 -> DesktopSpatialTokens.Error
                                else -> MaterialTheme.colorScheme.primary
                            }
                            DesktopBadgePill(
                                text = pingLabel,
                                containerColor = pingColor.copy(alpha = 0.16f),
                                contentColor = pingColor,
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        FilterChip(
                            selected = profile.spoofLocalhost40443,
                            onClick = { holder.toggleSpoof(profile) },
                            label = { Text("Spoof 40443", style = MaterialTheme.typography.labelSmall) },
                        )
                        IconButton(onClick = { holder.pingProfile(profile) }, enabled = !isPinging) {
                            if (isPinging) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            else Icon(Icons.Rounded.Speed, "Real Ping")
                        }
                        IconButton(onClick = { sharingProfile = profile }) { Icon(Icons.Rounded.Share, "Share / Export") }
                        IconButton(onClick = { editingProfile = profile }) { Icon(Icons.Rounded.Edit, "Edit") }
                        IconButton(onClick = { holder.togglePin(profile) }) {
                            Icon(Icons.Rounded.PushPin, "Pin", tint = if (profile.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { holder.deleteProfile(profile.id) }) { Icon(Icons.Rounded.DeleteOutline, "Delete") }
                    }
                    val aetherPayload = remember(profile.protocol, profile.rawUri) {
                        if (profile.protocol == ProxyProtocol.AETHER) {
                            ShareLinkParser.decodeAetherSharePayload(profile.rawUri)
                        } else {
                            null
                        }
                    }
                    if (aetherPayload != null && !aetherPayload.psiphonMode.isStandalone) {
                        val isFaDesk = state.persisted.appSettings.language == AppLanguage.PERSIAN
                        val activeRegion = PnifoxRegionsCatalog.findByCode(aetherPayload.psiphonExitCountry)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            FilterChip(
                                selected = aetherPayload.psiphonEnabled,
                                onClick = {
                                    holder.updateAetherPsiphonChain(
                                        profile,
                                        !aetherPayload.psiphonEnabled,
                                        aetherPayload.psiphonExitCountry.ifBlank { "AUTO" },
                                    )
                                },
                                label = {
                                    Text(
                                        text = if (aetherPayload.psiphonEnabled) {
                                            dtr("Psiphon Chain: ON", "زنجیره سایفون: روشن")
                                        } else {
                                            dtr("+ Chain Psiphon", "+ زنجیره سایفون")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                            if (aetherPayload.psiphonEnabled) {
                                FilterChip(
                                    selected = true,
                                    onClick = { psiphonCountryProfile = profile },
                                    leadingIcon = {
                                        DesktopCountryFlag(
                                            locationOrCode = activeRegion.code,
                                            width = 18.dp,
                                            height = 13.dp,
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = if (isFaDesk) "${activeRegion.nameFa} (${activeRegion.code})" else "${activeRegion.nameEn} (${activeRegion.code})",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    psiphonCountryProfile?.let { targetProfile ->
        val currentPayload = ShareLinkParser.decodeAetherSharePayload(targetProfile.rawUri)
        val isFaDlg = state.persisted.appSettings.language == AppLanguage.PERSIAN
        val regions = PnifoxRegionsCatalog.psiphonOnly()
        AlertDialog(
            onDismissRequest = { psiphonCountryProfile = null },
            title = {
                Text(
                    text = dtr("Exit Country for ${targetProfile.name}", "کشور خروجی برای ${targetProfile.name}"),
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                DesktopScrollableColumn(
                    modifier = Modifier.fillMaxWidth().height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    regions.forEach { reg ->
                        val isCurrent = reg.code.equals(currentPayload?.psiphonExitCountry ?: "AUTO", ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    holder.updateAetherPsiphonChain(targetProfile, true, reg.code)
                                    psiphonCountryProfile = null
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                DesktopCountryFlag(locationOrCode = reg.code, width = 24.dp, height = 17.dp)
                                Text(
                                    text = if (isFaDlg) reg.nameFa else reg.nameEn,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = reg.code,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { psiphonCountryProfile = null }) {
                    Text(dtr("Close", "بستن"))
                }
            },
        )
    }

    if (showBackupDialog) {
        val qrMatrix by produceState<List<BooleanArray>?>(initialValue = null, backupQrToken) {
            value = if (backupQrToken.isBlank() || backupQrToken.length > 2900) {
                null
            } else {
                withContext(Dispatchers.Default) {
                    runCatching { ConfigBackupCodec.generateQrMatrix(backupQrToken, 220) }.getOrNull()
                }
            }
        }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text(dtr("Cross-Device Backup (QR / JSON)", "بکاپ و همگام‌سازی (QR / JSON)"), fontWeight = FontWeight.Bold) },
            text = {
                DesktopScrollableColumn(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    val renderedQr = qrMatrix
                    if (renderedQr != null && backupQrToken.length <= 2900) {
                        DesktopQrMatrixCanvas(matrix = renderedQr, size = 196.dp)
                        Text(
                            text = dtr("Scan this QR using pnifox on Android to transfer all servers & rulesets.", "این کد QR را با اپلیکیشن اندروید pnifox اسکن کنید تا سرورها منتقل شوند."),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = dtr("Backup size is large for 1 QR code — copy token or JSON below.", "حجم بکاپ برای یک QR زیاد است؛ توکن یا JSON زیر را کپی کنید."),
                            style = MaterialTheme.typography.labelSmall,
                            color = DesktopSpatialTokens.Warning,
                        )
                    }
                    DesktopTechnicalCopyRow(
                        label = dtr("Compact Token (pnifox://backup/...)", "توکن فشرده بکاپ"),
                        value = backupQrToken,
                    )
                    val jsonCopiedBanner = dtr("Full JSON backup copied to clipboard.", "بکاپ کامل JSON در کلیپ‌بورد کپی شد.")
                    DesktopSecondaryButton(
                        text = dtr("Copy Full JSON", "کپی کامل JSON بکاپ"),
                        icon = Icons.Rounded.ContentCopy,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            runCatching { clipboard.setText(AnnotatedString(backupJsonText)) }
                            holder.setBanner(jsonCopiedBanner)
                        },
                    )
                    DesktopSettingDivider()
                    OutlinedTextField(
                        value = backupPasteInput,
                        onValueChange = { backupPasteInput = it },
                        label = { Text(dtr("Paste JSON or pnifox://backup token", "جای‌گذاری JSON یا توکن بکاپ")) },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                DesktopPrimaryButton(
                    text = dtr("Restore Backup", "بازیابی بکاپ"),
                    enabled = backupPasteInput.isNotBlank(),
                    onClick = {
                        holder.importBackup(backupPasteInput)
                        showBackupDialog = false
                    },
                )
            },
            dismissButton = {
                TextButton(onClick = { showBackupDialog = false }) { Text(dtr("Close", "بستن")) }
            },
        )
    }

    if (showImportDialog) {
        var raw by remember { mutableStateOf(runCatching { clipboard.getText()?.text }.getOrNull().orEmpty()) }
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text(dtr("Import Configs or Subscription", "ورود کانفیگ یا لینک اشتراک")) },
            text = {
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it },
                    label = { Text("vless://, vmess://, trojan://, hy2://, https://..., JSON") },
                    minLines = 5,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(onClick = { holder.importServerConfigs(raw); showImportDialog = false }) { Text(dtr("Import", "ثبت")) }
            },
            dismissButton = { TextButton(onClick = { showImportDialog = false }) { Text(dtr("Cancel", "انصراف")) } },
        )
    }

    if (showSubDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showSubDialog = false },
            title = { Text(dtr("Add Subscription URL", "افزودن لینک اشتراک")) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(dtr("Name", "نام")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("https://...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { holder.addSubscription(name, url); showSubDialog = false }) { Text(dtr("Save & Sync", "ذخیره")) }
            },
            dismissButton = { TextButton(onClick = { showSubDialog = false }) { Text(dtr("Cancel", "انصراف")) } },
        )
    }

    sharingProfile?.let { profile ->
        var shareTab by remember(profile.id) { mutableStateOf(0) }
        val shareUri = remember(profile) { ConfigShareExporter.exportUri(profile) }
        val exportedJson = remember(profile, app) { ConfigShareExporter.exportCoreJson(profile, app) }
        val uriCopiedMsg = dtr("Config URI copied.", "لینک کانفیگ کپی شد.")
        val jsonCopiedMsg = dtr("JSON config copied.", "خروجی JSON کپی شد.")
        val qrMatrix = remember(shareUri) {
            if (shareUri.length <= 2400) runCatching { ConfigBackupCodec.generateQrMatrix(shareUri, 220) }.getOrNull() else null
        }
        AlertDialog(
            onDismissRequest = { sharingProfile = null },
            title = { Text(dtr("Share / Export: ${profile.name}", "اشتراک‌گذاری: ${profile.name}"), fontWeight = FontWeight.Bold) },
            text = {
                DesktopScrollableColumn(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = shareTab == 0, onClick = { shareTab = 0 }, label = { Text(dtr("URI Link", "لینک")) }, modifier = Modifier.weight(1f))
                        FilterChip(selected = shareTab == 1, onClick = { shareTab = 1 }, label = { Text(dtr("QR Code", "کد QR")) }, modifier = Modifier.weight(1f))
                        FilterChip(selected = shareTab == 2, onClick = { shareTab = 2 }, label = { Text("JSON") }, modifier = Modifier.weight(1f))
                    }
                    when (shareTab) {
                        0 -> {
                            OutlinedTextField(value = shareUri, onValueChange = {}, readOnly = true, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth())
                            Button(
                                onClick = {
                                    runCatching { clipboard.setText(AnnotatedString(shareUri)) }
                                    holder.setBanner(uriCopiedMsg)
                                    sharingProfile = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(dtr("Copy Standard URI", "کپی لینک استاندارد"))
                            }
                        }
                        1 -> {
                            if (qrMatrix != null) {
                                DesktopQrMatrixCanvas(matrix = qrMatrix, size = 210.dp)
                                Text(dtr("Scan with phone to import directly.", "با گوشی اسکن کن تا کانفیگ مستقیم اضافه بشه."), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Text(dtr("Config too large for QR — copy URI or JSON.", "کانفیگ برای QR بزرگ است؛ از تب لینک یا JSON استفاده کنید."), style = MaterialTheme.typography.labelSmall, color = DesktopSpatialTokens.Warning)
                            }
                        }
                        else -> {
                            Text(dtr("Full ${exportedJson.engineLabel}", "خروجی کامل ${exportedJson.engineLabel}"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(
                                value = exportedJson.json,
                                onValueChange = {},
                                readOnly = true,
                                minLines = 5,
                                maxLines = 10,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(
                                onClick = {
                                    runCatching { clipboard.setText(AnnotatedString(exportedJson.json)) }
                                    holder.setBanner(jsonCopiedMsg)
                                    sharingProfile = null
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Rounded.Code, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(dtr("Copy ${exportedJson.engineLabel}", "کپی ${exportedJson.engineLabel}"))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { sharingProfile = null }) { Text(dtr("Close", "بستن")) } },
        )
    }

    editingProfile?.let { target ->
        val isJson = remember(target.id, target.rawUri) { target.rawUri.trimStart().startsWith("{") }
        var useRaw by remember { mutableStateOf(false) }
        var name by remember(target.id) { mutableStateOf(target.name) }
        var address by remember(target.id) { mutableStateOf(target.address) }
        var portText by remember(target.id) { mutableStateOf(target.port.toString()) }
        var secret by remember(target.id) { mutableStateOf(target.secret) }
        var sni by remember(target.id) { mutableStateOf(target.sni) }
        var fakeSni by remember(target.id) { mutableStateOf(target.spoofFakeSni) }
        var transport by remember(target.id) { mutableStateOf(target.transport) }
        var path by remember(target.id) { mutableStateOf(target.pathOrServiceName) }
        var fp by remember(target.id) { mutableStateOf(target.tlsFingerprint) }
        var pubKey by remember(target.id) { mutableStateOf(target.realityPublicKey) }
        var shortId by remember(target.id) { mutableStateOf(target.realityShortId) }
        var fragment by remember(target.id) { mutableStateOf(target.fragmentEnabled) }
        var spoof by remember(target.id) { mutableStateOf(target.spoofLocalhost40443) }
        var rawJson by remember(target.id) { mutableStateOf(if (isJson) ShareLinkParser.formatPrettyJson(target.rawUri) else "") }
        var jsonErr by remember { mutableStateOf<String?>(null) }

        AlertDialog(
            onDismissRequest = { editingProfile = null },
            title = { Text(dtr("Edit Server & SNI Config", "ویرایش کانفیگ و SNI"), fontWeight = FontWeight.Bold) },
            text = {
                DesktopScrollableColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (isJson) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !useRaw, onClick = { useRaw = false }, label = { Text(dtr("Quick Fields", "ویرایش سریع")) })
                            FilterChip(selected = useRaw, onClick = { useRaw = true }, label = { Text("Raw JSON") })
                        }
                    }
                    if (isJson && useRaw) {
                        OutlinedTextField(
                            value = rawJson,
                            onValueChange = { rawJson = it; jsonErr = null },
                            label = { Text("Xray / MASQUE JSON") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            minLines = 10,
                            maxLines = 16,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        jsonErr?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
                    } else {
                        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(dtr("Name", "نام")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text(dtr("Address", "آدرس")) }, singleLine = true, modifier = Modifier.weight(1.6f))
                            OutlinedTextField(value = portText, onValueChange = { portText = it.filter(Char::isDigit) }, label = { Text(dtr("Port", "پورت")) }, singleLine = true, modifier = Modifier.weight(0.9f))
                        }
                        OutlinedTextField(value = sni, onValueChange = { sni = it }, label = { Text("SNI") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        if (spoof || !isJson) {
                            OutlinedTextField(value = fakeSni, onValueChange = { fakeSni = it }, label = { Text(dtr("SNI Spoof 40443 Fake SNI", "SNI جعلی برای 40443")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        }
                        OutlinedTextField(value = secret, onValueChange = { secret = it }, label = { Text(dtr("UUID / Password", "کلید / رمز")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = transport, onValueChange = { transport = it }, label = { Text(dtr("Transport", "انتقال")) }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = fp, onValueChange = { fp = it }, label = { Text("Fingerprint") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text(dtr("Path / ServiceName", "مسیر")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = pubKey, onValueChange = { pubKey = it }, label = { Text("Reality PubKey") }, singleLine = true, modifier = Modifier.weight(1.4f))
                            OutlinedTextField(value = shortId, onValueChange = { shortId = it }, label = { Text("ShortId") }, singleLine = true, modifier = Modifier.weight(0.8f))
                        }
                        DesktopSwitchRow(dtr("TLS Fragment", "قطعه‌قطعه کردن TLS"), checked = fragment, onCheckedChange = { fragment = it })
                        if (!isJson) {
                            DesktopSwitchRow(dtr("Enable SNI Spoof 40443", "فعال‌سازی SNI Spoof 40443"), checked = spoof, onCheckedChange = { spoof = it })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isJson && useRaw) {
                            holder.saveRawJsonEdit(target, rawJson)
                                .onSuccess { editingProfile = null }
                                .onFailure { jsonErr = it.message }
                        } else {
                            holder.saveQuickEdit(
                                existing = target,
                                name = name,
                                address = address,
                                port = portText.toIntOrNull()?.coerceIn(1, 65535) ?: target.port,
                                secret = secret,
                                sni = sni,
                                transport = transport,
                                pathOrServiceName = path,
                                tlsFingerprint = fp,
                                realityPublicKey = pubKey,
                                realityShortId = shortId,
                                fragmentEnabled = fragment,
                                spoofLocalhost40443 = spoof,
                                spoofFakeSni = fakeSni,
                            )
                            editingProfile = null
                        }
                    },
                ) { Text(dtr("Save", "ذخیره")) }
            },
            dismissButton = { TextButton(onClick = { editingProfile = null }) { Text(dtr("Cancel", "انصراف")) } },
        )
    }
}
