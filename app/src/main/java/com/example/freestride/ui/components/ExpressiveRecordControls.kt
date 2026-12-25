package com.example.freestride.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.GlassRenderMode
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.LocalGlassRenderMode
import com.example.freestride.ui.theme.accentGlassTint
import com.example.freestride.ui.theme.glassTint

private val AmberAccent = Color(0xFFF59E0B)
private val CoralStopAccent = Color(0xFFEF4444)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveRecordControls(
    status: TrackingStatus,
    sportType: SportType,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val isRecording = status == TrackingStatus.RECORDING
    val useGlass = LocalGlassRenderMode.current != GlassRenderMode.STANDARD_SOLID
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    // Morph smoothly from circle/capsule to rounded squircle (24.dp corner) when active
    val morphCorner by animateDpAsState(
        targetValue = if (isRecording) 24.dp else 36.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "record_morph_corner"
    )
    val morphScale by animateFloatAsState(
        targetValue = if (isRecording) 1.03f else 1.0f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "record_morph_scale"
    )
    val morphColor by animateColorAsState(
        targetValue = if (isRecording) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.primary
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "record_morph_color"
    )
    val morphOnColor by animateColorAsState(
        targetValue = if (isRecording) {
            MaterialTheme.colorScheme.onTertiaryContainer
        } else {
            MaterialTheme.colorScheme.onPrimary
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "record_morph_on_color"
    )

    val glassCtaFg = if (isDark) Color.White else BrandObsidian
    val glassLabelShadow = if (isDark) {
        Shadow(color = Color.Black.copy(alpha = 0.55f), offset = Offset(0f, 1.5f), blurRadius = 6f)
    } else {
        null
    }

    if (status == TrackingStatus.IDLE) {
        if (useGlass) {
            LiquidGlassSurface(
                modifier = modifier
                    .height(72.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = morphScale
                        scaleY = morphScale
                    }
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onStart()
                    },
                cornerRadius = 36.dp,
                blurRadius = 2.dp,
                refractionHeight = 20.dp,
                refractionStrength = 24.dp,
                surfaceTint = accentGlassTint(),
                rimColor = LocalAccent.current.vivid,
                rimWidth = 1.5.dp,
                contentColor = glassCtaFg
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (isDark) LocalAccent.current.vivid else BrandObsidian,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "${stringResource(R.string.action_start)} ${sportType.localizedName()}",
                        style = MaterialTheme.typography.titleLarge.copy(shadow = glassLabelShadow),
                        fontWeight = FontWeight.ExtraBold,
                        color = glassCtaFg,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        } else {
            Surface(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onStart()
                },
                modifier = modifier
                    .height(76.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = morphScale
                        scaleY = morphScale
                    },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shadowElevation = 8.dp
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "${stringResource(R.string.action_start)} ${sportType.localizedName()}",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }
        }
    } else if (useGlass) {
        val activeTint = if (isRecording) glassTint(AmberAccent.copy(alpha = 0.30f)) else accentGlassTint()
        val activeRim = if (isRecording) AmberAccent else LocalAccent.current.vivid
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LiquidGlassSurface(
                modifier = Modifier
                    .weight(1.35f)
                    .height(72.dp)
                    .graphicsLayer {
                        scaleX = morphScale
                        scaleY = morphScale
                    }
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        if (isRecording) onPause() else onResume()
                    },
                cornerRadius = morphCorner,
                blurRadius = 2.dp,
                refractionHeight = 18.dp,
                refractionStrength = 22.dp,
                surfaceTint = activeTint,
                rimColor = activeRim,
                rimWidth = 1.5.dp,
                contentColor = glassCtaFg
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = if (isRecording) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = stringResource(if (isRecording) R.string.action_pause else R.string.action_resume),
                        tint = if (isDark) activeRim else BrandObsidian,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(if (isRecording) R.string.action_pause else R.string.action_resume),
                        style = MaterialTheme.typography.titleLarge.copy(shadow = glassLabelShadow),
                        fontWeight = FontWeight.ExtraBold,
                        color = glassCtaFg,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            LiquidGlassSurface(
                modifier = Modifier
                    .weight(1f)
                    .height(72.dp)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onFinish()
                    },
                cornerRadius = 24.dp,
                blurRadius = 2.dp,
                refractionHeight = 18.dp,
                refractionStrength = 22.dp,
                surfaceTint = glassTint(
                    accent = CoralStopAccent.copy(alpha = if (isDark) 0.30f else 0.80f),
                    clear = CoralStopAccent.copy(alpha = 0.30f)
                ),
                rimColor = CoralStopAccent,
                rimWidth = 1.5.dp,
                contentColor = Color.White
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Flag,
                        contentDescription = stringResource(R.string.action_finish),
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.action_finish),
                        style = MaterialTheme.typography.titleMedium.copy(shadow = glassLabelShadow),
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    } else {
        ButtonGroup(
            modifier = modifier.fillMaxWidth(),
            overflowIndicator = { menuState ->
                ButtonGroupDefaults.OverflowIndicator(menuState = menuState)
            },
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
        ) {
            customItem(
                buttonGroupContent = {
                    Surface(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (isRecording) onPause() else onResume()
                        },
                        modifier = Modifier
                            .weight(1.35f)
                            .height(72.dp)
                            .graphicsLayer {
                                scaleX = morphScale
                                scaleY = morphScale
                            },
                        shape = RoundedCornerShape(morphCorner),
                        color = morphColor,
                        contentColor = morphOnColor,
                        shadowElevation = 6.dp
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = if (isRecording) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = stringResource(if (isRecording) R.string.action_pause else R.string.action_resume),
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(if (isRecording) R.string.action_pause else R.string.action_resume),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                },
                menuContent = { state ->
                    DropdownMenuItem(
                        text = { Text(stringResource(if (isRecording) R.string.action_pause else R.string.action_resume)) },
                        onClick = {
                            state.dismiss()
                            if (isRecording) onPause() else onResume()
                        }
                    )
                }
            )

            customItem(
                buttonGroupContent = {
                    Button(
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onFinish()
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(72.dp),
                        shape = RoundedCornerShape(24.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Flag,
                            contentDescription = stringResource(R.string.action_finish),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_finish),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                },
                menuContent = { state ->
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.action_finish)) },
                        onClick = {
                            state.dismiss()
                            onFinish()
                        }
                    )
                }
            )
        }
    }
}
