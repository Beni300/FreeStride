package com.example.freestride

import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.util.GpxExporter
import com.example.freestride.util.PisteMatcher
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.PrivacyZoneClipper
import com.example.freestride.util.RouteNavigator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PrivacyZoneAndNavigationTest {

    private fun pt(id: Long, lat: Double, lon: Double) = TrackPointEntity(
        id = id,
        activityId = 1L,
        latitude = lat,
        longitude = lon,
        altitude = 100.0,
        timestampMillis = id * 1000L,
        speedMps = 3.0f,
        accuracyMeters = 5.0f
    )

    @Test
    fun privacyZoneClipsStartAndEndWithoutMutatingOriginalList() {
        val home = PrivacyZoneEntity(id = 1L, name = "Home", latitude = 48.8566, longitude = 2.3522, radiusMeters = 250.0)
        val raw = listOf(
            pt(1, 48.8566, 2.3522), // inside home
            pt(2, 48.8570, 2.3524), // inside home
            pt(3, 48.8620, 2.3522), // ~600m north (outside)
            pt(4, 48.8640, 2.3522), // outside
            pt(5, 48.8568, 2.3522)  // back inside home
        )
        val clipped = PrivacyZoneClipper.clipTrackPoints(raw, listOf(home))
        assertEquals(5, raw.size) // original untouched
        assertEquals(2, clipped.size)
        assertEquals(3L, clipped.first().id)
        assertEquals(4L, clipped.last().id)

        val clippedCoords = PrivacyZoneClipper.clipCoordinates(raw.map { it.latitude to it.longitude }, listOf(home))
        assertEquals(2, clippedCoords.size)
    }

    @Test
    fun exportNeverContainsPointsFromAWorkoutInsideAPrivacyZone() {
        val home = PrivacyZoneEntity(id = 1L, name = "Home", latitude = 48.8566, longitude = 2.3522, radiusMeters = 250.0)
        val inside = listOf(pt(1, 48.8566, 2.3522), pt(2, 48.8570, 2.3524), pt(3, 48.8568, 2.3522))
        val activity = ActivityEntity(
            title = "Garden laps", sportType = "RUN", startTimeMillis = 1_000L, durationMillis = 2_000L,
            distanceMeters = 80.0, elevationGainMeters = 0.0, avgPaceSecondsPerKm = 0.0,
            encodedPolyline = PolylineEncoder.encode(inside.map { it.latitude to it.longitude })
        )
        // With track points, and for old workouts that only have the stored route line
        for (points in listOf(inside, emptyList())) {
            val (safeActivity, safePoints) = PrivacyZoneClipper.clipForExport(activity, points, listOf(home))
            assertFalse(GpxExporter.buildGpxXml(safeActivity, safePoints).contains("<trkpt"))
            assertEquals("must not be reported as saved", 0, GpxExporter.countWithRoute(listOf(safeActivity to safePoints)))
        }
        assertTrue(GpxExporter.buildGpxXml(activity, emptyList()).contains("<trkpt"))
    }

    @Test
    fun routeNavigatorAppliesHysteresisAndCooldown() {
        val target = listOf(48.8566 to 2.3522, 48.8666 to 2.3522)
        val nav = RouteNavigator(offCourseTriggerMeters = 40.0, onCourseResetMeters = 22.0, alertCooldownMillis = 15_000L)

        // On course
        val r1 = nav.evaluate(48.8600, 2.3522, target, nowMillis = 0L)
        assertFalse(r1.isOffCourse)
        assertFalse(r1.shouldAlert)

        // Drift ~110m east -> trigger alert
        val r2 = nav.evaluate(48.8600, 2.3537, target, nowMillis = 5_000L)
        assertTrue(r2.isOffCourse)
        assertTrue(r2.shouldAlert)

        // Still off course inside cooldown -> no duplicate alert
        val r3 = nav.evaluate(48.8600, 2.3537, target, nowMillis = 10_000L)
        assertTrue(r3.isOffCourse)
        assertFalse(r3.shouldAlert)

        // Within hysteresis band (~30m) -> stays off course
        val r4 = nav.evaluate(48.8600, 2.35261, target, nowMillis = 25_000L)
        assertTrue(r4.isOffCourse)

        // Back inside reset threshold (<22m) -> cleared
        val r5 = nav.evaluate(48.8600, 2.35225, target, nowMillis = 30_000L)
        assertFalse(r5.isOffCourse)
        assertFalse(r5.shouldAlert)
    }

    @Test
    fun pisteMatcherParsesGeoJsonAndSkipsAerialways() {
        val geoJson = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "properties": { "name": "Summit Gondola", "aerialway": "gondola" },
                  "geometry": { "type": "LineString", "coordinates": [[6.86, 45.92], [6.87, 45.93]] }
                },
                {
                  "type": "Feature",
                  "properties": { "piste:name": "Blue Valley", "piste:difficulty": "easy" },
                  "geometry": { "type": "LineString", "coordinates": [[6.8600, 45.9200], [6.8600, 45.9300]] }
                }
              ]
            }
        """.trimIndent()
        val features = PisteMatcher.parseGeoJson(geoJson)
        assertEquals(2, features.size)
        assertTrue(features[0].isAerialway)

        val matched = PisteMatcher.matchDownhillRun(
            segmentPoints = listOf(45.9210 to 6.8601, 45.9280 to 6.8601),
            pistes = features
        )
        assertNotNull(matched)
        assertEquals("Blue Valley", matched?.name)
        assertEquals("easy", matched?.difficulty)

        val noMatch = PisteMatcher.matchDownhillRun(
            segmentPoints = listOf(46.00 to 7.00, 46.01 to 7.00),
            pistes = features
        )
        assertNull(noMatch)
    }
}
