package com.example.freestride.ui.planner

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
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
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.LatLon
import com.example.freestride.util.Place
import com.example.freestride.util.RoutePlanning
import kotlinx.coroutines.launch

@Composable
fun RoutePlannerScreen(viewModel: RoutePlannerViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val location by viewModel.currentLocation.collectAsStateWithLifecycle()
    val savedRoutes by viewModel.savedRoutes.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val draft = state.draft

    var recenterTrigger by remember { mutableIntStateOf(0) }
    var showRoutes by rememberSaveable { mutableStateOf(false) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var showLeaveDialog by rememberSaveable { mutableStateOf(false) }
    var showOptions by rememberSaveable { mutableStateOf(false) }
    var isSearching by rememberSaveable { mutableStateOf(false) }
    var isDrawing by rememberSaveable { mutableStateOf(false) }
    var isLooping by rememberSaveable { mutableStateOf(false) }
    var place by remember { mutableStateOf<Place?>(null) }
    var selectedPoint by remember { mutableStateOf<Int?>(null) }
    val scrub = remember { mutableStateOf<Float?>(null) } // finger on the elevation profile, 0 to 1
    val covered = remember { intArrayOf(0, 0) } // height of the panels at the top and bottom
    val mapCenter = remember { arrayOfNulls<LatLon>(1) }
    val language = LocalConfiguration.current.locales[0].language
    val focusManager = LocalFocusManager.current
    val searchText = rememberTextFieldState()
    val closeSearch = {
        focusManager.clearFocus()
        isSearching = false
        searchText.clearText()
    }
    LaunchedEffect(language) {
        snapshotFlow { searchText.text.toString() }.collect { viewModel.search(it, mapCenter[0] ?: viewModel.currentLocation.value, language) }
    }
    val suggestedName = draft.name.ifBlank {
        "${draft.sport.localizedName()} ${FormatUtils.formatDistance(draft.distanceMeters, prefs.useMiles)}"
    }
    val leave = { if (state.hasUnsavedChanges) showLeaveDialog = true else onBack() }
    BackHandler(enabled = state.hasUnsavedChanges) { showLeaveDialog = true }
    BackHandler(enabled = isDrawing) { isDrawing = false }
    BackHandler(enabled = isLooping) { isLooping = false }
    BackHandler(enabled = place != null || selectedPoint != null) {
        place = null
        selectedPoint = null
    }
    BackHandler(enabled = isSearching, onBack = closeSearch)

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxCardHeight = maxHeight * 0.6f
        OsmMapView(
            routePoints = emptyList(),
            targetRoutePoints = draft.points,
            waypoints = draft.waypoints,
            currentLocation = location,
            mapLayer = prefs.mapLayer,
            recenterTrigger = recenterTrigger,
            fitTargetTrigger = state.fitTrigger,
            fitCovered = { covered[0] to covered[1] },
            onMapTap = { lat, lon ->
                when {
                    isSearching -> closeSearch()
                    place != null || selectedPoint != null -> {
                        place = null
                        selectedPoint = null
                    }
                    isLooping -> viewModel.setLoopStart(lat to lon)
                    else -> viewModel.addWaypoint(lat to lon)
                }
            },
            onWaypointMoved = { index, lat, lon -> viewModel.moveWaypoint(index, lat to lon) },
            onWaypointTap = {
                place = null
                selectedPoint = it
            },
            selectedWaypoint = selectedPoint,
            pin = place?.point,
            cursor = { scrub.value?.let { RoutePlanning.pointAt(draft.points, it.toDouble()) } },
            onDrawn = if (isDrawing) viewModel::addDrawing else null,
            onCameraMoved = { lat, lon -> mapCenter[0] = lat to lon },
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { covered[0] = it.height }
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                MapButton(Icons.AutoMirrored.Rounded.ArrowBack, R.string.action_back) { if (isSearching) closeSearch() else leave() }
                PlaceSearchField(
                    text = searchText,
                    isLoading = search.status == SearchStatus.LOADING,
                    onFocused = {
                        isSearching = true
                        selectedPoint = null
                    },
                    onClear = closeSearch,
                    modifier = Modifier.weight(1f)
                )
                if (!isSearching) MapButton(Icons.Rounded.Bookmarks, R.string.label_saved_routes) { showRoutes = true }
            }
            if (isSearching) {
                PlaceResults(search) {
                    closeSearch()
                    isDrawing = false
                    place = it
                }
            } else {
                SymmetricalSegmentedPill(
                    options = RoutePlannerViewModel.PLANNER_SPORTS.map { SegmentedOption(it, it.localizedName(), it.icon()) },
                    selectedValue = draft.sport,
                    onOptionSelected = viewModel::setSport,
                    shadowElevation = 4.dp
                )
                MapLayerSwitcherButton(
                    selectedLayer = prefs.mapLayer,
                    onLayerSelected = viewModel::setMapLayer,
                    modifier = Modifier.align(Alignment.End)
                )
                Box(modifier = Modifier.align(Alignment.End)) { MapButton(Icons.Rounded.MyLocation, null) { recenterTrigger++ } }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .onSizeChanged { covered[1] = it.height }
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapAttributionBadge(mapLayer = prefs.mapLayer, modifier = Modifier.align(Alignment.End))
            val shownPlace = place
            val shownPoint = selectedPoint
            if (shownPlace != null) {
                PlaceCard(
                    place = shownPlace,
                    canAddStop = state.hasRoute,
                    canSetDestination = draft.waypoints.isNotEmpty() || location != null,
                    isLoopStart = isLooping,
                    onStart = { if (isLooping) viewModel.setLoopStart(shownPlace.point) else viewModel.setStart(shownPlace.point) },
                    onStop = { viewModel.addStop(shownPlace.point) },
                    onDestination = { viewModel.setDestination(shownPlace.point) },
                    onClose = { place = null }
                )
            } else if (shownPoint != null) {
                PointCard(
                    onDelete = {
                        viewModel.deleteWaypoint(shownPoint)
                        selectedPoint = null
                    },
                    onClose = { selectedPoint = null }
                )
            } else if (isLooping) {
                LoopPanel(
                    draft = draft,
                    useMiles = prefs.useMiles,
                    hasStart = draft.waypoints.isNotEmpty() || location != null,
                    onStartHere = location?.let {
                        {
                            viewModel.setLoopStart(it)
                            recenterTrigger++
                        }
                    },
                    onCreate = { target, preferences ->
                        focusManager.clearFocus()
                        isLooping = false
                        viewModel.createLoops(target, preferences)
                    },
                    onClose = { isLooping = false },
                    modifier = Modifier.heightIn(max = maxCardHeight)
                )
            } else PlannerCard(
                state = state,
                useMiles = prefs.useMiles,
                viewModel = viewModel,
                scrub = scrub,
                isDrawing = isDrawing,
                onDrawingChange = { isDrawing = it },
                onStartHere = location?.let {
                    {
                        viewModel.startFromCurrentLocation()
                        recenterTrigger++
                    }
                },
                onOptions = { showOptions = true },
                onLoop = {
                    isDrawing = false
                    isLooping = true
                },
                modifier = Modifier.heightIn(max = maxCardHeight),
                onSave = {
                    viewModel.stopLoopSearch() // the loop being named must not change behind the dialog
                    showSaveDialog = true
                },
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

    if (showOptions) RouteOptionsSheet(state, viewModel) { showOptions = false }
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
