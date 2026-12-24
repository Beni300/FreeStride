import Foundation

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
