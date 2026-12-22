package com.example.freestride.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class WeeklyGoalProgress(
    val distanceMeters: Double,
    val distanceGoalMeters: Double,
    val distanceFraction: Float,
    val verticalMeters: Double,
    val verticalGoalMeters: Double,
    val verticalFraction: Float,
    val currentDayStreak: Int
)

object GoalsCalculator {

    fun calculateWeeklyProgress(
        activityStartTimesMillis: List<Long>,
        activityDistancesMeters: List<Double>,
        activityVerticalMeters: List<Double>,
        distanceGoalMeters: Double,
        verticalGoalMeters: Double,
        zone: ZoneId = ZoneId.systemDefault(),
        today: LocalDate = LocalDate.now(zone)
    ): WeeklyGoalProgress {
        val weekStart = today.minusDays(6)
        var weekDist = 0.0
        var weekVert = 0.0
        val activeDates = mutableSetOf<LocalDate>()

        val count = minOf(
            activityStartTimesMillis.size,
            activityDistancesMeters.size,
            activityVerticalMeters.size
        )
        for (i in 0 until count) {
            val date = Instant.ofEpochMilli(activityStartTimesMillis[i]).atZone(zone).toLocalDate()
            activeDates.add(date)
            if (!date.isBefore(weekStart) && !date.isAfter(today)) {
                weekDist += activityDistancesMeters[i]
                weekVert += activityVerticalMeters[i]
            }
        }

        val safeDistGoal = distanceGoalMeters.coerceAtLeast(1.0)
        val safeVertGoal = verticalGoalMeters.coerceAtLeast(1.0)

        return WeeklyGoalProgress(
            distanceMeters = weekDist,
            distanceGoalMeters = safeDistGoal,
            distanceFraction = (weekDist / safeDistGoal).toFloat().coerceIn(0f, 1f),
            verticalMeters = weekVert,
            verticalGoalMeters = safeVertGoal,
            verticalFraction = (weekVert / safeVertGoal).toFloat().coerceIn(0f, 1f),
            currentDayStreak = calculateDayStreak(activeDates, today)
        )
    }

    fun calculateDayStreak(activeDates: Set<LocalDate>, today: LocalDate): Int {
        if (activeDates.isEmpty()) return 0
        var cursor = if (activeDates.contains(today)) today else today.minusDays(1)
        var streak = 0
        while (activeDates.contains(cursor)) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun isGearNearThreshold(
        distanceMeters: Double,
        thresholdMeters: Double,
        warningFraction: Double = 0.85
    ): Boolean {
        if (thresholdMeters <= 0.0) return false
        return distanceMeters >= thresholdMeters * warningFraction
    }
}
