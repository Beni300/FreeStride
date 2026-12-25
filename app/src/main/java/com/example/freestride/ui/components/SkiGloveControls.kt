package com.example.freestride.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalGlassRenderMode
import com.example.freestride.ui.theme.accentGlassTint
import com.example.freestride.ui.theme.glassTint
import kotlin.math.roundToInt

private val CoralFinishAccent = Color(0xFFEF4444)

/**
 * Glove-friendly winter-sport control deck:
 * - While actively recording or on lift: slide-to-pause guard prevents accidental pocket taps.
 * - While paused: enlarged Resume & Finish buttons for gloved thumbs.
 * Uses optical Liquid Glass + volt-lime/coral specular rims when Liquid Glass mode is enabled.
 */
@Composable
fun SkiGloveControls(
    status: TrackingStatus,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isPaused = status == TrackingStatus.PAUSED || status == TrackingStatus.AUTO_PAUSED
    val useGlass = LocalGlassRenderMode.current != GlassRenderMode.STANDARD_SOLID
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val haptics = LocalHapticFeedback.current
    val textShadow = if (isDark) {
        Shadow(color = Color.Black.copy(alpha = 0.55f), offset = Offset(0f, 1.5f), blurRadius = 6f)
    } else {
        null
    }

    if (!isPaused) {
        var trackWidthPx by remember { mutableFloatStateOf(1f) }
        var dragPx by remember { mutableFloatStateOf(0f) }
        val density = LocalDensity.current
        val thumbSizePx = with(density) { 58.dp.toPx() }
        val maxDragPx = (trackWidthPx - thumbSizePx - with(density) { 12.dp.toPx() }).coerceAtLeast(1f)
        val animatedDrag by animateFloatAsState(targetValue = dragPx, label = "ski_slide_drag")

        val sliderContent: @Composable () -> Unit = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .padding(6.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = (if (isDark || !useGlass) Color.White else BrandObsidian).copy(alpha = 0.65f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.label_slide_to_pause),
                        style = MaterialTheme.typography.titleMedium.copy(shadow = if (useGlass) textShadow else null),
                        fontWeight = FontWeight.Bold,
                        color = (if (isDark || !useGlass) Color.White else BrandObsidian).copy(alpha = 0.90f)
                    )
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(animatedDrag.roundToInt(), 0) }
                        .size(60.dp)
                        .background(
                            if (useGlass) LocalAccent.current.vivid.copy(alpha = 0.72f) else LocalAccent.current.vivid,
                            CircleShape
                        )
                        .then(
                            if (useGlass) Modifier.border(1.5.dp, LocalAccent.current.vivid, CircleShape) else Modifier
                        )
                        .pointerInput(maxDragPx) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (dragPx >= maxDragPx * 0.78f) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onPause()
                                    }
                                    dragPx = 0f
                                },
                                onDragCancel = { dragPx = 0f },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    dragPx = (dragPx + amount).coerceIn(0f, maxDragPx)
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Pause,
                        contentDescription = stringResource(R.string.action_pause),
                        tint = LocalAccent.current.onVivid,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }

        if (useGlass) {
            LiquidGlassSurface(
                modifier = modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .onSizeChanged { trackWidthPx = it.width.toFloat() },
                cornerRadius = 36.dp,
                blurRadius = 2.dp,
                refractionHeight = 20.dp,
                refractionStrength = 22.dp,
                isMoving = dragPx > 2f,
                surfaceTint = glassTint(clear = if (isDark) BrandObsidian.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.24f)),
                rimColor = LocalAccent.current.vivid.copy(alpha = 0.72f),
                rimWidth = 1.5.dp,
                contentColor = if (isDark) Color.White else BrandObsidian
            ) {
                sliderContent()
            }
        } else {
            Surface(
                modifier = modifier
                    .fillMaxWidth()
                    .height(72.dp)
                    .onSizeChanged { trackWidthPx = it.width.toFloat() },
                shape = CircleShape,
                color = BrandObsidian.copy(alpha = 0.90f),
                contentColor = Color.White,
                shadowElevation = 8.dp
            ) {
                sliderContent()
            }
        }
    } else if (useGlass) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onResume()
                    },
                cornerRadius = 26.dp,
                blurRadius = 2.dp,
                refractionHeight = 18.dp,
                refractionStrength = 22.dp,
                surfaceTint = accentGlassTint(),
                rimColor = LocalAccent.current.vivid,
                rimWidth = 1.5.dp,
                contentColor = if (isDark) Color.White else BrandObsidian
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (isDark) LocalAccent.current.vivid else BrandObsidian,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_resume),
                        style = MaterialTheme.typography.titleLarge.copy(shadow = textShadow),
                        fontWeight = FontWeight.Black,
                        color = if (isDark) Color.White else BrandObsidian
                    )
                }
            }
            LiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onFinish()
                    },
                cornerRadius = 26.dp,
                blurRadius = 2.dp,
                refractionHeight = 18.dp,
                refractionStrength = 22.dp,
                surfaceTint = glassTint(
                    accent = CoralFinishAccent.copy(alpha = if (isDark) 0.30f else 0.80f),
                    clear = CoralFinishAccent.copy(alpha = 0.30f)
                ),
                rimColor = CoralFinishAccent,
                rimWidth = 1.5.dp,
                contentColor = Color.White
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Flag, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_finish),
                        style = MaterialTheme.typography.titleLarge.copy(shadow = textShadow),
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onResume,
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = LocalAccent.current.vivid,
                    contentColor = LocalAccent.current.onVivid
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(30.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_resume),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black
                )
            }
            Button(
                onClick = onFinish,
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.secondary,
                    contentColor = MaterialTheme.colorScheme.onSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
            ) {
                Icon(Icons.Rounded.Flag, contentDescription = null, modifier = Modifier.size(26.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_finish),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    }
}
