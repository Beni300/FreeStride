package com.example.freestride.data.model

enum class TrackingStatus {
    IDLE,
    RECORDING,
    PAUSED,
    AUTO_PAUSED,
    ON_LIFT
}

data class RecordedPoint(
    val latitude: Double,
    val longitude: Double,
    val altitude: Double,
    val timestampMillis: Long,
    val speedMps: Float,
    val accuracyMeters: Float,
    val isLiftSegment: Boolean = false
)

data class LiveTrackingState(
    val status: TrackingStatus = TrackingStatus.IDLE,
    val sportType: SportType = SportType.RUN,
    val elapsedMillis: Long = 0L,
    val movingMillis: Long = 0L,
    val distanceMeters: Double = 0.0,
    val elevationGainMeters: Double = 0.0,
    val elevationLossMeters: Double = 0.0,
    val minElevationMeters: Double = 0.0,
    val maxElevationMeters: Double = 0.0,
    val maxSpeedMps: Double = 0.0,
    val runsCount: Int = 0,
    val downhillDistanceMeters: Double = 0.0,
    val downhillDurationMillis: Long = 0L,
    val verticalDropMeters: Double = 0.0,
    val maxDownhillSpeedMps: Double = 0.0,
    val currentPaceSecondsPerKm: Double = 0.0,
    val avgPaceSecondsPerKm: Double = 0.0,
    val lastAccuracyMeters: Float? = null,
    val currentLatitude: Double? = null,
    val currentLongitude: Double? = null,
    val currentAltitudeMeters: Double? = null,
    val trackPoints: List<RecordedPoint> = emptyList(),
    val startTimeMillis: Long = 0L,
    val manualPauseOverride: Boolean = false,
    val offCourseMeters: Double? = null,
    val isOffCourse: Boolean = false
)
