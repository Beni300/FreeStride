package com.example.freestride.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.freestride.data.model.AccentColor
import com.example.freestride.data.model.AppIconVariant
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.data.model.MapLayer
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "freestride_prefs")

data class UserPreferences(
    val athleteName: String = "Athlete",
    val useMiles: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val appearanceStyle: AppearanceStyle = AppearanceStyle.STANDARD,
    val accentColor: AccentColor = AccentColor.LIME,
    val preferredSport: SportType = SportType.RUN,
    val mapLayer: MapLayer = MapLayer.STANDARD,
    val hasCompletedOnboarding: Boolean = false,
    val accountDisplayName: String? = null,
    val accountEmail: String? = null,
    val authProvider: String? = null,
    val autoPauseEnabled: Boolean = true,
    val audioCuesEnabled: Boolean = false,
    val weeklyDistanceGoalMeters: Double = 25_000.0,
    val weeklyVerticalGoalMeters: Double = 500.0,
    val healthConnectEnabled: Boolean = false,
    val localBackupTreeUri: String? = null,
    val driveBackupEnabled: Boolean = false,
    val driveBackupConsented: Boolean = false,
    val pendingDriveBackup: Boolean = false,
    val lastBackupMillis: Long = 0L,
    val appLanguage: String? = null,
    val appIconVariant: AppIconVariant = AppIconVariant.OBSIDIAN
)

class UserPreferencesRepository(private val dataStore: DataStore<Preferences>) {

    constructor(context: Context) : this(context.dataStore)

    private object Keys {
        val ATHLETE_NAME = stringPreferencesKey("athlete_name")
        val USE_MILES = booleanPreferencesKey("use_miles")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val APPEARANCE_STYLE = stringPreferencesKey("appearance_style")
        val ACCENT_COLOR = stringPreferencesKey("accent_color")
        val PREFERRED_SPORT = stringPreferencesKey("preferred_sport")
        val MAP_LAYER = stringPreferencesKey("map_layer")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val ACCOUNT_DISPLAY_NAME = stringPreferencesKey("account_display_name")
        val ACCOUNT_EMAIL = stringPreferencesKey("account_email")
        val AUTH_PROVIDER = stringPreferencesKey("auth_provider")
        val AUTO_PAUSE_ENABLED = booleanPreferencesKey("auto_pause_enabled")
        val AUDIO_CUES_ENABLED = booleanPreferencesKey("audio_cues_enabled")
        val WEEKLY_DISTANCE_GOAL_METERS = doublePreferencesKey("weekly_distance_goal_meters")
        val WEEKLY_VERTICAL_GOAL_METERS = doublePreferencesKey("weekly_vertical_goal_meters")
        val HEALTH_CONNECT_ENABLED = booleanPreferencesKey("health_connect_enabled")
        val LOCAL_BACKUP_TREE_URI = stringPreferencesKey("local_backup_tree_uri")
        val DRIVE_BACKUP_ENABLED = booleanPreferencesKey("drive_backup_enabled")
        val DRIVE_BACKUP_CONSENTED = booleanPreferencesKey("drive_backup_consented")
        val PENDING_DRIVE_BACKUP = booleanPreferencesKey("pending_drive_backup")
        val LAST_BACKUP_MILLIS = longPreferencesKey("last_backup_millis")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val APP_ICON_VARIANT = stringPreferencesKey("app_icon_variant")
    }

    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            athleteName = prefs[Keys.ATHLETE_NAME]?.takeIf { it.isNotBlank() } ?: "Athlete",
            useMiles = prefs[Keys.USE_MILES] ?: false,
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
            appearanceStyle = AppearanceStyle.fromName(prefs[Keys.APPEARANCE_STYLE]),
            accentColor = AccentColor.fromName(prefs[Keys.ACCENT_COLOR]),
            preferredSport = prefs[Keys.PREFERRED_SPORT]?.let { SportType.fromString(it) } ?: SportType.RUN,
            mapLayer = MapLayer.fromName(prefs[Keys.MAP_LAYER]),
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false,
            accountDisplayName = prefs[Keys.ACCOUNT_DISPLAY_NAME]?.takeIf { it.isNotBlank() },
            accountEmail = prefs[Keys.ACCOUNT_EMAIL]?.takeIf { it.isNotBlank() },
            authProvider = prefs[Keys.AUTH_PROVIDER]?.takeIf { it.isNotBlank() },
            autoPauseEnabled = prefs[Keys.AUTO_PAUSE_ENABLED] ?: true,
            audioCuesEnabled = prefs[Keys.AUDIO_CUES_ENABLED] ?: false,
            weeklyDistanceGoalMeters = prefs[Keys.WEEKLY_DISTANCE_GOAL_METERS] ?: 25_000.0,
            weeklyVerticalGoalMeters = prefs[Keys.WEEKLY_VERTICAL_GOAL_METERS] ?: 500.0,
            healthConnectEnabled = prefs[Keys.HEALTH_CONNECT_ENABLED] ?: false,
            localBackupTreeUri = prefs[Keys.LOCAL_BACKUP_TREE_URI]?.takeIf { it.isNotBlank() },
            driveBackupEnabled = prefs[Keys.DRIVE_BACKUP_ENABLED] ?: false,
            driveBackupConsented = prefs[Keys.DRIVE_BACKUP_CONSENTED] ?: false,
            pendingDriveBackup = prefs[Keys.PENDING_DRIVE_BACKUP] ?: false,
            lastBackupMillis = prefs[Keys.LAST_BACKUP_MILLIS] ?: 0L,
            appLanguage = prefs[Keys.APP_LANGUAGE]?.takeIf { it.isNotBlank() },
            appIconVariant = AppIconVariant.fromName(prefs[Keys.APP_ICON_VARIANT])
        )
    }

    suspend fun setAthleteName(name: String) {
        dataStore.edit { it[Keys.ATHLETE_NAME] = name.trim().ifBlank { "Athlete" } }
    }

    suspend fun setAppIconVariant(variant: AppIconVariant) {
        dataStore.edit { it[Keys.APP_ICON_VARIANT] = variant.name }
    }

    suspend fun setUseMiles(useMiles: Boolean) {
        dataStore.edit { it[Keys.USE_MILES] = useMiles }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setAppearanceStyle(style: AppearanceStyle) {
        dataStore.edit { it[Keys.APPEARANCE_STYLE] = style.name }
    }

    suspend fun setAccentColor(accent: AccentColor) {
        dataStore.edit { it[Keys.ACCENT_COLOR] = accent.name }
    }

    suspend fun setPreferredSport(sportType: SportType) {
        dataStore.edit { it[Keys.PREFERRED_SPORT] = sportType.name }
    }

    suspend fun setMapLayer(mapLayer: MapLayer) {
        dataStore.edit { it[Keys.MAP_LAYER] = mapLayer.name }
    }

    suspend fun setAutoPauseEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_PAUSE_ENABLED] = enabled }
    }

    suspend fun setAudioCuesEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUDIO_CUES_ENABLED] = enabled }
    }

    suspend fun setWeeklyGoals(distanceMeters: Double, verticalMeters: Double) {
        dataStore.edit {
            it[Keys.WEEKLY_DISTANCE_GOAL_METERS] = distanceMeters.coerceAtLeast(1000.0)
            it[Keys.WEEKLY_VERTICAL_GOAL_METERS] = verticalMeters.coerceAtLeast(50.0)
        }
    }

    suspend fun setHealthConnectEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.HEALTH_CONNECT_ENABLED] = enabled }
    }

    suspend fun setLocalBackupTreeUri(uri: String?) {
        dataStore.edit {
            if (uri.isNullOrBlank()) it.remove(Keys.LOCAL_BACKUP_TREE_URI)
            else it[Keys.LOCAL_BACKUP_TREE_URI] = uri
        }
    }

    suspend fun setDriveBackupConsent(enabled: Boolean, consented: Boolean) {
        dataStore.edit {
            it[Keys.DRIVE_BACKUP_ENABLED] = enabled
            it[Keys.DRIVE_BACKUP_CONSENTED] = consented
            if (!consented) it[Keys.PENDING_DRIVE_BACKUP] = false
        }
    }

    suspend fun setPendingDriveBackup(pending: Boolean) {
        dataStore.edit { it[Keys.PENDING_DRIVE_BACKUP] = pending }
    }

    suspend fun setLastBackupMillis(timestampMillis: Long) {
        dataStore.edit { it[Keys.LAST_BACKUP_MILLIS] = timestampMillis }
    }

    suspend fun setAppLanguage(languageTag: String?) {
        dataStore.edit {
            if (languageTag.isNullOrBlank()) it.remove(Keys.APP_LANGUAGE)
            else it[Keys.APP_LANGUAGE] = languageTag
        }
    }

    suspend fun setAccountInfo(
        displayName: String?,
        email: String?,
        provider: String
    ) {
        dataStore.edit { prefs ->
            if (!displayName.isNullOrBlank()) {
                prefs[Keys.ACCOUNT_DISPLAY_NAME] = displayName.trim()
                prefs[Keys.ATHLETE_NAME] = displayName.trim()
            }
            if (!email.isNullOrBlank()) {
                prefs[Keys.ACCOUNT_EMAIL] = email.trim()
            } else {
                prefs.remove(Keys.ACCOUNT_EMAIL)
            }
            prefs[Keys.AUTH_PROVIDER] = provider
        }
    }

    suspend fun signOutAccount() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.ACCOUNT_DISPLAY_NAME)
            prefs.remove(Keys.ACCOUNT_EMAIL)
            prefs[Keys.AUTH_PROVIDER] = "local"
            prefs[Keys.DRIVE_BACKUP_ENABLED] = false
            prefs[Keys.DRIVE_BACKUP_CONSENTED] = false
            prefs[Keys.PENDING_DRIVE_BACKUP] = false
        }
    }

    suspend fun completeOnboarding(
        athleteName: String,
        useMiles: Boolean,
        themeMode: ThemeMode,
        appearanceStyle: AppearanceStyle = AppearanceStyle.STANDARD,
        preferredSport: SportType,
        accountDisplayName: String? = null,
        accountEmail: String? = null,
        authProvider: String = "local"
    ) {
        dataStore.edit { prefs ->
            prefs[Keys.ATHLETE_NAME] = athleteName.trim().ifBlank { "Athlete" }
            prefs[Keys.USE_MILES] = useMiles
            prefs[Keys.THEME_MODE] = themeMode.name
            prefs[Keys.APPEARANCE_STYLE] = appearanceStyle.name
            prefs[Keys.PREFERRED_SPORT] = preferredSport.name
            prefs[Keys.HAS_COMPLETED_ONBOARDING] = true
            prefs[Keys.AUTH_PROVIDER] = authProvider
            if (!accountDisplayName.isNullOrBlank()) {
                prefs[Keys.ACCOUNT_DISPLAY_NAME] = accountDisplayName.trim()
            }
            if (!accountEmail.isNullOrBlank()) {
                prefs[Keys.ACCOUNT_EMAIL] = accountEmail.trim()
            }
        }
    }
}
