import XCTest
@testable import FreeStrideCore

/// The same tracks and expected values as `GoldenFixturesTest.kt` on Android.
final class GoldenFixturesTests: XCTestCase {
    func testMetricsMatchAndroid() throws {
        for fixture in try Fixture.loadAll() {
            let (name, points, expected) = (fixture.name, fixture.points, fixture.expected)
            let sport = fixture.input.sport

            let distances = WorkoutMetrics.cumulativeMeters(points.map(\.coordinate))
            let distance = try XCTUnwrap(distances.last)
            assertClose(distance, expected.distanceMeters, "\(name) distance")

            let segments = zip(distances.dropFirst(), distances).map { $0 - $1 }
            let moving = WorkoutMetrics.movingTimeMillis(
                timestamps: points.map(\.timestampMillis), segmentMeters: segments
            )
            XCTAssertEqual(moving, expected.movingTimeMillis, "\(name) moving time")
            assertClose(
                WorkoutMetrics.averagePace(millis: moving, meters: distance), expected.paceSecondsPerKm, "\(name) pace"
            )
            assertClose(
                WorkoutMetrics.filteredMaxSpeed(points.map { Double($0.speedMps) }, sport: sport),
                expected.maxSpeedMps, "\(name) max speed"
            )

            let elevation = try XCTUnwrap(WorkoutMetrics.elevationSummary(points.map(\.altitude)))
            assertClose(elevation.gainMeters, expected.elevation.gainMeters, "\(name) gain")
            assertClose(elevation.lossMeters, expected.elevation.lossMeters, "\(name) loss")
            assertClose(elevation.minMeters, expected.elevation.minMeters, "\(name) lowest")
            assertClose(elevation.maxMeters, expected.elevation.maxMeters, "\(name) highest")

            XCTAssertEqual(Polyline.encode(points.map(\.coordinate)), expected.polyline, "\(name) polyline")
        }
    }

    func testChartsMatchAndroid() throws {
        for fixture in try Fixture.loadAll() {
            let name = fixture.name
            let elevation = try XCTUnwrap(ElevationChart(points: fixture.points, useMiles: false))
            let expectedElevation = fixture.expected.elevationChartKm
            XCTAssertEqual(elevation.points.count, expectedElevation.points, name)
            assertClose(elevation.minValue, expectedElevation.min, "\(name) chart minimum")
            assertClose(elevation.maxValue, expectedElevation.max, "\(name) chart maximum")
            assertClose(elevation.gainValue, expectedElevation.gain, "\(name) chart gain")

            let speed = try XCTUnwrap(SpeedChart(points: fixture.points, sport: fixture.input.sport, useMiles: true))
            let expectedSpeed = fixture.expected.speedChartMiles
            XCTAssertEqual(speed.points.count, expectedSpeed.points, name)
            assertClose(speed.maxValue, expectedSpeed.max, "\(name) top speed")
            assertClose(speed.averageValue, expectedSpeed.average, "\(name) average speed")
            assertClose(speed.peak.distance, expectedSpeed.peakDistance, "\(name) peak position")
        }
    }

    func testSplitsMatchAndroid() throws {
        let android = try AndroidLocation.load()
        for fixture in try Fixture.loadAll() {
            let track = try XCTUnwrap(android.tracks[fixture.name])
            // Saved workouts have no unknown altitudes
            let altitudes = WorkoutMetrics.fillingUnknownAltitudes(fixture.points.map(\.altitude))
            let points = zip(fixture.points, altitudes).map { point, altitude in
                var point = point
                point.altitude = altitude
                return point
            }
            for (useMiles, expected) in [(false, track.splitsKm), (true, track.splitsMiles)] {
                let splits = Split.splits(of: points, useMiles: useMiles)
                XCTAssertEqual(splits.map(\.index), Array(1...expected.count), fixture.name)
                for (split, androidSplit) in zip(splits, expected) {
                    XCTAssertEqual(split.distanceMeters, androidSplit.distanceMeters, accuracy: 0.01, fixture.name)
                    XCTAssertEqual(split.durationMillis, androidSplit.durationMillis, fixture.name)
                    XCTAssertEqual(split.paceSecondsPerKm, androidSplit.paceSecondsPerKm, accuracy: 0.01, fixture.name)
                    XCTAssertEqual(
                        split.elevationDeltaMeters, androidSplit.elevationDeltaMeters, accuracy: 1e-6, fixture.name
                    )
                }
            }
        }
    }

    func testDetectorsMatchAndroid() throws {
        for fixture in try Fixture.loadAll() {
            let (name, points, expected) = (fixture.name, fixture.points, fixture.expected)
            let sport = fixture.input.sport
            var autoPause = AutoPauseController()
            var lifts = SkiLiftDetector()
            var tracker = ElevationTracker()
            var autoPauseEvents: [Fixture.Expected.Event] = []
            var liftEvents: [Fixture.Expected.Event] = []
            var total = ElevationChange()

            for (index, point) in points.enumerated() {
                var meters = 0.0
                var millis: Int64 = 0
                if index > 0 {
                    let previous = points[index - 1]
                    meters = Geodesy.sphericalMeters(from: previous.coordinate, to: point.coordinate)
                    millis = point.timestampMillis - previous.timestampMillis
                }
                let speed = effectiveSpeedMps(
                    reported: point.speedMps, distanceMeters: meters, elapsedMillis: millis, sport: sport
                )
                switch autoPause.addSpeed(speed, sport: sport, isEnabled: true) {
                case .pause: autoPauseEvents.append(.init(index: index, event: "AUTO_PAUSE"))
                case .resume: autoPauseEvents.append(.init(index: index, event: "AUTO_RESUME"))
                case .none: break
                }
                if sport.isWinterSport {
                    let sample = SkiLiftDetector.Sample(
                        timestampMillis: point.timestampMillis, speedMps: speed,
                        altitudeMeters: point.altitude, bearingDegrees: Double(fixture.bearings[index])
                    )
                    switch lifts.add(sample) {
                    case .enteredLift: liftEvents.append(.init(index: index, event: "ENTERED_LIFT"))
                    case .startedRun: liftEvents.append(.init(index: index, event: "EXITED_LIFT_NEW_RUN"))
                    case .none: break
                    }
                }
                let change = tracker.add(altitude: point.altitude.isFinite ? point.altitude : nil, distanceMeters: meters)
                total.gainMeters += change.gainMeters
                total.lossMeters += change.lossMeters
                total.downhillMeters += change.downhillMeters
            }

            XCTAssertEqual(autoPauseEvents, expected.autoPauseEvents, "\(name) auto-pause")
            XCTAssertEqual(liftEvents, expected.liftEvents, "\(name) lifts")
            XCTAssertEqual(lifts.runsCount, expected.runs, "\(name) runs")
            assertClose(total.gainMeters, expected.liveElevation.gainMeters, "\(name) live gain")
            assertClose(total.lossMeters, expected.liveElevation.lossMeters, "\(name) live loss")
            assertClose(total.downhillMeters, expected.liveElevation.downhillDistanceMeters, "\(name) downhill")
        }
    }

    func testFlyoverAndClippingMatchAndroid() throws {
        for fixture in try Fixture.loadAll() {
            let (name, expected) = (fixture.name, fixture.expected)
            let activity = Activity(title: name, sport: fixture.input.sport, startTimeMillis: 0, durationMillis: 0)
            let workout = Workout(activity: activity, points: fixture.points)

            let flyover = try XCTUnwrap(Flyover(workout: workout, layer: "satellite", isDark: true)).points
            XCTAssertEqual(flyover.count, expected.flyover.points, "\(name) flyover")
            assertClose(try XCTUnwrap(flyover.last).distM, expected.flyover.distanceMeters, "\(name) flyover distance")
            assertClose(flyover[flyover.count / 2].lat, expected.flyover.middleLatitude, "\(name) flyover middle")

            let zones = fixture.input.privacyZones.map { zone in
                PrivacyZone(
                    name: "", center: Coordinate(latitude: zone.latitude, longitude: zone.longitude),
                    radiusMeters: zone.radiusMeters
                )
            }
            let clipped = PrivacyZone.clipForExport(workout, zones: zones).points
            XCTAssertEqual(clipped.count, expected.clipped.points, "\(name) clipped")
            XCTAssertEqual(clipped.first?.timestampMillis, expected.clipped.firstTimestampMillis, name)
            XCTAssertEqual(clipped.last?.timestampMillis, expected.clipped.lastTimestampMillis, name)
        }
    }

    func testRecordsMatchAndroid() throws {
        struct Expected: Decodable {
            let longestRunMeters: Double
            let longestRunTitle: String
            let longestRideMeters: Double
            let longestRideTitle: String
            let fastestPaceSecPerKm: Double
            let fastestPaceTitle: String
            let biggestClimbMeters: Double
            let biggestClimbTitle: String
            let fastest1kSeconds: Double
            let fastest1kTitle: String
            let biggestSkiVerticalMeters: Double
            let biggestSkiVerticalTitle: String
            let maxDownhillSpeedMps: Double
            let maxDownhillSpeedTitle: String
        }

        let expected = try Fixtures.decode(Expected.self, from: "records.json")
        let activities = try Fixture.loadAll().map { fixture in
            let isWinter = fixture.input.sport.isWinterSport
            return Activity(
                title: fixture.name, sport: fixture.input.sport, startTimeMillis: 0, durationMillis: 0,
                distanceMeters: fixture.expected.distanceMeters,
                averagePaceSecondsPerKm: fixture.expected.paceSecondsPerKm,
                elevationGainMeters: fixture.expected.elevation.gainMeters,
                maxSpeedMps: fixture.expected.maxSpeedMps,
                verticalDropMeters: isWinter ? fixture.expected.liveElevation.lossMeters : 0
            )
        }
        let records = PersonalRecords(all: activities, filtered: activities)

        func check(_ record: PersonalRecords.Record?, _ value: Double, _ title: String) throws {
            let record = try XCTUnwrap(record, title)
            assertClose(record.value, value, title)
            XCTAssertEqual(record.title, title)
        }
        try check(records.longestRunMeters, expected.longestRunMeters, expected.longestRunTitle)
        try check(records.longestRideMeters, expected.longestRideMeters, expected.longestRideTitle)
        try check(records.fastestPaceSecondsPerKm, expected.fastestPaceSecPerKm, expected.fastestPaceTitle)
        try check(records.biggestClimbMeters, expected.biggestClimbMeters, expected.biggestClimbTitle)
        try check(records.fastest1kSeconds, expected.fastest1kSeconds, expected.fastest1kTitle)
        try check(records.biggestSkiVerticalMeters, expected.biggestSkiVerticalMeters, expected.biggestSkiVerticalTitle)
        try check(records.maxDownhillSpeedMps, expected.maxDownhillSpeedMps, expected.maxDownhillSpeedTitle)
        XCTAssertNil(records.fastest5kSeconds)
        XCTAssertNil(records.fastest10kSeconds)
    }
}
