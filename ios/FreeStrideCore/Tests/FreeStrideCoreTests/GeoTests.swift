import XCTest
@testable import FreeStrideCore

final class GeoTests: XCTestCase {
    func testEllipsoidalDistanceAndBearingMatchAndroid() throws {
        for pair in try AndroidLocation.load().pairs {
            let start = Coordinate(latitude: pair.from[0], longitude: pair.from[1])
            let end = Coordinate(latitude: pair.to[0], longitude: pair.to[1])
            // Android rounds to Float, which is exact to about 1e-7 of the value
            XCTAssertEqual(
                Geodesy.ellipsoidalMeters(from: start, to: end), pair.distanceMeters,
                accuracy: max(0.01, pair.distanceMeters * 1e-6)
            )
            let bearing = Geodesy.bearingDegrees(from: start, to: end)
            XCTAssertLessThan(Geodesy.angleBetween(bearing, pair.bearingDegrees), 0.001)
        }
    }

    func testSphericalDistance() {
        let equator = Coordinate(latitude: 0, longitude: 0)
        let oneDegree = 6_371_000.0 * Double.pi / 180
        XCTAssertEqual(
            Geodesy.sphericalMeters(from: equator, to: Coordinate(latitude: 0, longitude: 1)), oneDegree, accuracy: 0.001
        )
        XCTAssertEqual(
            Geodesy.sphericalMeters(
                from: Coordinate(latitude: 0, longitude: 179.5), to: Coordinate(latitude: 0, longitude: -179.5)
            ),
            oneDegree, accuracy: 0.001
        )
        XCTAssertEqual(Geodesy.sphericalMeters(from: equator, to: equator), 0)
    }

    func testAngleAcrossNorth() {
        XCTAssertEqual(Geodesy.angleBetween(350, 10), 20, accuracy: 1e-9)
        XCTAssertEqual(Geodesy.angleBetween(10, 190), 180, accuracy: 1e-9)
    }

    func testTrackLinesMeetWhereALiftBeginsAndEnds() {
        func line(_ latitudes: Double...) -> [Coordinate] { latitudes.map { Coordinate(latitude: $0, longitude: 8) } }
        func track(_ lifts: Bool...) -> [TrackPoint] {
            lifts.enumerated().map { index, isLift in
                TrackPoint(
                    coordinate: Coordinate(latitude: Double(index), longitude: 8), altitude: 0,
                    timestampMillis: Int64(index), isLift: isLift
                )
            }
        }
        let day = TrackLines(track(false, false, true, true, false))
        XCTAssertEqual(day.runs, [line(0, 1), line(3, 4)])
        XCTAssertEqual(day.lifts, [line(1, 2, 3)])
        XCTAssertEqual(TrackLines(track(true, true)).lifts, [line(0, 1)])
        XCTAssertEqual(TrackLines(track(false)).runs, [], "one point is no line")
        XCTAssertEqual(TrackLines([]).runs, [])
    }

    func testPolylineRoundTrip() {
        let route = [
            Coordinate(latitude: 38.5, longitude: -120.2),
            Coordinate(latitude: 40.7, longitude: -120.95),
            Coordinate(latitude: 43.252, longitude: -126.453),
        ]
        let encoded = Polyline.encode(route)
        XCTAssertEqual(encoded, "_p~iF~ps|U_ulLnnqC_mqNvxq`@") // the example from Google's documentation
        XCTAssertEqual(Polyline.decode(encoded), route)
    }

    func testPolylineSurvivesBadInput() {
        XCTAssertEqual(Polyline.encode([]), "")
        XCTAssertEqual(Polyline.decode(""), [])
        XCTAssertEqual(Polyline.decode("_p~iF"), [])
        XCTAssertEqual(Polyline.encode([Coordinate(latitude: .nan, longitude: 1), Coordinate(latitude: 1e300, longitude: 1)]), "")
        _ = Polyline.decode(String(repeating: "~", count: 200) + "?" + String(repeating: "~", count: 200) + "é?")
    }

    func testSamplingKeepsBothEnds() {
        XCTAssertEqual(Array(0..<10).evenlySampled(4), [0, 3, 6, 9])
        XCTAssertEqual(Array(0..<3).evenlySampled(4), [0, 1, 2])
        XCTAssertEqual(Array(0..<1500).evenlySampled(600).count, 600)
    }
}
