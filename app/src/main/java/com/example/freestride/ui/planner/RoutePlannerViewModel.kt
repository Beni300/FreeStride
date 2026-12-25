package com.example.freestride.ui.planner

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.R
import com.example.freestride.data.local.PlannedRouteDao
import com.example.freestride.data.local.PlannedRouteEntity
import com.example.freestride.data.local.PrivacyZoneDao
import com.example.freestride.data.local.UserPreferences
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.MapLayer
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.location.TrackingStateHolder
import com.example.freestride.util.LatLon
import com.example.freestride.util.LegKind
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.PrivacyZoneClipper
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RouteGpx
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RoutePlanning
import com.example.freestride.util.RouteServices
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The route being drawn. [routeId] is 0 until it is saved. */
data class RouteDraft(
    val sport: SportType,
    val waypoints: List<LatLon> = emptyList(),
    val legs: List<RouteLeg> = emptyList(),
    val routeId: Long = 0,
    val name: String = ""
) {
    val points: List<LatLon> = RoutePlanning.joinLegs(legs)
    val distanceMeters: Double = RoutePlanning.cumulativeMeters(points).lastOrNull() ?: 0.0
    val isLoop: Boolean get() = waypoints.size > 2 && waypoints.first() == waypoints.last()
    val isRouting: Boolean get() = legs.any { it.kind == LegKind.PENDING }
    val hasOfflineLegs: Boolean get() = legs.any { it.kind == LegKind.OFFLINE }
}

data class PlannerUiState(
    val draft: RouteDraft,
    val saved: RouteDraft? = null,
    val undoStack: List<RouteDraft> = emptyList(),
    val snapToPaths: Boolean = true,
    /** Evenly spaced along [elevationsFor]; empty when unknown. */
    val elevations: List<Double> = emptyList(),
    val elevationsFor: List<LatLon> = emptyList(),
    /** Goes up each time a route is opened, so the map can show all of it. */
    val fitTrigger: Int = 0
) {
    val currentElevations: List<Double> = if (elevationsFor == draft.points) elevations else emptyList()
    val gainMeters: Double? = currentElevations.takeIf { it.isNotEmpty() }?.let(RoutePlanning::elevationGainMeters)
    val durationMillis: Long =
        RoutePlanning.estimateDurationMillis(draft.sport, draft.distanceMeters, gainMeters ?: 0.0)
    val hasRoute: Boolean get() = draft.waypoints.size >= 2
    val hasUnsavedChanges: Boolean get() = hasRoute && draft != saved
}

class RoutePlannerViewModel(
    private val routeDao: PlannedRouteDao,
    private val privacyZoneDao: PrivacyZoneDao,
    private val services: RouteServices,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val trackingStateHolder: TrackingStateHolder,
    private val guideRoute: MutableStateFlow<List<LatLon>>,
    scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) : ViewModel(scope) {

    private val _state = MutableStateFlow(
        PlannerUiState(RouteDraft(trackingStateHolder.state.value.sportType.takeIf { it in PLANNER_SPORTS } ?: SportType.HIKE))
    )
    val state: StateFlow<PlannerUiState> = _state.asStateFlow()

    val currentLocation: StateFlow<LatLon?> = trackingStateHolder.state.map { s ->
        val lat = s.currentLatitude
        val lon = s.currentLongitude
        if (lat != null && lon != null) lat to lon else null
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), null)

    val preferences: StateFlow<UserPreferences> = userPreferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), UserPreferences())

    val savedRoutes: StateFlow<List<PlannedRouteEntity>> = routeDao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    /** String resource of the last problem, or null. */
    private val _error = MutableStateFlow<Int?>(null)
    val error: StateFlow<Int?> = _error.asStateFlow()

    private var routingJob: Job? = null

    init {
        viewModelScope.launch {
            _state.map { it.draft }.distinctUntilChanged { a, b -> a.points == b.points && a.isRouting == b.isRouting }
                .collectLatest { draft -> loadElevations(draft) }
        }
    }

    fun clearError() {
        _error.value = null
    }

    fun setMapLayer(layer: MapLayer) {
        viewModelScope.launch { userPreferencesRepository.setMapLayer(layer) }
    }

    fun toggleSnap() = _state.update { it.copy(snapToPaths = !it.snapToPaths) }

    fun addWaypoint(point: LatLon) = edit { draft ->
        val from = draft.waypoints.lastOrNull()
        draft.copy(
            waypoints = draft.waypoints + point,
            legs = if (from == null) draft.legs else draft.legs + newLeg(from, point)
        )
    }

    fun loopBack() {
        val draft = _state.value.draft
        if (draft.waypoints.size >= 2 && !draft.isLoop) addWaypoint(draft.waypoints.first())
    }

    fun moveWaypoint(index: Int, to: LatLon) = edit { draft ->
        if (index !in draft.waypoints.indices) return@edit draft
        val wasLoop = draft.isLoop
        val waypoints = draft.waypoints.toMutableList()
        waypoints[index] = to
        if (wasLoop && index == 0) waypoints[waypoints.lastIndex] = to
        val legs = draft.legs.mapIndexed { i, leg ->
            val unchanged = waypoints[i] == draft.waypoints[i] && waypoints[i + 1] == draft.waypoints[i + 1]
            if (unchanged) leg else newLeg(waypoints[i], waypoints[i + 1])
        }
        draft.copy(waypoints = waypoints, legs = legs)
    }

    fun clear() = edit { RouteDraft(it.sport) }

    fun undo() {
        _state.update { s ->
            val previous = s.undoStack.lastOrNull() ?: return@update s
            s.copy(draft = previous, undoStack = s.undoStack.dropLast(1))
        }
        resolvePendingLegs()
    }

    fun setSport(sport: SportType) = edit(undoable = _state.value.draft.waypoints.isNotEmpty()) { draft ->
        val otherPaths = (sport == SportType.RIDE) != (draft.sport == SportType.RIDE)
        val legs = if (!otherPaths) draft.legs else draft.legs.mapIndexed { i, leg ->
            if (leg.kind == LegKind.SNAPPED) {
                RouteLeg.straight(draft.waypoints[i], draft.waypoints[i + 1], LegKind.PENDING)
            } else {
                leg
            }
        }
        draft.copy(sport = sport, legs = legs)
    }

    fun retryRouting() = edit(undoable = false) { it }

    private fun newLeg(from: LatLon, to: LatLon) =
        RouteLeg.straight(from, to, if (_state.value.snapToPaths) LegKind.PENDING else LegKind.STRAIGHT)

    /** Applies [change], and gives legs that failed while offline another chance. */
    private fun edit(undoable: Boolean = true, change: (RouteDraft) -> RouteDraft) {
        _state.update { s ->
            val changed = change(s.draft)
            val draft = changed.copy(
                legs = changed.legs.map { if (it.kind == LegKind.OFFLINE) it.copy(kind = LegKind.PENDING) else it }
            )
            s.copy(
                draft = draft,
                undoStack = if (undoable) (s.undoStack + s.draft).takeLast(MAX_UNDO) else s.undoStack
            )
        }
        resolvePendingLegs()
    }

    /**
     * One worker at a time. Results are matched by their end points and only fill legs still waiting,
     * so an answer that arrives after an undo, a move or a sport change cannot overwrite newer work.
     */
    private fun resolvePendingLegs() {
        if (routingJob?.isActive == true) return
        routingJob = viewModelScope.launch {
            while (_state.value.draft.isRouting) {
                delay(ROUTING_DEBOUNCE_MILLIS)
                val draft = _state.value.draft
                val start = draft.legs.indexOfFirst { it.kind == LegKind.PENDING }
                if (start < 0) break
                val count = draft.legs.drop(start).takeWhile { it.kind == LegKind.PENDING }.size
                val stops = draft.waypoints.subList(start, start + count + 1)
                val found = stops.zipWithNext().zip(services.route(draft.sport, stops)).toMap()
                val offline = found.values.any { it.kind == LegKind.OFFLINE }
                _state.update { s ->
                    if (s.draft.sport != draft.sport) return@update s
                    s.copy(
                        draft = s.draft.copy(
                            legs = s.draft.legs.mapIndexed { i, leg ->
                                if (leg.kind != LegKind.PENDING) return@mapIndexed leg
                                found[s.draft.waypoints[i] to s.draft.waypoints[i + 1]]
                                    // Do not make each remaining leg wait for its own time-out
                                    ?: if (offline) leg.copy(kind = LegKind.OFFLINE) else leg
                            }
                        )
                    )
                }
            }
        }
    }

    private suspend fun loadElevations(draft: RouteDraft) {
        if (draft.isRouting || draft.points.size < 2 || _state.value.elevationsFor == draft.points) return
        delay(ELEVATION_DEBOUNCE_MILLIS)
        val elevations = services.elevationProfile(draft.points) ?: return
        _state.update { it.copy(elevations = elevations, elevationsFor = draft.points) }
    }

    /** Saves the route and returns once it is stored. */
    suspend fun save(name: String): RouteDraft {
        val state = _state.value
        val draft = state.draft.copy(name = name.trim())
        val existing = savedRoutes.value.firstOrNull { it.id == draft.routeId }
        val id = routeDao.upsert(
            PlannedRouteEntity(
                id = draft.routeId,
                name = draft.name,
                sportType = draft.sport.name,
                waypoints = RouteCodec.encodePoints(draft.waypoints),
                legs = RouteCodec.encodeLegs(draft.legs),
                elevations = RouteCodec.encodeElevations(state.currentElevations),
                distanceMeters = draft.distanceMeters,
                elevationGainMeters = state.gainMeters ?: 0.0,
                createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis()
            )
        )
        val stored = draft.copy(routeId = id)
        _state.update { s ->
            // Earlier steps of this same drawing now belong to the stored route too, so undo + save updates it
            val sameDrawing = s.undoStack.takeLastWhile { it.waypoints.isNotEmpty() && it.routeId == draft.routeId }
            s.copy(
                draft = stored,
                saved = stored,
                undoStack = s.undoStack.dropLast(sameDrawing.size) + sameDrawing.map { it.copy(routeId = id, name = stored.name) }
            )
        }
        return stored
    }

    /** Opens a saved route. What was being drawn stays one Undo away. */
    fun open(route: PlannedRouteEntity) {
        val legs = RouteCodec.decodeLegs(route.legs)
        val waypoints = PolylineEncoder.decode(route.waypoints)
        if (legs.isEmpty() || waypoints.size != legs.size + 1) return
        val draft = RouteDraft(SportType.fromString(route.sportType), waypoints, legs, route.id, route.name)
        _state.update { s ->
            s.copy(
                draft = draft,
                saved = draft,
                undoStack = if (s.draft.waypoints.isEmpty()) s.undoStack else (s.undoStack + s.draft).takeLast(MAX_UNDO),
                elevations = RouteCodec.decodeElevations(route.elevations),
                elevationsFor = if (route.elevations.isEmpty()) emptyList() else draft.points,
                fitTrigger = s.fitTrigger + 1
            )
        }
    }

    fun delete(route: PlannedRouteEntity) {
        viewModelScope.launch {
            routeDao.deleteById(route.id)
            // Still on screen, but no longer stored: saving again must create a new route
            _state.update { s ->
                fun RouteDraft.detached() = if (routeId == route.id) copy(routeId = 0) else this
                s.copy(
                    draft = s.draft.detached(),
                    undoStack = s.undoStack.map { it.detached() },
                    saved = s.saved?.takeIf { it.routeId != route.id }
                )
            }
        }
    }

    /** Shows the route on the Record map and turns on its off-course alerts. */
    fun follow(points: List<LatLon>, sport: SportType) {
        guideRoute.value = points
        trackingStateHolder.update { if (it.status == TrackingStatus.IDLE) it.copy(sportType = sport) else it }
    }

    fun importGpx(context: Context, uri: Uri, fallbackName: String, onImported: () -> Unit) {
        viewModelScope.launch {
            val sport = _state.value.draft.sport
            val entity = withContext(Dispatchers.IO) {
                runCatching {
                    val gpx = context.contentResolver.openInputStream(uri)?.use { RouteGpx.parse(it) } ?: return@runCatching null
                    val leg = RouteLeg(gpx.points, LegKind.FIXED)
                    val elevations = RoutePlanning.evenAltitudes(gpx.points, gpx.altitudes)
                    PlannedRouteEntity(
                        name = gpx.name ?: fallbackName,
                        sportType = (PLANNER_SPORTS.firstOrNull { it.name.equals(gpx.type, ignoreCase = true) || it.gpxType.equals(gpx.type, ignoreCase = true) } ?: sport).name,
                        waypoints = RouteCodec.encodePoints(listOf(gpx.points.first(), gpx.points.last())),
                        legs = RouteCodec.encodeLegs(listOf(leg)),
                        elevations = RouteCodec.encodeElevations(elevations),
                        distanceMeters = RoutePlanning.cumulativeMeters(gpx.points).last(),
                        elevationGainMeters = RoutePlanning.elevationGainMeters(elevations),
                        createdAtMillis = System.currentTimeMillis()
                    )
                }.getOrNull()
            }
            if (entity == null) {
                _error.value = R.string.route_import_failed
            } else {
                open(entity.copy(id = routeDao.upsert(entity)))
                onImported()
            }
        }
    }

    /** GPX leaves the app here, so privacy zones are trimmed as in every other export. */
    suspend fun buildGpx(route: PlannedRouteEntity): String = withContext(Dispatchers.Default) {
        val points = RoutePlanning.joinLegs(RouteCodec.decodeLegs(route.legs))
        val altitudes = RoutePlanning.altitudesAt(points, RouteCodec.decodeElevations(route.elevations))
        val clipped = PrivacyZoneClipper.clipCoordinates(points, privacyZoneDao.getAllZonesOnce())
        val start = clipped.firstOrNull()?.let(points::indexOf) ?: 0
        RouteGpx.build(route.name, SportType.fromString(route.sportType).gpxType, clipped, altitudes?.subList(start, start + clipped.size))
    }

    companion object {
        val PLANNER_SPORTS = listOf(SportType.RUN, SportType.RIDE, SportType.WALK, SportType.HIKE)
        private const val MAX_UNDO = 50
        private const val ROUTING_DEBOUNCE_MILLIS = 350L
        private const val ELEVATION_DEBOUNCE_MILLIS = 700L
    }
}
