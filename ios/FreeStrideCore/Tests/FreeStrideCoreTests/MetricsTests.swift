import XCTest
@testable import FreeStrideCore

final class MetricsTests: XCTestCase {
    func testElevationIgnoresJitterAndCountsRealClimbs() throws {
        let flat = try XCTUnwrap(WorkoutMetrics.elevationSummary([100, 100.8, 99.6, 100.5, 99.9, 100.4]))
        XCTAssertEqual(flat.gainMeters, 0)
        XCTAssertEqual(flat.lossMeters, 0)

        let hilly = try XCTUnwrap(WorkoutMetrics.elevationSummary([100, 101, 103.5, 106, 110, 109.2, 106.5, 104]))
        XCTAssertEqual(hilly.gainMeters, 10, accuracy: 0.01)
        XCTAssertEqual(hilly.lossMeters, 6, accuracy: 0.01)
        XCTAssertEqual(hilly.minMeters, 100)
        XCTAssertEqual(hilly.maxMeters, 110)
    }

    func testOnlyZerosOrUnknownAltitudesAreNoElevation() {
        XCTAssertNil(WorkoutMetrics.elevationSummary([0, 0, 0]))
        XCTAssertNil(WorkoutMetrics.elevationSummary([.nan, .nan]))
        XCTAssertNil(WorkoutMetrics.elevationSummary([]))
    }

    func testUnknownAltitudesUseTheNearestKnownOne() {
        XCTAssertEqual(WorkoutMetrics.fillingUnknownAltitudes([.nan, 50, .nan, 60]), [50, 50, 50, 60])
        XCTAssertEqual(WorkoutMetrics.fillingUnknownAltitudes([.nan, .nan]), [0, 0])
    }

    func testMaxSpeedIgnoresSpikes() {
        let run = WorkoutMetrics.filteredMaxSpeed([3, 3.2, 3.5, 40, 3.6, 4.1, 4, 3.9, 11.9, 3.8], sport: .run)
        XCTAssertEqual(run, 4, accuracy: 0.11)
        XCTAssertEqual(WorkoutMetrics.filteredMaxSpeed([2, 3], sport: .run), 3)
        XCTAssertEqual(WorkoutMetrics.filteredMaxSpeed([.nan, 99, -1], sport: .run), 0)
    }

    func testMovingTimeSkipsStopsAndPauses() {
        let moving = WorkoutMetrics.movingTimeMillis(
            timestamps: [0, 2000, 4000, 6000, 36_000, 38_000], segmentMeters: [6, 0.2, 6, 20, 5]
        )
        XCTAssertEqual(moving, 6000)
        XCTAssertEqual(WorkoutMetrics.movingTimeMillis(timestamps: [], segmentMeters: []), 0)
    }

    func testChartsNeedData() {
        let place = Coordinate(latitude: 48, longitude: 2)
        let still = (0..<5).map { index in
            TrackPoint(coordinate: place, altitude: 0, timestampMillis: Int64(index) * 2000)
        }
        XCTAssertNil(ElevationChart(points: still, useMiles: false))
        XCTAssertNil(SpeedChart(points: still, sport: .run, useMiles: false))
        XCTAssertNil(SpeedChart(points: [], sport: .run, useMiles: false))
    }

    func testRecordsByDistance() {
        func activity(_ title: String, _ sport: SportType, _ meters: Double, pace: Double) -> Activity {
            Activity(
                title: title, sport: sport, startTimeMillis: 0, durationMillis: 0,
                distanceMeters: meters, averagePaceSecondsPerKm: pace
            )
        }
        let activities = [
            activity("Fast 2k", .run, 2000, pace: 240),
            activity("Tempo 6k", .run, 6000, pace: 270),
            activity("Long 12k", .run, 12_000, pace: 300),
            activity("Century Ride", .ride, 42_000, pace: 120),
        ]
        let records = PersonalRecords(all: activities, filtered: activities)
        XCTAssertEqual(records.fastest1kSeconds, PersonalRecords.Record(value: 240, title: "Fast 2k"))
        XCTAssertEqual(records.fastest5kSeconds, PersonalRecords.Record(value: 1350, title: "Tempo 6k"))
        XCTAssertEqual(records.fastest10kSeconds, PersonalRecords.Record(value: 3000, title: "Long 12k"))
        XCTAssertEqual(records.longestRideMeters?.title, "Century Ride")

        let empty = PersonalRecords(all: [], filtered: [])
        XCTAssertNil(empty.fastest1kSeconds)
        XCTAssertNil(empty.longestRunMeters)
        XCTAssertNil(empty.maxDownhillSpeedMps)
    }
}
