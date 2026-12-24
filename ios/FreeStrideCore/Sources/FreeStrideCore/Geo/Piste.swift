import Foundation

/// A ski run or lift from OpenStreetMap data.
public struct Piste: Equatable, Sendable {
    public struct Match: Equatable, Sendable {
        public var name: String
        public var difficulty: String
        public var distanceMeters: Double
    }

    public var name: String
    /// As in OpenStreetMap, for example `easy` or `advanced`; `unknown` if missing.
    public var difficulty: String
    public var route: [Coordinate]
    public var isLift: Bool

    /// Skips everything that is not a named line. Unreadable data gives an empty list.
    public static func parse(geoJSON: Data) -> [Piste] {
        let root = (try? JSONSerialization.jsonObject(with: geoJSON)) as? [String: Any]
        let features = root?["features"] as? [Any] ?? []
        return features.compactMap { feature -> Piste? in
            guard let feature = feature as? [String: Any],
                  let properties = feature["properties"] as? [String: Any],
                  let geometry = feature["geometry"] as? [String: Any],
                  geometry["type"] as? String == "LineString",
                  let positions = geometry["coordinates"] as? [Any]
            else { return nil }

            // GeoJSON puts the longitude first
            let route = positions.compactMap { position -> Coordinate? in
                guard let values = position as? [Double], values.count >= 2 else { return nil }
                let coordinate = Coordinate(latitude: values[1], longitude: values[0])
                return coordinate.isValid ? coordinate : nil
            }
            guard route.count >= 2 else { return nil }

            func text(_ key: String) -> String? {
                guard let value = properties[key] as? String else { return nil }
                return value.allSatisfy(\.isWhitespace) ? nil : value
            }
            let lift = text("aerialway")
            guard let name = text("piste:name") ?? text("name") ?? lift.map({ "Lift (\($0))" }) else { return nil }
            let difficulty = text("piste:difficulty") ?? "unknown"
            return Piste(name: name, difficulty: difficulty.lowercased(), route: route, isLift: lift != nil)
        }
    }

    /// The run that is close to the middle of a descent and points the same way.
    public static func match(_ descent: [Coordinate], with pistes: [Piste]) -> Match? {
        guard let first = descent.first, let last = descent.last, descent.count >= 2 else { return nil }
        let middle = descent[descent.count / 2]
        let bearing = Geodesy.bearingDegrees(from: first, to: last)

        var best: Match?
        var bestScore = Double.infinity
        for piste in pistes where !piste.isLift {
            let distance = RouteNavigator.distanceMeters(from: middle, to: piste.route)
            guard distance <= 60, let top = piste.route.first, let bottom = piste.route.last else { continue }
            // Runs are not always drawn downhill
            let angle = Geodesy.angleBetween(bearing, Geodesy.bearingDegrees(from: top, to: bottom))
            let score = distance + min(angle, 180 - angle) * 0.4
            if score < bestScore {
                bestScore = score
                best = Match(name: piste.name, difficulty: piste.difficulty, distanceMeters: distance)
            }
        }
        return best
    }
}
