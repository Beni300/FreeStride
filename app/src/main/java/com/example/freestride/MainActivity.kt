package com.example.freestride

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.LaunchIntroOverlay
import com.example.freestride.ui.navigation.FreeStrideNavHost
import com.example.freestride.ui.theme.BrandObsidian
import com.example.freestride.ui.theme.FreeStrideTheme

class MainActivity : AppCompatActivity() {

    private val pendingStartSport = mutableStateOf<SportType?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity still holds its launch intent; replaying it would jump back to Record
        if (savedInstanceState == null) handleLaunchIntent(intent)
        val appContainer = (application as FreeStrideApp).container

        setContent {
            val prefs by appContainer.userPreferencesRepository.preferences
                .collectAsStateWithLifecycle(initialValue = null)

            val loadedPrefs = prefs
            if (loadedPrefs == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BrandObsidian)
                )
            } else {
                // Only push a non-null DataStore override into AppCompatDelegate so OS per-app
                // language changes (System Settings / cmd locale) are respected instead of cleared.
                LaunchedEffect(loadedPrefs.appLanguage) {
                    val tag = loadedPrefs.appLanguage
                    if (!tag.isNullOrBlank()) {
                        val desired = LocaleListCompat.forLanguageTags(tag)
                        if (AppCompatDelegate.getApplicationLocales() != desired) {
                            AppCompatDelegate.setApplicationLocales(desired)
                        }
                    }
                }

                val initialShowOnboarding by rememberSaveable {
                    mutableStateOf(!loadedPrefs.hasCompletedOnboarding)
                }
                var showLaunchIntro by rememberSaveable {
                    mutableStateOf(!launchIntroPlayedThisProcess)
                }

                FreeStrideTheme(
                    themeMode = loadedPrefs.themeMode,
                    appearanceStyle = loadedPrefs.appearanceStyle,
                    accentColor = loadedPrefs.accentColor
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        FreeStrideNavHost(
                            appContainer = appContainer,
                            showOnboarding = initialShowOnboarding,
                            quickStartSport = pendingStartSport.value,
                            onQuickStartHandled = { pendingStartSport.value = null }
                        )
                        if (showLaunchIntro) {
                            LaunchIntroOverlay(
                                onFinished = {
                                    launchIntroPlayedThisProcess = true
                                    showLaunchIntro = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        val sportExtra = intent?.getStringExtra(EXTRA_START_SPORT)
            ?: intent?.data?.takeIf { it.scheme == "freestride" && it.host == "record" }
                ?.getQueryParameter("sport")
        if (!sportExtra.isNullOrBlank()) {
            pendingStartSport.value = SportType.fromString(sportExtra)
        }
    }

    companion object {
        const val EXTRA_START_SPORT = "com.example.freestride.extra.START_SPORT"

        @Volatile
        private var launchIntroPlayedThisProcess: Boolean = false
    }
}
