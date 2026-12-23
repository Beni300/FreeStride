package com.example.freestride

import com.example.freestride.data.local.UserPreferences
import com.example.freestride.data.model.MapLayer
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.ThemeMode
import com.example.freestride.location.MslAltitudeResolver
import com.example.freestride.ui.components.buildSatelliteTileUrl
import com.example.freestride.util.RawMetricPoint
import com.example.freestride.util.WorkoutMetricsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutMetricsCalculatorTest {

    @Test
    fun elevationSummaryAppliesHysteresisToFilterJitter() {
        // Small +/- 0.8m jitter around 100m should yield 0 gain/loss
        val noisyFlat = listOf(100.0, 100.8, 99.6, 100.5, 99.9, 100.4)
        val flatSummary = WorkoutMetricsCalculator.calculateElevationSummary(noisyFlat, hysteresisMeters = 2.0)
        assertTrue(flatSummary.hasValidAltitude)
        assertEquals(0.0, flatSummary.gainMeters, 0.01)
        assertEquals(0.0, flatSummary.lossMeters, 0.01)

        // Real climb +10m then descent -6m
        val hilly = listOf(100.0, 101.0, 103.5, 106.0, 110.0, 109.2, 106.5, 104.0)
        val hillySummary = WorkoutMetricsCalculator.calculateElevationSummary(hilly, hysteresisMeters = 2.0)
        assertEquals(10.0, hillySummary.gainMeters, 0.01)
        assertEquals(6.0, hillySummary.lossMeters, 0.01)
        assertEquals(100.0, hillySummary.minMeters, 0.01)
        assertEquals(110.0, hillySummary.maxMeters, 0.01)
    }

    @Test
    fun elevationSummaryMarksAllZerosAsInvalid() {
        val summary = WorkoutMetricsCalculator.calculateElevationSummary(listOf(0.0, 0.0, 0.0))
        assertFalse(summary.hasValidAltitude)
    }

    @Test
    fun maxSpeedFiltersOutImplausibleSpikesAndSmoothsWithMedian() {
        // Run cap is 12.5 m/s; single 40 m/s GPS spike and isolated 11.9 spike should be filtered
        val runSpeeds = listOf(3.0, 3.2, 3.5, 40.0, 3.6, 4.1, 4.0, 3.9, 11.9, 3.8)
        val maxRun = WorkoutMetricsCalculator.calculateFilteredMaxSpeedMps(runSpeeds, SportType.RUN)
        assertTrue("Expected realistic max speed <= 5.0 m/s, got $maxRun", maxRun <= 5.0)
        assertTrue("Expected realistic max speed >= 3.8 m/s, got $maxRun", maxRun >= 3.8)

        // Walk cap is 5.0 m/s
        val walkSpeeds = listOf(1.2, 1.4, 9.5, 1.5, 1.4)
        val maxWalk = WorkoutMetricsCalculator.calculateFilteredMaxSpeedMps(walkSpeeds, SportType.WALK)
        assertTrue(maxWalk <= 5.0)
    }

    @Test
    fun movingTimeExcludesStationaryAndLongPauseGaps() {
        val timestamps = listOf(
            0L,
            2_000L,   // moving 6m -> 3.0 m/s (counted: 2s)
            4_000L,   // stationary 0.2m -> 0.1 m/s (excluded)
            6_000L,   // moving 6m -> 3.0 m/s (counted: 2s)
            36_000L,  // 30s pause gap (> 15s max gap, excluded)
            38_000L   // moving 5m -> 2.5 m/s (counted: 2s)
        )
        val segmentDistances = listOf(6.0, 0.2, 6.0, 20.0, 5.0)
        val movingMs = WorkoutMetricsCalculator.calculateMovingTimeMillis(timestamps, segmentDistances)
        assertEquals(6_000L, movingMs)
    }

    @Test
    fun elevationAndSpeedChartsSmoothAndDownsample() {
        val points = (0 until 120).map { i ->
            RawMetricPoint(
                latitude = 48.8566 + i * 0.0001,
                longitude = 2.3522 + i * 0.0001,
                altitudeMeters = 40.0 + i * 0.4,
                timestampMillis = i * 2_000L,
                speedMps = if (i in 40..50) 4.8f else 3.2f
            )
        }

        val eleChart = WorkoutMetricsCalculator.buildElevationChart(points, useMiles = false, maxPoints = 60)
        assertTrue(eleChart.hasData)
        assertEquals(60, eleChart.points.size)
        assertTrue(eleChart.maxValue > eleChart.minValue)
        assertTrue(eleChart.gainValue > 20.0)

        val speedChart = WorkoutMetricsCalculator.buildSpeedChart(points, SportType.RUN, useMiles = false, maxPoints = 60)
        assertTrue(speedChart.hasData)
        assertEquals(60, speedChart.points.size)
        assertTrue(speedChart.maxValue > speedChart.avgValue)
        assertTrue(speedChart.avgValue <= speedChart.maxValue)
        assertTrue(speedChart.peakPoint != null)
    }

    @Test
    fun satelliteTileUrlUsesZoomYXOrder() {
        val url = buildSatelliteTileUrl(zoom = 15, x = 16597, y = 11273)
        assertEquals(
            "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/15/11273/16597",
            url
        )
    }

    @Test
    fun mapLayerAndUserPreferencesDefaults() {
        assertEquals(MapLayer.STANDARD, MapLayer.fromName(null))
        assertEquals(MapLayer.TERRAIN, MapLayer.fromName("TERRAIN"))
        assertEquals(MapLayer.SATELLITE, MapLayer.fromName("SATELLITE"))
        assertEquals(MapLayer.STANDARD, MapLayer.fromName("UNKNOWN"))

        val defaults = UserPreferences()
        assertFalse(defaults.hasCompletedOnboarding)
        assertEquals(MapLayer.STANDARD, defaults.mapLayer)
        assertEquals(SportType.RUN, defaults.preferredSport)
        assertEquals(ThemeMode.SYSTEM, defaults.themeMode)
        assertEquals(null, defaults.accountEmail)
    }

    @Test
    fun mslAltitudeResolverPrefersMslOverWgs84AndFallsBackCleanly() {
        // Jona, CH: swisstopo ground ~475.2 m MSL vs ~524.0 m raw WGS84 ellipsoidal height
        val msl = MslAltitudeResolver.selectAltitudeMeters(
            hasMslAltitude = true,
            mslAltitudeMeters = 475.2,
            hasRawAltitude = true,
            rawAltitudeMeters = 524.0,
            barometerFallback = 470.0
        )
        assertEquals(475.2, msl!!, 0.001)

        val rawFallback = MslAltitudeResolver.selectAltitudeMeters(
            hasMslAltitude = false,
            mslAltitudeMeters = Double.NaN,
            hasRawAltitude = true,
            rawAltitudeMeters = 524.0,
            barometerFallback = 470.0
        )
        assertEquals(524.0, rawFallback!!, 0.001)

        val baroFallback = MslAltitudeResolver.selectAltitudeMeters(
            hasMslAltitude = false,
            mslAltitudeMeters = Double.NaN,
            hasRawAltitude = false,
            rawAltitudeMeters = Double.NaN,
            barometerFallback = 476.5
        )
        assertEquals(476.5, baroFallback!!, 0.001)
    }
}
