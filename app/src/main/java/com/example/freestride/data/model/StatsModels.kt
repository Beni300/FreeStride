package com.example.freestride.data.model

data class DayDistanceBar(
    val dayLabel: String,
    val dateMillis: Long,
    val distanceMeters: Double,
    val activityCount: Int
)

data class PersonalRecords(
    val longestRunMeters: Double = 0.0,
    val longestRunTitle: String? = null,
    val longestRideMeters: Double = 0.0,
    val longestRideTitle: String? = null,
    val fastestPaceSecPerKm: Double? = null,
    val fastestPaceTitle: String? = null,
    val biggestClimbMeters: Double = 0.0,
    val biggestClimbTitle: String? = null
)

data class StatsUiState(
    val selectedFilter: SportType? = null,
    val weeklyBars: List<DayDistanceBar> = emptyList(),
    val weeklyDistanceMeters: Double = 0.0,
    val weeklyDistanceGoalMeters: Double = 25_000.0,
    val weeklyVerticalMeters: Double = 0.0,
    val weeklyVerticalGoalMeters: Double = 500.0,
    val currentDayStreak: Int = 0,
    val totalDistanceMeters: Double = 0.0,
    val totalDurationMillis: Long = 0L,
    val totalElevationGainMeters: Double = 0.0,
    val totalWorkouts: Int = 0,
    val personalRecords: PersonalRecords = PersonalRecords(),
    val useMiles: Boolean = false
)
