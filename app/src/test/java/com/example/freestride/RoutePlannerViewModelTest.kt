package com.example.freestride

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.example.freestride.data.local.PlannedRouteDao
import com.example.freestride.data.local.PlannedRouteEntity
import com.example.freestride.data.local.PrivacyZoneDao
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.SportType
import com.example.freestride.location.TrackingStateHolder
import com.example.freestride.ui.planner.PlannerUiState
import com.example.freestride.ui.planner.RoutePlannerViewModel
import com.example.freestride.ui.planner.SearchStatus
import com.example.freestride.util.HttpFetch
import com.example.freestride.util.HttpReply
import com.example.freestride.util.LatLon
import com.example.freestride.util.LegKind
import com.example.freestride.util.LoopPlanning
import com.example.freestride.util.LoopTarget
import com.example.freestride.util.PlaceSearch
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RouteGpx
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RoutePreferences
import com.example.freestride.util.RouteServices
import com.example.freestride.util.SurfacePreference
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.UnknownHostException

class RoutePlannerViewModelTest {
    private val a = 48.0 to 2.0
    private val b = 48.01 to 2.0
    private val c = 48.02 to 2.01

    private val emptyStore = object : DataStore<Preferences> {
        override val data: Flow<Preferences> = flowOf(emptyPreferences())
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = transform(emptyPreferences())
    }

    private class FakeRoutes : PlannedRouteDao {
        val stored = MutableStateFlow(emptyList<PlannedRouteEntity>())
        override fun observeAll() = stored
        override suspend fun upsert(route: PlannedRouteEntity): Long {
            val id = if (route.id != 0L) route.id else (stored.value.maxOfOrNull { it.id } ?: 0L) + 1
            stored.value = stored.value.filter { it.id != id } + route.copy(id = id)
            return id
        }
        override suspend fun deleteById(id: Long) {
            stored.value = stored.value.filter { it.id != id }
        }
    }

    private class FakeZones(val zones: List<PrivacyZoneEntity> = emptyList()) : PrivacyZoneDao {
        override fun observeAllZones() = flowOf(zones)
        override suspend fun getAllZonesOnce() = zones
        override suspend fun insertZone(zone: PrivacyZoneEntity) = 0L
        override suspend fun deleteZoneById(id: Long) = Unit
    }

    /** One extra point per leg marks it as snapped: east of the line on foot, west by bike. */
    private fun answer(body: String?): HttpReply {
        val request = JSONObject(body!!)
        val stops = request.getJSONArray("locations").let { all ->
            List(all.length()) { all.getJSONObject(it).getDouble("lat") to all.getJSONObject(it).getDouble("lon") }
        }
        fun trip(side: Double) = JSONObject().put(
            "legs",
            JSONArray(stops.zipWithNext { p, q ->
                JSONObject().put("shape", PolylineEncoder.encode(listOf(p, p.first to p.second + side, q), factor = 1e6))
            })
        )
        val side = if (request.getString("costing") == "bicycle") -0.001 else 0.001
        val other = JSONArray().apply { if (stops.size == 2) put(JSONObject().put("trip", trip(side * 2))) }
        return HttpReply(200, JSONObject().put("trip", trip(side)).put("alternates", other).toString())
    }

    private fun planner(
        routes: PlannedRouteDao = FakeRoutes(),
        zones: PrivacyZoneDao = FakeZones(),
        guide: MutableStateFlow<List<RouteLeg>> = MutableStateFlow(emptyList()),
        tiles: suspend (String) -> IntArray = { IntArray(256 * 256) { 0x800000 } },
        fetch: HttpFetch = { _, body -> answer(body) },
        search: HttpFetch = { _, _ -> throw UnknownHostException("offline") },
        tracking: TrackingStateHolder = TrackingStateHolder(),
        test: suspend (RoutePlannerViewModel) -> Unit
    ) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            test(
                RoutePlannerViewModel(
                    routes, zones, RouteServices(0L, tiles, fetch), PlaceSearch(search),
                    UserPreferencesRepository(emptyStore), tracking, guide, scope
                )
            )
        } finally {
            scope.cancel()
        }
    }

    private suspend fun RoutePlannerViewModel.await(condition: (PlannerUiState) -> Boolean) =
        withTimeout(10_000) { state.first(condition) }

    @Test
    fun aLateAnswerCannotUndoAnUndo() {
        val gate = CompletableDeferred<Unit>()
        planner(fetch = { _, body -> gate.await(); answer(body) }) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            vm.addWaypoint(c)
            delay(600) // the request is now waiting for its answer
            vm.undo()
            gate.complete(Unit)
            val draft = vm.await { !it.draft.isRouting }.draft
            assertEquals(listOf(a, b), draft.waypoints)
            assertEquals(listOf(LegKind.SNAPPED), draft.legs.map { it.kind })
        }
    }

    @Test
    fun switchingToRideReroutesEvenWithAWalkingAnswerOnItsWay() {
        val gate = CompletableDeferred<Unit>()
        planner(fetch = { _, body -> if ("pedestrian" in body!!) gate.await(); answer(body) }) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            delay(600)
            vm.setSport(SportType.RIDE)
            gate.complete(Unit)
            val leg = vm.await { !it.draft.isRouting }.draft.legs.single()
            assertEquals("must be the bike path", 1.999, leg.points[1].second, 1e-9)
        }
    }

    @Test
    fun loopsBackMovesBothEndsAndUndoesClear() = planner { vm ->
        vm.addWaypoint(a)
        vm.addWaypoint(b)
        vm.loopBack()
        assertTrue(vm.state.value.draft.isLoop)
        vm.loopBack()
        assertEquals("already closed", 3, vm.state.value.draft.waypoints.size)
        vm.moveWaypoint(0, c)
        assertEquals(listOf(c, b, c), vm.state.value.draft.waypoints)
        vm.clear()
        assertTrue(vm.state.value.draft.waypoints.isEmpty())
        vm.undo()
        assertEquals(listOf(c, b, c), vm.state.value.draft.waypoints)
    }

    @Test
    fun offlineLegsAreStraightAndRetryable() {
        var online = false
        planner(fetch = { _, body -> if (online) answer(body) else throw UnknownHostException("offline") }) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            val offline = vm.await { it.draft.has(LegKind.OFFLINE) }
            assertEquals(listOf(a, b), offline.draft.points)
            assertTrue("distance and time still work", offline.draft.distanceMeters > 1_000 && offline.durationMillis > 0)
            online = true
            vm.retryRouting()
            assertEquals(LegKind.SNAPPED, vm.await { !it.draft.isRouting }.draft.legs.single().kind)
            assertTrue(vm.await { it.gainMeters != null }.currentElevations.isNotEmpty())
        }
    }

    @Test
    fun savingAgainAfterUndoUpdatesTheSameRouteAndOpeningNeedsNoNetwork() {
        val routes = FakeRoutes()
        planner(routes = routes) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            vm.addWaypoint(c)
            vm.await { !it.draft.isRouting }
            vm.save("Morning")
            assertFalse(vm.state.value.hasUnsavedChanges)
            vm.undo()
            vm.await { !it.draft.isRouting }
            vm.save("Shorter")
            assertEquals(listOf("Shorter"), routes.stored.value.map { it.name })
        }
        planner(routes = routes, fetch = { _, _ -> throw UnknownHostException("offline") }) { vm ->
            vm.open(routes.stored.value.single())
            val draft = vm.state.value.draft
            assertEquals(LegKind.SNAPPED, draft.legs.single().kind)
            vm.addWaypoint(c)
            val edited = vm.await { !it.draft.isRouting }.draft
            assertEquals("the stored part keeps its path", listOf(LegKind.SNAPPED, LegKind.OFFLINE), edited.legs.map { it.kind })
        }
    }

    @Test
    fun exportTrimsPrivacyZonesAndKeepsAltitudesAligned() {
        val points = List(11) { 48.0 + it * 0.001 to 2.0 }
        val route = PlannedRouteEntity(
            1, "Home", "RUN", RouteCodec.encodePoints(listOf(points.first(), points.last())),
            RouteCodec.encodeLegs(listOf(RouteLeg(points, LegKind.FIXED))),
            RouteCodec.encodeElevations(List(11) { 100.0 + it * 10 }), 1_100.0, 100.0, 0L
        )
        val home = PrivacyZoneEntity(name = "Home", latitude = 48.0, longitude = 2.0, radiusMeters = 250.0)
        planner(zones = FakeZones(listOf(home))) { vm ->
            val gpx = RouteGpx.parse(vm.buildGpx(route).byteInputStream())!!
            assertEquals(48.003, gpx.points.first().first, 1e-6)
            assertEquals(8, gpx.points.size)
            assertEquals(130.0, gpx.altitudes.first()!!, 0.2)
            assertEquals(200.0, gpx.altitudes.last()!!, 0.2)
        }
    }

    @Test
    fun followLoadsTheGuideAndItsSport() {
        val guide = MutableStateFlow(emptyList<RouteLeg>())
        val legs = listOf(RouteLeg.straight(a, b, LegKind.STRAIGHT))
        planner(guide = guide) { vm ->
            vm.follow(legs, SportType.HIKE)
            assertEquals("the map can tell straight lines from paths", legs, guide.value)
        }
    }

    @Test
    fun searchKeepsOnlyTheLastQueryAndReportsFailure() {
        val asked = mutableListOf<String>()
        var online = true
        val place = """{"features":[{"geometry":{"coordinates":[2.0,48.0]},"properties":{"name":"Lyon","country":"France"}}]}"""
        planner(search = { url, _ -> asked += url; if (online) HttpReply(200, place) else throw UnknownHostException("offline") }) { vm ->
            vm.search("ly", null, "fr")
            vm.search("lyon", null, "fr")
            val found = withTimeout(5_000) { vm.search.first { it.status == SearchStatus.DONE } }
            assertEquals("Lyon", found.places.single().name)
            assertEquals("typing on cancels the earlier search", 1, asked.size)
            online = false
            vm.search("paris", null, "fr")
            withTimeout(5_000) { vm.search.first { it.status == SearchStatus.FAILED } }
            vm.search("", null, "fr")
            assertEquals(SearchStatus.IDLE, vm.search.value.status)
        }
    }

    @Test
    fun aPlaceBecomesStartStopOrDestination() {
        val tracking = TrackingStateHolder().apply { update { it.copy(currentLatitude = a.first, currentLongitude = a.second) } }
        planner(tracking = tracking) { vm ->
            vm.setDestination(c)
            assertEquals("starts where the user is", listOf(a, c), vm.state.value.draft.waypoints)
            vm.addStop(b)
            assertEquals(listOf(a, b, c), vm.state.value.draft.waypoints)
            val d = 47.99 to 2.0
            vm.setStart(d)
            val draft = vm.await { !it.draft.isRouting }.draft
            assertEquals(listOf(d, a, b, c), draft.waypoints)
            assertTrue(draft.legs.all { it.kind == LegKind.SNAPPED })
        }
        planner(tracking = tracking) { vm ->
            vm.startFromCurrentLocation()
            assertEquals(listOf(a), vm.state.value.draft.waypoints)
        }
    }

    @Test
    fun outAndBackMovesAndDeletesBothPasses() = planner { vm ->
        listOf(a, b, c).forEach(vm::addWaypoint)
        vm.await { !it.draft.isRouting }
        vm.outAndBack()
        val there = vm.state.value.draft
        assertEquals(listOf(a, b, c, b, a), there.waypoints)
        assertFalse("on foot the same path leads back", there.isRouting)
        assertEquals(there.points, there.points.reversed())
        val d = 48.01 to 2.02
        vm.moveWaypoint(1, d)
        assertEquals(listOf(a, d, c, d, a), vm.state.value.draft.waypoints)
        vm.deleteWaypoint(2)
        assertEquals("no stop follows itself", listOf(a, d, a), vm.state.value.draft.waypoints)
        vm.deleteWaypoint(0)
        val end = vm.state.value.draft
        assertEquals(listOf(d), end.waypoints)
        assertTrue(end.legs.isEmpty())
    }

    @Test
    fun aRideLooksForItsOwnWayBack() = planner { vm ->
        vm.setSport(SportType.RIDE)
        vm.addWaypoint(a)
        vm.addWaypoint(b)
        vm.await { !it.draft.isRouting }
        vm.reverse()
        assertTrue(vm.state.value.draft.isRouting)
        val leg = vm.await { !it.draft.isRouting }.draft.legs.single()
        assertEquals(b to a, leg.points.first() to leg.points.last())
    }

    @Test
    fun drawingsKeepTheirShapeWhateverThePreferences() = planner { vm ->
        val line = listOf(a, 48.003 to 2.004, b)
        vm.addDrawing(line)
        vm.addDrawing(listOf(48.0101 to 2.0, c)) // starts 11 m from the last point, so it continues from there
        assertEquals(listOf(a, b, c), vm.state.value.draft.waypoints)
        vm.setPreferences(RoutePreferences(SurfacePreference.PAVED_ROAD))
        vm.reverse()
        val draft = vm.state.value.draft
        assertEquals(listOf(LegKind.FIXED, LegKind.FIXED), draft.legs.map { it.kind })
        assertEquals(line.reversed(), draft.legs[1].points)
    }

    @Test
    fun preferencesRerouteAndUndoBringsBoth() = planner { vm ->
        vm.addWaypoint(a)
        vm.addWaypoint(b)
        val before = vm.await { !it.draft.isRouting }.draft
        vm.setPreferences(RoutePreferences(SurfacePreference.UNPAVED))
        assertTrue(vm.state.value.draft.isRouting)
        vm.await { !it.draft.isRouting }
        vm.undo()
        assertEquals(before, vm.state.value.draft)
    }

    @Test
    fun anotherWayCanBeChosenAndUndone() = planner { vm ->
        vm.addWaypoint(a)
        vm.addWaypoint(b)
        vm.setDetailsOpen(true)
        val ways = vm.await { it.currentAlternatives.size == 2 }.currentAlternatives
        assertTrue(ways.all { it.climb != null })
        vm.chooseAlternative(ways[1])
        val chosen = vm.state.value
        assertEquals(ways[1].legs, chosen.draft.legs)
        assertEquals("the choice stays on offer", 2, chosen.currentAlternatives.size)
        vm.addWaypoint(c)
        assertTrue(vm.state.value.currentAlternatives.isEmpty())
    }

    @Test
    fun onlineAMissingPathIsAGapAndNeverAStraightLine() {
        // Beyond b there is only water
        val fetch: HttpFetch = { _, body -> if ("48.02" in body!!) HttpReply(400, """{"error_code":442}""") else answer(body) }
        planner(fetch = fetch) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            val before = vm.await { !it.draft.isRouting }.draft
            vm.addWaypoint(c)
            val draft = vm.await { !it.draft.isRouting }.draft
            assertEquals("the path so far stays", listOf(LegKind.SNAPPED, LegKind.NO_PATH), draft.legs.map { it.kind })
            assertEquals(before.points, draft.points)
            assertEquals(before.distanceMeters, draft.distanceMeters, 1e-6)
            assertFalse("neither saved nor followed", draft.isComplete)
            vm.deleteWaypoint(2)
            assertTrue(vm.state.value.draft.isComplete)
        }
    }

    @Test
    fun aTapClosesAStretchThatIsTooLong() {
        // The server refuses the whole way at once
        val fetch: HttpFetch = { _, body -> if ("48.01" in body!!) answer(body) else HttpReply(400, """{"error_code":154}""") }
        planner(fetch = fetch) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(c)
            assertTrue(vm.await { !it.draft.isRouting }.draft.has(LegKind.TOO_FAR))
            vm.addWaypoint(b)
            val draft = vm.await { !it.draft.isRouting }.draft
            assertEquals(listOf(a, b, c), draft.waypoints)
            assertTrue(draft.isComplete)
        }
    }

    @Test
    fun anUnusableAnswerIsAGapThatCanBeRetried() {
        var isBusy = true
        planner(fetch = { _, body -> if (isBusy) HttpReply(503, "") else answer(body) }) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            val draft = vm.await { !it.draft.isRouting }.draft
            assertEquals(listOf(LegKind.UNAVAILABLE), draft.legs.map { it.kind })
            assertEquals(emptyList<LatLon>(), draft.points)
            isBusy = false
            vm.retryRouting()
            assertEquals(LegKind.SNAPPED, vm.await { !it.draft.isRouting }.draft.legs.single().kind)
        }
    }

    @Test
    fun withSnappingOffLinesAreStraightOnPurpose() = planner(fetch = { _, _ -> error("nobody asked for a path") }) { vm ->
        vm.toggleSnap()
        vm.addWaypoint(a)
        vm.addWaypoint(b)
        val draft = vm.state.value.draft
        assertEquals(listOf(LegKind.STRAIGHT), draft.legs.map { it.kind })
        assertEquals(listOf(a, b), draft.points)
        assertTrue(draft.isComplete)
    }

    @Test
    fun aSportWithAPathFillsTheGapOfOneWithout() {
        val fetch: HttpFetch = { _, body -> if ("pedestrian" in body!!) HttpReply(400, """{"error_code":442}""") else answer(body) }
        planner(fetch = fetch) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            assertTrue(vm.await { !it.draft.isRouting }.draft.has(LegKind.NO_PATH))
            vm.setSport(SportType.RIDE)
            assertEquals(LegKind.SNAPPED, vm.await { !it.draft.isRouting }.draft.legs.single().kind)
        }
    }

    @Test
    fun loopsAreFoundRankedAndEditable() = planner { vm ->
        vm.addWaypoint(a)
        vm.createLoops(LoopTarget(5_000.0, 100.0), RoutePreferences(SurfacePreference.TRAIL))
        assertTrue(vm.state.value.loopSearch!!.isRunning)
        val state = vm.await { it.loopSearch == null }
        assertEquals(LoopPlanning.LOOP_COUNT, state.currentAlternatives.size)
        assertEquals("the best one is shown", state.currentAlternatives.first().legs, state.draft.legs)
        assertTrue(state.draft.isLoop)
        assertEquals(a, state.draft.waypoints.first())
        assertEquals(5_000.0, state.draft.distanceMeters, 750.0)
        vm.addWaypoint(b)
        val edited = vm.await { !it.draft.isRouting }.draft
        assertTrue("a new point goes into the loop", edited.isLoop && b in edited.waypoints)
        assertEquals(LoopTarget(5_000.0, 100.0), edited.loop)
        vm.deleteWaypoint(0)
        val opened = vm.state.value.draft
        assertEquals("no loop any more", null, opened.loop)
        assertEquals(SurfacePreference.UNPAVED, opened.preferences.surface)
    }

    @Test
    fun anotherSportLooksForNewLoopsAndUndoBringsTheOldOneBack() = planner { vm ->
        vm.addWaypoint(a)
        vm.createLoops(LoopTarget(90_000.0), RoutePreferences())
        val walked = vm.await { it.loopSearch == null }.draft
        assertEquals("no longer than was tried on foot", 60_000.0, walked.loop!!.distanceMeters, 0.0)
        vm.setSport(SportType.RIDE)
        assertTrue(vm.state.value.loopSearch!!.isRunning)
        vm.await { it.loopSearch == null && it.draft.isLoop }
        vm.undo()
        assertEquals(walked, vm.state.value.draft)
    }

    @Test
    fun aStoppedLoopSearchStaysStopped() {
        val gate = CompletableDeferred<Unit>()
        planner(fetch = { _, body -> gate.await(); answer(body) }) { vm ->
            vm.addWaypoint(a)
            vm.createLoops(LoopTarget(5_000.0), RoutePreferences())
            delay(600)
            vm.stopLoopSearch()
            gate.complete(Unit)
            delay(200)
            assertEquals(null, vm.state.value.loopSearch)
            assertTrue(vm.state.value.draft.legs.isEmpty())
        }
    }

    @Test
    fun aLoopSavedDuringTheSearchIsNotReplaced() = planner(routes = FakeRoutes()) { vm ->
        vm.addWaypoint(a)
        vm.createLoops(LoopTarget(5_000.0, 100.0), RoutePreferences())
        val first = vm.await { it.hasRoute }
        assertTrue("still searching", first.loopSearch != null)
        val stored = vm.save("First")
        delay(500)
        assertEquals(first.draft.legs, stored.legs)
        assertEquals(stored, vm.state.value.draft)
        assertEquals(null, vm.state.value.loopSearch)
    }

    @Test
    fun aFailedLoopSearchSaysWhyAndCanBeRetried() {
        var online = false
        planner(fetch = { _, body -> if (online) answer(body) else throw UnknownHostException("offline") }) { vm ->
            vm.addWaypoint(a)
            vm.createLoops(LoopTarget(5_000.0), RoutePreferences())
            assertEquals(R.string.loop_failed, vm.await { it.loopSearch?.isRunning == false }.loopSearch!!.failure)
            online = true
            vm.retryLoops()
            assertTrue(vm.await { it.loopSearch == null }.draft.isLoop)
        }
        planner(fetch = { _, _ -> HttpReply(400, """{"error_code":171}""") }) { vm ->
            vm.addWaypoint(a)
            vm.createLoops(LoopTarget(5_000.0), RoutePreferences())
            assertEquals(R.string.loop_none, vm.await { it.loopSearch?.isRunning == false }.loopSearch!!.failure)
        }
    }

    @Test
    fun aSavedRouteBringsItsSettingsBack() {
        val routes = FakeRoutes()
        planner(routes = routes) { vm ->
            vm.addWaypoint(a)
            vm.createLoops(LoopTarget(5_000.0, 50.0), RoutePreferences(SurfacePreference.GRAVEL))
            vm.await { it.loopSearch == null }
            vm.save("Loop")
            vm.clear()
            vm.setSport(SportType.RIDE)
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            vm.setPreferences(RoutePreferences(SurfacePreference.UNPAVED, avoidBusyRoads = true))
            vm.await { !it.draft.isRouting }
            vm.save("Ride")
            vm.setPreferences(RoutePreferences())
            vm.await { !it.draft.isRouting }
            assertTrue("settings are part of the route", vm.state.value.hasUnsavedChanges)
        }
        planner(routes = routes, fetch = { _, _ -> throw UnknownHostException("offline") }) { vm ->
            fun open(name: String): PlannerUiState {
                vm.open(routes.stored.value.single { it.name == name })
                return vm.state.value
            }
            assertEquals(LoopTarget(5_000.0, 50.0), open("Loop").draft.loop)
            assertEquals(SurfacePreference.GRAVEL, vm.state.value.draft.preferences.surface)
            assertEquals(RoutePreferences(SurfacePreference.UNPAVED, true), open("Ride").draft.preferences)
            assertFalse(vm.state.value.hasUnsavedChanges)
            // As stored before settings existed
            routes.stored.value = routes.stored.value.map { it.copy(settings = null) }
            val old = open("Ride")
            assertEquals(RoutePreferences(), old.draft.preferences)
            assertEquals("its path is kept", listOf(LegKind.SNAPPED), old.draft.legs.map { it.kind })
            assertFalse(old.hasUnsavedChanges)
        }
    }
}
