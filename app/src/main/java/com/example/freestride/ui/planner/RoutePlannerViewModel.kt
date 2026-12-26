package com.example.freestride.ui.planner

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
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
import com.example.freestride.util.Costing
import com.example.freestride.util.LatLon
import com.example.freestride.util.LegKind
import com.example.freestride.util.LoopPlanning
import com.example.freestride.util.LoopTarget
import com.example.freestride.util.Place
import com.example.freestride.util.PlaceSearch
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.PrivacyZoneClipper
import com.example.freestride.util.RouteAlternative
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RouteGpx
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RoutePlanning
import com.example.freestride.util.RoutePreferences
import com.example.freestride.util.RouteServices
import com.example.freestride.util.SurfaceMix
import com.example.freestride.util.WorkoutMetricsCalculator
import kotlinx.coroutines.CancellationException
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
    val name: String = "",
    val preferences: RoutePreferences = RoutePreferences(),
    /** Set while this is a generated loop, or the start of one. */
    val loop: LoopTarget? = null
) {
    val costing: Costing get() = RouteServices.costing(sport, preferences)
    val points: List<LatLon> = RoutePlanning.joinLegs(legs)
    val distanceMeters: Double = RoutePlanning.lengthMeters(legs)
    val isLoop: Boolean get() = waypoints.size > 2 && waypoints.first() == waypoints.last()
    val isRouting: Boolean get() = legs.any { it.kind == LegKind.PENDING }
    /** A route with gaps can neither be saved nor followed. */
    val isComplete: Boolean get() = legs.none { it.kind == LegKind.PENDING || it.kind.isGap }
    fun has(kind: LegKind) = legs.any { it.kind == kind }
}

/** [failure] is a string resource, or null while no problem is known. */
data class LoopSearch(val tried: Int = 0, val isRunning: Boolean = true, @param:StringRes val failure: Int? = null)

enum class SearchStatus { IDLE, LOADING, DONE, FAILED }

data class SearchState(
    val query: String = "",
    val status: SearchStatus = SearchStatus.IDLE,
    val places: List<Place> = emptyList()
)

data class PlannerUiState(
    val draft: RouteDraft,
    val saved: RouteDraft? = null,
    val undoStack: List<RouteDraft> = emptyList(),
    val snapToPaths: Boolean = true,
    /** Evenly spaced along [elevationsFor]; empty when unknown. */
    val elevations: List<Double> = emptyList(),
    val elevationsFor: List<LatLon> = emptyList(),
    /** Path details cost extra requests, so they are only loaded while the card shows them. */
    val detailsOpen: Boolean = false,
    val surfaceMix: SurfaceMix? = null,
    val surfaceMixFor: List<LatLon> = emptyList(),
    val alternatives: List<RouteAlternative> = emptyList(),
    val loopSearch: LoopSearch? = null,
    /** Goes up each time the map should show the whole route. */
    val fitTrigger: Int = 0
) {
    val currentElevations: List<Double> = if (elevationsFor == draft.points && draft.isComplete) elevations else emptyList()
    private val climbing = currentElevations.takeIf { it.isNotEmpty() }?.let(RoutePlanning::climbing)
    val gainMeters: Double? = climbing?.gainMeters
    val lossMeters: Double? = climbing?.lossMeters
    val currentSurfaceMix: SurfaceMix? get() = surfaceMix?.takeIf { surfaceMixFor == draft.points }
    val currentAlternatives: List<RouteAlternative>
        get() = alternatives.takeIf { all -> all.any { it.legs == draft.legs } }.orEmpty()
    val durationMillis: Long =
        RoutePlanning.estimateDurationMillis(draft.sport, draft.distanceMeters, gainMeters ?: 0.0)
    val hasRoute: Boolean get() = draft.waypoints.size >= 2
    val hasUnsavedChanges: Boolean get() = hasRoute && draft != saved
}

class RoutePlannerViewModel(
    private val routeDao: PlannedRouteDao,
    private val privacyZoneDao: PrivacyZoneDao,
    private val services: RouteServices,
    private val placeSearch: PlaceSearch,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val trackingStateHolder: TrackingStateHolder,
    private val guideRoute: MutableStateFlow<List<RouteLeg>>,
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

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private var routingJob: Job? = null
    private var searchJob: Job? = null
    private var loopJob: Job? = null

    init {
        viewModelScope.launch {
            _state.map { Triple(it.draft.points, it.draft.isComplete, it.detailsOpen) }.distinctUntilChanged()
                .collectLatest { (_, isComplete, detailsOpen) ->
                    val draft = _state.value.draft
                    if (!isComplete || draft.points.size < 2) return@collectLatest
                    loadElevations(draft)
                    if (detailsOpen) {
                        if (draft.loop == null) loadAlternatives(draft)
                        loadSurfaceMix(draft)
                    }
                }
        }
    }

    fun setDetailsOpen(open: Boolean) = _state.update { it.copy(detailsOpen = open) }

    /** Looks for places a moment after the last keystroke; a newer [query] replaces a running search. */
    fun search(query: String, near: LatLon?, language: String) {
        searchJob?.cancel()
        if (query.isBlank()) {
            _search.value = SearchState()
            return
        }
        _search.update { it.copy(query = query, status = SearchStatus.LOADING) }
        searchJob = viewModelScope.launch {
            delay(SEARCH_DEBOUNCE_MILLIS)
            val places = try {
                placeSearch.search(query, near, language)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            _search.value = SearchState(query, if (places == null) SearchStatus.FAILED else SearchStatus.DONE, places.orEmpty())
        }
    }

    fun clearError() {
        _error.value = null
    }

    fun setMapLayer(layer: MapLayer) {
        viewModelScope.launch { userPreferencesRepository.setMapLayer(layer) }
    }

    fun toggleSnap() = _state.update { it.copy(snapToPaths = !it.snapToPaths) }

    /**
     * Extends the route. A generated loop stays closed: the point goes where it adds the least detour. So does a point
     * for a stretch that is too long for the routing service.
     */
    fun addWaypoint(point: LatLon) = edit { draft ->
        val from = draft.waypoints.lastOrNull()
        if (draft.loop != null && draft.isLoop || draft.has(LegKind.TOO_FAR)) return@edit draft.withStop(point)
        draft.copy(
            waypoints = draft.waypoints + point,
            legs = if (from == null) draft.legs else draft.legs + newLeg(from, point)
        )
    }

    fun startFromCurrentLocation() {
        currentPosition()?.let(::setStart)
    }

    fun setStart(point: LatLon) = edit(fit = true) { it.withWaypoints(listOf(point) + it.waypoints) }

    /** Puts [point] between two stops, where it adds the least detour. */
    fun addStop(point: LatLon) = edit(fit = true) { it.withStop(point) }

    /** Ends the route at [point]. Without a start yet, it begins at the current position. */
    fun setDestination(point: LatLon) = edit(fit = true) { draft ->
        draft.withWaypoints(draft.waypoints.ifEmpty { listOfNotNull(currentPosition()) } + point)
    }

    /** Also removes the other passes through the same point, as at both ends of a loop. */
    fun deleteWaypoint(index: Int) = edit { draft ->
        val gone = draft.waypoints.getOrNull(index) ?: return@edit draft
        val left = draft.waypoints.filter { it != gone }
        draft.withWaypoints(left.filterIndexed { i, point -> i == 0 || left[i - 1] != point })
    }

    fun reverse() = edit { it.copy(waypoints = it.waypoints.reversed(), legs = it.wayBack()) }

    fun outAndBack() = edit { it.copy(waypoints = it.waypoints + it.waypoints.reversed().drop(1), legs = it.legs + it.wayBack()) }

    /** Adds a line drawn by hand. It is kept exactly as drawn. */
    fun addDrawing(line: List<LatLon>) {
        if (line.size < 2) return
        edit { draft ->
            val last = draft.waypoints.lastOrNull()
            val gap = last?.let { WorkoutMetricsCalculator.haversineMeters(it.first, it.second, line[0].first, line[0].second) }
            when {
                last == null -> draft.copy(waypoints = listOf(line.first(), line.last()), legs = listOf(RouteLeg(line, LegKind.FIXED)))
                gap!! <= JOIN_DRAWING_METERS ->
                    draft.copy(waypoints = draft.waypoints + line.last(), legs = draft.legs + RouteLeg(listOf(last) + line, LegKind.FIXED))
                else -> draft.copy(
                    waypoints = draft.waypoints + line.first() + line.last(),
                    legs = draft.legs + newLeg(last, line.first()) + RouteLeg(line, LegKind.FIXED)
                )
            }
        }
    }

    fun chooseAlternative(alternative: RouteAlternative) = edit(keepLoopSearch = true) {
        it.copy(waypoints = alternative.waypoints, legs = alternative.legs)
    }

    fun loopBack() {
        val draft = _state.value.draft
        if (draft.waypoints.size >= 2 && !draft.isLoop) addWaypoint(draft.waypoints.first())
    }

    fun moveWaypoint(index: Int, to: LatLon) = edit { draft ->
        if (index !in draft.waypoints.indices) return@edit draft
        // A loop or an out-and-back passes the same point twice, and both passes move
        val from = draft.waypoints[index]
        draft.withWaypoints(draft.waypoints.map { if (it == from) to else it })
    }

    fun clear() = edit { RouteDraft(it.sport, preferences = it.preferences) }

    /** Begins a new drawing at [point], for a loop that will start there. */
    fun setLoopStart(point: LatLon) = edit { RouteDraft(it.sport, listOf(point), preferences = it.preferences) }

    /** Looks for loops from the first point of the drawing, or else from the current position. They replace it; Undo brings it back. */
    fun createLoops(target: LoopTarget, preferences: RoutePreferences) = searchLoops { it.copy(preferences = preferences, loop = target) }

    fun retryLoops() = searchLoops { it }

    /** Keeps the loops found so far. */
    fun stopLoopSearch() {
        loopJob?.cancel()
        _state.update { if (it.loopSearch == null) it else it.copy(loopSearch = null) }
    }

    private fun searchLoops(change: (RouteDraft) -> RouteDraft) {
        stopLoopSearch()
        val before = _state.value.draft
        val wanted = change(before)
        val target = wanted.loop ?: return
        val start = before.waypoints.firstOrNull() ?: currentPosition() ?: return
        val draft = RouteDraft(
            sport = wanted.sport,
            waypoints = listOf(start),
            // Other loops for a stored loop update it; a loop from another route is a new one
            routeId = if (before.loop != null) before.routeId else 0,
            name = if (before.loop != null) before.name else "",
            preferences = RouteServices.offered(wanted.preferences, wanted.sport, isLoop = true),
            loop = target.copy(distanceMeters = target.distanceMeters.coerceAtMost(LoopPlanning.maxDistanceMeters(wanted.sport)))
        )
        _state.update { s ->
            s.copy(
                draft = draft,
                // A search that showed nothing yet is no step worth going back to
                undoStack = if (before.legs.isEmpty() && before.loop != null) s.undoStack else (s.undoStack + before).takeLast(MAX_UNDO),
                alternatives = emptyList(),
                loopSearch = LoopSearch()
            )
        }
        loopJob = viewModelScope.launch {
            delay(ROUTING_DEBOUNCE_MILLIS)
            findLoops(draft, start, draft.loop!!)
        }
    }

    /** One loop after the other, as the server allows one request per second. The first is shown at once, the best at the end. */
    private suspend fun findLoops(draft: RouteDraft, start: LatLon, target: LoopTarget) {
        val forecast = if (target.climbMeters == null) null else {
            val circles = LoopPlanning.forecastCircles(start, target.distanceMeters)
            services.climbForecast(circles.values.toList())?.let { circles.keys.zip(it).toMap() }
        }
        val tried = mutableSetOf<Int>()
        val climbs = mutableMapOf<Int, Double>()
        var isOffline = false
        while (tried.size < LoopPlanning.LOOP_COUNT && !isOffline) {
            val heading = LoopPlanning.nextHeading(tried, target.climbMeters, forecast, climbs)
            tried += heading
            val legs = services.loop(draft.costing, start, heading, target.distanceMeters)
            isOffline = legs == null
            val loop = legs?.takeIf { it.isNotEmpty() }?.let { found ->
                val points = RoutePlanning.joinLegs(found)
                val climb = services.elevationProfile(points)?.let(RoutePlanning::climbing)
                if (climb != null) climbs[heading] = climb.gainMeters
                val mix = if (draft.preferences.surface.type == null) null else services.surfaceMix(draft.costing, points)
                RouteAlternative(listOf(start) + found.dropLast(1).map { it.points.last() } + start, found, climb, mix)
            }
            _state.update { s ->
                val isNew = loop != null && s.alternatives.none { it.points == loop.points }
                val found = if (isNew) s.alternatives + loop!! else s.alternatives
                val shown = if (isNew && found.size == 1) s.withLoop(loop!!) else s
                shown.copy(alternatives = found, loopSearch = LoopSearch(tried.size))
            }
        }
        _state.update { s ->
            val ranked = LoopPlanning.rank(s.alternatives, target, draft.preferences.surface)
            // Unless another one was chosen meanwhile
            val shown = if (ranked.isNotEmpty() && s.draft.legs == s.alternatives.first().legs) s.withLoop(ranked.first()) else s
            val failure = if (isOffline) R.string.loop_failed else R.string.loop_none
            shown.copy(alternatives = ranked, loopSearch = if (ranked.isEmpty()) LoopSearch(tried.size, false, failure) else null)
        }
    }

    private fun PlannerUiState.withLoop(loop: RouteAlternative) =
        if (loop.legs == draft.legs) this
        else copy(draft = draft.copy(waypoints = loop.waypoints, legs = loop.legs), fitTrigger = fitTrigger + 1)

    fun undo() {
        stopLoopSearch()
        _state.update { s ->
            val previous = s.undoStack.lastOrNull() ?: return@update s
            s.copy(draft = previous, undoStack = s.undoStack.dropLast(1))
        }
        resolvePendingLegs()
    }

    fun setSport(sport: SportType) = editCosting { it.copy(sport = sport) }

    fun setPreferences(preferences: RoutePreferences) = editCosting { it.copy(preferences = preferences) }

    private fun editCosting(change: (RouteDraft) -> RouteDraft) {
        val state = _state.value
        // Other paths would change the length of a loop, so it takes new loops
        if (state.draft.loop != null && (state.hasRoute || state.loopSearch?.isRunning == true)) {
            val changed = change(state.draft)
            if (changed.costing != state.draft.costing || changed.preferences.surface != state.draft.preferences.surface) {
                return searchLoops(change)
            }
        }
        edit(undoable = state.draft.waypoints.isNotEmpty()) { rerouted(it, change(it).tidy()) }
    }

    private fun rerouted(draft: RouteDraft, changed: RouteDraft): RouteDraft {
        if (changed.costing == draft.costing) return changed
        return changed.copy(
            legs = draft.legs.mapIndexed { i, leg ->
                if (leg.kind == LegKind.SNAPPED || leg.kind.isGap) {
                    RouteLeg.straight(draft.waypoints[i], draft.waypoints[i + 1], LegKind.PENDING)
                } else {
                    leg
                }
            }
        )
    }

    fun retryRouting() = edit(undoable = false) { it }

    /** The holder knows the position even while nothing collects [currentLocation]. */
    private fun currentPosition(): LatLon? = trackingStateHolder.state.value.let { s ->
        val lat = s.currentLatitude
        val lon = s.currentLongitude
        if (lat != null && lon != null) lat to lon else null
    }

    /** A loop that was opened up is an ordinary route, which has other surfaces to choose from. */
    private fun RouteDraft.tidy(): RouteDraft {
        val keptLoop = loop?.takeIf { isLoop }
        return copy(loop = keptLoop, preferences = RouteServices.offered(preferences, sport, isLoop = keptLoop != null))
    }

    private fun RouteDraft.withStop(point: LatLon): RouteDraft {
        val at = RoutePlanning.insertIndex(waypoints, legs, point)
        return withWaypoints(waypoints.take(at) + point + waypoints.drop(at))
    }

    private fun RouteDraft.withWaypoints(new: List<LatLon>) =
        copy(waypoints = new, legs = RoutePlanning.relink(waypoints, legs, new, ::newLeg))

    /** The legs from the end to the start. One-way streets make a ride look for its own way back. */
    private fun RouteDraft.wayBack(): List<RouteLeg> = legs.indices.reversed().map { i ->
        if (sport == SportType.RIDE && legs[i].kind == LegKind.SNAPPED) {
            RouteLeg.straight(waypoints[i + 1], waypoints[i], LegKind.PENDING)
        } else {
            legs[i].copy(points = legs[i].points.reversed())
        }
    }

    private fun newLeg(from: LatLon, to: LatLon) =
        RouteLeg.straight(from, to, if (_state.value.snapToPaths) LegKind.PENDING else LegKind.STRAIGHT)

    /** Applies [change], shows the whole route if [fit], and gives legs without an answer another chance. */
    private fun edit(
        undoable: Boolean = true,
        fit: Boolean = false,
        keepLoopSearch: Boolean = false,
        change: (RouteDraft) -> RouteDraft
    ) {
        if (!keepLoopSearch) stopLoopSearch()
        _state.update { s ->
            val changed = change(s.draft).tidy()
            val draft = changed.copy(
                legs = changed.legs.map { if (it.kind.isRetryable) it.copy(kind = LegKind.PENDING) else it }
            )
            s.copy(
                draft = draft,
                undoStack = if (undoable) (s.undoStack + s.draft).takeLast(MAX_UNDO) else s.undoStack,
                fitTrigger = if (fit && draft.waypoints.size >= 2) s.fitTrigger + 1 else s.fitTrigger
            )
        }
        resolvePendingLegs()
    }

    /**
     * One worker at a time. Results are matched by their end points and only fill legs still waiting,
     * so an answer that arrives after an undo, a move or other preferences cannot overwrite newer work.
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
                val found = stops.zipWithNext().zip(services.route(draft.costing, stops)).toMap()
                val failure = found.values.firstOrNull { it.kind.isRetryable }?.kind
                _state.update { s ->
                    if (s.draft.costing != draft.costing) return@update s
                    s.copy(
                        draft = s.draft.copy(
                            legs = s.draft.legs.mapIndexed { i, leg ->
                                if (leg.kind != LegKind.PENDING) return@mapIndexed leg
                                found[s.draft.waypoints[i] to s.draft.waypoints[i + 1]]
                                    // Do not make each remaining leg wait for its own time-out
                                    ?: if (failure != null) leg.copy(kind = failure) else leg
                            }
                        )
                    )
                }
            }
        }
    }

    private suspend fun loadElevations(draft: RouteDraft) {
        if (_state.value.elevationsFor == draft.points) return
        delay(ELEVATION_DEBOUNCE_MILLIS)
        val elevations = services.elevationProfile(draft.points) ?: return
        _state.update { it.copy(elevations = elevations, elevationsFor = draft.points) }
    }

    private suspend fun loadAlternatives(draft: RouteDraft) {
        val ways = if (draft.legs.size == 1) services.alternatives(draft.costing, draft.waypoints[0], draft.waypoints[1]) else emptyList()
        if (ways == _state.value.alternatives.map { it.legs.singleOrNull() }) return
        val measured = ways.map { leg ->
            RouteAlternative(draft.waypoints, listOf(leg), services.elevationProfile(leg.points)?.let(RoutePlanning::climbing))
        }
        _state.update { it.copy(alternatives = measured) }
    }

    /** Drawn, imported and straight parts stay out of it: nobody knows what lies under them. */
    private suspend fun loadSurfaceMix(draft: RouteDraft) {
        if (_state.value.surfaceMixFor == draft.points) return
        val snapped = draft.legs.filter { it.kind == LegKind.SNAPPED }
        // A generated loop was routed in one piece and is measured in one request
        val lines = if (draft.loop != null && snapped.size == draft.legs.size) listOf(draft.points) else snapped.map { it.points }
        var total = SurfaceMix()
        for (line in lines) total += services.surfaceMix(draft.costing, line) ?: return
        _state.update { it.copy(surfaceMix = total, surfaceMixFor = draft.points) }
    }

    /** Saves the route and returns once it is stored. */
    suspend fun save(name: String): RouteDraft {
        stopLoopSearch()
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
                createdAtMillis = existing?.createdAtMillis ?: System.currentTimeMillis(),
                settings = RouteCodec.encodeSettings(draft.preferences, draft.loop)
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
        stopLoopSearch()
        val (preferences, loop) = RouteCodec.decodeSettings(route.settings)
        val draft = RouteDraft(SportType.fromString(route.sportType), waypoints, legs, route.id, route.name, preferences, loop)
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
    fun follow(legs: List<RouteLeg>, sport: SportType) {
        guideRoute.value = legs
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
        private const val SEARCH_DEBOUNCE_MILLIS = 350L

        /** A drawing that starts this close to the last point continues from it. */
        private const val JOIN_DRAWING_METERS = 60.0
    }
}
