package com.example.freestride.ui.planner

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.ui.components.MapAttributionBadge
import com.example.freestride.ui.components.MapLayerSwitcherButton
import com.example.freestride.ui.components.OsmMapView
import com.example.freestride.ui.components.SegmentedOption
import com.example.freestride.ui.components.SymmetricalSegmentedPill
import com.example.freestride.ui.components.TopStatusBannerHost
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.accentChipColors
import com.example.freestride.ui.theme.glassTint
import com.example.freestride.util.FormatUtils
import kotlinx.coroutines.launch

private const val FIX_THE_MAP_URL = "https://www.openstreetmap.org/fixthemap"

@Composable
fun RoutePlannerScreen(viewModel: RoutePlannerViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val location by viewModel.currentLocation.collectAsStateWithLifecycle()
    val savedRoutes by viewModel.savedRoutes.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val draft = state.draft

    var recenterTrigger by remember { mutableIntStateOf(0) }
    var showRoutes by rememberSaveable { mutableStateOf(false) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }
    val suggestedName = draft.name.ifBlank {
        "${draft.sport.localizedName()} ${FormatUtils.formatDistance(draft.distanceMeters, prefs.useMiles)}"
    }
    val leave = { if (state.hasUnsavedChanges) showLeaveDialog = true else onBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { showLeaveDialog = true }

    Box(modifier = Modifier.fillMaxSize()) {
        OsmMapView(
            routePoints = emptyList(),
            targetRoutePoints = draft.points,
            waypoints = draft.waypoints,
            currentLocation = location,
            mapLayer = prefs.mapLayer,
            recenterTrigger = recenterTrigger,
            fitTargetTrigger = state.fitTrigger,
            onMapTap = { lat, lon -> viewModel.addWaypoint(lat to lon) },
            onWaypointMoved = { index, lat, lon -> viewModel.moveWaypoint(index, lat to lon) },
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MapButton(Icons.AutoMirrored.Rounded.ArrowBack, R.string.action_back, leave)
                Spacer(modifier = Modifier.weight(1f))
                MapButton(Icons.Rounded.Bookmarks, R.string.label_saved_routes) { showRoutes = true }
                MapLayerSwitcherButton(selectedLayer = prefs.mapLayer, onLayerSelected = viewModel::setMapLayer)
                MapButton(Icons.Rounded.MyLocation, null) { recenterTrigger++ }
            }
            SymmetricalSegmentedPill(
                options = RoutePlannerViewModel.PLANNER_SPORTS.map { SegmentedOption(it, it.localizedName(), it.icon()) },
                selectedValue = draft.sport,
                onOptionSelected = viewModel::setSport,
                shadowElevation = 4.dp
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapAttributionBadge(mapLayer = prefs.mapLayer, modifier = Modifier.align(Alignment.End))
            PlannerCard(
                state = state,
                useMiles = prefs.useMiles,
                viewModel = viewModel,
                onSave = { showSaveDialog = true },
                onFollow = {
                    scope.launch {
                        // Saved first, so a followed route is never lost when the guide is switched off
                        val route = if (state.hasUnsavedChanges) viewModel.save(suggestedName) else draft
                        viewModel.follow(route.points, route.sport)
                        onBack()
                    }
                }
            )
        }

        TopStatusBannerHost(
            message = error?.let { stringResource(it) },
            onDismiss = viewModel::clearError,
            isError = true,
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }

    if (showRoutes) {
        SavedRoutesSheet(
            routes = savedRoutes,
            useMiles = prefs.useMiles,
            viewModel = viewModel,
            onDismiss = { showRoutes = false },
            onFollowed = onBack
        )
    }
    if (showSaveDialog) {
        var name by rememberSaveable { mutableStateOf(suggestedName) }
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text(stringResource(R.string.label_route_name)) },
            text = {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        showSaveDialog = false
                        scope.launch {
                            viewModel.save(name)
                            showRoutes = true // shows the stored route, with share and export at hand
                        }
                    }
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }
    if (showLeaveDialog) {
        AlertDialog(
            onDismissRequest = { showLeaveDialog = false },
            title = { Text(suggestedName) },
            confirmButton = {
                TextButton(
                    enabled = !draft.isRouting,
                    onClick = {
                        showLeaveDialog = false
                        scope.launch {
                            viewModel.save(suggestedName)
                            onBack()
                        }
                    }
                ) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showLeaveDialog = false
                        onBack()
                    }
                ) { Text(stringResource(R.string.action_discard)) }
            }
        )
    }
}

@Composable
private fun MapButton(icon: ImageVector, @StringRes labelRes: Int?, onClick: () -> Unit) {
    LiquidGlassSurface(
        cornerRadius = 22.dp,
        blurRadius = 1.2.dp,
        refractionHeight = 14.dp,
        refractionStrength = 18.dp,
        modifier = Modifier
            .size(44.dp)
            .clickable(onClick = onClick)
    ) {
        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = labelRes?.let { stringResource(it) }, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PlannerCard(
    state: PlannerUiState,
    useMiles: Boolean,
    viewModel: RoutePlannerViewModel,
    onSave: () -> Unit,
    onFollow: () -> Unit
) {
    val draft = state.draft
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val uriHandler = LocalUriHandler.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LiquidGlassSurface(
        cornerRadius = 28.dp,
        blurRadius = 2.dp,
        depthEffect = true,
        // Denser than other Clear panels: this one carries small text over an arbitrary map
        surfaceTint = glassTint(clear = if (isDark) BrandObsidian.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.78f)),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.hasRoute) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Metric(R.string.label_distance, FormatUtils.formatDistance(draft.distanceMeters, useMiles), Modifier.weight(1f))
                    Metric(
                        R.string.label_elev_gain,
                        state.gainMeters?.let { FormatUtils.formatElevation(it, useMiles) } ?: "–",
                        Modifier.weight(1f)
                    )
                    Metric(R.string.label_est_time, FormatUtils.formatDuration(state.durationMillis), Modifier.weight(1f))
                }
                if (state.currentElevations.size >= 2) ElevationSparkline(state.currentElevations, useMiles)
            } else {
                Text(stringResource(R.string.route_tap_hint), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(R.string.route_privacy_note), style = MaterialTheme.typography.bodySmall, color = muted)
            }

            if (draft.hasOfflineLegs) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = viewModel::retryRouting)
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.CloudOff, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.route_straight_notice), style = MaterialTheme.typography.bodySmall)
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = viewModel::undo, enabled = state.undoStack.isNotEmpty()) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.action_undo))
                }
                IconButton(onClick = viewModel::clear, enabled = draft.waypoints.isNotEmpty()) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = stringResource(R.string.action_clear))
                }
                IconButton(onClick = viewModel::loopBack, enabled = state.hasRoute && !draft.isLoop) {
                    Icon(Icons.Rounded.Loop, contentDescription = stringResource(R.string.action_loop_back))
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (draft.isRouting) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                }
                FilterChip(
                    selected = state.snapToPaths,
                    onClick = viewModel::toggleSnap,
                    label = { Text(stringResource(R.string.label_snap_to_paths), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    shape = CircleShape,
                    colors = accentChipColors(),
                    modifier = Modifier.widthIn(max = 180.dp)
                )
            }

            if (state.hasRoute) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onSave,
                        enabled = state.hasUnsavedChanges && !draft.isRouting,
                        modifier = Modifier.weight(1f).height(48.dp)
                    ) { Text(stringResource(R.string.action_save), maxLines = 1) }
                    Button(
                        onClick = onFollow,
                        enabled = !draft.isRouting,
                        modifier = Modifier.weight(1.4f).height(48.dp)
                    ) {
                        Text(stringResource(R.string.action_follow_route), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            Text(
                text = stringResource(R.string.route_service_credits),
                style = MaterialTheme.typography.labelSmall,
                color = muted,
                modifier = Modifier.clickable { runCatching { uriHandler.openUri(FIX_THE_MAP_URL) } }
            )
        }
    }
}

@Composable
private fun Metric(@StringRes labelRes: Int, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun ElevationSparkline(elevations: List<Double>, useMiles: Boolean) {
    val line = MaterialTheme.colorScheme.primary
    val low = elevations.min()
    val high = elevations.max()
    val range = "${FormatUtils.formatElevation(low, useMiles)} – ${FormatUtils.formatElevation(high, useMiles)}"
    val description = "${stringResource(R.string.label_elevation_profile)}: $range"
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .semantics { contentDescription = description }
        ) {
            // At least 20 m of scale, so flat ground looks flat
            val span = (high - low).coerceAtLeast(20.0)
            val path = Path()
            elevations.forEachIndexed { i, value ->
                val x = size.width * i / elevations.lastIndex
                val y = size.height * (0.95f - 0.9f * ((value - low) / span).toFloat())
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round))
            path.lineTo(size.width, size.height)
            path.lineTo(0f, size.height)
            path.close()
            drawPath(path, line.copy(alpha = 0.22f))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(FormatUtils.formatElevation(high, useMiles), style = MaterialTheme.typography.labelSmall)
            Text(FormatUtils.formatElevation(low, useMiles), style = MaterialTheme.typography.labelSmall)
        }
    }
}
