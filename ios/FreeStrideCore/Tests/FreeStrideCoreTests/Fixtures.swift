import FreeStrideCore
import XCTest

/// The files in `shared/fixtures`, see the README there.
enum Fixtures {
    static let folder = (0..<5).reduce(URL(fileURLWithPath: #filePath)) { url, _ in
        url.deletingLastPathComponent()
    }.appendingPathComponent("shared/fixtures")

    static func decode<Value: Decodable>(_ type: Value.Type, from path: String) throws -> Value {
        try JSONDecoder().decode(type, from: Data(contentsOf: folder.appendingPathComponent(path)))
    }

    /// The cells of every row of a track, without the header.
    static func rows(_ name: String) throws -> [[String]] {
        let text = try String(contentsOf: folder.appendingPathComponent("\(name)/track.csv"), encoding: .utf8)
        return text.split(whereSeparator: \.isNewline).dropFirst().map { line in
            line.split(separator: ",").map { String($0) }
        }
    }
}

/// `android-location.json`: distances measured by Android itself.
struct AndroidLocation: Decodable {
    struct Pair: Decodable {
        let from: [Double]
        let to: [Double]
        let distanceMeters: Double
        let bearingDegrees: Double
    }

    struct Track: Decodable {
        let distanceMeters: Double
        let splitsKm: [Split]
        let splitsMiles: [Split]
    }

    struct Split: Decodable {
        let distanceMeters: Double
        let durationMillis: Int64
        let paceSecondsPerKm: Double
        let elevationDeltaMeters: Double
    }

    let pairs: [Pair]
    let tracks: [String: Track]

    static func load() throws -> AndroidLocation {
        try Fixtures.decode(AndroidLocation.self, from: "android-location.json")
    }
}

/// One track with the results that Android computes for it.
struct Fixture {
    struct Input: Decodable {
        struct Zone: Decodable {
            let latitude: Double
            let longitude: Double
            let radiusMeters: Double
        }

        let sport: SportType
        let privacyZones: [Zone]
    }

    struct Expected: Decodable {
        struct Elevation: Decodable {
            let gainMeters: Double
            let lossMeters: Double
            let minMeters: Double
            let maxMeters: Double
        }

        struct LiveElevation: Decodable {
            let gainMeters: Double
            let lossMeters: Double
            let downhillDistanceMeters: Double
        }

        struct Event: Decodable, Equatable {
            let index: Int
            let event: String
        }

        struct ElevationChart: Decodable {
            let points: Int
            let min: Double
            let max: Double
            let gain: Double
        }

        struct SpeedChart: Decodable {
            let points: Int
            let max: Double
            let average: Double
            let peakDistance: Double
        }

        struct Flyover: Decodable {
            let points: Int
            let distanceMeters: Double
            let middleLatitude: Double
        }

        struct Clipped: Decodable {
            let points: Int
            let firstTimestampMillis: Int64
            let lastTimestampMillis: Int64
        }

        let distanceMeters: Double
        let movingTimeMillis: Int64
        let paceSecondsPerKm: Double
        let maxSpeedMps: Double
        let elevation: Elevation
        let liveElevation: LiveElevation
        let autoPauseEvents: [Event]
        let liftEvents: [Event]
        let runs: Int
        let polyline: String
        let elevationChartKm: ElevationChart
        let speedChartMiles: SpeedChart
        let flyover: Flyover
        let clipped: Clipped
    }

    let name: String
    let input: Input
    let points: [TrackPoint]
    let bearings: [Float]
    let expected: Expected

    static func load(_ name: String) throws -> Fixture {
        let rows = try Fixtures.rows(name)
        return Fixture(
            name: name,
            input: try Fixtures.decode(Input.self, from: "\(name)/input.json"),
            points: try rows.map { cells in
                TrackPoint(
                    coordinate: Coordinate(
                        latitude: try XCTUnwrap(Double(cells[1])), longitude: try XCTUnwrap(Double(cells[2]))
                    ),
                    altitude: try XCTUnwrap(Double(cells[3])),
                    timestampMillis: try XCTUnwrap(Int64(cells[0])),
                    speedMps: try XCTUnwrap(Float(cells[4])),
                    accuracyMeters: try XCTUnwrap(Float(cells[5])),
                    isLift: cells[7] == "1"
                )
            },
            bearings: try rows.map { try XCTUnwrap(Float($0[6])) },
            expected: try Fixtures.decode(Expected.self, from: "\(name)/expected.json")
        )
    }

    static func loadAll() throws -> [Fixture] {
        let names = try FileManager.default.contentsOfDirectory(atPath: Fixtures.folder.path).filter { name in
            let track = Fixtures.folder.appendingPathComponent("\(name)/track.csv")
            return FileManager.default.fileExists(atPath: track.path)
        }
        XCTAssertGreaterThanOrEqual(names.count, 8, "tracks are missing in \(Fixtures.folder.path)")
        return try names.sorted().map(load)
    }
}

/// Equal up to rounding: one millionth of the value.
func assertClose(
    _ actual: Double, _ expected: Double, _ message: String, file: StaticString = #filePath, line: UInt = #line
) {
    XCTAssertEqual(actual, expected, accuracy: max(1e-6, abs(expected) * 1e-6), message, file: file, line: line)
}
