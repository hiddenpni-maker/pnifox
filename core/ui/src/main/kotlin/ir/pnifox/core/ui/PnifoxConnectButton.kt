package ir.pnifox.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Animated Orbital Connect Button with unmistakable instant visual states:
 * - Disconnected / Off: Vibrant Red (#EF4444) with calm breathing halo pulse
 * - Connecting: Electric Blue -> Cyan (#278CFF -> #32D5EE) spinning orbital sweep
 * - Connected: Radiant Emerald Green (#10B981) with expanding radar shield pulse
 */
@Composable
fun PnifoxConnectButton(
    isConnected: Boolean,
    isConnecting: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 88.dp,
    contentDescription: String = "Toggle Connection",
) {
    val redOff = Color(0xFFEF4444)
    val greenOn = Color(0xFF10B981)
    val blueConnecting = PnifoxSpatialTokens.AccentBlue

    val targetColor = when {
        isConnected -> greenOn
        isConnecting -> blueConnecting
        else -> redOff
    }
    val orbColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 320),
        label = "connectOrbColor",
    )

    val reduceMotion = LocalTouchExplorationEnabled.current || !rememberIsLifecycleStarted()
    val spinAngleState: State<Float>
    val waveExpandState: State<Float>
    if (reduceMotion) {
        spinAngleState = remember { mutableFloatStateOf(0f) }
        waveExpandState = remember { mutableFloatStateOf(0.35f) }
    } else if (isConnecting) {
        val transition = rememberInfiniteTransition(label = "spatialOrbSpin")
        spinAngleState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1050, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "ringSpin",
        )
        waveExpandState = remember { mutableFloatStateOf(0f) }
    } else if (isConnected) {
        val transition = rememberInfiniteTransition(label = "spatialOrbWave")
        spinAngleState = remember { mutableFloatStateOf(0f) }
        waveExpandState = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1750, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "waveExpand",
        )
    } else {
        spinAngleState = remember { mutableFloatStateOf(0f) }
        waveExpandState = remember { mutableFloatStateOf(0f) }
    }

    val stateLabel = when {
        isConnected -> tr("Connected", "متصل")
        isConnecting -> tr("Connecting", "در حال اتصال")
        else -> tr("Disconnected", "قطع")
    }
    val actionLabel = when {
        isConnected -> tr("Disconnect", "قطع اتصال")
        isConnecting -> tr("Cancel connection", "لغو اتصال")
        else -> tr("Connect", "اتصال")
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                stateDescription = stateLabel
                this.contentDescription = contentDescription
            }
            .clickable(onClickLabel = actionLabel, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val maxR = this.size.minDimension / 2f
            val baseR = maxR - 8.dp.toPx()
            if (isConnecting) {
                drawCircle(
                    color = PnifoxSpatialTokens.AccentBlue.copy(alpha = 0.22f),
                    radius = baseR,
                    style = Stroke(width = 3.dp.toPx()),
                )
                rotate(degrees = spinAngleState.value) {
                    val sweep = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.45f to PnifoxSpatialTokens.AccentBlue.copy(alpha = 0.5f),
                        0.85f to PnifoxSpatialTokens.AccentCyan,
                        1.0f to Color.White.copy(alpha = 0.95f),
                    )
                    val arcSize = baseR * 2f
                    val arcTopLeft = androidx.compose.ui.geometry.Offset(center.x - baseR, center.y - baseR)
                    drawArc(
                        brush = sweep,
                        startAngle = 0f,
                        sweepAngle = 305f,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = androidx.compose.ui.geometry.Size(arcSize, arcSize),
                        style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            } else {
                // Expanding concentric radar pulse (Emerald when connected, Red when standby)
                val waveExpand = waveExpandState.value
                val pulseR = baseR + waveExpand * 8.dp.toPx()
                val pulseAlpha = (1f - waveExpand) * (if (isConnected) 0.58f else 0.36f)
                drawCircle(
                    color = orbColor.copy(alpha = pulseAlpha),
                    radius = pulseR,
                    style = Stroke(width = 2.4.dp.toPx()),
                )
                drawCircle(
                    color = orbColor.copy(alpha = if (isConnected) 0.72f else 0.48f),
                    radius = baseR,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }

        // Keep button Surface geometry static so Android Accessibility never floods bounds-changed events
        Surface(
            modifier = Modifier
                .size(size - 18.dp)
                .border(1.5.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            shape = CircleShape,
            color = orbColor,
            shadowElevation = if (isConnected) 12.dp else 6.dp,
        ) {
            Box(
                modifier = Modifier.background(
                    Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = 0.22f),
                            Color.Transparent,
                        ),
                    ),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.PowerSettingsNew,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (size >= 84.dp) 32.dp else 26.dp),
                )
            }
        }
    }
}


@Composable
internal fun rememberIsLifecycleStarted(): Boolean {
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val startedState = androidx.compose.runtime.remember(lifecycleOwner) {
        androidx.compose.runtime.mutableStateOf(
            lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED),
        )
    }
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, _ ->
            startedState.value = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return startedState.value
}
