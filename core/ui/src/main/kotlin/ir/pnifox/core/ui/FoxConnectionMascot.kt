package ir.pnifox.core.ui

import kotlinx.coroutines.delay
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.Icons
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.core.model.RecoveryAction
import ir.pnifox.core.model.TunnelState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Signature Animated Orange Fox Mascot + Route Beam Visualizer:
 * - Warm Fox Orange fur (#F97316) with ear wiggle, breathing, sparkle shield when connected, running stride + cyber streaks when connecting.
 * - Youth-friendly plain-language status messages + vector country flag when connected.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FoxConnectionMascot(
    tunnelState: TunnelState,
    section: ActiveSectionEngine,
    onSuggestionClick: (RecoveryAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN

    val effectiveState: TunnelState = when (tunnelState) {
        is TunnelState.Connecting -> if (tunnelState.section == section) tunnelState else TunnelState.Disconnected
        is TunnelState.Connected -> if (tunnelState.section == section) tunnelState else TunnelState.Disconnected
        is TunnelState.Error -> if (tunnelState.section == section) tunnelState else TunnelState.Disconnected
        TunnelState.Disconnected -> TunnelState.Disconnected
    }

    val otherSectionActive: ActiveSectionEngine? = when (tunnelState) {
        is TunnelState.Connected -> if (tunnelState.section != section) tunnelState.section else null
        is TunnelState.Connecting -> if (tunnelState.section != section) tunnelState.section else null
        else -> null
    }

    val reduceMotion = LocalTouchExplorationEnabled.current

    val (headline, destinationText, accent) = when (effectiveState) {
        is TunnelState.Connecting -> Triple(
            tr("Connecting safely...", "در حال ساخت مسیر امن..."),
            effectiveState.stageLabelEn.let { if (isFa) effectiveState.stageLabelFa else it }
                .ifBlank { tr("Scanning & handshaking...", "پیدا کردن سریع‌ترین مسیر...") },
            PnifoxSpatialTokens.AccentCyan,
        )
        is TunnelState.Connected -> Triple(
            tr("You're Connected & Free ✓", "وصل شدی! اینترنت الان آزاده ✓"),
            buildString {
                if (effectiveState.exitIp.isNotBlank()) {
                    append(CountryFlagHelper.formatExitIpPlain(effectiveState.exitIp, effectiveState.exitLocation))
                } else {
                    append("127.0.0.1:${effectiveState.localSocksPort}")
                }
                effectiveState.pingMs?.takeIf { it > 0 }?.let { append(" • ${it}ms") }
            },
            Color(0xFF10B981),
        )
        is TunnelState.Error -> Triple(
            tr("Couldn't connect on this line", "این مسیر وصل نشد — راه‌حل پایینه"),
            tr("Tap one of the quick fix buttons below", "یکی از دکمه‌های زیر رو بزن تا درست شه"),
            Color(0xFFEF4444),
        )
        TunnelState.Disconnected -> {
            if (otherSectionActive != null) {
                Triple(
                    tr("${otherSectionActive.titleEn} is currently active", "الان «${otherSectionActive.titleFa}» روشنه"),
                    tr("Switch anytime by tapping Power", "با زدن دکمه پاور همین بخش جایگزین میشه"),
                    PnifoxSpatialTokens.AccentCyan,
                )
            } else {
                Triple(
                    tr("Not connected yet", "الان به اینترنت آزاد وصل نیستی"),
                    tr("Tap the Red power button to start", "برای شروع دکمه قرمز رو بزن 👆"),
                    Color(0xFFF87171),
                )
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Vertical decorative route timeline beam (hidden from TalkBack traversal)
            Column(
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(vertical = 4.dp)
                    .clearAndSetSemantics {},
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF97316)),
                )
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .weight(1f)
                        .padding(vertical = 3.dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xFFF97316),
                                    accent,
                                ),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                }
            }

            Spacer(Modifier.width(12.dp))

            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium,
                    color = accent,
                    fontWeight = FontWeight.Bold,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (effectiveState is TunnelState.Connected) {
                        val flagHint = effectiveState.exitLocation.ifBlank { effectiveState.activeEndpoint }
                        if (flagHint.isNotBlank()) {
                            PnifoxCountryFlag(locationOrCode = flagHint, width = 22.dp, height = 15.dp)
                        }
                    }
                    Text(
                        text = destinationText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = if (effectiveState is TunnelState.Connected) FontFamily.Monospace else FontFamily.Default,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            FoxMascotAnimatedCanvas(
                effectiveState = effectiveState,
                reduceMotion = reduceMotion,
            )
        }

        AnimatedVisibility(visible = effectiveState is TunnelState.Error) {
            if (effectiveState is TunnelState.Error) {
                val clipboard = LocalClipboardManager.current
                var copiedReport by remember(effectiveState) { mutableStateOf(false) }
                LaunchedEffect(copiedReport) {
                    if (copiedReport) {
                        delay(2500L)
                        copiedReport = false
                    }
                }
                val failedStage = if (isFa) effectiveState.lastStageLabelFa else effectiveState.lastStageLabelEn
                val fullReport = effectiveState.diagnosticReport.ifBlank {
                    "Section: ${effectiveState.section.titleEn}\nError: ${effectiveState.error.titleEn}\nFA: ${effectiveState.error.reasonFa}\nEN: ${effectiveState.error.reasonEn}"
                }
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    shape = RoundedCornerShape(PnifoxRadius.md),
                    color = PnifoxSpatialTokens.Error.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, PnifoxSpatialTokens.Error.copy(alpha = 0.42f)),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(
                            text = if (isFa) "علت خطا: ${effectiveState.error.titleFa}" else "Diagnosis: ${effectiveState.error.titleEn}",
                            style = MaterialTheme.typography.labelLarge,
                            color = PnifoxSpatialTokens.Error,
                            fontWeight = FontWeight.Bold,
                        )
                        if (failedStage.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = if (isFa) "مرحله توقف: $failedStage" else "Failed at: $failedStage",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = if (isFa) effectiveState.error.reasonFa else effectiveState.error.reasonEn,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(fullReport))
                                copiedReport = true
                            },
                            shape = RoundedCornerShape(PnifoxRadius.sm),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = if (copiedReport) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (copiedReport) {
                                    tr("Full error report copied ✓", "گزارش کامل خطا و لاگ‌ها کپی شد ✓")
                                } else {
                                    tr("Copy Full Error Report + Logs", "کپی گزارش کامل خطا به همراه لاگ اتصال")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                        }
                        if (effectiveState.error.suggestions.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = tr("Quick Recovery Actions:", "پیشنهاد فوری برای رفع مشکل:"),
                                style = MaterialTheme.typography.labelMedium,
                                color = PnifoxSpatialTokens.Error,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(6.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                effectiveState.error.suggestions.forEach { action ->
                                    FilledTonalButton(
                                        onClick = { onSuggestionClick(action) },
                                        shape = RoundedCornerShape(PnifoxRadius.sm),
                                        modifier = Modifier.heightIn(min = 42.dp),
                                    ) {
                                        Text(
                                            text = if (isFa) action.labelFa else action.labelEn,
                                            style = MaterialTheme.typography.labelMedium,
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

private val FoxOrangeFur = Color(0xFFF97316)
private val FoxOrangeDark = Color(0xFFEA580C)
private val FoxCream = Color(0xFFFFF7ED)
private val FoxEarDark = Color(0xFF1E293B)

private fun DrawScope.drawRunningOrangeFox(phase: Float) {
    val w = size.width
    val h = size.height
    val bob = sin(phase * 2f) * (h * 0.055f)
    val groundY = h * 0.88f

    val streakColor = PnifoxSpatialTokens.AccentCyan.copy(alpha = 0.72f)
    val shift = ((phase / (2f * PI.toFloat())) * 18f)
    drawLine(streakColor, Offset(w * 0.04f - shift * 0.4f, h * 0.30f), Offset(w * 0.24f - shift * 0.4f, h * 0.30f), strokeWidth = 3f, cap = StrokeCap.Round)
    drawLine(Color(0xFF278CFF).copy(alpha = 0.65f), Offset(w * 0.08f - shift * 0.6f, h * 0.50f), Offset(w * 0.27f - shift * 0.6f, h * 0.50f), strokeWidth = 2.4f, cap = StrokeCap.Round)

    drawOval(color = Color.Black.copy(alpha = 0.24f), topLeft = Offset(w * 0.28f, groundY - 3f), size = Size(w * 0.42f, 5f))

    val tailWag = sin(phase) * 12f
    rotate(degrees = -12f + tailWag, pivot = Offset(w * 0.30f, h * 0.58f + bob)) {
        drawOval(color = FoxOrangeFur, topLeft = Offset(w * 0.07f, h * 0.44f + bob), size = Size(w * 0.25f, h * 0.16f))
        drawOval(color = FoxCream, topLeft = Offset(w * 0.06f, h * 0.46f + bob), size = Size(w * 0.09f, h * 0.11f))
    }

    val frontAngle = sin(phase) * 28f
    val backAngle = cos(phase) * 28f
    rotate(backAngle, pivot = Offset(w * 0.36f, h * 0.66f + bob)) {
        drawRoundRect(FoxOrangeDark, Offset(w * 0.33f, h * 0.66f + bob), Size(7f, h * 0.20f), CornerRadius(4f, 4f))
    }
    rotate(-backAngle * 0.7f, pivot = Offset(w * 0.42f, h * 0.66f + bob)) {
        drawRoundRect(FoxOrangeFur, Offset(w * 0.39f, h * 0.66f + bob), Size(7f, h * 0.20f), CornerRadius(4f, 4f))
    }
    rotate(frontAngle, pivot = Offset(w * 0.58f, h * 0.66f + bob)) {
        drawRoundRect(FoxOrangeDark, Offset(w * 0.56f, h * 0.66f + bob), Size(7f, h * 0.20f), CornerRadius(4f, 4f))
    }
    rotate(-frontAngle * 0.7f, pivot = Offset(w * 0.63f, h * 0.66f + bob)) {
        drawRoundRect(FoxOrangeFur, Offset(w * 0.61f, h * 0.66f + bob), Size(7f, h * 0.20f), CornerRadius(4f, 4f))
    }

    drawRoundRect(color = FoxOrangeFur, topLeft = Offset(w * 0.29f, h * 0.46f + bob), size = Size(w * 0.37f, h * 0.24f), cornerRadius = CornerRadius(24f, 24f))
    drawOrangeFoxHead(center = Offset(w * 0.69f, h * 0.41f + bob), radius = h * 0.19f, mood = 1, earTwitch = sin(phase) * 2f)
}

private fun DrawScope.drawIdleOrangeFox(pulse: Float) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.54f
    drawCircle(color = FoxOrangeFur.copy(alpha = 0.08f + pulse * 0.10f), radius = size.height * 0.44f, center = Offset(cx, cy))
    drawSittingOrangeBody(cx, cy, wag = (pulse - 0.5f) * 8f)
    drawOrangeFoxHead(center = Offset(cx, cy - size.height * 0.12f - pulse * 1.5f), radius = size.height * 0.22f, mood = 0, earTwitch = (pulse - 0.5f) * 3f)
}

private fun DrawScope.drawHappyOrangeFox(pulse: Float, sparkleSpin: Float) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.54f
    drawCircle(color = Color(0xFF10B981).copy(alpha = 0.16f + pulse * 0.14f), radius = size.height * 0.46f, center = Offset(cx, cy))
    drawCircle(color = Color(0xFF10B981).copy(alpha = 0.60f), radius = size.height * 0.45f, center = Offset(cx, cy), style = Stroke(width = 2.6f))
    // Floating sparkle shield dots
    val rad = (sparkleSpin * PI / 180.0).toFloat()
    val orbitR = size.height * 0.44f
    drawCircle(PnifoxSpatialTokens.AccentCyan, radius = 3.2f, center = Offset(cx + cos(rad) * orbitR, cy + sin(rad) * orbitR))
    drawCircle(Color(0xFF35C98A), radius = 2.6f, center = Offset(cx + cos(rad + PI.toFloat()) * orbitR, cy + sin(rad + PI.toFloat()) * orbitR))
    drawSittingOrangeBody(cx, cy - pulse * 2f, wag = (pulse - 0.5f) * 14f)
    drawOrangeFoxHead(center = Offset(cx, cy - size.height * 0.12f - pulse * 2.2f), radius = size.height * 0.22f, mood = 1, earTwitch = (pulse - 0.5f) * 4f)
}

private fun DrawScope.drawSadOrangeFox(pulse: Float) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.55f
    drawCircle(color = Color(0xFFEF4444).copy(alpha = 0.14f + pulse * 0.10f), radius = size.height * 0.44f, center = Offset(cx, cy))
    drawSittingOrangeBody(cx, cy, wag = 0f)
    drawOrangeFoxHead(center = Offset(cx, cy - size.height * 0.10f), radius = size.height * 0.22f, mood = -1, earTwitch = 0f)
    drawOval(color = Color(0xFF60A5FA), topLeft = Offset(cx + size.height * 0.10f, cy - size.height * 0.05f + pulse * 4f), size = Size(5f, 7f))
}

private fun DrawScope.drawSittingOrangeBody(cx: Float, cy: Float, wag: Float) {
    val h = size.height
    rotate(degrees = wag, pivot = Offset(cx + h * 0.08f, cy + h * 0.22f)) {
        drawOval(color = FoxOrangeDark, topLeft = Offset(cx + h * 0.04f, cy + h * 0.12f), size = Size(h * 0.34f, h * 0.20f))
        drawOval(color = FoxCream, topLeft = Offset(cx + h * 0.26f, cy + h * 0.14f), size = Size(h * 0.12f, h * 0.12f))
    }
    drawRoundRect(color = FoxOrangeFur, topLeft = Offset(cx - h * 0.16f, cy + h * 0.02f), size = Size(h * 0.32f, h * 0.32f), cornerRadius = CornerRadius(18f, 18f))
    drawOval(color = FoxCream, topLeft = Offset(cx - h * 0.09f, cy + h * 0.09f), size = Size(h * 0.18f, h * 0.22f))
}

private val ReusableFoxEarPath = Path()

private fun DrawScope.drawOrangeFoxHead(center: Offset, radius: Float, mood: Int, earTwitch: Float) {
    val earDrop = if (mood < 0) radius * 0.45f else 0f
    ReusableFoxEarPath.reset()
    ReusableFoxEarPath.apply {
        moveTo(center.x - radius * 0.85f, center.y - radius * 0.15f + earDrop)
        lineTo(center.x - radius * 0.95f - earDrop * 0.4f, center.y - radius * 1.15f + earDrop + earTwitch)
        lineTo(center.x - radius * 0.18f, center.y - radius * 0.65f + earDrop * 0.3f)
        close()
    }
    drawPath(ReusableFoxEarPath, FoxOrangeDark)

    ReusableFoxEarPath.reset()
    ReusableFoxEarPath.apply {
        moveTo(center.x + radius * 0.85f, center.y - radius * 0.15f + earDrop)
        lineTo(center.x + radius * 0.95f + earDrop * 0.4f, center.y - radius * 1.15f + earDrop - earTwitch)
        lineTo(center.x + radius * 0.18f, center.y - radius * 0.65f + earDrop * 0.3f)
        close()
    }
    drawPath(ReusableFoxEarPath, FoxOrangeDark)

    drawCircle(color = FoxOrangeFur, radius = radius, center = center)
    drawOval(color = FoxCream, topLeft = Offset(center.x - radius * 0.85f, center.y + radius * 0.05f), size = Size(radius * 0.72f, radius * 0.68f))
    drawOval(color = FoxCream, topLeft = Offset(center.x + radius * 0.13f, center.y + radius * 0.05f), size = Size(radius * 0.72f, radius * 0.68f))

    val eyeY = center.y - radius * 0.08f
    if (mood < 0) {
        drawLine(FoxEarDark, Offset(center.x - radius * 0.48f, eyeY + 2f), Offset(center.x - radius * 0.22f, eyeY - 2f), strokeWidth = 3f, cap = StrokeCap.Round)
        drawLine(FoxEarDark, Offset(center.x + radius * 0.22f, eyeY - 2f), Offset(center.x + radius * 0.48f, eyeY + 2f), strokeWidth = 3f, cap = StrokeCap.Round)
    } else {
        drawCircle(FoxEarDark, radius = radius * 0.14f, center = Offset(center.x - radius * 0.34f, eyeY))
        drawCircle(FoxEarDark, radius = radius * 0.14f, center = Offset(center.x + radius * 0.34f, eyeY))
    }
    drawCircle(color = FoxEarDark, radius = radius * 0.14f, center = Offset(center.x, center.y + radius * 0.42f))
}

@Composable
private fun FoxMascotAnimatedCanvas(
    effectiveState: TunnelState,
    reduceMotion: Boolean,
) {
    val runPhaseState: State<Float>
    val breatheState: State<Float>
    val sparkleState: State<Float>
    val lifecycleStarted = rememberIsLifecycleStarted()
    if (reduceMotion || !lifecycleStarted || effectiveState is TunnelState.Disconnected) {
        runPhaseState = remember { mutableFloatStateOf(0.8f) }
        breatheState = remember { mutableFloatStateOf(0.5f) }
        sparkleState = remember { mutableFloatStateOf(45f) }
    } else {
        val transition = rememberInfiniteTransition(label = "fox_mascot")
        runPhaseState = if (effectiveState is TunnelState.Connecting) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 480, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "run_phase",
            )
        } else {
            remember { mutableFloatStateOf(0.8f) }
        }
        breatheState = if (effectiveState is TunnelState.Connected || effectiveState is TunnelState.Error) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "breathe",
            )
        } else {
            remember { mutableFloatStateOf(0.5f) }
        }
        sparkleState = if (effectiveState is TunnelState.Connected) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 4200, easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
                label = "sparkle_spin",
            )
        } else {
            remember { mutableFloatStateOf(45f) }
        }
    }

    Canvas(
        modifier = Modifier
            .size(width = 76.dp, height = 58.dp)
            .clearAndSetSemantics {},
    ) {
        when (effectiveState) {
            is TunnelState.Connecting -> drawRunningOrangeFox(runPhaseState.value)
            is TunnelState.Connected -> drawHappyOrangeFox(breatheState.value, sparkleState.value)
            is TunnelState.Error -> drawSadOrangeFox(breatheState.value)
            TunnelState.Disconnected -> drawIdleOrangeFox(breatheState.value)
        }
    }
}
