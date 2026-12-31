package ir.pnifox.core.ui

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.pnifox.core.model.AccentColorPref
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.BackgroundPatternPref
import ir.pnifox.core.model.CustomThemePalette
import ir.pnifox.core.model.ThemeModePref

data class ResolvedPnifoxPalette(
    val bgMain: Color = PnifoxSpatialTokens.BgMain,
    val cardSurface: Color = PnifoxSpatialTokens.GlassSurface,
    val cardBorder: Color = PnifoxSpatialTokens.BorderSubtle.copy(alpha = 0.72f),
    val drawerBg: Color = PnifoxSpatialTokens.GlassDock,
    val iconTint: Color = PnifoxSpatialTokens.AccentCyan,
    val primary: Color = PnifoxSpatialTokens.AccentBlue,
    val textPrimary: Color = PnifoxSpatialTokens.TextPrimary,
    val textSecondary: Color = PnifoxSpatialTokens.TextSecondary,
    val isDark: Boolean = true,
    val pattern: BackgroundPatternPref = BackgroundPatternPref.SOFT_GRADIENT,
)

val LocalAppLanguage = compositionLocalOf { AppLanguage.ENGLISH }
val LocalPnifoxDarkMode = compositionLocalOf { true }
val LocalPnifoxPalette = compositionLocalOf { ResolvedPnifoxPalette() }
val LocalTouchExplorationEnabled = compositionLocalOf { false }

@Composable
fun tr(en: String, fa: String): String =
    if (LocalAppLanguage.current == AppLanguage.PERSIAN) fa else en

/**
 * Futuristic Dark Glassmorphism & Spatial Neon Blue palette tokens.
 */
object PnifoxSpatialTokens {
    val BgMain = Color(0xFF101319)
    val BgSecondary = Color(0xFF171C25)
    val SurfaceElevated = Color(0xFF202733)
    val GlassSurface = Color(0xFF1A212E).copy(alpha = 0.88f)
    val GlassDock = Color(0xFF131821).copy(alpha = 0.94f)
    val ConsoleBg = Color(0xFF0B0F15)

    val AccentBlue = Color(0xFF278CFF)
    val AccentCyan = Color(0xFF32D5EE)
    val TextPrimary = Color(0xFFF4F6FA)
    val TextSecondary = Color(0xFFB0BAC8)
    val TextDisabled = Color(0xFF788392)

    val BorderSubtle = Color(0xFF2C3545)
    val BorderGlowBlue = Color(0xFF3A98FF)

    val Success = Color(0xFF35C98A)
    val Warning = Color(0xFFF4B65B)
    val Error = Color(0xFFF06B76)

    // Light-mode counterparts preserving high contrast & clean spatial surfaces
    val LightBgMain = Color(0xFFF3F6FB)
    val LightBgSecondary = Color(0xFFFFFFFF)
    val LightSurfaceElevated = Color(0xFFEAEFF7)
    val LightTextPrimary = Color(0xFF0F172A)
    val LightTextSecondary = Color(0xFF475569)
    val LightBorder = Color(0xFFD5DEE9)
}

object PnifoxSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
}

object PnifoxRadius {
    val sm = 10.dp
    val md = 14.dp
    val lg = 18.dp
    val xl = 22.dp
    val pill = 999.dp
}

val VazirmatnFontFamily = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
)

private fun buildTypography(language: AppLanguage): Typography {
    val isFa = language == AppLanguage.PERSIAN
    val family = if (isFa) VazirmatnFontFamily else FontFamily.SansSerif
    val lhScale = if (isFa) 1.14f else 1.04f
    val ls = 0.sp
    return Typography(
        headlineSmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = (28 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
        titleLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = (24 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
        titleMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = (21.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
        titleSmall = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, lineHeight = (19.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
        bodyLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = (20.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
        bodyMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = (19.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
        bodySmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = (17.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
        labelLarge = TextStyle(fontFamily = family, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = (18 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
        labelMedium = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = (16.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
        labelSmall = TextStyle(fontFamily = family, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = (16 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
    )
}

fun resolvePnifoxPalette(
    isDark: Boolean,
    accentColor: AccentColorPref,
    palette: CustomThemePalette,
): ResolvedPnifoxPalette {
    val preset = palette.preset
    val primary = Color(accentColor.colorHex)
    val usePresetColorsDirectly = (isDark && !preset.preferLight) || (!isDark && preset.preferLight)

    val baseBg = when {
        palette.customBgHex != 0L -> Color(palette.customBgHex)
        usePresetColorsDirectly -> Color(preset.bgHex)
        isDark -> PnifoxSpatialTokens.BgMain
        else -> PnifoxSpatialTokens.LightBgMain
    }
    val baseCard = when {
        palette.customCardHex != 0L -> Color(palette.customCardHex)
        usePresetColorsDirectly -> Color(preset.cardHex)
        isDark -> PnifoxSpatialTokens.BgSecondary
        else -> PnifoxSpatialTokens.LightBgSecondary
    }
    val baseDrawer = when {
        palette.customDrawerHex != 0L -> Color(palette.customDrawerHex)
        usePresetColorsDirectly -> Color(preset.drawerHex)
        isDark -> PnifoxSpatialTokens.GlassDock
        else -> Color(0xFFE9EFF8)
    }
    val baseBorder = when {
        palette.customBorderHex != 0L -> Color(palette.customBorderHex)
        usePresetColorsDirectly -> Color(preset.borderHex)
        isDark -> PnifoxSpatialTokens.BorderSubtle
        else -> PnifoxSpatialTokens.LightBorder
    }
    val baseIcon = when {
        palette.customIconHex != 0L -> Color(palette.customIconHex)
        else -> Color(preset.iconHex)
    }

    val effectiveDark = baseBg.luminance() < 0.45f
    val cardDark = baseCard.luminance() < 0.45f
    val cardAlpha = if (cardDark && palette.pattern != BackgroundPatternPref.SOLID) 0.90f else 1f

    return ResolvedPnifoxPalette(
        bgMain = baseBg,
        cardSurface = baseCard.copy(alpha = cardAlpha),
        cardBorder = baseBorder.copy(alpha = if (cardDark) 0.78f else 0.72f),
        drawerBg = baseDrawer,
        iconTint = baseIcon,
        primary = primary,
        textPrimary = if (cardDark) PnifoxSpatialTokens.TextPrimary else PnifoxSpatialTokens.LightTextPrimary,
        textSecondary = if (cardDark) PnifoxSpatialTokens.TextSecondary else PnifoxSpatialTokens.LightTextSecondary,
        isDark = effectiveDark,
        pattern = palette.pattern,
    )
}

@Composable
fun PnifoxThemedBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalPnifoxPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgMain),
    ) {
        when (palette.pattern) {
            BackgroundPatternPref.SOLID -> Unit
            BackgroundPatternPref.SOFT_GRADIENT -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .drawWithCache {
                            val c1 = Offset(size.width * 0.15f, size.height * 0.08f)
                            val r1 = (size.maxDimension * 0.58f).coerceAtLeast(1f)
                            val b1 = Brush.radialGradient(
                                colors = listOf(
                                    palette.primary.copy(alpha = if (palette.isDark) 0.16f else 0.10f),
                                    Color.Transparent,
                                ),
                                center = c1,
                                radius = r1,
                            )
                            val c2 = Offset(size.width * 0.88f, size.height * 0.82f)
                            val r2 = (size.maxDimension * 0.52f).coerceAtLeast(1f)
                            val b2 = Brush.radialGradient(
                                colors = listOf(
                                    palette.iconTint.copy(alpha = if (palette.isDark) 0.12f else 0.08f),
                                    Color.Transparent,
                                ),
                                center = c2,
                                radius = r2,
                            )
                            onDrawBehind {
                                drawCircle(brush = b1, center = c1, radius = r1)
                                drawCircle(brush = b2, center = c2, radius = r2)
                            }
                        },
                )
            }
            BackgroundPatternPref.SUBTLE_GRID -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 28.dp.toPx()
                    val lineColor = palette.cardBorder.copy(alpha = if (palette.isDark) 0.22f else 0.30f)
                    var x = 0f
                    while (x <= size.width) {
                        drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                        x += step
                    }
                    var y = 0f
                    while (y <= size.height) {
                        drawLine(lineColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                        y += step
                    }
                }
            }
            BackgroundPatternPref.DOT_MATRIX -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 22.dp.toPx()
                    val dotColor = palette.iconTint.copy(alpha = if (palette.isDark) 0.14f else 0.18f)
                    var y = step / 2f
                    while (y < size.height) {
                        var x = step / 2f
                        while (x < size.width) {
                            drawCircle(dotColor, radius = 1.6f, center = Offset(x, y))
                            x += step
                        }
                        y += step
                    }
                }
            }
        }
        content()
    }
}

@Composable
fun PnifoxTheme(
    language: AppLanguage = AppLanguage.ENGLISH,
    themeMode: ThemeModePref = ThemeModePref.DARK,
    accentColor: AccentColorPref = AccentColorPref.SPATIAL_BLUE,
    themePalette: CustomThemePalette = CustomThemePalette(),
    content: @Composable () -> Unit,
) {
    val isDark = when (themeMode) {
        ThemeModePref.SYSTEM -> isSystemInDarkTheme()
        ThemeModePref.LIGHT -> false
        ThemeModePref.DARK -> true
    }

    val resolved = remember(isDark, accentColor, themePalette) {
        resolvePnifoxPalette(isDark = isDark, accentColor = accentColor, palette = themePalette)
    }

    val onBg = if (resolved.bgMain.luminance() < 0.45f) PnifoxSpatialTokens.TextPrimary else PnifoxSpatialTokens.LightTextPrimary
    val onSurf = resolved.textPrimary
    val onSurfVar = resolved.textSecondary
    val surfVar = if (resolved.cardSurface.luminance() < 0.45f) {
        Color(
            red = (resolved.cardSurface.red + 0.05f).coerceAtMost(1f),
            green = (resolved.cardSurface.green + 0.05f).coerceAtMost(1f),
            blue = (resolved.cardSurface.blue + 0.06f).coerceAtMost(1f),
            alpha = 1f,
        )
    } else {
        Color(
            red = (resolved.cardSurface.red - 0.05f).coerceAtLeast(0f),
            green = (resolved.cardSurface.green - 0.04f).coerceAtLeast(0f),
            blue = (resolved.cardSurface.blue - 0.03f).coerceAtLeast(0f),
            alpha = 1f,
        )
    }

    val colorScheme = if (resolved.isDark) {
        darkColorScheme(
            primary = resolved.primary,
            onPrimary = Color.White,
            primaryContainer = resolved.primary.copy(alpha = 0.22f),
            onPrimaryContainer = Color(0xFFE3F0FF),
            secondary = resolved.iconTint,
            onSecondary = Color(0xFF041C24),
            secondaryContainer = resolved.iconTint.copy(alpha = 0.16f),
            onSecondaryContainer = Color(0xFFD6F9FF),
            tertiary = PnifoxSpatialTokens.Success,
            onTertiary = Color(0xFF042618),
            background = resolved.bgMain,
            onBackground = onBg,
            surface = resolved.cardSurface,
            onSurface = onSurf,
            surfaceVariant = surfVar,
            onSurfaceVariant = onSurfVar,
            outline = resolved.cardBorder,
            error = PnifoxSpatialTokens.Error,
            onError = Color(0xFF280509),
            errorContainer = PnifoxSpatialTokens.Error.copy(alpha = 0.14f),
            onErrorContainer = Color(0xFFFFD8DC),
        )
    } else {
        lightColorScheme(
            primary = resolved.primary,
            onPrimary = Color.White,
            primaryContainer = resolved.primary.copy(alpha = 0.14f),
            onPrimaryContainer = Color(0xFF0D2F59),
            secondary = resolved.iconTint,
            onSecondary = Color.White,
            secondaryContainer = resolved.iconTint.copy(alpha = 0.14f),
            tertiary = Color(0xFF10B981),
            onTertiary = Color.White,
            background = resolved.bgMain,
            onBackground = onBg,
            surface = resolved.cardSurface,
            onSurface = onSurf,
            surfaceVariant = surfVar,
            onSurfaceVariant = onSurfVar,
            outline = resolved.cardBorder,
            error = Color(0xFFDC2626),
            onError = Color.White,
        )
    }

    val context = LocalContext.current
    val accessibilityManager = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    var touchExplorationEnabled by remember(accessibilityManager) {
        mutableStateOf(accessibilityManager?.isTouchExplorationEnabled == true)
    }
    DisposableEffect(accessibilityManager) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled ->
            touchExplorationEnabled = enabled
        }
        accessibilityManager?.addTouchExplorationStateChangeListener(listener)
        onDispose {
            accessibilityManager?.removeTouchExplorationStateChangeListener(listener)
        }
    }

    val layoutDir = if (language == AppLanguage.PERSIAN) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDir,
        LocalAppLanguage provides language,
        LocalPnifoxDarkMode provides resolved.isDark,
        LocalPnifoxPalette provides resolved,
        LocalTouchExplorationEnabled provides touchExplorationEnabled,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = buildTypography(language),
            content = content,
        )
    }
}
