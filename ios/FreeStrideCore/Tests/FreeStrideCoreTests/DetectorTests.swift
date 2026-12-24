import XCTest
@testable import FreeStrideCore

final class DetectorTests: XCTestCase {
    private func sample(
        _ seconds: Int64, speed: Float, altitude: Double, bearing: Double?
    ) -> SkiLiftDetector.Sample {
        SkiLiftDetector.Sample(
            timestampMillis: seconds * 1000, speedMps: speed, altitudeMeters: altitude, bearingDegrees: bearing
        )
    }

    // MARK: Lifts

    func testSteadyClimbIsALiftAndTheDescentANewRun() {
        var detector = SkiLiftDetector()
        // The bearing swings across north
        let events = [355.0, 5, 350, 10, 0].enumerated().map { index, bearing in
            detector.add(sample(Int64(index) * 5, speed: 4, altitude: 1800 + Double(index) * 5, bearing: bearing))
        }
        XCTAssertTrue(events.contains(.enteredLift))
        XCTAssertTrue(detector.isOnLift)
        XCTAssertEqual(detector.runsCount, 0)
        XCTAssertEqual(detector.peakLiftAltitude, 1820)

        XCTAssertEqual(detector.add(sample(28, speed: 9.5, altitude: 1810, bearing: 220)), .startedRun)
        XCTAssertFalse(detector.isOnLift)
        XCTAssertEqual(detector.runsCount, 1)

        // Climbing samples from before the descent must not count again
        XCTAssertEqual(detector.add(sample(33, speed: 4, altitude: 1830, bearing: 0)), .none)
        XCTAssertFalse(detector.isOnLift)
    }

    func testSkiDayThatStartsAtTheTopHasTwoRuns() {
        var detector = SkiLiftDetector()
        var seconds: Int64 = 0
        for index in 0..<5 {
            _ = detector.add(sample(seconds, speed: index == 2 ? 120 : 11, altitude: 2200 - Double(index) * 20, bearing: 180))
            seconds += 4
        }
        XCTAssertFalse(detector.isOnLift)
        XCTAssertEqual(detector.runsCount, 1)

        for index in 1...6 {
            _ = detector.add(sample(seconds, speed: 4, altitude: 2120 + Double(index) * 7, bearing: 10))
            seconds += 5
        }
        XCTAssertTrue(detector.isOnLift)
        XCTAssertEqual(detector.add(sample(seconds, speed: 12.5, altitude: 2150, bearing: 190)), .startedRun)
        XCTAssertEqual(detector.runsCount, 2)
    }

    func testFlatOrNoisySamplesAreNoLift() {
        var detector = SkiLiftDetector()
        for index in 0..<6 {
            let event = detector.add(sample(
                Int64(index) * 5, speed: index.isMultiple(of: 2) ? 0.5 : 9,
                altitude: 1800 + Double(index) * 0.5, bearing: Double(index * 50)
            ))
            XCTAssertEqual(event, .none)
        }
        XCTAssertEqual(detector.add(sample(30, speed: 4, altitude: .nan, bearing: nil)), .none)
    }

    func testSettingTheClockBackStartsOver() {
        var detector = SkiLiftDetector()
        for index in 0..<3 {
            _ = detector.add(sample(1000 + Int64(index) * 5, speed: 4, altitude: 1800 + Double(index) * 5, bearing: 0))
        }
        XCTAssertEqual(detector.add(sample(10, speed: 4, altitude: 1815, bearing: 0)), .none)
        XCTAssertFalse(detector.isOnLift)
    }

    // MARK: Auto-pause

    func testAutoPauseAndResume() {
        for sport in [SportType.ski, .snowboard] {
            var controller = AutoPauseController()
            XCTAssertEqual(controller.addSpeed(0.2, sport: sport, isEnabled: true), .none)
            XCTAssertEqual(controller.addSpeed(0.3, sport: sport, isEnabled: true), .none)
            XCTAssertEqual(controller.addSpeed(0.1, sport: sport, isEnabled: true), .pause)
            XCTAssertTrue(controller.isAutoPaused)
            XCTAssertEqual(controller.addSpeed(4.5, sport: sport, isEnabled: true), .none)
            XCTAssertEqual(controller.addSpeed(6.2, sport: sport, isEnabled: true), .resume)
            XCTAssertFalse(controller.isAutoPaused)
        }
    }

    func testManualPauseWinsOverAutoResume() {
        var controller = AutoPauseController()
        controller.pauseManually()
        for speed: Float in [5, 12, 7] {
            XCTAssertEqual(controller.addSpeed(speed, sport: .ride, isEnabled: true), .none)
        }
        XCTAssertTrue(controller.isManuallyPaused)
        controller.resumeManually()
        XCTAssertFalse(controller.isManuallyPaused)
        XCTAssertFalse(controller.isAutoPaused)
    }

    func testSwitchingAutoPauseOffResumes() {
        var controller = AutoPauseController()
        for _ in 0..<3 { _ = controller.addSpeed(0.1, sport: .run, isEnabled: true) }
        XCTAssertTrue(controller.isAutoPaused)
        XCTAssertEqual(controller.addSpeed(0, sport: .run, isEnabled: false), .resume)
        XCTAssertEqual(controller.addSpeed(0, sport: .run, isEnabled: false), .none)
    }

    func testEffectiveSpeed() {
        func speed(_ reported: Float?, meters: Double, sport: SportType = .ski) -> Float {
            effectiveSpeedMps(reported: reported, distanceMeters: meters, elapsedMillis: 3000, sport: sport)
        }
        XCTAssertEqual(speed(0, meters: 33), 11, accuracy: 0.01)
        XCTAssertEqual(speed(nil, meters: 12), 4, accuracy: 0.01)
        XCTAssertEqual(speed(.nan, meters: 12), 4, accuracy: 0.01)
        XCTAssertEqual(speed(8.5, meters: 33), 8.5)
        XCTAssertEqual(speed(0, meters: 1.5, sport: .run), 0) // GPS jitter
        XCTAssertEqual(speed(200, meters: 500, sport: .run), 12.5) // GPS spike
        XCTAssertEqual(speed(nil, meters: 500, sport: .run), 12.5)
    }

    // MARK: Elevation

    func testOnlyConfirmedDescentsCountAsDownhill() {
        var tracker = ElevationTracker()
        let altitudes: [Double?] = [
            100, 100, 100, // flat traverse
            99, 97, // drop confirmed after 2 x 10 m
            96, nil, 94, // drop with one unknown altitude: 3 x 10 m
            96, 98, // climb
        ]
        let changes = altitudes.map { tracker.add(altitude: $0, distanceMeters: 10) }
        XCTAssertEqual(changes.map(\.downhillMeters).reduce(0, +), 50)
        XCTAssertEqual(changes.map(\.lossMeters).reduce(0, +), 6)
        XCTAssertEqual(changes.map(\.gainMeters).reduce(0, +), 4)
    }
}
