package com.example.freestride.ui.flyover

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.UserPreferencesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class FlyoverUiState(
    val title: String = "",
    val points: List<FlyoverPoint> = emptyList(),
    val totalDistanceMeters: Double = 0.0,
    val useMiles: Boolean = false,
    val isLoading: Boolean = true
)

class FlyoverViewModel(
    activityId: Long,
    activityRepository: ActivityRepository,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    val uiState: StateFlow<FlyoverUiState> = combine(
        activityRepository.observeActivityById(activityId),
        activityRepository.observeTrackPoints(activityId),
        userPreferencesRepository.preferences
    ) { activity, trackPoints, prefs ->
        val points = if (activity != null) {
            FlyoverPayloadBuilder.buildPoints(trackPoints, activity.encodedPolyline)
        } else {
            emptyList()
        }
        FlyoverUiState(
            title = activity?.title.orEmpty(),
            points = points,
            totalDistanceMeters = points.lastOrNull()?.distM ?: (activity?.distanceMeters ?: 0.0),
            useMiles = prefs.useMiles,
            isLoading = false
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = FlyoverUiState()
        )
}
