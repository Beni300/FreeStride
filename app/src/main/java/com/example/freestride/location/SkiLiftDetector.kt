package com.example.freestride.location

import kotlin.math.abs
import kotlin.math.sqrt

data class MotionSample(
    val timestampMillis: Long,
    val speedMps: Float,
    val altitudeMeters: Double,
    val bearingDegrees: Float? = null,
    val monotonicMillis: Long = timestampMillis
)

enum class LiftEvent {
    NONE,
    ENTERED_LIFT,
    EXITED_LIFT_NEW_RUN
}

/**
 * Pure-Kotlin rolling-window ski lift/gondola detector.
 * - Uses [MotionSample.monotonicMillis] for window/duration math so NTP clock changes never corrupt state.
 * - Counts initial downhill Run 1 if the skier starts descending before taking a lift.
 * - Enters ON_LIFT on sustained ascent (>= +6m over ~15-20s window), steady speed (~1.8-8.5 m/s)
 *   with low variance, and stable bearing.
 * - Clears the rolling window on every state transition so stale ascent samples cannot re-trigger ON_LIFT.
 * - Exits ON_LIFT and increments runs count on sustained downhill movement (<= -5m drop).
 */
class SkiLiftDetector(
    private val windowMillis: Long = 20_000L,
    private val minSamples: Int = 4,
    private val minAscentMeters: Double = 6.0,
    private val minDescentExitMeters: Double = 5.0,
    private val minLiftSpeedMps: Double = 1.8,
    private val maxLiftSpeedMps: Double = 8.5,
    private val maxSpeedStdDevMps: Double = 1.8,
    private val maxBearingDeltaDegrees: Double = 35.0
) {
    private val window = ArrayDeque<MotionSample>()
    var isOnLift: Boolean = false
        private set
    var runsCount: Int = 0
        private set
    var peakLiftAltitude: Double = Double.NEGATIVE_INFINITY
        private set
    private var peakDescentAnchor: Double = Double.NEGATIVE_INFINITY

    fun reset(initialRuns: Int = 0) {
        window.clear()
        isOnLift = false
        runsCount = initialRuns
        peakLiftAltitude = Double.NEGATIVE_INFINITY
        peakDescentAnchor = Double.NEGATIVE_INFINITY
    }

    fun onSample(sample: MotionSample): LiftEvent {
        if (!sample.altitudeMeters.isFinite() || !sample.speedMps.isFinite()) return LiftEvent.NONE

        // Guard against monotonic/clock rollback
        if (window.isNotEmpty() && sample.monotonicMillis < window.last().monotonicMillis) {
            window.clear()
        }

        window.addLast(sample)
        val cutoff = sample.monotonicMillis - windowMillis
        while (window.isNotEmpty() && window.first().monotonicMillis < cutoff) {
            window.removeFirst()
        }

        if (isOnLift) {
            val windowMaxAlt = window.maxOfOrNull { it.altitudeMeters } ?: sample.altitudeMeters
            if (windowMaxAlt > peakLiftAltitude) {
                peakLiftAltitude = windowMaxAlt
            }
            val dropFromPeak = peakLiftAltitude - sample.altitudeMeters
            val windowDrop = if (window.size >= 2) window.first().altitudeMeters - sample.altitudeMeters else 0.0
            if ((dropFromPeak >= minDescentExitMeters || windowDrop >= minDescentExitMeters) &&
                sample.speedMps >= 1.5f
            ) {
                isOnLift = false
                runsCount += 1
                peakLiftAltitude = Double.NEGATIVE_INFINITY
                peakDescentAnchor = sample.altitudeMeters
                window.clear()
                return LiftEvent.EXITED_LIFT_NEW_RUN
            }
            return LiftEvent.NONE
        }

        // Track initial downhill run before any lift has been taken
        if (runsCount == 0) {
            if (sample.altitudeMeters > peakDescentAnchor) {
                peakDescentAnchor = sample.altitudeMeters
            }
            if (peakDescentAnchor.isFinite() &&
                (peakDescentAnchor - sample.altitudeMeters) >= minDescentExitMeters &&
                sample.speedMps >= 1.5f
            ) {
                runsCount = 1
            }
        }

        if (window.size < minSamples) return LiftEvent.NONE

        val spanMs = window.last().monotonicMillis - window.first().monotonicMillis
        if (spanMs < 10_000L) return LiftEvent.NONE

        val ascent = window.last().altitudeMeters - window.first().altitudeMeters
        if (ascent < minAscentMeters) return LiftEvent.NONE

        val speeds = window.map { it.speedMps.toDouble() }
        val avgSpeed = speeds.average()
        if (avgSpeed !in minLiftSpeedMps..maxLiftSpeedMps) return LiftEvent.NONE

        val variance = speeds.map { (it - avgSpeed) * (it - avgSpeed) }.average()
        val stdDev = sqrt(variance)
        if (stdDev > maxSpeedStdDevMps) return LiftEvent.NONE

        val bearings = window.mapNotNull { it.bearingDegrees?.toDouble() }
        if (bearings.size >= 2) {
            val baseBearing = bearings.first()
            val maxDelta = bearings.maxOf { circularAngleDiff(baseBearing, it) }
            if (maxDelta > maxBearingDeltaDegrees) return LiftEvent.NONE
        }

        isOnLift = true
        peakLiftAltitude = window.maxOf { it.altitudeMeters }
        window.clear()
        return LiftEvent.ENTERED_LIFT
    }

    private fun circularAngleDiff(a: Double, b: Double): Double {
        val diff = abs(a - b) % 360.0
        return if (diff > 180.0) 360.0 - diff else diff
    }
}
