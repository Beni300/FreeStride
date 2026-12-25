package com.example.freestride.ui.profile

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.Sos
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.health.connect.client.PermissionController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.freestride.R
import com.example.freestride.backup.DriveBackupManager
import com.example.freestride.data.model.AppIconVariant
import com.example.freestride.data.model.AppearanceStyle
import com.example.freestride.data.model.SportType
import com.example.freestride.data.model.ThemeMode
import com.example.freestride.widget.FreeStrideGlanceWidget
import kotlinx.coroutines.launch
import com.example.freestride.integration.HealthConnectManager
import com.example.freestride.ui.components.AccentColorPicker
import com.example.freestride.ui.components.LanguagePickerDialog
import com.example.freestride.ui.components.OfflineMapsSheet
import com.example.freestride.ui.components.ScrollableSymmetricalChipRow
import com.example.freestride.ui.components.SegmentedOption
import com.example.freestride.ui.components.SymmetricalSegmentedPill
import com.example.freestride.ui.components.TopStatusBannerHost
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.ui.theme.LocalAccent
import com.example.freestride.ui.theme.BrandVoltLime
import com.example.freestride.ui.theme.GlassSurface
import com.example.freestride.ui.theme.LocalFloatingNavBottomPadding
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.GoalsCalculator
import com.example.freestride.util.LanguageManager
import com.example.freestride.util.SosHelper

@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val coroutineScope = rememberCoroutineScope()

    var editingName by remember { mutableStateOf(false) }
    var draftName by remember(uiState.preferences.athleteName) {
        mutableStateOf(uiState.preferences.athleteName)
    }

    var showLanguageDialog by remember { mutableStateOf(false) }
    var showOfflineMaps by remember { mutableStateOf(false) }
    var showAddGearDialog by remember { mutableStateOf(false) }
    var showAddZoneDialog by remember { mutableStateOf(false) }
    var showGoalsDialog by remember { mutableStateOf(false) }
    var showDriveConsentDialog by remember { mutableStateOf(false) }
    var pendingDriveRestore by remember { mutableStateOf(false) }
    var showSosDialog by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) viewModel.importGpx(context, uri) }

    val exportAllLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/gpx+xml")
    ) { uri -> if (uri != null) viewModel.exportAllData(context, uri) }

    val localBackupTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri -> if (uri != null) viewModel.setLocalBackupFolder(context, uri) }

    val healthConnectLauncher = rememberLauncherForActivityResult(
        contract = PermissionController.createRequestPermissionResultContract()
    ) { granted ->
        val ok = granted.isNotEmpty()
        viewModel.setHealthConnectEnabled(ok)
        viewModel.showMessage(
            if (ok) "Health Connect connected." else "Health Connect permission denied."
        )
    }

    val driveAuthLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { res ->
        val token = runCatching {
            DriveBackupManager.getAuthorizationClient(context)
                .getAuthorizationResultFromIntent(res.data)
                .accessToken
        }.getOrNull()
        if (!token.isNullOrBlank()) {
            if (pendingDriveRestore) viewModel.performDriveRestore(context, token)
            else viewModel.performDriveUpload(context, token)
        } else {
            viewModel.showMessage("Google Drive authorization was cancelled.")
        }
        pendingDriveRestore = false
    }

    fun requestDriveAction(restore: Boolean) {
        if (!DriveBackupManager.isConfigured()) {
            viewModel.showMessage("Google Web Client ID not configured. Local folder backup remains available.")
            return
        }
        pendingDriveRestore = restore
        val req = DriveBackupManager.buildAuthorizationRequest()
        DriveBackupManager.getAuthorizationClient(context)
            .authorize(req)
            .addOnSuccessListener { authResult ->
                if (authResult.hasResolution()) {
                    authResult.pendingIntent?.intentSender?.let { sender ->
                        driveAuthLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    }
                } else {
                    val token = authResult.accessToken
                    if (!token.isNullOrBlank()) {
                        if (restore) viewModel.performDriveRestore(context, token)
                        else viewModel.performDriveUpload(context, token)
                    } else {
                        viewModel.markDriveQueuePending()
                    }
                }
            }
            .addOnFailureListener {
                viewModel.markDriveQueuePending()
            }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        val navBottomPad = LocalFloatingNavBottomPadding.current
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 12.dp, bottom = 32.dp + navBottomPad, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Text(
                        text = stringResource(R.string.nav_profile),
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = stringResource(R.string.profile_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (uiState.isBusy) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            // Athlete Card
            item {
                GlassSurface(
                    shape = RoundedCornerShape(28.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val initials = uiState.preferences.athleteName
                            .split(" ")
                            .filter { it.isNotBlank() }
                            .take(2)
                            .joinToString("") { it.first().uppercase() }
                            .ifBlank { "FS" }

                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(60.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = initials,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Black
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(14.dp))

                        if (editingName) {
                            OutlinedTextField(
                                value = draftName,
                                onValueChange = { draftName = it },
                                label = { Text(stringResource(R.string.onboarding_athlete_name)) },
                                singleLine = true,
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            IconButton(
                                onClick = {
                                    viewModel.updateAthleteName(draftName)
                                    editingName = false
                                }
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = "Save name", tint = MaterialTheme.colorScheme.primary)
                            }
                        } else {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = uiState.preferences.athleteName,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = pluralStringResource(R.plurals.workouts_count, uiState.workoutCount, uiState.workoutCount),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { editingName = true }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit name")
                            }
                        }
                    }
                }
            }

            // Account / Optional SSO
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Text(stringResource(R.string.label_account), style = MaterialTheme.typography.titleMedium)
                        }
                        if (uiState.preferences.authProvider == "google") {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = uiState.preferences.accountDisplayName ?: uiState.preferences.athleteName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                uiState.preferences.accountEmail?.let { email ->
                                    Text(email, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            OutlinedButton(
                                onClick = { viewModel.signOut() },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.action_sign_out_offline), fontWeight = FontWeight.Bold)
                            }
                        } else {
                            Text(
                                text = stringResource(R.string.profile_offline_account_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = { viewModel.connectGoogleAccount(context) },
                                enabled = !uiState.isBusy,
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(48.dp)
                            ) {
                                Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.onboarding_google), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Appearance & Liquid Glass + Per-App Language
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(stringResource(R.string.label_appearance), style = MaterialTheme.typography.titleMedium)
                        SymmetricalSegmentedPill(
                            options = listOf(
                                SegmentedOption(ThemeMode.SYSTEM, stringResource(R.string.label_theme_system)),
                                SegmentedOption(ThemeMode.LIGHT, stringResource(R.string.label_theme_light)),
                                SegmentedOption(ThemeMode.DARK, stringResource(R.string.label_theme_dark))
                            ),
                            selectedValue = uiState.preferences.themeMode,
                            onOptionSelected = { viewModel.setThemeMode(it) }
                        )
                        SymmetricalSegmentedPill(
                            options = listOf(
                                SegmentedOption(AppearanceStyle.STANDARD, stringResource(R.string.label_style_standard)),
                                SegmentedOption(AppearanceStyle.LIQUID_GLASS, stringResource(R.string.label_style_liquid_glass)),
                                SegmentedOption(AppearanceStyle.FROSTED_GLASS, stringResource(R.string.label_style_frosted_glass))
                            ),
                            selectedValue = uiState.preferences.appearanceStyle,
                            onOptionSelected = { viewModel.setAppearanceStyle(it) }
                        )
                        AccentColorPicker(
                            selected = uiState.preferences.accentColor,
                            onSelect = { viewModel.setAccentColor(it) }
                        )
                        val activeLangTag = LanguageManager.getCurrentAppLanguageTag(uiState.preferences.appLanguage)
                        val activeLangLabel = if (activeLangTag.isNullOrBlank()) {
                            stringResource(R.string.label_system_default)
                        } else {
                            LanguageManager.displayNameForTag(activeLangTag)
                        }
                        OutlinedButton(
                            onClick = { showLanguageDialog = true },
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${stringResource(R.string.label_language)}: $activeLangLabel",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(stringResource(R.string.label_app_icon), style = MaterialTheme.typography.titleMedium)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                Triple(AppIconVariant.OBSIDIAN, R.string.icon_obsidian, listOf(Color(0xFF0E1013), Color(0xFF1F2228))),
                                Triple(AppIconVariant.LIQUID_GLASS, R.string.icon_liquid_glass, listOf(Color(0xFF283444), Color(0xFF0E131B))),
                                Triple(AppIconVariant.ALPINE_BLUE, R.string.icon_alpine_blue, listOf(Color(0xFF0B2545), Color(0xFF164E63)))
                            ).forEach { (variant, labelRes, gradColors) ->
                                val selected = uiState.preferences.appIconVariant == variant
                                val dotColor = if (variant == AppIconVariant.ALPINE_BLUE) Color(0xFF38BDF8) else BrandVoltLime
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    border = if (selected) BorderStroke(1.8.dp, MaterialTheme.colorScheme.primary) else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { viewModel.setAppIconVariant(context, variant) }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(Brush.linearGradient(gradColors), RoundedCornerShape(10.dp)),
                                            contentAlignment = Alignment.TopEnd
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(6.dp)
                                                    .size(7.dp)
                                                    .background(dotColor, CircleShape)
                                            )
                                        }
                                        Text(
                                            text = stringResource(labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Default Sport & Units
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(stringResource(R.string.label_default_sport), style = MaterialTheme.typography.titleMedium)
                        ScrollableSymmetricalChipRow(
                            options = SportType.entries.map { sport ->
                                SegmentedOption(sport, sport.localizedName(), sport.icon())
                            },
                            selectedValue = uiState.preferences.preferredSport,
                            onOptionSelected = { viewModel.setPreferredSport(it) }
                        )
                        Text(stringResource(R.string.label_units), style = MaterialTheme.typography.titleMedium)
                        SymmetricalSegmentedPill(
                            options = listOf(
                                SegmentedOption(false, stringResource(R.string.label_units_km)),
                                SegmentedOption(true, stringResource(R.string.label_units_mi))
                            ),
                            selectedValue = uiState.preferences.useMiles,
                            onOptionSelected = {
                                viewModel.setUseMiles(it)
                                coroutineScope.launch { FreeStrideGlanceWidget.refreshAll(context) }
                            }
                        )
                    }
                }
            }

            // Tracking, Audio, Offline Maps, SOS
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.label_auto_pause), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Switch(
                                checked = uiState.preferences.autoPauseEnabled,
                                onCheckedChange = { viewModel.setAutoPauseEnabled(it) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.label_audio_cues), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Switch(
                                checked = uiState.preferences.audioCuesEnabled,
                                onCheckedChange = { viewModel.setAudioCuesEnabled(it) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(stringResource(R.string.label_health_connect), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Switch(
                                checked = uiState.preferences.healthConnectEnabled,
                                onCheckedChange = { enabled ->
                                    if (!enabled) {
                                        viewModel.setHealthConnectEnabled(false)
                                    } else if (HealthConnectManager.isAvailable(context)) {
                                        healthConnectLauncher.launch(HealthConnectManager.REQUIRED_PERMISSIONS)
                                    } else {
                                        viewModel.showMessage("Health Connect SDK is not available on this device.")
                                    }
                                }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalButton(
                                onClick = { showOfflineMaps = true },
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.OfflinePin, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_offline_maps), maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = { showSosDialog = true },
                                shape = CircleShape,
                                modifier = Modifier.weight(0.75f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Sos, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_sos), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }

            // Weekly Goals
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.label_weekly_goals), style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${FormatUtils.formatDistance(uiState.preferences.weeklyDistanceGoalMeters, uiState.preferences.useMiles)} • ${FormatUtils.formatElevation(uiState.preferences.weeklyVerticalGoalMeters, uiState.preferences.useMiles)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { showGoalsDialog = true }) { Text(stringResource(R.string.action_edit)) }
                    }
                }
            }

            // Gear Tracker
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.label_gear), style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { showAddGearDialog = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add gear")
                            }
                        }
                        if (uiState.gearList.isEmpty()) {
                            Text(stringResource(R.string.gear_empty_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            uiState.gearList.forEach { gear ->
                                val progress = (gear.distanceMeters / gear.thresholdMeters.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                                val warn = GoalsCalculator.isGearNearThreshold(gear.distanceMeters, gear.thresholdMeters)
                                val overdue = progress >= 1f
                                val barColor = when {
                                    overdue -> Color(0xFFFF5252)
                                    warn -> Color(0xFFF59E0B)
                                    else -> LocalAccent.current.vivid
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text("${gear.name} (${gear.gearType})", fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = "${FormatUtils.formatDistance(gear.distanceMeters, uiState.preferences.useMiles)} / ${FormatUtils.formatDistance(gear.thresholdMeters, uiState.preferences.useMiles)}" + if (warn) " • ${stringResource(R.string.gear_replace_soon)}" else "",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (warn) barColor else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { viewModel.deleteGear(gear.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                                        }
                                    }
                                    LinearProgressIndicator(
                                        progress = { progress },
                                        color = barColor,
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        modifier = Modifier.fillMaxWidth().height(6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Privacy Zones
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(stringResource(R.string.label_privacy_zones), style = MaterialTheme.typography.titleMedium)
                            IconButton(onClick = { showAddZoneDialog = true }) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add privacy zone")
                            }
                        }
                        if (uiState.privacyZones.isEmpty()) {
                            Text(stringResource(R.string.privacy_zones_empty_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            uiState.privacyZones.forEach { zone ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(zone.name, fontWeight = FontWeight.SemiBold)
                                        Text(stringResource(R.string.privacy_zone_radius_fmt, zone.radiusMeters.toInt()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { viewModel.deletePrivacyZone(zone.id) }) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = stringResource(R.string.action_delete))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Data, Local SAF Backup & Opt-In Google Drive Backup
            item {
                GlassSurface(
                    shape = RoundedCornerShape(26.dp),
                    defaultColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(stringResource(R.string.label_data_backups), style = MaterialTheme.typography.titleMedium)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { importLauncher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")) },
                                enabled = !uiState.isBusy,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_import_gpx), maxLines = 1, softWrap = false)
                            }
                            FilledTonalButton(
                                onClick = { exportAllLauncher.launch("freestride_all_activities.gpx") },
                                enabled = !uiState.isBusy,
                                shape = CircleShape,
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.action_export_gpx), maxLines = 1, softWrap = false)
                            }
                        }
                        OutlinedButton(
                            onClick = { localBackupTreeLauncher.launch(null) },
                            enabled = !uiState.isBusy,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (uiState.preferences.localBackupTreeUri != null) {
                                    "${stringResource(R.string.label_local_backup)} (${stringResource(R.string.label_active_suffix)})"
                                } else {
                                    stringResource(R.string.label_local_backup)
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                if (uiState.preferences.driveBackupConsented) {
                                    requestDriveAction(restore = false)
                                } else {
                                    showDriveConsentDialog = true
                                }
                            },
                            enabled = !uiState.isBusy,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (uiState.preferences.pendingDriveBackup) {
                                    "${stringResource(R.string.label_drive_backup)} (${stringResource(R.string.label_queued_suffix)})"
                                } else {
                                    stringResource(R.string.label_drive_backup)
                                },
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (uiState.preferences.driveBackupConsented) {
                            TextButton(
                                onClick = { requestDriveAction(restore = true) },
                                modifier = Modifier.align(Alignment.End)
                            ) {
                                Text(stringResource(R.string.action_restore_drive))
                            }
                        }
                        if (uiState.preferences.lastBackupMillis > 0L) {
                            Text(
                                text = stringResource(R.string.label_last_backup_fmt, FormatUtils.formatDateTime(uiState.preferences.lastBackupMillis)),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Privacy badge
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = stringResource(R.string.profile_privacy_banner),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
        }

        TopStatusBannerHost(
            message = message,
            onDismiss = { viewModel.clearMessage() },
            modifier = Modifier.align(Alignment.TopCenter)
        )
    }

    if (showLanguageDialog) {
        LanguagePickerDialog(
            selectedTag = LanguageManager.getCurrentAppLanguageTag(uiState.preferences.appLanguage),
            onSelect = { tag ->
                viewModel.setAppLanguage(context, tag)
                showLanguageDialog = false
            },
            onDismiss = { showLanguageDialog = false }
        )
    }

    if (showOfflineMaps) {
        OfflineMapsSheet(
            dao = viewModel.database.offlineRegionDao(),
            regions = uiState.offlineRegions,
            centerLat = 48.8566,
            centerLon = 2.3522,
            onDismiss = { showOfflineMaps = false }
        )
    }

    if (showAddGearDialog) {
        var name by remember { mutableStateOf("") }
        var gearType by remember { mutableStateOf("SHOE") }
        var thresholdKm by remember { mutableStateOf("650") }
        AlertDialog(
            onDismissRequest = { showAddGearDialog = false },
            title = { Text(stringResource(R.string.label_gear)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text(stringResource(R.string.label_name)) }, singleLine = true)
                    SymmetricalSegmentedPill(
                        options = listOf(
                            SegmentedOption("SHOE", stringResource(R.string.gear_type_shoe)),
                            SegmentedOption("BIKE", stringResource(R.string.gear_type_bike)),
                            SegmentedOption("SKIS", stringResource(R.string.gear_type_skis))
                        ),
                        selectedValue = gearType,
                        onOptionSelected = { gearType = it }
                    )
                    OutlinedTextField(value = thresholdKm, onValueChange = { thresholdKm = it }, label = { Text(stringResource(R.string.label_alert_threshold_km)) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val threshM = (thresholdKm.toDoubleOrNull() ?: 500.0) * 1000.0
                    viewModel.addGear(name, gearType, threshM)
                    showAddGearDialog = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showAddGearDialog = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    if (showAddZoneDialog) {
        var zoneName by remember { mutableStateOf("Home") }
        var latText by remember { mutableStateOf("48.8566") }
        var lonText by remember { mutableStateOf("2.3522") }
        var radiusText by remember { mutableStateOf("300") }
        AlertDialog(
            onDismissRequest = { showAddZoneDialog = false },
            title = { Text(stringResource(R.string.label_privacy_zones)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = zoneName, onValueChange = { zoneName = it }, label = { Text(stringResource(R.string.label_name)) }, singleLine = true)
                    OutlinedTextField(value = latText, onValueChange = { latText = it }, label = { Text(stringResource(R.string.label_latitude)) }, singleLine = true)
                    OutlinedTextField(value = lonText, onValueChange = { lonText = it }, label = { Text(stringResource(R.string.label_longitude)) }, singleLine = true)
                    OutlinedTextField(value = radiusText, onValueChange = { radiusText = it }, label = { Text(stringResource(R.string.label_radius_m)) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.addPrivacyZone(
                        zoneName,
                        latText.toDoubleOrNull() ?: 48.8566,
                        lonText.toDoubleOrNull() ?: 2.3522,
                        radiusText.toDoubleOrNull() ?: 300.0
                    )
                    showAddZoneDialog = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showAddZoneDialog = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    if (showGoalsDialog) {
        var distKm by remember { mutableStateOf((uiState.preferences.weeklyDistanceGoalMeters / 1000.0).toInt().toString()) }
        var vertM by remember { mutableStateOf(uiState.preferences.weeklyVerticalGoalMeters.toInt().toString()) }
        AlertDialog(
            onDismissRequest = { showGoalsDialog = false },
            title = { Text(stringResource(R.string.label_weekly_goals)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = distKm, onValueChange = { distKm = it }, label = { Text(stringResource(R.string.label_distance_goal_km)) }, singleLine = true)
                    OutlinedTextField(value = vertM, onValueChange = { vertM = it }, label = { Text(stringResource(R.string.label_vertical_goal_m)) }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateWeeklyGoals(
                        distanceGoalMeters = (distKm.toDoubleOrNull() ?: 25.0) * 1000.0,
                        verticalGoalMeters = vertM.toDoubleOrNull() ?: 500.0
                    )
                    showGoalsDialog = false
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = { TextButton(onClick = { showGoalsDialog = false }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }

    if (showDriveConsentDialog) {
        AlertDialog(
            onDismissRequest = { showDriveConsentDialog = false },
            title = { Text(stringResource(R.string.label_drive_backup)) },
            text = {
                Text(stringResource(R.string.drive_consent_desc))
            },
            confirmButton = {
                Button(onClick = {
                    showDriveConsentDialog = false
                    viewModel.setDriveBackupConsent(enabled = true, consented = true)
                    requestDriveAction(restore = false)
                }) { Text(stringResource(R.string.action_allow_backup)) }
            },
            dismissButton = {
                TextButton(onClick = { showDriveConsentDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    if (showSosDialog) {
        val sosMessage = SosHelper.buildSosMessage(context, null, null, null)
        AlertDialog(
            onDismissRequest = { showSosDialog = false },
            title = { Text(stringResource(R.string.sos_title)) },
            text = { Text(stringResource(R.string.sos_desc)) },
            confirmButton = {
                Button(onClick = {
                    SosHelper.openSmsComposer(context, sosMessage)
                    showSosDialog = false
                }) { Text(stringResource(R.string.action_sos)) }
            },
            dismissButton = {
                TextButton(onClick = {
                    SosHelper.copyToClipboard(context, sosMessage)
                    showSosDialog = false
                }) { Text(stringResource(R.string.action_copy)) }
            }
        )
    }
}
