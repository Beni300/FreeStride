package com.example.freestride.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.freestride.R
import com.example.freestride.data.model.AccentColor
import com.example.freestride.ui.theme.palette
import com.example.freestride.ui.theme.supportsDynamicAccent

@StringRes
private fun AccentColor.labelRes(): Int = when (this) {
    AccentColor.LIME -> R.string.accent_lime
    AccentColor.STRAVA_ORANGE -> R.string.accent_strava_orange
    AccentColor.ELECTRIC_BLUE -> R.string.accent_electric_blue
    AccentColor.CORAL -> R.string.accent_coral
    AccentColor.PURPLE -> R.string.accent_purple
    AccentColor.DYNAMIC -> R.string.accent_dynamic
}

/** The whole app recolours on tap, so the screen itself is the live preview. */
@Composable
fun AccentColorPicker(
    selected: AccentColor,
    onSelect: (AccentColor) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val options = AccentColor.entries.filter { it != AccentColor.DYNAMIC || supportsDynamicAccent() }
    // A saved Dynamic choice shows Lime on versions without wallpaper colours
    val shown = selected.takeIf { it in options } ?: AccentColor.LIME

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.label_accent_color), style = MaterialTheme.typography.titleMedium)
        Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            options.chunked(3).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { accent ->
                        val isSelected = accent == shown
                        val palette = accent.palette(context)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(18.dp))
                                .selectable(selected = isSelected, role = Role.RadioButton) { onSelect(accent) }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .then(
                                        if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier
                                    )
                                    .padding(5.dp)
                                    .background(palette.vivid, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                val icon = when {
                                    isSelected -> Icons.Rounded.Check
                                    accent == AccentColor.DYNAMIC -> Icons.Rounded.Wallpaper
                                    else -> null
                                }
                                if (icon != null) {
                                    Icon(icon, contentDescription = null, tint = palette.onVivid, modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(
                                text = stringResource(accent.labelRes()),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    repeat(3 - row.size) { Box(modifier = Modifier.weight(1f)) }
                }
            }
        }
    }
}
