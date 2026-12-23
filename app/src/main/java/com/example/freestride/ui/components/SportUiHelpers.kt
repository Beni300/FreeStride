package com.example.freestride.ui.components

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.DownhillSkiing
import androidx.compose.material.icons.rounded.Hiking
import androidx.compose.material.icons.rounded.Snowboarding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import com.example.freestride.R
import com.example.freestride.data.model.SportType

@StringRes
fun SportType.labelRes(): Int = when (this) {
    SportType.RUN -> R.string.sport_run
    SportType.RIDE -> R.string.sport_ride
    SportType.WALK -> R.string.sport_walk
    SportType.HIKE -> R.string.sport_hike
    SportType.SKI -> R.string.sport_ski
    SportType.SNOWBOARD -> R.string.sport_snowboard
}

@DrawableRes
fun SportType.iconRes(): Int = when (this) {
    SportType.RUN -> R.drawable.ic_sport_run
    SportType.RIDE -> R.drawable.ic_sport_ride
    SportType.WALK -> R.drawable.ic_sport_walk
    SportType.HIKE -> R.drawable.ic_sport_hike
    SportType.SKI -> R.drawable.ic_sport_ski
    SportType.SNOWBOARD -> R.drawable.ic_sport_snowboard
}

@Composable
fun SportType.localizedName(): String = stringResource(labelRes())

fun SportType.icon(): ImageVector = when (this) {
    SportType.RUN -> Icons.AutoMirrored.Rounded.DirectionsRun
    SportType.RIDE -> Icons.AutoMirrored.Rounded.DirectionsBike
    SportType.WALK -> Icons.AutoMirrored.Rounded.DirectionsWalk
    SportType.HIKE -> Icons.Rounded.Hiking
    SportType.SKI -> Icons.Rounded.DownhillSkiing
    SportType.SNOWBOARD -> Icons.Rounded.Snowboarding
}

@Composable
fun SportType.accentColor(): Color = when (this) {
    SportType.RUN -> MaterialTheme.colorScheme.primary
    SportType.RIDE -> MaterialTheme.colorScheme.secondary
    SportType.WALK -> MaterialTheme.colorScheme.tertiary
    SportType.HIKE -> Color(0xFF26A69A)
    SportType.SKI -> Color(0xFF38BDF8)
    SportType.SNOWBOARD -> Color(0xFF818CF8)
}

@Composable
fun SportType.containerColor(): Color = when (this) {
    SportType.RUN -> MaterialTheme.colorScheme.primaryContainer
    SportType.RIDE -> MaterialTheme.colorScheme.secondaryContainer
    SportType.WALK -> MaterialTheme.colorScheme.tertiaryContainer
    SportType.HIKE -> Color(0xFF004D40).copy(alpha = 0.25f)
    SportType.SKI -> Color(0xFF0C4A6E).copy(alpha = 0.28f)
    SportType.SNOWBOARD -> Color(0xFF312E81).copy(alpha = 0.28f)
}

@Composable
fun SportType.onContainerColor(): Color = when (this) {
    SportType.RUN -> MaterialTheme.colorScheme.onPrimaryContainer
    SportType.RIDE -> MaterialTheme.colorScheme.onSecondaryContainer
    SportType.WALK -> MaterialTheme.colorScheme.onTertiaryContainer
    SportType.HIKE -> MaterialTheme.colorScheme.onSurface
    SportType.SKI -> MaterialTheme.colorScheme.onSurface
    SportType.SNOWBOARD -> MaterialTheme.colorScheme.onSurface
}
