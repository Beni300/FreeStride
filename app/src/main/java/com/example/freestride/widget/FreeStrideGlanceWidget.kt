package com.example.freestride.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.freestride.FreeStrideApp
import com.example.freestride.MainActivity
import com.example.freestride.R
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.labelRes
import com.example.freestride.util.FormatUtils
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FreeStrideGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as FreeStrideApp
        val prefs = app.container.userPreferencesRepository.preferences.first()
        val activities = app.container.database.activityDao().getAllActivitiesOnce()
        val zone = ZoneId.systemDefault()
        val weekStart = LocalDate.now(zone).minusDays(6)
        val weeklyActivities = activities.filter {
            Instant.ofEpochMilli(it.startTimeMillis).atZone(zone).toLocalDate() >= weekStart
        }
        val weeklyDistance = weeklyActivities.sumOf { it.distanceMeters }
        val distanceLabel = FormatUtils.formatDistance(weeklyDistance, prefs.useMiles)
        val workoutsCount = weeklyActivities.size

        provideContent {
            GlanceTheme {
                WidgetContent(
                    context = context,
                    distanceText = distanceLabel,
                    workoutsCount = workoutsCount
                )
            }
        }
    }

    companion object {
        suspend fun refreshAll(context: Context) {
            runCatching { FreeStrideGlanceWidget().updateAll(context) }
        }
    }
}

@Composable
private fun WidgetContent(
    context: Context,
    distanceText: String,
    workoutsCount: Int
) {
    val obsidian = ColorProvider(androidx.compose.ui.graphics.Color(0xFF0E1013))
    val voltLime = ColorProvider(androidx.compose.ui.graphics.Color(0xFFC6FF00))
    val white = ColorProvider(androidx.compose.ui.graphics.Color.White)
    val muted = ColorProvider(androidx.compose.ui.graphics.Color(0xFFAEB8C5))
    val darkCard = ColorProvider(androidx.compose.ui.graphics.Color(0xFF1F2228))

    val runIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(MainActivity.EXTRA_START_SPORT, SportType.RUN.name)
    }
    val skiIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra(MainActivity.EXTRA_START_SPORT, SportType.SKI.name)
    }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(obsidian)
            .padding(14.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        Text(
            text = context.getString(R.string.app_name),
            style = TextStyle(color = voltLime, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        )
        Spacer(GlanceModifier.height(2.dp))
        Text(
            text = distanceText,
            style = TextStyle(color = white, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        )
        Text(
            text = context.resources.getQuantityString(R.plurals.workouts_count, workoutsCount, workoutsCount),
            style = TextStyle(color = muted, fontSize = 11.sp)
        )
        Spacer(GlanceModifier.height(10.dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = context.getString(SportType.RUN.labelRes()),
                style = TextStyle(color = obsidian, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(voltLime)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clickable(actionStartActivity(runIntent))
            )
            Spacer(GlanceModifier.width(8.dp))
            Text(
                text = context.getString(SportType.SKI.labelRes()),
                style = TextStyle(color = white, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(darkCard)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .clickable(actionStartActivity(skiIntent))
            )
        }
    }
}

class FreeStrideGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FreeStrideGlanceWidget()
}
