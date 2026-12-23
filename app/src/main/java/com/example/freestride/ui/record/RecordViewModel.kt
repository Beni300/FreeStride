package com.example.freestride.ui.record

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.R
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.GearDao
import com.example.freestride.data.local.GearEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.data.local.UserPreferences
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.LiveTrackingState
import com.example.freestride.data.model.MapLayer
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.TrackingStatus
import com.example.freestride.location.LocationTrackingService
import com.example.freestride.location.TrackingStateHolder
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.WorkoutMetricsCalculator
import com.example.freestride.widget.FreeStrideGlanceWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class RecordViewModel(
    private val activityRepository: ActivityRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val trackingStateHolder: TrackingStateHolder,
    private val gearDao: GearDao? = null
) : ViewModel() {

    val trackingState: StateFlow<LiveTrackingState> = trackingStateHolder.state

    val activeGear: StateFlow<List<GearEntity>> = (gearDao?.observeActiveGear() ?: flowOf(emptyList()))
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = emptyList()
        )

    val preferences: StateFlow<UserPreferences> = userPreferencesRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = UserPreferences()
        )

    private val _showSaveSheet = MutableStateFlow(false)
    val showSaveSheet: StateFlow<Boolean> = _showSaveSheet.asStateFlow()

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    private val _saveError = MutableStateFlow<String?>(null)
    val saveError: StateFlow<String?> = _saveError.asStateFlow()

    fun clearSaveError() {
        _saveError.value = null
    }

    init {
        viewModelScope.launch {
            val prefs = userPreferencesRepository.preferences.first()
            trackingStateHolder.update { state ->
                if (state.status == TrackingStatus.IDLE && state.trackPoints.isEmpty()) {
                    state.copy(sportType = prefs.preferredSport)
                } else {
                    state
                }
            }
        }
    }

    fun selectSport(context: Context, sportType: SportType) {
        if (trackingStateHolder.state.value.status != TrackingStatus.IDLE) {
            LocationTrackingService.sendAction(context, LocationTrackingService.ACTION_SET_SPORT, sportType)
        } else {
            trackingStateHolder.update { it.copy(sportType = sportType) }
        }
    }

    fun setMapLayer(mapLayer: MapLayer) {
        viewModelScope.launch {
            userPreferencesRepository.setMapLayer(mapLayer)
        }
    }

    fun setAutoPauseEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAutoPauseEnabled(enabled)
        }
    }

    fun setAudioCuesEnabled(enabled: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setAudioCuesEnabled(enabled)
        }
    }

    fun updatePreviewLocation(
        latitude: Double,
        longitude: Double,
        accuracyMeters: Float?,
        altitudeMeters: Double? = null
    ) {
        trackingStateHolder.update { state ->
            if (state.status == TrackingStatus.IDLE) {
                state.copy(
                    currentLatitude = latitude,
                    currentLongitude = longitude,
                    lastAccuracyMeters = accuracyMeters,
                    currentAltitudeMeters = altitudeMeters ?: state.currentAltitudeMeters
                )
            } else {
                state
            }
        }
    }

    fun startRecording(context: Context) {
        val sport = trackingStateHolder.state.value.sportType
        LocationTrackingService.sendAction(context, LocationTrackingService.ACTION_START, sport)
    }

    fun pauseRecording(context: Context) {
        LocationTrackingService.sendAction(context, LocationTrackingService.ACTION_PAUSE)
    }

    fun resumeRecording(context: Context) {
        LocationTrackingService.sendAction(context, LocationTrackingService.ACTION_RESUME)
    }

    fun finishAndOpenSheet(context: Context) {
        LocationTrackingService.sendAction(context, LocationTrackingService.ACTION_STOP)
        _showSaveSheet.value = true
    }

    fun dismissSaveSheet() {
        _showSaveSheet.value = false
    }

    fun discardWorkout(context: Context) {
        _showSaveSheet.value = false
        LocationTrackingService.sendAction(context, LocationTrackingService.ACTION_DISCARD)
        trackingStateHolder.reset()
    }

    private fun sportNameRes(sport: SportType): Int = when (sport) {
        SportType.RUN -> R.string.sport_run
        SportType.RIDE -> R.string.sport_ride
        SportType.WALK -> R.string.sport_walk
        SportType.HIKE -> R.string.sport_hike
        SportType.SKI -> R.string.sport_ski
        SportType.SNOWBOARD -> R.string.sport_snowboard
    }

    fun saveWorkout(
        context: Context? = null,
        title: String,
        sportType: SportType,
        gearId: Long? = null,
        onSaved: (Long) -> Unit
    ) {
        if (_isSaving.value) return
        _isSaving.value = true
        _saveError.value = null

        viewModelScope.launch {
            try {
                val snapshot = trackingStateHolder.state.value
                val encoded = PolylineEncoder.encode(
                    snapshot.trackPoints.map { it.latitude to it.longitude }
                )
                val duration = snapshot.elapsedMillis.coerceAtLeast(1000L)
                val safeDist = snapshot.distanceMeters.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val avgPace = if (safeDist >= 10.0) {
                    (duration / 1000.0) / (safeDist / 1000.0)
                } else {
                    0.0
                }

                val eleSummary = WorkoutMetricsCalculator.calculateElevationSummary(
                    snapshot.trackPoints.map { it.altitude }
                )
                val filteredMaxSpeed = WorkoutMetricsCalculator.calculateFilteredMaxSpeedMps(
                    speedsMps = snapshot.trackPoints.map { it.speedMps.toDouble() },
                    sportType = sportType
                )
                val movingMillis = if (snapshot.movingMillis > 0L) snapshot.movingMillis else duration
                val fallbackTitle = context?.getString(sportNameRes(sportType)) ?: sportType.displayName

                val entity = ActivityEntity(
                    title = title.trim().ifBlank { fallbackTitle },
                    sportType = sportType.name,
                    startTimeMillis = if (snapshot.startTimeMillis > 0L) snapshot.startTimeMillis else System.currentTimeMillis(),
                    durationMillis = duration,
                    distanceMeters = safeDist,
                    elevationGainMeters = maxOf(snapshot.elevationGainMeters, eleSummary.gainMeters).takeIf { it.isFinite() } ?: 0.0,
                    avgPaceSecondsPerKm = avgPace.takeIf { it.isFinite() } ?: 0.0,
                    encodedPolyline = encoded,
                    movingDurationMillis = movingMillis,
                    elevationLossMeters = maxOf(snapshot.elevationLossMeters, eleSummary.lossMeters).takeIf { it.isFinite() } ?: 0.0,
                    minElevationMeters = (if (eleSummary.hasValidAltitude) eleSummary.minMeters else snapshot.minElevationMeters).takeIf { it.isFinite() } ?: 0.0,
                    maxElevationMeters = (if (eleSummary.hasValidAltitude) eleSummary.maxMeters else snapshot.maxElevationMeters).takeIf { it.isFinite() } ?: 0.0,
                    maxSpeedMps = maxOf(snapshot.maxSpeedMps, filteredMaxSpeed).takeIf { it.isFinite() } ?: 0.0,
                    runsCount = snapshot.runsCount,
                    downhillDistanceMeters = snapshot.downhillDistanceMeters.takeIf { it.isFinite() } ?: 0.0,
                    downhillDurationMillis = snapshot.downhillDurationMillis,
                    verticalDropMeters = snapshot.verticalDropMeters.takeIf { it.isFinite() } ?: 0.0,
                    maxDownhillSpeedMps = snapshot.maxDownhillSpeedMps.takeIf { it.isFinite() } ?: 0.0,
                    gearId = gearId
                )
                val trackEntities = snapshot.trackPoints.map { pt ->
                    TrackPointEntity(
                        activityId = 0L,
                        latitude = pt.latitude,
                        longitude = pt.longitude,
                        altitude = pt.altitude.takeIf { it.isFinite() } ?: 0.0,
                        timestampMillis = pt.timestampMillis,
                        speedMps = pt.speedMps.takeIf { it.isFinite() } ?: 0f,
                        accuracyMeters = pt.accuracyMeters.takeIf { it.isFinite() } ?: 0f,
                        isLiftSegment = pt.isLiftSegment
                    )
                }

                val savedId = activityRepository.saveActivityWithPoints(entity, trackEntities)
                if (gearId != null && gearDao != null) {
                    val verticalAdd = if (sportType.isWinterSport) entity.verticalDropMeters else entity.elevationGainMeters
                    runCatching { gearDao.addMileage(gearId, entity.distanceMeters, verticalAdd) }
                }
                if (context != null) {
                    runCatching { FreeStrideGlanceWidget.refreshAll(context) }
                }
                trackingStateHolder.reset()
                _showSaveSheet.value = false
                onSaved(savedId)
            } catch (t: Throwable) {
                Log.e("RecordViewModel", "Failed to save workout", t)
                _saveError.value = t.localizedMessage ?: "Failed to save workout"
            } finally {
                _isSaving.value = false
            }
        }
    }
}
