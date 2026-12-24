import Foundation

/// The path of the flyover and of its camera, with the steps and numbers of `flyover.html` on Android.
public struct FlyoverPath: Sendable {
    public struct Sample: Equatable, Sendable {
        public var coordinate: Coordinate
        public var altitude: Double
        public var speedMps: Double
        public var distanceMeters: Double
        /// The direction of the route a few points ahead.
        public var bearing: Double
        /// The last point of the route that was passed.
        public var index: Int
    }

    /// Seconds from start to finish at normal speed.
    public static let duration = 28.0

    public let route: [Coordinate]
    private let points: [Flyover.Point]
    /// Without the small jumps of the GPS, which would shake the camera.
    private let cameraPoints: [Flyover.Point]
    private let totalMeters: Double

    /// Nil without a route.
    public init?(_ workout: Workout) {
        guard let points = Flyover(workout: workout, layer: "", isDark: true)?.points else { return nil }
        self.points = points
        cameraPoints = points.indices.map { index in
            let nearby = points[max(0, index - 3)...min(points.count - 1, index + 3)]
            var point = points[index]
            point.lat = nearby.reduce(0) { $0 + $1.lat } / Double(nearby.count)
            point.lng = nearby.reduce(0) { $0 + $1.lng } / Double(nearby.count)
            return point
        }
        route = points.map { Coordinate(latitude: $0.lat, longitude: $0.lng) }
        totalMeters = max(points[points.count - 1].distM, 1)
    }

    /// `progress` runs from 0 to 1.
    public func sample(at progress: Double) -> Sample {
        Self.sample(points, atMeters: min(max(progress, 0), 1) * totalMeters)
    }

    /// Behind the runner, looking ahead.
    public func followingCamera(at progress: Double) -> FlyoverCamera {
        let target = Self.sample(cameraPoints, atMeters: min(max(progress, 0), 1) * totalMeters)
        let zoom = totalMeters > 15_000 ? 14.2 : totalMeters > 4000 ? 14.9 : 15.6
        return FlyoverCamera(center: target.coordinate, bearing: target.bearing, zoom: zoom)
    }

    /// Shows the whole route from any direction on a screen whose shorter side has `points`.
    public func orbitingCamera(bearing: Double, points: Double) -> FlyoverCamera {
        let longitudes = route.map(\.longitude)
        let heights = route.map { Self.mercatorHeight($0.latitude) }
        let (west, east) = (longitudes.min() ?? 0, longitudes.max() ?? 0)
        let (south, north) = (heights.min() ?? 0, heights.max() ?? 0)
        let center = Coordinate(
            latitude: atan(sinh((south + north) / 2)) * 180 / .pi, longitude: (west + east) / 2
        )
        // As parts of the width of the world, which is 512 points at zoom 0
        let width = (east - west) / 360
        let height = (north - south) / (2 * .pi)
        let diagonal = max((width * width + height * height).squareRoot(), 1e-7)
        let zoom = log2(0.8 * points / (512 * diagonal))
        return FlyoverCamera(center: center, bearing: bearing, zoom: min(max(zoom, 1), 16.5))
    }

    private static func mercatorHeight(_ latitude: Double) -> Double {
        asinh(tan(latitude * .pi / 180))
    }

    private static func sample(_ points: [Flyover.Point], atMeters meters: Double) -> Sample {
        let next = points.dropFirst().firstIndex { $0.distM >= meters } ?? points.count - 1
        let start = points[next - 1]
        let end = points[next]
        let part = min(max((meters - start.distM) / max(end.distM - start.distM, 0.0001), 0), 1)
        func between(_ value: KeyPath<Flyover.Point, Double>) -> Double {
            start[keyPath: value] + (end[keyPath: value] - start[keyPath: value]) * part
        }
        let ahead = points[min(next + 4, points.count - 1)]
        return Sample(
            coordinate: Coordinate(latitude: between(\.lat), longitude: between(\.lng)),
            altitude: between(\.alt), speedMps: between(\.spd), distanceMeters: meters,
            bearing: Geodesy.bearingDegrees(
                from: Coordinate(latitude: start.lat, longitude: start.lng),
                to: Coordinate(latitude: ahead.lat, longitude: ahead.lng)
            ),
            index: next - 1
        )
    }
}

public struct FlyoverCamera: Equatable, Sendable {
    public var center: Coordinate
    /// 0..<360 degrees
    public var bearing: Double
    public var zoom: Double

    /// Glides towards the target, equally fast at every frame rate.
    public mutating func move(toward target: FlyoverCamera, seconds: Double) {
        let part = 1 - exp(-6.5 * seconds)
        center.latitude += (target.center.latitude - center.latitude) * part
        center.longitude += (target.center.longitude - center.longitude) * part
        zoom += (target.zoom - zoom) * part
        // The shorter way round
        let turn = (target.bearing - bearing + 540).truncatingRemainder(dividingBy: 360) - 180
        bearing = (bearing + turn * part * 0.85 + 360).truncatingRemainder(dividingBy: 360)
    }
}
