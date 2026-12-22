package com.example.freestride.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.BrandVoltLime
import kotlin.math.roundToInt

/**
 * Glove-friendly winter-sport control deck:
 * - While actively recording or on lift: slide-to-pause guard prevents accidental pocket taps.
 * - While paused: enlarged Pause/Resume & Finish buttons for gloved thumbs.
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

    if (!isPaused) {
        var trackWidthPx by remember { mutableFloatStateOf(1f) }
        var dragPx by remember { mutableFloatStateOf(0f) }
        val density = LocalDensity.current
        val thumbSizePx = with(density) { 58.dp.toPx() }
        val maxDragPx = (trackWidthPx - thumbSizePx - with(density) { 12.dp.toPx() }).coerceAtLeast(1f)
        val animatedDrag by animateFloatAsState(targetValue = dragPx, label = "ski_slide_drag")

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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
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
                        tint = Color.White.copy(alpha = 0.55f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.label_slide_to_pause),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(animatedDrag.roundToInt(), 0) }
                        .size(60.dp)
                        .background(BrandVoltLime, CircleShape)
                        .pointerInput(maxDragPx) {
                            detectHorizontalDragGestures(
                                onDragEnd = {
                                    if (dragPx >= maxDragPx * 0.78f) {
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
                        tint = BrandObsidian,
                        modifier = Modifier.size(28.dp)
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
                    containerColor = BrandVoltLime,
                    contentColor = BrandObsidian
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
