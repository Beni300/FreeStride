package com.example.freestride.ui.profile

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.freestride.auth.GoogleSignInHelper
import com.example.freestride.auth.GoogleSignInResult
import com.example.freestride.backup.DriveBackupManager
import com.example.freestride.backup.LocalBackupManager
import com.example.freestride.backup.ScheduledBackupWorker
import com.example.freestride.data.ActivityRepository
import com.example.freestride.data.local.FreeStrideDatabase
import com.example.freestride.data.local.GearEntity
import com.example.freestride.data.local.OfflineRegionEntity
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.local.UserPreferences
import com.example.freestride.data.local.UserPreferencesRepository
import com.example.freestride.data.model.AppIconVariant
import com.example.freestride.data.model.AccentColor
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.ThemeMode
import com.example.freestride.util.AppIconManager
import com.example.freestride.util.LanguageManager
import com.example.freestride.widget.FreeStrideGlanceWidget
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProfileUiState(
    val preferences: UserPreferences = UserPreferences(),
    val workoutCount: Int = 0,
    val gearList: List<GearEntity> = emptyList(),
    val privacyZones: List<PrivacyZoneEntity> = emptyList(),
    val offlineRegions: List<OfflineRegionEntity> = emptyList(),
    val isBusy: Boolean = false
)

class ProfileViewModel(
    private val activityRepository: ActivityRepository,
    private val userPreferencesRepository: UserPreferencesRepository,
    val database: FreeStrideDatabase
) : ViewModel() {

    private val _isBusy = MutableStateFlow(false)
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val uiState: StateFlow<ProfileUiState> = combine(
        userPreferencesRepository.preferences,
        activityRepository.observeAllActivities(),
        database.gearDao().observeAllGear(),
        database.privacyZoneDao().observeAllZones(),
        database.offlineRegionDao().observeAllRegions()
    ) { prefs, activities, gear, zones, regions ->
        ProfileUiState(
            preferences = prefs,
            workoutCount = activities.size,
            gearList = gear,
            privacyZones = zones,
            offlineRegions = regions,
            isBusy = _isBusy.value
        )
    }.combine(_isBusy) { state, busy ->
        state.copy(isBusy = busy)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ProfileUiState()
    )

    fun updateAthleteName(name: String) {
        viewModelScope.launch {
            userPreferencesRepository.setAthleteName(name)
            _message.value = "Athlete profile updated."
        }
    }

    fun setUseMiles(useMiles: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setUseMiles(useMiles) }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { userPreferencesRepository.setThemeMode(mode) }
    }

    fun setAppearanceStyle(style: AppearanceStyle) {
        viewModelScope.launch { userPreferencesRepository.setAppearanceStyle(style) }
    }

    fun setAccentColor(accent: AccentColor) {
        viewModelScope.launch { userPreferencesRepository.setAccentColor(accent) }
    }

    fun setPreferredSport(sportType: SportType) {
        viewModelScope.launch { userPreferencesRepository.setPreferredSport(sportType) }
    }

    fun setAppLanguage(context: Context, tag: String?) {
        viewModelScope.launch {
            userPreferencesRepository.setAppLanguage(tag)
            LanguageManager.applyLanguage(context, tag)
            FreeStrideGlanceWidget.refreshAll(context)
        }
    }

    fun setAppIconVariant(context: Context, variant: AppIconVariant) {
        viewModelScope.launch {
            userPreferencesRepository.setAppIconVariant(variant)
            AppIconManager.applyIcon(context, variant)
            _message.value = "App icon updated."
        }
    }

    fun setAutoPauseEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setAutoPauseEnabled(enabled) }
    }

    fun setAudioCuesEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setAudioCuesEnabled(enabled) }
    }

    fun setHealthConnectEnabled(enabled: Boolean) {
        viewModelScope.launch { userPreferencesRepository.setHealthConnectEnabled(enabled) }
    }

    fun updateWeeklyGoals(distanceGoalMeters: Double, verticalGoalMeters: Double) {
        viewModelScope.launch {
            userPreferencesRepository.setWeeklyGoals(distanceGoalMeters, verticalGoalMeters)
            _message.value = "Weekly goals updated."
        }
    }

    fun addGear(name: String, gearType: String, thresholdMeters: Double) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            database.gearDao().insertGear(
                GearEntity(name = clean, gearType = gearType, thresholdMeters = thresholdMeters)
            )
            _message.value = "Added gear: $clean"
        }
    }

    fun deleteGear(id: Long) {
        viewModelScope.launch { database.gearDao().deleteGearById(id) }
    }

    fun addPrivacyZone(name: String, lat: Double, lon: Double, radiusMeters: Double) {
        val clean = name.trim().ifBlank { "Home" }
        viewModelScope.launch {
            database.privacyZoneDao().insertZone(
                PrivacyZoneEntity(name = clean, latitude = lat, longitude = lon, radiusMeters = radiusMeters)
            )
            _message.value = "Privacy zone added."
        }
    }

    fun deletePrivacyZone(id: Long) {
        viewModelScope.launch { database.privacyZoneDao().deleteZoneById(id) }
    }

    fun setLocalBackupFolder(context: Context, uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        viewModelScope.launch {
            userPreferencesRepository.setLocalBackupTreeUri(uri.toString())
            ScheduledBackupWorker.scheduleWeekly(context)
            _isBusy.value = true
            val res = LocalBackupManager.exportBackupToTree(context, uri, database)
            res.onSuccess { count ->
                userPreferencesRepository.setLastBackupMillis(System.currentTimeMillis())
                _message.value = "Backed up $count workouts to local folder."
            }.onFailure { err ->
                _message.value = "Local backup failed: ${err.localizedMessage}"
            }
            _isBusy.value = false
        }
    }

    fun setDriveBackupConsent(enabled: Boolean, consented: Boolean) {
        viewModelScope.launch {
            userPreferencesRepository.setDriveBackupConsent(enabled, consented)
            if (!enabled) {
                userPreferencesRepository.setPendingDriveBackup(false)
            }
        }
    }

    fun markDriveQueuePending() {
        viewModelScope.launch {
            userPreferencesRepository.setPendingDriveBackup(true)
            _message.value = "Queued for Google Drive backup when online."
        }
    }

    fun performDriveUpload(context: Context, accessToken: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = DriveBackupManager.uploadBackup(context, accessToken, database)
            res.onSuccess { count ->
                userPreferencesRepository.setPendingDriveBackup(false)
                userPreferencesRepository.setLastBackupMillis(System.currentTimeMillis())
                _message.value = "Backed up $count workouts to Google Drive."
            }.onFailure { err ->
                userPreferencesRepository.setPendingDriveBackup(true)
                _message.value = "Drive backup queued: ${err.localizedMessage}"
            }
            _isBusy.value = false
        }
    }

    fun performDriveRestore(context: Context, accessToken: String) {
        viewModelScope.launch {
            _isBusy.value = true
            val res = DriveBackupManager.restoreBackup(context, accessToken, database)
            res.onSuccess { count ->
                _message.value = "Restored $count workouts from Google Drive."
            }.onFailure { err ->
                _message.value = "Drive restore failed: ${err.localizedMessage}"
            }
            _isBusy.value = false
        }
    }

    fun connectGoogleAccount(context: Context) {
        viewModelScope.launch {
            _isBusy.value = true
            when (val result = GoogleSignInHelper.signInWithGoogle(context)) {
                is GoogleSignInResult.Success -> {
                    userPreferencesRepository.setAccountInfo(
                        displayName = result.displayName,
                        email = result.email,
                        provider = "google"
                    )
                    _message.value = "Signed in as ${result.email ?: result.displayName}"
                }
                is GoogleSignInResult.NotConfigured -> _message.value = result.message
                GoogleSignInResult.Cancelled -> Unit
                is GoogleSignInResult.Error -> _message.value = result.message
            }
            _isBusy.value = false
        }
    }

    fun signOut() {
        viewModelScope.launch {
            userPreferencesRepository.signOutAccount()
            userPreferencesRepository.setDriveBackupConsent(enabled = false, consented = false)
            _message.value = "Switched back to offline local profile."
        }
    }

    fun importGpx(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = activityRepository.importGpxFromUri(context, uri)
            _message.value = result.fold(
                onSuccess = { count ->
                    when (count) {
                        0 -> "These workouts are already in FreeStride."
                        1 -> "Imported 1 workout from GPX."
                        else -> "Imported $count workouts from GPX."
                    }
                },
                onFailure = { "Import failed: ${it.localizedMessage ?: "Invalid GPX file"}" }
            )
            _isBusy.value = false
        }
    }

    fun exportAllData(context: Context, uri: Uri) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = activityRepository.exportAllActivitiesToGpx(context, uri)
            _message.value = result.fold(
                onSuccess = { count ->
                    if (count == 1) "Exported 1 workout." else "Exported $count workouts."
                },
                onFailure = { "Export failed: ${it.localizedMessage ?: "Unknown error"}" }
            )
            _isBusy.value = false
        }
    }

    fun showMessage(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }
}
