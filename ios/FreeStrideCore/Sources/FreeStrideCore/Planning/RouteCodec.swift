import Foundation

/// Text form of a route's parts for storage, the same as on Android. Encoded polylines never contain a line break.
public enum RouteCodec {
    public static func encodePoints(_ points: [Coordinate]) -> String {
        Polyline.encode(points, maxPoints: .max)
    }

    public static func encodeLegs(_ legs: [RouteLeg]) -> String {
        legs.map { "\($0.kind.rawValue)\(encodePoints($0.points))" }.joined(separator: "\n")
    }

    public static func decodeLegs(_ text: String) -> [RouteLeg] {
        text.split(separator: "\n").compactMap { line in
            guard let kind = line.first.flatMap(LegKind.init(rawValue:)) else { return nil }
            return RouteLeg(Polyline.decode(String(line.dropFirst())), kind)
        }
    }

    public static func encodeElevations(_ elevations: [Double]) -> String {
        elevations.map { String(format: "%.1f", $0) }.joined(separator: ",")
    }

    public static func decodeElevations(_ text: String) -> [Double] {
        text.split(separator: ",").compactMap { Double($0) }
    }

    private struct Settings: Codable {
        var surface: String?
        var avoidBusyRoads: Bool?
        var loopMeters: Double?
        var climbMeters: Double?
    }

    public static func encodeSettings(_ preferences: RoutePreferences, loop: LoopTarget?) -> String {
        let settings = Settings(
            surface: preferences.surface.rawValue, avoidBusyRoads: preferences.avoidsBusyRoads,
            loopMeters: loop?.distanceMeters, climbMeters: loop?.climbMeters
        )
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        return (try? encoder.encode(settings)).map { String(decoding: $0, as: UTF8.self) } ?? "{}"
    }

    /// Missing and unreadable text means the defaults: older and imported routes have none.
    public static func decodeSettings(_ text: String?) -> (preferences: RoutePreferences, loop: LoopTarget?) {
        guard let text, let settings = try? JSONDecoder().decode(Settings.self, from: Data(text.utf8)) else {
            return (RoutePreferences(), nil)
        }
        let preferences = RoutePreferences(
            surface: settings.surface.flatMap(SurfacePreference.init(rawValue:)) ?? .mixed,
            avoidsBusyRoads: settings.avoidBusyRoads ?? false
        )
        guard let meters = settings.loopMeters, meters > 0 else { return (preferences, nil) }
        let climb = settings.climbMeters.flatMap { $0 >= 0 ? $0 : nil }
        return (preferences, LoopTarget(distanceMeters: meters, climbMeters: climb))
    }
}
