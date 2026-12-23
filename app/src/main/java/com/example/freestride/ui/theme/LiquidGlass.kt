package com.example.freestride.ui.theme

import android.os.Build
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.freestride.data.model.AppearanceStyle

enum class GlassRenderMode {
    STANDARD_SOLID,
    FROSTED_FALLBACK,
    BLUR_ONLY,
    FULL_AGSL_LENS
}

object LiquidGlassPolicy {
    fun resolveMode(
        style: AppearanceStyle,
        apiLevel: Int,
        isBatterySaver: Boolean,
        isHighContrast: Boolean
    ): GlassRenderMode {
        if (style != AppearanceStyle.LIQUID_GLASS) return GlassRenderMode.STANDARD_SOLID
        if (isBatterySaver || isHighContrast || apiLevel < Build.VERSION_CODES.S) {
            return GlassRenderMode.FROSTED_FALLBACK
        }
        return if (apiLevel >= Build.VERSION_CODES.TIRAMISU) {
            GlassRenderMode.FULL_AGSL_LENS
        } else {
            GlassRenderMode.BLUR_ONLY
        }
    }
}

val LocalAppearanceStyle = compositionLocalOf { AppearanceStyle.STANDARD }
val LocalGlassRenderMode = compositionLocalOf { GlassRenderMode.STANDARD_SOLID }
val LocalFloatingNavBottomPadding = compositionLocalOf { 0.dp }
val LocalExternalBackdropSource = compositionLocalOf<ExternalBackdropSource?> { null }

@Composable
fun glassContainerColor(
    defaultColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    translucentAlpha: Float = 0.72f
): Color {
    val mode = LocalGlassRenderMode.current
    val externalBackdropSource = LocalExternalBackdropSource.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return when (mode) {
        GlassRenderMode.STANDARD_SOLID -> defaultColor
        GlassRenderMode.FROSTED_FALLBACK -> {
            if (isDark) BrandDarkSlate.copy(alpha = 0.88f)
            else defaultColor.copy(alpha = 0.92f)
        }
        GlassRenderMode.BLUR_ONLY,
        GlassRenderMode.FULL_AGSL_LENS -> {
            if (isDark) Color(0xFF14181F).copy(alpha = translucentAlpha)
            else Color.White.copy(alpha = (translucentAlpha + 0.06f).coerceAtMost(0.86f))
        }
    }
}

@Composable
fun glassBorderStroke(
    width: Dp = 1.dp,
    highlightAccent: Boolean = false
): BorderStroke? {
    val mode = LocalGlassRenderMode.current
    if (mode == GlassRenderMode.STANDARD_SOLID) return null
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val topColor = when {
        highlightAccent && isDark -> BrandVoltLime.copy(alpha = 0.60f)
        isDark -> Color.White.copy(alpha = 0.28f)
        else -> Color.White.copy(alpha = 0.82f)
    }
    val bottomColor = when {
        isDark -> Color.White.copy(alpha = 0.06f)
        else -> Color.Black.copy(alpha = 0.10f)
    }
    val brush = remember(topColor, bottomColor) {
        Brush.linearGradient(listOf(topColor, bottomColor))
    }
    return BorderStroke(width, brush)
}

/**
 * True optical Liquid Glass Compose wrapper over [LiquidGlassView].
 *
 * - Captures the actual view hierarchy behind the glass (including `OsmMapView` tiles & polylines)
 *   at downscaled resolution with strict self-capture prevention.
 * - Tracks press/drag touch via non-consuming [PointerEventPass.Initial] to smoothly drive
 *   touch specular highlights and motion-only 7-band chromatic dispersion (0.0 when static).
 * - Automatically falls back across API 33+ (FULL_AGSL_LENS), API 31–32 (BLUR_ONLY), and
 *   API < 31 / Battery Saver / High Contrast (FROSTED_FALLBACK).
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 28.dp,
    blurRadius: Dp = 1.8.dp,
    refractionHeight: Dp = 20.dp,
    refractionStrength: Dp = 22.dp,
    depthEffect: Boolean = false,
    isMoving: Boolean = false,
    surfaceTint: Color? = null,
    rimColor: Color? = null,
    rimWidth: Dp = 1.dp,
    defaultColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    shadowElevation: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val mode = LocalGlassRenderMode.current
    val externalBackdropSource = LocalExternalBackdropSource.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val density = LocalDensity.current
    val shape = RoundedCornerShape(cornerRadius)

    val resolvedTint = surfaceTint ?: if (isDark) {
        BrandObsidian.copy(alpha = 0.14f)
    } else {
        Color.White.copy(alpha = 0.22f)
    }

    if (mode == GlassRenderMode.STANDARD_SOLID) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = defaultColor,
            contentColor = contentColor,
            shadowElevation = shadowElevation
        ) {
            Box(content = content)
        }
        return
    }

    var isPressed by remember { mutableStateOf(false) }
    var touchLightOffset by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    val targetMotion = if (isMoving || isPressed) 1f else 0f
    val animatedMotion by animateFloatAsState(
        targetValue = targetMotion,
        animationSpec = tween(durationMillis = if (targetMotion > 0f) 90 else 280),
        label = "liquid_glass_motion_dispersion"
    )

    val cornerPx = with(density) { cornerRadius.toPx() }
    val blurPx = with(density) { blurRadius.toPx() }
    val refHeightPx = with(density) { refractionHeight.toPx() }
    val refStrengthPx = with(density) { refractionStrength.toPx() }
    val tintArgb = resolvedTint.toArgb()
    val rimArgb = rimColor?.toArgb() ?: 0

    Box(
        modifier = modifier
            .clip(shape)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                        val active = event.changes.firstOrNull { it.pressed }
                        if (active != null) {
                            isPressed = true
                            val nx = ((active.position.x / size.width.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                            val ny = ((active.position.y / size.height.coerceAtLeast(1)) * 2f - 1f).coerceIn(-1f, 1f)
                            touchLightOffset = nx to ny
                        } else {
                            isPressed = false
                            touchLightOffset = null
                        }
                    }
                }
            }
    ) {
        AndroidView(
            modifier = Modifier.matchParentSize(),
            factory = { ctx ->
                LiquidGlassView(ctx).apply {
                    layoutParams = android.view.ViewGroup.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    this.externalBackdropSource = externalBackdropSource
                }
            },
            update = { view ->
                view.externalBackdropSource = externalBackdropSource
                view.renderMode = mode
                view.cornerRadiusPx = cornerPx
                view.blurRadiusPx = blurPx
                view.refractionHeightPx = refHeightPx
                view.refractionStrengthPx = refStrengthPx
                view.depthEffect = depthEffect
                view.tintColor = tintArgb
                view.rimTintColor = rimArgb
                view.isDarkMode = isDark
                view.motionAmount = animatedMotion
                view.touchLightOffset = touchLightOffset
            }
        )
        if (mode == GlassRenderMode.BLUR_ONLY) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(resolvedTint)
                    .border(
                        width = rimWidth,
                        color = rimColor ?: if (isDark) Color.White.copy(alpha = 0.27f) else Color.White.copy(alpha = 0.67f),
                        shape = shape
                    )
            )
        } else if (rimColor != null) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(width = rimWidth, color = rimColor, shape = shape)
            )
        }
        Surface(
            color = Color.Transparent,
            contentColor = contentColor
        ) {
            Box(content = content)
        }
    }
}

/**
 * Lightweight Tier-2 frosted surface for list/chart cards inside LazyColumn so scroll
 * performance stays locked at 60/120 Hz without running software captures per item.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    defaultColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    translucentAlpha: Float = 0.78f,
    highlightAccent: Boolean = false,
    shadowElevation: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val mode = LocalGlassRenderMode.current
    val externalBackdropSource = LocalExternalBackdropSource.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val containerColor = glassContainerColor(defaultColor, translucentAlpha)
    val border = glassBorderStroke(highlightAccent = highlightAccent)

    val sheenBrush = remember(isDark, mode) {
        if (mode == GlassRenderMode.STANDARD_SOLID) null
        else Brush.linearGradient(
            listOf(
                if (isDark) Color.White.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.42f),
                Color.Transparent
            )
        )
    }

    Surface(
        modifier = modifier,
        shape = shape,
        color = if (mode == GlassRenderMode.STANDARD_SOLID) defaultColor else Color.Transparent,
        contentColor = contentColor,
        border = border,
        shadowElevation = shadowElevation
    ) {
        Box(modifier = Modifier.clip(shape)) {
            if (mode != GlassRenderMode.STANDARD_SOLID) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(containerColor)
                )
                if (sheenBrush != null) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(sheenBrush)
                    )
                }
            }
            content()
        }
    }
}
