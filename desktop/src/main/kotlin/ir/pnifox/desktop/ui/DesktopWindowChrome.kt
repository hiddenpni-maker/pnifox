package ir.pnifox.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.FrameWindowScope
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import ir.pnifox.core.model.TunnelState
import java.awt.Cursor
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.awt.Rectangle
import java.awt.Toolkit
import kotlin.math.abs

/**
 * Updates [Frame.maximizedBounds] to the usable work area of the monitor currently hosting [window]
 * so maximizing an undecorated window never covers the Windows Taskbar or Linux desktop panels.
 */
fun syncWindowMaximizedBounds(window: Frame) {
    runCatching {
        val gc = window.graphicsConfiguration
        val usable = if (gc != null) {
            val bounds = gc.bounds
            val insets = Toolkit.getDefaultToolkit().getScreenInsets(gc)
            Rectangle(
                bounds.x + insets.left,
                bounds.y + insets.top,
                (bounds.width - insets.left - insets.right).coerceAtLeast(640),
                (bounds.height - insets.top - insets.bottom).coerceAtLeast(480),
            )
        } else {
            GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        }
        window.maximizedBounds = usable
    }
}

/**
 * Sleek full-width integrated custom title bar for the undecorated Desktop window.
 * Keeps window controls (Minimize, Maximize/Restore, Close) anchored to physical top-right
 * even when the app language is Persian (RTL), matching native Windows/Linux expectations.
 */
@Composable
fun FrameWindowScope.DesktopWindowTitleBar(
    appVersion: String,
    tunnelState: TunnelState,
    logoPainter: Painter?,
    windowState: WindowState,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val isMaximizedOrFullscreen = windowState.placement == WindowPlacement.Maximized ||
        windowState.placement == WindowPlacement.Fullscreen

    val statusColor = when (tunnelState) {
        is TunnelState.Connected -> DesktopSpatialTokens.Success
        is TunnelState.Connecting -> DesktopSpatialTokens.AccentCyan
        is TunnelState.Error -> DesktopSpatialTokens.Error
        TunnelState.Disconnected -> DesktopSpatialTokens.TextDisabled
    }
    val statusLabel = when (tunnelState) {
        is TunnelState.Connected -> dtr("Protected", "متصل و امن")
        is TunnelState.Connecting -> dtr("Connecting...", "در حال اتصال...")
        is TunnelState.Error -> dtr("Attention", "نیاز به بررسی")
        TunnelState.Disconnected -> dtr("Standby", "آماده اتصال")
    }

    val titleBarBrush = Brush.horizontalGradient(
        colors = listOf(
            palette.drawerBg.copy(alpha = 0.98f),
            palette.bgMain.copy(alpha = 0.96f),
            palette.bgMain.copy(alpha = 0.94f),
        ),
    )

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .background(titleBarBrush),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                var lastPressMs by remember { mutableStateOf(0L) }
                var lastPressPos by remember { mutableStateOf(Offset.Zero) }

                WindowDraggableArea(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Press) {
                                            val pos = event.changes.firstOrNull()?.position ?: Offset.Zero
                                            val now = System.currentTimeMillis()
                                            val closeEnough = abs(pos.x - lastPressPos.x) < 12f &&
                                                abs(pos.y - lastPressPos.y) < 12f
                                            if (now - lastPressMs in 1L..380L && closeEnough) {
                                                lastPressMs = 0L
                                                onToggleMaximize()
                                            } else {
                                                lastPressMs = now
                                                lastPressPos = pos
                                            }
                                        }
                                    }
                                }
                            }
                            .padding(start = 12.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (logoPainter != null) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                modifier = Modifier.size(22.dp),
                            ) {
                                Image(
                                    painter = logoPainter,
                                    contentDescription = "pnifox",
                                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                                )
                            }
                        }

                        Text(
                            text = "pnifox",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = palette.textPrimary,
                            maxLines = 1,
                        )

                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = palette.cardSurface.copy(alpha = if (palette.isDark) 0.75f else 0.90f),
                            border = BorderStroke(1.dp, palette.cardBorder.copy(alpha = 0.55f)),
                        ) {
                            Text(
                                text = "v$appVersion",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                maxLines = 1,
                            )
                        }

                        Spacer(Modifier.width(4.dp))

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = statusColor.copy(alpha = if (palette.isDark) 0.14f else 0.12f),
                            border = BorderStroke(1.dp, statusColor.copy(alpha = 0.35f)),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(statusColor),
                                )
                                Text(
                                    text = statusLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = statusColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Native-style modern window control buttons (physical top-right)
                Row(
                    modifier = Modifier.fillMaxHeight(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    WindowControlButton(
                        description = "Minimize",
                        isClose = false,
                        isDark = palette.isDark,
                        defaultIconColor = palette.textPrimary.copy(alpha = 0.84f),
                        onClick = onMinimize,
                    ) { tint ->
                        Canvas(modifier = Modifier.size(11.dp)) {
                            val y = size.height * 0.52f
                            drawLine(
                                color = tint,
                                start = Offset(0.5f, y),
                                end = Offset(size.width - 0.5f, y),
                                strokeWidth = 1.35.dp.toPx(),
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    WindowControlButton(
                        description = if (isMaximizedOrFullscreen) "Restore" else "Maximize",
                        isClose = false,
                        isDark = palette.isDark,
                        defaultIconColor = palette.textPrimary.copy(alpha = 0.84f),
                        onClick = onToggleMaximize,
                    ) { tint ->
                        Canvas(modifier = Modifier.size(11.dp)) {
                            val strokePx = 1.25.dp.toPx()
                            val corner = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx())
                            if (isMaximizedOrFullscreen) {
                                // Overlapping restore squares (Windows 11 style)
                                val frontSize = Size(size.width * 0.76f, size.height * 0.76f)
                                val backOffset = size.width * 0.24f
                                drawRoundRect(
                                    color = tint.copy(alpha = 0.75f),
                                    topLeft = Offset(backOffset, 0f),
                                    size = frontSize,
                                    cornerRadius = corner,
                                    style = Stroke(width = strokePx),
                                )
                                drawRoundRect(
                                    color = tint,
                                    topLeft = Offset(0f, backOffset),
                                    size = frontSize,
                                    cornerRadius = corner,
                                    style = Stroke(width = strokePx),
                                )
                            } else {
                                drawRoundRect(
                                    color = tint,
                                    topLeft = Offset(0.5f, 0.5f),
                                    size = Size(size.width - 1f, size.height - 1f),
                                    cornerRadius = corner,
                                    style = Stroke(width = strokePx),
                                )
                            }
                        }
                    }

                    WindowControlButton(
                        description = "Close",
                        isClose = true,
                        isDark = palette.isDark,
                        defaultIconColor = palette.textPrimary.copy(alpha = 0.88f),
                        onClick = onClose,
                    ) { tint ->
                        Canvas(modifier = Modifier.size(10.5.dp)) {
                            val strokePx = 1.4.dp.toPx()
                            val pad = 0.5f
                            drawLine(
                                color = tint,
                                start = Offset(pad, pad),
                                end = Offset(size.width - pad, size.height - pad),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = tint,
                                start = Offset(size.width - pad, pad),
                                end = Offset(pad, size.height - pad),
                                strokeWidth = strokePx,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }

            // Subtle hairline divider separating title bar from app content
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.cardBorder.copy(alpha = 0.45f)),
            )
        }
    }
}

@Composable
private fun WindowControlButton(
    description: String,
    isClose: Boolean,
    isDark: Boolean,
    defaultIconColor: Color,
    onClick: () -> Unit,
    icon: @Composable (Color) -> Unit,
) {
    var hovered by remember { mutableStateOf(false) }

    val targetBg = when {
        hovered && isClose -> Color(0xFFE81123)
        hovered -> if (isDark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
    val targetIconColor = if (hovered && isClose) Color.White else defaultIconColor

    val bgColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(durationMillis = 120),
        label = "winCtrlBg",
    )
    val iconColor by animateColorAsState(
        targetValue = targetIconColor,
        animationSpec = tween(durationMillis = 120),
        label = "winCtrlIcon",
    )

    Box(
        modifier = Modifier
            .width(46.dp)
            .fillMaxHeight()
            .background(bgColor)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val ev = awaitPointerEvent()
                        when (ev.type) {
                            PointerEventType.Enter -> hovered = true
                            PointerEventType.Exit -> hovered = false
                            else -> Unit
                        }
                    }
                }
            }
            .semantics {
                role = Role.Button
                contentDescription = description
            }
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon(iconColor)
    }
}

private enum class ResizeEdge(
    val cursorType: Int,
    val affectsLeft: Boolean = false,
    val affectsRight: Boolean = false,
    val affectsTop: Boolean = false,
    val affectsBottom: Boolean = false,
) {
    LEFT(Cursor.W_RESIZE_CURSOR, affectsLeft = true),
    RIGHT(Cursor.E_RESIZE_CURSOR, affectsRight = true),
    TOP(Cursor.N_RESIZE_CURSOR, affectsTop = true),
    BOTTOM(Cursor.S_RESIZE_CURSOR, affectsBottom = true),
    TOP_LEFT(Cursor.NW_RESIZE_CURSOR, affectsLeft = true, affectsTop = true),
    BOTTOM_LEFT(Cursor.SW_RESIZE_CURSOR, affectsLeft = true, affectsBottom = true),
    BOTTOM_RIGHT(Cursor.SE_RESIZE_CURSOR, affectsRight = true, affectsBottom = true),
}

/**
 * Invisible edge & corner resize hit zones for undecorated Desktop windows.
 * Disabled automatically when maximized or fullscreen, and leaves the top-right window
 * controls completely unobstructed.
 */
@Composable
fun FrameWindowScope.DesktopWindowResizeHandles(
    windowState: WindowState,
    minWidthPx: Int = 1100,
    minHeightPx: Int = 720,
) {
    if (windowState.placement != WindowPlacement.Floating) return

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Top edge (leaves top-right 140.dp clear for Minimize/Maximize/Close buttons)
            ResizeHandleZone(
                window = window,
                edge = ResizeEdge.TOP,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 140.dp)
                    .height(4.dp),
            )
            // Bottom edge
            ResizeHandleZone(
                window = window,
                edge = ResizeEdge.BOTTOM,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp)
                    .height(5.dp),
            )
            // Left edge
            ResizeHandleZone(
                window = window,
                edge = ResizeEdge.LEFT,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxHeight()
                    .padding(vertical = 10.dp)
                    .width(5.dp),
            )
            // Right edge (starts below title bar so Close button is flush to the right edge)
            ResizeHandleZone(
                window = window,
                edge = ResizeEdge.RIGHT,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .fillMaxHeight()
                    .padding(top = 40.dp, bottom = 10.dp)
                    .width(5.dp),
            )
            // Corners
            ResizeHandleZone(
                window = window,
                edge = ResizeEdge.TOP_LEFT,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(9.dp),
            )
            ResizeHandleZone(
                window = window,
                edge = ResizeEdge.BOTTOM_LEFT,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(10.dp),
            )
            ResizeHandleZone(
                window = window,
                edge = ResizeEdge.BOTTOM_RIGHT,
                minWidthPx = minWidthPx,
                minHeightPx = minHeightPx,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(10.dp),
            )
        }
    }
}

@Composable
private fun BoxScope.ResizeHandleZone(
    window: Frame,
    edge: ResizeEdge,
    minWidthPx: Int,
    minHeightPx: Int,
    modifier: Modifier,
) {
    val cursorIcon = remember(edge) { PointerIcon(Cursor.getPredefinedCursor(edge.cursorType)) }
    var startMouseX by remember { mutableStateOf(0) }
    var startMouseY by remember { mutableStateOf(0) }
    var startBounds by remember { mutableStateOf(Rectangle()) }

    Box(
        modifier = modifier
            .pointerHoverIcon(cursorIcon)
            .pointerInput(edge, minWidthPx, minHeightPx) {
                detectDragGestures(
                    onDragStart = {
                        val pt = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return@detectDragGestures
                        startMouseX = pt.x
                        startMouseY = pt.y
                        startBounds = Rectangle(window.bounds)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        val pt = runCatching { MouseInfo.getPointerInfo()?.location }.getOrNull() ?: return@detectDragGestures
                        val dx = pt.x - startMouseX
                        val dy = pt.y - startMouseY

                        var newX = startBounds.x
                        var newY = startBounds.y
                        var newW = startBounds.width
                        var newH = startBounds.height

                        if (edge.affectsRight) {
                            newW = (startBounds.width + dx).coerceAtLeast(minWidthPx)
                        }
                        if (edge.affectsLeft) {
                            val clampedW = (startBounds.width - dx).coerceAtLeast(minWidthPx)
                            newX = startBounds.x + (startBounds.width - clampedW)
                            newW = clampedW
                        }
                        if (edge.affectsBottom) {
                            newH = (startBounds.height + dy).coerceAtLeast(minHeightPx)
                        }
                        if (edge.affectsTop) {
                            val clampedH = (startBounds.height - dy).coerceAtLeast(minHeightPx)
                            newY = startBounds.y + (startBounds.height - clampedH)
                            newH = clampedH
                        }

                        if (newX != window.x || newY != window.y || newW != window.width || newH != window.height) {
                            window.setBounds(newX, newY, newW, newH)
                        }
                    },
                )
            },
    )
}
