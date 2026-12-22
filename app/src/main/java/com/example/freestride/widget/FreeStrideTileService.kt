package com.example.freestride.widget

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.example.freestride.FreeStrideApp
import com.example.freestride.MainActivity
import com.example.freestride.R
import com.example.freestride.data.model.SportType
import com.example.freestride.util.FormatUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FreeStrideTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        super.onStartListening()
        refreshTile()
    }

    override fun onClick() {
        super.onClick()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_START_SPORT, SportType.RUN.name)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(
                PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
        } else {
            @Suppress("DEPRECATION", "StartActivityAndCollapseDeprecated")
            startActivityAndCollapse(intent)
        }
    }

    private fun refreshTile() {
        scope.launch {
            val app = application as? FreeStrideApp ?: return@launch
            val prefs = app.container.userPreferencesRepository.preferences.first()
            val activities = app.container.database.activityDao().getAllActivitiesOnce()
            val zone = ZoneId.systemDefault()
            val weekStart = LocalDate.now(zone).minusDays(6)
            val weekDistance = activities.filter {
                Instant.ofEpochMilli(it.startTimeMillis).atZone(zone).toLocalDate() >= weekStart
            }.sumOf { it.distanceMeters }

            qsTile?.apply {
                state = Tile.STATE_ACTIVE
                label = getString(R.string.tile_label)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    subtitle = FormatUtils.formatDistance(weekDistance, prefs.useMiles)
                }
                updateTile()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
