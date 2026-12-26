package com.example.freestride.ui.planner

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WrongLocation
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.IconToggleButtonColors
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.ui.theme.accentChipColors
import com.example.freestride.ui.theme.glassTint
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.LegKind
import com.example.freestride.util.LoopPlanning
import com.example.freestride.util.RoutePlanning
import com.example.freestride.util.RoutePreferences
import com.example.freestride.util.RouteServices
import com.example.freestride.util.SurfaceMix
import com.example.freestride.util.SurfacePreference
import com.example.freestride.util.SurfaceType
import java.text.NumberFormat
import kotlin.math.abs

private const val FIX_THE_MAP_URL = "https://www.openstreetmap.org/fixthemap"

/** Denser than other Clear panels: the planner's panels carry small text over an arbitrary map. */
@Composable
internal fun readableGlassTint(): Color {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return glassTint(clear = if (isDark) BrandObsidian.copy(alpha = 0.62f) else Color.White.copy(alpha = 0.78f))
}

@Composable
internal fun PlannerPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    LiquidGlassSurface(
        cornerRadius = 28.dp,
        blurRadius = 2.dp,
        depthEffect = true,
        surfaceTint = readableGlassTint(),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** [onStartHere] is null while the position is unknown. */
@Composable
internal fun PlannerCard(
    state: PlannerUiState,
    useMiles: Boolean,
    viewModel: RoutePlannerViewModel,
    scrub: MutableState<Float?>,
    isDrawing: Boolean,
    onDrawingChange: (Boolean) -> Unit,
    onStartHere: (() -> Unit)?,
    onOptions: () -> Unit,
    onLoop: () -> Unit,
    onSave: () -> Unit,
    onFollow: () -> Unit,
    modifier: Modifier = Modifier
) {
    val draft = state.draft
    PlannerPanel(modifier) {
        if (state.hasRoute) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button) { viewModel.setDetailsOpen(!state.detailsOpen) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Metric(R.string.label_distance, FormatUtils.formatDistance(draft.distanceMeters, useMiles), Modifier.weight(1f))
                Metric(R.string.label_elev_gain, state.gainMeters?.let { FormatUtils.formatElevation(it, useMiles) } ?: "–", Modifier.weight(1f))
                Metric(R.string.label_est_time, FormatUtils.formatDuration(state.durationMillis), Modifier.weight(1f))
                Icon(
                    if (state.detailsOpen) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = stringResource(R.string.label_details)
                )
            }
            if (state.detailsOpen) {
                Column(
                    modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) { RouteDetails(state, useMiles, viewModel, scrub) }
            }
        } else if (!isDrawing && state.loopSearch == null) {
            Text(stringResource(R.string.route_tap_hint), style = MaterialTheme.typography.bodyMedium)
            if (draft.waypoints.isEmpty()) {
                OutlinedButton(onClick = { onStartHere?.invoke() }, enabled = onStartHere != null, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(R.string.action_start_from_location))
                }
            }
            OutlinedButton(onClick = onLoop, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.Loop, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                Text(stringResource(R.string.action_create_loop))
            }
            Text(
                stringResource(R.string.route_privacy_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ServiceCredits()
        }
        LoopResults(state, useMiles, viewModel)
        if (isDrawing) Text(stringResource(R.string.route_draw_hint), style = MaterialTheme.typography.bodyMedium)

        if (draft.has(LegKind.NO_PATH)) Notice(R.string.route_no_path_notice, Icons.Rounded.WrongLocation)
        if (draft.has(LegKind.TOO_FAR)) Notice(R.string.route_too_far_notice, Icons.Rounded.WrongLocation)
        if (draft.has(LegKind.UNAVAILABLE)) Notice(R.string.route_unavailable_notice, Icons.Rounded.CloudOff, viewModel::retryRouting)
        if (draft.has(LegKind.OFFLINE)) Notice(R.string.route_straight_notice, Icons.Rounded.CloudOff, viewModel::retryRouting)
        if (draft.legs.any { it.kind.isStraight }) Notice(R.string.route_straight_legend, Icons.Rounded.MoreHoriz)

        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = viewModel::undo, enabled = state.undoStack.isNotEmpty()) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = stringResource(R.string.action_undo))
            }
            IconButton(onClick = viewModel::clear, enabled = draft.waypoints.isNotEmpty()) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = stringResource(R.string.action_clear))
            }
            IconToggleButton(checked = isDrawing, onCheckedChange = onDrawingChange, colors = toggleColors()) {
                Icon(Icons.Rounded.Gesture, contentDescription = stringResource(R.string.action_draw_route))
            }
            IconToggleButton(
                checked = !state.snapToPaths || draft.preferences != RoutePreferences(),
                onCheckedChange = { onOptions() },
                colors = toggleColors()
            ) {
                Icon(Icons.Rounded.Tune, contentDescription = stringResource(R.string.label_route_options))
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (draft.isRouting) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            }
            ShapeMenu(state, viewModel, onLoop)
        }

        if (state.hasRoute) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onSave,
                    enabled = state.hasUnsavedChanges && draft.isComplete,
                    modifier = Modifier.weight(1f).height(48.dp)
                ) { Text(stringResource(R.string.action_save), maxLines = 1) }
                Button(
                    onClick = onFollow,
                    enabled = draft.isComplete,
                    modifier = Modifier.weight(1.4f).height(48.dp)
                ) {
                    Text(stringResource(R.string.action_follow_route), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Why part of the route is missing or straight. */
@Composable
private fun Notice(@StringRes text: Int, icon: ImageVector, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(stringResource(text), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun toggleColors() = IconToggleButtonColors(
    containerColor = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
    disabledContainerColor = Color.Transparent,
    disabledContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
    checkedContainerColor = MaterialTheme.colorScheme.primary,
    checkedContentColor = MaterialTheme.colorScheme.onPrimary
)

@Composable
private fun ShapeMenu(state: PlannerUiState, viewModel: RoutePlannerViewModel, onLoop: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = stringResource(R.string.action_more))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, shape = RoundedCornerShape(20.dp)) {
            @Composable
            fun item(@StringRes label: Int, icon: ImageVector, enabled: Boolean = true, action: () -> Unit) = DropdownMenuItem(
                text = { Text(stringResource(label)) },
                leadingIcon = { Icon(icon, contentDescription = null) },
                enabled = enabled,
                onClick = {
                    expanded = false
                    action()
                }
            )
            val isOpenRoute = state.hasRoute && !state.draft.isLoop
            item(R.string.action_create_loop, Icons.Rounded.Loop, action = onLoop)
            item(R.string.action_loop_back, Icons.AutoMirrored.Rounded.KeyboardReturn, isOpenRoute, viewModel::loopBack)
            item(R.string.action_out_and_back, Icons.Rounded.SyncAlt, isOpenRoute, viewModel::outAndBack)
            item(R.string.action_reverse_route, Icons.Rounded.SwapVert, state.hasRoute, viewModel::reverse)
        }
    }
}

@Composable
private fun RouteDetails(state: PlannerUiState, useMiles: Boolean, viewModel: RoutePlannerViewModel, scrub: MutableState<Float?>) {
    state.lossMeters?.let { Metric(R.string.label_elev_loss, FormatUtils.formatElevation(it, useMiles)) }
    if (state.currentElevations.size >= 2) ElevationChart(state.currentElevations, state.draft.distanceMeters, useMiles, scrub)
    state.currentSurfaceMix?.let { SurfaceBreakdown(it, state.draft.distanceMeters) }
    if (state.draft.loop == null && state.currentAlternatives.isNotEmpty()) {
        Column {
            Text(
                stringResource(R.string.label_alternatives),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AlternativeChips(state, useMiles, viewModel)
        }
    }
    ServiceCredits()
}

/** The progress of a loop search, the loops found so far, and how far the best one is off. */
@Composable
private fun LoopResults(state: PlannerUiState, useMiles: Boolean, viewModel: RoutePlannerViewModel) {
    val search = state.loopSearch
    if (search?.isRunning == true) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            Text(
                stringResource(R.string.loop_searching, search.tried, LoopPlanning.LOOP_COUNT),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = viewModel::stopLoopSearch) { Text(stringResource(R.string.action_cancel)) }
        }
    }
    search?.failure?.let {
        Text(
            stringResource(it),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.fillMaxWidth().clickable(onClick = viewModel::retryLoops).padding(vertical = 10.dp)
        )
    }
    val target = state.draft.loop ?: return
    val loops = state.currentAlternatives.ifEmpty { return }
    AlternativeChips(state, useMiles, viewModel)
    if (search != null) return
    val best = loops.first()
    val climb = best.climb?.gainMeters
    val misses = listOfNotNull(
        target.climbMeters?.takeIf { climb != null && abs(climb - it) > (it * 0.2).coerceAtLeast(20.0) }
            ?.let { "+${FormatUtils.formatElevation(climb!!, useMiles)}" to "+${FormatUtils.formatElevation(it, useMiles)}" },
        target.distanceMeters.takeIf { abs(best.distanceMeters / it - 1.0) > LoopPlanning.DISTANCE_TOLERANCE }
            ?.let { FormatUtils.formatDistance(best.distanceMeters, useMiles) to FormatUtils.formatDistance(it, useMiles) }
    )
    misses.forEach { (found, wanted) ->
        Text(
            stringResource(R.string.loop_closest, found, wanted),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun AlternativeChips(state: PlannerUiState, useMiles: Boolean, viewModel: RoutePlannerViewModel) {
    val percent = remember { NumberFormat.getPercentInstance() }
    val surface = state.draft.preferences.surface
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        state.currentAlternatives.forEach { way ->
            FilterChip(
                selected = way.legs == state.draft.legs,
                onClick = { viewModel.chooseAlternative(way) },
                label = {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        Text(
                            listOfNotNull(
                                FormatUtils.formatDistance(way.distanceMeters, useMiles),
                                way.climb?.let {
                                    "+${FormatUtils.formatElevation(it.gainMeters, useMiles)} \u2212${FormatUtils.formatElevation(it.lossMeters, useMiles)}"
                                }
                            ).joinToString(" · "),
                            style = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr) // keeps numbers with their units
                        )
                        val meters = surface.type?.let { type -> way.mix?.let { it.meters[type] ?: 0.0 } }
                        if (meters != null) {
                            Text(
                                "${stringResource(surface.label(state.draft.sport))} ${percent.format(meters / way.distanceMeters)}",
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                },
                shape = RoundedCornerShape(18.dp),
                colors = accentChipColors()
            )
        }
    }
}

@StringRes
private fun SurfacePreference.label(sport: SportType): Int = when (this) {
    SurfacePreference.MIXED -> R.string.surface_mixed
    SurfacePreference.PAVED_ROAD -> R.string.surface_paved_road
    SurfacePreference.PAVED_PATH -> R.string.surface_paved_path
    // On foot the server only knows kinds of ways, not their surface
    SurfacePreference.UNPAVED -> if (sport == SportType.RIDE) R.string.surface_unpaved else R.string.surface_paths_trails
    SurfacePreference.GRAVEL -> R.string.surface_gravel
    SurfacePreference.TRAIL -> R.string.surface_trail
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SurfaceChoice(sport: SportType, isLoop: Boolean, preferences: RoutePreferences, onChange: (RoutePreferences) -> Unit) {
    Text(stringResource(R.string.label_surface), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        RouteServices.surfaceChoices(sport, isLoop).forEach { surface ->
            FilterChip(
                selected = preferences.surface == surface,
                onClick = { onChange(preferences.copy(surface = surface)) },
                label = { Text(stringResource(surface.label(sport))) },
                shape = CircleShape,
                colors = accentChipColors()
            )
        }
    }
    if (sport == SportType.RIDE && preferences.surface == SurfacePreference.PAVED_ROAD) {
        Text(
            stringResource(R.string.route_busy_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    // Only offered where it changes the path
    if (RouteServices.canAvoidBusyRoads(sport, preferences.surface)) {
        OptionSwitch(R.string.label_avoid_busy_roads, preferences.avoidBusyRoads) { onChange(preferences.copy(avoidBusyRoads = it)) }
    }
}

@Composable
private fun ServiceCredits() {
    val uriHandler = LocalUriHandler.current
    Text(
        text = stringResource(R.string.route_service_credits),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clickable { runCatching { uriHandler.openUri(FIX_THE_MAP_URL) } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SurfaceBreakdown(mix: SurfaceMix, totalMeters: Double) {
    val known = mix.meters.values.sum()
    if (known <= 0.0 || totalMeters <= 0.0) return
    val percent = remember { NumberFormat.getPercentInstance() }
    val accent = MaterialTheme.colorScheme.primary
    val parts = listOf(
        Triple(R.string.surface_paved_road, mix.meters[SurfaceType.PAVED_ROAD], accent),
        Triple(R.string.surface_paved_path, mix.meters[SurfaceType.PAVED_PATH], accent.copy(alpha = 0.45f)),
        Triple(R.string.surface_gravel, mix.meters[SurfaceType.GRAVEL], GravelSand),
        Triple(R.string.surface_trail, mix.meters[SurfaceType.TRAIL], TrailTeal),
        // Ferries, and drawn, imported and straight parts
        Triple(R.string.surface_unknown, totalMeters - known, MaterialTheme.colorScheme.outline)
    ).map { (label, meters, color) -> Triple(label, (meters ?: 0.0) / totalMeters, color) }.filter { it.second >= 0.005 }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth().height(10.dp).clip(CircleShape), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            parts.forEach { (_, share, color) -> Box(Modifier.weight(share.toFloat()).fillMaxHeight().background(color)) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            parts.forEach { (label, share, color) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(8.dp).background(color, CircleShape))
                    Text("${stringResource(label)} ${percent.format(share)}", style = MaterialTheme.typography.labelMedium)
                }
            }
            Text(
                "${stringResource(R.string.label_busy_roads)} ${percent.format(mix.busyMeters / totalMeters)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            stringResource(R.string.surface_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private val GravelSand = Color(0xFFD9A441)
private val TrailTeal = Color(0xFF2E9E83)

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

/** Drag along it to see that spot on the map; [scrub] is the share of the way, or null. */
@Composable
private fun ElevationChart(elevations: List<Double>, distanceMeters: Double, useMiles: Boolean, scrub: MutableState<Float?>) {
    val line = MaterialTheme.colorScheme.primary
    val marker = MaterialTheme.colorScheme.onSurface
    val low = elevations.min()
    val high = elevations.max()
    val range = "${FormatUtils.formatElevation(low, useMiles)} – ${FormatUtils.formatElevation(high, useMiles)}"
    val description = "${stringResource(R.string.label_elevation_profile)}: $range"
    val at = scrub.value
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = if (at == null) range else {
                "${FormatUtils.formatDistance(distanceMeters * at, useMiles)} · " +
                    FormatUtils.formatElevation(RoutePlanning.elevationAt(elevations, at.toDouble()), useMiles)
            },
            style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Ltr)
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .semantics { contentDescription = description }
                .pointerInput(Unit) {
                    fun move(x: Float) {
                        scrub.value = (x / size.width).coerceIn(0f, 1f)
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { move(it.x) },
                        onDragEnd = { scrub.value = null },
                        onDragCancel = { scrub.value = null }
                    ) { change, _ ->
                        change.consume()
                        move(change.position.x)
                    }
                }
        ) {
            // At least 20 m of scale, so flat ground looks flat
            val span = (high - low).coerceAtLeast(20.0)
            fun y(value: Double) = size.height * (0.95f - 0.9f * ((value - low) / span).toFloat())
            val path = Path()
            elevations.forEachIndexed { i, value ->
                val x = size.width * i / elevations.lastIndex
                if (i == 0) path.moveTo(x, y(value)) else path.lineTo(x, y(value))
            }
            drawPath(path, line, style = Stroke(width = 2.5.dp.toPx(), join = StrokeJoin.Round))
            path.lineTo(size.width, size.height)
            path.lineTo(0f, size.height)
            path.close()
            drawPath(path, line.copy(alpha = 0.22f))
            if (at != null) {
                val x = size.width * at
                drawLine(marker, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5.dp.toPx())
                drawCircle(marker, radius = 4.dp.toPx(), center = Offset(x, y(RoutePlanning.elevationAt(elevations, at.toDouble()))))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RouteOptionsSheet(state: PlannerUiState, viewModel: RoutePlannerViewModel, onDismiss: () -> Unit) {
    val preferences = state.draft.preferences
    // Without a half-open stop, Back always closes it, even just after a switch changed its height
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.label_route_options), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            OptionSwitch(R.string.label_snap_to_paths, state.snapToPaths) { viewModel.toggleSnap() }
            if (state.snapToPaths) {
                SurfaceChoice(state.draft.sport, state.draft.loop != null, preferences, viewModel::setPreferences)
                Text(
                    stringResource(R.string.route_options_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OptionSwitch(@StringRes label: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null)
    }
}
