package com.example.freestride.data.model

enum class SportType(
    val displayName: String,
    val gpxType: String,
    val isWinterSport: Boolean = false
) {
    RUN("Run", "running", false),
    RIDE("Ride", "cycling", false),
    WALK("Walk", "walking", false),
    HIKE("Hike", "hiking", false),
    SKI("Ski", "skiing", true),
    SNOWBOARD("Snowboard", "snowboarding", true);

    companion object {
        fun fromString(value: String): SportType {
            val normalized = value.trim().lowercase()
            return when {
                normalized.contains("snowboard") || normalized.contains("board") -> SNOWBOARD
                normalized.contains("ski") -> SKI
                normalized.contains("hik") -> HIKE
                normalized.contains("ride") || normalized.contains("cycl") || normalized.contains("bike") -> RIDE
                normalized.contains("walk") -> WALK
                else -> RUN
            }
        }
    }
}
