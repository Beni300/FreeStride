package com.example.freestride

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.example.freestride.data.model.AccentColor
import com.example.freestride.ui.theme.BackgroundLight
import com.example.freestride.ui.theme.BrandDarkSlate
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.CLEAR_LIGHT_ACCENT_ALPHA
import com.example.freestride.ui.theme.SurfaceContainerHighestLight
import com.example.freestride.ui.theme.fixedPalette
import com.example.freestride.ui.theme.glassBaseTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccentPaletteTest {

    private fun contrast(a: Color, b: Color): Float {
        val hi = maxOf(a.luminance(), b.luminance())
        val lo = minOf(a.luminance(), b.luminance())
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun assertReadable(what: String, fg: Color, bg: Color) {
        val ratio = contrast(fg, bg)
        assertTrue("$what is only $ratio:1", ratio >= 4.5f)
    }

    @Test
    fun everyPresetIsReadableInEachRole() {
        AccentColor.entries.forEach { accent ->
            val p = accent.fixedPalette()
            assertReadable("$accent content on accent", p.onVivid, p.vivid)
            assertReadable("$accent on dark", p.vivid, BrandObsidian)
            assertReadable("$accent on dark card", p.vivid, BrandDarkSlate)
            assertReadable("$accent on light", p.onLight, BackgroundLight)
            assertReadable("$accent on light card", p.onLight, SurfaceContainerHighestLight)
            assertReadable("$accent white on deep tone", Color.White, p.onLight)
        }
    }

    /** Labels on accent-tinted Frosted buttons are large and bold, so 3:1 applies; none may be worse than Lime. */
    @Test
    fun labelsStayReadableOnAccentTintedFrostedGlass() {
        val midGreyMap = Color(0xFF808080)
        fun ratio(accent: AccentColor, isDark: Boolean): Float {
            val tinted = accent.fixedPalette().vivid.copy(alpha = 0.32f)
                .compositeOver(glassBaseTint(isDark)).compositeOver(midGreyMap)
            return contrast(if (isDark) Color.White else BrandObsidian, tinted)
        }
        AccentColor.entries.forEach { accent ->
            val dark = ratio(accent, isDark = true)
            assertTrue("$accent dark label is only $dark:1", dark >= maxOf(3f, ratio(AccentColor.LIME, isDark = true)))
            val light = ratio(accent, isDark = false)
            assertTrue("$accent light label is only $light:1", light >= 4.5f)
        }
    }

    @Test
    fun darkLabelsStayReadableOnClearAccentGlassOverSatellite() {
        val darkSatellite = Color(0xFF1E2A24)
        AccentColor.entries.forEach { accent ->
            val tinted = accent.fixedPalette().vivid.copy(alpha = CLEAR_LIGHT_ACCENT_ALPHA).compositeOver(darkSatellite)
            val ratio = contrast(BrandObsidian, tinted)
            assertTrue("$accent label is only $ratio:1", ratio >= 3f)
        }
    }

    @Test
    fun unknownStoredAccentFallsBackToLime() {
        assertEquals(AccentColor.LIME, AccentColor.fromName(null))
        assertEquals(AccentColor.LIME, AccentColor.fromName("GONE"))
        assertEquals(AccentColor.PURPLE, AccentColor.fromName("PURPLE"))
    }
}
