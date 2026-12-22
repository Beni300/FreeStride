package com.example.freestride.location

import com.example.freestride.data.model.LiveTrackingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class TrackingStateHolder {
    private val _state = MutableStateFlow(LiveTrackingState())
    val state: StateFlow<LiveTrackingState> = _state.asStateFlow()

    fun update(transform: (LiveTrackingState) -> LiveTrackingState) {
        _state.update(transform)
    }

    fun reset() {
        val currentSport = _state.value.sportType
        _state.value = LiveTrackingState(sportType = currentSport)
    }
}
