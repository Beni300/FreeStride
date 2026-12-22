package com.example.freestride

import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.util.FormatUtils
import com.example.freestride.util.GpxExporter
import com.example.freestride.util.PolylineEncoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeStrideUtilsTest {

    @Test
    fun polylineEncodeDecodeRoundTrip() {
        val original = listOf(
            48.8566 to 2.3522,
            48.8576 to 2.3532,
            48.8588 to 2.3550
        )
        val encoded = PolylineEncoder.encode(original)
        val decoded = PolylineEncoder.decode(encoded)

        assertEquals(original.size, decoded.size)
        for (i in original.indices) {
            assertEquals(original[i].first, decoded[i].first, 1e-4)
            assertEquals(original[i].second, decoded[i].second, 1e-4)
        }
    }

    @Test
    fun formatUtilsFormatsDistanceDurationAndPace() {
        assertEquals("5.25 km", FormatUtils.formatDistance(5250.0, useMiles = false))
        assertEquals("3.26 mi", FormatUtils.formatDistance(5250.0, useMiles = true))
        assertEquals("05:00", FormatUtils.formatDuration(300_000L))
        assertEquals("1:05:03", FormatUtils.formatDuration(3_903_000L))
        assertEquals("5:00 /km", FormatUtils.formatPace(300.0, useMiles = false))
        assertEquals("--:-- /km", FormatUtils.formatPace(0.0, useMiles = false))
    }

    @Test
    fun gpxExporterBuildsValidXmlWithEscapedTitle() {
        val activity = ActivityEntity(
            id = 1L,
            title = "Hill & River Run <AM>",
            sportType = "RUN",
            startTimeMillis = 1_700_000_000_000L,
            durationMillis = 60_000L,
            distanceMeters = 250.0,
            elevationGainMeters = 12.0,
            avgPaceSecondsPerKm = 240.0,
            encodedPolyline = ""
        )
        val points = listOf(
            TrackPointEntity(
                id = 1L,
                activityId = 1L,
                latitude = 48.8566,
                longitude = 2.3522,
                altitude = 35.5,
                timestampMillis = 1_700_000_000_000L,
                speedMps = 3.2f,
                accuracyMeters = 4.0f
            ),
            TrackPointEntity(
                id = 2L,
                activityId = 1L,
                latitude = 48.8576,
                longitude = 2.3532,
                altitude = 47.5,
                timestampMillis = 1_700_000_060_000L,
                speedMps = 3.3f,
                accuracyMeters = 4.5f
            )
        )

        val xml = GpxExporter.buildGpxXml(activity, points)
        assertTrue(xml.contains("<gpx version=\"1.1\" creator=\"FreeStride\""))
        assertTrue(xml.contains("<name>Hill &amp; River Run &lt;AM&gt;</name>"))
        assertTrue(xml.contains("<type>running</type>"))
        assertTrue(xml.contains("lat=\"48.8566000\" lon=\"2.3522000\""))
        assertTrue(xml.contains("<ele>35.50</ele>"))
    }
}
