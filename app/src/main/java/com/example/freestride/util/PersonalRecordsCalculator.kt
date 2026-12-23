package com.example.freestride.util

import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.model.PersonalRecords
import com.example.freestride.data.model.SportType

/**
 * Pure Kotlin personal records calculator covering 1k / 5k / 10k estimates from running activities,
 * longest run/ride, fastest pace, biggest climb, biggest ski vertical drop, and max downhill speed.
 */
object PersonalRecordsCalculator {

    fun compute(allActivities: List<ActivityEntity>, filtered: List<ActivityEntity> = allActivities): PersonalRecords {
        val runs = allActivities.filter { SportType.fromString(it.sportType) == SportType.RUN }
        val rides = allActivities.filter { SportType.fromString(it.sportType) == SportType.RIDE }
        val winter = allActivities.filter { SportType.fromString(it.sportType).isWinterSport }

        val longestRun = runs.maxByOrNull { it.distanceMeters }
        val longestRide = rides.maxByOrNull { it.distanceMeters }
        val fastest = filtered
            .filter { it.distanceMeters >= 100.0 && it.avgPaceSecondsPerKm > 0.0 }
            .minByOrNull { it.avgPaceSecondsPerKm }
        val biggestClimb = filtered.maxByOrNull { it.elevationGainMeters }

        val fastest1k = bestEstimatedTimeSeconds(runs, targetMeters = 1_000.0)
        val fastest5k = bestEstimatedTimeSeconds(runs, targetMeters = 5_000.0)
        val fastest10k = bestEstimatedTimeSeconds(runs, targetMeters = 10_000.0)

        val biggestSkiVert = winter
            .filter { it.verticalDropMeters > 0.0 }
            .maxByOrNull { it.verticalDropMeters }
        val maxDownhill = winter
            .mapNotNull { act ->
                val sp = maxOf(act.maxDownhillSpeedMps, act.maxSpeedMps)
                if (sp > 0.0) act to sp else null
            }
            .maxByOrNull { it.second }

        return PersonalRecords(
            longestRunMeters = longestRun?.distanceMeters ?: 0.0,
            longestRunTitle = longestRun?.title,
            longestRideMeters = longestRide?.distanceMeters ?: 0.0,
            longestRideTitle = longestRide?.title,
            fastestPaceSecPerKm = fastest?.avgPaceSecondsPerKm,
            fastestPaceTitle = fastest?.title,
            biggestClimbMeters = biggestClimb?.elevationGainMeters ?: 0.0,
            biggestClimbTitle = biggestClimb?.title,
            fastest1kSeconds = fastest1k?.first,
            fastest1kTitle = fastest1k?.second,
            fastest5kSeconds = fastest5k?.first,
            fastest5kTitle = fastest5k?.second,
            fastest10kSeconds = fastest10k?.first,
            fastest10kTitle = fastest10k?.second,
            biggestSkiVerticalMeters = biggestSkiVert?.verticalDropMeters ?: 0.0,
            biggestSkiVerticalTitle = biggestSkiVert?.title,
            maxDownhillSpeedMps = maxDownhill?.second ?: 0.0,
            maxDownhillSpeedTitle = maxDownhill?.first?.title
        )
    }

    private fun bestEstimatedTimeSeconds(
        runs: List<ActivityEntity>,
        targetMeters: Double
    ): Pair<Double, String>? {
        val targetKm = targetMeters / 1000.0
        return runs
            .filter { it.distanceMeters >= targetMeters && it.avgPaceSecondsPerKm > 0.0 }
            .minByOrNull { it.avgPaceSecondsPerKm }
            ?.let { (it.avgPaceSecondsPerKm * targetKm) to it.title }
    }
}
