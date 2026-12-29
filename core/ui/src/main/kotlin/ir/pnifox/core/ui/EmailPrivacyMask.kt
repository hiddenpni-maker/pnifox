package ir.pnifox.core.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Masks ~90% of an email address or account username for screen privacy.
 * Example: "alireza.dev@gmail.com" -> "a••••••@•••••"
 *          "hiddenpni" -> "h••••••••"
 */
fun maskEmailForPrivacy(raw: String, revealed: Boolean): String {
    val clean = raw.trim()
    if (revealed || clean.isEmpty()) return raw
    val atIdx = clean.indexOf('@')
    return if (atIdx >= 0) {
        val local = clean.substring(0, atIdx)
        val firstChar = local.firstOrNull()?.toString().orEmpty()
        "${firstChar}••••••@•••••"
    } else {
        val firstChar = clean.firstOrNull()?.toString().orEmpty()
        "${firstChar}••••••••"
    }
}

/**
 * Animated Fox-Eye privacy toggle button (چشم روباهی متحرک).
 * Smoothly opens/closes the fox eyelid with pointed fox ears, vertical slit pupil,
 * catchlight glint, and a subtle periodic natural blink while revealed.
 */
@Composable
fun FoxEyePrivacyToggle(
    revealed: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    var blinking by remember { mutableStateOf(false) }

    LaunchedEffect(revealed) {
        blinking = false
        while (revealed) {
            delay(4_200L)
            blinking = true
            delay(130L)
            blinking = false
        }
    }

    val lidOpenness by animateFloatAsState(
        targetValue = when {
            !revealed -> 0f
            blinking -> 0.08f
            else -> 1f
        },
        animationSpec = if (blinking) {
            tween(durationMillis = 95, easing = FastOutSlowInEasing)
        } else {
            spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)
        },
        label = "fox_eye_openness",
    )

    val popScale by animateFloatAsState(
        targetValue = if (revealed) 1.06f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium),
        label = "fox_eye_scale",
    )

    val foxOrange = Color(0xFFFF7A1A)
    val foxIrisAmber = Color(0xFFFFA726)
    val foxPupilDark = Color(0xFF1A120B)
    val mutedLid = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceBg = if (revealed) {
        foxOrange.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val cdText = if (revealed) {
        tr("Hide full email", "مخفی کردن ایمیل")
    } else {
        tr("Show full email", "نمایش کامل ایمیل")
    }

    val leftEarPath = remember { Path() }
    val rightEarPath = remember { Path() }
    val eyePath = remember { Path() }
    val closedLidPath = remember { Path() }
    val touchSize = if (size < 48.dp) 48.dp else size

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(touchSize)
            .clip(CircleShape)
            .clickable(onClick = onToggle)
            .semantics {
                role = Role.Button
                contentDescription = cdText
            },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(surfaceBg)
                .graphicsLayer {
                    scaleX = popScale
                    scaleY = popScale
                },
        ) {
        Canvas(modifier = Modifier.size(size * 0.68f)) {
            val w = this.size.width
            val h = this.size.height
            val cx = w * 0.5f
            val cy = h * 0.58f
            val eyeHalfW = w * 0.44f
            val maxEyeHalfH = h * 0.28f
            val curHalfH = maxEyeHalfH * lidOpenness.coerceIn(0f, 1f)

            val earColor = if (revealed) foxOrange else foxOrange.copy(alpha = 0.68f)
            val outlineColor = if (revealed) foxOrange else mutedLid

            // Tiny pointed fox ears above the eye
            leftEarPath.reset()
            leftEarPath.apply {
                moveTo(cx - eyeHalfW * 0.72f, cy - maxEyeHalfH * 0.75f)
                lineTo(cx - eyeHalfW * 0.92f, h * 0.08f)
                lineTo(cx - eyeHalfW * 0.22f, cy - maxEyeHalfH * 1.02f)
                close()
            }
            rightEarPath.reset()
            rightEarPath.apply {
                moveTo(cx + eyeHalfW * 0.72f, cy - maxEyeHalfH * 0.75f)
                lineTo(cx + eyeHalfW * 0.92f, h * 0.08f)
                lineTo(cx + eyeHalfW * 0.22f, cy - maxEyeHalfH * 1.02f)
                close()
            }
            drawPath(leftEarPath, color = earColor)
            drawPath(rightEarPath, color = earColor)

            if (curHalfH > 1.1f) {
                // Almond fox-eye shape clipped for iris & vertical slit pupil
                eyePath.reset()
                eyePath.apply {
                    moveTo(cx - eyeHalfW, cy)
                    quadraticBezierTo(cx, cy - curHalfH * 1.85f, cx + eyeHalfW, cy)
                    quadraticBezierTo(cx, cy + curHalfH * 1.75f, cx - eyeHalfW, cy)
                    close()
                }

                // Soft warm sclera fill
                drawPath(eyePath, color = Color.White.copy(alpha = 0.92f))

                clipPath(eyePath) {
                    val irisRadius = maxEyeHalfH * 0.95f
                    drawCircle(
                        color = foxIrisAmber,
                        radius = irisRadius,
                        center = Offset(cx, cy),
                    )
                    // Signature vertical fox slit pupil
                    val pupilW = irisRadius * 0.56f
                    val pupilH = irisRadius * 1.52f
                    drawOval(
                        color = foxPupilDark,
                        topLeft = Offset(cx - pupilW / 2f, cy - pupilH / 2f),
                        size = Size(pupilW, pupilH),
                    )
                    // Specular sparkle catchlight
                    drawCircle(
                        color = Color.White,
                        radius = irisRadius * 0.22f,
                        center = Offset(cx + irisRadius * 0.26f, cy - irisRadius * 0.26f),
                    )
                }

                // Crisp fox-eye contour
                drawPath(
                    path = eyePath,
                    color = outlineColor,
                    style = Stroke(width = w * 0.075f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            } else {
                // Sleeping / masked closed fox eyelid arc with cute outer flicks
                closedLidPath.reset()
                closedLidPath.apply {
                    moveTo(cx - eyeHalfW, cy - h * 0.03f)
                    quadraticBezierTo(cx, cy + maxEyeHalfH * 0.92f, cx + eyeHalfW, cy - h * 0.03f)
                }
                drawPath(
                    path = closedLidPath,
                    color = outlineColor,
                    style = Stroke(width = w * 0.085f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                // Subtle eyelashes / closed-lid ticks
                val lashY = cy + maxEyeHalfH * 0.36f
                drawLine(
                    color = outlineColor.copy(alpha = 0.8f),
                    start = Offset(cx - eyeHalfW * 0.42f, lashY),
                    end = Offset(cx - eyeHalfW * 0.54f, lashY + h * 0.14f),
                    strokeWidth = w * 0.065f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = outlineColor.copy(alpha = 0.8f),
                    start = Offset(cx, cy + maxEyeHalfH * 0.46f),
                    end = Offset(cx, cy + maxEyeHalfH * 0.46f + h * 0.15f),
                    strokeWidth = w * 0.065f,
                    cap = StrokeCap.Round,
                )
                drawLine(
                    color = outlineColor.copy(alpha = 0.8f),
                    start = Offset(cx + eyeHalfW * 0.42f, lashY),
                    end = Offset(cx + eyeHalfW * 0.54f, lashY + h * 0.14f),
                    strokeWidth = w * 0.065f,
                    cap = StrokeCap.Round,
                )
            }
        }
        }
    }
}
