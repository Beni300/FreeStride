package com.example.freestride.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.freestride.ui.theme.FinishCoral
import com.example.freestride.ui.theme.SquircleShape
import com.example.freestride.ui.theme.StartGreen
import com.example.freestride.util.PolylineEncoder
import kotlin.math.max

@Composable
fun RoutePreviewThumbnail(
    encodedPolyline: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val points = remember(encodedPolyline) { PolylineEncoder.decode(encodedPolyline) }
    val drawProgress = remember(encodedPolyline) { Animatable(0f) }
    val pathMeasure = remember { PathMeasure() }
    val segmentPath = remember { Path() }
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    val bgColor = MaterialTheme.colorScheme.surfaceContainerHigh

    LaunchedEffect(encodedPolyline) {
        if (points.size >= 2) {
            drawProgress.snapTo(0f)
            drawProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 700, easing = FastOutSlowInEasing)
            )
        }
    }

    Box(
        modifier = modifier
            .clip(SquircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (points.size < 2) {
            Icon(
                imageVector = Icons.Rounded.Route,
                contentDescription = "No GPS route",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.size(32.dp)
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padding = 14.dp.toPx()
                val drawW = (size.width - padding * 2f).coerceAtLeast(1f)
                val drawH = (size.height - padding * 2f).coerceAtLeast(1f)

                // Subtle map-grid backdrop lines
                drawLine(
                    color = gridColor,
                    start = Offset(0f, size.height * 0.33f),
                    end = Offset(size.width, size.height * 0.33f),
                    strokeWidth = 1f
                )
                drawLine(
                    color = gridColor,
                    start = Offset(0f, size.height * 0.66f),
                    end = Offset(size.width, size.height * 0.66f),
                    strokeWidth = 1f
                )
                drawLine(
                    color = gridColor,
                    start = Offset(size.width * 0.33f, 0f),
                    end = Offset(size.width * 0.33f, size.height),
                    strokeWidth = 1f
                )
                drawLine(
                    color = gridColor,
                    start = Offset(size.width * 0.66f, 0f),
                    end = Offset(size.width * 0.66f, size.height),
                    strokeWidth = 1f
                )

                val minLat = points.minOf { it.first }
                val maxLat = points.maxOf { it.first }
                val minLon = points.minOf { it.second }
                val maxLon = points.maxOf { it.second }

                val latSpan = max(maxLat - minLat, 0.0001)
                val lonSpan = max(maxLon - minLon, 0.0001)
                val scale = minOf(drawW / lonSpan.toFloat(), drawH / latSpan.toFloat())
                val offsetX = (size.width - lonSpan.toFloat() * scale) / 2f
                val offsetY = (size.height - latSpan.toFloat() * scale) / 2f

                fun toOffset(pt: Pair<Double, Double>): Offset {
                    val x = offsetX + (pt.second - minLon).toFloat() * scale
                    val y = offsetY + (maxLat - pt.first).toFloat() * scale
                    return Offset(x, y)
                }

                val path = Path().apply {
                    val first = toOffset(points.first())
                    moveTo(first.x, first.y)
                    for (i in 1 until points.size) {
                        val o = toOffset(points[i])
                        lineTo(o.x, o.y)
                    }
                }

                val progress = drawProgress.value
                pathMeasure.setPath(path, false)
                segmentPath.reset()
                pathMeasure.getSegment(0f, pathMeasure.length * progress, segmentPath, true)

                drawPath(
                    path = segmentPath,
                    color = accentColor.copy(alpha = 0.25f),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
                drawPath(
                    path = segmentPath,
                    color = accentColor,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                val start = toOffset(points.first())
                val end = toOffset(points.last())
                drawCircle(color = Color.White, radius = 5.5.dp.toPx(), center = start)
                drawCircle(color = StartGreen, radius = 3.5.dp.toPx(), center = start)
                if (progress >= 0.92f) {
                    val endAlpha = ((progress - 0.92f) / 0.08f).coerceIn(0f, 1f)
                    drawCircle(color = Color.White.copy(alpha = endAlpha), radius = 5.5.dp.toPx(), center = end)
                    drawCircle(color = FinishCoral.copy(alpha = endAlpha), radius = 3.5.dp.toPx(), center = end)
                }
            }
        }
    }
}
