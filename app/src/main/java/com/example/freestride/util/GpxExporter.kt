package com.example.freestride.util

import android.content.Context
import android.net.Uri
import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.data.model.SportType
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

object GpxExporter {

    private val isoFormatter = DateTimeFormatter.ISO_INSTANT.withZone(ZoneOffset.UTC)

    /** Workouts that lie entirely inside a privacy zone have no route left and are not in the file. */
    fun countWithRoute(items: List<Pair<ActivityEntity, List<TrackPointEntity>>>): Int =
        items.count { (activity, points) -> points.isNotEmpty() || activity.encodedPolyline.isNotEmpty() }

    fun buildGpxXml(activity: ActivityEntity, points: List<TrackPointEntity>): String {
        return buildMultiActivityGpxXml(listOf(activity to points))
    }

    fun buildMultiActivityGpxXml(items: List<Pair<ActivityEntity, List<TrackPointEntity>>>): String {
        val sb = StringBuilder(4096)
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<gpx version=\"1.1\" creator=\"FreeStride\" ")
        sb.append("xmlns=\"http://www.topografix.com/GPX/1/1\" ")
        sb.append("xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" ")
        sb.append("xsi:schemaLocation=\"http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd\">\n")

        val metadataTime = items.firstOrNull()?.first?.startTimeMillis ?: System.currentTimeMillis()
        val metadataName = if (items.size == 1) {
            items.first().first.title
        } else {
            "FreeStride Export (${items.size} activities)"
        }
        sb.append("  <metadata>\n")
        sb.append("    <name>").append(escapeXml(metadataName)).append("</name>\n")
        sb.append("    <time>").append(isoFormatter.format(Instant.ofEpochMilli(metadataTime))).append("</time>\n")
        sb.append("  </metadata>\n")

        for ((activity, points) in items) {
            val sport = SportType.fromString(activity.sportType)
            sb.append("  <trk>\n")
            sb.append("    <name>").append(escapeXml(activity.title)).append("</name>\n")
            sb.append("    <type>").append(escapeXml(sport.gpxType)).append("</type>\n")
            sb.append("    <trkseg>\n")

            if (points.isNotEmpty()) {
                for (pt in points) {
                    sb.append(
                        String.format(
                            Locale.US,
                            "      <trkpt lat=\"%.7f\" lon=\"%.7f\">\n",
                            pt.latitude,
                            pt.longitude
                        )
                    )
                    sb.append(String.format(Locale.US, "        <ele>%.2f</ele>\n", pt.altitude))
                    sb.append("        <time>")
                        .append(isoFormatter.format(Instant.ofEpochMilli(pt.timestampMillis)))
                        .append("</time>\n")
                    sb.append("      </trkpt>\n")
                }
            } else {
                // Fallback to encoded polyline points if raw TrackPointEntity list is empty
                val decoded = PolylineEncoder.decode(activity.encodedPolyline)
                val stepMs = if (decoded.size > 1) activity.durationMillis / (decoded.size - 1) else 0L
                decoded.forEachIndexed { idx, (lat, lon) ->
                    val ts = activity.startTimeMillis + idx * stepMs
                    sb.append(String.format(Locale.US, "      <trkpt lat=\"%.7f\" lon=\"%.7f\">\n", lat, lon))
                    sb.append("        <time>").append(isoFormatter.format(Instant.ofEpochMilli(ts))).append("</time>\n")
                    sb.append("      </trkpt>\n")
                }
            }

            sb.append("    </trkseg>\n")
            sb.append("  </trk>\n")
        }

        sb.append("</gpx>\n")
        return sb.toString()
    }

    fun exportToUri(context: Context, uri: Uri, xmlContent: String): Result<Unit> {
        return runCatching {
            val stream = context.contentResolver.openOutputStream(uri)
                ?: error("Could not open destination file for writing.")
            stream.bufferedWriter(Charsets.UTF_8).use { writer ->
                writer.write(xmlContent)
            }
        }
    }

    internal fun escapeXml(value: String): String {
        return value
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")
    }
}
