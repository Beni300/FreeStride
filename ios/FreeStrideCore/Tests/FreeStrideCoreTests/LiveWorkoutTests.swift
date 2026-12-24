import XCTest
@testable import FreeStrideCore

/// The recording logic has no Android test, because there it is part of a service.
final class LiveWorkoutTests: XCTestCase {
    private let start = Coordinate(latitude: 47, longitude: 8)

    /// `meters` north of the start.
    private func fix(
        _ seconds: Double, meters: Double, accuracy: Float? = 5, altitude: Double? = 400, speed: Float? = 3
    ) -> Fix {
        let coordinate = Coordinate(latitude: start.latitude + meters / 111_170, longitude: start.longitude)
        return Fix(
            coordinate: coordinate, timestampMillis: Int64(seconds * 1000), accuracyMeters: accuracy,
            altitude: altitude, speedMps: speed
        )
    }

    private func record(_ name: String) throws -> (workout: LiveWorkout, end: Int64) {
        let fixture = try Fixture.load(name)
        let begin = fixture.points[0].timestampMillis
        var workout = LiveWorkout(sport: fixture.input.sport, startTimeMillis: begin, now: begin)
        for (point, bearing) in zip(fixture.points, fixture.bearings) {
            let fix = Fix(
                coordinate: point.coordinate, timestampMillis: point.timestampMillis,
                accuracyMeters: point.accuracyMeters, altitude: point.altitude,
                speedMps: point.speedMps, bearingDegrees: Double(bearing)
            )
            workout.add(fix, isAutoPauseEnabled: true, now: point.timestampMillis)
        }
        return (workout, fixture.points[fixture.points.count - 1].timestampMillis)
    }

    func testDistanceMatchesAndroidWithoutPauses() throws {
        let android = try AndroidLocation.load()
        for name in ["hike_hilly", "ride_with_gps_spike", "ride_across_180", "run_unknown_altitudes"] {
            let (workout, end) = try record(name)
            let expected = try XCTUnwrap(android.tracks[name]).distanceMeters
            XCTAssertEqual(workout.distanceMeters, expected, accuracy: expected * 0.001, name)
            let first = try XCTUnwrap(workout.points.first)
            XCTAssertEqual(workout.elapsedMillis(now: end), end - first.timestampMillis, name)
        }
    }

    /// iOS delivers a reading every second, Android every two. Both must give the same workout.
    func testOneSecondReadingsGiveTheSameWorkoutAsTwoSecondReadings() throws {
        let slow = try record("run_flat_with_stop")
        let fast = try record("run_flat_with_stop_1s")
        XCTAssertEqual(fast.workout.distanceMeters, slow.workout.distanceMeters, accuracy: 15)
        XCTAssertEqual(
            Double(fast.workout.elapsedMillis(now: fast.end)), Double(slow.workout.elapsedMillis(now: slow.end)),
            accuracy: 10_000
        )
        XCTAssertEqual(Double(fast.workout.points.count), Double(slow.workout.points.count), accuracy: 5)
        XCTAssertLessThan(slow.workout.elapsedMillis(now: slow.end), 840_000, "the 30 s stop must not count")
    }

    func testLiftsAreDrawnButNotCounted() throws {
        let (workout, end) = try record("ski_two_runs_one_lift")
        XCTAssertEqual(workout.runsCount, 2)
        XCTAssertEqual(workout.points.filter(\.isLift).count, 21) // every 7 s instead of every 2 s
        XCTAssertEqual(workout.elapsedMillis(now: end), 250_000) // 168 s on the lift
        XCTAssertEqual(workout.verticalDropMeters, 478, accuracy: 0.01)
        XCTAssertEqual(workout.elevationGainMeters, 26, accuracy: 0.01) // until the lift was recognised
        XCTAssertEqual(workout.maxSpeedMps, 12)

        let saved = workout.finished(title: "Ski", sport: .ski, now: end).activity
        XCTAssertEqual(saved.elevationGainMeters, 26, accuracy: 0.01, "the track's own climb includes the lift")
        XCTAssertEqual(saved.runsCount, 2)
        XCTAssertEqual(saved.maxDownhillSpeedMps, 12)
    }

    func testReadingsThatDoNotCount() {
        var workout = LiveWorkout(sport: .run, startTimeMillis: 0, now: 0)
        workout.add(fix(0, meters: 0, accuracy: 25), isAutoPauseEnabled: false, now: 0)
        workout.add(fix(0, meters: 0, accuracy: nil), isAutoPauseEnabled: false, now: 0)
        XCTAssertTrue(workout.points.isEmpty, "too inaccurate")

        workout.add(fix(0, meters: 0), isAutoPauseEnabled: false, now: 0)
        workout.add(fix(1, meters: 3), isAutoPauseEnabled: false, now: 1000)
        XCTAssertEqual(workout.points.count, 1, "too early")
        workout.add(fix(1.9, meters: 300), isAutoPauseEnabled: false, now: 1900)
        XCTAssertEqual(workout.points.count, 1, "GPS jump")
        workout.add(fix(4, meters: 1), isAutoPauseEnabled: false, now: 4000)
        XCTAssertEqual(workout.points.count, 1, "too close")
        XCTAssertEqual(workout.currentCoordinate, fix(4, meters: 1).coordinate)

        workout.add(fix(6, meters: 12), isAutoPauseEnabled: false, now: 6000)
        XCTAssertEqual(workout.points.count, 2)
        XCTAssertEqual(workout.distanceMeters, 12, accuracy: 0.05)
        XCTAssertEqual(workout.movingMillis, 6000)
    }

    func testPausedTimeAndDistanceDoNotCount() {
        var workout = LiveWorkout(sport: .run, startTimeMillis: 0, now: 0)
        for index in 0...10 {
            let seconds = Double(index) * 2
            workout.add(fix(seconds, meters: seconds * 3), isAutoPauseEnabled: true, now: Int64(seconds) * 1000)
        }
        XCTAssertEqual(workout.paceSecondsPerKm, 1000 / 3, accuracy: 2)
        workout.pause(now: 20_000)
        XCTAssertEqual(workout.status, .paused)
        XCTAssertEqual(workout.paceSecondsPerKm, 0)
        workout.add(fix(30, meters: 500), isAutoPauseEnabled: true, now: 30_000)
        XCTAssertEqual(workout.points.count, 11)

        workout.resume(now: 100_000)
        workout.add(fix(100, meters: 1000), isAutoPauseEnabled: true, now: 100_000)
        workout.add(fix(102, meters: 1006), isAutoPauseEnabled: true, now: 102_000)
        XCTAssertEqual(workout.distanceMeters, 66, accuracy: 0.1)
        XCTAssertEqual(workout.elapsedMillis(now: 102_000), 22_000)
        XCTAssertEqual(workout.averagePaceSecondsPerKm(now: 102_000), 22_000 / 66, accuracy: 1)
    }

    func testPausingOnALiftContinuesTheLift() {
        var workout = LiveWorkout(sport: .ski, startTimeMillis: 0, now: 0)
        for index in 0...10 {
            let seconds = Double(index) * 2
            let reading = fix(seconds, meters: seconds * 4, altitude: 1800 + seconds, speed: 4)
            workout.add(reading, isAutoPauseEnabled: true, now: Int64(seconds) * 1000)
        }
        XCTAssertEqual(workout.status, .onLift)
        let elapsed = workout.elapsedMillis(now: 20_000)
        workout.pause(now: 20_000)
        workout.resume(now: 60_000)
        XCTAssertEqual(workout.status, .onLift)
        XCTAssertEqual(workout.elapsedMillis(now: 90_000), elapsed)
    }

    func testSavedPointsHaveKnownAltitudes() {
        var workout = LiveWorkout(sport: .run, startTimeMillis: 5, now: 0)
        workout.add(fix(0, meters: 0, altitude: nil), isAutoPauseEnabled: true, now: 0)
        workout.add(fix(2, meters: 6, altitude: 410), isAutoPauseEnabled: true, now: 2000)
        XCTAssertTrue(workout.points[0].altitude.isNaN)

        let saved = workout.finished(title: "Run", sport: .walk, now: 500)
        XCTAssertEqual(saved.points.map(\.altitude), [410, 410])
        XCTAssertEqual(saved.activity.sport, .walk)
        XCTAssertEqual(saved.activity.startTimeMillis, 5)
        XCTAssertEqual(saved.activity.durationMillis, 1000, "at least a second")
        XCTAssertEqual(saved.activity.minElevationMeters, 410)
        XCTAssertEqual(Polyline.decode(saved.activity.encodedPolyline).count, 2)
    }
}
