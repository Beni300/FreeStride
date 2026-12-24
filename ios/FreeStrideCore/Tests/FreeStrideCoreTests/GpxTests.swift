import XCTest
@testable import FreeStrideCore

final class GpxTests: XCTestCase {
    /// With milliseconds, which a floating-point time would lose.
    private let start: Int64 = 1_766_000_000_123

    private func makeWorkout(title: String = "Run") -> Workout {
        let points = (0..<20).map { index in
            TrackPoint(
                coordinate: Coordinate(latitude: 48.85661234567 + Double(index) * 0.001, longitude: 2.3522),
                altitude: 35.5, timestampMillis: start + Int64(index) * 30_000, speedMps: 3
            )
        }
        let activity = Activity(
            title: title, sport: .hike, startTimeMillis: start, durationMillis: 600_000,
            encodedPolyline: Polyline.encode(points.map(\.coordinate))
        )
        return Workout(activity: activity, points: points)
    }

    private func read(_ xml: String) throws -> [Workout] {
        try GpxReader.read(Data(xml.utf8), now: 5000)
    }

    func testTimes() {
        let time = GpxTime()
        XCTAssertEqual(time.string(millis: 1_767_225_600_000), "2026-01-01T00:00:00Z")
        XCTAssertEqual(time.string(millis: 1_767_225_600_007), "2026-01-01T00:00:00.007Z")
        for millis in start..<(start + 2000) {
            XCTAssertEqual(time.millis(time.string(millis: millis)), millis)
        }
        XCTAssertEqual(time.millis("2026-01-01T01:00:00.5+01:00"), 1_767_225_600_500)
        XCTAssertEqual(time.millis("2026-01-01T00:00:00.123456789Z"), 1_767_225_600_123)
        XCTAssertNil(time.millis("yesterday"))
        XCTAssertNil(time.millis(""))
    }

    func testFileHasTheAndroidLayout() {
        var workout = makeWorkout(title: "Hill & \"River\" <AM>\u{1}")
        workout.points = [workout.points[0]]
        let expected = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1" creator="FreeStride" xmlns="http://www.topografix.com/GPX/1/1" \
            xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" \
            xsi:schemaLocation="http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd">
              <metadata>
                <name>Hill &amp; &quot;River&quot; &lt;AM&gt;</name>
                <time>2025-12-17T19:33:20.123Z</time>
              </metadata>
              <trk>
                <name>Hill &amp; &quot;River&quot; &lt;AM&gt;</name>
                <type>hiking</type>
                <trkseg>
                  <trkpt lat="48.8566123" lon="2.3522000">
                    <ele>35.50</ele>
                    <time>2025-12-17T19:33:20.123Z</time>
                  </trkpt>
                </trkseg>
              </trk>
            </gpx>

            """
        XCTAssertEqual(GpxWriter.write([workout], now: 0), expected)
        XCTAssertTrue(GpxWriter.write([], now: 0).contains("<name>FreeStride Export (0 activities)</name>"))
    }

    func testBackupRoundTrip() throws {
        let original = [makeWorkout(title: "Tom's <run> & \"more\""), makeWorkout(title: "Zweite Tour 🏔")]
        let restored = try read(GpxWriter.write(original, now: 0))
        XCTAssertEqual(restored.map(\.activity.title), original.map(\.activity.title))
        for workout in restored {
            XCTAssertEqual(workout.activity.sport, .hike)
            XCTAssertEqual(workout.activity.startTimeMillis, start)
            XCTAssertEqual(workout.activity.durationMillis, 570_000)
            XCTAssertEqual(workout.activity.distanceMeters, 2112.7, accuracy: 1)
            XCTAssertEqual(workout.points.map(\.timestampMillis), original[0].points.map(\.timestampMillis))
            for (point, before) in zip(workout.points, original[0].points) {
                XCTAssertEqual(point.coordinate.latitude, before.coordinate.latitude, accuracy: 1e-7)
                XCTAssertEqual(point.altitude, 35.5)
            }
        }
    }

    func testWorkoutsWithoutPointsUseTheRouteLine() throws {
        var old = makeWorkout()
        old.points = []
        let restored = try XCTUnwrap(try read(GpxWriter.write([old], now: 0)).first)
        XCTAssertEqual(restored.points.count, 20)
        XCTAssertEqual(restored.points.last?.timestampMillis, start + 19 * (600_000 / 19))
    }

    func testFilesFromOtherApps() throws {
        let xml = """
            <gpx><metadata><name>Not the track</name></metadata><trk><name> </name>
            <name><![CDATA[Evening & loop]]></name><type>Mountain bike</type><trkseg>
            <trkpt lat="47.0001" lon="8"><time>2026-01-01T00:00:10Z</time><name>Bench</name></trkpt>
            <trkpt lat="47" lon="8"><ele>500</ele><time>2026-01-01T00:00:00Z</time></trkpt>
            <trkpt lat="95" lon="8"/><trkpt lon="8"/><trkpt lat="nan" lon="8"/>
            </trkseg></trk>
            <trk><trkseg><trkpt lat="47" lon="8"/><trkpt lat="47.0001" lon="8"/></trkseg></trk></gpx>
            """
        let workouts = try read(xml)
        XCTAssertEqual(workouts.map(\.activity.title), ["Evening & loop", "Imported Run"])
        XCTAssertEqual(workouts[0].activity.sport, .ride)
        XCTAssertEqual(workouts[0].points.map(\.altitude), [500, 0], "sorted by time, unusable positions skipped")
        XCTAssertEqual(workouts[0].points[1].speedMps, 1.11, accuracy: 0.01)
        XCTAssertEqual(workouts[1].points.map(\.timestampMillis), [5000, 6000])
        XCTAssertEqual(workouts[1].activity.durationMillis, 2000)
    }

    func testUnusableFiles() {
        XCTAssertThrowsError(try read("not xml")) { XCTAssertEqual($0 as? GpxError, .unreadable) }
        XCTAssertThrowsError(try read("<gpx><trk><trkseg><trkpt")) { XCTAssertEqual($0 as? GpxError, .unreadable) }
        XCTAssertThrowsError(try read("<gpx><trk/></gpx>")) { XCTAssertEqual($0 as? GpxError, .noTracks) }
    }

    func testExportNeverContainsARouteInsideAPrivacyZone() {
        let original = makeWorkout()
        var withoutPoints = original
        withoutPoints.points = []
        let zone = PrivacyZone(name: "Home", center: original.points[0].coordinate, radiusMeters: 5000)
        for workout in [original, withoutPoints] {
            let clipped = PrivacyZone.clipForExport(workout, zones: [zone])
            XCTAssertFalse(GpxWriter.write([clipped], now: 0).contains("<trkpt"))
            XCTAssertFalse(GpxWriter.hasRoute(clipped))
            XCTAssertEqual(PrivacyZone.clipForExport(workout, zones: []), workout)
        }
        XCTAssertTrue(GpxWriter.write([withoutPoints], now: 0).contains("<trkpt"))
    }
}
