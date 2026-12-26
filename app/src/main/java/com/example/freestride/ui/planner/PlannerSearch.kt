package com.example.freestride.ui.planner

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.ui.theme.LiquidGlassSurface
import com.example.freestride.util.Place

@Composable
internal fun PlaceSearchField(
    text: TextFieldState,
    isLoading: Boolean,
    onFocused: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val hint = stringResource(R.string.route_search_hint)
    LiquidGlassSurface(
        cornerRadius = 22.dp,
        blurRadius = 2.dp,
        surfaceTint = readableGlassTint(),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.height(44.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(44.dp).padding(start = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(20.dp), tint = muted)
            BasicTextField(
                state = text,
                lineLimits = TextFieldLineLimits.SingleLine,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                decorator = { field ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.text.isEmpty()) {
                            Text(hint, style = MaterialTheme.typography.bodyLarge, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        field()
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = hint }
                    .onFocusChanged { if (it.isFocused) onFocused() }
            )
            if (isLoading) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
            if (text.text.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_clear), modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
internal fun PlaceResults(search: SearchState, onPick: (Place) -> Unit) {
    val message = when {
        search.status == SearchStatus.FAILED -> R.string.route_search_failed
        search.status == SearchStatus.DONE && search.places.isEmpty() -> R.string.route_search_empty
        else -> null
    }
    if (message == null && search.places.isEmpty()) return
    LiquidGlassSurface(
        cornerRadius = 24.dp,
        blurRadius = 2.dp,
        surfaceTint = readableGlassTint(),
        defaultColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(vertical = 6.dp)) {
            if (message != null) {
                Text(stringResource(message), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp))
            }
            search.places.forEach { place ->
                Column(modifier = Modifier.fillMaxWidth().clickable { onPick(place) }.padding(horizontal = 18.dp, vertical = 9.dp)) {
                    PlaceText(place)
                }
            }
        }
    }
}

@Composable
private fun PlaceText(place: Place) {
    Text(place.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (place.detail.isNotEmpty()) {
        Text(
            place.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun PlaceCard(
    place: Place,
    canAddStop: Boolean,
    canSetDestination: Boolean,
    /** While a loop is set up, a place can only be its start. */
    isLoopStart: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onDestination: () -> Unit,
    onClose: () -> Unit
) {
    PlannerPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) { PlaceText(place) }
            CloseButton(onClose)
        }
        val choose = { action: () -> Unit ->
            {
                action()
                onClose()
            }
        }
        // Under each other: translated labels are too long for one row
        if (!isLoopStart) Button(onClick = choose(onDestination), enabled = canSetDestination, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.action_set_destination))
        }
        if (canAddStop && !isLoopStart) {
            OutlinedButton(onClick = choose(onStop), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_add_stop)) }
        }
        OutlinedButton(onClick = choose(onStart), modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.action_set_start)) }
    }
}

@Composable
internal fun PointCard(onDelete: () -> Unit, onClose: () -> Unit) {
    PlannerPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onDelete, modifier = Modifier.weight(1f)) {
                Text(stringResource(R.string.action_delete_point), color = MaterialTheme.colorScheme.error)
            }
            CloseButton(onClose)
        }
    }
}

@Composable
internal fun CloseButton(onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.action_cancel)) }
}
