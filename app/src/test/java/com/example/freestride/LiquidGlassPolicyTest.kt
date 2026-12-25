package com.example.freestride

import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassDirtyHash
import com.example.freestride.ui.theme.LiquidGlassPolicy
import com.example.freestride.ui.theme.OnSurfaceVariantLight
import com.example.freestride.ui.theme.glassBaseTint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassPolicyTest {

    @Test
    fun appearanceStyleDefaultsToStandard() {
        assertEquals(AppearanceStyle.STANDARD, AppearanceStyle.fromName(null))
        assertEquals(AppearanceStyle.STANDARD, AppearanceStyle.fromName("UNKNOWN"))
        assertEquals(AppearanceStyle.LIQUID_GLASS, AppearanceStyle.fromName("LIQUID_GLASS"))
        assertEquals(AppearanceStyle.FROSTED_GLASS, AppearanceStyle.fromName("FROSTED_GLASS"))
    }

    @Test
    fun standardAlwaysResolvesSolid() {
        assertEquals(
            GlassRenderMode.STANDARD_SOLID,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.STANDARD,
                apiLevel = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isBatterySaver = false,
                isHighContrast = false
            )
        )
    }

    @Test
    fun apiFallbackScheduleMatches4TierOpticalDesign() {
        assertEquals(
            GlassRenderMode.FULL_AGSL_LENS,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.LIQUID_GLASS,
                apiLevel = Build.VERSION_CODES.TIRAMISU,
                isBatterySaver = false,
                isHighContrast = false
            )
        )
        assertEquals(
            GlassRenderMode.BLUR_ONLY,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.LIQUID_GLASS,
                apiLevel = Build.VERSION_CODES.S,
                isBatterySaver = false,
                isHighContrast = false
            )
        )
        assertEquals(
            GlassRenderMode.BLUR_ONLY,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.LIQUID_GLASS,
                apiLevel = Build.VERSION_CODES.S_V2,
                isBatterySaver = false,
                isHighContrast = false
            )
        )
        assertEquals(
            GlassRenderMode.FROSTED_FALLBACK,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.LIQUID_GLASS,
                apiLevel = Build.VERSION_CODES.R,
                isBatterySaver = false,
                isHighContrast = false
            )
        )
    }

    @Test
    fun clearGlassKeepsLensWhateverTheSystemSettings() {
        assertEquals(
            GlassRenderMode.FULL_AGSL_LENS,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.LIQUID_GLASS,
                apiLevel = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isBatterySaver = true,
                isHighContrast = true
            )
        )
    }

    @Test
    fun frostedGlassFollowsBatterySaverAndHighContrast() {
        fun mode(apiLevel: Int, isBatterySaver: Boolean = false, isHighContrast: Boolean = false) =
            LiquidGlassPolicy.resolveMode(AppearanceStyle.FROSTED_GLASS, apiLevel, isBatterySaver, isHighContrast)

        assertEquals(GlassRenderMode.FULL_AGSL_LENS, mode(Build.VERSION_CODES.TIRAMISU))
        assertEquals(GlassRenderMode.BLUR_ONLY, mode(Build.VERSION_CODES.TIRAMISU, isBatterySaver = true))
        assertEquals(GlassRenderMode.FROSTED_FALLBACK, mode(Build.VERSION_CODES.TIRAMISU, isHighContrast = true))
        assertEquals(GlassRenderMode.FROSTED_FALLBACK, mode(Build.VERSION_CODES.R))
    }

    @Test
    fun lightFrostedGlassKeepsBodyTextReadableOverDarkSatelliteTiles() {
        val glass = glassBaseTint(isDark = false).compositeOver(Color(0xFF202820))
        val contrast = (glass.luminance() + 0.05f) / (OnSurfaceVariantLight.luminance() + 0.05f)
        assertTrue("contrast was $contrast", contrast >= 4.5f)
    }

    @Test
    fun dirtyHashIsStableWhenStaticAndChangesOnPixelOrStateMutation() {
        val pixels = IntArray(60 * 40) { idx -> 0xFF102030.toInt() + (idx % 17) }
        val stateA = LiquidGlassDirtyHash.packStateBits(
            tiltX = -0.3f,
            tiltY = -0.5f,
            motionAmount = 0f,
            touchX = 0f,
            touchY = 0f,
            cornerRadiusPx = 48f,
            tintColor = 0x700E1013,
            isDarkMode = true,
            depthEffect = false
        )
        val h1 = LiquidGlassDirtyHash.compute(pixels, 60, 40, stateBits = stateA)
        val h2 = LiquidGlassDirtyHash.compute(pixels, 60, 40, stateBits = stateA)
        assertEquals(h1, h2)

        // Mutating tilt/motion changes hash so GPU shader updates
        val stateMoved = LiquidGlassDirtyHash.packStateBits(
            tiltX = 0.25f,
            tiltY = -0.5f,
            motionAmount = 1f,
            touchX = 0f,
            touchY = 0f,
            cornerRadiusPx = 48f,
            tintColor = 0x700E1013,
            isDarkMode = true,
            depthEffect = false
        )
        assertNotEquals(h1, LiquidGlassDirtyHash.compute(pixels, 60, 40, stateBits = stateMoved))

        // Mutating an actual 6x5 grid sample pixel (cx=2 -> x=23, ry=2 -> y=19) changes hash
        val modifiedPixels = pixels.copyOf()
        val sampleIdx = (19 * 60) + 23
        modifiedPixels[sampleIdx] = 0xFF3B9EFF.toInt()
        assertNotEquals(h1, LiquidGlassDirtyHash.compute(modifiedPixels, 60, 40, stateBits = stateA))
    }

    @Test
    fun dirtyHashNoticesNarrowStripAlongAnyEdge() {
        val width = 60
        val height = 40
        val before = LiquidGlassDirtyHash.compute(IntArray(width * height), width, height)
        val strips = listOf<(Int, Int) -> Boolean>(
            { x, _ -> x < 2 }, { x, _ -> x >= width - 2 }, { _, y -> y < 2 }, { _, y -> y >= height - 2 }
        )
        strips.forEach { isInStrip ->
            val after = IntArray(width * height) { if (isInStrip(it % width, it / width)) -1 else 0 }
            assertNotEquals(before, LiquidGlassDirtyHash.compute(after, width, height))
        }
    }
}
