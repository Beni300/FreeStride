import Foundation

/// The route of a flyover, as `flyover.html` expects it. The names of the properties are part of that page.
public struct Flyover: Codable, Equatable, Sendable {
    public struct Point: Codable, Equatable, Sendable {
        public var lat: Double
        public var lng: Double
        public var alt: Double
        public var spd: Double
        public var distM: Double
        public var tMs: Int64
    }

    public var points: [Point]
    public var layer: String
    public var isDark: Bool

    /// Nil without a route. Workouts without points use the stored route line.
    public init?(workout: Workout, layer: String, isDark: Bool) {
        var track = workout.points
        if track.count < 2 {
            track = Polyline.decode(workout.activity.encodedPolyline).enumerated().map { index, coordinate in
                TrackPoint(coordinate: coordinate, altitude: 0, timestampMillis: Int64(index) * 1000)
            }
        }
        guard track.count >= 2 else { return nil }
        // Measured before leaving out points, so that the distance stays exact
        let distances = WorkoutMetrics.cumulativeMeters(track.map(\.coordinate))
        points = zip(track, distances).map { point, distance in
            Point(
                lat: point.coordinate.latitude, lng: point.coordinate.longitude,
                alt: point.altitude.isFinite ? point.altitude : 0,
                spd: point.speedMps.isFinite ? max(0, Double(point.speedMps)) : 0,
                distM: distance, tMs: point.timestampMillis
            )
        }
        .evenlySampled(600)
        self.layer = layer
        self.isDark = isDark
    }
}
