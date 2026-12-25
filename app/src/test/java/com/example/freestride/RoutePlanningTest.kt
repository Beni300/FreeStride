package com.example.freestride

import com.example.freestride.data.model.SportType
import com.example.freestride.util.HttpReply
import com.example.freestride.util.LatLon
import com.example.freestride.util.LegKind
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RouteGpx
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RoutePlanning
import com.example.freestride.util.RouteServices
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.Locale

class RoutePlanningTest {
    private val a = 48.0 to 2.0
    private val b = 48.01 to 2.0
    private val c = 48.02 to 2.01
    private val noTiles: suspend (String) -> IntArray = { throw IOException("offline") }

    /** Answers like the routing server: 400 if a stop is [badLat], else one dog-leg per pair of stops. */
    private fun fakeServer(urls: MutableList<String>, badLat: String? = null): suspend (String) -> HttpReply = { url ->
        urls += url
        val stops = url.substringAfter("driving/").substringBefore('?').split(';')
        if (badLat != null && stops.any { it.endsWith(",$badLat") }) {
            HttpReply(400, """{"code":"NoSegment"}""")
        } else {
            val points = stops.map { s -> s.split(',').let { it[1].toDouble() to it[0].toDouble() } }
            val legs = points.zipWithNext { p, q ->
                val mid = (p.first + q.first) / 2 to p.second + 0.001
                val g = listOf(listOf(p, mid), listOf(mid, q), listOf(q, q))
                    .joinToString(",") { """{"geometry":"${PolylineEncoder.encode(it).replace("\\", "\\\\")}"}""" }
                """{"steps":[$g]}"""
            }
            HttpReply(200, """{"code":"Ok","routes":[{"legs":[${legs.joinToString(",")}]}]}""")
        }
    }

    @Test
    fun snapsEachLegAndAnswersRepeatsFromTheCache() = runBlocking {
        val urls = mutableListOf<String>()
        val services = RouteServices(0L, noTiles, fakeServer(urls))
        val legs = services.route(SportType.RUN, listOf(a, b, c))
        assertEquals(listOf(LegKind.SNAPPED, LegKind.SNAPPED), legs.map { it.kind })
        assertEquals(3, legs[0].points.size)
        assertEquals(legs, services.route(SportType.HIKE, listOf(a, b, c)))
        assertEquals("walking sports share one profile", 1, urls.size)
        services.route(SportType.RIDE, listOf(a, b))
        assertTrue(urls.last().contains("routed-bike"))
    }

    @Test
    fun oneUnreachableStopOnlyStraightensItsOwnLegs() = runBlocking {
        val services = RouteServices(0L, noTiles, fakeServer(mutableListOf(), badLat = "48.02000"))
        val d = 48.03 to 2.0
        val e = 48.04 to 2.0
        val legs = services.route(SportType.RUN, listOf(a, b, c, d, e))
        assertEquals(
            listOf(LegKind.SNAPPED, LegKind.STRAIGHT, LegKind.STRAIGHT, LegKind.SNAPPED),
            legs.map { it.kind }
        )
        assertEquals(listOf(b, c), legs[1].points)
    }

    @Test
    fun offlineGivesStraightLinesAndIsNotCached() = runBlocking {
        var online = false
        val server = fakeServer(mutableListOf())
        val services = RouteServices(0L, noTiles) { if (online) server(it) else throw IOException("offline") }
        assertEquals(listOf(RouteLeg.straight(a, b, LegKind.OFFLINE)), services.route(SportType.RUN, listOf(a, b)))
        assertNull(services.elevationProfile(listOf(a, b)))
        online = true
        assertEquals(LegKind.SNAPPED, services.route(SportType.RUN, listOf(a, b)).single().kind)
    }

    @Test
    fun aBrokenReplyFallsBackToStraightLines() = runBlocking {
        val services = RouteServices(0L, noTiles) { HttpReply(200, "<html>busy</html>") }
        assertEquals(LegKind.OFFLINE, services.route(SportType.RUN, listOf(a, b)).single().kind)
        assertNull(services.elevationProfile(listOf(a, b)))
    }

    @Test
    fun moreStopsThanOneRequestAllowsKeepEveryLeg() = runBlocking {
        val stops = List(26) { 48.0 + it * 0.01 to 2.0 }
        val legs = RouteServices(0L, noTiles, fakeServer(mutableListOf())).route(SportType.RUN, stops)
        assertEquals(25, legs.size)
        assertEquals(stops.last(), legs.last().points.last())
    }

    @Test
    fun urlsUseLatinDigitsInEveryLanguage() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG-u-nu-arab"))
            val url = RouteServices.routingUrl("routed-foot", listOf(48.5 to 2.25, -1.0 to -3.5))
            assertTrue(url, url.contains("/2.25000,48.50000;-3.50000,-1.00000?"))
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
        val services = RouteServices(0L, { urls += it; plateau }) { throw IOException("no routing") }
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
