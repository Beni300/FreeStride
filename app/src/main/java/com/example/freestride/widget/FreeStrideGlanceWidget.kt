package com.example.freestride.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.example.freestride.FreeStrideApp
import com.example.freestride.MainActivity
import com.example.freestride.R
import com.example.freestride.data.model.SportType
import com.example.freestride.ui.components.labelRes
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.GoalsCalculator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class FreeStrideGlanceWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = withContext(Dispatchers.IO) {
            val app = context.applicationContext as FreeStrideApp
            val prefs = app.container.userPreferencesRepository.preferences.first()
            val activities = app.container.database.activityDao().getAllActivitiesOnce()
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val weekStart = today.minusDays(6)
            val weeklyActivities = activities.filter {
                Instant.ofEpochMilli(it.startTimeMillis).atZone(zone).toLocalDate() >= weekStart
            }
            val weeklyDistance = weeklyActivities.sumOf { it.distanceMeters }
            val weeklyVert = weeklyActivities.sumOf { act ->
                val sp = SportType.fromString(act.sportType)
                if (sp.isWinterSport && act.verticalDropMeters > 0.0) act.verticalDropMeters else act.elevationGainMeters
            }
            val goalProgress = GoalsCalculator.calculateWeeklyProgress(
                activityStartTimesMillis = activities.map { it.startTimeMillis },
                activityDistancesMeters = activities.map { it.distanceMeters },
                activityVerticalMeters = activities.map { it.elevationGainMeters },
                distanceGoalMeters = prefs.weeklyDistanceGoalMeters,
                verticalGoalMeters = prefs.weeklyVerticalGoalMeters,
                zone = zone,
                today = today
            )
            Triple(
                FormatUtils.formatDistance(weeklyDistance, prefs.useMiles),
                FormatUtils.formatElevation(weeklyVert, prefs.useMiles),
                Pair(weeklyActivities.size, goalProgress.currentDayStreak)
            )
        }

        provideContent {
            GlanceTheme {
                WidgetContent(
                    context = context,
                    distanceText = snapshot.first,
                    verticalText = snapshot.second,
                    workoutsCount = snapshot.third.first,
                    streakDays = snapshot.third.second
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
    verticalText: String,
    workoutsCount: Int,
    streakDays: Int
) {
    val obsidian = Color(0xFF0E1013)
    val voltLime = Color(0xFFC6FF00)
    val titleColor = ColorProvider(day = obsidian, night = Color.White)
    val mutedColor = ColorProvider(day = Color(0xFF4B5563), night = Color(0xFFAEB8C5))
    val obsidianProvider = ColorProvider(day = obsidian, night = obsidian)
    val secondaryPillText = ColorProvider(day = obsidian, night = Color.White)

    fun quickIntent(sport: SportType): Intent =
        Intent(
            Intent.ACTION_VIEW,
            Uri.parse("freestride://record?sport=${sport.name}"),
            context,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_START_SPORT, sport.name)
        }

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(ImageProvider(R.drawable.widget_glass_bg))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Vertical.CenterVertically
    ) {
        // Header: logo + FreeStride + active streak badge
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.CenterVertically
        ) {
            Image(
                provider = ImageProvider(R.drawable.ic_freestride_logo),
                contentDescription = context.getString(R.string.app_name),
                modifier = GlanceModifier.size(20.dp)
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = context.getString(R.string.app_name),
                style = TextStyle(color = titleColor, fontSize = 13.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight()
            )
            Text(
                text = context.resources.getQuantityString(R.plurals.days_streak, streakDays, streakDays),
                style = TextStyle(color = obsidianProvider, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .background(ImageProvider(R.drawable.widget_pill_volt))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }

        Spacer(GlanceModifier.height(6.dp))

        // Weekly stats row
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.Vertical.Bottom
        ) {
            Text(
                text = distanceText,
                style = TextStyle(color = titleColor, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier.defaultWeight()
            )
            Column(horizontalAlignment = Alignment.Horizontal.End) {
                Text(
                    text = context.resources.getQuantityString(R.plurals.workouts_count, workoutsCount, workoutsCount),
                    style = TextStyle(color = mutedColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                )
                Text(
                    text = verticalText,
                    style = TextStyle(color = mutedColor, fontSize = 10.sp)
                )
            }
        }

        Spacer(GlanceModifier.height(10.dp))

        // Quick-launch pills: Run | Ride | Ski
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = context.getString(SportType.RUN.labelRes()),
                style = TextStyle(color = obsidianProvider, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(ImageProvider(R.drawable.widget_pill_volt))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .clickable(actionStartActivity(quickIntent(SportType.RUN)))
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = context.getString(SportType.RIDE.labelRes()),
                style = TextStyle(color = secondaryPillText, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(ImageProvider(R.drawable.widget_pill_dark))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .clickable(actionStartActivity(quickIntent(SportType.RIDE)))
            )
            Spacer(GlanceModifier.width(6.dp))
            Text(
                text = context.getString(SportType.SKI.labelRes()),
                style = TextStyle(color = secondaryPillText, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                modifier = GlanceModifier
                    .defaultWeight()
                    .background(ImageProvider(R.drawable.widget_pill_dark))
                    .padding(horizontal = 10.dp, vertical = 7.dp)
                    .clickable(actionStartActivity(quickIntent(SportType.SKI)))
            )
        }
    }
}

class FreeStrideGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FreeStrideGlanceWidget()
}
