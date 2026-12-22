package com.example.freestride.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.ui.components.localizedName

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

    // Morph smoothly from circle (44.dp corner on 88.dp button) to rounded squircle (24.dp corner) when active
    val morphCorner by animateDpAsState(
        targetValue = if (isRecording) 24.dp else 44.dp,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "record_morph_corner"
    )
    val morphScale by animateFloatAsState(
        targetValue = if (isRecording) 1.04f else 1.0f,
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

    if (status == TrackingStatus.IDLE) {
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
