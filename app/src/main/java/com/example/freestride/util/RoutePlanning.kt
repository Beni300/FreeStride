package com.example.freestride.util

import com.example.freestride.data.model.SportType
import org.json.JSONObject
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

typealias LatLon = Pair<Double, Double>

enum class LegKind(val code: Char) {
    PENDING('P'), // straight for now, waiting for the routing service
    SNAPPED('S'),
    STRAIGHT('L'), // straight on purpose: snapping is off
    NO_PATH('N'), // a gap: this sport has no path here, or only a ferry
    TOO_FAR('D'), // a gap: the stops are too far apart for the routing service
    UNAVAILABLE('U'), // a gap: online, but the routing service gave no usable answer; worth a retry
    OFFLINE('O'), // straight because there is no network; worth a retry
    FIXED('F'); // imported geometry, never re-routed

    /** Nothing leads from one end to the other, so nothing is drawn or measured there. */
    val isGap: Boolean get() = this == NO_PATH || this == TOO_FAR || this == UNAVAILABLE
    val isStraight: Boolean get() = this == STRAIGHT || this == OFFLINE
    val isRetryable: Boolean get() = this == OFFLINE || this == UNAVAILABLE
}

data class RouteLeg(val points: List<LatLon>, val kind: LegKind) {
    companion object {
        fun straight(from: LatLon, to: LatLon, kind: LegKind) = RouteLeg(listOf(from, to), kind)
    }
}

object RoutePlanning {
    private const val MAX_PROFILE_SAMPLES = 400
    private const val SAMPLE_SPACING_METERS = 20.0
    private const val SMOOTHING_METERS = 100.0

    /** Smaller rises are mostly buildings and trees in the terrain model, not climbing. */
    private const val ELEVATION_HYSTERESIS_METERS = 5.0

    /** Without the gaps. */
    fun joinLegs(legs: List<RouteLeg>): List<LatLon> {
        val out = ArrayList<LatLon>()
        legs.forEach { leg -> if (!leg.kind.isGap) leg.points.forEach { if (out.lastOrNull() != it) out.add(it) } }
        return out
    }

    /** Without the gaps, which [joinLegs] would bridge. */
    fun lengthMeters(legs: List<RouteLeg>): Double = runs(legs) { !it.isGap }.sumOf { cumulativeMeters(it).last() }

    /** The lines of neighbouring legs whose kind is [wanted]. */
    fun runs(legs: List<RouteLeg>, wanted: (LegKind) -> Boolean): List<List<LatLon>> {
        val runs = ArrayList<List<RouteLeg>>()
        var run = ArrayList<RouteLeg>()
        for (leg in legs) {
            if (wanted(leg.kind)) run.add(leg)
            else if (run.isNotEmpty()) {
                runs.add(run)
                run = ArrayList()
            }
        }
        if (run.isNotEmpty()) runs.add(run)
        return runs.map(::joinLegs)
    }

    /**
     * The order of several ways for someone who wants unpaved ground, best first: each percent of unpaved ground is
     * worth a detour of two percent, or four percent of busy roads. The lists belong together by index.
     */
    fun unpavedOrder(meters: List<Double>, unpavedMeters: List<Double>, busyMeters: List<Double>): List<Int> {
        val shortest = meters.minOrNull() ?: return emptyList()
        return meters.indices.sortedBy {
            (meters[it] / shortest - 1.0) / 2 + (busyMeters[it] / 4 - unpavedMeters[it]) / meters[it]
        }
    }

    fun cumulativeMeters(points: List<LatLon>): DoubleArray {
        val out = DoubleArray(points.size)
        for (i in 1 until points.size) {
            out[i] = out[i - 1] + WorkoutMetricsCalculator.haversineMeters(
                points[i - 1].first, points[i - 1].second, points[i].first, points[i].second
            )
        }
        return out
    }

    /** Linear interpolation of [values], known at the ascending [positions]. */
    fun interpolate(positions: DoubleArray, values: DoubleArray, at: Double): Double {
        val found = positions.binarySearch(at)
        if (found >= 0) return values[found]
        val next = -found - 1
        if (next == 0) return values.first()
        if (next == positions.size) return values.last()
        val span = positions[next] - positions[next - 1]
        val t = if (span > 0.0) (at - positions[next - 1]) / span else 0.0
        return values[next - 1] + (values[next] - values[next - 1]) * t
    }

    private fun evenPositions(total: Double, count: Int) = DoubleArray(count) { total * it / (count - 1) }

    private fun sampleCount(totalMeters: Double) = (totalMeters / SAMPLE_SPACING_METERS).toInt().coerceIn(2, MAX_PROFILE_SAMPLES)

    /** Points spread evenly by distance, start and end included. */
    fun sampleEvenly(points: List<LatLon>): List<LatLon> {
        if (points.size < 2) return points
        val along = cumulativeMeters(points)
        val lat = DoubleArray(points.size) { points[it].first }
        val lon = DoubleArray(points.size) { points[it].second }
        return evenPositions(along.last(), sampleCount(along.last())).map { interpolate(along, lat, it) to interpolate(along, lon, it) }
    }

    /** Turns altitudes known at some of [points] (null = unknown) into evenly spaced ones; empty if too few are known. */
    fun evenAltitudes(points: List<LatLon>, altitudes: List<Double?>): List<Double> {
        val known = altitudes.indices.filter { altitudes[it] != null }
        if (known.size < 2) return emptyList()
        val along = cumulativeMeters(points)
        val positions = DoubleArray(known.size) { along[known[it]] }
        val values = DoubleArray(known.size) { altitudes[known[it]]!! }
        return evenPositions(along.last(), sampleCount(along.last())).map { interpolate(positions, values, it) }
    }

    /** Altitude for each of [points] from evenly spaced [elevations]; null when there are none. */
    fun altitudesAt(points: List<LatLon>, elevations: List<Double>): List<Double>? {
        if (elevations.size < 2 || points.size < 2) return null
        val along = cumulativeMeters(points)
        val positions = evenPositions(along.last(), elevations.size)
        val values = elevations.toDoubleArray()
        return along.map { interpolate(positions, values, it) }
    }

    /** Averages evenly spaced terrain heights over about 100 m each way, which removes the bumps of buildings. */
    fun smoothTerrain(heights: List<Double>, totalMeters: Double): List<Double> {
        if (heights.size < 3) return heights
        val reach = (SMOOTHING_METERS / (totalMeters / heights.lastIndex)).roundToInt().coerceAtLeast(1)
        return heights.indices.map { i ->
            heights.subList((i - reach).coerceAtLeast(0), (i + reach).coerceAtMost(heights.lastIndex) + 1).average()
        }
    }

    fun elevationGainMeters(elevations: List<Double>): Double = climbing(elevations).gainMeters

    fun climbing(elevations: List<Double>): ElevationSummary =
        WorkoutMetricsCalculator.calculateElevationSummary(elevations, ELEVATION_HYSTERESIS_METERS)

    /** The place at [fraction] (0 to 1) of the way along [points]. */
    fun pointAt(points: List<LatLon>, fraction: Double): LatLon? {
        if (points.size < 2) return points.firstOrNull()
        val along = cumulativeMeters(points)
        val at = along.last() * fraction.coerceIn(0.0, 1.0)
        return interpolate(along, DoubleArray(points.size) { points[it].first }, at) to
            interpolate(along, DoubleArray(points.size) { points[it].second }, at)
    }

    /** Height at [fraction] of the way along evenly spaced [elevations]. */
    fun elevationAt(elevations: List<Double>, fraction: Double): Double {
        val at = fraction.coerceIn(0.0, 1.0) * elevations.lastIndex
        val i = floor(at).toInt().coerceAtMost(elevations.lastIndex)
        val next = (i + 1).coerceAtMost(elevations.lastIndex)
        return elevations[i] + (elevations[next] - elevations[i]) * (at - i)
    }

    /** Legs for [new] stops: a leg whose two ends did not change keeps its path, the rest come from [newLeg]. */
    fun relink(old: List<LatLon>, legs: List<RouteLeg>, new: List<LatLon>, newLeg: (LatLon, LatLon) -> RouteLeg): List<RouteLeg> {
        val spare = old.zipWithNext().zip(legs).toMutableList()
        return new.zipWithNext { from, to ->
            val i = spare.indexOfFirst { it.first == from to to }
            if (i >= 0) spare.removeAt(i).second else newLeg(from, to)
        }
    }

    /** Where a new stop adds the least detour. Never inside an imported or drawn line, which it would replace. */
    fun insertIndex(waypoints: List<LatLon>, legs: List<RouteLeg>, stop: LatLon): Int {
        fun meters(a: LatLon, b: LatLon) = WorkoutMetricsCalculator.haversineMeters(a.first, a.second, b.first, b.second)
        val leg = legs.indices.filter { legs[it].kind != LegKind.FIXED }.minByOrNull { i ->
            meters(waypoints[i], stop) + meters(stop, waypoints[i + 1]) - meters(waypoints[i], waypoints[i + 1])
        } ?: return waypoints.size
        return leg + 1
    }

    /** Flat-ground time plus climbing time (Naismith's rule, with speeds per sport). */
    fun estimateDurationMillis(sport: SportType, distanceMeters: Double, gainMeters: Double): Long {
        val (flatKmh, climbMetersPerHour) = when (sport) {
            SportType.RUN -> 10.0 to 1_000.0
            SportType.RIDE -> 20.0 to 700.0
            SportType.WALK -> 5.0 to 600.0
            else -> 4.0 to 600.0
        }
        val hours = distanceMeters / 1000.0 / flatKmh + gainMeters / climbMetersPerHour
        return (hours * 3_600_000.0).toLong()
    }
}

/** Text form of a route's parts for the database. Encoded polylines never contain a line break. */
object RouteCodec {
    fun encodePoints(points: List<LatLon>): String = PolylineEncoder.encode(points, Int.MAX_VALUE)

    fun encodeLegs(legs: List<RouteLeg>): String = legs.joinToString("\n") { it.kind.code + encodePoints(it.points) }

    fun decodeLegs(text: String): List<RouteLeg> = text.split("\n").mapNotNull { line ->
        val kind = LegKind.entries.firstOrNull { it.code == line.firstOrNull() } ?: return@mapNotNull null
        RouteLeg(PolylineEncoder.decode(line.drop(1)), kind)
    }

    fun encodeElevations(elevations: List<Double>): String =
        elevations.joinToString(",") { String.format(Locale.US, "%.1f", it) }

    fun decodeElevations(text: String): List<Double> = text.split(",").mapNotNull { it.toDoubleOrNull() }

    fun encodeSettings(preferences: RoutePreferences, loop: LoopTarget?): String = JSONObject()
        .put("surface", preferences.surface.name)
        .put("avoidBusyRoads", preferences.avoidBusyRoads)
        .apply {
            if (loop != null) put("loopMeters", loop.distanceMeters)
            if (loop?.climbMeters != null) put("climbMeters", loop.climbMeters)
        }
        .toString()

    /** Null and unreadable [text] mean the defaults: routes saved before version 6 have none. */
    fun decodeSettings(text: String?): Pair<RoutePreferences, LoopTarget?> {
        val json = runCatching { JSONObject(text!!) }.getOrNull() ?: return RoutePreferences() to null
        val surface = SurfacePreference.entries.firstOrNull { it.name == json.optString("surface") } ?: SurfacePreference.MIXED
        val loopMeters = json.optDouble("loopMeters")
        val loop = if (loopMeters > 0.0) LoopTarget(loopMeters, json.optDouble("climbMeters").takeIf { it >= 0.0 }) else null
        return RoutePreferences(surface, json.optBoolean("avoidBusyRoads")) to loop
    }
}
