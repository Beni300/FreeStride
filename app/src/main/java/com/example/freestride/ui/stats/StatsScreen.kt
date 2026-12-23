package com.example.freestride.ui.stats

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.data.model.DayDistanceBar
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.containerColor
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.ui.components.onContainerColor
import com.example.freestride.ui.theme.BrandVoltLime
import com.example.freestride.ui.theme.GlassSurface
import com.example.freestride.ui.theme.LocalFloatingNavBottomPadding
import com.example.freestride.util.FormatUtils
import kotlinx.coroutines.launch

@Composable
fun StatsScreen(
    viewModel: StatsViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val navBottomPad = LocalFloatingNavBottomPadding.current
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp + navBottomPad),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                Text(
                    text = stringResource(R.string.nav_stats),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.stats_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = uiState.selectedFilter == null,
                        onClick = { viewModel.selectFilter(null) },
                        label = { Text(stringResource(R.string.sport_all)) },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
                items(SportType.entries) { sport ->
                    FilterChip(
                        selected = uiState.selectedFilter == sport,
                        onClick = { viewModel.selectFilter(sport) },
                        label = { Text(sport.localizedName()) },
                        leadingIcon = {
                            Icon(sport.icon(), contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = sport.containerColor(),
                            selectedLabelColor = sport.onContainerColor(),
                            selectedLeadingIconColor = sport.onContainerColor()
                        )
                    )
                }
            }
        }

        // Weekly Goals & Streak Card
        item {
            WeeklyGoalProgressCard(
                weeklyDistanceMeters = uiState.weeklyDistanceMeters,
                weeklyDistanceGoalMeters = uiState.weeklyDistanceGoalMeters,
                weeklyVerticalMeters = uiState.weeklyVerticalMeters,
                weeklyVerticalGoalMeters = uiState.weeklyVerticalGoalMeters,
                streakDays = uiState.currentDayStreak,
                useMiles = uiState.useMiles,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Weekly Distance Canvas Bar Chart
        item {
            WeeklyDistanceChartCard(
                bars = uiState.weeklyBars,
                weeklyDistanceMeters = uiState.weeklyDistanceMeters,
                useMiles = uiState.useMiles,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // Totals Grid
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_all_time_totals),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatTile(
                        label = stringResource(R.string.label_total_distance),
                        value = FormatUtils.formatDistanceCompact(uiState.totalDistanceMeters, uiState.useMiles),
                        unit = FormatUtils.distanceUnit(uiState.useMiles),
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = stringResource(R.string.label_total_time),
                        value = FormatUtils.formatDuration(uiState.totalDurationMillis),
                        unit = "",
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatTile(
                        label = stringResource(R.string.label_workouts),
                        value = "${uiState.totalWorkouts}",
                        unit = stringResource(R.string.label_sessions),
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = stringResource(R.string.label_elev_gain),
                        value = FormatUtils.formatElevation(uiState.totalElevationGainMeters, uiState.useMiles)
                            .substringBefore(" "),
                        unit = FormatUtils.elevationUnit(uiState.useMiles),
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Personal Records
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.label_personal_records),
                        style = MaterialTheme.typography.titleLarge
                    )
                }

                val prs = uiState.personalRecords
                RecordCard(
                    icon = Icons.AutoMirrored.Rounded.DirectionsRun,
                    label = stringResource(R.string.pr_longest_run),
                    value = if (prs.longestRunMeters > 0.0) {
                        FormatUtils.formatDistance(prs.longestRunMeters, uiState.useMiles)
                    } else "—",
                    subtitle = prs.longestRunTitle ?: stringResource(R.string.pr_empty_run)
                )
                RecordCard(
                    icon = Icons.AutoMirrored.Rounded.DirectionsBike,
                    label = stringResource(R.string.pr_longest_ride),
                    value = if (prs.longestRideMeters > 0.0) {
                        FormatUtils.formatDistance(prs.longestRideMeters, uiState.useMiles)
                    } else "—",
                    subtitle = prs.longestRideTitle ?: stringResource(R.string.pr_empty_ride)
                )
                RecordCard(
                    icon = Icons.Rounded.Bolt,
                    label = stringResource(R.string.pr_fastest_pace),
                    value = prs.fastestPaceSecPerKm?.let {
                        FormatUtils.formatPace(it, uiState.useMiles)
                    } ?: "—",
                    subtitle = prs.fastestPaceTitle ?: stringResource(R.string.pr_empty_pace)
                )
                RecordCard(
                    icon = Icons.Rounded.Terrain,
                    label = stringResource(R.string.pr_biggest_climb),
                    value = if (prs.biggestClimbMeters > 0.0) {
                        FormatUtils.formatElevation(prs.biggestClimbMeters, uiState.useMiles)
                    } else "—",
                    subtitle = prs.biggestClimbTitle ?: stringResource(R.string.pr_empty_climb)
                )
                RecordCardDrawable(
                    iconRes = R.drawable.ic_sport_run,
                    label = stringResource(R.string.pr_fastest_1k),
                    value = prs.fastest1kSeconds?.let { FormatUtils.formatDuration((it * 1000).toLong()) } ?: "—",
                    subtitle = prs.fastest1kTitle ?: stringResource(R.string.pr_empty_run)
                )
                RecordCardDrawable(
                    iconRes = R.drawable.ic_sport_run,
                    label = stringResource(R.string.pr_fastest_5k),
                    value = prs.fastest5kSeconds?.let { FormatUtils.formatDuration((it * 1000).toLong()) } ?: "—",
                    subtitle = prs.fastest5kTitle ?: stringResource(R.string.pr_empty_run)
                )
                RecordCardDrawable(
                    iconRes = R.drawable.ic_sport_run,
                    label = stringResource(R.string.pr_fastest_10k),
                    value = prs.fastest10kSeconds?.let { FormatUtils.formatDuration((it * 1000).toLong()) } ?: "—",
                    subtitle = prs.fastest10kTitle ?: stringResource(R.string.pr_empty_run)
                )
                RecordCardDrawable(
                    iconRes = R.drawable.ic_metric_vert_drop,
                    label = stringResource(R.string.pr_max_ski_vert),
                    value = if (prs.biggestSkiVerticalMeters > 0.0) {
                        FormatUtils.formatElevation(prs.biggestSkiVerticalMeters, uiState.useMiles)
                    } else "—",
                    subtitle = prs.biggestSkiVerticalTitle ?: stringResource(R.string.pr_empty_ski)
                )
                val speedFactor = if (uiState.useMiles) 2.236936 else 3.6
                RecordCardDrawable(
                    iconRes = R.drawable.ic_sport_ski,
                    label = stringResource(R.string.pr_max_downhill_speed),
                    value = if (prs.maxDownhillSpeedMps > 0.0) {
                        FormatUtils.formatSpeed(prs.maxDownhillSpeedMps * speedFactor, uiState.useMiles)
                    } else "—",
                    subtitle = prs.maxDownhillSpeedTitle ?: stringResource(R.string.pr_empty_ski)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WeeklyDistanceChartCard(
    bars: List<DayDistanceBar>,
    weeklyDistanceMeters: Double,
    useMiles: Boolean,
    modifier: Modifier = Modifier
) {
    val barCount = bars.size.coerceAtLeast(7)
    val animatables = remember(barCount) { List(barCount) { Animatable(0f) } }
    var selectedIndex by remember { mutableIntStateOf(bars.lastIndex.coerceAtLeast(0)) }

    val maxDist = remember(bars) {
        (bars.maxOfOrNull { it.distanceMeters } ?: 0.0).coerceAtLeast(1000.0)
    }

    val spatialSpec = MaterialTheme.motionScheme.slowSpatialSpec<Float>()

    LaunchedEffect(bars, maxDist) {
        bars.forEachIndexed { index, bar ->
            val target = (bar.distanceMeters / maxDist).toFloat().coerceIn(0f, 1f)
            launch {
                animatables[index].animateTo(
                    targetValue = target,
                    animationSpec = spatialSpec
                )
            }
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val inactiveBarColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val emptyBarColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    val selectedBar = bars.getOrNull(selectedIndex)

    GlassSurface(
        shape = RoundedCornerShape(30.dp),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.label_last_7_days),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = FormatUtils.formatDistance(weeklyDistanceMeters, useMiles),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (selectedBar != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ) {
                        Text(
                            text = "${selectedBar.dayLabel}: ${FormatUtils.formatDistance(selectedBar.distanceMeters, useMiles)}",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .pointerInput(bars.size) {
                        detectTapGestures { offset ->
                            if (bars.isNotEmpty()) {
                                val slotWidth = size.width / bars.size.toFloat()
                                val tapped = (offset.x / slotWidth).toInt().coerceIn(0, bars.lastIndex)
                                selectedIndex = tapped
                            }
                        }
                    }
            ) {
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                // Horizontal reference lines
                listOf(0.0f, 0.5f, 1.0f).forEach { fraction ->
                    val y = size.height * (1f - fraction)
                    drawLine(
                        color = gridColor,
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 2f,
                        pathEffect = if (fraction == 0f) null else dashEffect
                    )
                }

                if (bars.isNotEmpty()) {
                    val slotWidth = size.width / bars.size.toFloat()
                    val barWidth = (slotWidth * 0.56f).coerceAtMost(38.dp.toPx())
                    val cornerRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())

                    bars.forEachIndexed { index, bar ->
                        val ratio = animatables[index].value
                        val minTrackH = 10.dp.toPx()
                        val maxH = size.height - 6.dp.toPx()
                        val barH = if (bar.distanceMeters > 0.0) {
                            (maxH * ratio).coerceAtLeast(16.dp.toPx())
                        } else {
                            minTrackH
                        }
                        val left = index * slotWidth + (slotWidth - barWidth) / 2f
                        val top = size.height - barH

                        drawRoundRect(
                            color = when {
                                bar.distanceMeters <= 0.0 -> emptyBarColor
                                index == selectedIndex -> primaryColor
                                else -> inactiveBarColor
                            },
                            topLeft = Offset(left, top),
                            size = Size(barWidth, barH),
                            cornerRadius = cornerRadius
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(modifier = Modifier.fillMaxWidth()) {
                bars.forEachIndexed { index, bar ->
                    val isSelected = index == selectedIndex
                    Text(
                        text = bar.dayLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier
                            .weight(1f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun WeeklyGoalProgressCard(
    weeklyDistanceMeters: Double,
    weeklyDistanceGoalMeters: Double,
    weeklyVerticalMeters: Double,
    weeklyVerticalGoalMeters: Double,
    streakDays: Int,
    useMiles: Boolean,
    modifier: Modifier = Modifier
) {
    val distFraction = (weeklyDistanceMeters / weeklyDistanceGoalMeters.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    val vertFraction = (weeklyVerticalMeters / weeklyVerticalGoalMeters.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    val ringTrack = MaterialTheme.colorScheme.surfaceContainerHighest
    val primary = MaterialTheme.colorScheme.primary
    val accent = BrandVoltLime

    GlassSurface(
        shape = RoundedCornerShape(28.dp),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
        highlightAccent = streakDays > 0,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier.size(84.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeOuter = 10.dp.toPx()
                    val strokeInner = 7.dp.toPx()
                    drawArc(
                        color = ringTrack,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeOuter)
                    )
                    drawArc(
                        color = primary,
                        startAngle = -90f,
                        sweepAngle = 360f * distFraction,
                        useCenter = false,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = strokeOuter,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    )
                    val inset = strokeOuter + 5.dp.toPx()
                    drawArc(
                        color = ringTrack,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2, size.height - inset * 2),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokeInner)
                    )
                    drawArc(
                        color = accent,
                        startAngle = -90f,
                        sweepAngle = 360f * vertFraction,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2, size.height - inset * 2),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(
                            width = strokeInner,
                            cap = androidx.compose.ui.graphics.StrokeCap.Round
                        )
                    )
                }
                Text(
                    text = "${(distFraction * 100).toInt()}%",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Black,
                        fontFeatureSettings = "tnum"
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = stringResource(R.string.label_weekly_goals),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${FormatUtils.formatDistance(weeklyDistanceMeters, useMiles)} / ${FormatUtils.formatDistance(weeklyDistanceGoalMeters, useMiles)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${FormatUtils.formatElevation(weeklyVerticalMeters, useMiles)} / ${FormatUtils.formatElevation(weeklyVerticalGoalMeters, useMiles)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.days_streak, streakDays, streakDays),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StatTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        shape = RoundedCornerShape(24.dp),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(
                text = label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (unit.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = unit,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecordCardDrawable(
    @androidx.annotation.DrawableRes iconRes: Int,
    label: String,
    value: String,
    subtitle: String
) {
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = null,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Black,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun RecordCard(
    icon: ImageVector,
    label: String,
    value: String,
    subtitle: String
) {
    GlassSurface(
        shape = RoundedCornerShape(22.dp),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Black,
                    fontFeatureSettings = "tnum"
                ),
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}
