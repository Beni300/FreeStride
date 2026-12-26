package com.example.freestride.ui.planner

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.LoopPlanning
import com.example.freestride.util.LoopTarget
import com.example.freestride.util.RoutePreferences
import com.example.freestride.util.RouteServices
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private const val DEFAULT_LOOP_METERS = 10_000.0
private const val MAX_CLIMB_METERS = 5_000.0

/** Start, length, climb and surface of loops to look for. [onStartHere] is null while the position is unknown. */
@Composable
internal fun LoopPanel(
    draft: RouteDraft,
    useMiles: Boolean,
    hasStart: Boolean,
    onStartHere: (() -> Unit)?,
    onCreate: (LoopTarget, RoutePreferences) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val metersPerUnit = if (useMiles) FormatUtils.METERS_PER_MILE else FormatUtils.METERS_PER_KM
    val metersPerClimbUnit = if (useMiles) 1.0 / FormatUtils.FEET_PER_METER else 1.0
    var distanceText by rememberSaveable(useMiles) { mutableStateOf(plainNumber((draft.loop?.distanceMeters ?: DEFAULT_LOOP_METERS) / metersPerUnit)) }
    var climbText by rememberSaveable(useMiles) { mutableStateOf(draft.loop?.climbMeters?.let { (it / metersPerClimbUnit).roundToInt().toString() }.orEmpty()) }
    val offered = RouteServices.offered(draft.preferences, draft.sport, isLoop = true)
    var surface by rememberSaveable { mutableStateOf(offered.surface) }
    var avoidBusyRoads by rememberSaveable { mutableStateOf(offered.avoidBusyRoads) }
    val preferences = RoutePreferences(surface, avoidBusyRoads)

    val shortest = ceil(LoopPlanning.MIN_DISTANCE_METERS / metersPerUnit)
    val longest = floor(LoopPlanning.maxDistanceMeters(draft.sport) / metersPerUnit)
    val distance = parseNumber(distanceText)?.takeIf { it in shortest..longest }
    val climb = parseNumber(climbText)?.times(metersPerClimbUnit)?.takeIf { it <= MAX_CLIMB_METERS }
    val isClimbValid = climbText.isBlank() || climb != null

    PlannerPanel(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.action_create_loop),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            CloseButton(onClose)
        }
        Column(
            modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.loop_start_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (onStartHere != null) {
                OutlinedButton(onClick = onStartHere, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Rounded.MyLocation, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                    Text(stringResource(R.string.action_start_from_location))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                NumberField(
                    R.string.label_distance, FormatUtils.distanceUnit(useMiles), distanceText, distance == null, Modifier.weight(1f),
                    hint = "${shortest.toInt()}–${longest.toInt()}"
                ) { distanceText = it }
                NumberField(R.string.label_climb_target, FormatUtils.elevationUnit(useMiles), climbText, !isClimbValid, Modifier.weight(1f)) { climbText = it }
            }
            val distanceLabel = stringResource(R.string.label_distance)
            val slider = remember(shortest, longest) { SliderState(shortest.toFloat(), 0, shortest.toFloat()..longest.toFloat()) }
            SideEffect { slider.value = (distance ?: shortest).toFloat() } // follows the number field
            Slider(
                state = slider,
                onValueChange = { distanceText = it.roundToInt().toString() },
                colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f)),
                modifier = Modifier.semantics { contentDescription = distanceLabel }
            )
            SurfaceChoice(draft.sport, isLoop = true, preferences) {
                surface = it.surface
                avoidBusyRoads = it.avoidBusyRoads
            }
        }
        Button(
            onClick = { onCreate(LoopTarget(distance!! * metersPerUnit, climb), preferences) },
            enabled = hasStart && distance != null && isClimbValid,
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.action_create_loop), fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun NumberField(
    @StringRes label: Int,
    unit: String,
    value: String,
    isError: Boolean,
    modifier: Modifier = Modifier,
    hint: String? = null,
    onChange: (String) -> Unit
) = OutlinedTextField(
    value = value,
    onValueChange = { onChange(it.take(6)) },
    label = { Text(stringResource(label), maxLines = 1) },
    suffix = { Text(unit) },
    supportingText = if (hint != null && isError) ({ Text(hint) }) else null,
    isError = isError,
    singleLine = true,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    modifier = modifier
)

/** At most two decimals, without a separator for thousands. */
private fun plainNumber(value: Double): String =
    BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** Reads digits of every script and any decimal sign; null when [text] is no number. */
internal fun parseNumber(text: String): Double? =
    text.trim().map { if (it.isDigit()) '0' + Character.getNumericValue(it) else if (it == ',' || it == '٫') '.' else it }
        .joinToString("").takeIf { number -> number.all { it.isDigit() || it == '.' } }?.toDoubleOrNull()
