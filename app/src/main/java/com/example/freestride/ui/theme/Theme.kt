package com.example.freestride.ui.theme

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.freestride.data.model.AccentColor
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.data.model.ThemeMode

private val FreeStrideDarkColorScheme = darkColorScheme(
    primary = FlamePrimaryDark,
    onPrimary = OnFlamePrimaryDark,
    primaryContainer = FlamePrimaryContainerDark,
    onPrimaryContainer = OnFlamePrimaryContainerDark,
    secondary = EmeraldSecondaryDark,
    onSecondary = OnEmeraldSecondaryDark,
    secondaryContainer = EmeraldSecondaryContainerDark,
    onSecondaryContainer = OnEmeraldSecondaryContainerDark,
    tertiary = VoltTertiaryDark,
    onTertiary = OnVoltTertiaryDark,
    tertiaryContainer = VoltTertiaryContainerDark,
    onTertiaryContainer = OnVoltTertiaryContainerDark,
    background = BackgroundDark,
    onBackground = OnBackgroundDark,
    surface = SurfaceDark,
    onSurface = OnSurfaceDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = OnSurfaceVariantDark,
    outline = OutlineDark,
    outlineVariant = OutlineVariantDark,
    surfaceContainerLowest = SurfaceContainerLowestDark,
    surfaceContainerLow = SurfaceContainerLowDark,
    surfaceContainer = SurfaceContainerDark,
    surfaceContainerHigh = SurfaceContainerHighDark,
    surfaceContainerHighest = SurfaceContainerHighestDark
)

private val FreeStrideLightColorScheme = lightColorScheme(
    primary = FlamePrimaryLight,
    onPrimary = OnFlamePrimaryLight,
    primaryContainer = FlamePrimaryContainerLight,
    onPrimaryContainer = OnFlamePrimaryContainerLight,
    secondary = EmeraldSecondaryLight,
    onSecondary = OnEmeraldSecondaryLight,
    secondaryContainer = EmeraldSecondaryContainerLight,
    onSecondaryContainer = OnEmeraldSecondaryContainerLight,
    tertiary = VoltTertiaryLight,
    onTertiary = OnVoltTertiaryLight,
    tertiaryContainer = VoltTertiaryContainerLight,
    onTertiaryContainer = OnVoltTertiaryContainerLight,
    background = BackgroundLight,
    onBackground = OnBackgroundLight,
    surface = SurfaceLight,
    onSurface = OnSurfaceLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = OnSurfaceVariantLight,
    outline = OutlineLight,
    outlineVariant = OutlineVariantLight,
    surfaceContainerLowest = SurfaceContainerLowestLight,
    surfaceContainerLow = SurfaceContainerLowLight,
    surfaceContainer = SurfaceContainerLight,
    surfaceContainerHigh = SurfaceContainerHighLight,
    surfaceContainerHighest = SurfaceContainerHighestLight
)

private fun isHighContrastEnabled(context: Context): Boolean {
    return runCatching {
        val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
        val method = am?.javaClass?.getMethod("isHighTextContrastEnabled")
        (method?.invoke(am) as? Boolean) ?: false
    }.getOrDefault(false)
}

@Composable
fun FreeStrideTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    appearanceStyle: AppearanceStyle = AppearanceStyle.STANDARD,
    accentColor: AccentColor = AccentColor.LIME,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    // Keyed on the configuration too: a new wallpaper arrives as a configuration change
    val accent = remember(accentColor, context, LocalConfiguration.current) { accentColor.palette(context) }
    val colorScheme = when {
        appearanceStyle != AppearanceStyle.STANDARD && darkTheme -> FreeStrideDarkColorScheme.copy(
            background = BrandObsidian,
            surface = BrandObsidian,
            surfaceContainerLow = BrandDarkSlate
        ).withAccent(accent, darkTheme)
        appearanceStyle != AppearanceStyle.STANDARD -> FreeStrideLightColorScheme.withAccent(accent, darkTheme)
        accentColor == AccentColor.DYNAMIC && supportsDynamicAccent() -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> FreeStrideDarkColorScheme.withAccent(accent, darkTheme)
        else -> FreeStrideLightColorScheme.withAccent(accent, darkTheme)
    }

    val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    val isBatterySaver = powerManager?.isPowerSaveMode == true
    val isHighContrast = isHighContrastEnabled(context)
    val glassRenderMode = LiquidGlassPolicy.resolveMode(
        style = appearanceStyle,
        apiLevel = Build.VERSION.SDK_INT,
        isBatterySaver = isBatterySaver,
        isHighContrast = isHighContrast
    )

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(
        LocalAppearanceStyle provides appearanceStyle,
        LocalAccent provides accent,
        LocalGlassRenderMode provides glassRenderMode
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            shapes = FreeStrideShapes,
            typography = FreeStrideTypography,
            content = content
        )
    }
}
