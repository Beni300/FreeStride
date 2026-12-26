package com.example.freestride

import com.example.freestride.data.model.SportType
import com.example.freestride.ui.planner.parseNumber
import com.example.freestride.util.ElevationSummary
import com.example.freestride.util.HttpFetch
import com.example.freestride.util.HttpReply
import com.example.freestride.util.LatLon
import com.example.freestride.util.LegKind
import com.example.freestride.util.LoopPlanning
import com.example.freestride.util.LoopTarget
import com.example.freestride.util.PlaceSearch
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.RouteAlternative
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RouteGpx
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RoutePlanning
import com.example.freestride.util.RoutePreferences
import com.example.freestride.util.RouteServices
import com.example.freestride.util.SurfaceMix
import com.example.freestride.util.SurfacePreference
import com.example.freestride.util.SurfaceType
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale

class RoutePlanningTest {
    private val a = 48.0 to 2.0
    private val b = 48.01 to 2.0
    private val c = 48.02 to 2.01
    private val noTiles: suspend (String) -> IntArray = { throw UnknownHostException("offline") }

    private val walk = RouteServices.costing(SportType.WALK, RoutePreferences())
    private val ride = RouteServices.costing(SportType.RIDE, RoutePreferences())

    /** Answers like the routing server: 400 if a stop is at [badLat], else one dog-leg per pair of stops. */
    private fun fakeServer(bodies: MutableList<JSONObject>, badLat: Double? = null, alternates: Int = 0): HttpFetch = { _, body ->
        val request = JSONObject(body!!).also { bodies += it }
        val stops = request.getJSONArray("locations").let { all ->
            List(all.length()) { all.getJSONObject(it).getDouble("lat") to all.getJSONObject(it).getDouble("lon") }
        }
        fun trip(bend: Double) = JSONObject().put(
            "legs",
            JSONArray(stops.zipWithNext { p, q ->
                val mid = (p.first + q.first) / 2 to p.second + bend
                JSONObject().put("shape", PolylineEncoder.encode(listOf(p, mid, q), factor = 1e6))
            })
        )
        when {
            stops.size > 10 -> HttpReply(400, """{"error_code":150}""")
            stops.any { it.first == badLat } -> HttpReply(400, """{"error_code":171}""")
            else -> HttpReply(
                200,
                JSONObject().put("trip", trip(0.001))
                    .put("alternates", JSONArray(List(alternates) { JSONObject().put("trip", trip(0.002 * (it + 1))) }))
                    .toString()
            )
        }
    }

    @Test
    fun snapsEachLegAndAnswersRepeatsFromTheCache() = runBlocking {
        val bodies = mutableListOf<JSONObject>()
        val services = RouteServices(0L, noTiles, fakeServer(bodies))
        val legs = services.route(walk, listOf(a, b, c))
        assertEquals(listOf(LegKind.SNAPPED, LegKind.SNAPPED), legs.map { it.kind })
        assertEquals(listOf(a, 48.005 to 2.001, b), legs[0].points)
        assertEquals(legs, services.route(RouteServices.costing(SportType.RUN, RoutePreferences()), listOf(a, b, c)))
        assertEquals("running and walking share their paths", 1, bodies.size)
        services.route(ride, listOf(a, b))
        assertEquals("bicycle", bodies.last().getString("costing"))
    }

    @Test
    fun everyOfferedPreferenceAsksForOtherPaths() {
        for (sport in listOf(SportType.RUN, SportType.HIKE, SportType.RIDE)) {
            val offered = RouteServices.surfaceChoices(sport, isLoop = false).flatMap { surface ->
                listOf(false, true).filter { !it || RouteServices.canAvoidBusyRoads(sport, surface) }
                    .map { RouteServices.costing(sport, RoutePreferences(surface, it)) }
            }
            assertEquals("no switch without an effect for $sport", offered.size, offered.distinct().size)
        }
        val request = RouteServices.routeRequest(RouteServices.costing(SportType.RIDE, RoutePreferences(SurfacePreference.PAVED_PATH)), listOf(a, b))
        val options = request.getJSONObject("costing_options").getJSONObject("bicycle")
        assertEquals("Road", options.getString("bicycle_type"))
        assertEquals(0.0, options.getDouble("use_roads"), 0.0)
    }

    @Test
    fun offersTheOtherWaysBetweenTwoStops() = runBlocking {
        val services = RouteServices(0L, noTiles, fakeServer(mutableListOf(), alternates = 2))
        val best = services.route(walk, listOf(a, b)).single()
        val ways = services.alternatives(walk, a, b)
        assertEquals(best, ways.first())
        assertEquals("the same way is not offered twice", 3, ways.distinct().size)
        assertEquals(emptyList<RouteLeg>(), services.alternatives(ride, a, b))
    }

    @Test
    fun addsUpSurfacesAndBusyRoads() = runBlocking {
        val line = listOf(a, b, 48.03 to 2.0)
        val reply = JSONObject().put("shape", PolylineEncoder.encode(line, factor = 1e6)).put(
            "edges",
            JSONArray(
                """[{"surface":"paved_smooth","use":"road","road_class":"primary","begin_shape_index":0,"end_shape_index":1},
                    {"surface":"compacted","use":"track","road_class":"service_other","begin_shape_index":1,"end_shape_index":2}]"""
            )
        ).toString()
        var requests = 0
        val services = RouteServices(0L, noTiles) { _, _ -> requests++; HttpReply(200, reply) }
        val mix = services.surfaceMix(walk, line)!!
        assertEquals(1_112.0, mix.meters.getValue(SurfaceType.PAVED_ROAD), 2.0)
        assertEquals(2_224.0, mix.meters.getValue(SurfaceType.GRAVEL), 3.0)
        assertEquals(mix.meters.getValue(SurfaceType.PAVED_ROAD), mix.busyMeters, 0.01)
        services.surfaceMix(walk, line)
        assertEquals(1, requests)
    }

    @Test
    fun loopsAreClosedAndTouchTheStart() {
        val ring = LoopPlanning.circle(a, 90, 10_000.0)
        assertEquals(6, ring.size)
        assertEquals(a, ring.first())
        assertEquals(a, ring.last())
        assertTrue("the loop lies east of the start", ring.drop(1).dropLast(1).all { it.second > a.second })
        val fine = LoopPlanning.circle(a, 90, 10_000.0, count = 200)
        assertEquals(10_000.0, RoutePlanning.cumulativeMeters(fine).last(), 20.0)
        assertTrue("no longitude past 180", LoopPlanning.circle(0.0 to 179.99, 90, 60_000.0).all { it.second in -180.0..180.0 })
    }

    @Test
    fun deadEndsAreCutOffTheLoop() {
        fun leg(vararg points: LatLon) = RouteLeg(points.toList(), LegKind.SNAPPED)
        val via = 48.0 to 2.05
        val d = 48.01 to 2.05
        val trimmed = LoopPlanning.trimSpurs(listOf(leg(a, b, d, via), leg(via, d, c), leg(c, a)))
        assertEquals(listOf(listOf(a, b, d), listOf(d, c), listOf(c, a)), trimmed.map { it.points })
        assertEquals("a whole leg can be a dead end", listOf(listOf(a, b), listOf(b, c)), LoopPlanning.trimSpurs(listOf(leg(a, b), leg(b, d), leg(d, b, c))).map { it.points })
        // The way in passes the via, turns around a small block behind it, and comes back past the via without a point there
        val (e, f, g) = listOf(48.0101 to 2.0501, 48.0112 to 2.0501, 48.0112 to 2.0512)
        val between = 48.01005 to 2.05005
        val withTurn = LoopPlanning.trimSpurs(listOf(leg(a, b, d, between), leg(between, e, f, g, e, d, c), leg(c, a)))
        assertEquals(listOf(listOf(a, b, d), listOf(d, c), listOf(c, a)), withTurn.map { it.points })
        assertEquals(1.0, LoopPlanning.repeatedShare(listOf(a, b, a)), 1e-9)
        assertEquals(0.0, LoopPlanning.repeatedShare(listOf(a, b, c, a)), 1e-9)
    }

    @Test
    fun aLoopOfTheWrongLengthIsCorrectedOnce() = runBlocking {
        val bodies = mutableListOf<JSONObject>()
        val services = RouteServices(0L, noTiles) { _, body ->
            val stops = JSONObject(body!!).also { bodies += it }.getJSONArray("locations")
                .let { all -> List(all.length()) { all.getJSONObject(it).getDouble("lat") to all.getJSONObject(it).getDouble("lon") } }
            // Straight lines, so every loop is shorter than the usual detour expects
            val legs = stops.zipWithNext { p, q -> JSONObject().put("shape", PolylineEncoder.encode(listOf(p, q), factor = 1e6)) }
            HttpReply(200, JSONObject().put("trip", JSONObject().put("legs", JSONArray(legs))).toString())
        }
        val loop = services.loop(walk, a, 0, 10_000.0)!!
        assertEquals(10_000.0, loop.sumOf { RoutePlanning.cumulativeMeters(it.points).last() }, 100.0)
        assertEquals(2, bodies.size)
        val locations = bodies[0].getJSONArray("locations")
        assertEquals("break_through", locations.getJSONObject(1).getString("type"))
        assertTrue(!locations.getJSONObject(0).has("type"))
        assertNull(RouteServices(0L, noTiles) { _, _ -> throw UnknownHostException("offline") }.loop(walk, a, 0, 10_000.0))
        assertEquals(emptyList<RouteLeg>(), RouteServices(0L, noTiles) { _, _ -> HttpReply(400, """{"error_code":171}""") }.loop(walk, a, 0, 10_000.0))
    }

    @Test
    fun theNextHeadingLearnsFromMeasuredClimbs() {
        val forecast = LoopPlanning.forecastCircles(a, 10_000.0).keys.associateWith { it * 1.0 } // 0 to 330 m
        assertEquals("no target tries all sides", 0, LoopPlanning.nextHeading(emptySet(), null, null, emptyMap()))
        assertEquals(330, LoopPlanning.nextHeading(emptySet(), 900.0, forecast, emptyMap()))
        assertEquals("only half of the forecast came true", 210, LoopPlanning.nextHeading(setOf(300), 100.0, forecast, mapOf(300 to 150.0)))
    }

    @Test
    fun loopsAreRankedByWhatWasAskedFor() {
        fun loop(meters: Double, climb: Double, trail: Double) = RouteAlternative(
            listOf(a, b, a), listOf(RouteLeg(listOf(a, 48.0 + meters / 111_195.0 to 2.0), LegKind.SNAPPED)),
            ElevationSummary(climb, climb), SurfaceMix(mapOf(SurfaceType.TRAIL to trail * meters))
        )
        val flat = loop(10_000.0, 20.0, 0.1)
        val hilly = loop(9_500.0, 300.0, 0.2)
        val trail = loop(10_800.0, 100.0, 0.9)
        val tooLong = loop(20_000.0, 300.0, 1.0)
        val all = listOf(tooLong, trail, hilly, flat)
        assertEquals(listOf(flat, hilly, trail, tooLong), LoopPlanning.rank(all, LoopTarget(10_000.0), SurfacePreference.MIXED))
        assertEquals(hilly, LoopPlanning.rank(all, LoopTarget(10_000.0, 320.0), SurfacePreference.MIXED).first())
        assertEquals(trail, LoopPlanning.rank(all, LoopTarget(10_000.0), SurfacePreference.TRAIL).first())
    }

    @Test
    fun numbersAreReadInEveryScript() {
        assertEquals(listOf(12.5, 12.5, 12.5, 7.0), listOf("12.5", "12,5", "\u0661\u0662\u066b\u0665", " 7 ").map { parseNumber(it) })
        assertEquals(listOf(null, null, null, null), listOf("", "-3", "abc", "1.2.3").map { parseNumber(it) })
    }

    /** The kind of a leg when the server gives this answer. */
    private fun kindFor(answer: () -> HttpReply): LegKind = runBlocking {
        RouteServices(0L, noTiles) { _, _ -> answer() }.route(walk, listOf(a, b)).single().kind
    }

    @Test
    fun onlyAMissingNetworkGivesAStraightLine() {
        for (code in listOf(170, 171, 442)) assertEquals(LegKind.NO_PATH, kindFor { HttpReply(400, """{"error_code":$code}""") })
        assertEquals(LegKind.TOO_FAR, kindFor { HttpReply(400, """{"error_code":154}""") })
        val unusable = listOf(HttpReply(429, """{"error":"slow down"}"""), HttpReply(502, ""), HttpReply(200, "<html>busy</html>"), HttpReply(400, "{}"))
        unusable.forEach { reply -> assertEquals("${reply.code}", LegKind.UNAVAILABLE, kindFor { reply }) }
        val whileOnline = listOf(SocketTimeoutException(), SocketException("Connection reset"), ConnectException("failed to connect: ECONNREFUSED (Connection refused)"))
        whileOnline.forEach { error -> assertEquals("$error", LegKind.UNAVAILABLE, kindFor { throw error }) }
        assertEquals(LegKind.OFFLINE, kindFor { throw UnknownHostException() })
        assertEquals(LegKind.OFFLINE, kindFor { throw ConnectException("Network is unreachable") })
        assertEquals("a kind is a gap or a straight line, never both", emptyList<LegKind>(), LegKind.entries.filter { it.isGap && it.isStraight })
    }

    @Test
    fun gapsAreNeitherDrawnNorMeasured() {
        val d = 48.03 to 2.0
        val e = 48.04 to 2.0
        fun leg(p: LatLon, q: LatLon, kind: LegKind) = RouteLeg(listOf(p, q), kind)
        val legs = listOf(leg(a, b, LegKind.SNAPPED), leg(b, c, LegKind.NO_PATH), leg(c, d, LegKind.FIXED), leg(d, e, LegKind.OFFLINE))
        assertEquals(listOf(listOf(a, b), listOf(c, d)), RoutePlanning.runs(legs) { it == LegKind.SNAPPED || it == LegKind.FIXED })
        assertEquals(listOf(listOf(d, e)), RoutePlanning.runs(legs) { it.isStraight })
        val measured = listOf(listOf(a, b), listOf(c, d, e)).sumOf { RoutePlanning.cumulativeMeters(it).last() }
        assertEquals(measured, RoutePlanning.lengthMeters(legs), 1e-6)
        assertEquals(0.0, RoutePlanning.lengthMeters(listOf(legs[1])), 0.0)
        assertEquals(emptyList<LatLon>(), RoutePlanning.joinLegs(listOf(legs[1])))
    }

    @Test
    fun everyRequestForbidsFerriesAndCarTrains() {
        for (sport in listOf(SportType.RUN, SportType.RIDE, SportType.WALK, SportType.HIKE)) for (surface in SurfacePreference.entries)
            for (avoidBusy in listOf(false, true)) for (isLoop in listOf(false, true)) {
                val costing = RouteServices.costing(sport, RoutePreferences(surface, avoidBusy))
                val request = RouteServices.routeRequest(costing, listOf(a, b, c, a), isLoop)
                val options = request.getJSONObject("costing_options").getJSONObject(costing.name)
                assertEquals(true, options.get("exclude_ferries"))
                assertEquals(0.0, options.getDouble("use_ferry"), 0.0)
                assertEquals(0.0, options.getDouble("use_rail_ferry"), 0.0)
                val stops = request.getJSONArray("locations")
                assertTrue((0 until stops.length()).all { stops.getJSONObject(it).getJSONObject("search_filter").getBoolean("exclude_ferry") })
                assertEquals("without them nobody notices a car train", "maneuvers", request.getString("directions_type"))
            }
    }

    /** One way per entry of [ferries]: null uses no ferry, else the text in its leg says so. */
    private fun ferryServer(vararg ferries: String?): HttpFetch = { _, body ->
        val stops = JSONObject(body!!).getJSONArray("locations")
            .let { all -> List(all.length()) { all.getJSONObject(it).getDouble("lat") to all.getJSONObject(it).getDouble("lon") } }
        val trips = ferries.mapIndexed { i, ferry ->
            JSONObject().put("trip", JSONObject().put("legs", JSONArray(stops.zipWithNext { p, q ->
                JSONObject(ferry ?: "{}").put("shape", PolylineEncoder.encode(listOf(p, p.first to p.second + 0.001 * (i + 1), q), factor = 1e6))
            })))
        }
        HttpReply(200, trips.first().put("alternates", JSONArray(trips.drop(1))).toString())
    }

    @Test
    fun aWayOverAFerryIsNoWay() = runBlocking {
        val boat = """{"summary":{"has_ferry":true}}"""
        val carTrain = """{"summary":{"has_ferry":false},"maneuvers":[{"type":1},{"type":28},{"type":29}]}"""
        for (ferry in listOf(boat, carTrain)) {
            val only = RouteServices(0L, noTiles, ferryServer(ferry))
            assertEquals(listOf(RouteLeg.straight(a, b, LegKind.NO_PATH)), only.route(walk, listOf(a, b)))
            assertEquals("no loop either", emptyList<RouteLeg>(), only.loop(walk, a, 0, 10_000.0))
            val services = RouteServices(0L, noTiles, ferryServer(ferry, null, ferry, null))
            val best = services.route(ride, listOf(a, b)).single()
            assertEquals(LegKind.SNAPPED, best.kind)
            assertEquals("the first way on land", 2.002, best.points[1].second, 1e-9)
            assertEquals(2, services.alternatives(ride, a, b).size)
        }
    }

    @Test
    fun theMostUnpavedWayComesFirstUnlessItIsALongDetour() = runBlocking {
        assertEquals(listOf(1, 0), RoutePlanning.unpavedOrder(listOf(10_000.0, 12_000.0), listOf(500.0, 6_000.0), listOf(0.0, 2_000.0)))
        assertEquals("one percent is not worth half the way again", listOf(0, 1), RoutePlanning.unpavedOrder(listOf(10_000.0, 15_000.0), listOf(500.0, 900.0), listOf(0.0, 0.0)))
        assertEquals("the order of the server decides ties", listOf(0, 1, 2), RoutePlanning.unpavedOrder(List(3) { 10_000.0 }, List(3) { 0.0 }, List(3) { 0.0 }))
        assertEquals("without unpaved ground, rather a quiet road", listOf(1, 0), RoutePlanning.unpavedOrder(listOf(28_300.0, 28_900.0), listOf(0.0, 0.0), listOf(16_400.0, 9_200.0)))

        val unpaved = RouteServices.costing(SportType.RIDE, RoutePreferences(SurfacePreference.UNPAVED, avoidBusyRoads = true))
        assertEquals("Mountain", unpaved.options["bicycle_type"])
        assertEquals(listOf(0.0, 0.0, 1.0), listOf("avoid_bad_surfaces", "use_roads", "use_hills").map { unpaved.options[it] })
        // The way that bends the most is the one off the road
        var canMeasure = true
        val router = fakeServer(mutableListOf(), alternates = 2)
        fun services() = RouteServices(0L, noTiles) { url, body ->
            if ("trace_attributes" !in url) router(url, body)
            else if (!canMeasure) HttpReply(500, "")
            else {
                val shape = JSONObject(body!!).getString("encoded_polyline")
                val surface = if (PolylineEncoder.decode(shape, 1e6)[1].second > 2.0035) "gravel" else "paved"
                HttpReply(200, JSONObject().put("shape", shape).put(
                    "edges", JSONArray("""[{"surface":"$surface","use":"track","begin_shape_index":0,"end_shape_index":2}]""")
                ).toString())
            }
        }
        fun bends(legs: List<RouteLeg>) = legs.map { it.points[1].second }
        for (costing in listOf(unpaved, RouteServices.costing(SportType.HIKE, RoutePreferences(SurfacePreference.UNPAVED)))) {
            val ranked = services()
            assertEquals(listOf(2.004), bends(ranked.route(costing, listOf(a, b))))
            assertEquals(listOf(2.004, 2.001, 2.002), bends(ranked.alternatives(costing, a, b)))
        }
        assertEquals("other surfaces keep the best way of the server", listOf(2.001), bends(services().route(ride, listOf(a, b))))
        canMeasure = false
        assertEquals(listOf(2.001), bends(services().route(unpaved, listOf(a, b))))
    }

    @Test
    fun aMostlyPavedRideIsAlsoLookedForWithoutHills() = runBlocking {
        // With hills all ways are paved, without them the server knows a gravel one
        val asked = mutableListOf<Boolean>()
        val services = RouteServices(0L, noTiles) { url, body ->
            val request = JSONObject(body!!)
            if ("trace_attributes" in url) {
                val shape = request.getString("encoded_polyline")
                val surface = if (PolylineEncoder.decode(shape, 1e6)[1].second > 2.0035) "gravel" else "paved"
                HttpReply(200, JSONObject().put("shape", shape).put(
                    "edges", JSONArray("""[{"surface":"$surface","use":"track","begin_shape_index":0,"end_shape_index":2}]""")
                ).toString())
            } else {
                val hasHills = request.getJSONObject("costing_options").getJSONObject("bicycle").has("use_hills")
                asked += hasHills
                fakeServer(mutableListOf(), alternates = if (hasHills) 1 else 2)(url, body)
            }
        }
        val unpaved = RouteServices.costing(SportType.RIDE, RoutePreferences(SurfacePreference.UNPAVED))
        assertEquals(2.004, services.route(unpaved, listOf(a, b)).single().points[1].second, 1e-9)
        assertEquals(listOf(2.004, 2.001, 2.002), services.alternatives(unpaved, a, b).map { it.points[1].second })
        assertEquals(listOf(true, false), asked)
    }

    @Test
    fun readsPlacesAndMergesDuplicates() {
        fun place(lat: Double, info: String) = """{"geometry":{"coordinates":[2.37,$lat]},"properties":{$info}}"""
        val station = """"name":"Gare de Lyon","city":"Paris","state":"Ile-de-France","country":"France""""
        val body = """{"features":[${place(48.844, station)},${place(48.845, station)},
            ${place(48.8, """"street":"Rue de Lyon","housenumber":"4","city":"Paris","country":"France"""")},${place(1.0, """"country":"France"""")}]}"""
        val places = PlaceSearch.parse(body)
        assertEquals(listOf("Gare de Lyon" to "Paris, France", "Rue de Lyon 4" to "Paris, France"), places.map { it.name to it.detail })
        assertEquals(48.844 to 2.37, places[0].point)
    }

    @Test
    fun deletingAndMovingStopsKeepsTheOtherLegs() {
        val legs = listOf(RouteLeg(listOf(a, b), LegKind.SNAPPED), RouteLeg(listOf(b, c), LegKind.FIXED))
        val d = 48.03 to 2.0
        val fresh = { p: LatLon, q: LatLon -> RouteLeg.straight(p, q, LegKind.PENDING) }
        assertEquals(listOf(fresh(d, b), legs[1]), RoutePlanning.relink(listOf(a, b, c), legs, listOf(d, b, c), fresh))
        assertEquals(listOf(fresh(a, c)), RoutePlanning.relink(listOf(a, b, c), legs, listOf(a, c), fresh))
        assertEquals("a drawn line is never split", 1, RoutePlanning.insertIndex(listOf(a, b, c), legs, 48.015 to 2.005))
        assertEquals(3, RoutePlanning.insertIndex(listOf(a, b, c), legs.map { it.copy(kind = LegKind.FIXED) }, d))
    }

    @Test
    fun aSpotOnTheElevationProfileIsFoundOnTheRoute() {
        val half = RoutePlanning.pointAt(listOf(a, 48.001 to 2.0, b), 0.5)!!
        assertEquals("by distance, not by point", 48.005, half.first, 1e-6)
        assertEquals(15.0, RoutePlanning.elevationAt(listOf(0.0, 10.0, 20.0), 0.75), 1e-9)
        assertEquals(20.0, RoutePlanning.elevationAt(listOf(0.0, 10.0, 20.0), 1.0), 1e-9)
    }

    @Test
    fun oneUnreachableStopOnlyLosesItsOwnLegs() = runBlocking {
        val services = RouteServices(0L, noTiles, fakeServer(mutableListOf(), badLat = 48.02))
        val d = 48.03 to 2.0
        val e = 48.04 to 2.0
        val legs = services.route(walk, listOf(a, b, c, d, e))
        assertEquals(
            listOf(LegKind.SNAPPED, LegKind.NO_PATH, LegKind.NO_PATH, LegKind.SNAPPED),
            legs.map { it.kind }
        )
        assertEquals(listOf(b, c), legs[1].points)
    }

    @Test
    fun offlineGivesStraightLinesAndIsNotCached() = runBlocking {
        var online = false
        val server = fakeServer(mutableListOf())
        val services = RouteServices(0L, noTiles) { url, body -> if (online) server(url, body) else throw UnknownHostException("offline") }
        assertEquals(listOf(RouteLeg.straight(a, b, LegKind.OFFLINE)), services.route(walk, listOf(a, b)))
        assertNull(services.elevationProfile(listOf(a, b)))
        online = true
        assertEquals(LegKind.SNAPPED, services.route(walk, listOf(a, b)).single().kind)
    }

    @Test
    fun moreStopsThanOneRequestAllowsKeepEveryLeg() = runBlocking {
        val stops = List(26) { 48.0 + it * 0.01 to 2.0 }
        val legs = RouteServices(0L, noTiles, fakeServer(mutableListOf())).route(walk, stops)
        assertEquals(25, legs.size)
        assertEquals(stops.last(), legs.last().points.last())
    }

    @Test
    fun urlsUseLatinDigitsInEveryLanguage() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            val body = RouteServices.routeRequest(walk, listOf(48.5 to 2.25, -1.0 to -3.5)).toString()
            assertTrue(body, body.contains("48.5") && body.contains("-3.5"))
            val url = PlaceSearch.searchUrl("K\u00f6ln Dom", 48.5 to 2.25, "ar")
            assertTrue(url, url.endsWith("?q=K%C3%B6ln+Dom&limit=10&lang=default&lat=48.50&lon=2.25"))
            assertTrue(RouteGpx.build("x", "RUN", listOf(a, b), listOf(1.5, 2.0)).contains("""lat="48.000000""""))
            assertEquals(listOf(1.5, 2.0), RouteCodec.decodeElevations(RouteCodec.encodeElevations(listOf(1.5, 2.0))))
        } finally {
            Locale.setDefault(before)
        }
    }

    @Test
    fun savedLegsKeepEveryPointAndKind() {
        val long = List(1_200) { 48.0 + it * 1e-4 to 2.0 + (it % 7) * 1e-4 }
        val legs = listOf(RouteLeg(long, LegKind.FIXED), RouteLeg.straight(long.last(), a, LegKind.OFFLINE))
        val back = RouteCodec.decodeLegs(RouteCodec.encodeLegs(legs))
        assertEquals(legs.map { it.kind }, back.map { it.kind })
        assertEquals(1_200, back[0].points.size)
        back[0].points.zip(long).forEach { (x, y) ->
            assertEquals(y.first, x.first, 1e-5)
            assertEquals(y.second, x.second, 1e-5)
        }
    }

    @Test
    fun gpxRoundTripKeepsNamePointsAndAltitudes() {
        val points: List<LatLon> = List(1_500) { 46.0 + it * 1e-4 to 7.0 }
        val altitudes = List(1_500) { 500.0 + it }
        val xml = RouteGpx.build("Tom & Jerry's <loop>", "HIKE", points, altitudes)
        val back = RouteGpx.parse(xml.byteInputStream())!!
        assertEquals("Tom & Jerry's <loop>", back.name)
        assertEquals("HIKE", back.type)
        assertEquals(1_500, back.points.size)
        assertEquals(points.last().first, back.points.last().first, 1e-6)
        assertEquals(altitudes, back.altitudes)
        val flat = RouteGpx.parse(RouteGpx.build("x", "RUN", points, null).byteInputStream())!!
        assertTrue("unknown altitude must not become 0 m", flat.altitudes.all { it == null })
        assertEquals(emptyList<Double>(), RoutePlanning.evenAltitudes(flat.points, flat.altitudes))
    }

    @Test
    fun readsRouteFilesInFileOrderAndSkipsBadPoints() {
        val gpx = """<?xml version="1.0"?><gpx><metadata><name>File</name></metadata>
            <wpt lat="1" lon="1"><name>Cafe</name></wpt>
            <rte><name>Lake</name>
              <rtept lat="47.2" lon="8.1"><ele>400</ele><name>Start</name></rtept>
              <rtept lat="999" lon="8.2"><ele>1</ele></rtept>
              <rtept lat="47.1" lon="8.3"/>
              <rtept lat="47.3" lon="8.4"><ele>450</ele></rtept>
            </rte></gpx>"""
        val route = RouteGpx.parse(gpx.byteInputStream())!!
        assertEquals("Lake", route.name)
        assertEquals(listOf(47.2 to 8.1, 47.1 to 8.3, 47.3 to 8.4), route.points)
        assertEquals(listOf(400.0, null, 450.0), route.altitudes)
        assertNull(RouteGpx.parse("<gpx></gpx>".byteInputStream()))
    }

    @Test
    fun elevationSamplesLineUpWithTheRoute() {
        val points = listOf(a, b, c)
        val samples = RoutePlanning.sampleEvenly(points)
        assertEquals("one about every 20 m", 122, samples.size)
        assertEquals(a, samples.first())
        assertEquals(c.first, samples.last().first, 1e-9)
        val climb = List(100) { it * 1.0 }
        val at = RoutePlanning.altitudesAt(points, climb)!!
        assertEquals(0.0, at.first(), 1e-9)
        assertEquals(99.0, at.last(), 1e-9)
        assertEquals("terrain noise is not climbing", 0.0, RoutePlanning.elevationGainMeters(List(50) { 30.0 + (it % 2) * 4 }), 0.0)
        assertTrue(RoutePlanning.elevationGainMeters(climb) > 90.0)
    }

    @Test
    fun readsTerrainTilesAlongTheRoute() = runBlocking {
        val urls = mutableListOf<String>()
        // Terrarium colours: red * 256 + green + blue / 256 - 32768. Here every tile is 1,234.5 m high.
        val plateau = IntArray(256 * 256) { (0xFF shl 24) or (132 shl 16) or (210 shl 8) or 128 }
        val services = RouteServices(0L, { urls += it; plateau }) { _, _ -> throw IOException("no routing") }
        val heights = services.elevationProfile(listOf(a, b, c))!!
        assertTrue(heights.all { it == 1_234.5 })
        assertEquals(urls.distinct(), urls)
        services.elevationProfile(listOf(a, b, c))
        assertEquals("tiles are reused", urls.distinct(), urls)
        urls.clear()
        services.elevationProfile(listOf(48.0 to 2.0, 44.0 to 7.0))
        assertTrue("a long route stays cheap: ${urls.size}", urls.size in 1..12)
        assertEquals(RouteServices.TilePixel("1/1/0", 0, 255), RouteServices.TilePixel.of(0.001 to 0.0, 1))
    }

    @Test
    fun aBuildingIsSmoothedAwayButAHillIsNot() {
        val street = List(100) { if (it in 40..42) 60.0 else 30.0 }
        val smooth = RoutePlanning.smoothTerrain(street, 2_000.0)
        assertTrue(smooth.max() < 40.0)
        val hill = RoutePlanning.smoothTerrain(List(100) { it * 2.0 }, 2_000.0)
        assertTrue(RoutePlanning.elevationGainMeters(hill) > 180.0)
    }

    @Test
    fun sparseAltitudesSurviveImportAndExport() {
        val points = listOf(46.686 to 7.8632, 46.689 to 7.87, 46.695 to 7.876, 46.699 to 7.885)
        val altitudes = listOf(566.0, 600.0, 820.0, 1_000.0)
        val back = RoutePlanning.altitudesAt(points, RoutePlanning.evenAltitudes(points, altitudes))!!
        altitudes.zip(back) { expected, actual -> assertEquals(expected, actual, 2.0) }
    }

    @Test
    fun durationDependsOnSportAndClimb() {
        fun minutes(sport: SportType, gain: Double = 0.0) =
            RoutePlanning.estimateDurationMillis(sport, 10_000.0, gain) / 60_000
        assertEquals(60, minutes(SportType.RUN))
        assertEquals(30, minutes(SportType.RIDE))
        assertEquals(120, minutes(SportType.WALK))
        assertEquals(150, minutes(SportType.HIKE))
        assertEquals(210, minutes(SportType.HIKE, gain = 600.0))
    }
}
