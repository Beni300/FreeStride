package com.example.freestride

import com.example.freestride.data.local.ActivityEntity
import com.example.freestride.data.local.PrivacyZoneEntity
import com.example.freestride.data.local.TrackPointEntity
import com.example.freestride.data.model.SportType
import com.example.freestride.location.AutoPauseController
import com.example.freestride.location.AutoPauseTransition
import com.example.freestride.location.ElevationTracker
import com.example.freestride.location.LiftEvent
import com.example.freestride.location.MotionSample
import com.example.freestride.location.SkiLiftDetector
import com.example.freestride.location.resolveEffectiveSpeedMps
import com.example.freestride.ui.flyover.FlyoverPayloadBuilder
import com.example.freestride.util.PersonalRecordsCalculator
import com.example.freestride.util.PolylineEncoder
import com.example.freestride.util.PrivacyZoneClipper
import com.example.freestride.util.RawMetricPoint
import com.example.freestride.util.WorkoutMetricsCalculator
import java.io.File
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Runs the shared tracks in `shared/fixtures` through the Android calculations. The iOS tests check the
 * same expected values, so a change here that alters them must be made on both platforms.
 *
 * To accept new values, run the test once with the environment variable FREESTRIDE_WRITE_FIXTURES=1.
 */
class GoldenFixturesTest {
    private val fixtures = listOf(File("../shared/fixtures"), File("shared/fixtures")).first { it.isDirectory }
    private val writing = System.getenv("FREESTRIDE_WRITE_FIXTURES") == "1"

    private class Fixture(val name: String, val sport: SportType, val zones: List<PrivacyZoneEntity>, val rows: List<Row>)

    private class Row(val point: TrackPointEntity, val bearing: Float)

    @Test
    fun androidResultsMatchTheSharedExpectations() {
        val all = fixtures.listFiles { file -> file.isDirectory }!!.sortedBy { it.name }.map(::load)
        assertTrue("no fixtures in ${fixtures.absolutePath}", all.size >= 8)
        val activities = all.map { fixture ->
            val (activity, results) = evaluate(fixture)
            check(File(fixtures, "${fixture.name}/expected.json"), results)
            activity
        }
        check(File(fixtures, "records.json"), records(activities))
    }

    private fun load(folder: File): Fixture {
        val input = JSONObject(File(folder, "input.json").readText())
        val zones = input.getJSONArray("privacyZones")
        return Fixture(
            name = folder.name,
            sport = SportType.valueOf(input.getString("sport")),
            zones = List(zones.length()) {
                val zone = zones.getJSONObject(it)
                PrivacyZoneEntity(
                    name = "",
                    latitude = zone.getDouble("latitude"),
                    longitude = zone.getDouble("longitude"),
                    radiusMeters = zone.getDouble("radiusMeters")
                )
            },
            rows = File(folder, "track.csv").readLines().drop(1).map { line ->
                val cells = line.split(",")
                Row(
                    TrackPointEntity(
                        activityId = 0L,
                        timestampMillis = cells[0].toLong(),
                        latitude = cells[1].toDouble(),
                        longitude = cells[2].toDouble(),
                        altitude = cells[3].toDouble(),
                        speedMps = cells[4].toFloat(),
                        accuracyMeters = cells[5].toFloat(),
                        isLiftSegment = cells[7] == "1"
                    ),
                    bearing = cells[6].toFloat()
                )
            }
        )
    }

    private fun evaluate(fixture: Fixture): Pair<ActivityEntity, JSONObject> {
        val points = fixture.rows.map { it.point }
        val metrics = WorkoutMetricsCalculator
        val filled = metrics.fillUnknownAltitudes(points.map { it.altitude })
        val raw = points.mapIndexed { i, p ->
            RawMetricPoint(p.latitude, p.longitude, filled[i], p.timestampMillis, p.speedMps)
        }
        val cumulative = metrics.buildCumulativeDistances(raw)
        val segments = cumulative.zipWithNext { a, b -> b - a }
        val distance = cumulative.last()
        val moving = metrics.calculateMovingTimeMillis(points.map { it.timestampMillis }, segments)
        val pace = (moving / 1000.0) / (distance / 1000.0)
        val elevation = metrics.calculateElevationSummary(points.map { it.altitude })
        val maxSpeed = metrics.calculateFilteredMaxSpeedMps(points.map { it.speedMps.toDouble() }, fixture.sport)

        val autoPause = AutoPauseController()
        val lifts = SkiLiftDetector()
        val tracker = ElevationTracker()
        val autoPauseEvents = JSONArray()
        val liftEvents = JSONArray()
        var gain = 0.0
        var loss = 0.0
        var downhill = 0.0
        points.forEachIndexed { i, p ->
            val delta = if (i > 0) segments[i - 1] else 0.0
            val dt = if (i > 0) p.timestampMillis - points[i - 1].timestampMillis else 0L
            val speed = resolveEffectiveSpeedMps(p.speedMps, delta, dt, fixture.sport)
            val transition = autoPause.onSpeedSample(speed, fixture.sport, autoPauseEnabled = true)
            if (transition != AutoPauseTransition.NONE) autoPauseEvents.put(event(i, transition.name))
            if (fixture.sport.isWinterSport) {
                val lift = lifts.onSample(MotionSample(p.timestampMillis, speed, p.altitude, fixture.rows[i].bearing))
                if (lift != LiftEvent.NONE) liftEvents.put(event(i, lift.name))
            }
            val change = tracker.onSample(p.altitude.takeIf { it.isFinite() }, delta)
            gain += change.gainMeters
            loss += change.lossMeters
            downhill += change.downhillDistanceMeters
        }

        val polyline = PolylineEncoder.encode(points.map { it.latitude to it.longitude })
        val elevationChart = metrics.buildElevationChart(raw, useMiles = false)
        val speedChart = metrics.buildSpeedChart(raw, fixture.sport, useMiles = true)
        val flyover = FlyoverPayloadBuilder.buildPoints(points, "")
        val clipped = PrivacyZoneClipper.clipTrackPoints(points, fixture.zones)

        val results = JSONObject()
            .put("distanceMeters", distance)
            .put("movingTimeMillis", moving)
            .put("paceSecondsPerKm", pace)
            .put("maxSpeedMps", maxSpeed)
            .put(
                "elevation", JSONObject()
                    .put("gainMeters", elevation.gainMeters)
                    .put("lossMeters", elevation.lossMeters)
                    .put("minMeters", elevation.minMeters)
                    .put("maxMeters", elevation.maxMeters)
            )
            .put(
                "liveElevation", JSONObject()
                    .put("gainMeters", gain)
                    .put("lossMeters", loss)
                    .put("downhillDistanceMeters", downhill)
            )
            .put("autoPauseEvents", autoPauseEvents)
            .put("liftEvents", liftEvents)
            .put("runs", lifts.runsCount)
            .put("polyline", polyline)
            .put(
                "elevationChartKm", JSONObject()
                    .put("points", elevationChart.points.size)
                    .put("min", elevationChart.minValue)
                    .put("max", elevationChart.maxValue)
                    .put("gain", elevationChart.gainValue)
            )
            .put(
                "speedChartMiles", JSONObject()
                    .put("points", speedChart.points.size)
                    .put("max", speedChart.maxValue)
                    .put("average", speedChart.avgValue)
                    .put("peakDistance", speedChart.peakPoint!!.distance)
            )
            .put(
                "flyover", JSONObject()
                    .put("points", flyover.size)
                    .put("distanceMeters", flyover.last().distM)
                    .put("middleLatitude", flyover[flyover.size / 2].lat)
            )
            .put(
                "clipped", JSONObject()
                    .put("points", clipped.size)
                    .put("firstTimestampMillis", clipped.first().timestampMillis)
                    .put("lastTimestampMillis", clipped.last().timestampMillis)
            )

        val activity = ActivityEntity(
            title = fixture.name,
            sportType = fixture.sport.name,
            startTimeMillis = points.first().timestampMillis,
            durationMillis = points.last().timestampMillis - points.first().timestampMillis,
            distanceMeters = distance,
            elevationGainMeters = elevation.gainMeters,
            avgPaceSecondsPerKm = pace,
            encodedPolyline = polyline,
            maxSpeedMps = maxSpeed,
            verticalDropMeters = if (fixture.sport.isWinterSport) loss else 0.0
        )
        return activity to results
    }

    private fun event(index: Int, name: String) = JSONObject().put("index", index).put("event", name)

    /** Personal records over all tracks. Records that no track reaches are left out. */
    private fun records(activities: List<ActivityEntity>): JSONObject {
        val records = PersonalRecordsCalculator.compute(activities)
        return JSONObject()
            .put("longestRunMeters", records.longestRunMeters)
            .put("longestRunTitle", records.longestRunTitle)
            .put("longestRideMeters", records.longestRideMeters)
            .put("longestRideTitle", records.longestRideTitle)
            .put("fastestPaceSecPerKm", records.fastestPaceSecPerKm)
            .put("fastestPaceTitle", records.fastestPaceTitle)
            .put("biggestClimbMeters", records.biggestClimbMeters)
            .put("biggestClimbTitle", records.biggestClimbTitle)
            .put("fastest1kSeconds", records.fastest1kSeconds)
            .put("fastest1kTitle", records.fastest1kTitle)
            .put("biggestSkiVerticalMeters", records.biggestSkiVerticalMeters)
            .put("biggestSkiVerticalTitle", records.biggestSkiVerticalTitle)
            .put("maxDownhillSpeedMps", records.maxDownhillSpeedMps)
            .put("maxDownhillSpeedTitle", records.maxDownhillSpeedTitle)
    }

    private fun check(file: File, actual: JSONObject) {
        if (writing) file.writeText(actual.toString(2) + "\n")
        assertSame(file.path, JSONObject(file.readText()), actual)
    }
}

/** Compares JSON values, and numbers with room for the last digit. */
internal fun assertSame(path: String, expected: Any, actual: Any) {
    when (expected) {
        is JSONObject -> {
            val keys = expected.keys().asSequence().toSet()
            assertEquals(path, keys, (actual as JSONObject).keys().asSequence().toSet())
            keys.forEach { assertSame("$path $it", expected[it], actual[it]) }
        }
        is JSONArray -> {
            assertEquals(path, expected.length(), (actual as JSONArray).length())
            for (i in 0 until expected.length()) assertSame("$path [$i]", expected[i], actual[i])
        }
        is Number -> assertEquals(path, expected.toDouble(), (actual as Number).toDouble(), 1e-9 * maxOf(1.0, abs(expected.toDouble())))
        else -> assertEquals(path, expected, actual)
    }
}
