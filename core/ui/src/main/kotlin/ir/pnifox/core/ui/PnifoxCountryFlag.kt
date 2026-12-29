package ir.pnifox.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.pnifox.core.model.CountryFlagHelper

/**
 * Crisp vector Canvas country flags (works cleanly on every Android/OEM font without blank emoji squares).
 */
@Composable
fun PnifoxCountryFlag(
    locationOrCode: String,
    width: Dp = 24.dp,
    height: Dp = 17.dp,
    modifier: Modifier = Modifier,
) {
    val rawCode = CountryFlagHelper.extractCountryCode(locationOrCode)
    val code = if (rawCode == "UK") "GB" else rawCode
    val shape = RoundedCornerShape(4.dp)

    if (code == null || code == "AUTO") {
        Surface(
            modifier = modifier.size(width = width, height = height),
            shape = shape,
            color = Color(0xFF17253B),
            border = BorderStroke(0.7.dp, PnifoxSpatialTokens.AccentCyan.copy(alpha = 0.5f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Public,
                    contentDescription = tr("Auto", "خودکار"),
                    tint = PnifoxSpatialTokens.AccentCyan,
                    modifier = Modifier.size((height * 0.78f).coerceAtLeast(11.dp)),
                )
            }
        }
        return
    }

    val supported = setOf(
        "DE", "NL", "GB", "US", "FR", "AT", "CH", "FI", "SE", "NO", "DK", "BE",
        "CA", "AU", "JP", "SG", "IT", "ES", "PL", "CZ", "RO", "BG", "EE", "LT", "MX",
        "IE", "BR", "IN", "ID", "RS", "TR", "IR", "AE", "UA", "RU", "KR", "HK", "HU", "SK", "LV", "HR", "PT", "NZ",
    )
    if (code !in supported) {
        Box(
            modifier = modifier
                .size(width = width, height = height)
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0xFF278CFF), Color(0xFF1E3A8A))))
                .border(0.6.dp, Color.White.copy(alpha = 0.25f), shape),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = code, color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        }
        return
    }

    val flagPath = remember { Path() }
    Canvas(
        modifier = modifier
            .size(width = width, height = height)
            .clip(shape)
            .border(0.6.dp, Color.White.copy(alpha = 0.22f), shape)
            .semantics { contentDescription = code },
    ) {
        val w = size.width
        val h = size.height
        when (code) {
            "CA" -> {
                drawRect(Color(0xFFD80621), Offset(0f, 0f), Size(w * 0.25f, h))
                drawRect(Color.White, Offset(w * 0.25f, 0f), Size(w * 0.50f, h))
                drawRect(Color(0xFFD80621), Offset(w * 0.75f, 0f), Size(w * 0.25f, h))
                val cx = w / 2f; val cy = h / 2f
                flagPath.reset()
                val leaf = flagPath.apply {
                    moveTo(cx, cy - h * 0.34f); lineTo(cx + w * 0.06f, cy - h * 0.12f)
                    lineTo(cx + w * 0.14f, cy - h * 0.16f); lineTo(cx + w * 0.10f, cy + h * 0.04f)
                    lineTo(cx + w * 0.14f, cy + h * 0.12f); lineTo(cx + w * 0.03f, cy + h * 0.12f)
                    lineTo(cx + w * 0.02f, cy + h * 0.30f); lineTo(cx - w * 0.02f, cy + h * 0.30f)
                    lineTo(cx - w * 0.03f, cy + h * 0.12f); lineTo(cx - w * 0.14f, cy + h * 0.12f)
                    lineTo(cx - w * 0.10f, cy + h * 0.04f); lineTo(cx - w * 0.14f, cy - h * 0.16f)
                    lineTo(cx - w * 0.06f, cy - h * 0.12f); close()
                }
                drawPath(leaf, Color(0xFFD80621))
            }
            "IR" -> {
                drawRect(Color(0xFF239F40), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFDA0000), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
                drawCircle(Color(0xFFDA0000), radius = h * 0.11f, center = Offset(w / 2f, h / 2f))
            }
            "US" -> {
                drawRect(Color.White, Offset.Zero, size)
                val stripeH = h / 7f
                for (i in 0 until 7 step 2) drawRect(Color(0xFFB22234), Offset(0f, i * stripeH), Size(w, stripeH))
                drawRect(Color(0xFF3C3B6E), Offset.Zero, Size(w * 0.44f, h * 0.56f))
            }
            "DE" -> {
                drawRect(Color(0xFF141414), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color(0xFFDD0000), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFFFCE00), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "NL" -> {
                drawRect(Color(0xFFAE1C28), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFF21468B), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "FR" -> {
                drawRect(Color(0xFF0055A4), Offset(0f, 0f), Size(w / 3f, h))
                drawRect(Color.White, Offset(w / 3f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFEF4135), Offset(w * 2f / 3f, 0f), Size(w / 3f, h))
            }
            "BE" -> {
                drawRect(Color(0xFF141414), Offset(0f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFFDDA24), Offset(w / 3f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFEF3340), Offset(w * 2f / 3f, 0f), Size(w / 3f, h))
            }
            "AT" -> {
                drawRect(Color(0xFFED2939), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFED2939), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "IT" -> {
                drawRect(Color(0xFF009246), Offset(0f, 0f), Size(w / 3f, h))
                drawRect(Color.White, Offset(w / 3f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFCE2B37), Offset(w * 2f / 3f, 0f), Size(w / 3f, h))
            }
            "IE" -> {
                drawRect(Color(0xFF169B62), Offset(0f, 0f), Size(w / 3f, h))
                drawRect(Color.White, Offset(w / 3f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFFF883E), Offset(w * 2f / 3f, 0f), Size(w / 3f, h))
            }
            "MX" -> {
                drawRect(Color(0xFF006847), Offset.Zero, Size(w / 3f, h))
                drawRect(Color.White, Offset(w / 3f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFCE1126), Offset(2f * w / 3f, 0f), Size(w / 3f, h))
                drawCircle(Color(0xFF8B5A2B), radius = h * 0.16f, center = Offset(w / 2f, h / 2f))
            }
            "RO" -> {
                drawRect(Color(0xFF002B7F), Offset(0f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFFCD116), Offset(w / 3f, 0f), Size(w / 3f, h))
                drawRect(Color(0xFFCE1126), Offset(w * 2f / 3f, 0f), Size(w / 3f, h))
            }
            "GB" -> {
                drawRect(Color(0xFF012169), Offset.Zero, size)
                drawLine(Color.White, Offset(0f, 0f), Offset(w, h), strokeWidth = h * 0.22f)
                drawLine(Color.White, Offset(w, 0f), Offset(0f, h), strokeWidth = h * 0.22f)
                drawRect(Color.White, Offset(w * 0.38f, 0f), Size(w * 0.24f, h))
                drawRect(Color.White, Offset(0f, h * 0.34f), Size(w, h * 0.32f))
                drawRect(Color(0xFFC8102E), Offset(w * 0.43f, 0f), Size(w * 0.14f, h))
                drawRect(Color(0xFFC8102E), Offset(0f, h * 0.41f), Size(w, h * 0.18f))
            }
            "JP" -> {
                drawRect(Color.White, Offset.Zero, size)
                drawCircle(Color(0xFFBC002D), radius = h * 0.28f, center = Offset(w / 2f, h / 2f))
            }
            "KR" -> {
                drawRect(Color.White, Offset.Zero, size)
                drawCircle(Color(0xFFCD2E3A), radius = h * 0.24f, center = Offset(w / 2f, h * 0.46f))
                drawCircle(Color(0xFF0047A0), radius = h * 0.24f, center = Offset(w / 2f, h * 0.54f))
            }
            "PL" -> {
                drawRect(Color.White, Offset(0f, 0f), Size(w, h / 2f))
                drawRect(Color(0xFFDC143C), Offset(0f, h / 2f), Size(w, h / 2f))
            }
            "ID" -> {
                drawRect(Color(0xFFFF0000), Offset(0f, 0f), Size(w, h / 2f))
                drawRect(Color.White, Offset(0f, h / 2f), Size(w, h / 2f))
            }
            "CZ" -> {
                drawRect(Color.White, Offset(0f, 0f), Size(w, h / 2f))
                drawRect(Color(0xFFD7141A), Offset(0f, h / 2f), Size(w, h / 2f))
                flagPath.reset()
                val tri = flagPath.apply { moveTo(0f, 0f); lineTo(w * 0.45f, h / 2f); lineTo(0f, h); close() }
                drawPath(tri, Color(0xFF11457E))
            }
            "UA" -> {
                drawRect(Color(0xFF0057B7), Offset(0f, 0f), Size(w, h / 2f))
                drawRect(Color(0xFFFFD700), Offset(0f, h / 2f), Size(w, h / 2f))
            }
            "TR" -> {
                drawRect(Color(0xFFE30A17), Offset.Zero, size)
                drawCircle(Color.White, radius = h * 0.25f, center = Offset(w * 0.42f, h / 2f))
                drawCircle(Color(0xFFE30A17), radius = h * 0.20f, center = Offset(w * 0.47f, h / 2f))
                drawCircle(Color.White, radius = h * 0.085f, center = Offset(w * 0.63f, h / 2f))
            }
            "CH" -> {
                drawRect(Color(0xFFFF0000), Offset.Zero, size)
                drawRect(Color.White, Offset(w * 0.42f, h * 0.20f), Size(w * 0.16f, h * 0.60f))
                drawRect(Color.White, Offset(w * 0.28f, h * 0.39f), Size(w * 0.44f, h * 0.22f))
            }
            "SE" -> {
                drawRect(Color(0xFF006AA7), Offset.Zero, size)
                drawRect(Color(0xFFFECC00), Offset(w * 0.30f, 0f), Size(w * 0.16f, h))
                drawRect(Color(0xFFFECC00), Offset(0f, h * 0.40f), Size(w, h * 0.20f))
            }
            "FI" -> {
                drawRect(Color.White, Offset.Zero, size)
                drawRect(Color(0xFF003580), Offset(w * 0.30f, 0f), Size(w * 0.18f, h))
                drawRect(Color(0xFF003580), Offset(0f, h * 0.38f), Size(w, h * 0.24f))
            }
            "NO" -> {
                drawRect(Color(0xFFBA0C2F), Offset.Zero, size)
                drawRect(Color.White, Offset(w * 0.27f, 0f), Size(w * 0.20f, h))
                drawRect(Color.White, Offset(0f, h * 0.36f), Size(w, h * 0.28f))
                drawRect(Color(0xFF00205B), Offset(w * 0.31f, 0f), Size(w * 0.12f, h))
                drawRect(Color(0xFF00205B), Offset(0f, h * 0.42f), Size(w, h * 0.16f))
            }
            "DK" -> {
                drawRect(Color(0xFFC8102E), Offset.Zero, size)
                drawRect(Color.White, Offset(w * 0.28f, 0f), Size(w * 0.14f, h))
                drawRect(Color.White, Offset(0f, h * 0.40f), Size(w, h * 0.20f))
            }
            "AE" -> {
                drawRect(Color(0xFF00732F), Offset(w * 0.25f, 0f), Size(w * 0.75f, h / 3f))
                drawRect(Color.White, Offset(w * 0.25f, h / 3f), Size(w * 0.75f, h / 3f))
                drawRect(Color(0xFF141414), Offset(w * 0.25f, h * 2f / 3f), Size(w * 0.75f, h / 3f))
                drawRect(Color(0xFFFF0000), Offset.Zero, Size(w * 0.25f, h))
            }
            "RU" -> {
                drawRect(Color.White, Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color(0xFF0039A6), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFD52B1E), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "BG" -> {
                drawRect(Color.White, Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color(0xFF00966E), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFD62612), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "EE" -> {
                drawRect(Color(0xFF0072CE), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color(0xFF141414), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "LT" -> {
                drawRect(Color(0xFFFDB913), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color(0xFF006A44), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFC1272D), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "RS" -> {
                drawRect(Color(0xFFC6363C), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color(0xFF0C4076), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "SG" -> {
                drawRect(Color(0xFFEF3340), Offset(0f, 0f), Size(w, h / 2f))
                drawRect(Color.White, Offset(0f, h / 2f), Size(w, h / 2f))
                drawCircle(Color.White, radius = h * 0.16f, center = Offset(w * 0.24f, h * 0.25f))
                drawCircle(Color(0xFFEF3340), radius = h * 0.13f, center = Offset(w * 0.28f, h * 0.25f))
            }
            "ES" -> {
                drawRect(Color(0xFFAA151B), Offset(0f, 0f), Size(w, h * 0.25f))
                drawRect(Color(0xFFF1BF00), Offset(0f, h * 0.25f), Size(w, h * 0.50f))
                drawRect(Color(0xFFAA151B), Offset(0f, h * 0.75f), Size(w, h * 0.25f))
            }
            "AU" -> {
                drawRect(Color(0xFF00008B), Offset.Zero, size)
                drawRect(Color.White, Offset(w * 0.16f, 0f), Size(w * 0.08f, h * 0.45f))
                drawRect(Color.White, Offset(0f, h * 0.18f), Size(w * 0.40f, h * 0.10f))
                drawCircle(Color.White, radius = h * 0.08f, center = Offset(w * 0.72f, h * 0.65f))
            }
            "BR" -> {
                drawRect(Color(0xFF009C3B), Offset.Zero, size)
                flagPath.reset()
                val diamond = flagPath.apply {
                    moveTo(w / 2f, h * 0.14f); lineTo(w * 0.86f, h / 2f); lineTo(w / 2f, h * 0.86f); lineTo(w * 0.14f, h / 2f); close()
                }
                drawPath(diamond, Color(0xFFFFDF00))
                drawCircle(Color(0xFF002776), radius = h * 0.20f, center = Offset(w / 2f, h / 2f))
            }
            "IN" -> {
                drawRect(Color(0xFFFF9933), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFF138808), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
                drawCircle(Color(0xFF000080), radius = h * 0.11f, center = Offset(w / 2f, h / 2f))
            }
            "HK" -> {
                drawRect(Color(0xFFDE2910), Offset.Zero, size)
                drawCircle(Color.White, radius = h * 0.20f, center = Offset(w / 2f, h / 2f))
            }
            "HU" -> {
                drawRect(Color(0xFFCD2A3E), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFF436F4D), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
            }
            "SK" -> {
                drawRect(Color.White, Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color(0xFF0B4EA2), Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFEE1C25), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
                drawCircle(Color(0xFFEE1C25), radius = h * 0.14f, center = Offset(w * 0.30f, h * 0.50f))
            }
            "LV" -> {
                drawRect(Color(0xFF9E3039), Offset.Zero, size)
                drawRect(Color.White, Offset(0f, h * 0.40f), Size(w, h * 0.20f))
            }
            "HR" -> {
                drawRect(Color(0xFFFF0000), Offset(0f, 0f), Size(w, h / 3f))
                drawRect(Color.White, Offset(0f, h / 3f), Size(w, h / 3f))
                drawRect(Color(0xFF171796), Offset(0f, h * 2f / 3f), Size(w, h / 3f))
                drawRect(Color(0xFFFF0000), Offset(w * 0.42f, h * 0.32f), Size(w * 0.16f, h * 0.36f))
            }
            "PT" -> {
                drawRect(Color(0xFF006600), Offset(0f, 0f), Size(w * 0.40f, h))
                drawRect(Color(0xFFFF0000), Offset(w * 0.40f, 0f), Size(w * 0.60f, h))
                drawCircle(Color(0xFFFFDF00), radius = h * 0.18f, center = Offset(w * 0.40f, h * 0.50f))
            }
            "NZ" -> {
                drawRect(Color(0xFF00247D), Offset.Zero, size)
                drawRect(Color.White, Offset(w * 0.16f, 0f), Size(w * 0.08f, h * 0.45f))
                drawRect(Color.White, Offset(0f, h * 0.18f), Size(w * 0.40f, h * 0.10f))
                drawCircle(Color(0xFFCC142B), radius = h * 0.07f, center = Offset(w * 0.74f, h * 0.30f))
                drawCircle(Color(0xFFCC142B), radius = h * 0.07f, center = Offset(w * 0.74f, h * 0.72f))
                drawCircle(Color(0xFFCC142B), radius = h * 0.06f, center = Offset(w * 0.84f, h * 0.50f))
            }
        }
    }
}
