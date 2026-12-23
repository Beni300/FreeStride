package com.example.freestride

import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.util.PersonalRecordsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PersonalRecordsCalculatorTest {

    private fun activity(
        id: Long,
        title: String,
        sport: String,
        distM: Double,
        paceSecKm: Double = 300.0,
        gainM: Double = 0.0,
        vertDropM: Double = 0.0,
        maxDownhillMps: Double = 0.0
    ) = ActivityEntity(
        id = id,
        title = title,
        sportType = sport,
        startTimeMillis = id * 1_000_000L,
        durationMillis = (distM / 1000.0 * paceSecKm * 1000.0).toLong(),
        distanceMeters = distM,
        elevationGainMeters = gainM,
        avgPaceSecondsPerKm = paceSecKm,
        encodedPolyline = "",
        verticalDropMeters = vertDropM,
        maxDownhillSpeedMps = maxDownhillMps
    )

    @Test
    fun computesDistanceBucketsSkiVerticalAndMaxDownhillSpeed() {
        val activities = listOf(
            activity(1, "Fast 2k", "RUN", 2_000.0, paceSecKm = 240.0),
            activity(2, "Tempo 6k", "RUN", 6_000.0, paceSecKm = 270.0),
            activity(3, "Long 12k", "RUN", 12_000.0, paceSecKm = 300.0),
            activity(4, "Century Ride", "RIDE", 42_000.0, paceSecKm = 120.0, gainM = 620.0),
            activity(5, "Powder Day", "SKI", 18_000.0, paceSecKm = 150.0, vertDropM = 3_400.0, maxDownhillMps = 22.5)
        )

        val prs = PersonalRecordsCalculator.compute(activities)
        assertNotNull(prs.fastest1kSeconds)
        assertEquals(240.0, prs.fastest1kSeconds!!, 0.01)
        assertEquals("Fast 2k", prs.fastest1kTitle)

        assertNotNull(prs.fastest5kSeconds)
        assertEquals(270.0 * 5.0, prs.fastest5kSeconds!!, 0.01)
        assertEquals("Tempo 6k", prs.fastest5kTitle)

        assertNotNull(prs.fastest10kSeconds)
        assertEquals(300.0 * 10.0, prs.fastest10kSeconds!!, 0.01)
        assertEquals("Long 12k", prs.fastest10kTitle)

        assertEquals(42_000.0, prs.longestRideMeters, 0.01)
        assertEquals(3_400.0, prs.biggestSkiVerticalMeters, 0.01)
        assertEquals("Powder Day", prs.biggestSkiVerticalTitle)
        assertEquals(22.5, prs.maxDownhillSpeedMps, 0.01)
    }

    @Test
    fun emptyActivitiesReturnEmptyRecords() {
        val prs = PersonalRecordsCalculator.compute(emptyList())
        assertNull(prs.fastest1kSeconds)
        assertNull(prs.fastest5kSeconds)
        assertNull(prs.fastest10kSeconds)
        assertEquals(0.0, prs.biggestSkiVerticalMeters, 0.001)
        assertEquals(0.0, prs.maxDownhillSpeedMps, 0.001)
    }
}
