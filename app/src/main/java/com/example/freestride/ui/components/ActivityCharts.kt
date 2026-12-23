package com.example.freestride.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.util.ChartPoint
import com.example.freestride.util.ElevationChartData
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.SpeedChartData
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun ElevationProfileChart(
    data: ElevationChartData,
    useMiles: Boolean,
    modifier: Modifier = Modifier
) {
    val distUnit = FormatUtils.distanceUnit(useMiles)
    val eleUnit = FormatUtils.elevationUnit(useMiles)
    val lineColor = MaterialTheme.colorScheme.secondary

    ChartCardContainer(
        title = stringResource(R.string.label_elevation_profile),
        icon = Icons.Rounded.Terrain,
        accentColor = lineColor,
        modifier = modifier
    ) {
        if (!data.hasData || data.points.size < 2) {
            ChartEmptyState(stringResource(R.string.chart_empty_altitude))
        } else {
            var scrubbedIndex by remember(data) { mutableStateOf<Int?>(null) }
            val activePoint = scrubbedIndex?.let { data.points.getOrNull(it) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activePoint != null) {
                    ScrubReadoutBadge(
                        text = String.format(
                            Locale.US,
                            "%.2f %s • %d %s",
                            activePoint.distance,
                            distUnit,
                            activePoint.value.roundToInt(),
                            eleUnit
                        ),
                        accentColor = lineColor
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ChartStatCallout(stringResource(R.string.chart_min), "${data.minValue.roundToInt()} $eleUnit")
                        ChartStatCallout(stringResource(R.string.chart_max), "${data.maxValue.roundToInt()} $eleUnit")
                        ChartStatCallout(stringResource(R.string.chart_gain), "+${data.gainValue.roundToInt()} $eleUnit", lineColor)
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val minY = (data.minValue - ((data.maxValue - data.minValue).coerceAtLeast(10.0) * 0.12))
            val maxY = (data.maxValue + ((data.maxValue - data.minValue).coerceAtLeast(10.0) * 0.15))

            InteractiveBezierCanvas(
                points = data.points,
                minY = minY,
                maxY = maxY,
                lineColor = lineColor,
                referenceLineValue = null,
                highlightPeakPoint = null,
                scrubbedIndex = scrubbedIndex,
                onScrubIndexChange = { scrubbedIndex = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))
            DistanceAxisLabels(
                maxDistance = data.points.last().distance,
                unit = distUnit
            )
        }
    }
}

@Composable
fun SpeedProfileChart(
    data: SpeedChartData,
    useMiles: Boolean,
    modifier: Modifier = Modifier
) {
    val distUnit = FormatUtils.distanceUnit(useMiles)
    val speedUnit = if (useMiles) "mph" else "km/h"
    val lineColor = MaterialTheme.colorScheme.primary

    ChartCardContainer(
        title = stringResource(R.string.label_speed_profile),
        icon = Icons.Rounded.Speed,
        accentColor = lineColor,
        modifier = modifier
    ) {
        if (!data.hasData || data.points.size < 2) {
            ChartEmptyState(stringResource(R.string.chart_empty_speed))
        } else {
            var scrubbedIndex by remember(data) { mutableStateOf<Int?>(null) }
            val activePoint = scrubbedIndex?.let { data.points.getOrNull(it) }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (activePoint != null) {
                    ScrubReadoutBadge(
                        text = String.format(
                            Locale.US,
                            "%.2f %s • %.1f %s",
                            activePoint.distance,
                            distUnit,
                            activePoint.value,
                            speedUnit
                        ),
                        accentColor = lineColor
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        ChartStatCallout(
                            stringResource(R.string.chart_avg),
                            String.format(Locale.US, "%.1f %s", data.avgValue, speedUnit)
                        )
                        ChartStatCallout(
                            stringResource(R.string.chart_max),
                            String.format(Locale.US, "%.1f %s", data.maxValue, speedUnit),
                            lineColor
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            val peakValue = maxOf(data.maxValue, data.points.maxOf { it.value }, 1.0)
            InteractiveBezierCanvas(
                points = data.points,
                minY = 0.0,
                maxY = peakValue * 1.15,
                lineColor = lineColor,
                referenceLineValue = data.avgValue.takeIf { it > 0.0 },
                highlightPeakPoint = data.peakPoint,
                scrubbedIndex = scrubbedIndex,
                onScrubIndexChange = { scrubbedIndex = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp)
            )

            Spacer(modifier = Modifier.height(6.dp))
            DistanceAxisLabels(
                maxDistance = data.points.last().distance,
                unit = distUnit
            )
        }
    }
}

@Composable
private fun InteractiveBezierCanvas(
    points: List<ChartPoint>,
    minY: Double,
    maxY: Double,
    lineColor: Color,
    referenceLineValue: Double?,
    highlightPeakPoint: ChartPoint?,
    scrubbedIndex: Int?,
    onScrubIndexChange: (Int?) -> Unit,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
    val refLineColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
    val dotOutline = MaterialTheme.colorScheme.surfaceContainerLow

    val minX = points.first().distance
    val maxX = points.last().distance.coerceAtLeast(minX + 0.0001)
    val spanX = (maxX - minX).coerceAtLeast(0.0001)
    val spanY = (maxY - minY).coerceAtLeast(0.0001)

    fun nearestIndexForX(tapX: Float, width: Float): Int {
        if (width <= 0f || points.size < 2) return 0
        val targetDist = minX + (tapX / width).coerceIn(0f, 1f) * spanX
        var bestIdx = 0
        var bestDiff = Double.MAX_VALUE
        points.forEachIndexed { idx, pt ->
            val diff = abs(pt.distance - targetDist)
            if (diff < bestDiff) {
                bestDiff = diff
                bestIdx = idx
            }
        }
        return bestIdx
    }

    Canvas(
        modifier = modifier
            .pointerInput(points) {
                detectTapGestures { offset ->
                    val idx = nearestIndexForX(offset.x, size.width.toFloat())
                    onScrubIndexChange(if (scrubbedIndex == idx) null else idx)
                }
            }
            .pointerInput(points) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        onScrubIndexChange(nearestIndexForX(offset.x, size.width.toFloat()))
                    },
                    onDragEnd = { onScrubIndexChange(null) },
                    onDragCancel = { onScrubIndexChange(null) },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        onScrubIndexChange(nearestIndexForX(change.position.x, size.width.toFloat()))
                    }
                )
            }
    ) {
        val padTop = 10.dp.toPx()
        val padBottom = 6.dp.toPx()
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
        val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)

        // Dashed horizontal gridlines
        listOf(0f, 0.5f, 1f).forEach { fraction ->
            val y = padTop + chartH * (1f - fraction)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.5f,
                pathEffect = if (fraction == 0f) null else dashEffect
            )
        }

        fun toOffset(pt: ChartPoint): Offset {
            val x = (((pt.distance - minX) / spanX) * size.width).toFloat()
            val y = padTop + ((1.0 - ((pt.value - minY) / spanY).coerceIn(0.0, 1.0)) * chartH).toFloat()
            return Offset(x, y)
        }

        val coords = points.map { toOffset(it) }

        // Smooth cubic Bezier path
        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 0 until coords.lastIndex) {
                val p0 = coords[i]
                val p1 = coords[i + 1]
                val controlX = (p0.x + p1.x) / 2f
                cubicTo(controlX, p0.y, controlX, p1.y, p1.x, p1.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, padTop + chartH)
            lineTo(coords.first().x, padTop + chartH)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.34f), lineColor.copy(alpha = 0.02f)),
                startY = padTop,
                endY = padTop + chartH
            )
        )

        // Optional average reference line (dashed)
        if (referenceLineValue != null) {
            val refY = padTop + ((1.0 - ((referenceLineValue - minY) / spanY).coerceIn(0.0, 1.0)) * chartH).toFloat()
            drawLine(
                color = refLineColor,
                start = Offset(0f, refY),
                end = Offset(size.width, refY),
                strokeWidth = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
            )
        }

        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 3.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Highlight Max Speed peak dot
        if (highlightPeakPoint != null && scrubbedIndex == null) {
            val peak = toOffset(highlightPeakPoint)
            drawCircle(color = lineColor.copy(alpha = 0.25f), radius = 10.dp.toPx(), center = peak)
            drawCircle(color = dotOutline, radius = 6.dp.toPx(), center = peak)
            drawCircle(color = lineColor, radius = 4.dp.toPx(), center = peak)
        }

        // Interactive scrubber hairline & dot
        if (scrubbedIndex != null && scrubbedIndex in coords.indices) {
            val sc = coords[scrubbedIndex]
            drawLine(
                color = lineColor.copy(alpha = 0.65f),
                start = Offset(sc.x, padTop),
                end = Offset(sc.x, padTop + chartH),
                strokeWidth = 2.dp.toPx()
            )
            drawCircle(color = dotOutline, radius = 7.dp.toPx(), center = sc)
            drawCircle(color = lineColor, radius = 4.5.dp.toPx(), center = sc)
        }
    }
}

@Composable
private fun ChartCardContainer(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.16f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

@Composable
private fun ChartStatCallout(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFeatureSettings = "tnum"
            ),
            color = valueColor
        )
    }
}

@Composable
private fun ScrubReadoutBadge(
    text: String,
    accentColor: Color
) {
    Surface(
        shape = RoundedCornerShape(percent = 50),
        color = accentColor.copy(alpha = 0.18f),
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun DistanceAxisLabels(
    maxDistance: Double,
    unit: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "0.0 $unit",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = String.format(Locale.US, "%.1f %s", maxDistance / 2.0, unit),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = String.format(Locale.US, "%.2f %s", maxDistance, unit),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ChartEmptyState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
