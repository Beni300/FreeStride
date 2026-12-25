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
import com.example.freestride.util.HttpReply
import com.example.freestride.util.LatLon
import com.example.freestride.util.LegKind
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RouteGpx
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RouteServices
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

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
    private fun answer(url: String): HttpReply {
        val side = if ("routed-bike" in url) -0.001 else 0.001
        val stops = url.substringAfter("driving/").substringBefore('?').split(';')
            .map { s -> s.split(',').let { it[1].toDouble() to it[0].toDouble() } }
        val legs = stops.zipWithNext { p, q ->
            val line = PolylineEncoder.encode(listOf(p, p.first to p.second + side, q)).replace("\\", "\\\\")
            """{"steps":[{"geometry":"$line"}]}"""
        }
        return HttpReply(200, """{"routes":[{"legs":$legs}]}""")
    }

    private fun planner(
        routes: PlannedRouteDao = FakeRoutes(),
        zones: PrivacyZoneDao = FakeZones(),
        guide: MutableStateFlow<List<LatLon>> = MutableStateFlow(emptyList()),
        tiles: suspend (String) -> IntArray = { IntArray(256 * 256) { 0x800000 } },
        fetch: suspend (String) -> HttpReply = { answer(it) },
        test: suspend (RoutePlannerViewModel) -> Unit
    ) = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            test(
                RoutePlannerViewModel(
                    routes, zones, RouteServices(0L, tiles, fetch), UserPreferencesRepository(emptyStore), TrackingStateHolder(), guide, scope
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
        planner(fetch = { gate.await(); answer(it) }) { vm ->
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
        planner(fetch = { if ("routed-foot" in it) gate.await(); answer(it) }) { vm ->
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
        planner(fetch = { if (online) answer(it) else throw IOException("offline") }) { vm ->
            vm.addWaypoint(a)
            vm.addWaypoint(b)
            val offline = vm.await { it.draft.hasOfflineLegs }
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
        planner(routes = routes, fetch = { throw IOException("offline") }) { vm ->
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
        val guide = MutableStateFlow(emptyList<LatLon>())
        planner(guide = guide) { vm ->
            vm.follow(listOf(a, b), SportType.HIKE)
            assertEquals(listOf(a, b), guide.value)
        }
    }
}
