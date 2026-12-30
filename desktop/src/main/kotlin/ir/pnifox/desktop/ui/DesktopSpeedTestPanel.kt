package ir.pnifox.desktop.ui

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.CountryFlagHelper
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

private val DeskSpeedBg = Color(0xFF141A24)
private val DeskSpeedCard = Color(0xFF1C2331)
private val DeskCyan = Color(0xFF32D5EE)
private val DeskBlue = Color(0xFF278CFF)
private val DeskPurple = Color(0xFFA78BFA)
private val DeskPink = Color(0xFF38BDF8)
private val DeskAmber = Color(0xFFF4B65B)
private val DeskGreen = Color(0xFF35C98A)
private val DeskRed = Color(0xFFF87171)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DesktopSpeedTestCard(
    snap: SpeedTestSnapshot,
    history: List<SpeedTestSnapshot> = emptyList(),
    onSelectMode: (SpeedTestMode) -> Unit,
    onSelectServer: (SpeedTestServer) -> Unit = {},
    onSelectHistory: (SpeedTestSnapshot) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onCopyReport: (String) -> Unit = {},
    onToggleRun: () -> Unit,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val isIdle = !snap.isRunning && snap.phase == SpeedTestPhase.IDLE && snap.downloadMbps == null && snap.pingMs == null
    val isUpload = snap.phase == SpeedTestPhase.UPLOAD
    val safeLiveMbps = if (snap.liveMbps.isFinite() && snap.liveMbps > 0.0) snap.liveMbps else 0.0
    val normSpeed = if (safeLiveMbps <= 0.0) 0f else (ln(1.0 + safeLiveMbps) / ln(251.0)).toFloat().coerceIn(0f, 1f)
    val historyTimeFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }
    val animatedSweep by animateFloatAsState(targetValue = normSpeed, animationSpec = tween(180))

    val isWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val pulsePhaseState = if (isIdle && isWindowFocused) {
        val pulseTransition = rememberInfiniteTransition()
        pulseTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(animation = tween(1800, easing = LinearEasing), repeatMode = RepeatMode.Restart),
        )
    } else {
        null
    }
    val glowAlpha = pulsePhaseState?.let {
        0.35f + 0.45f * (0.5f + 0.5f * sin(it.value * 2.0 * PI).toFloat())
    } ?: 0.5f

    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = DeskSpeedBg,
            border = BorderStroke(1.dp, Color(0xFF2C3545)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // Header row with honest route mode & negotiated wire protocol
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("SPEEDTEST", color = Color.White, fontWeight = FontWeight.Black, letterSpacing = 2.sp, style = MaterialTheme.typography.titleMedium)
                        DesktopInfoPopupButton(
                            title = dtr("Speed Test Guide", "راهنمای تست سرعت واقعی"),
                            body = dtr(
                                "• Honest Telemetry (Zero Fake Data): Every metric comes strictly from measured HTTP/TLS bytes via OkHttp EventListener. Over VPN SOCKS5, DNS is resolved remotely (ATYP=0x03) to block local ISP poisoning.\n• International (Cloudflare): Tests speed.cloudflare.com with POP code (/meta colo) and ASN/ISP info.\n• Iran Domestic (Tehran): Tests verified Tehran datacenter mirrors cleanly. Upload is ONLY measured on domestic upload servers (never silently faked on Cloudflare).\n• Ping & Jitter: Min / Median / Max 1x HTTP wire RTT + RFC mean consecutive difference + Packet Loss %.\n• Bufferbloat (Loaded Ping): Ping under active Download & Upload saturation graded A+ to F.\n• P90 & Peak: Cloudflare-grade 90th percentile and peak sustained bandwidth.",
                                "• شفافیت کامل (بدون داده دروغ): همه اعداد دقیقاً از بایت‌های واقعی شبکه و زمان واقعی HTTP (بدون احتساب زمان هندشیک TLS) محاسبه می‌شوند. در حالت VPN از رزولوشن DNS ریموت روی SOCKS5 استفاده می‌شود.\n• سرور بین‌الملل (Cloudflare): تست مستقیم با سرور کلودفلر به همراه کد دیتاسنتر (POP) و نام ISP خروجی.\n• سرور داخل ایران (تهران): دیتاسنترهای تهران را می‌سنجد و اگر سرور آپلود داخلی پاسخ ندهد، هرگز به شکل مخفیانه آپلود را روی سرور خارجی کلودفلر انجام نمی‌دهد.\n• پینگ پایه: کمترین، میانه (Median) و بیشترین تأخیر + جیتر و درصد پکت‌لاس واقعی.\n• بافربلوت (پینگ زیر بار): افزایش تأخیر هنگام دانلود/آپلود سنگین با نمره واقعی A+ تا F.\n• P90 و اوج: صدک ۹۰ کلودفلر و بیشترین سرعت پایدار.",
                            ),
                        )
                        if (snap.protocolLabel.isNotBlank()) {
                            DeskTagPill(text = snap.protocolLabel.uppercase(Locale.US), accent = Color(0xFF94A3B8))
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DeskTagPill(
                            text = if (isFa) snap.routeMode.labelFa else snap.routeMode.labelEn,
                            accent = if (snap.routeMode.isTunneled) DeskCyan else Color(0xFF94A3B8),
                        )
                        if (snap.phase == SpeedTestPhase.DONE) {
                            IconButton(
                                onClick = { onCopyReport(snap.toShareReport(isFa)) },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = dtr("Copy report", "کپی گزارش"), tint = DeskCyan, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                if (snap.isRunning) {
                    LinearProgressIndicator(
                        progress = { snap.progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp)),
                        color = if (isUpload) DeskPurple else DeskCyan,
                        trackColor = Color(0xFF232B3B),
                    )
                }

                // Primary 3-column Ookla summary strip
                Surface(shape = RoundedCornerShape(12.dp), color = DeskSpeedCard, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        DeskOoklaMetric(
                            label = dtr("PING (MIN ms)", "پینگ (کمینه ms)"),
                            value = snap.pingMs?.toString() ?: "—",
                            accent = DeskAmber,
                            active = snap.phase == SpeedTestPhase.PING,
                            modifier = Modifier.weight(1f),
                        )
                        DeskOoklaMetric(
                            label = dtr("↓ DOWNLOAD Mbps", "↓ دانلود Mbps"),
                            value = snap.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—",
                            accent = DeskCyan,
                            active = snap.phase == SpeedTestPhase.DOWNLOAD,
                            modifier = Modifier.weight(1f),
                        )
                        DeskOoklaMetric(
                            label = dtr("↑ UPLOAD Mbps", "↑ آپلود Mbps"),
                            value = when {
                                !snap.uploadSupported && !snap.isRunning -> "N/A"
                                snap.uploadMbps != null -> String.format(Locale.US, "%.1f", snap.uploadMbps)
                                else -> "—"
                            },
                            accent = DeskPurple,
                            active = snap.phase == SpeedTestPhase.UPLOAD,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // Speedometer / GO stage + Right Telemetry Pane
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (isIdle) {
                        Box(
                            modifier = Modifier.size(180.dp).clip(CircleShape).clickable { onToggleRun() },
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val r = size.minDimension / 2f
                                drawCircle(brush = Brush.radialGradient(listOf(DeskCyan.copy(alpha = glowAlpha * 0.35f), Color.Transparent)), radius = r)
                                drawCircle(brush = Brush.sweepGradient(listOf(DeskCyan, DeskBlue, DeskPurple, DeskCyan)), radius = r * 0.84f, style = Stroke(4.dp.toPx()))
                                drawCircle(color = DeskSpeedCard, radius = r * 0.78f)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("GO", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 3.sp)
                                Text(dtr("CLICK TO START", "شروع تست"), color = DeskCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    } else {
                        val activeBrush = if (isUpload) Brush.sweepGradient(listOf(DeskPurple, DeskPink, DeskPurple)) else Brush.sweepGradient(listOf(DeskBlue, DeskCyan, DeskCyan))
                        val needleColor = if (isUpload) DeskPurple else DeskCyan
                        Box(modifier = Modifier.size(216.dp).clickable { onToggleRun() }, contentAlignment = Alignment.Center) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val strokeW = 13.dp.toPx()
                                val pad = strokeW + 7.dp.toPx()
                                val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
                                val topLeft = Offset(pad, pad)
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val outerR = size.minDimension / 2f - 4.dp.toPx()
                                for (t in 0..24) {
                                    val rad = Math.toRadians(140.0 + (260.0 * t / 24.0))
                                    val isMajor = t % 4 == 0
                                    val innerTick = outerR - (if (isMajor) 9.dp.toPx() else 4.dp.toPx())
                                    drawLine(
                                        color = if (isMajor) Color(0xFF64748B) else Color(0xFF334155),
                                        start = Offset(cx + (cos(rad) * innerTick).toFloat(), cy + (sin(rad) * innerTick).toFloat()),
                                        end = Offset(cx + (cos(rad) * outerR).toFloat(), cy + (sin(rad) * outerR).toFloat()),
                                        strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx(),
                                        cap = StrokeCap.Round,
                                    )
                                }
                                drawArc(Color(0xFF262947), 140f, 260f, false, topLeft, arcSize, style = Stroke(strokeW, cap = StrokeCap.Round))
                                if (animatedSweep > 0.005f) {
                                    drawArc(activeBrush, 140f, 260f * animatedSweep, false, topLeft, arcSize, style = Stroke(strokeW, cap = StrokeCap.Round))
                                }
                                val angleRad = Math.toRadians(140.0 + 260.0 * animatedSweep)
                                val needleLen = (arcSize.minDimension / 2f) - 8.dp.toPx()
                                drawLine(needleColor, Offset(cx, cy), Offset(cx + (cos(angleRad) * needleLen).toFloat(), cy + (sin(angleRad) * needleLen).toFloat()), 3.5.dp.toPx(), StrokeCap.Round)
                                drawCircle(needleColor, 5.dp.toPx(), Offset(cx, cy))
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 64.dp)) {
                                Text(String.format(Locale.US, "%.1f", snap.liveMbps), color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Black)
                                Text("Mbps", color = needleColor, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(if (isFa) snap.phase.labelFa else snap.phase.labelEn, color = DeskCyan, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)

                        // Dual waveform display (Download Cyan + Upload Purple side-by-side when completed)
                        if (snap.downloadSamples.size >= 2 && snap.uploadSamples.size >= 2 && !snap.isRunning) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                DeskSparklineBox(
                                    title = dtr("↓ Download Wave", "↓ موج دانلود"),
                                    samples = snap.downloadSamples,
                                    color = DeskCyan,
                                    modifier = Modifier.weight(1f),
                                )
                                DeskSparklineBox(
                                    title = dtr("↑ Upload Wave", "↑ موج آپلود"),
                                    samples = snap.uploadSamples,
                                    color = DeskPurple,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        } else {
                            val samples = if (isUpload && snap.uploadSamples.size >= 2) snap.uploadSamples else snap.downloadSamples
                            if (samples.size >= 2) {
                                DeskSparklineBox(
                                    title = if (isUpload) dtr("↑ Live Upload", "↑ آپلود زنده") else dtr("↓ Live Download", "↓ دانلود زنده"),
                                    samples = samples,
                                    color = if (isUpload) DeskPurple else DeskCyan,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }

                        // Server Selector (Crisp Vector Flags)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SpeedTestServer.entries.forEach { srv ->
                                val selected = snap.server == srv
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (selected) DeskCyan.copy(alpha = 0.16f) else DeskSpeedCard,
                                    border = BorderStroke(1.dp, if (selected) DeskCyan else Color(0xFF2E3256)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(enabled = !snap.isRunning) { onSelectServer(srv) },
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        if (srv == SpeedTestServer.IRAN_DOMESTIC) {
                                            DesktopCountryFlag(locationOrCode = "IR", width = 16.dp, height = 11.dp)
                                        } else {
                                            Icon(Icons.Rounded.Public, contentDescription = null, tint = if (selected) DeskCyan else Color(0xFF94A3B8), modifier = Modifier.size(15.dp))
                                        }
                                        Text(
                                            text = if (isFa) srv.labelFa else srv.labelEn,
                                            color = if (selected) DeskCyan else Color(0xFFCBD5E1),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        )
                                    }
                                }
                            }
                        }

                        // Mode Selector
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SpeedTestMode.entries.forEach { m ->
                                FilterChip(
                                    selected = snap.mode == m,
                                    onClick = { onSelectMode(m) },
                                    enabled = !snap.isRunning,
                                    label = { Text(if (isFa) m.labelFa else m.labelEn, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                )
                            }
                        }

                        // Action Button + Quick Summary Line
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (!isIdle) {
                                OutlinedButton(
                                    onClick = onToggleRun,
                                    shape = RoundedCornerShape(20.dp),
                                    border = BorderStroke(1.dp, if (snap.isRunning) Color(0xFFEF4444) else DeskCyan),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = if (snap.isRunning) dtr("STOP", "توقف") else dtr("TEST AGAIN", "تست مجدد"),
                                        color = if (snap.isRunning) Color(0xFFEF4444) else DeskCyan,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (!isIdle) {
                                Text(
                                    text = buildString {
                                        append(dtr("Min ", "کمینه "))
                                        append("${snap.pingMinMs ?: snap.pingMs ?: "—"}ms")
                                        snap.pingMedianMs?.let { append(dtr(" • Med ${it}ms", " • میانه ${it}ms")) }
                                        snap.pingMaxMs?.let { append(dtr(" • Max ${it}ms", " • بیشینه ${it}ms")) }
                                        append(dtr(" • Jitter ", " • جیتر "))
                                        append("${snap.jitterMs ?: "—"}ms")
                                        append(dtr(" • Loss ", " • پکت‌لاس "))
                                        append("${snap.packetLossPct}%")
                                        if (snap.probesSent > 0) append(" (${snap.probesSucceeded}/${snap.probesSent})")
                                    },
                                    color = Color(0xFF94A3B8),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            }
                        }
                    }
                }

                // Detailed Cloudflare Telemetry Section (Bufferbloat, Percentiles, Bytes, Quality & Server Identity)
                if (!isIdle) {
                    Surface(shape = RoundedCornerShape(12.dp), color = DeskSpeedCard, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            // Row 1: Loaded Latency & Bufferbloat Grade
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = dtr(
                                        "Loaded Latency (Bufferbloat):  Idle ${snap.pingMs?.let { "${it}ms" } ?: "—"}  ->  ↓ Load ${snap.downloadLoadedPingMs?.let { "${it}ms" } ?: "—"}  ->  ↑ Load ${snap.uploadLoadedPingMs?.let { "${it}ms" } ?: "—"}",
                                        "پینگ زیر بار (بافربلوت):  پایه ${snap.pingMs?.let { "${it}ms" } ?: "—"}  ←  ↓ دانلود ${snap.downloadLoadedPingMs?.let { "${it}ms" } ?: "—"}  ←  ↑ آپلود ${snap.uploadLoadedPingMs?.let { "${it}ms" } ?: "—"}",
                                    ),
                                    color = Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                                snap.bufferbloatGrade?.let { grade ->
                                    DeskTagPill(
                                        text = "${dtr("Grade", "نمره")} ${grade.grade} (${if (isFa) grade.labelFa else grade.labelEn})",
                                        accent = bufferbloatColor(grade),
                                    )
                                }
                            }

                            // Row 2: P90 / Peak / Bytes Transferred
                            if (snap.mode.includeThroughput && (snap.downloadedBytes > 0L || snap.uploadedBytes > 0L)) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        text = dtr(
                                            "↓ P90: ${fmtMbps(snap.downloadP90Mbps)} • Peak: ${fmtMbps(snap.downloadPeakMbps)} • Data: ${fmtMb(snap.downloadedBytes)}",
                                            "↓ صدک۹۰: ${fmtMbps(snap.downloadP90Mbps)} • اوج: ${fmtMbps(snap.downloadPeakMbps)} • حجم: ${fmtMb(snap.downloadedBytes)}",
                                        ),
                                        color = DeskCyan,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = if (snap.uploadSupported) {
                                            dtr(
                                                "↑ P90: ${fmtMbps(snap.uploadP90Mbps)} • Peak: ${fmtMbps(snap.uploadPeakMbps)} • Data: ${fmtMb(snap.uploadedBytes)}",
                                                "↑ صدک۹۰: ${fmtMbps(snap.uploadP90Mbps)} • اوج: ${fmtMbps(snap.uploadPeakMbps)} • حجم: ${fmtMb(snap.uploadedBytes)}",
                                            )
                                        } else {
                                            dtr("↑ Upload N/A (Domestic server rejected POST)", "↑ آپلود نامشخص (سرور داخلی POST را نپذیرفت)")
                                        },
                                        color = if (snap.uploadSupported) DeskPurple else DeskAmber,
                                        style = MaterialTheme.typography.labelSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }

                            // Row 3: Cloudflare AIM Quality Verdict Pills
                            snap.qualityVerdict?.let { q ->
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DeskQualityBadge(
                                        icon = Icons.Rounded.PlayCircle,
                                        label = dtr("4K Streaming", "استریم 4K"),
                                        tier = q.streaming,
                                        isFa = isFa,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DeskQualityBadge(
                                        icon = Icons.Rounded.SportsEsports,
                                        label = dtr("Online Gaming", "گیم آنلاین"),
                                        tier = q.gaming,
                                        isFa = isFa,
                                        modifier = Modifier.weight(1f),
                                    )
                                    DeskQualityBadge(
                                        icon = Icons.Rounded.Videocam,
                                        label = dtr("Video Calls", "تماس تصویری"),
                                        tier = q.videoCalls,
                                        isFa = isFa,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    // Server Identity + POP Colo + ISP/ASN Footer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (snap.exitLocation.isNotBlank()) {
                                DesktopCountryFlag(locationOrCode = snap.exitLocation, width = 18.dp, height = 12.dp)
                            } else {
                                Icon(Icons.Rounded.Public, contentDescription = null, tint = DeskCyan, modifier = Modifier.size(15.dp))
                            }
                            Text(
                                text = buildString {
                                    append(snap.activeServerLabel.ifBlank { if (isFa) snap.server.labelFa else snap.server.labelEn })
                                    if (snap.coloCode.isNotBlank()) append(" [POP: ${snap.coloCode}]")
                                    if (snap.exitIp.isNotBlank()) {
                                        append("  •  ")
                                        append(CountryFlagHelper.formatExitIpPlain(snap.exitIp, snap.exitLocation))
                                    }
                                    if (snap.exitCity.isNotBlank()) append(" (${snap.exitCity})")
                                    if (snap.ispName.isNotBlank()) append("  •  ${snap.ispName}")
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (snap.testDurationMs > 0L) {
                            Text(
                                text = String.format(Locale.US, "%.1fs", snap.testDurationMs / 1000.0),
                                color = Color(0xFF94A3B8),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                if (!snap.uploadNote.isNullOrBlank() && snap.uploadSupported.not()) {
                    val noteText = snap.uploadNote.orEmpty()
                    val localizedNote = if (isFa && noteText.contains("Iran", ignoreCase = true)) {
                        "توضیح صادقانه آپلود: سرور آپلود داخل ایران پاسخ نداد؛ برای جلوگیری از آمار دروغین، تست آپلود روی سرور خارجی انجام نشد."
                    } else if (isFa) {
                        "توضیح آپلود: $noteText"
                    } else {
                        noteText
                    }
                    Text(
                        text = localizedNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = DeskAmber,
                    )
                }

                if (!snap.errorMessage.isNullOrBlank()) {
                    Text(snap.errorMessage.orEmpty(), style = MaterialTheme.typography.labelSmall, color = DeskRed)
                }
            }
        }

        // Session Test History Comparison Card
        if (history.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = DeskSpeedBg,
                border = BorderStroke(1.dp, Color(0xFF2C3545)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.History, contentDescription = null, tint = DeskCyan, modifier = Modifier.size(16.dp))
                            Text(dtr("Recent Speed Tests (Compare Direct vs VPN)", "تاریخچه تست‌های اخیر (مقایسه VPN و مستقیم)"), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                        IconButton(onClick = onClearHistory, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = dtr("Clear history", "پاک کردن تاریخچه"), tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                        }
                    }
                    history.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = DeskSpeedCard,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onSelectHistory(item) },
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val timeStr = if (item.completedAtEpochMs > 0L) historyTimeFmt.format(Date(item.completedAtEpochMs)) else "—"
                                Text(
                                    text = "$timeStr • ${if (isFa) item.routeMode.labelFa else item.routeMode.labelEn} • ${item.activeServerLabel.ifBlank { item.server.name }}" + if (item.coloCode.isNotBlank()) " [${item.coloCode}]" else "",
                                    color = Color(0xFFCBD5E1),
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Ping ${item.pingMs ?: "—"}ms", color = DeskAmber, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text("↓ ${item.downloadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"}", color = DeskCyan, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (!item.uploadSupported) "↑ N/A" else "↑ ${item.uploadMbps?.let { String.format(Locale.US, "%.1f", it) } ?: "—"}",
                                        color = if (item.uploadSupported) DeskPurple else DeskAmber,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    item.bufferbloatGrade?.let { DeskTagPill(it.grade, bufferbloatColor(it)) }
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
private fun DeskOoklaMetric(label: String, value: String, accent: Color, active: Boolean, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = if (active) accent else Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(value, color = if (value == "—" || value == "N/A") Color(0xFF64748B) else Color.White, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun DeskSparklineBox(title: String, samples: List<Float>, color: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Canvas(modifier = Modifier.fillMaxWidth().height(48.dp)) {
            val cleanSamples = samples.filter { it.isFinite() }
            if (cleanSamples.size < 2) return@Canvas
            val maxVal = (cleanSamples.maxOrNull() ?: 1f).coerceAtLeast(1f)
            val stepX = size.width / (cleanSamples.size - 1).coerceAtLeast(1)
            val lp = Path()
            val fp = Path()
            cleanSamples.forEachIndexed { idx, v ->
                val x = idx * stepX
                val y = size.height - ((v / maxVal).coerceIn(0f, 1f) * (size.height * 0.85f)) - size.height * 0.08f
                if (idx == 0) { lp.moveTo(x, y); fp.moveTo(x, size.height); fp.lineTo(x, y) }
                else { lp.lineTo(x, y); fp.lineTo(x, y) }
            }
            fp.lineTo(size.width, size.height); fp.close()
            drawPath(fp, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
            drawPath(lp, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

@Composable
private fun DeskTagPill(text: String, accent: Color) {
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
private fun DeskQualityBadge(
    icon: ImageVector,
    label: String,
    tier: NetworkQualityTier?,
    isFa: Boolean,
    modifier: Modifier = Modifier,
) {
    val tierColor = when (tier) {
        NetworkQualityTier.GREAT -> DeskGreen
        NetworkQualityTier.GOOD -> DeskCyan
        NetworkQualityTier.FAIR -> DeskAmber
        NetworkQualityTier.POOR -> DeskRed
        null -> Color(0xFF64748B)
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = DeskSpeedBg,
        border = BorderStroke(1.dp, tierColor.copy(alpha = 0.35f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(icon, contentDescription = null, tint = tierColor, modifier = Modifier.size(16.dp))
            Column {
                Text(label, color = Color(0xFF94A3B8), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = tier?.let { if (isFa) it.labelFa else it.labelEn } ?: "—",
                    color = tierColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun bufferbloatColor(grade: BufferbloatGrade): Color = when (grade) {
    BufferbloatGrade.A_PLUS, BufferbloatGrade.A -> DeskGreen
    BufferbloatGrade.B -> DeskCyan
    BufferbloatGrade.C -> DeskAmber
    BufferbloatGrade.D, BufferbloatGrade.F -> DeskRed
}

private fun fmtMbps(v: Double?): String = v?.let { String.format(Locale.US, "%.1f Mbps", it) } ?: "—"
private fun fmtMb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
