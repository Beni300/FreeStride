package com.example.freestride.ui.onboarding

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.auth.GoogleSignInHelper
import com.example.freestride.auth.GoogleSignInResult
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.ThemeMode
import com.example.freestride.location.TrackingStateHolder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class OnboardingUiState(
    val athleteName: String = "",
    val useMiles: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appearanceStyle: AppearanceStyle = AppearanceStyle.STANDARD,
    val preferredSport: SportType = SportType.RUN,
    val appLanguage: String? = null,
    val accountDisplayName: String? = null,
    val accountEmail: String? = null,
    val authProvider: String = "local",
    val isSigningIn: Boolean = false,
    val isSaving: Boolean = false,
    val statusMessage: String? = null
)

class OnboardingViewModel(
    private val userPreferencesRepository: UserPreferencesRepository,
    private val trackingStateHolder: TrackingStateHolder
) : ViewModel() {

    private val _uiState = MutableStateFlow(OnboardingUiState())
    val uiState: StateFlow<OnboardingUiState> = _uiState.asStateFlow()

    fun updateAthleteName(name: String) {
        _uiState.update { it.copy(athleteName = name) }
    }

    fun setUseMiles(useMiles: Boolean) {
        _uiState.update { it.copy(useMiles = useMiles) }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(themeMode = mode) }
        // Preview theme change live while on onboarding
        viewModelScope.launch {
            userPreferencesRepository.setThemeMode(mode)
        }
    }

    fun setPreferredSport(sport: SportType) {
        _uiState.update { it.copy(preferredSport = sport) }
    }

    fun setAppearanceStyle(style: AppearanceStyle) {
        _uiState.update { it.copy(appearanceStyle = style) }
        viewModelScope.launch {
            userPreferencesRepository.setAppearanceStyle(style)
        }
    }

    fun setAppLanguage(context: Context, languageTag: String?) {
        _uiState.update { it.copy(appLanguage = languageTag) }
        viewModelScope.launch {
            userPreferencesRepository.setAppLanguage(languageTag)
            com.example.freestride.util.LanguageManager.applyLanguage(context, languageTag)
        }
    }

    fun continueWithGoogle(context: Context) {
        if (_uiState.value.isSigningIn) return
        _uiState.update { it.copy(isSigningIn = true, statusMessage = null) }
        viewModelScope.launch {
            val result = GoogleSignInHelper.signInWithGoogle(context)
            when (result) {
                is GoogleSignInResult.Success -> {
                    _uiState.update {
                        it.copy(
                            athleteName = it.athleteName.ifBlank { result.displayName },
                            accountDisplayName = result.displayName,
                            accountEmail = result.email,
                            authProvider = "google",
                            isSigningIn = false,
                            statusMessage = "Signed in as ${result.email ?: result.displayName}"
                        )
                    }
                }
                is GoogleSignInResult.NotConfigured -> {
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            statusMessage = result.message
                        )
                    }
                }
                GoogleSignInResult.Cancelled -> {
                    _uiState.update { it.copy(isSigningIn = false) }
                }
                is GoogleSignInResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isSigningIn = false,
                            statusMessage = result.message
                        )
                    }
                }
            }
        }
    }

    fun continueOffline() {
        _uiState.update {
            it.copy(
                accountDisplayName = null,
                accountEmail = null,
                authProvider = "local",
                statusMessage = "Offline mode selected — all data stays on this device."
            )
        }
    }

    fun completeOnboarding(onComplete: () -> Unit) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        val state = _uiState.value
        val finalName = state.athleteName.trim().ifBlank { "Athlete" }
        viewModelScope.launch {
            userPreferencesRepository.completeOnboarding(
                athleteName = finalName,
                useMiles = state.useMiles,
                themeMode = state.themeMode,
                appearanceStyle = state.appearanceStyle,
                preferredSport = state.preferredSport,
                accountDisplayName = state.accountDisplayName,
                accountEmail = state.accountEmail,
                authProvider = state.authProvider
            )
            trackingStateHolder.update { it.copy(sportType = state.preferredSport) }
            _uiState.update { it.copy(isSaving = false) }
            onComplete()
        }
    }
}
