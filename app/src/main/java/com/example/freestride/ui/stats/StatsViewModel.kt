package com.example.freestride.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.DayDistanceBar
import com.example.freestride.data.model.PersonalRecords
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.StatsUiState
import com.example.freestride.util.GoalsCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

class StatsViewModel(
    activityRepository: ActivityRepository,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val selectedFilter = MutableStateFlow<SportType?>(null)

    val uiState: StateFlow<StatsUiState> = combine(
        activityRepository.observeAllActivities(),
        userPreferencesRepository.preferences,
        selectedFilter
    ) { allActivities, prefs, filter ->
        val filtered = if (filter == null) {
            allActivities
        } else {
            allActivities.filter { SportType.fromString(it.sportType) == filter }
        }

        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val dayBuckets = (6 downTo 0).map { daysAgo ->
            val date = today.minusDays(daysAgo.toLong())
            val matching = filtered.filter { activity ->
                Instant.ofEpochMilli(activity.startTimeMillis).atZone(zone).toLocalDate() == date
            }
            DayDistanceBar(
                dayLabel = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).take(3),
                dateMillis = date.atStartOfDay(zone).toInstant().toEpochMilli(),
                distanceMeters = matching.sumOf { it.distanceMeters },
                activityCount = matching.size
            )
        }

        val runs = allActivities.filter { SportType.fromString(it.sportType) == SportType.RUN }
        val rides = allActivities.filter { SportType.fromString(it.sportType) == SportType.RIDE }

        val longestRun = runs.maxByOrNull { it.distanceMeters }
        val longestRide = rides.maxByOrNull { it.distanceMeters }
        val fastest = filtered
            .filter { it.distanceMeters >= 100.0 && it.avgPaceSecondsPerKm > 0.0 }
            .minByOrNull { it.avgPaceSecondsPerKm }
        val biggestClimb = filtered.maxByOrNull { it.elevationGainMeters }

        val goalProgress = GoalsCalculator.calculateWeeklyProgress(
            activityStartTimesMillis = allActivities.map { it.startTimeMillis },
            activityDistancesMeters = allActivities.map { it.distanceMeters },
            activityVerticalMeters = allActivities.map { act ->
                val sp = SportType.fromString(act.sportType)
                if (sp.isWinterSport && act.verticalDropMeters > 0.0) act.verticalDropMeters else act.elevationGainMeters
            },
            distanceGoalMeters = prefs.weeklyDistanceGoalMeters,
            verticalGoalMeters = prefs.weeklyVerticalGoalMeters,
            zone = zone,
            today = today
        )

        StatsUiState(
            selectedFilter = filter,
            weeklyBars = dayBuckets,
            weeklyDistanceMeters = dayBuckets.sumOf { it.distanceMeters },
            weeklyDistanceGoalMeters = goalProgress.distanceGoalMeters,
            weeklyVerticalMeters = goalProgress.verticalMeters,
            weeklyVerticalGoalMeters = goalProgress.verticalGoalMeters,
            currentDayStreak = goalProgress.currentDayStreak,
            totalDistanceMeters = filtered.sumOf { it.distanceMeters },
            totalDurationMillis = filtered.sumOf { it.durationMillis },
            totalElevationGainMeters = filtered.sumOf { it.elevationGainMeters },
            totalWorkouts = filtered.size,
            personalRecords = PersonalRecords(
                longestRunMeters = longestRun?.distanceMeters ?: 0.0,
                longestRunTitle = longestRun?.title,
                longestRideMeters = longestRide?.distanceMeters ?: 0.0,
                longestRideTitle = longestRide?.title,
                fastestPaceSecPerKm = fastest?.avgPaceSecondsPerKm,
                fastestPaceTitle = fastest?.title,
                biggestClimbMeters = biggestClimb?.elevationGainMeters ?: 0.0,
                biggestClimbTitle = biggestClimb?.title
            ),
            useMiles = prefs.useMiles
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = StatsUiState()
    )

    fun selectFilter(sportType: SportType?) {
        selectedFilter.value = sportType
    }
}
