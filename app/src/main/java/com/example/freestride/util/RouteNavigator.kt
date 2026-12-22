package com.example.freestride.util

import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sqrt

data class OffCourseResult(
    val crossTrackMeters: Double,
    val isOffCourse: Boolean,
    val shouldAlert: Boolean
)

/**
 * Pure-Kotlin cross-track error calculator with hysteresis and alert cooldown
 * for offline GPX breadcrumb navigation.
 */
class RouteNavigator(
    private val offCourseTriggerMeters: Double = 40.0,
    private val onCourseResetMeters: Double = 22.0,
    private val alertCooldownMillis: Long = 15_000L
) {
    private var currentlyOffCourse = false
    private var lastAlertMillis = Long.MIN_VALUE / 2

    fun reset() {
        currentlyOffCourse = false
        lastAlertMillis = Long.MIN_VALUE / 2
    }

    fun evaluate(
        lat: Double,
        lon: Double,
        targetRoute: List<Pair<Double, Double>>,
        nowMillis: Long
    ): OffCourseResult {
        if (targetRoute.size < 2) {
            return OffCourseResult(crossTrackMeters = 0.0, isOffCourse = false, shouldAlert = false)
        }
        val error = minCrossTrackDistanceMeters(lat, lon, targetRoute)
        val shouldAlert: Boolean

        if (!currentlyOffCourse && error > offCourseTriggerMeters) {
            currentlyOffCourse = true
            shouldAlert = (nowMillis - lastAlertMillis) >= alertCooldownMillis
            if (shouldAlert) lastAlertMillis = nowMillis
        } else if (currentlyOffCourse && error < onCourseResetMeters) {
            currentlyOffCourse = false
            shouldAlert = false
        } else if (currentlyOffCourse && (nowMillis - lastAlertMillis) >= alertCooldownMillis) {
            shouldAlert = true
            lastAlertMillis = nowMillis
        } else {
            shouldAlert = false
        }

        return OffCourseResult(
            crossTrackMeters = error,
            isOffCourse = currentlyOffCourse,
            shouldAlert = shouldAlert
        )
    }

    companion object {
        fun minCrossTrackDistanceMeters(
            lat: Double,
            lon: Double,
            route: List<Pair<Double, Double>>
        ): Double {
            if (route.isEmpty()) return 0.0
            if (route.size == 1) {
                return WorkoutMetricsCalculator.haversineMeters(lat, lon, route[0].first, route[0].second)
            }
            var best = Double.MAX_VALUE
            for (i in 0 until route.lastIndex) {
                val d = pointToSegmentDistanceMeters(
                    lat, lon,
                    route[i].first, route[i].second,
                    route[i + 1].first, route[i + 1].second
                )
                if (d < best) best = d
            }
            return best
        }

        fun pointToSegmentDistanceMeters(
            pLat: Double,
            pLon: Double,
            aLat: Double,
            aLon: Double,
            bLat: Double,
            bLon: Double
        ): Double {
            val meanLatRad = Math.toRadians((aLat + bLat) / 2.0)
            val metersPerDegLat = 111_320.0
            val metersPerDegLon = 111_320.0 * cos(meanLatRad)

            val px = (pLon - aLon) * metersPerDegLon
            val py = (pLat - aLat) * metersPerDegLat
            val bx = (bLon - aLon) * metersPerDegLon
            val by = (bLat - aLat) * metersPerDegLat

            val lenSq = bx * bx + by * by
            if (lenSq < 1e-6) {
                return sqrt(px * px + py * py)
            }
            val t = ((px * bx + py * by) / lenSq).coerceIn(0.0, 1.0)
            val projX = t * bx
            val projY = t * by
            val dx = px - projX
            val dy = py - projY
            return min(sqrt(dx * dx + dy * dy), WorkoutMetricsCalculator.haversineMeters(pLat, pLon, aLat, aLon).coerceAtLeast(sqrt(dx * dx + dy * dy)))
        }
    }
}
