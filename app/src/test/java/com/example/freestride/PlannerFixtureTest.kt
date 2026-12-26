package com.example.freestride

import com.example.freestride.ui.planner.RoutePlannerViewModel
import com.example.freestride.util.LatLon
import com.example.freestride.util.LegKind
import com.example.freestride.util.LoopPlanning
import com.example.freestride.util.LoopTarget
import com.example.freestride.util.RouteCodec
import com.example.freestride.util.RouteLeg
import com.example.freestride.util.RoutePlanning
import com.example.freestride.util.RoutePreferences
import com.example.freestride.util.RouteServices
import com.example.freestride.util.SurfacePreference
import com.example.freestride.util.SurfaceType
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The planner rules both apps share, in `shared/fixtures/planner.json`. See the README there for how to accept new values. */
class PlannerFixtureTest {
    private val file = listOf(File("../shared/fixtures"), File("shared/fixtures")).first { it.isDirectory }.resolve("planner.json")

    @Test
    fun plannerRulesMatchTheSharedExpectations() {
        val actual = JSONObject()
            .put("surfaceTypes", surfaceTypes())
            .put("choices", choices())
            .put("settings", settings())
            .put("loops", loops())
            .put("trimSpurs", trimSpurs())
            .put("legKinds", legKinds())
            .put("unpavedOrders", unpavedOrders())
        if (System.getenv("FREESTRIDE_WRITE_FIXTURES") == "1") file.writeText(actual.toString(2) + "\n")
        assertSame(file.path, JSONObject(file.readText()), actual)
    }

    private fun surfaceTypes() = JSONArray(
        listOf("paved_smooth", "paved", "paved_rough", "compacted", "gravel", "dirt", "path", "impassable", "").flatMap { surface ->
            listOf("road", "living_street", "cycleway", "footway", "path", "track", "ferry").map { use ->
                JSONObject().put("surface", surface).put("use", use).put("type", SurfaceType.of(surface, use)?.name ?: JSONObject.NULL)
            }
        }
    )

    private fun choices() = JSONArray(
        RoutePlannerViewModel.PLANNER_SPORTS.flatMap { sport ->
            listOf(false, true).flatMap { isLoop ->
                RouteServices.surfaceChoices(sport, isLoop).flatMap { surface ->
                    listOf(false, true).filter { !it || RouteServices.canAvoidBusyRoads(sport, surface) }.map { avoidBusy ->
                        val costing = RouteServices.costing(sport, RoutePreferences(surface, avoidBusy))
                        JSONObject().put("sport", sport.name).put("isLoop", isLoop).put("surface", surface.name)
                            .put("avoidBusyRoads", avoidBusy).put("costing", costing.name).put("options", JSONObject(costing.options))
                    }
                }
            }
        }
    )

    private fun settings(): JSONArray {
        val texts = listOf(
            RouteCodec.encodeSettings(RoutePreferences(), null),
            RouteCodec.encodeSettings(RoutePreferences(SurfacePreference.UNPAVED, true), null),
            RouteCodec.encodeSettings(RoutePreferences(SurfacePreference.TRAIL), LoopTarget(12_500.0)),
            RouteCodec.encodeSettings(RoutePreferences(SurfacePreference.GRAVEL), LoopTarget(16_093.44, 0.0)),
            """{"surface":"LAVA","loopMeters":-1}""", "broken", null
        )
        return JSONArray(
            texts.map { text ->
                val (preferences, loop) = RouteCodec.decodeSettings(text)
                JSONObject().put("text", text ?: JSONObject.NULL)
                    .put("surface", preferences.surface.name).put("avoidBusyRoads", preferences.avoidBusyRoads)
                    .put("loopMeters", loop?.distanceMeters ?: JSONObject.NULL).put("climbMeters", loop?.climbMeters ?: JSONObject.NULL)
            }
        )
    }

    private fun loops() = JSONArray(
        listOf(Triple(46.948 to 7.447, 0, 10_000.0), Triple(-33.86 to 151.21, 240, 60_000.0), Triple(0.0 to 179.99, 90, 5_000.0)).map { (start, heading, meters) ->
            JSONObject().put("start", points(listOf(start))).put("heading", heading).put("circleMeters", meters)
                .put("stops", points(LoopPlanning.circle(start, heading, meters)))
        }
    )

    private fun trimSpurs(): JSONObject {
        val (a, b, c, d) = listOf(48.0 to 2.0, 48.01 to 2.0, 48.02 to 2.01, 48.01 to 2.05)
        val via = 48.0 to 2.05
        val (e, f, g) = listOf(47.9999 to 2.0501, 47.9988 to 2.0501, 47.9988 to 2.0512) // a small turn behind the via
        val legs = listOf(listOf(a, b, d, via), listOf(via, e, f, g, e, via, d, c), listOf(c, a))
        val trimmed = LoopPlanning.trimSpurs(legs.map { RouteLeg(it, LegKind.SNAPPED) }).map { it.points }
        assertEquals(3, trimmed.size)
        return JSONObject().put("legs", JSONArray(legs.map(::points))).put("trimmed", JSONArray(trimmed.map(::points)))
    }

    private fun legKinds() = JSONArray(
        LegKind.entries.map {
            JSONObject().put("code", it.code.toString()).put("isGap", it.isGap).put("isStraight", it.isStraight).put("isRetryable", it.isRetryable)
        }
    )

    /** The first three are ways the server really offered around Zurich. */
    private fun unpavedOrders() = JSONArray(
        listOf(
            Triple(listOf(19_500.0, 19_800.0, 20_600.0), listOf(2_730.0, 1_584.0, 4_944.0), listOf(8_775.0, 5_742.0, 3_090.0)),
            Triple(listOf(16_200.0, 16_700.0, 17_400.0), listOf(0.0, 1_002.0, 2_784.0), listOf(10_044.0, 3_006.0, 6_612.0)),
            Triple(listOf(28_300.0, 28_900.0), listOf(0.0, 0.0), listOf(16_400.0, 9_200.0)),
            Triple(listOf(10_000.0, 30_000.0), listOf(0.0, 20_000.0), listOf(0.0, 0.0))
        ).map { (meters, unpaved, busy) ->
            JSONObject().put("meters", JSONArray(meters)).put("unpavedMeters", JSONArray(unpaved)).put("busyMeters", JSONArray(busy))
                .put("order", JSONArray(RoutePlanning.unpavedOrder(meters, unpaved, busy)))
        }
    )

    /** Rounded to 7 decimals, about a centimetre, so both platforms agree. */
    private fun points(points: List<LatLon>) = JSONArray(points.map { JSONArray(listOf(round(it.first), round(it.second))) })

    private fun round(value: Double) = Math.round(value * 1e7) / 1e7
}
