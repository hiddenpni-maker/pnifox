package ir.pnifox.desktop.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.AetherProtocol
import ir.pnifox.core.model.MasqueTransport

enum class BrandLogoKind {
    MASQUE,
    WIREGUARD,
    NESTED_TUNNEL,
    PSIPHON,
    TOR,
    AKAMAI_CDN,
    HTTP2,
    HTTP3,
    WARP_DIRECT,
}

fun logoForProtocol(protocol: AetherProtocol): BrandLogoKind = when (protocol) {
    AetherProtocol.MASQUE -> BrandLogoKind.MASQUE
    AetherProtocol.WIREGUARD -> BrandLogoKind.WIREGUARD
    AetherProtocol.WARP_IN_WARP,
    AetherProtocol.MASQUE_IN_MASQUE,
    AetherProtocol.WIREGUARD_OVER_MASQUE,
    -> BrandLogoKind.NESTED_TUNNEL
}

fun logoForTransport(transport: MasqueTransport): BrandLogoKind = when (transport) {
    MasqueTransport.HTTP2 -> BrandLogoKind.HTTP2
    MasqueTransport.HTTP3 -> BrandLogoKind.HTTP3
}

@Composable
fun AnimatedProtocolBrandLogo(
    kind: BrandLogoKind,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
) {
    val (icon, tint) = when (kind) {
        BrandLogoKind.MASQUE -> Icons.Rounded.Bolt to Color(0xFF32D5EE)
        BrandLogoKind.WIREGUARD -> Icons.Rounded.VpnKey to Color(0xFF35C98A)
        BrandLogoKind.NESTED_TUNNEL -> Icons.Rounded.Layers to Color(0xFFA78BFA)
        BrandLogoKind.PSIPHON -> Icons.Rounded.Shield to Color(0xFF278CFF)
        BrandLogoKind.TOR -> Icons.Rounded.Security to Color(0xFFC084FC)
        BrandLogoKind.AKAMAI_CDN -> Icons.Rounded.Public to Color(0xFF32D5EE)
        BrandLogoKind.HTTP2 -> Icons.Rounded.SwapHoriz to MaterialTheme.colorScheme.onSurfaceVariant
        BrandLogoKind.HTTP3 -> Icons.Rounded.Speed to Color(0xFF35C98A)
        BrandLogoKind.WARP_DIRECT -> Icons.Rounded.Cloud to Color(0xFFF97316)
    }
    val isWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val pulse = if (animate && isWindowFocused) {
        val transition = rememberInfiniteTransition(label = "deskBrandLogoPulse")
        transition.animateFloat(
            initialValue = 0.94f,
            targetValue = 1.07f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse",
        ).value
    } else {
        1f
    }
    Box(
        modifier = modifier
            .size(size + 4.dp)
            .clip(CircleShape)
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(size * 0.85f)
                .scale(pulse),
        )
    }
}
