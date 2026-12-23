package com.example.freestride.ui.feed

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.RoutePreviewThumbnail
import com.example.freestride.ui.components.accentColor
import com.example.freestride.ui.components.containerColor
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.ui.components.onContainerColor
import com.example.freestride.ui.theme.GlassSurface
import com.example.freestride.ui.theme.LocalFloatingNavBottomPadding
import com.example.freestride.util.FormatUtils
import com.example.freestride.widget.FreeStrideGlanceWidget
import kotlinx.coroutines.launch

@Composable
fun FeedScreen(
    viewModel: FeedViewModel,
    onActivityClick: (Long) -> Unit,
    onStartRecordingClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(top = 12.dp)
    ) {
        // Header
        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
            Text(
                text = "FreeStride",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.feed_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Sport filter chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                val allSelected = uiState.selectedFilter == null
                val chipScale by animateFloatAsState(
                    targetValue = if (allSelected) 1.04f else 1f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
                    label = "chip_all_scale"
                )
                FilterChip(
                    selected = allSelected,
                    onClick = { viewModel.selectFilter(null) },
                    label = { Text(stringResource(R.string.sport_all)) },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.graphicsLayer { scaleX = chipScale; scaleY = chipScale }
                )
            }
            items(SportType.entries) { sport ->
                val selected = uiState.selectedFilter == sport
                val chipScale by animateFloatAsState(
                    targetValue = if (selected) 1.04f else 1f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = 420f),
                    label = "chip_sport_scale"
                )
                FilterChip(
                    selected = selected,
                    onClick = { viewModel.selectFilter(sport) },
                    label = { Text(sport.localizedName()) },
                    leadingIcon = {
                        Icon(
                            imageVector = sport.icon(),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    shape = CircleShape,
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = sport.containerColor(),
                        selectedLabelColor = sport.onContainerColor(),
                        selectedLeadingIconColor = sport.onContainerColor()
                    ),
                    modifier = Modifier.graphicsLayer { scaleX = chipScale; scaleY = chipScale }
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (!uiState.isLoading && uiState.activities.isEmpty()) {
            FeedEmptyState(
                filtered = uiState.selectedFilter != null,
                onClearFilter = { viewModel.selectFilter(null) },
                onStartRecording = onStartRecordingClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            val navBottomPad = LocalFloatingNavBottomPadding.current
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp + navBottomPad),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                itemsIndexed(uiState.activities, key = { _, it -> it.id }) { index, activity ->
                    val entrance = remember(activity.id) { Animatable(0f) }
                    LaunchedEffect(activity.id) {
                        kotlinx.coroutines.delay((index.coerceAtMost(6) * 60L))
                        entrance.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 300f)
                        )
                    }
                    Box(
                        modifier = Modifier.graphicsLayer {
                            val p = entrance.value
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 24.dp.toPx()
                            val s = 0.97f + p * 0.03f
                            scaleX = s
                            scaleY = s
                        }
                    ) {
                        WorkoutFeedCard(
                            activity = activity,
                            useMiles = uiState.useMiles,
                            onClick = { onActivityClick(activity.id) },
                            onDelete = {
                                viewModel.deleteActivity(activity.id)
                                coroutineScope.launch { FreeStrideGlanceWidget.refreshAll(context) }
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun WorkoutFeedCard(
    activity: ActivityEntity,
    useMiles: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val sport = SportType.fromString(activity.sportType)
    val accent = sport.accentColor()
    var expanded by remember { mutableStateOf(false) }

    GlassSurface(
        shape = RoundedCornerShape(28.dp),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()
            )
    ) {
        Surface(
            onClick = onClick,
            color = androidx.compose.ui.graphics.Color.Transparent,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    color = sport.containerColor(),
                    contentColor = sport.onContainerColor(),
                    shape = CircleShape
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = sport.icon(),
                            contentDescription = sport.localizedName(),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = sport.localizedName(),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = FormatUtils.formatDateTime(activity.startTimeMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Collapse" else "Expand",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activity.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        FeedMetric(
                            label = stringResource(R.string.label_distance),
                            value = FormatUtils.formatDistance(activity.distanceMeters, useMiles)
                        )
                        FeedMetric(
                            label = stringResource(R.string.label_time),
                            value = FormatUtils.formatDuration(activity.durationMillis)
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        FeedMetric(
                            label = stringResource(R.string.label_avg_pace),
                            value = FormatUtils.formatPace(activity.avgPaceSecondsPerKm, useMiles)
                        )
                        FeedMetric(
                            label = stringResource(
                                if (sport.isWinterSport && activity.verticalDropMeters > 0.0) R.string.label_vertical_drop
                                else R.string.label_elev_gain
                            ),
                            value = FormatUtils.formatElevation(
                                if (sport.isWinterSport && activity.verticalDropMeters > 0.0) activity.verticalDropMeters
                                else activity.elevationGainMeters,
                                useMiles
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                RoutePreviewThumbnail(
                    encodedPolyline = activity.encodedPolyline,
                    accentColor = accent,
                    modifier = Modifier.size(104.dp)
                )
            }

            if (expanded) {
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val speedKmh = if (activity.durationMillis > 0L) {
                        (activity.distanceMeters / 1000.0) / (activity.durationMillis / 3_600_000.0)
                    } else 0.0
                    val speedDisplay = FormatUtils.formatSpeed(
                        if (useMiles) speedKmh * 0.621371 else speedKmh,
                        useMiles
                    )
                    Text(
                        text = "${stringResource(R.string.label_avg_speed)}: $speedDisplay",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_delete),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun FeedMetric(label: String, value: String) {
    Column {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun FeedEmptyState(
    filtered: Boolean,
    onClearFilter: () -> Unit,
    onStartRecording: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(72.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Terrain,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(if (filtered) R.string.feed_empty_filtered_title else R.string.feed_empty_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(if (filtered) R.string.feed_empty_filtered_body else R.string.feed_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(20.dp))
                if (filtered) {
                    TextButton(onClick = onClearFilter) {
                        Text(stringResource(R.string.action_show_all_workouts))
                    }
                } else {
                    Button(
                        onClick = onStartRecording,
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_record_workout))
                    }
                }
            }
        }
    }
}
