package ir.pnifox.feature.stats

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.pnifox.core.network.IranInternetRadarEngine
import ir.pnifox.core.network.IranRadarSnapshot
import ir.pnifox.core.network.LocalSiteProbeResult
import ir.pnifox.core.network.OoniServiceSnapshot
import ir.pnifox.core.network.OperatorBgpSnapshot
import ir.pnifox.core.network.ProbeVerdict
import ir.pnifox.core.network.RadarOverallStatus
import ir.pnifox.core.ui.PnifoxCard
import ir.pnifox.core.ui.PnifoxSectionLabel
import ir.pnifox.core.ui.tr
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val RadarGreen = Color(0xFF35C98A)
private val RadarAmber = Color(0xFFF4B65B)
private val RadarRed = Color(0xFFF87171)
private val RadarCyan = Color(0xFF32D5EE)
private val RadarSlate = Color(0xFF94A3B8)

private fun statusColor(status: RadarOverallStatus): Color = when (status) {
    RadarOverallStatus.NORMAL -> RadarGreen
    RadarOverallStatus.DEGRADED -> RadarAmber
    RadarOverallStatus.SEVERE_DISRUPTION,
    RadarOverallStatus.NATIONAL_INTERNET,
    RadarOverallStatus.OFFLINE -> RadarRed
    RadarOverallStatus.SCANNING -> RadarCyan
    RadarOverallStatus.IDLE -> RadarSlate
}

private fun verdictColor(verdict: ProbeVerdict): Color = when (verdict) {
    ProbeVerdict.OK -> RadarGreen
    ProbeVerdict.DNS_POISONED, ProbeVerdict.DPI_TLS_RESET -> RadarAmber
    ProbeVerdict.BLOCKED_OR_TIMEOUT -> RadarRed
}

@Composable
internal fun IranRadarAndroidContent(
    snap: IranRadarSnapshot,
    isFa: Boolean,
    cardPadding: androidx.compose.ui.unit.Dp,
    onRefresh: () -> Unit,
    onCopyReport: (String) -> Unit,
) {
    val accent = statusColor(snap.overallStatus)
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val timeLabel = if (snap.lastUpdatedEpochMs > 0L) {
        timeFmt.format(Date(snap.lastUpdatedEpochMs))
    } else {
        "--"
    }

    // 1. Hero Overall Status + Recommendation Card (phone-safe stacked layout)
    PnifoxCard(contentPadding = cardPadding) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, accent),
                    modifier = Modifier.size(12.dp),
                ) {}
                Text(
                    text = if (isFa) snap.overallStatus.labelFa else snap.overallStatus.labelEn,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (snap.lastUpdatedEpochMs > 0L) {
                IconButton(
                    onClick = { onCopyReport(IranInternetRadarEngine.formatReport(snap, isFa)) },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        Icons.Rounded.ContentCopy,
                        contentDescription = tr("Copy report", "کپی گزارش"),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        Text(
            text = tr(
                "Last check: $timeLabel • ${if (snap.usedSocksProxyForGlobalApis) "Via VPN" else "Direct"}",
                "آخرین بررسی: $timeLabel • ${if (snap.usedSocksProxyForGlobalApis) "از طریق تونل" else "مستقیم"}",
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        Spacer(Modifier.height(10.dp))
        Button(
            onClick = onRefresh,
            enabled = !snap.isScanning,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (snap.isScanning) {
                    tr("Scanning live...", "در حال پایش زنده...")
                } else {
                    tr("Run Live Scan", "بررسی زنده رادار")
                },
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (snap.isScanning) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        val rec = if (isFa) snap.recommendationFa else snap.recommendationEn
        if (rec.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = accent.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = rec,
                    style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
    }

    Spacer(Modifier.height(12.dp))

    // 2. Layer 2: Live On-Device ISP Probe
    PnifoxCard(contentPadding = cardPadding) {
        PnifoxSectionLabel(
            title = tr("Live Probe on Your Line", "تست زنده خط اینترنت شما"),
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            RadarMiniPill(
                label = "UDP",
                value = when (snap.udpReachable) {
                    true -> tr("Open", "باز")
                    false -> tr("Blocked", "بسته")
                    null -> "--"
                },
                color = when (snap.udpReachable) {
                    true -> RadarGreen
                    false -> RadarRed
                    null -> RadarSlate
                },
                modifier = Modifier.weight(1f),
            )
            RadarMiniPill(
                label = "DoH",
                value = when (snap.dohReachable) {
                    true -> tr("Open", "باز")
                    false -> tr("Blocked", "بسته")
                    null -> "--"
                },
                color = when (snap.dohReachable) {
                    true -> RadarGreen
                    false -> RadarAmber
                    null -> RadarSlate
                },
                modifier = Modifier.weight(1f),
            )
            RadarMiniPill(
                label = tr("DNS Poison", "جعل DNS"),
                value = when (snap.dnsPoisoningDetected) {
                    true -> tr("Active", "فعال")
                    false -> tr("Clean", "سالم")
                    null -> "--"
                },
                color = when (snap.dnsPoisoningDetected) {
                    true -> RadarAmber
                    false -> RadarGreen
                    null -> RadarSlate
                },
                modifier = Modifier.weight(1f),
            )
        }

        if (snap.domesticProbes.isNotEmpty() || snap.internationalProbes.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = tr("Domestic (Iran)", "سایت‌های داخلی"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            snap.domesticProbes.forEach { p ->
                LocalProbeRow(probe = p, isFa = isFa)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = tr("International (TCP + TLS)", "سرویس‌های خارجی"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            snap.internationalProbes.forEach { p ->
                LocalProbeRow(probe = p, isFa = isFa)
            }
        }
    }

    Spacer(Modifier.height(12.dp))

    // 3. Layer 1a: Global Infrastructure (IODA)
    PnifoxCard(contentPadding = cardPadding) {
        PnifoxSectionLabel(
            title = tr("Global Monitor (IODA)", "زیرساخت جهانی (IODA)"),
        )
        Spacer(Modifier.height(8.dp))
        if (!snap.iodaAvailable) {
            Text(
                text = if (snap.isScanning) {
                    tr("Querying IODA signals...", "در حال دریافت داده‌های IODA...")
                } else {
                    tr(
                        "Unavailable (${snap.iodaError ?: "timeout"}). No synthetic data shown.",
                        "در دسترس نیست (${snap.iodaError ?: "تایم‌اوت"}). داده ساختگی نمایش داده نمی‌شود.",
                    )
                },
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val meritPct = snap.iodaMeritNtPercent
                RadarMiniPill(
                    label = tr("Global %", "اینترنت کل"),
                    value = meritPct?.let { "%.1f%%".format(Locale.US, it) } ?: "--",
                    color = when {
                        meritPct == null -> RadarSlate
                        meritPct >= 70.0 -> RadarGreen
                        meritPct >= 35.0 -> RadarAmber
                        else -> RadarRed
                    },
                    modifier = Modifier.weight(1f),
                )
                RadarMiniPill(
                    label = tr("BGP", "مسیر BGP"),
                    value = snap.iodaBgpPrefixes?.toString() ?: "--",
                    color = RadarCyan,
                    modifier = Modifier.weight(1f),
                )
                RadarMiniPill(
                    label = tr("Ping /24", "بلوک /24"),
                    value = snap.iodaActivePingBlocks?.toString() ?: "--",
                    color = RadarCyan,
                    modifier = Modifier.weight(1f),
                )
            }
            if (snap.iodaMeritNtSeries.size >= 2) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = tr("6-Hour Reachability Trend (Merit-NT %)", "روند ۶ ساعته دسترسی ایران"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                IodaSparklineChart(
                    points = snap.iodaMeritNtSeries,
                    lineColor = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp),
                )
            }
            if ((snap.iodaActiveAlertCount ?: 0) > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tr(
                        "IODA outage alerts (24h): ${snap.iodaActiveAlertCount}",
                        "هشدار قطعی ۲۴ ساعته IODA: ${snap.iodaActiveAlertCount}",
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(lineHeight = 18.sp),
                    color = RadarRed,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    Spacer(Modifier.height(12.dp))

    // 4. Layer 1b: Iranian Operators BGP Health (IODA ASN)
    if (snap.operators.isNotEmpty()) {
        PnifoxCard(contentPadding = cardPadding) {
            PnifoxSectionLabel(
                title = tr("Operators BGP (IODA)", "وضعیت BGP اپراتورها"),
            )
            Spacer(Modifier.height(8.dp))
            snap.operators.forEach { op ->
                OperatorBgpRow(op = op, isFa = isFa)
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    // 5. Layer 1c: OONI 24h Real Censorship Measurements
    PnifoxCard(contentPadding = cardPadding) {
        PnifoxSectionLabel(
            title = tr("OONI 24h Probes (IR)", "گزارش ۲۴ ساعته فیلترینگ (OONI)"),
        )
        Spacer(Modifier.height(8.dp))
        if (!snap.ooniAvailable) {
            Text(
                text = if (snap.isScanning) {
                    tr("Fetching OONI measurements...", "در حال دریافت آمار OONI...")
                } else {
                    tr(
                        "OONI unavailable (${snap.ooniError ?: "timeout"}).",
                        "داده‌های OONI در دسترس نیست (${snap.ooniError ?: "تایم‌اوت"}).",
                    )
                },
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            snap.ooniServices.forEach { svc ->
                OoniServiceRow(svc = svc, isFa = isFa)
            }
        }
    }
}

@Composable
private fun RadarMiniPill(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = color.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.30f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = color,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LocalProbeRow(probe: LocalSiteProbeResult, isFa: Boolean) {
    val c = verdictColor(probe.verdict)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Text(
                text = if (isFa) probe.nameFa else probe.nameEn,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subText = if (!probe.resolvedIp.isNullOrBlank()) {
                "${probe.host} • ${probe.resolvedIp}"
            } else {
                probe.host
            }
            Text(
                text = subText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (probe.latencyMs != null) {
                Text(
                    text = "${probe.latencyMs}ms",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = c.copy(alpha = 0.15f),
            ) {
                Text(
                    text = if (isFa) probe.verdict.labelFa else probe.verdict.labelEn,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
    }
}

@Composable
private fun OperatorBgpRow(op: OperatorBgpSnapshot, isFa: Boolean) {
    val pct = op.healthPercent
    val color = when {
        !op.available || pct == null -> RadarSlate
        pct >= 90 -> RadarGreen
        pct >= 65 -> RadarAmber
        else -> RadarRed
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Text(
                text = if (isFa) op.nameFa else op.nameEn,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "AS${op.asn}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                softWrap = false,
            )
        }
        Text(
            text = if (op.available && op.currentPrefixes != null && pct != null) {
                if (isFa) "${op.currentPrefixes} مسیر • $pct%" else "${op.currentPrefixes} pfx • $pct%"
            } else {
                tr("N/A", "بدون پاسخ")
            },
            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            softWrap = false,
        )
    }
}

@Composable
private fun OoniServiceRow(svc: OoniServiceSnapshot, isFa: Boolean) {
    val disrupted = svc.disruptedPercent
    val color = when {
        disrupted >= 65 -> RadarRed
        disrupted >= 25 -> RadarAmber
        else -> RadarGreen
    }
    val disruptedCount = svc.anomalyCount + svc.confirmedCount
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
        ) {
            Text(
                text = if (isFa) svc.labelFa else svc.labelEn,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = if (isFa) {
                    "سالم ${svc.okCount} • اختلال $disruptedCount از ${svc.totalCount}"
                } else {
                    "OK ${svc.okCount} • Disrupted $disruptedCount / ${svc.totalCount}"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = color.copy(alpha = 0.15f),
        ) {
            Text(
                text = "$disrupted%",
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

@Composable
private fun IodaSparklineChart(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    val cleanPoints = remember(points) { points.filter { it.isFinite() } }
    Box(
        modifier = modifier.drawWithCache {
            val w = size.width
            val h = size.height
            if (cleanPoints.size < 2 || w <= 0f || h <= 0f) {
                return@drawWithCache onDrawBehind {}
            }
            val maxV = (cleanPoints.maxOrNull() ?: 100.0).coerceAtLeast(100.0)
            val minV = 0.0
            val span = (maxV - minV).coerceAtLeast(1.0)
            val stepX = w / (cleanPoints.size - 1).coerceAtLeast(1)

            val strokePath = Path()
            val fillPath = Path()
            cleanPoints.forEachIndexed { idx, value ->
                val x = idx * stepX
                val y = h - (((value - minV) / span).toFloat().coerceIn(0f, 1f) * (h - 8f) + 4f)
                if (idx == 0) {
                    strokePath.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    strokePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            fillPath.lineTo(w, h)
            fillPath.close()

            val fillBrush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
            )
            val strokeStyle = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val lastY = h - (((cleanPoints.last() - minV) / span).toFloat().coerceIn(0f, 1f) * (h - 8f) + 4f)

            onDrawBehind {
                drawPath(path = fillPath, brush = fillBrush)
                drawPath(path = strokePath, color = lineColor, style = strokeStyle)
                drawCircle(color = lineColor, radius = 5f, center = Offset(w, lastY))
            }
        },
    )
}
