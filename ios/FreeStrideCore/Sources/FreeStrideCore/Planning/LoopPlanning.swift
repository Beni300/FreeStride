import Foundation

/// The routing server has no round trips, so loops are routed through points on a circle that touches the start.
/// All numbers are those of Android's `LoopPlanning`, which were tried on real loops.
public enum LoopPlanning {
    public static let loopCount = 6
    public static let minDistanceMeters = 1000.0
    /// Real paths are about this much longer than the circle they follow.
    static let typicalDetour = 1.3
    public static let distanceTolerance = 0.15

    /// Spread out from the first loop on, so the first few already differ.
    private static let headings = [0, 120, 240, 60, 180, 300, 30, 150, 270, 90, 210, 330]
    private static let viaPoints = 4
    private static let earthRadiusMeters = 6_371_000.0
    /// Terrain promises more climb than paths take. Only for the first loop, later ones use what was measured.
    private static let typicalClimbShare = 0.7
    private static let maxRepeatedShare = 0.3
    /// A way that comes back to one of its points within this length only turned around.
    private static let maxTurnMeters = 400.0

    /// The longest loops tried on the server.
    public static func maxDistanceMeters(for sport: SportType) -> Double {
        sport == .ride ? 120_000 : 60_000
    }

    /// `count` points on a circle whose centre lies at `heading` from the start; begins and ends there.
    static func circle(from start: Coordinate, heading: Int, meters: Double, count: Int = viaPoints) -> [Coordinate] {
        let radius = meters / (2 * .pi)
        let center = destination(from: start, bearing: Double(heading), meters: radius)
        let vias = (1...count).map { index in
            let bearing: Double = Double(heading) + 180 + 360 * Double(index) / Double(count + 1)
            return destination(from: center, bearing: bearing, meters: radius)
        }
        return [start] + vias + [start]
    }

    private static func destination(from start: Coordinate, bearing: Double, meters: Double) -> Coordinate {
        let angle = meters / earthRadiusMeters
        let latitude = Geodesy.radians(start.latitude)
        let course = Geodesy.radians(bearing)
        let sine: Double = sin(latitude) * cos(angle) + cos(latitude) * sin(angle) * cos(course)
        let newLatitude = asin(sine)
        let east: Double = sin(course) * sin(angle) * cos(latitude)
        let north: Double = cos(angle) - sin(latitude) * sin(newLatitude)
        let longitude: Double = start.longitude + atan2(east, north) * 180 / .pi
        return Coordinate(
            latitude: newLatitude * 180 / .pi,
            longitude: (longitude + 540).truncatingRemainder(dividingBy: 360) - 180
        )
    }

    /// A rough climb for each heading needs only the terrain; see `nextHeading`.
    public static func forecastCircles(from start: Coordinate, meters: Double) -> [(heading: Int, route: [Coordinate])] {
        headings.map { ($0, circle(from: start, heading: $0, meters: meters / typicalDetour, count: 23)) }
    }

    /// The heading to try next. With a climb target that is the one whose forecast, corrected by the climbs
    /// `measured` so far, comes closest to it. Nil when all were tried.
    public static func nextHeading(
        tried: Set<Int>, targetClimb: Double?, forecast: [Int: Double]?, measured: [Int: Double]
    ) -> Int? {
        let left = headings.filter { !tried.contains($0) }
        guard let targetClimb, let forecast else { return left.first }
        let promised = measured.keys.reduce(0) { $0 + (forecast[$1] ?? 0) }
        let share = promised > 0 ? measured.values.reduce(0, +) / promised : typicalClimbShare
        func miss(_ heading: Int) -> Double { abs((forecast[heading] ?? 0) * share - targetClimb) }
        return left.min { miss($0) < miss($1) }
    }

    /// Cuts off dead ends: ways to a via point and back, with or without a small turn at their end. The server
    /// never turns at the via itself, so the turn usually lies a little beyond it. A via on a dead end moves to
    /// its beginning.
    static func trimSpurs(_ legs: [RouteLeg]) -> [RouteLeg] {
        var path: [Coordinate] = []
        var along: [Double] = [] // meters from the start, for each point of the path
        var legEnds: [Int] = []
        for leg in legs {
            for point in leg.points {
                var length = 0.0
                if let last = path.last, let position = along.last {
                    length = position + Geodesy.sphericalMeters(from: last, to: point)
                }
                // Three points back at any distance: a via lies between the points of the way, but only on the way in
                var before: Int?
                for index in path.indices.reversed() {
                    guard index >= path.count - 3 || length - along[index] <= maxTurnMeters else { break }
                    if path[index] == point {
                        before = index
                        break
                    }
                }
                if let before {
                    path.removeSubrange((before + 1)...)
                    along.removeSubrange((before + 1)...)
                    legEnds = legEnds.map { min($0, before) }
                } else {
                    path.append(point)
                    along.append(length)
                }
            }
            legEnds.append(path.count - 1)
        }
        return zip([0] + legEnds, legEnds).filter { $0 < $1 }.map { RouteLeg(Array(path[$0...$1]), .snapped) }
    }

    /// Share of the way that leads along a stretch used before or again later, in either direction.
    static func repeatedShare(_ route: [Coordinate]) -> Double {
        let along = WorkoutMetrics.cumulativeMeters(route)
        guard let total = along.last, total > 0 else { return 0 }
        let stretches = zip(route, route.dropFirst()).map { Set([$0, $1]) }
        var uses: [Set<Coordinate>: Int] = [:]
        for stretch in stretches { uses[stretch, default: 0] += 1 }
        var repeated = 0.0
        for (index, stretch) in stretches.enumerated() where uses[stretch, default: 0] > 1 {
            repeated += along[index + 1] - along[index]
        }
        return repeated / total
    }

    /// Best match first. Loops far off the distance, or mostly there and back, come last whatever else they offer.
    public static func rank(
        _ loops: [RouteAlternative], target: LoopTarget, surface: SurfacePreference
    ) -> [RouteAlternative] {
        struct Rated {
            let index: Int
            let isPoor: Bool
            let miss: Double
        }
        let rated = loops.enumerated().map { index, loop -> Rated in
            let distanceMiss = abs(loop.distanceMeters / target.distanceMeters - 1)
            let repeated = repeatedShare(loop.points)
            var miss: Double = (distanceMiss + repeated) / 2
            if let wanted = target.climbMeters {
                miss += loop.climb.map { abs($0.gainMeters - wanted) / max(wanted, 50) } ?? 1
            }
            if let type = surface.type {
                miss += 1 - (loop.mix?.meters[type] ?? 0) / loop.distanceMeters
            }
            let isPoor = distanceMiss > distanceTolerance || repeated > maxRepeatedShare
            return Rated(index: index, isPoor: isPoor, miss: miss)
        }
        return rated.sorted { a, b in
            if a.isPoor != b.isPoor { return b.isPoor }
            return a.miss != b.miss ? a.miss < b.miss : a.index < b.index
        }
        .map { loops[$0.index] }
    }
}
