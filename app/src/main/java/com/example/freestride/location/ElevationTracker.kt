package com.example.freestride.location

data class ElevationChange(
    val gainMeters: Double = 0.0,
    val lossMeters: Double = 0.0,
    val downhillDistanceMeters: Double = 0.0
)

/**
 * Turns noisy altitudes into confirmed climbs and drops (at least [hysteresisMeters]).
 * Distance only counts as downhill once a drop is confirmed, measured from the last point at or
 * above the previous level, so flat traverses and climbs never count.
 */
class ElevationTracker(
    private val hysteresisMeters: Double = LocationTrackingService.ELEVATION_HYSTERESIS_METERS
) {
    private var anchor: Double? = null
    private var pendingDistance = 0.0

    fun reset() {
        anchor = null
        pendingDistance = 0.0
    }

    fun onSample(altitude: Double?, deltaMeters: Double): ElevationChange {
        pendingDistance += deltaMeters
        if (altitude == null) return ElevationChange()
        val diff = altitude - (anchor ?: altitude.also { anchor = it })
        val change = when {
            diff >= hysteresisMeters -> ElevationChange(gainMeters = diff)
            diff <= -hysteresisMeters -> ElevationChange(lossMeters = -diff, downhillDistanceMeters = pendingDistance)
            else -> ElevationChange()
        }
        if (change.gainMeters > 0.0 || change.lossMeters > 0.0) anchor = altitude
        if (diff >= 0.0 || change.lossMeters > 0.0) pendingDistance = 0.0
        return change
    }
}
