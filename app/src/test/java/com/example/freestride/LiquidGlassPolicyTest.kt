package com.example.freestride

import android.os.Build
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassDirtyHash
import com.example.freestride.ui.theme.LiquidGlassPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LiquidGlassPolicyTest {

    @Test
    fun appearanceStyleDefaultsToStandard() {
        assertEquals(AppearanceStyle.STANDARD, AppearanceStyle.fromName(null))
        assertEquals(AppearanceStyle.STANDARD, AppearanceStyle.fromName("UNKNOWN"))
        assertEquals(AppearanceStyle.LIQUID_GLASS, AppearanceStyle.fromName("LIQUID_GLASS"))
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
        assertEquals(
            GlassRenderMode.FROSTED_FALLBACK,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.LIQUID_GLASS,
                apiLevel = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isBatterySaver = true,
                isHighContrast = false
            )
        )
        assertEquals(
            GlassRenderMode.FROSTED_FALLBACK,
            LiquidGlassPolicy.resolveMode(
                style = AppearanceStyle.LIQUID_GLASS,
                apiLevel = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isBatterySaver = false,
                isHighContrast = true
            )
        )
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

        // Mutating an actual 6x5 grid sample pixel (cx=2 -> x=25, ry=2 -> y=20) changes hash
        val modifiedPixels = pixels.copyOf()
        val sampleIdx = (20 * 60) + 25
        modifiedPixels[sampleIdx] = 0xFF3B9EFF.toInt()
        assertNotEquals(h1, LiquidGlassDirtyHash.compute(modifiedPixels, 60, 40, stateBits = stateA))
    }
}
