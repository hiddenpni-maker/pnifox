package ir.pnifox.feature.stats

import android.widget.Toast
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.core.model.TrafficChartPoint
import ir.pnifox.core.model.TrafficTimeframe
import ir.pnifox.core.ui.LocalAppLanguage
import ir.pnifox.core.ui.LocalTouchExplorationEnabled
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.ResponsiveScreenContainer
import ir.pnifox.core.ui.formatBytes
import ir.pnifox.core.ui.formatSpeedBps
import ir.pnifox.core.ui.responsiveListPadding
import ir.pnifox.core.ui.tr
import ir.pnifox.core.vpn.BufferbloatGrade
import ir.pnifox.core.vpn.NetworkQualityTier
import ir.pnifox.core.vpn.SpeedTestMode
import ir.pnifox.core.vpn.SpeedTestPhase
import ir.pnifox.core.vpn.SpeedTestServer
import ir.pnifox.core.vpn.SpeedTestSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin

private val SpeedStageBg = Color(0xFF141A24)
private val SpeedCardBg = Color(0xFF1C2331)
private val SpeedCyan = Color(0xFF32D5EE)
private val SpeedBlue = Color(0xFF278CFF)
private val SpeedPurple = Color(0xFFA78BFA)
private val SpeedPink = Color(0xFF38BDF8)
private val SpeedAmber = Color(0xFFF4B65B)
private val SpeedGreen = Color(0xFF35C98A)
private val SpeedRed = Color(0xFFF87171)

@Composable
fun StatsRoute(
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    var confirmReset by remember { mutableStateOf(false) }
    var showIranRadar by remember { mutableStateOf(false) }

    LaunchedEffect(showIranRadar) {
        if (showIranRadar && state.iranRadar.lastUpdatedEpochMs == 0L && !state.iranRadar.isScanning) {
            viewModel.refreshIranRadar()
        }
    }

    val (selectedRx, selectedTx) = when (state.timeframe) {
        TrafficTimeframe.SESSION -> state.summary.sessionRxBytes to state.summary.sessionTxBytes
        TrafficTimeframe.DAILY -> state.summary.todayRxBytes to state.summary.todayTxBytes
        TrafficTimeframe.WEEKLY -> state.summary.weekRxBytes to state.summary.weekTxBytes
        TrafficTimeframe.MONTHLY -> state.summary.monthRxBytes to state.summary.monthTxBytes
    }

    ResponsiveScreenContainer { metrics ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = responsiveListPadding(metrics),
            verticalArrangement = Arrangement.spacedBy(metrics.sectionSpacing),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (showIranRadar) {
                            tr("Iran Internet Radar", "رادار اینترنت ایران")
                        } else {
                            tr("Speed Test & Traffic", "تست سرعت و آمار")
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                    )
                    if (!showIranRadar) {
                        OutlinedButton(onClick = { confirmReset = true }) {
                            Text(tr("Reset", "بازنشانی"), maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false)
                        }
                    }
                }
            }

            item {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            selected = !showIranRadar,
                            onClick = { showIranRadar = false },
                            label = { Text(tr("Speed & Traffic", "تست سرعت و آمار"), maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                        )
                    }
                    item {
                        FilterChip(
                            selected = showIranRadar,
                            onClick = { showIranRadar = true },
                            label = { Text(tr("Iran Radar", "رادار اینترنت"), maxLines = 1, overflow = TextOverflow.Ellipsis, softWrap = false) },
                        )
                    }
                }
            }

            if (showIranRadar) {
                item {
                    val radarCopiedLabel = tr("Iran Radar report copied.", "گزارش رادار اینترنت کپی شد.")
                    IranRadarAndroidContent(
                        snap = state.iranRadar,
                        isFa = isFa,
                        cardPadding = metrics.cardPadding,
                        onRefresh = viewModel::refreshIranRadar,
                        onCopyReport = { report ->
                            clipboard.setText(AnnotatedString(report))
                            Toast.makeText(context, radarCopiedLabel, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            } else {
                item {
                    val copiedLabel = tr("Speed test report copied.", "گزارش تست سرعت کپی شد.")
                    OoklaStyleSpeedTestCard(
                        snap = state.speedTest,
                        history = state.speedTestHistory,
                        isFa = isFa,
                        onSelectMode = viewModel::selectSpeedTestMode,
                        onSelectServer = viewModel::selectSpeedTestServer,
                        onSelectHistory = viewModel::viewHistorySnapshot,
                        onClearHistory = viewModel::clearSpeedTestHistory,
                        onCopyReport = { report ->
                            clipboard.setText(AnnotatedString(report))
                            Toast.makeText(context, copiedLabel, Toast.LENGTH_SHORT).show()
                        },
                        onToggleRun = viewModel::startOrStopSpeedTest,
                    )
                }

                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(TrafficTimeframe.entries) { tf ->
                            FilterChip(
                                selected = state.timeframe == tf,
                                onClick = { viewModel.selectTimeframe(tf) },
                                label = { Text(if (isFa) tf.labelFa else tf.labelEn) },
                            )
                        }
                    }
                }

                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val tfLabel = if (isFa) state.timeframe.labelFa else state.timeframe.labelEn
                        PnifoxCard(modifier = Modifier.weight(1f), contentPadding = metrics.cardPadding) {
                            Text(tr("Download ($tfLabel)", "دانلود ($tfLabel)"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Text(formatBytes(selectedRx), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, color = SpeedGreen)
                            Text("Rate: ${formatSpeedBps(state.summary.rxSpeedBps)}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        PnifoxCard(modifier = Modifier.weight(1f), contentPadding = metrics.cardPadding) {
                            Text(tr("Upload ($tfLabel)", "آپلود ($tfLabel)"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Text(formatBytes(selectedTx), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"), fontWeight = FontWeight.Bold, color = SpeedCyan)
                            Text("Rate: ${formatSpeedBps(state.summary.txSpeedBps)}", style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                item {
                    PnifoxCard(contentPadding = metrics.cardPadding) {
                        PnifoxSectionLabel(title = tr("7-Day Usage History", "نمودار مصرف ۷ روز گذشته"))
                        Spacer(Modifier.height(12.dp))
                        TrafficSevenDayChart(points = state.summary.chartPoints)
                    }
                }
            }
        }
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(tr("Reset all traffic statistics?", "پاک‌کردن تمام آمار مصرف؟")) },
            text = { Text(tr("Session, daily, weekly, and monthly counters will be cleared.", "سوابق نشست فعلی، روزانه، هفتگی و ماهانه صفر می‌شوند.")) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { viewModel.resetAllStats(); confirmReset = false },
                ) { Text(tr("Reset", "بازنشانی")) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) { Text(tr("Cancel", "انصراف")) }
            },
        )
    }
}

@Composable
private fun OoklaStyleSpeedTestCard(
    snap: SpeedTestSnapshot,
    history: List<SpeedTestSnapshot>,
    isFa: Boolean,
    onSelectMode: (SpeedTestMode) -> Unit,
    onSelectServer: (SpeedTestServer) -> Unit,
    onSelectHistory: (SpeedTestSnapshot) -> Unit,
    onClearHistory: () -> Unit,
    onCopyReport: (String) -> Unit,
    onToggleRun: () -> Unit,
) {
    val isIdle = !snap.isRunning && snap.phase == SpeedTestPhase.IDLE && snap.downloadMbps == null && snap.pingMs == null
    val isUpload = snap.phase == SpeedTestPhase.UPLOAD
    val normSpeed = if (snap.liveMbps <= 0.0) 0f else (ln(1.0 + snap.liveMbps) / ln(251.0)).toFloat().coerceIn(0f, 1f)
    val animatedSweep by animateFloatAsState(targetValue = normSpeed, animationSpec = tween(180), label = "ookla_gauge")

    val touchExploration = LocalTouchExplorationEnabled.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED))
    }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            isLifecycleStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    val pulsePhaseState = if (isIdle && !touchExploration && isLifecycleStarted) {
        val pulseTransition = rememberInfiniteTransition(label = "go_pulse")
        pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(animation = tween(1800, easing = LinearEasing), repeatMode = RepeatMode.Restart),
            label = "go_phase",
        )
    } else {
        null
    }

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = SpeedStageBg,
            border = BorderStroke(1.dp, Color(0xFF2A2D4D)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                var showSpeedGuide by remember { mutableStateOf(false) }
                if (showSpeedGuide) {
                    AlertDialog(
                        onDismissRequest = { showSpeedGuide = false },
                        title = { Text(tr("Speed Test Guide", "راهنمای تست سرعت واقعی")) },
                        text = {
                            Text(
                                text = tr(
                                    "• Honest Measurement (Zero Fake Data): Every metric uses real HTTP/TLS wire bytes via OkHttp EventListener. Over VPN SOCKS5, DNS is resolved remotely (ATYP=0x03) to bypass ISP DNS poisoning.\n• International (Cloudflare): Tests speed.cloudflare.com with POP colo & ISP/ASN info.\n• Iran Domestic (Tehran): Tests Tehran mirrors cleanly; Upload is ONLY tested on domestic endpoints (never faked via Cloudflare).\n• Ping & Jitter: Min / Median / Max 1x HTTP RTT + Jitter + Packet Loss %.\n• Bufferbloat (Loaded Ping): Ping under active Download & Upload load graded A+ to F.\n• P90 & Peak: Cloudflare-grade 90th percentile and peak speed.",
                                    "• آمار کاملاً واقعی (بدون عدد دروغین): تمام ارقام مستقیم از بایت‌های واقعی شبکه و زمان HTTP (بدون هندشیک TLS) سنجیده می‌شوند. در حالت VPN، نام دامنه روی SOCKS5 رزولوت می‌شود.\n• سرور بین‌الملل (Cloudflare): تست کلودفلر به همراه کد دیتاسنتر (POP) و ISP خروجی.\n• سرور داخل ایران (تهران): دیتاسنترهای تهران را می‌سنجد و اگر سرور آپلود داخلی پاسخ ندهد، هرگز به شکل پنهانی به کلودفلر وصل نمی‌شود.\n• بافربلوت: پینگ زیر بار دانلود و آپلود با نمره واقعی A+ تا F.",
                                ),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = { showSpeedGuide = false }) {
                                Text(tr("Got it", "متوجه شدم"))
                            }
                        },
                    )
                }

                // Top Brand, Route Pill, Protocol & Copy Report
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        modifier = Modifier.weight(1f).padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            "SPEEDTEST",
                            color = Color.White,
                            fontWeight = FontWeight.Black,
                            letterSpacing = 2.sp,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = SpeedCardBg,
                            border = BorderStroke(1.dp, Color(0xFF2B2F52)),
                            modifier = Modifier.clickable { showSpeedGuide = true },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Info, null, tint = SpeedCyan, modifier = Modifier.size(13.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr("Guide", "راهنما"), color = Color(0xFFCBD5E1), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MobileTagPill(
                            text = if (isFa) snap.routeMode.labelFa else snap.routeMode.labelEn,
                            accent = if (snap.routeMode.isTunneled) SpeedCyan else Color(0xFF94A3B8),
                        )
                        if (snap.phase == SpeedTestPhase.DONE) {
                            IconButton(
                                onClick = { onCopyReport(snap.toShareReport(isFa)) },
                                modifier = Modifier.size(28.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy report", tint = SpeedCyan, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                if (snap.isRunning) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { snap.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (isUpload) SpeedPurple else SpeedCyan,
                        trackColor = Color(0xFF232B3B),
                    )
                }

                Spacer(Modifier.height(10.dp))

                // 3-Column Summary: PING | DOWNLOAD | UPLOAD
                Surface(shape = RoundedCornerShape(14.dp), color = SpeedCardBg, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        OoklaHeaderMetric(
                            label = tr("PING ms", "پینگ ms"),
                            value = snap.pingMs?.toString() ?: "—",
                            accent = SpeedAmber,
                            active = snap.phase == SpeedTestPhase.PING,
                            modifier = Modifier.weight(1f),
                        )
                        OoklaHeaderMetric(
                            label = tr("↓ DOWNLOAD", "↓ دانلود"),
                            value = snap.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                            accent = SpeedCyan,
                            active = snap.phase == SpeedTestPhase.DOWNLOAD,
                            modifier = Modifier.weight(1f),
                        )
                        OoklaHeaderMetric(
                            label = tr("↑ UPLOAD", "↑ آپلود"),
                            value = when {
                                !snap.uploadSupported && !snap.isRunning -> "N/A"
                                snap.uploadMbps != null -> String.format(Locale.US, "%.1f", snap.uploadMbps)
                                else -> "—"
                            },
                            accent = SpeedPurple,
                            active = snap.phase == SpeedTestPhase.UPLOAD,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                Spacer(Modifier.height(16.dp))

                if (isIdle) {
                    val startLabel = tr("Start speed test", "شروع تست سرعت")
                    Box(
                        modifier = Modifier
                            .size(184.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClickLabel = startLabel) { onToggleRun() }
                            .semantics(mergeDescendants = true) {
                                role = Role.Button
                                contentDescription = startLabel
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val r = size.minDimension / 2f
                            val phase = pulsePhaseState?.value ?: 0f
                            val glowAlpha = if (pulsePhaseState != null) {
                                0.35f + 0.45f * (0.5f + 0.5f * sin(phase * 2.0 * PI).toFloat())
                            } else {
                                0.5f
                            }
                            drawCircle(brush = Brush.radialGradient(listOf(SpeedCyan.copy(alpha = glowAlpha * 0.35f), Color.Transparent)), radius = r)
                            drawCircle(brush = Brush.sweepGradient(listOf(SpeedCyan, SpeedBlue, SpeedPurple, SpeedCyan)), radius = r * 0.84f, style = Stroke(width = 4.dp.toPx()))
                            drawCircle(color = SpeedCardBg, radius = r * 0.78f)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("GO", color = Color.White, fontSize = 42.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                            Text(tr("TAP TO START", "شروع تست"), color = SpeedCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    val activeBrush = if (isUpload) Brush.sweepGradient(listOf(SpeedPurple, SpeedPink, SpeedPurple)) else Brush.sweepGradient(listOf(SpeedBlue, SpeedCyan, SpeedCyan))
                    val needleColor = if (isUpload) SpeedPurple else SpeedCyan

                    val gaugeActionDesc = if (snap.isRunning) {
                        tr("Stop speed test", "توقف تست سرعت")
                    } else {
                        tr("Run speed test again", "اجرای مجدد تست سرعت")
                    }
                    Box(
                        modifier = Modifier
                            .size(220.dp)
                            .semantics {
                                role = Role.Button
                                contentDescription = gaugeActionDesc
                            }
                            .clickable(onClick = onToggleRun),
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeW = 14.dp.toPx()
                            val pad = strokeW + 8.dp.toPx()
                            val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                            val topLeft = Offset(pad, pad)
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val outerR = size.minDimension / 2f - 4.dp.toPx()

                            for (t in 0..24) {
                                val rad = Math.toRadians(140.0 + (260.0 * t / 24.0))
                                val isMajor = t % 4 == 0
                                val innerTick = outerR - (if (isMajor) 10.dp.toPx() else 5.dp.toPx())
                                drawLine(
                                    color = if (isMajor) Color(0xFF64748B) else Color(0xFF334155),
                                    start = Offset(cx + (cos(rad) * innerTick).toFloat(), cy + (sin(rad) * innerTick).toFloat()),
                                    end = Offset(cx + (cos(rad) * outerR).toFloat(), cy + (sin(rad) * outerR).toFloat()),
                                    strokeWidth = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                )
                            }
                            drawArc(Color(0xFF262947), 140f, 260f, false, topLeft, arcSize, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                            if (animatedSweep > 0.005f) {
                                drawArc(activeBrush, 140f, 260f * animatedSweep, false, topLeft, arcSize, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                            }
                            val angleRad = Math.toRadians(140.0 + 260.0 * animatedSweep)
                            val needleLen = (arcSize.minDimension / 2f) - 10.dp.toPx()
                            drawLine(needleColor, Offset(cx, cy), Offset(cx + (cos(angleRad) * needleLen).toFloat(), cy + (sin(angleRad) * needleLen).toFloat()), 3.5.dp.toPx(), StrokeCap.Round)
                            drawCircle(needleColor, radius = 6.dp.toPx(), center = Offset(cx, cy))
                            drawCircle(SpeedStageBg, radius = 2.5.dp.toPx(), center = Offset(cx, cy))
                        }

                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 74.dp)) {
                            Text(String.format(Locale.US, "%.1f", snap.liveMbps), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
                            Text("Mbps", color = needleColor, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                    }

                    Text(
                        text = if (isFa) snap.phase.labelFa else snap.phase.labelEn,
                        color = if (snap.phase == SpeedTestPhase.ERROR) SpeedRed else SpeedCyan,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )

                    // Dual Waveform Sparklines (Download + Upload)
                    if (snap.downloadSamples.size >= 2 && snap.uploadSamples.size >= 2 && !snap.isRunning) {
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr("↓ DL Wave", "↓ دانلود"), color = SpeedCyan, style = MaterialTheme.typography.labelSmall)
                                OoklaLiveSparkline(snap.downloadSamples, SpeedCyan, Modifier.fillMaxWidth().height(40.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr("↑ UL Wave", "↑ آپلود"), color = SpeedPurple, style = MaterialTheme.typography.labelSmall)
                                OoklaLiveSparkline(snap.uploadSamples, SpeedPurple, Modifier.fillMaxWidth().height(40.dp))
                            }
                        }
                    } else {
                        val samples = if (isUpload && snap.uploadSamples.size >= 2) snap.uploadSamples else snap.downloadSamples
                        if (samples.size >= 2) {
                            Spacer(Modifier.height(6.dp))
                            OoklaLiveSparkline(samples, if (isUpload) SpeedPurple else SpeedCyan, Modifier.fillMaxWidth().height(44.dp))
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onToggleRun,
                        shape = RoundedCornerShape(24.dp),
                        border = BorderStroke(1.dp, if (snap.isRunning) Color(0xFFEF4444) else SpeedCyan),
                    ) {
                        Text(
                            text = if (snap.isRunning) tr("STOP", "توقف تست") else tr("TEST AGAIN", "تست مجدد"),
                            color = if (snap.isRunning) Color(0xFFEF4444) else SpeedCyan,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                // Server Selector
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SpeedTestServer.entries.forEach { srv ->
                        val selected = snap.server == srv
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) SpeedCyan.copy(alpha = 0.16f) else SpeedCardBg,
                            border = BorderStroke(1.dp, if (selected) SpeedCyan else Color(0xFF2E3256)),
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(enabled = !snap.isRunning) { onSelectServer(srv) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ir.pnifox.core.ui.PnifoxCountryFlag(locationOrCode = srv.flag.ifBlank { srv.labelEn }, width = 18.dp, height = 13.dp)
                                Text(
                                    text = if (isFa) srv.labelFa else srv.labelEn,
                                    color = if (selected) SpeedCyan else Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SpeedTestMode.entries) { m ->
                        FilterChip(
                            selected = snap.mode == m,
                            onClick = { onSelectMode(m) },
                            enabled = !snap.isRunning,
                            label = { Text(if (isFa) m.labelFa else m.labelEn, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }

                // Detailed Cloudflare-grade Telemetry & Bufferbloat Panel
                if (!isIdle) {
                    Spacer(Modifier.height(10.dp))
                    Surface(shape = RoundedCornerShape(12.dp), color = SpeedCardBg, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                                    val srvFlagSource = snap.exitLocation.ifBlank { snap.server.flag.ifBlank { snap.server.labelEn } }
                                    ir.pnifox.core.ui.PnifoxCountryFlag(locationOrCode = srvFlagSource, width = 18.dp, height = 13.dp)
                                    Text(
                                        text = buildString {
                                            append(snap.activeServerLabel.ifBlank { if (isFa) snap.server.labelFa else snap.server.labelEn })
                                            if (snap.coloCode.isNotBlank()) append(" [POP: ${snap.coloCode}]")
                                            if (snap.exitIp.isNotBlank()) {
                                                append(" • ")
                                                append(CountryFlagHelper.formatExitIpPlain(snap.exitIp, snap.exitLocation))
                                            }
                                            if (snap.exitCity.isNotBlank()) append(" (${snap.exitCity})")
                                        },
                                        color = Color.White,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (snap.protocolLabel.isNotBlank()) {
                                    MobileTagPill(snap.protocolLabel.uppercase(Locale.US), Color(0xFF94A3B8))
                                }
                            }

                            if (snap.ispName.isNotBlank()) {
                                Text(snap.ispName, color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }

                            Text(
                                text = "Min ${snap.pingMinMs ?: snap.pingMs ?: "—"}ms • Med ${snap.pingMedianMs ?: "—"}ms • Max ${snap.pingMaxMs ?: "—"}ms • Jitter ${snap.jitterMs ?: "—"}ms • Loss ${snap.packetLossPct}%",
                                color = Color(0xFF94A3B8),
                                style = MaterialTheme.typography.labelSmall,
                            )

                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "↓Load: ${snap.downloadLoadedPingMs?.let { "${it}ms" } ?: "—"}  •  ↑Load: ${snap.uploadLoadedPingMs?.let { "${it}ms" } ?: "—"}",
                                    color = Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                snap.bufferbloatGrade?.let { g ->
                                    MobileTagPill("${tr("Bloat", "بافربلوت")} ${g.grade}", mobileBufferbloatColor(g))
                                }
                            }

                            if (snap.mode.includeThroughput && (snap.downloadedBytes > 0L || snap.uploadedBytes > 0L)) {
                                Text(
                                    text = tr(
                                        "↓ P90 ${fmtMobileMbps(snap.downloadP90Mbps)} • Peak ${fmtMobileMbps(snap.downloadPeakMbps)} (${fmtMobileMb(snap.downloadedBytes)})",
                                        "↓ صدک۹۰ ${fmtMobileMbps(snap.downloadP90Mbps)} • اوج ${fmtMobileMbps(snap.downloadPeakMbps)} (${fmtMobileMb(snap.downloadedBytes)})",
                                    ),
                                    color = SpeedCyan,
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                if (snap.uploadSupported) {
                                    Text(
                                        text = tr(
                                            "↑ P90 ${fmtMobileMbps(snap.uploadP90Mbps)} • Peak ${fmtMobileMbps(snap.uploadPeakMbps)} (${fmtMobileMb(snap.uploadedBytes)})",
                                            "↑ صدک۹۰ ${fmtMobileMbps(snap.uploadP90Mbps)} • اوج ${fmtMobileMbps(snap.uploadPeakMbps)} (${fmtMobileMb(snap.uploadedBytes)})",
                                        ),
                                        color = SpeedPurple,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }

                            snap.qualityVerdict?.let { q ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    MobileQualityPill(Icons.Rounded.PlayCircle, tr("4K Video", "ویدیو 4K"), q.streaming, isFa, Modifier.weight(1f))
                                    MobileQualityPill(Icons.Rounded.SportsEsports, tr("Gaming", "گیمینگ"), q.gaming, isFa, Modifier.weight(1f))
                                    MobileQualityPill(Icons.Rounded.Videocam, tr("Calls", "تماس"), q.videoCalls, isFa, Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                if (!snap.uploadSupported) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tr("Domestic upload server did not accept POST; international upload fallback disabled to preserve accurate local result.", "سرور آپلود داخلی پاسخ نداد؛ برای حفظ صداقت نتیجه داخلی، تست آپلود روی سرور خارجی انجام نشد."),
                        style = MaterialTheme.typography.labelSmall,
                        color = SpeedAmber,
                    )
                }

                if (!snap.errorMessage.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(snap.errorMessage.orEmpty(), style = MaterialTheme.typography.labelSmall, color = SpeedRed)
                }
            }
        }

        if (history.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = SpeedStageBg,
                border = BorderStroke(1.dp, Color(0xFF2A2D4D)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = SpeedCyan, modifier = Modifier.size(16.dp))
                            Text(
                                tr("Recent Speed Tests", "تاریخچه تست‌های اخیر"),
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = onClearHistory, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear history", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                        }
                    }
                    val historyTimeFormat = remember { SimpleDateFormat("HH:mm", Locale.US) }
                    history.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = SpeedCardBg,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelectHistory(item) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val timeStr = if (item.completedAtEpochMs > 0L) {
                                    historyTimeFormat.format(Date(item.completedAtEpochMs))
                                } else {
                                    "—"
                                }
                                Text(
                                    text = "$timeStr • ${if (isFa) item.routeMode.labelFa else item.routeMode.labelEn}",
                                    color = Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${item.pingMs ?: "—"}ms", color = SpeedAmber, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text("↓${item.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"}", color = SpeedCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(if (!item.uploadSupported) "↑N/A" else "↑${item.uploadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"}", color = SpeedPurple, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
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
private fun MobileTagPill(text: String, accent: Color) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
    ) {
        Text(
            text = text,
            color = accent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun MobileQualityPill(
    icon: ImageVector,
    label: String,
    tier: NetworkQualityTier?,
    isFa: Boolean,
    modifier: Modifier = Modifier,
) {
    val tierColor = when (tier) {
        NetworkQualityTier.GREAT -> SpeedGreen
        NetworkQualityTier.GOOD -> SpeedCyan
        NetworkQualityTier.FAIR -> SpeedAmber
        NetworkQualityTier.POOR -> SpeedRed
        null -> Color(0xFF64748B)
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = SpeedStageBg,
        border = BorderStroke(1.dp, tierColor.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null, tint = tierColor, modifier = Modifier.size(15.dp))
            Text(label, color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(tier?.let { if (isFa) it.labelFa else it.labelEn } ?: "—", color = tierColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun OoklaHeaderMetric(
    label: String,
    value: String,
    accent: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = if (active) accent else Color(0xFF94A3B8),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = if (value == "—" || value == "N/A") Color(0xFF64748B) else Color.White,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun OoklaLiveSparkline(
    samples: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        if (samples.size < 2) return@Canvas
        val maxVal = (samples.maxOrNull() ?: 1f).coerceAtLeast(1f)
        val stepX = size.width / (samples.size - 1).coerceAtLeast(1)
        val linePath = Path()
        val fillPath = Path()
        samples.forEachIndexed { idx, v ->
            val x = idx * stepX
            val y = size.height - ((v / maxVal).coerceIn(0f, 1f) * (size.height * 0.85f)) - size.height * 0.08f
            if (idx == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, size.height)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(size.width, size.height)
        fillPath.close()
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(listOf(lineColor.copy(alpha = 0.30f), Color.Transparent)),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun TrafficSevenDayChart(points: List<TrafficChartPoint>) {
    val maxBytes = points.maxOfOrNull { (it.rxBytes + it.txBytes).coerceAtLeast(1L) } ?: 1L
    val rxColor = SpeedGreen
    val txColor = SpeedCyan
    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(modifier = Modifier.fillMaxWidth().height(140.dp).padding(horizontal = 4.dp)) {
            if (points.isEmpty()) return@Canvas
            val slotWidth = size.width / points.size
            val barWidth = (slotWidth * 0.44f).coerceAtLeast(10f)

            points.forEachIndexed { idx, pt ->
                val left = idx * slotWidth + (slotWidth - barWidth) / 2f
                drawRoundRect(color = trackColor, topLeft = Offset(left, 0f), size = Size(barWidth, size.height), cornerRadius = CornerRadius(8f, 8f))
                val rxH = (pt.rxBytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f) * size.height
                val txH = (pt.txBytes.toFloat() / maxBytes.toFloat()).coerceIn(0f, 1f) * size.height
                if (rxH > 1f) drawRoundRect(color = rxColor, topLeft = Offset(left, size.height - rxH), size = Size(barWidth, rxH), cornerRadius = CornerRadius(8f, 8f))
                if (txH > 1f) drawRoundRect(color = txColor, topLeft = Offset(left, (size.height - rxH - txH).coerceAtLeast(0f)), size = Size(barWidth, txH.coerceAtMost(size.height)), cornerRadius = CornerRadius(8f, 8f))
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            points.forEach { pt ->
                Text(text = pt.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun mobileBufferbloatColor(grade: BufferbloatGrade): Color = when (grade) {
    BufferbloatGrade.A_PLUS, BufferbloatGrade.A -> SpeedGreen
    BufferbloatGrade.B -> SpeedCyan
    BufferbloatGrade.C -> SpeedAmber
    BufferbloatGrade.D, BufferbloatGrade.F -> SpeedRed
}

private fun fmtMobileMbps(v: Double?): String = v?.let { String.format(Locale.US, "%.1f Mbps", it) } ?: "—"
private fun fmtMobileMb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
