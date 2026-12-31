package ir.pnifox.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.YaldaSeasonWindow
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private enum class DesktopYaldaKind {
    SNOWFLAKE,
    POMEGRANATE_ARIL,
    GOLD_STAR,
}

private data class DesktopYaldaParticle(
    val startXNorm: Float,
    val startYNorm: Float,
    val radiusDp: Float,
    val speedNormPerSec: Float,
    val driftAmpNorm: Float,
    val driftFreq: Float,
    val phaseRad: Float,
    val baseAlpha: Float,
    val kind: DesktopYaldaKind,
)

/**
 * Seasonal Shab-e Yalda snowfall overlay for Desktop (Windows & Linux).
 * Active strictly during [YaldaSeasonWindow] (Asia/Tehran time) and automatically
 * fades out and unmounts when the window ends.
 */
@Composable
fun DesktopYaldaSnowfallOverlay(
    modifier: Modifier = Modifier,
    particleCount: Int = 56,
    animate: Boolean = true,
) {
    var isActiveWindow by remember { mutableStateOf(YaldaSeasonWindow.isYaldaActive()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(15 * 60_000L)
            isActiveWindow = YaldaSeasonWindow.isYaldaActive()
        }
    }

    val masterAlpha by animateFloatAsState(
        targetValue = if (isActiveWindow) 1f else 0f,
        animationSpec = tween(durationMillis = if (isActiveWindow) 1200 else 1500),
        label = "desktop_yalda_snowfall_alpha",
    )

    if (masterAlpha <= 0.01f) return

    val particles = remember(particleCount) {
        val rng = Random(1405_09_30)
        List(particleCount) { idx ->
            val kind = when {
                idx % 10 == 0 -> DesktopYaldaKind.GOLD_STAR
                idx % 5 == 0 -> DesktopYaldaKind.POMEGRANATE_ARIL
                else -> DesktopYaldaKind.SNOWFLAKE
            }
            DesktopYaldaParticle(
                startXNorm = rng.nextFloat(),
                startYNorm = rng.nextFloat(),
                radiusDp = when (kind) {
                    DesktopYaldaKind.SNOWFLAKE -> 1.8f + rng.nextFloat() * 2.8f
                    DesktopYaldaKind.POMEGRANATE_ARIL -> 2.6f + rng.nextFloat() * 1.8f
                    DesktopYaldaKind.GOLD_STAR -> 2.0f + rng.nextFloat() * 1.6f
                },
                speedNormPerSec = when (kind) {
                    DesktopYaldaKind.SNOWFLAKE -> 0.028f + rng.nextFloat() * 0.042f
                    DesktopYaldaKind.POMEGRANATE_ARIL -> 0.036f + rng.nextFloat() * 0.040f
                    DesktopYaldaKind.GOLD_STAR -> 0.022f + rng.nextFloat() * 0.028f
                },
                driftAmpNorm = 0.010f + rng.nextFloat() * 0.020f,
                driftFreq = 0.45f + rng.nextFloat() * 0.85f,
                phaseRad = (rng.nextFloat() * 2.0 * PI).toFloat(),
                baseAlpha = when (kind) {
                    DesktopYaldaKind.SNOWFLAKE -> 0.22f + rng.nextFloat() * 0.26f
                    DesktopYaldaKind.POMEGRANATE_ARIL -> 0.32f + rng.nextFloat() * 0.20f
                    DesktopYaldaKind.GOLD_STAR -> 0.28f + rng.nextFloat() * 0.22f
                },
                kind = kind,
            )
        }
    }

    val isWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(isActiveWindow, animate, isWindowFocused) {
        if (!isActiveWindow || !animate || !isWindowFocused) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    elapsedSec = (elapsedSec + dt) % 3600f
                }
                lastNanos = frameNanos
            }
        }
    }

    val rubyColor = Color(0xFFE11D48)
    val rubyHighlight = Color(0xFFFFB3C1)
    val goldColor = Color(0xFFFBBF24)
    val snowColor = Color(0xFFEFF6FF)
    val arilPath = remember { Path() }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val t = elapsedSec

        for (p in particles) {
            val yNorm = (p.startYNorm + t * p.speedNormPerSec) % 1.08f - 0.04f
            val xNorm = (p.startXNorm + sin(t * p.driftFreq + p.phaseRad) * p.driftAmpNorm)
                .let { if (it < -0.05f) it + 1.1f else if (it > 1.05f) it - 1.1f else it }
            val cx = xNorm * w
            val cy = yNorm * h
            val r = p.radiusDp.dp.toPx()
            val alpha = (p.baseAlpha * masterAlpha).coerceIn(0f, 1f)

            when (p.kind) {
                DesktopYaldaKind.SNOWFLAKE -> {
                    drawCircle(color = snowColor.copy(alpha = alpha * 0.35f), radius = r * 1.7f, center = Offset(cx, cy))
                    drawCircle(color = snowColor.copy(alpha = alpha), radius = r, center = Offset(cx, cy))
                    if (p.radiusDp > 3.2f) {
                        val arm = r * 1.45f
                        for (k in 0 until 3) {
                            val ang = (k * PI / 3.0) + (t * 0.35f + p.phaseRad)
                            val dx = (cos(ang) * arm).toFloat()
                            val dy = (sin(ang) * arm).toFloat()
                            drawLine(
                                color = snowColor.copy(alpha = alpha * 0.75f),
                                start = Offset(cx - dx, cy - dy),
                                end = Offset(cx + dx, cy + dy),
                                strokeWidth = 1.1f,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }

                DesktopYaldaKind.POMEGRANATE_ARIL -> {
                    arilPath.reset()
                    arilPath.moveTo(cx, cy - r * 1.35f)
                    arilPath.lineTo(cx + r * 0.85f, cy)
                    arilPath.lineTo(cx, cy + r * 1.15f)
                    arilPath.lineTo(cx - r * 0.85f, cy)
                    arilPath.close()
                    drawPath(path = arilPath, color = rubyColor.copy(alpha = alpha))
                    drawCircle(
                        color = rubyHighlight.copy(alpha = alpha * 0.85f),
                        radius = r * 0.28f,
                        center = Offset(cx - r * 0.22f, cy - r * 0.30f),
                    )
                }

                DesktopYaldaKind.GOLD_STAR -> {
                    val twinkle = (0.65f + 0.35f * sin(t * 2.4f + p.phaseRad)).coerceIn(0.3f, 1f)
                    val a = alpha * twinkle
                    val arm = r * 1.55f
                    drawLine(
                        color = goldColor.copy(alpha = a),
                        start = Offset(cx - arm, cy),
                        end = Offset(cx + arm, cy),
                        strokeWidth = 1.3f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = goldColor.copy(alpha = a),
                        start = Offset(cx, cy - arm),
                        end = Offset(cx, cy + arm),
                        strokeWidth = 1.3f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(color = goldColor.copy(alpha = a), radius = r * 0.45f, center = Offset(cx, cy))
                }
            }
        }
    }
}
