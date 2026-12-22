package com.example.freestride

import com.example.freestride.backup.DriveBackupPolicy
import com.example.freestride.data.model.MapLayer
import com.example.freestride.util.GoalsCalculator
import com.example.freestride.util.OfflineMapsManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class GoalsGearBackupTest {

    @Test
    fun weeklyGoalsAndStreakCalculationWorkAcrossDays() {
        val zone = ZoneOffset.UTC
        val today = LocalDate.of(2026, 12, 22)
        val times = listOf(
            today.atStartOfDay(zone).toInstant().toEpochMilli(),
            today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            today.minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli(),
            today.minusDays(10).atStartOfDay(zone).toInstant().toEpochMilli() // outside 7d & breaks streak
        )
        val dists = listOf(5_000.0, 6_000.0, 4_000.0, 10_000.0)
        val verts = listOf(120.0, 80.0, 50.0, 400.0)

        val progress = GoalsCalculator.calculateWeeklyProgress(
            activityStartTimesMillis = times,
            activityDistancesMeters = dists,
            activityVerticalMeters = verts,
            distanceGoalMeters = 30_000.0,
            verticalGoalMeters = 500.0,
            zone = zone,
            today = today
        )
        assertEquals(15_000.0, progress.distanceMeters, 0.01)
        assertEquals(0.5f, progress.distanceFraction, 0.01f)
        assertEquals(250.0, progress.verticalMeters, 0.01)
        assertEquals(0.5f, progress.verticalFraction, 0.01f)
        assertEquals(3, progress.currentDayStreak)
    }

    @Test
    fun gearNearThresholdTriggersAt85Percent() {
        assertFalse(GoalsCalculator.isGearNearThreshold(400_000.0, 500_000.0))
        assertTrue(GoalsCalculator.isGearNearThreshold(425_000.0, 500_000.0))
        assertFalse(GoalsCalculator.isGearNearThreshold(100_000.0, 0.0))
    }

    @Test
    fun offlineTileEstimateRespectsPolicyCap() {
        val small = OfflineMapsManager.estimateTiles(48.85, 48.86, 2.34, 2.36, 12, 13)
        assertTrue(small.tileCount > 0)
        assertFalse(small.exceedsPolicyCap)

        val huge = OfflineMapsManager.estimateTiles(48.0, 49.5, 1.5, 3.5, 10, 15)
        assertTrue(huge.exceedsPolicyCap)
    }

    @Test
    fun driveBackupPolicyRequiresExplicitConsentAndOnlineState() {
        assertFalse(DriveBackupPolicy.shouldUpload(isConfigured = true, hasExplicitUserConsent = false, isOnline = true))
        assertFalse(DriveBackupPolicy.shouldUpload(isConfigured = false, hasExplicitUserConsent = true, isOnline = true))
        assertFalse(DriveBackupPolicy.shouldUpload(isConfigured = true, hasExplicitUserConsent = true, isOnline = false))
        assertTrue(DriveBackupPolicy.shouldUpload(isConfigured = true, hasExplicitUserConsent = true, isOnline = true))

        assertTrue(DriveBackupPolicy.shouldQueueOffline(hasExplicitUserConsent = true, isOnline = false))
        assertFalse(DriveBackupPolicy.shouldQueueOffline(hasExplicitUserConsent = false, isOnline = false))
    }

    @Test
    fun mapLayerFromNameFallsBackToStandard() {
        assertEquals(MapLayer.STANDARD, MapLayer.fromName(null))
        assertEquals(MapLayer.STANDARD, MapLayer.fromName("BOGUS"))
        assertEquals(MapLayer.TERRAIN, MapLayer.fromName("TERRAIN"))
        assertEquals(MapLayer.SATELLITE, MapLayer.fromName("SATELLITE"))
        assertEquals("© OpenStreetMap contributors", MapLayer.STANDARD.attribution)
    }
}
