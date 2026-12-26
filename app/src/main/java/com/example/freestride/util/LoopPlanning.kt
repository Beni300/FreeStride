package com.example.freestride.util

import com.example.freestride.data.model.SportType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** What generated loops aim for; [climbMeters] is null when any climb will do. */
data class LoopTarget(val distanceMeters: Double, val climbMeters: Double? = null)

/** One of several ways to choose from. [climb] and [mix] are null while unknown. */
data class RouteAlternative(
    val waypoints: List<LatLon>,
    val legs: List<RouteLeg>,
    val climb: ElevationSummary? = null,
    val mix: SurfaceMix? = null
) {
    val points: List<LatLon> = RoutePlanning.joinLegs(legs)
    val distanceMeters: Double = RoutePlanning.cumulativeMeters(points).lastOrNull() ?: 0.0
}

/**
 * The routing server has no round trips, so loops are routed through points on a circle that touches the start.
 * All numbers were tried on real loops in seven places (December 2026).
 */
object LoopPlanning {
    const val LOOP_COUNT = 6
    const val MIN_DISTANCE_METERS = 1_000.0

    /** Real paths are about this much longer than the circle they follow. */
    const val TYPICAL_DETOUR = 1.3

    /** Spread out from the first loop on, so the first few already differ. */
    private val HEADINGS = listOf(0, 120, 240, 60, 180, 300, 30, 150, 270, 90, 210, 330)
    private const val VIA_POINTS = 4
    private const val EARTH_RADIUS_METERS = 6_371_000.0

    /** Terrain promises more climb than paths take. Only for the first loop, later ones use what was measured. */
    private const val TYPICAL_CLIMB_SHARE = 0.7

    const val DISTANCE_TOLERANCE = 0.15
    private const val MAX_REPEATED_SHARE = 0.3

    /** A way that comes back to one of its points within this length only turned around. */
    private const val MAX_TURN_METERS = 400.0

    /** The longest loops tried on the server. */
    fun maxDistanceMeters(sport: SportType) = if (sport == SportType.RIDE) 120_000.0 else 60_000.0

    /** [count] points on a circle of [lengthMeters] whose centre lies at [heading] from [start]; begins and ends there. */
    fun circle(start: LatLon, heading: Int, lengthMeters: Double, count: Int = VIA_POINTS): List<LatLon> {
        val radius = lengthMeters / (2 * PI)
        val center = destination(start, heading.toDouble(), radius)
        return listOf(start) + List(count) { destination(center, heading + 180.0 + 360.0 * (it + 1) / (count + 1), radius) } + start
    }

    private fun destination(from: LatLon, bearing: Double, meters: Double): LatLon {
        val angle = meters / EARTH_RADIUS_METERS
        val lat = Math.toRadians(from.first)
        val course = Math.toRadians(bearing)
        val newLat = asin(sin(lat) * cos(angle) + cos(lat) * sin(angle) * cos(course))
        val lon = from.second + Math.toDegrees(atan2(sin(course) * sin(angle) * cos(lat), cos(angle) - sin(lat) * sin(newLat)))
        return Math.toDegrees(newLat) to (lon + 540.0) % 360.0 - 180.0
    }

    /** A rough climb for each heading needs only the terrain; see [nextHeading]. */
    fun forecastCircles(start: LatLon, lengthMeters: Double): Map<Int, List<LatLon>> =
        HEADINGS.associateWith { circle(start, it, lengthMeters / TYPICAL_DETOUR, count = 23) }

    /**
     * The heading to try next. With a climb target that is the one whose [forecast], corrected by the climbs
     * [measured] so far, comes closest to it.
     */
    fun nextHeading(tried: Set<Int>, targetClimb: Double?, forecast: Map<Int, Double>?, measured: Map<Int, Double>): Int {
        val left = HEADINGS.filter { it !in tried }
        if (targetClimb == null || forecast == null) return left.first()
        val promised = measured.keys.sumOf { forecast.getValue(it) }
        val share = if (promised > 0.0) measured.values.sum() / promised else TYPICAL_CLIMB_SHARE
        return left.minBy { abs(forecast.getValue(it) * share - targetClimb) }
    }

    /**
     * Cuts off dead ends: ways to a via point and back, with or without a small turn at their end. The server never
     * turns at the via itself, so the turn usually lies a little beyond it. A via on a dead end moves to its beginning.
     */
    fun trimSpurs(legs: List<RouteLeg>): List<RouteLeg> {
        val path = ArrayList<LatLon>()
        val along = ArrayList<Double>() // meters from the start, for each point of the path
        val legEnds = ArrayList<Int>()
        for (leg in legs) {
            for (point in leg.points) {
                val length = if (path.isEmpty()) 0.0 else along.last() + path.last().let { WorkoutMetricsCalculator.haversineMeters(it.first, it.second, point.first, point.second) }
                // Three points back at any distance: a via lies between the points of the way, but only on the way in
                val before = path.indices.reversed().asSequence()
                    .takeWhile { it >= path.size - 3 || length - along[it] <= MAX_TURN_METERS }
                    .firstOrNull { path[it] == point }
                if (before == null) {
                    path.add(point)
                    along.add(length)
                } else {
                    while (path.lastIndex > before) {
                        path.removeAt(path.lastIndex)
                        along.removeAt(along.lastIndex)
                    }
                    legEnds.indices.forEach { if (legEnds[it] > before) legEnds[it] = before }
                }
            }
            legEnds.add(path.lastIndex)
        }
        return (listOf(0) + legEnds).zipWithNext()
            .filter { (from, to) -> to > from }
            .map { (from, to) -> RouteLeg(path.subList(from, to + 1).toList(), LegKind.SNAPPED) }
    }

    /** Share of the way that leads along a stretch used before or again later, in either direction. */
    fun repeatedShare(points: List<LatLon>): Double {
        val along = RoutePlanning.cumulativeMeters(points)
        val total = along.lastOrNull() ?: return 0.0
        if (total <= 0.0) return 0.0
        val stretches = points.zipWithNext { a, b -> setOf(a, b) }
        val uses = stretches.groupingBy { it }.eachCount()
        return stretches.indices.sumOf { if (uses.getValue(stretches[it]) > 1) along[it + 1] - along[it] else 0.0 } / total
    }

    /** Best match first. Loops far off the distance, or mostly there and back, come last whatever else they offer. */
    fun rank(loops: List<RouteAlternative>, target: LoopTarget, surface: SurfacePreference): List<RouteAlternative> =
        loops.map { loop ->
            val distanceMiss = abs(loop.distanceMeters / target.distanceMeters - 1.0)
            val repeated = repeatedShare(loop.points)
            val climbMiss = target.climbMeters?.let { wanted ->
                loop.climb?.let { abs(it.gainMeters - wanted) / wanted.coerceAtLeast(50.0) } ?: 1.0
            } ?: 0.0
            val surfaceMiss = surface.type?.let { 1.0 - (loop.mix?.meters?.get(it) ?: 0.0) / loop.distanceMeters } ?: 0.0
            Triple(loop, distanceMiss > DISTANCE_TOLERANCE || repeated > MAX_REPEATED_SHARE, climbMiss + surfaceMiss + (distanceMiss + repeated) / 2)
        }.sortedWith(compareBy({ it.second }, { it.third })).map { it.first }
}
