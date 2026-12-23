package com.example.freestride

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.ActivityDao
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.RecordedPoint
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.location.ElevationTracker
import com.example.freestride.location.TrackPointLog
import com.example.freestride.location.TrackingStateHolder
import com.example.freestride.ui.record.RecordViewModel
import com.example.freestride.util.WorkoutMetricsCalculator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.lang.reflect.Proxy

class RecordingSafetyTest {

    private fun point(i: Int, altitude: Double = 100.0) =
        RecordedPoint(48.0 + i * 0.001, 2.0, altitude, 1_000L * i, 3f, 5f)

    @Test
    fun failedSaveShowsErrorKeepsWorkoutAndSucceedsOnRetry() = runBlocking {
        var diskFull = true
        val dao = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(ActivityDao::class.java)) { _, method, _ ->
            if (diskFull) throw IllegalStateException("disk full")
            check(method.name == "insertActivityWithPoints")
            7L
        } as ActivityDao
        val emptyStore = object : DataStore<Preferences> {
            override val data = flowOf(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) = error("unused")
        }
        val holder = TrackingStateHolder()
        holder.update { it.copy(status = TrackingStatus.PAUSED, distanceMeters = 500.0, elapsedMillis = 60_000L, trackPoints = List(5, ::point)) }
        val workout = holder.state.value
        val viewModel = RecordViewModel(
            activityRepository = ActivityRepository(dao),
            userPreferencesRepository = UserPreferencesRepository(emptyStore),
            trackingStateHolder = holder,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        )
        val savedId = CompletableDeferred<Long>()

        viewModel.saveWorkout(title = "Run", sportType = SportType.RUN, onSaved = { savedId.complete(it) })
        withTimeout(5_000L) {
            assertEquals(R.string.error_save_workout, viewModel.saveError.first { it != null })
            viewModel.isSaving.first { !it }
        }
        assertEquals("a failed save must not touch the workout", workout, holder.state.value)

        diskFull = false
        viewModel.saveWorkout(title = "Run", sportType = SportType.RUN, onSaved = { savedId.complete(it) })
        assertEquals(7L, withTimeout(5_000L) { savedId.await() })
        assertNull(viewModel.saveError.value)
        assertEquals(TrackingStatus.IDLE, holder.state.value.status)
    }

    @Test
    fun downhillDistanceCountsOnlyConfirmedDescents() {
        val tracker = ElevationTracker(hysteresisMeters = 2.0)
        val altitudes = listOf<Double?>(
            100.0, 100.0, 100.0,  // flat traverse
            99.0, 97.0,           // drop confirmed after 2 x 10 m
            96.0, null, 94.0,     // drop with one unknown altitude: 3 x 10 m
            96.0, 98.0            // climb
        )
        val changes = altitudes.map { tracker.onSample(it, 10.0) }
        assertEquals(50.0, changes.sumOf { it.downhillDistanceMeters }, 0.001)
        assertEquals(6.0, changes.sumOf { it.lossMeters }, 0.001)
        assertEquals(4.0, changes.sumOf { it.gainMeters }, 0.001)

        tracker.reset()
        assertEquals("after a lift the new altitude is the baseline", 0.0, tracker.onSample(500.0, 10.0).gainMeters, 0.0)
    }

    @Test
    fun trackPointViewsStayUnchangedWhileTheLogGrows() {
        val expected = List(600, ::point)
        val log = TrackPointLog(expected.take(3))
        val views = expected.drop(3).map(log::add)
        assertEquals(expected.take(4), views.first())
        assertEquals(expected, views.last())
    }

    @Test
    fun unknownAltitudesUseTheNearestKnownOne() {
        val nan = Double.NaN
        assertEquals(listOf(50.0, 50.0, 50.0, 60.0), WorkoutMetricsCalculator.fillUnknownAltitudes(listOf(nan, 50.0, nan, 60.0)))
        assertEquals(listOf(0.0, 0.0), WorkoutMetricsCalculator.fillUnknownAltitudes(listOf(nan, nan)))
    }
}
