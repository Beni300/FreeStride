package com.example.freestride

import com.example.freestride.data.model.SportType
import com.example.freestride.location.AutoPauseController
import com.example.freestride.location.AutoPauseTransition
import com.example.freestride.location.LiftEvent
import com.example.freestride.location.MotionSample
import com.example.freestride.location.SkiLiftDetector
import com.example.freestride.location.resolveEffectiveSpeedMps
import com.example.freestride.util.PisteMatcher
import com.example.freestride.util.WorkoutMetricsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SkiLiftAndAutoPauseTest {

    @Test
    fun steadyAscentEntersLiftAndSustainedDescentExitsAndCountsRun() {
        val detector = SkiLiftDetector()
        // Feed 5 steady chairlift samples over 20 seconds climbing +20m at ~4 m/s
        val events = (0..4).map { i ->
            detector.onSample(
                MotionSample(
                    timestampMillis = i * 5_000L,
                    speedMps = 4.0f,
                    altitudeMeters = 1800.0 + i * 5.0,
                    bearingDegrees = 45.0f
                )
            )
        }
        assertTrue(events.contains(LiftEvent.ENTERED_LIFT))
        assertTrue(detector.isOnLift)
        assertEquals(0, detector.runsCount)

        // Transition to downhill skiing (drop >= 5m at skiing speed)
        val exitEvent = detector.onSample(
            MotionSample(
                timestampMillis = 28_000L,
                speedMps = 9.5f,
                altitudeMeters = 1810.0,
                bearingDegrees = 220.0f
            )
        )
        assertEquals(LiftEvent.EXITED_LIFT_NEW_RUN, exitEvent)
        assertFalse(detector.isOnLift)
        assertEquals(1, detector.runsCount)
    }

    @Test
    fun fullAlpineSkiDayTracksTwoRunsLiftPauseVerticalDropAndOutlierFilteredSpeed() {
        val detector = SkiLiftDetector()
        val downhillAltitudes = mutableListOf<Double>()
        val downhillSpeeds = mutableListOf<Double>()
        var t = 0L

        // Downhill Run 1: 2200m -> 2120m (80m drop) at ~11 m/s
        for (i in 0..4) {
            val alt = 2200.0 - i * 20.0
            val speed = if (i == 2) 120.0f else 11.0f // includes a 120 m/s GPS spike
            detector.onSample(MotionSample(t, speed, alt, 180.0f))
            if (!detector.isOnLift) {
                downhillAltitudes.add(alt)
                downhillSpeeds.add(speed.toDouble())
            }
            t += 4_000L
        }
        assertFalse(detector.isOnLift)
        assertEquals(1, detector.runsCount)

        // Chairlift Ascent: 2120m -> 2160m steady 4.0 m/s, bearing 10°
        var enteredLift = false
        for (i in 1..6) {
            val alt = 2120.0 + i * 7.0
            val ev = detector.onSample(MotionSample(t, 4.0f, alt, 10.0f))
            if (ev == LiftEvent.ENTERED_LIFT) enteredLift = true
            t += 5_000L
        }
        assertTrue(enteredLift)
        assertTrue(detector.isOnLift)

        // Downhill Run 2: drop off top station 2162m -> 2100m (exits lift -> Run 2)
        val exitEv = detector.onSample(MotionSample(t, 12.5f, 2150.0, 190.0f))
        assertEquals(LiftEvent.EXITED_LIFT_NEW_RUN, exitEv)
        assertFalse(detector.isOnLift)
        assertEquals(2, detector.runsCount)
        downhillAltitudes.add(2150.0)
        downhillSpeeds.add(12.5)
        for (i in 1..4) {
            t += 4_000L
            val alt = 2150.0 - i * 12.5
            detector.onSample(MotionSample(t, 12.0f, alt, 190.0f))
            downhillAltitudes.add(alt)
            downhillSpeeds.add(12.0)
        }

        val eleSummary = WorkoutMetricsCalculator.calculateElevationSummary(downhillAltitudes)
        assertTrue(eleSummary.lossMeters >= 120.0)
        val maxFiltered = WorkoutMetricsCalculator.calculateFilteredMaxSpeedMps(downhillSpeeds, SportType.SKI)
        assertTrue("Expected outlier-filtered max ski speed < 25 m/s, got $maxFiltered", maxFiltered < 25.0)
        assertTrue("Expected realistic ski max speed >= 11 m/s, got $maxFiltered", maxFiltered >= 11.0)
    }

    @Test
    fun noisyOrFlatSamplesDoNotTriggerLift() {
        val detector = SkiLiftDetector()
        val events = (0..5).map { i ->
            detector.onSample(
                MotionSample(
                    timestampMillis = i * 5_000L,
                    speedMps = if (i % 2 == 0) 0.5f else 9.0f,
                    altitudeMeters = 1800.0 + i * 0.5,
                    bearingDegrees = (i * 50f) % 360f
                )
            )
        }
        assertFalse(events.contains(LiftEvent.ENTERED_LIFT))
        assertFalse(detector.isOnLift)
    }

    @Test
    fun autoPausePausesAndResumesForSkiAndSnowboard() {
        for (sport in listOf(SportType.SKI, SportType.SNOWBOARD)) {
            val controller = AutoPauseController(consecutiveToPause = 3, consecutiveToResume = 2)
            assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(0.2f, sport, true))
            assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(0.3f, sport, true))
            assertEquals(AutoPauseTransition.AUTO_PAUSE, controller.onSpeedSample(0.1f, sport, true))
            assertTrue(controller.isAutoPaused)

            assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(4.5f, sport, true))
            assertEquals(AutoPauseTransition.AUTO_RESUME, controller.onSpeedSample(6.2f, sport, true))
            assertFalse(controller.isAutoPaused)
        }
    }

    @Test
    fun manualPauseStrictlyOverridesAutoResume() {
        val controller = AutoPauseController(consecutiveToPause = 2, consecutiveToResume = 2)
        controller.onManualPause()
        assertTrue(controller.isManuallyPaused)

        // Even sustained fast samples must NOT auto-resume
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(5.0f, SportType.SKI, true))
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(12.0f, SportType.SNOWBOARD, true))
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(7.0f, SportType.RIDE, true))
        assertTrue(controller.isManuallyPaused)

        controller.onManualResume()
        assertFalse(controller.isManuallyPaused)
        assertFalse(controller.isAutoPaused)
    }

    @Test
    fun pisteMatcherHandlesEmptyMalformedAndMatchesValidDownhillRun() {
        assertTrue(PisteMatcher.parseGeoJson("").isEmpty())
        assertTrue(PisteMatcher.parseGeoJson("{not-valid-json").isEmpty())

        val aerialOnly = """
            {
              "type": "FeatureCollection",
              "features": [{
                "type": "Feature",
                "properties": { "aerialway": "chair_lift", "name": "Summit Express" },
                "geometry": { "type": "LineString", "coordinates": [[7.45, 46.20], [7.46, 46.21]] }
              }]
            }
        """.trimIndent()
        val parsedLift = PisteMatcher.parseGeoJson(aerialOnly)
        assertEquals(1, parsedLift.size)
        assertTrue(parsedLift.first().isAerialway)
        assertNull(
            PisteMatcher.matchDownhillRun(
                listOf(46.20 to 7.45, 46.21 to 7.46),
                parsedLift
            )
        )

        val validResort = """
            {
              "type": "FeatureCollection",
              "features": [{
                "type": "Feature",
                "properties": { "piste:name": "Lauberhorn", "piste:difficulty": "red" },
                "geometry": { "type": "LineString", "coordinates": [[7.9400, 46.5900], [7.9400, 46.5800]] }
              }]
            }
        """.trimIndent()
        val pistes = PisteMatcher.parseGeoJson(validResort)
        assertEquals(1, pistes.size)
        val matched = PisteMatcher.matchDownhillRun(
            listOf(46.5895 to 7.9401, 46.5850 to 7.9401, 46.5810 to 7.9401),
            pistes
        )
        assertNotNull(matched)
        assertEquals("Lauberhorn", matched!!.name)
        assertEquals("red", matched.difficulty)
    }

    @Test
    fun resolveEffectiveSpeedMpsFallsBackToDisplacementAndCapsSpikes() {
        // Emulator/chipset reports 0.0f despite 33m displacement in 3s -> ~11 m/s
        val derivedZero = resolveEffectiveSpeedMps(
            reportedSpeedMps = 0.0f,
            deltaMeters = 33.0,
            dtMillis = 3_000L,
            sportType = SportType.SKI
        )
        assertEquals(11.0f, derivedZero, 0.2f)

        // Null reported speed falls back to displacement
        val derivedNull = resolveEffectiveSpeedMps(
            reportedSpeedMps = null,
            deltaMeters = 12.0,
            dtMillis = 3_000L,
            sportType = SportType.SKI
        )
        assertEquals(4.0f, derivedNull, 0.2f)

        // Valid reported speed > 0.25 m/s is preferred
        val reported = resolveEffectiveSpeedMps(
            reportedSpeedMps = 8.5f,
            deltaMeters = 33.0,
            dtMillis = 3_000L,
            sportType = SportType.SKI
        )
        assertEquals(8.5f, reported, 0.01f)

        // Sub-2m GPS jitter stays 0
        val jitter = resolveEffectiveSpeedMps(
            reportedSpeedMps = 0.0f,
            deltaMeters = 1.5,
            dtMillis = 3_000L,
            sportType = SportType.RUN
        )
        assertEquals(0.0f, jitter, 0.01f)

        // Implausible GPS spike is capped to sport max plausible speed
        val spike = resolveEffectiveSpeedMps(
            reportedSpeedMps = 200.0f,
            deltaMeters = 500.0,
            dtMillis = 2_000L,
            sportType = SportType.RUN
        )
        assertTrue(spike <= 15.0f)
    }

    @Test
    fun disablingAutoPauseWhileAutoPausedResumesAndClearsState() {
        val controller = AutoPauseController(consecutiveToPause = 2, consecutiveToResume = 2)
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(0.1f, SportType.RUN, true))
        assertEquals(AutoPauseTransition.AUTO_PAUSE, controller.onSpeedSample(0.1f, SportType.RUN, true))
        assertTrue(controller.isAutoPaused)

        // Turning auto-pause off must emit AUTO_RESUME instead of trapping the workout
        assertEquals(AutoPauseTransition.AUTO_RESUME, controller.onSpeedSample(0.0f, SportType.RUN, false))
        assertFalse(controller.isAutoPaused)
        assertEquals(AutoPauseTransition.NONE, controller.onAutoPauseDisabled())
    }

    @Test
    fun skiLiftDetectorClearsWindowOnExitTracksTrueMaxAndHandlesMonotonicRollbackAndNorthBearing() {
        val detector = SkiLiftDetector()
        // Ascent with true-north bearing 0f and wall-clock jump backwards on monotonic safe timestamps
        val enterEvents = (0..4).map { i ->
            detector.onSample(
                MotionSample(
                    timestampMillis = 100_000L - i * 10_000L, // wall clock moves backwards
                    speedMps = 4.0f,
                    altitudeMeters = 1800.0 + i * 5.0,
                    bearingDegrees = 0.0f,
                    monotonicMillis = i * 5_000L // monotonic clock moves cleanly forward
                )
            )
        }
        assertTrue(enterEvents.contains(LiftEvent.ENTERED_LIFT))
        assertTrue(detector.isOnLift)
        assertEquals(1820.0, detector.peakLiftAltitude, 0.01)

        // Exit lift downhill
        val exitEvent = detector.onSample(
            MotionSample(
                timestampMillis = 200_000L,
                speedMps = 9.0f,
                altitudeMeters = 1810.0,
                bearingDegrees = 180.0f,
                monotonicMillis = 28_000L
            )
        )
        assertEquals(LiftEvent.EXITED_LIFT_NEW_RUN, exitEvent)
        assertFalse(detector.isOnLift)

        // Single subsequent upward sample must NOT immediately re-trigger ON_LIFT because window was cleared
        val afterExit = detector.onSample(
            MotionSample(
                timestampMillis = 205_000L,
                speedMps = 4.0f,
                altitudeMeters = 1830.0,
                bearingDegrees = 0.0f,
                monotonicMillis = 33_000L
            )
        )
        assertEquals(LiftEvent.NONE, afterExit)
        assertFalse(detector.isOnLift)
    }
}
