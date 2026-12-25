package com.example.freestride.ui.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.ThemeMode
import com.example.freestride.ui.components.LanguagePickerDialog
import com.example.freestride.ui.components.ScrollableSymmetricalChipRow
import com.example.freestride.ui.components.SegmentedOption
import com.example.freestride.ui.components.SymmetricalSegmentedPill
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.util.LanguageManager
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.BrandDarkSlate
import com.example.freestride.ui.theme.BrandObsidian

@Composable
fun OnboardingScreen(
    viewModel: OnboardingViewModel,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    var showLanguageDialog by remember { mutableStateOf(false) }

    val bgColor = if (isDark) BrandObsidian else MaterialTheme.colorScheme.background
    val cardColor = if (isDark) BrandDarkSlate else MaterialTheme.colorScheme.surfaceContainerLow
    val trackColor = if (isDark) Color(0xFF14171C) else MaterialTheme.colorScheme.surfaceContainerHigh
    val selectedPillColor = if (isDark) LocalAccent.current.vivid else MaterialTheme.colorScheme.primary
    val selectedPillContent = if (isDark) LocalAccent.current.onVivid else MaterialTheme.colorScheme.onPrimary

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgColor)
            .windowInsetsPadding(WindowInsets.statusBars)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 24.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero Logo & Title
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(84.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(BrandObsidian)
                        .border(
                            width = 1.dp,
                            color = LocalAccent.current.vivid.copy(alpha = if (isDark) 0.35f else 0.15f),
                            shape = RoundedCornerShape(24.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_freestride_logo),
                        contentDescription = "FreeStride logo",
                        modifier = Modifier.size(56.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "FreeStride",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.Black,
                        fontStyle = FontStyle.Italic
                    ),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.onboarding_subtitle),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Optional SSO Card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = cardColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.authProvider == "google") Icons.Rounded.CheckCircle
                            else Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = if (uiState.authProvider == "google") LocalAccent.current.vivid
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (uiState.authProvider == "google") stringResource(R.string.onboarding_google_connected)
                            else stringResource(R.string.label_optional_sign_in),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Text(
                        text = stringResource(R.string.onboarding_sso_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    OutlinedButton(
                        onClick = { viewModel.continueWithGoogle(context) },
                        enabled = !uiState.isSigningIn,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                    ) {
                        if (uiState.isSigningIn) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AccountCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(
                            text = stringResource(R.string.onboarding_google),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TextButton(onClick = { viewModel.continueOffline() }) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.onboarding_offline),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }

                    AnimatedVisibility(visible = uiState.statusMessage != null) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = trackColor,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = if (isDark) LocalAccent.current.vivid else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = uiState.statusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Athlete Preferences Card
            Surface(
                shape = RoundedCornerShape(26.dp),
                color = cardColor,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    OutlinedTextField(
                        value = uiState.athleteName,
                        onValueChange = { viewModel.updateAthleteName(it) },
                        label = { Text(stringResource(R.string.onboarding_athlete_name)) },
                        placeholder = { Text(stringResource(R.string.onboarding_name_placeholder)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    PreferenceSection(label = stringResource(R.string.label_distance_units)) {
                        SymmetricalSegmentedPill(
                            options = listOf(
                                SegmentedOption(false, stringResource(R.string.label_units_km)),
                                SegmentedOption(true, stringResource(R.string.label_units_mi))
                            ),
                            selectedValue = uiState.useMiles,
                            onOptionSelected = { viewModel.setUseMiles(it) },
                            trackColor = trackColor,
                            selectedColor = selectedPillColor,
                            selectedContentColor = selectedPillContent
                        )
                    }

                    PreferenceSection(label = stringResource(R.string.label_app_theme)) {
                        SymmetricalSegmentedPill(
                            options = listOf(
                                SegmentedOption(ThemeMode.DARK, stringResource(R.string.label_theme_dark)),
                                SegmentedOption(ThemeMode.LIGHT, stringResource(R.string.label_theme_light)),
                                SegmentedOption(ThemeMode.SYSTEM, stringResource(R.string.label_theme_system))
                            ),
                            selectedValue = uiState.themeMode,
                            onOptionSelected = { viewModel.setThemeMode(it) },
                            trackColor = trackColor,
                            selectedColor = selectedPillColor,
                            selectedContentColor = selectedPillContent
                        )
                    }

                    PreferenceSection(label = stringResource(R.string.label_language)) {
                        OutlinedButton(
                            onClick = { showLanguageDialog = true },
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Text(
                                text = LanguageManager.displayNameForTag(uiState.appLanguage),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    PreferenceSection(label = stringResource(R.string.label_appearance)) {
                        SymmetricalSegmentedPill(
                            options = listOf(
                                SegmentedOption(AppearanceStyle.STANDARD, stringResource(R.string.label_style_standard)),
                                SegmentedOption(AppearanceStyle.LIQUID_GLASS, stringResource(R.string.label_style_liquid_glass))
                            ),
                            selectedValue = uiState.appearanceStyle,
                            onOptionSelected = { viewModel.setAppearanceStyle(it) },
                            trackColor = trackColor,
                            selectedColor = selectedPillColor,
                            selectedContentColor = selectedPillContent
                        )
                    }

                    PreferenceSection(label = stringResource(R.string.label_sport_preference)) {
                        ScrollableSymmetricalChipRow(
                            options = SportType.entries.map { sport ->
                                SegmentedOption(sport, sport.localizedName(), sport.icon())
                            },
                            selectedValue = uiState.preferredSport,
                            onOptionSelected = { viewModel.setPreferredSport(it) },
                            trackColor = trackColor,
                            selectedColor = selectedPillColor,
                            selectedContentColor = selectedPillContent
                        )
                    }
                }
            }
        }

        if (showLanguageDialog) {
            LanguagePickerDialog(
                selectedTag = uiState.appLanguage,
                onSelect = { viewModel.setAppLanguage(context, it) },
                onDismiss = { showLanguageDialog = false }
            )
        }

        // Fixed bottom CTA above gesture bar
        Surface(
            color = bgColor.copy(alpha = 0.94f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            Button(
                onClick = { viewModel.completeOnboarding(onFinished) },
                enabled = !uiState.isSaving,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = LocalAccent.current.vivid,
                    contentColor = LocalAccent.current.onVivid
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .height(56.dp)
            ) {
                if (uiState.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = BrandObsidian,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    Text(
                        text = stringResource(R.string.action_get_started).uppercase(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreferenceSection(
    label: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        content()
    }
}
