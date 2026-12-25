package com.example.freestride.ui.theme

import android.content.Context
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.example.freestride.data.model.AccentColor

/**
 * @property vivid fills, map lines, and text or icons on dark surfaces
 * @property onVivid text and icons on [vivid]
 * @property onLight text and icons on light surfaces, where [vivid] is unreadable
 */
data class AccentPalette(val vivid: Color, val onVivid: Color, val onLight: Color)

private val LimeAccent = AccentPalette(BrandVoltLime, BrandObsidian, BrandLimeOnLight)

val LocalAccent = staticCompositionLocalOf { LimeAccent }

@ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
fun supportsDynamicAccent(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/** Every fixed preset keeps at least 4.5:1 for all three roles (see AccentPaletteTest). */
fun AccentColor.fixedPalette(): AccentPalette = when (this) {
    AccentColor.LIME, AccentColor.DYNAMIC -> LimeAccent
    AccentColor.STRAVA_ORANGE -> AccentPalette(Color(0xFFFC4C02), BrandObsidian, Color(0xFFA83200))
    AccentColor.ELECTRIC_BLUE -> AccentPalette(Color(0xFF2E9BFF), BrandObsidian, Color(0xFF0A55A8))
    AccentColor.CORAL -> AccentPalette(Color(0xFFFF8A80), BrandObsidian, Color(0xFFA32638))
    AccentColor.PURPLE -> AccentPalette(Color(0xFFB794FF), BrandObsidian, Color(0xFF5E35B1))
}

fun AccentColor.palette(context: Context): AccentPalette =
    if (this == AccentColor.DYNAMIC && supportsDynamicAccent()) {
        val dark = dynamicDarkColorScheme(context)
        AccentPalette(dark.primary, dark.onPrimary, dynamicLightColorScheme(context).primary)
    } else {
        fixedPalette()
    }

internal fun ColorScheme.withAccent(accent: AccentPalette, darkTheme: Boolean): ColorScheme = copy(
    primary = if (darkTheme) accent.vivid else accent.onLight,
    onPrimary = if (darkTheme) accent.onVivid else Color.White,
    primaryContainer = accent.vivid,
    onPrimaryContainer = accent.onVivid,
    surfaceTint = if (darkTheme) accent.vivid else accent.onLight
)

/** Selected chips default to the secondary container, which does not follow the accent. */
@Composable
fun accentChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer
)
