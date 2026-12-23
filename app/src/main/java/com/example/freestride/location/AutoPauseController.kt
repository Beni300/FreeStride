package com.example.freestride.location

import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.util.WorkoutMetricsCalculator

/**
 * Resolves effective movement speed, falling back to displacement-derived speed when a GPS chip
 * or emulator reports missing or zero speed despite clear horizontal displacement.
 */
fun resolveEffectiveSpeedMps(
    reportedSpeedMps: Float?,
    deltaMeters: Double,
    dtMillis: Long,
    sportType: SportType
): Float {
    val cap = WorkoutMetricsCalculator.maxPlausibleSpeedMps(sportType).toFloat()
    val derived = if (dtMillis in 250L..30_000L && deltaMeters >= 2.0) {
        (deltaMeters / (dtMillis / 1000.0)).toFloat().coerceAtMost(cap)
    } else {
        0f
    }
    return when {
        reportedSpeedMps != null && reportedSpeedMps.isFinite() && reportedSpeedMps > 0.25f ->
            reportedSpeedMps.coerceAtMost(cap)
        derived > 0.25f -> derived
        else -> reportedSpeedMps?.takeIf { it.isFinite() && it >= 0f } ?: 0f
    }
}

enum class AutoPauseTransition {
    NONE,
    AUTO_PAUSE,
    AUTO_RESUME
}

/**
 * Pure-Kotlin auto-pause / auto-resume controller.
 * - Drops into AUTO_PAUSE after consecutive readings below the sport-specific threshold.
 * - Resumes after 2-3 consecutive readings above threshold.
 * - Manual pause ALWAYS overrides auto-resume until explicit resume().
 * - Disabling auto-pause while auto-paused cleanly transitions back to RECORDING.
 */
class AutoPauseController(
    private val consecutiveToPause: Int = 3,
    private val consecutiveToResume: Int = 2
) {
    private var slowCount = 0
    private var fastCount = 0

    var isAutoPaused: Boolean = false
        private set
    var isManuallyPaused: Boolean = false
        private set

    fun movingThresholdMps(sportType: SportType): Float = when (sportType) {
        SportType.WALK, SportType.HIKE -> 0.55f
        SportType.RUN -> 0.9f
        SportType.RIDE -> 1.5f
        SportType.SKI, SportType.SNOWBOARD -> 1.2f
    }

    fun reset() {
        slowCount = 0
        fastCount = 0
        isAutoPaused = false
        isManuallyPaused = false
    }

    fun reconcileStatus(status: TrackingStatus, manualPauseOverride: Boolean) {
        when (status) {
            TrackingStatus.IDLE -> reset()
            TrackingStatus.PAUSED -> {
                isManuallyPaused = manualPauseOverride
                isAutoPaused = false
                slowCount = 0
                fastCount = 0
            }
            TrackingStatus.AUTO_PAUSED -> {
                isManuallyPaused = manualPauseOverride
                isAutoPaused = !manualPauseOverride
                slowCount = 0
                fastCount = 0
            }
            TrackingStatus.RECORDING, TrackingStatus.ON_LIFT -> {
                isManuallyPaused = false
                isAutoPaused = false
                slowCount = 0
                fastCount = 0
            }
        }
    }

    fun onManualPause() {
        isManuallyPaused = true
        isAutoPaused = false
        slowCount = 0
        fastCount = 0
    }

    fun onManualResume() {
        isManuallyPaused = false
        isAutoPaused = false
        slowCount = 0
        fastCount = 0
    }

    fun onAutoPauseDisabled(): AutoPauseTransition {
        slowCount = 0
        fastCount = 0
        if (isAutoPaused && !isManuallyPaused) {
            isAutoPaused = false
            return AutoPauseTransition.AUTO_RESUME
        }
        isAutoPaused = false
        return AutoPauseTransition.NONE
    }

    fun onSpeedSample(
        speedMps: Float,
        sportType: SportType,
        autoPauseEnabled: Boolean
    ): AutoPauseTransition {
        // Manual pause strictly overrides auto-pause and auto-resume
        if (isManuallyPaused) {
            slowCount = 0
            fastCount = 0
            isAutoPaused = false
            return AutoPauseTransition.NONE
        }
        if (!autoPauseEnabled) {
            return onAutoPauseDisabled()
        }

        val threshold = movingThresholdMps(sportType)
        return if (speedMps < threshold) {
            fastCount = 0
            slowCount += 1
            if (!isAutoPaused && slowCount >= consecutiveToPause) {
                isAutoPaused = true
                AutoPauseTransition.AUTO_PAUSE
            } else {
                AutoPauseTransition.NONE
            }
        } else {
            slowCount = 0
            fastCount += 1
            if (isAutoPaused && fastCount >= consecutiveToResume) {
                isAutoPaused = false
                AutoPauseTransition.AUTO_RESUME
            } else {
                AutoPauseTransition.NONE
            }
        }
    }
}
