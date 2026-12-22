package com.example.freestride

import com.example.freestride.data.model.SportType
import com.example.freestride.location.AutoPauseController
import com.example.freestride.location.AutoPauseTransition
import com.example.freestride.location.LiftEvent
import com.example.freestride.location.MotionSample
import com.example.freestride.location.SkiLiftDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun autoPausePausesAndResumesOnConsecutiveReadings() {
        val controller = AutoPauseController(consecutiveToPause = 3, consecutiveToResume = 2)
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(0.2f, SportType.RUN, true))
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(0.2f, SportType.RUN, true))
        assertEquals(AutoPauseTransition.AUTO_PAUSE, controller.onSpeedSample(0.2f, SportType.RUN, true))
        assertTrue(controller.isAutoPaused)

        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(3.2f, SportType.RUN, true))
        assertEquals(AutoPauseTransition.AUTO_RESUME, controller.onSpeedSample(3.4f, SportType.RUN, true))
        assertFalse(controller.isAutoPaused)
    }

    @Test
    fun manualPauseStrictlyOverridesAutoResume() {
        val controller = AutoPauseController(consecutiveToPause = 2, consecutiveToResume = 2)
        controller.onManualPause()
        assertTrue(controller.isManuallyPaused)

        // Even sustained fast samples must NOT auto-resume
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(5.0f, SportType.RIDE, true))
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(6.0f, SportType.RIDE, true))
        assertEquals(AutoPauseTransition.NONE, controller.onSpeedSample(7.0f, SportType.RIDE, true))
        assertTrue(controller.isManuallyPaused)

        controller.onManualResume()
        assertFalse(controller.isManuallyPaused)
        assertFalse(controller.isAutoPaused)
    }
}
