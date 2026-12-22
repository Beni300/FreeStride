package com.example.freestride.ui.feed

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.SportType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class FeedUiState(
    val activities: List<ActivityEntity> = emptyList(),
    val selectedFilter: SportType? = null,
    val useMiles: Boolean = false,
    val isLoading: Boolean = true
)

class FeedViewModel(
    private val activityRepository: ActivityRepository,
    userPreferencesRepository: UserPreferencesRepository
) : ViewModel() {

    private val selectedFilter = MutableStateFlow<SportType?>(null)

    val uiState: StateFlow<FeedUiState> = combine(
        activityRepository.observeAllActivities(),
        userPreferencesRepository.preferences,
        selectedFilter
    ) { allActivities, prefs, filter ->
        val filtered = if (filter == null) {
            allActivities
        } else {
            allActivities.filter { SportType.fromString(it.sportType) == filter }
        }
        FeedUiState(
            activities = filtered,
            selectedFilter = filter,
            useMiles = prefs.useMiles,
            isLoading = false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = FeedUiState()
    )

    fun selectFilter(sportType: SportType?) {
        selectedFilter.value = sportType
    }

    fun deleteActivity(id: Long) {
        viewModelScope.launch {
            activityRepository.deleteActivity(id)
        }
    }
}
