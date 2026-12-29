package ir.pnifox.desktop.ui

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
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.network.IranInternetRadarEngine
import ir.pnifox.core.network.IranRadarSnapshot
import ir.pnifox.core.network.LocalSiteProbeResult
import ir.pnifox.core.network.OoniServiceSnapshot
import ir.pnifox.core.network.OperatorBgpSnapshot
import ir.pnifox.core.network.ProbeVerdict
import ir.pnifox.core.network.RadarOverallStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DRadarGreen = Color(0xFF35C98A)
private val DRadarAmber = Color(0xFFF4B65B)
private val DRadarRed = Color(0xFFF87171)
private val DRadarCyan = Color(0xFF32D5EE)
private val DRadarSlate = Color(0xFF94A3B8)

private fun desktopRadarColor(status: RadarOverallStatus): Color = when (status) {
    RadarOverallStatus.NORMAL -> DRadarGreen
    RadarOverallStatus.DEGRADED -> DRadarAmber
    RadarOverallStatus.SEVERE_DISRUPTION,
    RadarOverallStatus.NATIONAL_INTERNET,
    RadarOverallStatus.OFFLINE -> DRadarRed
    RadarOverallStatus.SCANNING -> DRadarCyan
    RadarOverallStatus.IDLE -> DRadarSlate
}

private fun desktopVerdictColor(verdict: ProbeVerdict): Color = when (verdict) {
    ProbeVerdict.OK -> DRadarGreen
    ProbeVerdict.DNS_POISONED, ProbeVerdict.DPI_TLS_RESET -> DRadarAmber
    ProbeVerdict.BLOCKED_OR_TIMEOUT -> DRadarRed
}

@Composable
fun DesktopIranRadarPanel(
    snap: IranRadarSnapshot,
    onRefresh: () -> Unit,
    onCopyReport: (String) -> Unit,
) {
    val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
    val accent = desktopRadarColor(snap.overallStatus)
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
    val timeLabel = if (snap.lastUpdatedEpochMs > 0L) {
        timeFmt.format(Date(snap.lastUpdatedEpochMs))
    } else {
        "--"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // 1. Hero Status Card
        DesktopCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 10.dp),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accent.copy(alpha = 0.2f),
                        border = BorderStroke(1.dp, accent),
                        modifier = Modifier.size(14.dp),
                    ) {}
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isFa) snap.overallStatus.labelFa else snap.overallStatus.labelEn,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = dtr(
                                "Last check: $timeLabel • ${if (snap.usedSocksProxyForGlobalApis) "Global APIs via VPN" else "Direct"}",
                                "آخرین بررسی: $timeLabel • ${if (snap.usedSocksProxyForGlobalApis) "از طریق تونل" else "مستقیم"}",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (snap.lastUpdatedEpochMs > 0L) {
                        IconButton(onClick = { onCopyReport(IranInternetRadarEngine.formatReport(snap, isFa)) }) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = dtr("Copy report", "کپی گزارش"))
                        }
                    }
                    Button(onClick = onRefresh, enabled = !snap.isScanning) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (snap.isScanning) dtr("Scanning...", "پایش...") else dtr("Live Scan", "بررسی زنده"),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            softWrap = false,
                        )
                    }
                }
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

        // 2. Two-column row: Local Probe + IODA Global
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DesktopCard(modifier = Modifier.weight(1f)) {
                Text(
                    text = dtr("Live Probe on Your Line", "تست زنده خط اینترنت شما"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    DesktopRadarPill(
                        label = "UDP",
                        value = when (snap.udpReachable) {
                            true -> dtr("Open", "باز")
                            false -> dtr("Blocked", "بسته")
                            null -> "--"
                        },
                        color = when (snap.udpReachable) {
                            true -> DRadarGreen
                            false -> DRadarRed
                            null -> DRadarSlate
                        },
                        modifier = Modifier.weight(1f),
                    )
                    DesktopRadarPill(
                        label = "DoH",
                        value = when (snap.dohReachable) {
                            true -> dtr("Open", "باز")
                            false -> dtr("Blocked", "بسته")
                            null -> "--"
                        },
                        color = when (snap.dohReachable) {
                            true -> DRadarGreen
                            false -> DRadarAmber
                            null -> DRadarSlate
                        },
                        modifier = Modifier.weight(1f),
                    )
                    DesktopRadarPill(
                        label = dtr("DNS Poison", "جعل DNS"),
                        value = when (snap.dnsPoisoningDetected) {
                            true -> dtr("Active", "فعال")
                            false -> dtr("Clean", "سالم")
                            null -> "--"
                        },
                        color = when (snap.dnsPoisoningDetected) {
                            true -> DRadarAmber
                            false -> DRadarGreen
                            null -> DRadarSlate
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                if (snap.domesticProbes.isNotEmpty() || snap.internationalProbes.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = dtr("Domestic (Iran)", "سایت‌های داخلی"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    snap.domesticProbes.forEach { DesktopLocalProbeRow(it, isFa) }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = dtr("International (TCP + TLS)", "سرویس‌های خارجی"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    snap.internationalProbes.forEach { DesktopLocalProbeRow(it, isFa) }
                }
            }

            DesktopCard(modifier = Modifier.weight(1f)) {
                Text(
                    text = dtr("Global Monitor (IODA)", "زیرساخت جهانی (IODA)"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (!snap.iodaAvailable) {
                    Text(
                        text = if (snap.isScanning) {
                            dtr("Querying IODA signals...", "در حال دریافت داده‌های IODA...")
                        } else {
                            dtr(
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
                        DesktopRadarPill(
                            label = dtr("Global %", "اینترنت کل"),
                            value = meritPct?.let { "%.1f%%".format(Locale.US, it) } ?: "--",
                            color = when {
                                meritPct == null -> DRadarSlate
                                meritPct >= 70.0 -> DRadarGreen
                                meritPct >= 35.0 -> DRadarAmber
                                else -> DRadarRed
                            },
                            modifier = Modifier.weight(1f),
                        )
                        DesktopRadarPill(
                            label = dtr("BGP", "مسیر BGP"),
                            value = snap.iodaBgpPrefixes?.toString() ?: "--",
                            color = DRadarCyan,
                            modifier = Modifier.weight(1f),
                        )
                        DesktopRadarPill(
                            label = dtr("Ping /24", "بلوک /24"),
                            value = snap.iodaActivePingBlocks?.toString() ?: "--",
                            color = DRadarCyan,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (snap.iodaMeritNtSeries.size >= 2) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = dtr("6-Hour Reachability Trend (Merit-NT %)", "روند ۶ ساعته دسترسی ایران"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        DesktopIodaSparkline(
                            points = snap.iodaMeritNtSeries,
                            lineColor = accent,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(80.dp),
                        )
                    }
                    if ((snap.iodaActiveAlertCount ?: 0) > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = dtr(
                                "IODA outage alerts (24h): ${snap.iodaActiveAlertCount}",
                                "هشدار قطعی ۲۴ ساعته IODA: ${snap.iodaActiveAlertCount}",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = DRadarRed,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // 3. Two-column row: Operators BGP + OONI 24h
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DesktopCard(modifier = Modifier.weight(1f)) {
                Text(
                    text = dtr("Operators BGP (IODA)", "وضعیت BGP اپراتورها"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (snap.operators.isEmpty()) {
                    Text(
                        text = dtr("Run Live Scan to query operator BGP health.", "برای مشاهده وضعیت اپراتورها دکمه بررسی زنده را بزنید."),
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    snap.operators.forEach { DesktopOperatorBgpRow(it, isFa) }
                }
            }

            DesktopCard(modifier = Modifier.weight(1f)) {
                Text(
                    text = dtr("OONI 24h Probes (IR)", "گزارش ۲۴ ساعته فیلترینگ (OONI)"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                if (!snap.ooniAvailable) {
                    Text(
                        text = if (snap.isScanning) {
                            dtr("Fetching OONI measurements...", "در حال دریافت آمار OONI...")
                        } else {
                            dtr(
                                "Unavailable (${snap.ooniError ?: "timeout"}).",
                                "در دسترس نیست (${snap.ooniError ?: "تایم‌اوت"}).",
                            )
                        },
                        style = MaterialTheme.typography.bodySmall.copy(lineHeight = 20.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    snap.ooniServices.forEach { DesktopOoniRow(it, isFa) }
                }
            }
        }
    }
}

@Composable
private fun DesktopRadarPill(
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
                style = MaterialTheme.typography.bodyMedium,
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
private fun DesktopLocalProbeRow(probe: LocalSiteProbeResult, isFa: Boolean) {
    val c = desktopVerdictColor(probe.verdict)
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
                text = if (isFa) probe.nameFa else probe.nameEn,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = probe.host,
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
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                )
            }
            Surface(shape = RoundedCornerShape(6.dp), color = c.copy(alpha = 0.15f)) {
                Text(
                    text = if (isFa) probe.verdict.labelFa else probe.verdict.labelEn,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = c,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    softWrap = false,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun DesktopOperatorBgpRow(op: OperatorBgpSnapshot, isFa: Boolean) {
    val pct = op.healthPercent
    val color = when {
        !op.available || pct == null -> DRadarSlate
        pct >= 90 -> DRadarGreen
        pct >= 65 -> DRadarAmber
        else -> DRadarRed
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
                dtr("N/A", "بدون پاسخ")
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            softWrap = false,
        )
    }
}

@Composable
private fun DesktopOoniRow(svc: OoniServiceSnapshot, isFa: Boolean) {
    val disrupted = svc.disruptedPercent
    val color = when {
        disrupted >= 65 -> DRadarRed
        disrupted >= 25 -> DRadarAmber
        else -> DRadarGreen
    }
    val disruptedCount = svc.anomalyCount + svc.confirmedCount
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
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Surface(shape = RoundedCornerShape(6.dp), color = color.copy(alpha = 0.15f)) {
            Text(
                text = "$disrupted%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = color,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                softWrap = false,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
private fun DesktopIodaSparkline(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cleanPoints = points.filter { it.isFinite() }
            if (cleanPoints.size < 2) return@Canvas
            val maxV = (cleanPoints.maxOrNull() ?: 100.0).coerceAtLeast(100.0)
            val w = size.width
            val h = size.height
            val stepX = w / (cleanPoints.size - 1).coerceAtLeast(1)

            val strokePath = Path()
            val fillPath = Path()
            cleanPoints.forEachIndexed { idx, value ->
                val x = idx * stepX
                val y = h - ((value / maxV).toFloat().coerceIn(0f, 1f) * (h - 8f) + 4f)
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

            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.28f), Color.Transparent),
                ),
            )
            drawPath(
                path = strokePath,
                color = lineColor,
                style = Stroke(width = 3f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            val lastY = h - ((cleanPoints.last() / maxV).toFloat().coerceIn(0f, 1f) * (h - 8f) + 4f)
            drawCircle(color = lineColor, radius = 5f, center = Offset(w, lastY))
        }
    }
}
