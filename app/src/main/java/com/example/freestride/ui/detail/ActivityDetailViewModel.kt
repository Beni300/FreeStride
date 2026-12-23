package com.example.freestride.ui.detail

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.GearDao
import com.example.freestride.data.local.GearEntity
import com.example.freestride.data.local.PrivacyZoneDao
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.MapLayer
import com.example.freestride.data.model.SplitItem
import com.example.freestride.data.model.SportType
import com.example.freestride.integration.HealthConnectManager
import com.example.freestride.util.ElevationChartData
import com.example.freestride.util.PisteMatcher
import com.example.freestride.util.RawMetricPoint
import com.example.freestride.util.SpeedChartData
import com.example.freestride.util.WorkoutMetricsCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ActivityDetailUiState(
    val activity: ActivityEntity? = null,
    val trackPoints: List<TrackPointEntity> = emptyList(),
    val splits: List<SplitItem> = emptyList(),
    val elevationChart: ElevationChartData = ElevationChartData(),
    val speedChart: SpeedChartData = SpeedChartData(),
    val avgSpeedDisplay: Double = 0.0,
    val maxSpeedDisplay: Double = 0.0,
    val movingDurationMillis: Long = 0L,
    val elevationLossMeters: Double = 0.0,
    val minElevationMeters: Double = 0.0,
    val maxElevationMeters: Double = 0.0,
    val availableGear: List<GearEntity> = emptyList(),
    val privacyZones: List<PrivacyZoneEntity> = emptyList(),
    val mapLayer: MapLayer = MapLayer.STANDARD,
    val useMiles: Boolean = false,
    val isLoading: Boolean = true
)

class ActivityDetailViewModel(
    private val activityId: Long,
    private val activityRepository: ActivityRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    private val gearDao: GearDao? = null,
    private val privacyZoneDao: PrivacyZoneDao? = null
) : ViewModel() {

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val uiState: StateFlow<ActivityDetailUiState> = combine(
        activityRepository.observeActivityById(activityId),
        activityRepository.observeTrackPoints(activityId),
        userPreferencesRepository.preferences,
        gearDao?.observeAllGear() ?: flowOf(emptyList()),
        privacyZoneDao?.observeAllZones() ?: flowOf(emptyList())
    ) { activity, points, prefs, gear, zones ->
        val splits = activityRepository.computeSplits(points, prefs.useMiles)
        val sport = activity?.let { SportType.fromString(it.sportType) } ?: SportType.RUN
        val speedFactor = if (prefs.useMiles) 2.236936 else 3.6 // m/s -> mph or km/h

        val rawPoints = points.map {
            RawMetricPoint(
                latitude = it.latitude,
                longitude = it.longitude,
                altitudeMeters = it.altitude,
                timestampMillis = it.timestampMillis,
                speedMps = it.speedMps
            )
        }

        val eleSummary = WorkoutMetricsCalculator.calculateElevationSummary(
            rawPoints.map { it.altitudeMeters }
        )
        val movingMillis = when {
            activity != null && activity.movingDurationMillis > 0L -> activity.movingDurationMillis
            rawPoints.size >= 2 -> {
                val segDists = rawPoints.zipWithNext { a, b ->
                    WorkoutMetricsCalculator.haversineMeters(a.latitude, a.longitude, b.latitude, b.longitude)
                }
                WorkoutMetricsCalculator.calculateMovingTimeMillis(
                    rawPoints.map { it.timestampMillis },
                    segDists
                ).takeIf { it > 0L } ?: (activity?.durationMillis ?: 0L)
            }
            else -> activity?.durationMillis ?: 0L
        }

        val avgSpeedMps = if (activity != null && movingMillis > 0L) {
            activity.distanceMeters / (movingMillis / 1000.0)
        } else {
            0.0
        }
        val filteredMaxMps = when {
            activity != null && activity.maxSpeedMps > 0.0 -> activity.maxSpeedMps
            else -> WorkoutMetricsCalculator.calculateFilteredMaxSpeedMps(
                rawPoints.map { it.speedMps.toDouble() },
                sport
            )
        }

        val elevationChart = WorkoutMetricsCalculator.buildElevationChart(
            points = rawPoints,
            useMiles = prefs.useMiles
        )
        val speedChart = WorkoutMetricsCalculator.buildSpeedChart(
            points = rawPoints,
            sportType = sport,
            useMiles = prefs.useMiles,
            fallbackAvgSpeedMps = avgSpeedMps
        )

        val resolvedMaxSpeedMps = maxOf(
            filteredMaxMps,
            speedChart.maxValue / speedFactor,
            if (filteredMaxMps > 0.0) avgSpeedMps.coerceAtMost(WorkoutMetricsCalculator.maxPlausibleSpeedMps(sport)) else 0.0
        )
        val safeAvgSpeedMps = if (resolvedMaxSpeedMps > 0.0) {
            minOf(avgSpeedMps, resolvedMaxSpeedMps)
        } else {
            avgSpeedMps
        }

        ActivityDetailUiState(
            activity = activity,
            trackPoints = points,
            splits = splits,
            elevationChart = elevationChart,
            speedChart = speedChart,
            avgSpeedDisplay = (safeAvgSpeedMps * speedFactor).takeIf { it.isFinite() } ?: 0.0,
            maxSpeedDisplay = (resolvedMaxSpeedMps * speedFactor).takeIf { it.isFinite() } ?: 0.0,
            movingDurationMillis = movingMillis,
            elevationLossMeters = maxOf(activity?.elevationLossMeters ?: 0.0, eleSummary.lossMeters).takeIf { it.isFinite() } ?: 0.0,
            minElevationMeters = (if (eleSummary.hasValidAltitude) eleSummary.minMeters else (activity?.minElevationMeters ?: 0.0)).takeIf { it.isFinite() } ?: 0.0,
            maxElevationMeters = (if (eleSummary.hasValidAltitude) eleSummary.maxMeters else (activity?.maxElevationMeters ?: 0.0)).takeIf { it.isFinite() } ?: 0.0,
            availableGear = gear,
            privacyZones = zones,
            mapLayer = prefs.mapLayer,
            useMiles = prefs.useMiles,
            isLoading = false
        )
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ActivityDetailUiState()
    )

    fun setMapLayer(mapLayer: MapLayer) {
        viewModelScope.launch {
            runCatching { userPreferencesRepository.setMapLayer(mapLayer) }
        }
    }

    fun assignGear(gearId: Long?) {
        viewModelScope.launch {
            runCatching {
                val current = uiState.value.activity ?: return@launch
                val oldGearId = current.gearId
                if (oldGearId == gearId) return@launch
                activityRepository.updateActivityGearId(activityId, gearId)
                val sport = SportType.fromString(current.sportType)
                val vert = if (sport.isWinterSport) current.verticalDropMeters else current.elevationGainMeters
                if (gearDao != null) {
                    if (oldGearId != null) {
                        gearDao.addMileage(oldGearId, -current.distanceMeters, -vert)
                    }
                    if (gearId != null) {
                        gearDao.addMileage(gearId, current.distanceMeters, vert)
                    }
                }
            }.onSuccess {
                _message.value = "Gear assignment updated."
            }.onFailure { err ->
                _message.value = "Could not update gear: ${err.localizedMessage ?: "error"}"
            }
        }
    }

    fun importResortPisteData(context: Context, uri: Uri) {
        viewModelScope.launch {
            val summary = withContext(Dispatchers.IO) {
                runCatching {
                    val geoJson = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        ?: error("Could not read GeoJSON file.")
                    PisteMatcher.saveResortCache(context.filesDir, geoJson)
                    val pistes = PisteMatcher.parseGeoJson(geoJson)
                    val downhillPts = uiState.value.trackPoints.filter { !it.isLiftSegment }
                        .map { it.latitude to it.longitude }
                    val matched = PisteMatcher.matchDownhillRun(downhillPts, pistes)
                    if (matched != null) {
                        "${matched.name} (${matched.difficulty})"
                    } else {
                        "${pistes.count { !it.isAerialway }} resort pistes cached (no direct match)"
                    }
                }
            }
            summary.onSuccess { text ->
                activityRepository.updateActivityPisteSummary(activityId, text)
                _message.value = "Piste data: $text"
            }.onFailure { err ->
                _message.value = "Resort import failed: ${err.localizedMessage}"
            }
        }
    }

    fun matchCachedPisteData(context: Context) {
        viewModelScope.launch {
            val matched = withContext(Dispatchers.IO) {
                val pistes = PisteMatcher.loadResortCache(context.filesDir)
                val downhillPts = uiState.value.trackPoints.filter { !it.isLiftSegment }
                    .map { it.latitude to it.longitude }
                PisteMatcher.matchDownhillRun(downhillPts, pistes)
            }
            if (matched != null) {
                val text = "${matched.name} (${matched.difficulty})"
                activityRepository.updateActivityPisteSummary(activityId, text)
                _message.value = "Matched piste: $text"
            } else {
                _message.value = "No matching cached piste found. Import a resort GeoJSON file first."
            }
        }
    }

    fun syncToHealthConnect(context: Context) {
        val current = uiState.value.activity ?: return
        viewModelScope.launch {
            val result = HealthConnectManager.writeWorkout(context, current, uiState.value.trackPoints)
            _message.value = result.fold(
                onSuccess = { "Synced workout to Health Connect." },
                onFailure = { it.localizedMessage ?: "Health Connect sync unavailable." }
            )
        }
    }

    fun exportGpx(context: Context, uri: Uri) {
        viewModelScope.launch {
            val result = activityRepository.exportActivityToGpx(context, activityId, uri)
            _message.value = result.fold(
                onSuccess = { "GPX file exported successfully." },
                onFailure = { "Export failed: ${it.localizedMessage ?: "Unknown error"}" }
            )
        }
    }

    fun deleteActivity(onDeleted: () -> Unit) {
        viewModelScope.launch {
            runCatching { activityRepository.deleteActivity(activityId) }
                .onSuccess { onDeleted() }
                .onFailure { err -> _message.value = "Delete failed: ${err.localizedMessage ?: "error"}" }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}
