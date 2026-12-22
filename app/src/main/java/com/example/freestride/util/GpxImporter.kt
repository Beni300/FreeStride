package com.example.freestride.util

import android.content.Context
import android.location.Location
import android.net.Uri
import android.util.Xml
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.data.model.SportType
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream
import java.time.Instant
import java.time.OffsetDateTime

data class ImportedActivity(
    val activity: ActivityEntity,
    val points: List<TrackPointEntity>
)

object GpxImporter {

    fun importFromUri(context: Context, uri: Uri): Result<List<ImportedActivity>> {
        return runCatching {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open selected GPX file.")
            input.use { parseStream(it) }
        }
    }

    private fun parseStream(inputStream: InputStream): List<ImportedActivity> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(inputStream, "UTF-8")

        val imported = mutableListOf<ImportedActivity>()
        var inTrack = false
        var inTrkPt = false
        var currentTag: String? = null

        var trackName: String? = null
        var trackType: String? = null
        var currentPoints = mutableListOf<TrackPointEntity>()

        var ptLat = 0.0
        var ptLon = 0.0
        var ptEle = 0.0
        var ptTime = 0L

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase()
                    currentTag = tag
                    when (tag) {
                        "trk" -> {
                            inTrack = true
                            trackName = null
                            trackType = null
                            currentPoints = mutableListOf()
                        }
                        "trkpt" -> {
                            if (inTrack) {
                                inTrkPt = true
                                ptLat = parser.getAttributeValue(null, "lat")?.toDoubleOrNull() ?: 0.0
                                ptLon = parser.getAttributeValue(null, "lon")?.toDoubleOrNull() ?: 0.0
                                ptEle = 0.0
                                ptTime = 0L
                            }
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty() && inTrack) {
                        when {
                            inTrkPt && currentTag == "ele" -> ptEle = text.toDoubleOrNull() ?: 0.0
                            inTrkPt && currentTag == "time" -> ptTime = parseTimestamp(text)
                            !inTrkPt && currentTag == "name" -> if (trackName == null) trackName = text
                            !inTrkPt && currentTag == "type" -> if (trackType == null) trackType = text
                        }
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase()
                    when (tag) {
                        "trkpt" -> {
                            if (inTrack && inTrkPt) {
                                currentPoints.add(
                                    TrackPointEntity(
                                        activityId = 0L,
                                        latitude = ptLat,
                                        longitude = ptLon,
                                        altitude = ptEle,
                                        timestampMillis = ptTime,
                                        speedMps = 0f,
                                        accuracyMeters = 5f
                                    )
                                )
                            }
                            inTrkPt = false
                        }
                        "trk" -> {
                            if (inTrack && currentPoints.isNotEmpty()) {
                                imported.add(buildImportedActivity(trackName, trackType, currentPoints))
                            }
                            inTrack = false
                        }
                    }
                    currentTag = null
                }
            }
            eventType = parser.next()
        }

        if (imported.isEmpty()) {
            error("No valid GPX tracks found in the selected file.")
        }
        return imported
    }

    private fun buildImportedActivity(
        rawName: String?,
        rawType: String?,
        rawPoints: List<TrackPointEntity>
    ): ImportedActivity {
        val sport = SportType.fromString(rawType ?: rawName ?: "Run")
        val now = System.currentTimeMillis()
        val hasRealTimestamps = rawPoints.any { it.timestampMillis > 0L }

        val normalizedPoints = rawPoints.mapIndexed { index, pt ->
            val ts = if (pt.timestampMillis > 0L) {
                pt.timestampMillis
            } else {
                now + index * 1000L
            }
            pt.copy(timestampMillis = ts)
        }.sortedBy { it.timestampMillis }

        var totalDistance = 0.0
        val segmentDistances = ArrayList<Double>(normalizedPoints.size)
        val speedsMps = ArrayList<Double>(normalizedPoints.size)
        val enrichedPoints = ArrayList<TrackPointEntity>(normalizedPoints.size)
        val result = FloatArray(1)
        val capMps = WorkoutMetricsCalculator.maxPlausibleSpeedMps(sport)

        normalizedPoints.forEachIndexed { index, pt ->
            var speed = 0f
            if (index > 0) {
                val prev = normalizedPoints[index - 1]
                Location.distanceBetween(prev.latitude, prev.longitude, pt.latitude, pt.longitude, result)
                val segDist = result[0].toDouble()
                totalDistance += segDist
                segmentDistances.add(segDist)

                val dtSec = ((pt.timestampMillis - prev.timestampMillis) / 1000.0)
                if (dtSec > 0.0 && segDist / dtSec <= capMps) {
                    speed = (segDist / dtSec).toFloat()
                }
            }
            speedsMps.add(speed.toDouble())
            enrichedPoints.add(pt.copy(speedMps = speed))
        }

        val elevationSummary = WorkoutMetricsCalculator.calculateElevationSummary(
            altitudes = enrichedPoints.map { it.altitude }
        )
        val maxSpeedMps = WorkoutMetricsCalculator.calculateFilteredMaxSpeedMps(
            speedsMps = speedsMps,
            sportType = sport
        )
        val movingDurationMillis = WorkoutMetricsCalculator.calculateMovingTimeMillis(
            timestampsMillis = enrichedPoints.map { it.timestampMillis },
            segmentDistancesMeters = segmentDistances
        )

        val startTime = normalizedPoints.first().timestampMillis
        val durationMillis = if (hasRealTimestamps && normalizedPoints.size > 1) {
            (normalizedPoints.last().timestampMillis - startTime).coerceAtLeast(1000L)
        } else {
            (normalizedPoints.size * 1000L)
        }

        val avgPaceSecPerKm = if (totalDistance >= 10.0) {
            (durationMillis / 1000.0) / (totalDistance / 1000.0)
        } else {
            0.0
        }

        val title = rawName?.takeIf { it.isNotBlank() } ?: "Imported ${sport.displayName}"
        val encodedPolyline = PolylineEncoder.encode(enrichedPoints.map { it.latitude to it.longitude })

        val activity = ActivityEntity(
            title = title,
            sportType = sport.name,
            startTimeMillis = startTime,
            durationMillis = durationMillis,
            distanceMeters = totalDistance,
            elevationGainMeters = elevationSummary.gainMeters,
            avgPaceSecondsPerKm = avgPaceSecPerKm,
            encodedPolyline = encodedPolyline,
            movingDurationMillis = if (movingDurationMillis > 0L) movingDurationMillis else durationMillis,
            elevationLossMeters = elevationSummary.lossMeters,
            minElevationMeters = elevationSummary.minMeters,
            maxElevationMeters = elevationSummary.maxMeters,
            maxSpeedMps = maxSpeedMps
        )

        return ImportedActivity(activity = activity, points = enrichedPoints)
    }

    private fun parseTimestamp(text: String): Long {
        return runCatching { Instant.parse(text).toEpochMilli() }
            .recoverCatching { OffsetDateTime.parse(text).toInstant().toEpochMilli() }
            .getOrDefault(0L)
    }
}
