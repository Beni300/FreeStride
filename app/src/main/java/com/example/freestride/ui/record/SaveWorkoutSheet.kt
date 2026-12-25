package com.example.freestride.ui.record

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.freestride.ui.theme.accentChipColors
import com.example.freestride.R
import com.example.freestride.data.local.GearEntity
import com.example.freestride.data.model.LiveTrackingState
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.ScrollableSymmetricalChipRow
import com.example.freestride.ui.components.SegmentedOption
import com.example.freestride.ui.components.icon
import com.example.freestride.ui.components.localizedName
import com.example.freestride.util.FormatUtils

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveWorkoutSheet(
    trackingState: LiveTrackingState,
    useMiles: Boolean,
    isSaving: Boolean,
    @StringRes errorRes: Int? = null,
    availableGear: List<GearEntity> = emptyList(),
    onSave: (title: String, sportType: SportType, gearId: Long?) -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    var selectedSport by remember { mutableStateOf(trackingState.sportType) }
    val defaultGearType = when (selectedSport) {
        SportType.RIDE -> "BIKE"
        SportType.SKI, SportType.SNOWBOARD -> "SKIS"
        SportType.RUN, SportType.WALK, SportType.HIKE -> "SHOE"
    }
    var selectedGearId by remember(defaultGearType, availableGear) {
        mutableStateOf(availableGear.firstOrNull { it.gearType.equals(defaultGearType, ignoreCase = true) }?.id)
    }
    var title by remember { mutableStateOf(FormatUtils.defaultActivityTitle(trackingState.sportType.displayName)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = stringResource(R.string.label_save_workout),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SheetSummaryStat(
                        label = stringResource(R.string.label_distance),
                        value = FormatUtils.formatDistance(trackingState.distanceMeters, useMiles)
                    )
                    SheetSummaryStat(
                        label = stringResource(R.string.label_time),
                        value = FormatUtils.formatDuration(trackingState.elapsedMillis)
                    )
                    SheetSummaryStat(
                        label = stringResource(R.string.label_avg_pace),
                        value = FormatUtils.formatPace(trackingState.avgPaceSecondsPerKm, useMiles, false)
                    )
                }
            }

            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text(stringResource(R.string.label_activity_title)) },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.label_sport_type),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                ScrollableSymmetricalChipRow(
                    options = SportType.entries.map { sport ->
                        SegmentedOption(sport, sport.localizedName(), sport.icon())
                    },
                    selectedValue = selectedSport,
                    onOptionSelected = { selectedSport = it }
                )
            }

            if (availableGear.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.label_gear),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedGearId == null,
                                onClick = { selectedGearId = null },
                                label = { Text(stringResource(R.string.label_none)) },
                                colors = accentChipColors(),
                                shape = CircleShape
                            )
                        }
                        items(availableGear, key = { it.id }) { gear ->
                            FilterChip(
                                selected = selectedGearId == gear.id,
                                onClick = { selectedGearId = gear.id },
                                label = { Text(gear.name) },
                                colors = accentChipColors(),
                                shape = CircleShape
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            if (errorRes != null) {
                Text(
                    text = stringResource(errorRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDiscard,
                    enabled = !isSaving,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(0.85f)
                        .height(52.dp)
                ) {
                    Text(
                        text = stringResource(R.string.action_discard),
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Button(
                    onClick = { onSave(title, selectedSport, selectedGearId) },
                    enabled = !isSaving,
                    shape = CircleShape,
                    modifier = Modifier
                        .weight(1.3f)
                        .height(52.dp)
                ) {
                    if (isSaving) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = MaterialTheme.colorScheme.onPrimary,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.action_save_activity),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetSummaryStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Black,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
