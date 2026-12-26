import Foundation

/// Tells how far someone is from a planned route, with separate limits for leaving and returning.
public struct RouteNavigator: Sendable {
    public struct Result: Equatable, Sendable {
        public var distanceMeters: Double
        public var isOffCourse: Bool
        public var shouldAlert: Bool

        public init(distanceMeters: Double = 0, isOffCourse: Bool = false, shouldAlert: Bool = false) {
            self.distanceMeters = distanceMeters
            self.isOffCourse = isOffCourse
            self.shouldAlert = shouldAlert
        }
    }

    private static let offCourseMeters = 40.0
    private static let backOnCourseMeters = 22.0
    private static let alertIntervalMillis: Int64 = 15_000

    private var isOffCourse = false
    private var lastAlertMillis: Int64?

    public init() {}

    public mutating func evaluate(_ position: Coordinate, route: [Coordinate], now: Int64) -> Result {
        guard route.count >= 2 else { return Result() }
        let distance = Self.distanceMeters(from: position, to: route)
        if isOffCourse {
            isOffCourse = distance >= Self.backOnCourseMeters
        } else {
            isOffCourse = distance > Self.offCourseMeters
        }
        let isAlertDue = lastAlertMillis.map { now - $0 >= Self.alertIntervalMillis } ?? true
        let shouldAlert = isOffCourse && isAlertDue
        if shouldAlert { lastAlertMillis = now }
        return Result(distanceMeters: distance, isOffCourse: isOffCourse, shouldAlert: shouldAlert)
    }

    /// Shortest distance to any part of the route; infinity for an empty route.
    static func distanceMeters(from position: Coordinate, to route: [Coordinate]) -> Double {
        zip(route, route.dropFirst())
            .map { distanceMeters(from: position, toSegmentFrom: $0, to: $1) }
            .min() ?? .infinity
    }

    /// On a flat map around the segment, which is exact enough for short distances.
    static func distanceMeters(
        from position: Coordinate, toSegmentFrom start: Coordinate, to end: Coordinate
    ) -> Double {
        let metersPerDegree = 111_320.0
        let middleLatitude = Geodesy.radians((start.latitude + end.latitude) / 2)
        let metersPerLongitude: Double = metersPerDegree * cos(middleLatitude)
        let x = (position.longitude - start.longitude) * metersPerLongitude
        let y = (position.latitude - start.latitude) * metersPerDegree
        let endX = (end.longitude - start.longitude) * metersPerLongitude
        let endY = (end.latitude - start.latitude) * metersPerDegree

        let lengthSquared: Double = endX * endX + endY * endY
        guard lengthSquared >= 1e-6 else { return hypot(x, y) }
        let along: Double = (x * endX + y * endY) / lengthSquared
        let nearest = min(max(along, 0), 1)
        return hypot(x - nearest * endX, y - nearest * endY)
    }
}
