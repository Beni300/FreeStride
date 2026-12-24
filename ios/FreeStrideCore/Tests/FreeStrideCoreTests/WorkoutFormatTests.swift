import XCTest
import FreeStrideCore

final class WorkoutFormatTests: XCTestCase {
    private let english = Locale(identifier: "en_US")

    func testDistance() {
        XCTAssertEqual(WorkoutFormat.distance(meters: 5250, useMiles: false, locale: english), "5.25 km")
        XCTAssertEqual(WorkoutFormat.distance(meters: 5250, useMiles: true, locale: english), "3.26 mi")
        XCTAssertEqual(WorkoutFormat.distance(meters: -1, useMiles: false, includeUnit: false, locale: english), "0.00")
        XCTAssertEqual(
            WorkoutFormat.distance(meters: 5250, useMiles: false, locale: Locale(identifier: "de_DE")), "5,25 km"
        )
        XCTAssertEqual(WorkoutFormat.compactDistance(meters: 12_340, useMiles: false, locale: english), "12.3")
        XCTAssertEqual(WorkoutFormat.compactDistance(meters: 123_400, useMiles: false, locale: english), "123")
    }

    func testDurationAndPace() {
        XCTAssertEqual(WorkoutFormat.duration(millis: 300_000), "05:00")
        XCTAssertEqual(WorkoutFormat.duration(millis: 3_903_000), "1:05:03")
        XCTAssertEqual(WorkoutFormat.duration(millis: -5), "00:00")
        XCTAssertEqual(WorkoutFormat.pace(secondsPerKm: 300, useMiles: false), "5:00 /km")
        XCTAssertEqual(WorkoutFormat.pace(secondsPerKm: 300, useMiles: true, includeUnit: false), "8:03")
        for unusable in [0, -1, 3601, Double.nan, Double.infinity] {
            XCTAssertEqual(WorkoutFormat.pace(secondsPerKm: unusable, useMiles: false), "--:-- /km")
        }
    }

    func testElevationAndSpeed() {
        XCTAssertEqual(WorkoutFormat.elevation(meters: 1234.5, useMiles: false, locale: english), "1,235 m")
        XCTAssertEqual(WorkoutFormat.elevation(meters: 100, useMiles: true, locale: english), "328 ft")
        XCTAssertEqual(WorkoutFormat.speed(12.34, useMiles: false, locale: english), "12.3 km/h")
    }

    func testTitlesAndFileNames() {
        XCTAssertEqual(WorkoutFormat.defaultTitle(sport: .run, hour: 4), "Morning Run")
        XCTAssertEqual(WorkoutFormat.defaultTitle(sport: .snowboard, hour: 16), "Afternoon Snowboard")
        XCTAssertEqual(WorkoutFormat.defaultTitle(sport: .hike, hour: 20), "Evening Hike")
        XCTAssertEqual(WorkoutFormat.defaultTitle(sport: .ski, hour: 3), "Night Ski")
        XCTAssertEqual(WorkoutFormat.safeFileName(" Hill & River Run <AM> "), "hill_river_run_am")
        XCTAssertEqual(WorkoutFormat.safeFileName("日本"), "freestride_activity")
    }
}
