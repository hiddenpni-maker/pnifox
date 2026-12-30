package ir.pnifox.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected as semanticsSelected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.pnifox.core.model.AccentColorPref
import ir.pnifox.core.model.AppLanguage
import ir.pnifox.core.model.BackgroundPatternPref
import ir.pnifox.core.model.CustomThemePalette
import ir.pnifox.core.model.ThemeModePref
import ir.pnifox.core.model.ThemePresetPref
import ir.pnifox.core.model.ThemeSwatchesCatalog

/**
 * Full Theme Studio for Android Settings:
 * - Complete Visual Presets (Background + Cards + Drawer + Icons + Accent)
 * - Background Pattern selector (Solid / Aurora Glow / Tech Grid / Dot Matrix)
 * - Individual per-layer color swatches (Background, Cards/Ping/Settings, Hamburger Drawer, Icons, Borders, Accent)
 */
@Composable
fun PnifoxThemeStudioSection(
    themeMode: ThemeModePref,
    accentColor: AccentColorPref,
    palette: CustomThemePalette,
    onSelectPreset: (ThemePresetPref) -> Unit,
    onSelectThemeMode: (ThemeModePref) -> Unit,
    onSelectAccent: (AccentColorPref) -> Unit,
    onUpdatePalette: (CustomThemePalette) -> Unit,
) {
    val isFa = LocalAppLanguage.current == AppLanguage.PERSIAN
    var showCustomLayers by remember { mutableStateOf(palette.hasCustomOverrides) }

    Column(modifier = Modifier.fillMaxWidth()) {
        // 1. Full Theme Presets (Horizontal live preview cards)
        Text(
            text = tr("Theme Presets (Full App Look)", "تم‌های آماده کامل (پس‌زمینه، کادرها، منو و آیکون)"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemePresetPref.entries.forEach { preset ->
                val selected = palette.preset == preset && !palette.hasCustomOverrides
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(preset.bgHex),
                    border = BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color(preset.borderHex),
                    ),
                    modifier = Modifier
                        .width(108.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectPreset(preset) },
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // Mini card + drawer preview strip
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(width = 18.dp, height = 26.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(preset.drawerHex))
                                    .border(0.6.dp, Color(preset.borderHex), RoundedCornerShape(5.dp)),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(preset.cardHex))
                                    .border(0.6.dp, Color(preset.borderHex), RoundedCornerShape(6.dp)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.defaultAccent.colorHex)),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(Color(preset.iconHex)),
                                    )
                                }
                            }
                        }
                        Text(
                            text = if (isFa) preset.labelFa else preset.labelEn,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (preset.preferLight) Color(0xFF0F172A) else Color(0xFFF4F6FA),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // 2. Light / Dark / System mode
        Text(
            text = tr("Theme Mode", "حالت روشنایی"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemeModePref.entries.forEach { mode ->
                FilterChip(
                    selected = themeMode == mode,
                    onClick = { onSelectThemeMode(mode) },
                    label = { Text(if (isFa) mode.labelFa else mode.labelEn, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier.weight(1f).heightIn(min = 38.dp),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // 3. Background Pattern
        Text(
            text = tr("Background Pattern", "طرح پس‌زمینه"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BackgroundPatternPref.entries.forEach { pat ->
                FilterChip(
                    selected = palette.pattern == pat,
                    onClick = { onUpdatePalette(palette.copy(pattern = pat)) },
                    label = { Text(if (isFa) pat.labelFa else pat.labelEn, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // 4. Primary Button / Accent Color
        Text(
            text = tr("Buttons & Accent Color", "رنگ دکمه‌ها و المان‌های فعال"),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            AccentColorPref.entries.forEach { accent ->
                val selected = accentColor == accent
                val swatchColor = Color(accent.colorHex)
                val checkTint = if (swatchColor.luminance() > 0.45f) Color(0xFF0F172A) else Color.White
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.RadioButton
                            semanticsSelected = selected
                            contentDescription = accent.name
                        }
                        .clickable { onSelectAccent(accent) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .then(if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) Icon(Icons.Rounded.Check, null, tint = checkTint, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // 5. Expandable Per-Layer Customizer (Background, Cards, Drawer, Icons, Borders)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable { showCustomLayers = !showCustomLayers },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    Icons.Rounded.Palette,
                    contentDescription = null,
                    tint = LocalPnifoxPalette.current.iconTint,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = tr("Customize Background, Cards, Menu & Icons", "شخصی‌سازی رنگ پس‌زمینه، کادرها، منو و آیکون‌ها"),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    if (showCustomLayers) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        if (showCustomLayers) {
            Spacer(Modifier.height(10.dp))
            SwatchRow(
                title = tr("Background Color", "رنگ پس‌زمینه اصلی"),
                swatches = ThemeSwatchesCatalog.backgroundSwatches,
                selectedHex = palette.customBgHex,
                onPick = { hex -> onUpdatePalette(palette.copy(customBgHex = hex)) },
            )
            Spacer(Modifier.height(8.dp))
            SwatchRow(
                title = tr("Cards & Panels (Ping / Connection / Settings)", "رنگ کادرها و کارت‌ها (پینگ، اتصال، تنظیمات)"),
                swatches = ThemeSwatchesCatalog.cardSwatches,
                selectedHex = palette.customCardHex,
                onPick = { hex -> onUpdatePalette(palette.copy(customCardHex = hex)) },
            )
            Spacer(Modifier.height(8.dp))
            SwatchRow(
                title = tr("Hamburger Menu / Drawer", "رنگ منوی همبرگری"),
                swatches = ThemeSwatchesCatalog.drawerSwatches,
                selectedHex = palette.customDrawerHex,
                onPick = { hex -> onUpdatePalette(palette.copy(customDrawerHex = hex)) },
            )
            Spacer(Modifier.height(8.dp))
            SwatchRow(
                title = tr("Icons Color", "رنگ آیکون‌ها"),
                swatches = ThemeSwatchesCatalog.iconSwatches,
                selectedHex = palette.customIconHex,
                onPick = { hex -> onUpdatePalette(palette.copy(customIconHex = hex)) },
            )
            Spacer(Modifier.height(8.dp))
            SwatchRow(
                title = tr("Card Borders", "رنگ حاشیه کادرها"),
                swatches = ThemeSwatchesCatalog.borderSwatches,
                selectedHex = palette.customBorderHex,
                onPick = { hex -> onUpdatePalette(palette.copy(customBorderHex = hex)) },
            )
            if (palette.hasCustomOverrides) {
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        onUpdatePalette(
                            palette.copy(
                                customBgHex = 0L,
                                customCardHex = 0L,
                                customDrawerHex = 0L,
                                customIconHex = 0L,
                                customBorderHex = 0L,
                            ),
                        )
                    },
                ) {
                    Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr("Reset Custom Colors to Preset", "بازگردانی رنگ‌های دستی به پیش‌فرض تم"))
                }
            }
        }
    }
}

@Composable
private fun SwatchRow(
    title: String,
    swatches: List<Long>,
    selectedHex: Long,
    onPick: (Long) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(5.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Auto / Preset default chip
            val isAuto = selectedHex == 0L
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    width = if (isAuto) 2.dp else 1.dp,
                    color = if (isAuto) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                ),
                modifier = Modifier
                    .heightIn(min = 28.dp)
                    .clip(CircleShape)
                    .clickable { onPick(0L) },
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = tr("Auto", "تم"),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isAuto) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }
            swatches.forEach { hex ->
                val selected = selectedHex == hex
                val swatchColor = Color(hex)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .semantics {
                            role = Role.RadioButton
                            semanticsSelected = selected
                            contentDescription = "#${(hex and 0xFFFFFFL).toString(16).uppercase().padStart(6, '0')}"
                        }
                        .clickable { onPick(hex) },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                                shape = CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = null,
                                tint = if (swatchColor.luminance() > 0.45f) Color(0xFF0F172A) else Color.White,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
