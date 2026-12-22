package com.example.freestride.data

import android.content.Context
import android.location.Location
import android.net.Uri
import com.example.freestride.data.local.ActivityDao
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.PrivacyZoneDao
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.data.model.SplitItem
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.GpxExporter
import com.example.freestride.util.GpxImporter
import com.example.freestride.util.PrivacyZoneClipper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

class ActivityRepository(
    private val dao: ActivityDao,
    private val privacyZoneDao: PrivacyZoneDao? = null
) {

    fun observeAllActivities(): Flow<List<ActivityEntity>> = dao.observeAllActivities()

    fun observeActivityById(id: Long): Flow<ActivityEntity?> = dao.observeActivityById(id)

    fun observeTrackPoints(activityId: Long): Flow<List<TrackPointEntity>> =
        dao.observeTrackPoints(activityId)

    suspend fun saveActivityWithPoints(
        activity: ActivityEntity,
        points: List<TrackPointEntity>
    ): Long = withContext(Dispatchers.IO) {
        dao.insertActivityWithPoints(activity, points)
    }

    suspend fun deleteActivity(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteActivityById(id)
    }

    suspend fun updateActivityGearId(activityId: Long, gearId: Long?) = withContext(Dispatchers.IO) {
        dao.updateGearId(activityId, gearId)
    }

    suspend fun updateActivityPisteSummary(activityId: Long, summary: String?) = withContext(Dispatchers.IO) {
        dao.updatePisteSummary(activityId, summary)
    }

    suspend fun exportActivityToGpx(
        context: Context,
        activityId: Long,
        uri: Uri
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val activity = dao.getActivityById(activityId)
            ?: return@withContext Result.failure(IllegalStateException("Activity not found"))
        val rawPoints = dao.getTrackPoints(activityId)
        val zones = privacyZoneDao?.getAllZonesOnce().orEmpty()
        val points = if (zones.isNotEmpty()) PrivacyZoneClipper.clipTrackPoints(rawPoints, zones) else rawPoints
        val xml = GpxExporter.buildGpxXml(activity, points)
        GpxExporter.exportToUri(context, uri, xml)
    }

    suspend fun exportAllActivitiesToGpx(
        context: Context,
        uri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        val activities = dao.getAllActivitiesOnce()
        if (activities.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("No workouts to export yet."))
        }
        val zones = privacyZoneDao?.getAllZonesOnce().orEmpty()
        val items = activities.map { activity ->
            val rawPoints = dao.getTrackPoints(activity.id)
            val points = if (zones.isNotEmpty()) PrivacyZoneClipper.clipTrackPoints(rawPoints, zones) else rawPoints
            activity to points
        }
        val xml = GpxExporter.buildMultiActivityGpxXml(items)
        GpxExporter.exportToUri(context, uri, xml).map { activities.size }
    }

    suspend fun importGpxFromUri(context: Context, uri: Uri): Result<Int> =
        withContext(Dispatchers.IO) {
            GpxImporter.importFromUri(context, uri).mapCatching { importedList ->
                for (item in importedList) {
                    dao.insertActivityWithPoints(item.activity, item.points)
                }
                importedList.size
            }
        }

    fun computeSplits(points: List<TrackPointEntity>, useMiles: Boolean): List<SplitItem> {
        if (points.size < 2) return emptyList()
        val splitLength = if (useMiles) FormatUtils.METERS_PER_MILE else FormatUtils.METERS_PER_KM
        val splits = mutableListOf<SplitItem>()
        val result = FloatArray(1)

        var splitStartIdx = 0
        var accumulatedDist = 0.0
        var splitIndex = 1

        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val curr = points[i]
            Location.distanceBetween(prev.latitude, prev.longitude, curr.latitude, curr.longitude, result)
            accumulatedDist += result[0].toDouble()

            if (accumulatedDist >= splitLength) {
                val startPt = points[splitStartIdx]
                val durMs = (curr.timestampMillis - startPt.timestampMillis).coerceAtLeast(1000L)
                val paceSecPerKm = (durMs / 1000.0) / (accumulatedDist / 1000.0)
                val eleDelta = curr.altitude - startPt.altitude
                splits.add(
                    SplitItem(
                        index = splitIndex++,
                        distanceMeters = accumulatedDist,
                        durationMillis = durMs,
                        paceSecondsPerKm = paceSecPerKm,
                        elevationDeltaMeters = eleDelta
                    )
                )
                splitStartIdx = i
                accumulatedDist = 0.0
            }
        }

        // Include meaningful final partial split (> 50m)
        if (accumulatedDist >= 50.0 && splitStartIdx < points.lastIndex) {
            val startPt = points[splitStartIdx]
            val endPt = points.last()
            val durMs = (endPt.timestampMillis - startPt.timestampMillis).coerceAtLeast(1000L)
            val paceSecPerKm = (durMs / 1000.0) / (accumulatedDist / 1000.0)
            val eleDelta = endPt.altitude - startPt.altitude
            splits.add(
                SplitItem(
                    index = splitIndex,
                    distanceMeters = accumulatedDist,
                    durationMillis = durMs,
                    paceSecondsPerKm = paceSecPerKm,
                    elevationDeltaMeters = eleDelta
                )
            )
        }

        return splits
    }
}
