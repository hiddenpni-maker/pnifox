package ir.pnifox.core.ui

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

private enum class YaldaParticleKind {
    SNOWFLAKE,
    POMEGRANATE_ARIL,
    GOLD_STAR,
}

private data class YaldaParticle(
    val startXNorm: Float,
    val startYNorm: Float,
    val radiusDp: Float,
    val speedNormPerSec: Float,
    val driftAmpNorm: Float,
    val driftFreq: Float,
    val phaseRad: Float,
    val baseAlpha: Float,
    val kind: YaldaParticleKind,
)

/**
 * Telegram-inspired seasonal Shab-e Yalda snowfall overlay for Android.
 *
 * Renders delicate winter snowflakes, ruby pomegranate arils (دانه‌های انار),
 * and tiny warm gold stars across the entire app ONLY during [YaldaSeasonWindow].
 * Automatically fades out and unmounts once the Yalda window ends.
 * 100% touch-passthrough and respects accessibility reduced-motion.
 */
@Composable
fun YaldaSnowfallOverlay(
    modifier: Modifier = Modifier,
    particleCount: Int = 42,
) {
    val touchExploration = LocalTouchExplorationEnabled.current
    var isActiveWindow by remember { mutableStateOf(YaldaSeasonWindow.isYaldaActive()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(15 * 60_000L)
            isActiveWindow = YaldaSeasonWindow.isYaldaActive()
        }
    }

    val shouldRender = isActiveWindow && !touchExploration
    val masterAlpha by animateFloatAsState(
        targetValue = if (shouldRender) 1f else 0f,
        animationSpec = tween(durationMillis = if (shouldRender) 1200 else 1500),
        label = "yalda_snowfall_alpha",
    )

    if (masterAlpha <= 0.01f) return

    val safeCount = particleCount.coerceAtLeast(0)
    val particles = remember(safeCount) {
        val rng = Random(1405_09_30)
        List(safeCount) { idx ->
            val kind = when {
                idx % 10 == 0 -> YaldaParticleKind.GOLD_STAR
                idx % 5 == 0 -> YaldaParticleKind.POMEGRANATE_ARIL
                else -> YaldaParticleKind.SNOWFLAKE
            }
            YaldaParticle(
                startXNorm = rng.nextFloat(),
                startYNorm = rng.nextFloat(),
                radiusDp = when (kind) {
                    YaldaParticleKind.SNOWFLAKE -> 1.8f + rng.nextFloat() * 2.8f
                    YaldaParticleKind.POMEGRANATE_ARIL -> 2.6f + rng.nextFloat() * 1.8f
                    YaldaParticleKind.GOLD_STAR -> 2.0f + rng.nextFloat() * 1.6f
                },
                speedNormPerSec = when (kind) {
                    YaldaParticleKind.SNOWFLAKE -> 0.032f + rng.nextFloat() * 0.048f
                    YaldaParticleKind.POMEGRANATE_ARIL -> 0.042f + rng.nextFloat() * 0.045f
                    YaldaParticleKind.GOLD_STAR -> 0.025f + rng.nextFloat() * 0.032f
                },
                driftAmpNorm = 0.012f + rng.nextFloat() * 0.024f,
                driftFreq = 0.45f + rng.nextFloat() * 0.85f,
                phaseRad = (rng.nextFloat() * 2.0 * PI).toFloat(),
                baseAlpha = when (kind) {
                    YaldaParticleKind.SNOWFLAKE -> 0.24f + rng.nextFloat() * 0.28f
                    YaldaParticleKind.POMEGRANATE_ARIL -> 0.34f + rng.nextFloat() * 0.22f
                    YaldaParticleKind.GOLD_STAR -> 0.30f + rng.nextFloat() * 0.24f
                },
                kind = kind,
            )
        }
    }

    val lifecycleStarted = rememberIsLifecycleStarted()
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(shouldRender, lifecycleStarted) {
        if (!shouldRender || !lifecycleStarted) return@LaunchedEffect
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
                YaldaParticleKind.SNOWFLAKE -> {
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

                YaldaParticleKind.POMEGRANATE_ARIL -> {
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

                YaldaParticleKind.GOLD_STAR -> {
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
