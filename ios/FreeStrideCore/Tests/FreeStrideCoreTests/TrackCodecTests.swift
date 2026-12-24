import XCTest
@testable import FreeStrideCore

final class TrackCodecTests: XCTestCase {
    private let point = TrackPoint(
        coordinate: Coordinate(latitude: 1, longitude: -2), altitude: 0.5, timestampMillis: 1_766_000_000_123,
        speedMps: 3, accuracyMeters: 5, isLift: true
    )

    /// Saved workouts depend on this format. A change needs a new version, not a new expectation.
    func testFormatOfVersion1() {
        let expected = "46535431" + "01000000" // FST1, one point
            + "000000000000f03f" + "00000000000000c0" + "000000000000e03f"
            + "7b7ccd2d9b010000" + "00004040" + "0000a040" + "01"
        XCTAssertEqual(TrackCodec.encode([point]).map { String(format: "%02x", $0) }.joined(), expected)
    }

    func testRoundTrip() throws {
        for fixture in try Fixture.loadAll() where fixture.name != "run_unknown_altitudes" {
            XCTAssertEqual(try TrackCodec.decode(TrackCodec.encode(fixture.points)), fixture.points, fixture.name)
        }
        XCTAssertEqual(try TrackCodec.decode(TrackCodec.encode([])), [])

        var unknownAltitude = point
        unknownAltitude.altitude = .nan
        let decoded = try TrackCodec.decode(TrackCodec.encode([unknownAltitude]))
        XCTAssertTrue(try XCTUnwrap(decoded.first).altitude.isNaN)
    }

    func testDamagedDataIsRefused() {
        let data = TrackCodec.encode([point, point])
        let other = Data("FST2".utf8) + data.dropFirst(4)
        for damaged in [Data(), Data(data.prefix(7)), Data(data.dropLast()), data + Data([0]), other] {
            XCTAssertThrowsError(try TrackCodec.decode(damaged))
        }
        // A slice of a larger block does not start at index 0
        XCTAssertEqual(try TrackCodec.decode((Data([9]) + data).dropFirst()), [point, point])
    }

    func testRecognisesItsOwnPoints() {
        let activity = Activity(title: "", sport: .run, startTimeMillis: 0, durationMillis: 0)
        let workout = Workout(activity: activity, points: [point])
        var other = point
        other.coordinate.latitude += 0.0000001
        XCTAssertTrue(workout.contains(other))
        other.coordinate.latitude += 0.00001
        XCTAssertFalse(workout.contains(other))
        other = point
        other.timestampMillis += 1
        XCTAssertFalse(workout.contains(other))
    }
}
