package ir.pnifox.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.ui.draw.scale
import kotlin.math.cos
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ir.pnifox.core.model.AccentColorPref
import ir.pnifox.core.model.ActiveSectionEngine
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.ConnectionError
import ir.pnifox.core.model.CountryFlagHelper
import ir.pnifox.core.model.LogEntry
import ir.pnifox.core.model.LogLevel
import ir.pnifox.core.model.BackgroundPatternPref
import ir.pnifox.core.model.CustomThemePalette
import ir.pnifox.core.model.ThemeModePref
import ir.pnifox.core.model.TrafficFormatters
import ir.pnifox.core.model.TunnelState
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.sin

data class ResolvedDesktopPalette(
    val bgMain: Color = Color(0xFF101319),
    val cardSurface: Color = Color(0xFF1A212E).copy(alpha = 0.88f),
    val cardBorder: Color = Color(0xFF2C3545).copy(alpha = 0.78f),
    val drawerBg: Color = Color(0xFF121720),
    val iconTint: Color = Color(0xFF32D5EE),
    val primary: Color = Color(0xFF278CFF),
    val textPrimary: Color = Color(0xFFF4F6FA),
    val textSecondary: Color = Color(0xFFB0BAC8),
    val isDark: Boolean = true,
    val pattern: BackgroundPatternPref = BackgroundPatternPref.SOFT_GRADIENT,
)

val LocalDesktopLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }
val LocalDesktopDarkMode = staticCompositionLocalOf { true }
val LocalDesktopPalette = staticCompositionLocalOf { ResolvedDesktopPalette() }

@Composable
fun dtr(en: String, fa: String): String =
    if (LocalDesktopLanguage.current == AppLanguage.PERSIAN) fa else en

/**
 * Futuristic Dark Glassmorphism + Spatial Neon Blue tokens synchronized across Android & Desktop.
 */
object DesktopSpatialTokens {
    val BgMain = Color(0xFF101319)
    val BgSecondary = Color(0xFF171C25)
    val SurfaceElevated = Color(0xFF202733)
    val GlassSurface = Color(0xFF1A212E).copy(alpha = 0.88f)
    val RailBg = Color(0xFF121720)
    val ConsoleBg = Color(0xFF0B0F15)

    val AccentBlue = Color(0xFF278CFF)
    val AccentCyan = Color(0xFF32D5EE)
    val TextPrimary = Color(0xFFF4F6FA)
    val TextSecondary = Color(0xFFB0BAC8)
    val TextDisabled = Color(0xFF788392)
    val BorderSubtle = Color(0xFF2C3545)

    val Success = Color(0xFF35C98A)
    val Warning = Color(0xFFF4B65B)
    val Error = Color(0xFFF06B76)
}

private fun loadBundledFontBytes(resourcePath: String): ByteArray? {
    val loaders = listOfNotNull(
        ResolvedDesktopPalette::class.java.classLoader,
        Thread.currentThread().contextClassLoader,
        ClassLoader.getSystemClassLoader(),
    ).distinct()
    for (loader in loaders) {
        val bytes = runCatching {
            loader.getResourceAsStream(resourcePath)?.use { it.readBytes() }
        }.getOrNull()
        if (bytes != null && bytes.size > 1024) return bytes
    }
    return null
}

private fun verifySkiaTypeface(bytes: ByteArray?): ByteArray? {
    if (bytes == null || bytes.size <= 1024) return null
    return runCatching {
        val tf = org.jetbrains.skia.FontMgr.default.makeFromData(org.jetbrains.skia.Data.makeFromBytes(bytes))
        if (tf != null) {
            tf.close()
            bytes
        } else {
            null
        }
    }.getOrNull()
}

private val desktopVazirmatnFamily: FontFamily = runCatching {
    val regular = verifySkiaTypeface(loadBundledFontBytes("fonts/vazirmatn_regular.ttf"))
    val medium = verifySkiaTypeface(loadBundledFontBytes("fonts/vazirmatn_medium.ttf"))
    val bold = verifySkiaTypeface(loadBundledFontBytes("fonts/vazirmatn_bold.ttf"))
    if (regular != null && medium != null && bold != null) {
        FontFamily(
            Font(identity = "vazirmatn_light", data = regular, weight = FontWeight.Light),
            Font(identity = "vazirmatn_regular", data = regular, weight = FontWeight.Normal),
            Font(identity = "vazirmatn_medium", data = medium, weight = FontWeight.Medium),
            Font(identity = "vazirmatn_semibold", data = bold, weight = FontWeight.SemiBold),
            Font(identity = "vazirmatn_bold", data = bold, weight = FontWeight.Bold),
            Font(identity = "vazirmatn_extrabold", data = bold, weight = FontWeight.ExtraBold),
        )
    } else {
        FontFamily.SansSerif
    }
}.getOrDefault(FontFamily.SansSerif)

fun resolveDesktopPalette(
    isDark: Boolean,
    accent: AccentColorPref,
    palette: CustomThemePalette,
): ResolvedDesktopPalette {
    val preset = palette.preset
    val primary = Color(accent.colorHex)
    val usePresetColorsDirectly = (isDark && !preset.preferLight) || (!isDark && preset.preferLight)

    val baseBg = when {
        palette.customBgHex != 0L -> Color(palette.customBgHex)
        usePresetColorsDirectly -> Color(preset.bgHex)
        isDark -> DesktopSpatialTokens.BgMain
        else -> Color(0xFFF3F6FB)
    }
    val baseCard = when {
        palette.customCardHex != 0L -> Color(palette.customCardHex)
        usePresetColorsDirectly -> Color(preset.cardHex)
        isDark -> DesktopSpatialTokens.BgSecondary
        else -> Color.White
    }
    val baseDrawer = when {
        palette.customDrawerHex != 0L -> Color(palette.customDrawerHex)
        usePresetColorsDirectly -> Color(preset.drawerHex)
        isDark -> DesktopSpatialTokens.RailBg
        else -> Color(0xFFE9EFF8)
    }
    val baseBorder = when {
        palette.customBorderHex != 0L -> Color(palette.customBorderHex)
        usePresetColorsDirectly -> Color(preset.borderHex)
        isDark -> DesktopSpatialTokens.BorderSubtle
        else -> Color(0xFFD5DEE9)
    }
    val baseIcon = when {
        palette.customIconHex != 0L -> Color(palette.customIconHex)
        else -> Color(preset.iconHex)
    }

    val effectiveDark = baseBg.luminance() < 0.45f
    val cardDark = baseCard.luminance() < 0.45f
    val cardAlpha = if (cardDark && palette.pattern != BackgroundPatternPref.SOLID) 0.90f else 1f

    return ResolvedDesktopPalette(
        bgMain = baseBg,
        cardSurface = baseCard.copy(alpha = cardAlpha),
        cardBorder = baseBorder.copy(alpha = if (cardDark) 0.78f else 0.72f),
        drawerBg = baseDrawer,
        iconTint = baseIcon,
        primary = primary,
        textPrimary = if (cardDark) DesktopSpatialTokens.TextPrimary else Color(0xFF0F172A),
        textSecondary = if (cardDark) DesktopSpatialTokens.TextSecondary else Color(0xFF475569),
        isDark = effectiveDark,
        pattern = palette.pattern,
    )
}

@Composable
fun DesktopThemedBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalDesktopPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bgMain),
    ) {
        when (palette.pattern) {
            BackgroundPatternPref.SOLID -> Unit
            BackgroundPatternPref.SOFT_GRADIENT -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                palette.primary.copy(alpha = if (palette.isDark) 0.16f else 0.10f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.15f, size.height * 0.10f),
                            radius = size.maxDimension * 0.55f,
                        ),
                        center = Offset(size.width * 0.15f, size.height * 0.10f),
                        radius = size.maxDimension * 0.55f,
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                palette.iconTint.copy(alpha = if (palette.isDark) 0.12f else 0.08f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.88f, size.height * 0.82f),
                            radius = size.maxDimension * 0.50f,
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.82f),
                        radius = size.maxDimension * 0.50f,
                    )
                }
            }
            BackgroundPatternPref.SUBTLE_GRID -> {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val step = 30.dp.toPx()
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
                    val dotColor = palette.iconTint.copy(alpha = if (palette.isDark) 0.18f else 0.22f)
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
        CompositionLocalProvider(LocalContentColor provides palette.textPrimary) {
            content()
        }
    }
}

@Composable
fun PnifoxDesktopTheme(
    language: AppLanguage,
    themeMode: ThemeModePref,
    accent: AccentColorPref,
    themePalette: CustomThemePalette = CustomThemePalette(),
    content: @Composable () -> Unit,
) {
    val dark = themeMode != ThemeModePref.LIGHT
    val resolved = remember(dark, accent, themePalette) {
        resolveDesktopPalette(isDark = dark, accent = accent, palette = themePalette)
    }
    val primary = resolved.primary
    val onPrimaryColor = if (primary.luminance() > 0.45f) Color(0xFF0F172A) else Color.White
    val colorScheme = if (resolved.isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimaryColor,
            primaryContainer = primary.copy(alpha = 0.22f),
            onPrimaryContainer = Color(0xFFE3F0FF),
            secondary = resolved.iconTint,
            onSecondary = Color(0xFF041C24),
            tertiary = DesktopSpatialTokens.Success,
            background = resolved.bgMain,
            surface = resolved.cardSurface,
            surfaceVariant = resolved.drawerBg,
            onBackground = resolved.textPrimary,
            onSurface = resolved.textPrimary,
            onSurfaceVariant = resolved.textSecondary,
            outline = resolved.cardBorder,
            error = DesktopSpatialTokens.Error,
            onError = Color(0xFF280509),
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimaryColor,
            primaryContainer = primary.copy(alpha = 0.13f),
            onPrimaryContainer = Color(0xFF0D2F59),
            secondary = resolved.iconTint,
            onSecondary = Color.White,
            tertiary = Color(0xFF10B981),
            background = resolved.bgMain,
            surface = resolved.cardSurface,
            surfaceVariant = resolved.drawerBg,
            onBackground = resolved.textPrimary,
            onSurface = resolved.textPrimary,
            onSurfaceVariant = resolved.textSecondary,
            outline = resolved.cardBorder,
            error = Color(0xFFDC2626),
            onError = Color.White,
        )
    }

    val typography = remember(language) {
        val isFa = language == AppLanguage.PERSIAN
        val base = Typography()
        val fam = if (isFa) desktopVazirmatnFamily else FontFamily.SansSerif
        val lhScale = if (isFa) 1.15f else 1.05f
        val ls = 0.sp
        base.copy(
            displaySmall = base.displaySmall.copy(fontFamily = fam, letterSpacing = ls, lineBreak = LineBreak.Heading),
            headlineSmall = base.headlineSmall.copy(fontFamily = fam, fontSize = 21.sp, lineHeight = (28 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
            titleLarge = base.titleLarge.copy(fontFamily = fam, fontSize = 18.sp, lineHeight = (24 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
            titleMedium = base.titleMedium.copy(fontFamily = fam, fontSize = 15.sp, lineHeight = (21.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
            titleSmall = base.titleSmall.copy(fontFamily = fam, fontSize = 13.5.sp, lineHeight = (19.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
            bodyLarge = base.bodyLarge.copy(fontFamily = fam, fontSize = 14.sp, lineHeight = (20.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
            bodyMedium = base.bodyMedium.copy(fontFamily = fam, fontSize = 13.sp, lineHeight = (19.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
            bodySmall = base.bodySmall.copy(fontFamily = fam, fontSize = 12.sp, lineHeight = (17.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
            labelLarge = base.labelLarge.copy(fontFamily = fam, fontSize = 13.sp, lineHeight = (18 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Heading),
            labelMedium = base.labelMedium.copy(fontFamily = fam, fontSize = 12.sp, lineHeight = (16.5 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
            labelSmall = base.labelSmall.copy(fontFamily = fam, fontSize = 11.5.sp, lineHeight = (16 * lhScale).sp, letterSpacing = ls, lineBreak = LineBreak.Paragraph),
        )
    }

    val dir = if (language == AppLanguage.PERSIAN) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(
        LocalDesktopLanguage provides language,
        LocalDesktopDarkMode provides resolved.isDark,
        LocalDesktopPalette provides resolved,
        LocalLayoutDirection provides dir,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            content = content,
        )
    }
}

@Composable
fun DesktopCard(
    modifier: Modifier = Modifier,
    containerColor: Color = LocalDesktopPalette.current.cardSurface,
    borderColor: Color = LocalDesktopPalette.current.cardBorder,
    padding: Dp = 16.dp,
    highlighted: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalDesktopPalette.current
    val border = if (highlighted) {
        BorderStroke(
            width = 1.25.dp,
            brush = Brush.linearGradient(
                listOf(
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                    palette.iconTint.copy(alpha = 0.56f),
                    palette.cardBorder.copy(alpha = 0.35f),
                ),
            ),
        )
    } else {
        BorderStroke(1.dp, borderColor)
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = containerColor,
        border = border,
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun DesktopSettingDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(vertical = 4.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.42f),
    )
}

@Composable
fun DesktopBadgePill(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun DesktopPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = Color.White,
        ),
        modifier = modifier.heightIn(min = 42.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    }
}

@Composable
fun DesktopSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    accentTint: Color? = null,
) {
    val tint = accentTint ?: MaterialTheme.colorScheme.primary
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, tint.copy(alpha = if (enabled) 0.50f else 0.20f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = tint.copy(alpha = 0.08f),
            contentColor = if (accentTint != null) tint else MaterialTheme.colorScheme.onSurface,
        ),
        modifier = modifier.heightIn(min = 42.dp),
    ) {
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
    }
}

@Composable
fun DesktopSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val dark = LocalDesktopDarkMode.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = if (dark) Color(0xFFA0AEC0) else Color(0xFF64748B),
                uncheckedTrackColor = if (dark) Color(0xFF1F2735) else Color(0xFFE2E8F0),
                uncheckedBorderColor = MaterialTheme.colorScheme.outline,
            ),
        )
    }
}

@Composable
fun DesktopTechnicalCopyRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val clipboard = LocalClipboardManager.current
    var copied by remember(value) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(1800L)
            copied = false
        }
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = value.isNotBlank()) {
                if (runCatching { clipboard.setText(AnnotatedString(value)) }.isSuccess) {
                    copied = true
                }
            },
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(
            1.dp,
            if (copied) DesktopSpatialTokens.Success.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (leadingContent != null) {
                leadingContent()
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = value.ifBlank { "—" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontFeatureSettings = "tnum"),
                    color = valueColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (value.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (copied) DesktopSpatialTokens.Success.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = if (copied) DesktopSpatialTokens.Success else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = if (copied) dtr("Copied", "کپی شد") else dtr("Copy", "کپی"),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) DesktopSpatialTokens.Success else MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopQrMatrixCanvas(
    matrix: List<BooleanArray>,
    size: Dp = 200.dp,
    modifier: Modifier = Modifier,
) {
    if (matrix.isEmpty()) return
    Surface(
        modifier = modifier.size(size),
        shape = RoundedCornerShape(14.dp),
        color = Color.White,
        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
            val rows = matrix.size
            val cols = matrix.firstOrNull()?.size ?: return@Canvas
            if (rows <= 0 || cols <= 0) return@Canvas
            val cellW = this.size.width / cols
            val cellH = this.size.height / rows
            for (y in 0 until rows) {
                val row = matrix[y]
                val limitX = minOf(cols, row.size)
                for (x in 0 until limitX) {
                    if (row[x]) {
                        drawRect(
                            color = Color(0xFF0A0D14),
                            topLeft = Offset(x * cellW, y * cellH),
                            size = Size(cellW + 0.35f, cellH + 0.35f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    DesktopCard(padding = 24.dp) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier.size(50.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                }
            }
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(4.dp))
                DesktopPrimaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

@Composable
fun DesktopConnectButton(
    isConnected: Boolean,
    isConnecting: Boolean,
    onClick: () -> Unit,
    size: Dp = 84.dp,
) {
    val redOff = Color(0xFFEF4444)
    val greenOn = Color(0xFF10B981)
    val blueConn = DesktopSpatialTokens.AccentBlue

    val targetColor = when {
        isConnected -> greenOn
        isConnecting -> blueConn
        else -> redOff
    }
    val coreColor by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(300),
    )

    val isWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val spinAngle: Float
    val waveExpand: Float
    val breatheScale: Float
    if ((isConnecting || isConnected) && isWindowFocused) {
        val transition = rememberInfiniteTransition(label = "desktop_connect_btn")
        spinAngle = if (isConnecting) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(animation = tween(1050, easing = LinearEasing), repeatMode = RepeatMode.Restart),
                label = "spin",
            ).value
        } else {
            0f
        }
        waveExpand = if (isConnected) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(animation = tween(1750, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Restart),
                label = "wave",
            ).value
        } else {
            0f
        }
        breatheScale = transition.animateFloat(
            initialValue = 0.98f,
            targetValue = 1.03f,
            animationSpec = infiniteRepeatable(animation = tween(1200, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
            label = "scale",
        ).value
    } else {
        spinAngle = 0f
        waveExpand = 0f
        breatheScale = 1f
    }

    Box(
        modifier = Modifier
            .size(size + 18.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val baseR = (this.size.minDimension / 2f) - 7.dp.toPx()
            if (isConnecting) {
                drawCircle(
                    color = DesktopSpatialTokens.AccentBlue.copy(alpha = 0.20f),
                    radius = baseR,
                    style = Stroke(width = 3.dp.toPx()),
                )
                rotate(spinAngle) {
                    drawArc(
                        brush = Brush.sweepGradient(
                            listOf(
                                DesktopSpatialTokens.AccentBlue.copy(alpha = 0.14f),
                                DesktopSpatialTokens.AccentCyan,
                                Color.White.copy(alpha = 0.94f),
                            ),
                        ),
                        startAngle = 0f,
                        sweepAngle = 300f,
                        useCenter = false,
                        topLeft = Offset(center.x - baseR, center.y - baseR),
                        size = Size(baseR * 2f, baseR * 2f),
                        style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            } else {
                val pulseR = baseR + waveExpand * 6.dp.toPx()
                val pulseAlpha = (1f - waveExpand) * (if (isConnected) 0.56f else 0.36f)
                drawCircle(
                    color = coreColor.copy(alpha = pulseAlpha),
                    radius = pulseR,
                    style = Stroke(width = 2.4.dp.toPx()),
                )
                drawCircle(
                    color = coreColor.copy(alpha = if (isConnected) 0.72f else 0.48f),
                    radius = baseR,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }
        }
        Surface(
            modifier = Modifier
                .size(size)
                .scale(if (isConnected || isConnecting) breatheScale else 1f)
                .border(1.5.dp, Color.White.copy(alpha = 0.22f), CircleShape),
            shape = CircleShape,
            color = coreColor,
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
                    contentDescription = dtr("Connect / Disconnect", "اتصال / قطع اتصال"),
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.44f),
                )
            }
        }
    }
}

@Composable
fun DesktopFoxMascot(
    tunnelState: TunnelState,
    section: ActiveSectionEngine,
    onFallbackSystemProxy: (() -> Unit)? = null,
    onRestartAdmin: (() -> Unit)? = null,
    showTunSuggestion: Boolean = false,
    onEnableTunMode: (() -> Unit)? = null,
    onDismissTunSuggestion: (() -> Unit)? = null,
    onRecoveryAction: ((ir.pnifox.core.model.RecoveryAction) -> Unit)? = null,
) {
    val isConnecting = tunnelState is TunnelState.Connecting && tunnelState.section == section
    val isConnected = tunnelState is TunnelState.Connected && tunnelState.section == section
    val otherConnected = (tunnelState as? TunnelState.Connected)?.takeIf { it.section != section }
    val errState = (tunnelState as? TunnelState.Error)?.takeIf { it.section == section }
    val isError = errState != null
    val isPermissionDenied = errState?.error is ConnectionError.PermissionDenied

    val isWindowFocused = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    val runPhase: Float
    val breathe: Float
    val sparkleSpin: Float
    if ((isConnecting || isConnected) && isWindowFocused) {
        val transition = rememberInfiniteTransition(label = "desktop_fox")
        runPhase = if (isConnecting) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = (2f * PI).toFloat(),
                animationSpec = infiniteRepeatable(animation = tween(480, easing = LinearEasing), repeatMode = RepeatMode.Restart),
                label = "run_phase",
            ).value
        } else {
            0f
        }
        breathe = transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(animation = tween(1400, easing = FastOutSlowInEasing), repeatMode = RepeatMode.Reverse),
            label = "breathe",
        ).value
        sparkleSpin = if (isConnected) {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(animation = tween(4200, easing = LinearEasing), repeatMode = RepeatMode.Restart),
                label = "sparkle",
            ).value
        } else {
            0f
        }
    } else {
        runPhase = 0f
        breathe = 0f
        sparkleSpin = 0f
    }

    val foxPrimary = Color(0xFFF97316)
    val foxDark = Color(0xFFEA580C)
    val foxCream = Color(0xFFFFF7ED)
    val nodeAccent = when {
        isConnected -> Color(0xFF10B981)
        isConnecting -> DesktopSpatialTokens.AccentCyan
        isError -> Color(0xFFEF4444)
        otherConnected != null -> DesktopSpatialTokens.AccentCyan
        else -> Color(0xFFF87171)
    }
    val badgeBg = when {
        isConnected -> Color(0xFF10B981).copy(alpha = 0.14f)
        isConnecting -> DesktopSpatialTokens.AccentBlue.copy(alpha = 0.16f)
        isError -> Color(0xFFEF4444).copy(alpha = 0.14f)
        otherConnected != null -> DesktopSpatialTokens.AccentCyan.copy(alpha = 0.14f)
        else -> foxPrimary.copy(alpha = 0.11f)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxHeight().padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(modifier = Modifier.size(9.dp).clip(CircleShape).background(foxPrimary))
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .weight(1f)
                        .padding(vertical = 2.dp)
                        .background(Brush.verticalGradient(listOf(foxPrimary, nodeAccent))),
                )
                Box(
                    modifier = Modifier.size(11.dp).clip(CircleShape).background(nodeAccent.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(modifier = Modifier.size(5.dp).clip(CircleShape).background(nodeAccent))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                val headline = when {
                    isConnected -> dtr("You're Connected & Free ✓", "وصل شدی! اینترنت الان آزاده ✓")
                    isConnecting -> dtr("Connecting safely...", "در حال ساخت مسیر امن...")
                    errState != null -> dtr("Couldn't connect on this line", "این مسیر وصل نشد — راه‌حل پایینه")
                    otherConnected != null -> dtr(
                        "Connected via ${otherConnected.section.titleEn}",
                        "الان از طریق «${otherConnected.section.titleFa}» متصلی ✓",
                    )
                    else -> dtr("Not connected yet", "الان به اینترنت آزاد وصل نیستی")
                }
                val sub = when {
                    isConnecting -> (tunnelState as TunnelState.Connecting).let { dtr(it.stageLabelEn, it.stageLabelFa) }
                    isConnected -> (tunnelState as TunnelState.Connected).let { c ->
                        if (c.exitIp.isNotBlank()) {
                            "${CountryFlagHelper.formatExitIpPlain(c.exitIp, c.exitLocation)} • ${c.activeEndpoint}"
                        } else {
                            c.activeEndpoint
                        }
                    }
                    errState != null -> dtr(errState.error.reasonEn, errState.error.reasonFa)
                    otherConnected != null -> dtr(
                        "Tap the power button to switch to ${section.titleEn}",
                        "برای جابه‌جایی به این بخش، دکمه اتصال رو بزن",
                    )
                    else -> dtr("Tap the Red power button to start ->", "برای شروع دکمه قرمز رو بزن 👈")
                }
                Text(headline, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = nodeAccent)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val activeConnForFlag = when {
                        isConnected -> tunnelState as TunnelState.Connected
                        otherConnected != null -> otherConnected
                        else -> null
                    }
                    if (activeConnForFlag != null) {
                        val flagHint = activeConnForFlag.exitLocation.ifBlank { activeConnForFlag.activeEndpoint }
                        DesktopCountryFlag(locationOrCode = flagHint, width = 22.dp, height = 15.dp)
                    }
                    Text(
                        text = sub,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = if (isError) DesktopSpatialTokens.Error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = badgeBg,
                border = BorderStroke(1.dp, (if (isConnected || isConnecting || isError) nodeAccent else foxPrimary).copy(alpha = 0.35f)),
                modifier = Modifier.size(66.dp),
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                    val w = this.size.width
                    val h = this.size.height
                    val bob = if (isConnecting) sin(runPhase) * 2.5f else -breathe * 2f
                    val earTwitch = (breathe - 0.5f) * 2.5f
                    val legSwing = if (isConnecting) sin(runPhase) * (w * 0.13f) else 0f

                    if (isConnected) {
                        val rad = (sparkleSpin * PI / 180.0).toFloat()
                        val orbitR = w * 0.42f
                        drawCircle(Color(0xFF35C98A), radius = 2.8f, center = Offset(w * 0.5f + cos(rad) * orbitR, h * 0.5f + sin(rad) * orbitR))
                        drawCircle(DesktopSpatialTokens.AccentCyan, radius = 2.4f, center = Offset(w * 0.5f + cos(rad + PI.toFloat()) * orbitR, h * 0.5f + sin(rad + PI.toFloat()) * orbitR))
                    }

                    if (isConnecting) {
                        drawLine(
                            DesktopSpatialTokens.AccentCyan.copy(alpha = 0.72f),
                            Offset(w * 0.04f, h * 0.36f),
                            Offset(w * 0.25f, h * 0.36f),
                            strokeWidth = 2.4f,
                            cap = StrokeCap.Round,
                        )
                    }

                    drawLine(
                        color = foxDark,
                        start = Offset(w * 0.3f, h * 0.68f + bob),
                        end = Offset(w * 0.1f, h * 0.54f + bob + if (isConnected) sin(runPhase) * 2f else 0f),
                        strokeWidth = w * 0.12f,
                        cap = StrokeCap.Round,
                    )
                    drawCircle(color = foxCream, radius = w * 0.058f, center = Offset(w * 0.1f, h * 0.54f + bob))
                    drawRoundRect(
                        color = foxPrimary,
                        topLeft = Offset(w * 0.28f, h * 0.52f + bob),
                        size = Size(w * 0.42f, h * 0.24f),
                        cornerRadius = CornerRadius(8f, 8f),
                    )
                    drawLine(Color(0xFF0F172A), Offset(w * 0.36f, h * 0.74f + bob), Offset(w * 0.34f - legSwing, h * 0.90f), strokeWidth = 3f, cap = StrokeCap.Round)
                    drawLine(Color(0xFF0F172A), Offset(w * 0.60f, h * 0.74f + bob), Offset(w * 0.62f + legSwing, h * 0.90f), strokeWidth = 3f, cap = StrokeCap.Round)

                    val hx = w * 0.72f
                    val hy = h * 0.43f + bob
                    drawCircle(color = foxPrimary, radius = w * 0.17f, center = Offset(hx, hy))
                    drawFoxEar(Offset(hx - w * 0.10f, hy - w * 0.10f + earTwitch), w * 0.13f, foxDark)
                    drawFoxEar(Offset(hx + w * 0.04f, hy - w * 0.12f - earTwitch), w * 0.13f, foxDark)
                    val eyeColor = if (isError) DesktopSpatialTokens.Error else Color(0xFF0F172A)
                    drawCircle(color = eyeColor, radius = 2.6f, center = Offset(hx + w * 0.06f, hy - 1.5f))
                    if (isConnected) {
                        drawCircle(color = Color(0xFF10B981), radius = 4.2f, center = Offset(w * 0.88f, h * 0.18f))
                    }
                }
            }
        }

        if (isPermissionDenied && (onFallbackSystemProxy != null || onRestartAdmin != null)) {
            val isWindowsOs = remember { System.getProperty("os.name").orEmpty().lowercase().contains("win") }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (onFallbackSystemProxy != null) {
                        DesktopPrimaryButton(
                            text = if (isWindowsOs) {
                                dtr("Connect via System Proxy", "اتصال بدون ادمین (پروکسی)")
                            } else {
                                dtr("Connect via System Proxy (No Root)", "اتصال بدون روت (پروکسی)")
                            },
                            onClick = onFallbackSystemProxy,
                        )
                    }
                    if (onRestartAdmin != null) {
                        DesktopSecondaryButton(
                            text = if (isWindowsOs) {
                                dtr("Restart as Admin (TUN)", "اجرا با ادمین (TUN)")
                            } else {
                                dtr("Restart as Root / pkexec (TUN)", "اجرا با دسترسی روت / pkexec (TUN)")
                            },
                            onClick = onRestartAdmin,
                        )
                    }
                }
            }
        } else if (errState != null) {
            val clipboard = LocalClipboardManager.current
            var copiedReport by remember(errState) { mutableStateOf(false) }
            LaunchedEffect(copiedReport) {
                if (copiedReport) {
                    kotlinx.coroutines.delay(2500L)
                    copiedReport = false
                }
            }
            val isFa = LocalDesktopLanguage.current == AppLanguage.PERSIAN
            val failedStage = if (isFa) errState.lastStageLabelFa else errState.lastStageLabelEn
            val fullReport = errState.diagnosticReport.ifBlank {
                "Section: ${errState.section.titleEn}\nError: ${errState.error.titleEn}\nFA: ${errState.error.reasonFa}\nEN: ${errState.error.reasonEn}"
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = DesktopSpatialTokens.Error.copy(alpha = 0.10f),
                border = BorderStroke(1.dp, DesktopSpatialTokens.Error.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = if (isFa) "علت خطا: ${errState.error.titleFa}" else "Diagnosis: ${errState.error.titleEn}",
                            style = MaterialTheme.typography.labelLarge,
                            color = DesktopSpatialTokens.Error,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = {
                                if (runCatching { clipboard.setText(AnnotatedString(fullReport)) }.isSuccess) {
                                    copiedReport = true
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Icon(
                                imageVector = if (copiedReport) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (copiedReport) dtr("Copied ✓", "کپی شد ✓") else dtr("Copy Full Report", "کپی گزارش کامل خطا"),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                    if (failedStage.isNotBlank()) {
                        Text(
                            text = if (isFa) "مرحله توقف: $failedStage" else "Failed at stage: $failedStage",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = if (isFa) errState.error.reasonFa else errState.error.reasonEn,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (errState.error.suggestions.isNotEmpty() && onRecoveryAction != null) {
                        Text(
                            text = dtr("Quick Recovery Actions:", "پیشنهاد فوری برای رفع مشکل:"),
                            style = MaterialTheme.typography.labelMedium,
                            color = DesktopSpatialTokens.Error,
                            fontWeight = FontWeight.Bold,
                        )
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            errState.error.suggestions.forEach { action ->
                                DesktopSecondaryButton(
                                    text = if (isFa) action.labelFa else action.labelEn,
                                    onClick = { onRecoveryAction(action) },
                                    accentTint = DesktopSpatialTokens.Error,
                                )
                            }
                        }
                    }
                }
            }
        } else if (isConnected && showTunSuggestion) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = dtr(
                            "System Proxy active — enable TUN Mode to tunnel games & all apps.",
                            "حالت پروکسی فعال است؛ برای عبور بازی‌ها و کل برنامه‌ها، TUN Mode را روشن کنید.",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    if (onEnableTunMode != null) {
                        DesktopPrimaryButton(text = dtr("Enable TUN", "روشن کردن TUN"), onClick = onEnableTunMode)
                    }
                    if (onDismissTunSuggestion != null) {
                        TextButton(onClick = onDismissTunSuggestion) {
                            Text(dtr("Hide", "بستن"), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun <T> DesktopDropdownButton(
    label: String,
    selectedText: String,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    selectedItem: T? = null,
    icon: ImageVector? = null,
    optionIcon: (@Composable (T) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Surface(
            onClick = { if (options.isNotEmpty()) expanded = true },
            enabled = options.isNotEmpty(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
            modifier = Modifier.heightIn(min = 38.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (optionIcon != null && selectedItem != null) {
                    optionIcon(selectedItem)
                } else if (icon != null) {
                    Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                }
                Text(
                    text = if (label.isNotBlank()) "$label: $selectedText" else selectedText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(Icons.Rounded.KeyboardArrowDown, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 360.dp),
        ) {
            options.forEach { item ->
                val isSelected = selectedItem == item
                DropdownMenuItem(
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (optionIcon != null) {
                                optionIcon(item)
                            }
                            Text(
                                text = optionLabel(item),
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            if (isSelected) {
                                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                            }
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelect(item)
                    },
                )
            }
        }
    }
}

@Composable
fun DesktopInfoPopupButton(
    title: String,
    body: String,
    buttonLabel: String = dtr("Info", "توضیحات"),
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { open = true },
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        modifier = modifier,
    ) {
        Icon(Icons.Rounded.Info, null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(5.dp))
        Text(buttonLabel, style = MaterialTheme.typography.labelSmall)
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = {
                DesktopScrollableColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp)) {
                    Text(body, style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text(dtr("Close", "بستن"))
                }
            },
        )
    }
}

private fun DrawScope.drawFoxEar(base: Offset, s: Float, color: Color) {
    val path = Path().apply {
        moveTo(base.x - s * 0.45f, base.y + s * 0.15f)
        lineTo(base.x, base.y - s)
        lineTo(base.x + s * 0.5f, base.y + s * 0.2f)
        close()
    }
    drawPath(path, color = color)
}

@Composable
fun DesktopTelemetryBar(
    rxSpeedBps: Long,
    txSpeedBps: Long,
    sessionRxBytes: Long,
    sessionTxBytes: Long,
    pingMs: Int?,
    isConnected: Boolean,
    isTestingPing: Boolean,
    onRetestPing: () -> Unit,
    exitIp: String = "",
    exitLocation: String = "",
    networkChangeSummary: String = "",
) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TelemetryMiniTile(
                title = dtr("Download", "دانلود"),
                value = TrafficFormatters.formatSpeedBps(rxSpeedBps),
                sub = TrafficFormatters.formatBytes(sessionRxBytes),
                icon = Icons.Rounded.ArrowDownward,
                tint = DesktopSpatialTokens.Success,
                modifier = Modifier.weight(1f),
            )
            TelemetryMiniTile(
                title = dtr("Upload", "آپلود"),
                value = TrafficFormatters.formatSpeedBps(txSpeedBps),
                sub = TrafficFormatters.formatBytes(sessionTxBytes),
                icon = Icons.Rounded.ArrowUpward,
                tint = DesktopSpatialTokens.AccentCyan,
                modifier = Modifier.weight(1f),
            )
            val pingTint = when {
                pingMs != null && pingMs > 0 && pingMs <= 280 -> DesktopSpatialTokens.Success
                pingMs != null && pingMs > 280 -> DesktopSpatialTokens.Warning
                pingMs != null && pingMs < 0 -> DesktopSpatialTokens.Error
                else -> DesktopSpatialTokens.AccentBlue
            }
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(enabled = isConnected && !isTestingPing, onClick = onRetestPing),
                shape = RoundedCornerShape(14.dp),
                color = LocalDesktopPalette.current.cardSurface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isConnected) pingTint.copy(alpha = 0.55f) else LocalDesktopPalette.current.cardBorder,
                ),
            ) {
                Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = CircleShape, color = pingTint.copy(alpha = 0.16f), modifier = Modifier.size(30.dp)) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Speed, null, tint = pingTint, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(dtr("Network Latency", "تأخیر شبکه (Latency)"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        val valStr = when {
                            isTestingPing -> dtr("Testing...", "در حال تست...")
                            isConnected && pingMs != null && pingMs > 0 -> "\u2066$pingMs ms\u2069"
                            isConnected -> dtr("Click to test", "کلیک برای تست")
                            else -> "—"
                        }
                        Text(
                            valStr,
                            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (isConnected) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (isConnected && (exitIp.isNotBlank() || networkChangeSummary.isNotBlank())) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (exitIp.isNotBlank()) {
                    Box(modifier = Modifier.weight(1f)) {
                        DesktopTechnicalCopyRow(
                            label = dtr("Connected Exit IP", "آی‌پی اتصال خروجی"),
                            value = CountryFlagHelper.formatExitIpPlain(exitIp, exitLocation),
                            valueColor = DesktopSpatialTokens.Success,
                            leadingContent = {
                                DesktopCountryFlag(locationOrCode = exitLocation, width = 24.dp, height = 17.dp)
                            },
                        )
                    }
                }
                if (networkChangeSummary.isNotBlank()) {
                    DesktopCard(modifier = Modifier.weight(1f), padding = 10.dp) {
                        Text(
                            text = dtr("Network changes: ", "تغییرات شبکه: ") + networkChangeSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryMiniTile(
    title: String,
    value: String,
    sub: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = LocalDesktopPalette.current.cardSurface,
        border = BorderStroke(1.dp, LocalDesktopPalette.current.cardBorder),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = tint.copy(alpha = 0.16f), modifier = Modifier.size(30.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(16.dp))
                }
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    "\u2066$value  •  $sub\u2069",
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun DesktopLiveLogConsole(
    logs: List<LogEntry>,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val recent = remember(logs) { logs.takeLast(80) }
    val latest = recent.lastOrNull()
    val listState = rememberLazyListState()
    LaunchedEffect(latest, expanded) {
        if (expanded && recent.isNotEmpty()) {
            runCatching { listState.animateScrollToItem(recent.lastIndex) }
        }
    }

    DesktopCard(modifier = modifier, padding = 8.dp) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = !expanded }
                .padding(horizontal = 4.dp, vertical = 2.dp),
        ) {
            Icon(Icons.Rounded.Terminal, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (latest == null) {
                    dtr("Activity Log · Ready", "گزارش زنده · آماده به کار")
                } else {
                    "[${latest.timestamp}] ${latest.tag}: ${latest.message}"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = dtr("Copy Logs", "کپی لاگ‌ها"), modifier = Modifier.size(14.dp))
            }
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = dtr("Clear Logs", "پاک کردن لاگ‌ها"), modifier = Modifier.size(14.dp))
            }
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                contentDescription = dtr("Toggle Logs", "باز و بسته کردن لاگ‌ها"),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
        AnimatedVisibility(visible = expanded) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = DesktopSpatialTokens.ConsoleBg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .height(145.dp),
            ) {
                if (recent.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(10.dp), contentAlignment = Alignment.CenterStart) {
                        Text(
                            text = dtr("Ready. Connect any engine to inspect live core output...", "آماده است. پس از اتصال، گزارش زنده هسته‌ها اینجا نمایش داده می‌شود..."),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = DesktopSpatialTokens.TextDisabled,
                        )
                    }
                } else {
                    DesktopScrollableLazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize().padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(
                            count = recent.size,
                            key = { idx ->
                                val e = recent[idx]
                                "$idx:${e.timestamp}:${e.tag}:${e.message.hashCode()}"
                            },
                        ) { idx ->
                            val item = recent[idx]
                            val c = when (item.level) {
                                LogLevel.ERROR -> DesktopSpatialTokens.Error
                                LogLevel.WARN -> DesktopSpatialTokens.Warning
                                LogLevel.INFO -> Color(0xFFD1D8E4)
                            }
                            Text(
                                text = "[${item.timestamp}] ${item.tag}: ${item.message}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = c,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Consistent, easy-to-grab scrollbar styling for Desktop screens & dialogs
 * so users with a broken or missing mouse scroll wheel can drag or click the track.
 */
@Composable
fun desktopScrollbarStyle(): androidx.compose.foundation.ScrollbarStyle =
    androidx.compose.foundation.defaultScrollbarStyle().copy(
        minimalHeight = 36.dp,
        thickness = 8.dp,
        shape = RoundedCornerShape(4.dp),
        unhoverColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.40f),
        hoverColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.90f),
    )

/**
 * Drop-in [LazyColumn] wrapper with a visible, mouse-draggable [VerticalScrollbar]
 * docked to the end edge (auto-adapting to RTL/LTR layout direction).
 */
@Composable
fun DesktopScrollableLazyColumn(
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(end = 14.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    content: LazyListScope.() -> Unit,
) {
    Box(modifier = modifier) {
        LazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = verticalArrangement,
            content = content,
        )
        androidx.compose.foundation.VerticalScrollbar(
            adapter = androidx.compose.foundation.rememberScrollbarAdapter(state),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .padding(vertical = 2.dp),
            style = desktopScrollbarStyle(),
        )
    }
}

/**
 * Drop-in scrollable [Column] wrapper with a visible, mouse-draggable [VerticalScrollbar]
 * docked to the end edge whenever the content overflows its viewport.
 */
@Composable
fun DesktopScrollableColumn(
    modifier: Modifier = Modifier,
    scrollState: ScrollState = rememberScrollState(),
    contentPadding: PaddingValues = PaddingValues(end = 14.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
                .padding(contentPadding),
            verticalArrangement = verticalArrangement,
            horizontalAlignment = horizontalAlignment,
            content = content,
        )
        if (scrollState.maxValue > 0) {
            androidx.compose.foundation.VerticalScrollbar(
                adapter = androidx.compose.foundation.rememberScrollbarAdapter(scrollState),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .padding(vertical = 2.dp),
                style = desktopScrollbarStyle(),
            )
        }
    }
}
