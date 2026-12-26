import Foundation

/// The geometry of planned routes, with the numbers of Android's `RoutePlanning`.
public enum RoutePlanning {
    private static let maxProfileSamples = 400
    private static let sampleSpacingMeters = 20.0
    private static let smoothingMeters = 100.0
    /// Smaller rises are mostly buildings and trees in the terrain model, not climbing.
    private static let elevationHysteresisMeters = 5.0

    /// Without the gaps.
    public static func join(_ legs: [RouteLeg]) -> [Coordinate] {
        var route: [Coordinate] = []
        for leg in legs where !leg.kind.isGap {
            for point in leg.points where route.last != point { route.append(point) }
        }
        return route
    }

    /// The length without the gaps, which `join` would bridge.
    public static func meters(of legs: [RouteLeg]) -> Double {
        runs(of: legs) { !$0.isGap }.reduce(0) { $0 + meters($1) }
    }

    /// The lines of neighbouring legs whose kind is wanted.
    public static func runs(of legs: [RouteLeg], where isWanted: (LegKind) -> Bool) -> [[Coordinate]] {
        var runs: [[RouteLeg]] = []
        var isOpen = false
        for leg in legs {
            let continues = isWanted(leg.kind)
            if continues, isOpen {
                runs[runs.count - 1].append(leg)
            } else if continues {
                runs.append([leg])
            }
            isOpen = continues
        }
        return runs.map(join)
    }

    /// The order of several ways for someone who wants unpaved ground, best first: each percent of unpaved ground
    /// is worth a detour of two percent, or four percent of busy roads. The lists belong together by index.
    static func unpavedOrder(meters: [Double], unpavedMeters: [Double], busyMeters: [Double]) -> [Int] {
        guard let shortest = meters.min() else { return [] }
        let misses = meters.indices.map { index -> Double in
            let detour: Double = (meters[index] / shortest - 1) / 2
            let ground: Double = busyMeters[index] / 4 - unpavedMeters[index]
            return detour + ground / meters[index]
        }
        return misses.indices.sorted { misses[$0] != misses[$1] ? misses[$0] < misses[$1] : $0 < $1 }
    }

    public static func meters(_ route: [Coordinate]) -> Double {
        WorkoutMetrics.cumulativeMeters(route).last ?? 0
    }

    /// Linear interpolation of `values`, known at the ascending `positions`.
    static func interpolate(_ positions: [Double], _ values: [Double], at position: Double) -> Double {
        var (low, high) = (0, positions.count)
        while low < high {
            let middle = (low + high) / 2
            if positions[middle] < position { low = middle + 1 } else { high = middle }
        }
        if low == 0 { return values[0] }
        if low == positions.count { return values[low - 1] }
        let span = positions[low] - positions[low - 1]
        let share = span > 0 ? (position - positions[low - 1]) / span : 0
        return values[low - 1] + (values[low] - values[low - 1]) * share
    }

    private static func evenPositions(_ total: Double, _ count: Int) -> [Double] {
        (0..<count).map { total * Double($0) / Double(count - 1) }
    }

    private static func sampleCount(_ totalMeters: Double) -> Int {
        min(max(Int(totalMeters / sampleSpacingMeters), 2), maxProfileSamples)
    }

    /// Points spread evenly by distance, start and end included.
    static func sampleEvenly(_ route: [Coordinate]) -> [Coordinate] {
        guard route.count >= 2 else { return route }
        let along = WorkoutMetrics.cumulativeMeters(route)
        let latitudes = route.map(\.latitude)
        let longitudes = route.map(\.longitude)
        let total = along[along.count - 1]
        return evenPositions(total, sampleCount(total)).map { position in
            Coordinate(
                latitude: interpolate(along, latitudes, at: position),
                longitude: interpolate(along, longitudes, at: position)
            )
        }
    }

    /// Turns altitudes known at some points of the route into evenly spaced ones; empty if too few are known.
    public static func evenAltitudes(_ route: [Coordinate], _ altitudes: [Double?]) -> [Double] {
        let along = WorkoutMetrics.cumulativeMeters(route)
        var positions: [Double] = []
        var values: [Double] = []
        for (position, altitude) in zip(along, altitudes) {
            guard let altitude else { continue }
            positions.append(position)
            values.append(altitude)
        }
        guard values.count >= 2, let total = along.last else { return [] }
        return evenPositions(total, sampleCount(total)).map { interpolate(positions, values, at: $0) }
    }

    /// Altitude for each point of the route from evenly spaced `elevations`; nil when there are none.
    public static func altitudes(at route: [Coordinate], elevations: [Double]) -> [Double]? {
        guard elevations.count >= 2, route.count >= 2 else { return nil }
        let along = WorkoutMetrics.cumulativeMeters(route)
        let positions = evenPositions(along[along.count - 1], elevations.count)
        return along.map { interpolate(positions, elevations, at: $0) }
    }

    /// Averages evenly spaced terrain heights over about 100 m each way, which removes the bumps of buildings.
    static func smoothTerrain(_ heights: [Double], totalMeters: Double) -> [Double] {
        guard heights.count >= 3 else { return heights }
        let spacing = totalMeters / Double(heights.count - 1)
        let steps = (smoothingMeters / spacing + 0.5).rounded(.down)
        // Without a length every height is averaged with all others
        let reach = steps.isFinite ? max(1, Int(min(steps, Double(heights.count)))) : heights.count
        return heights.indices.map { index in
            let window = heights[max(0, index - reach)...min(heights.count - 1, index + reach)]
            return window.reduce(0, +) / Double(window.count)
        }
    }

    public static func climbing(_ elevations: [Double]) -> ElevationSummary {
        WorkoutMetrics.elevationSummary(elevations, hysteresisMeters: elevationHysteresisMeters) ?? ElevationSummary()
    }

    /// The place at `fraction` (0 to 1) of the way.
    public static func point(on route: [Coordinate], at fraction: Double) -> Coordinate? {
        guard route.count >= 2 else { return route.first }
        let along = WorkoutMetrics.cumulativeMeters(route)
        let position = along[along.count - 1] * min(max(fraction, 0), 1)
        return Coordinate(
            latitude: interpolate(along, route.map(\.latitude), at: position),
            longitude: interpolate(along, route.map(\.longitude), at: position)
        )
    }

    /// Height at `fraction` of the way along evenly spaced `elevations`, which must not be empty.
    public static func elevation(in elevations: [Double], at fraction: Double) -> Double {
        let last = elevations.count - 1
        let position = min(max(fraction, 0), 1) * Double(last)
        let index = min(Int(position), last)
        let next = min(index + 1, last)
        return elevations[index] + (elevations[next] - elevations[index]) * (position - Double(index))
    }

    /// Legs for new stops: a leg whose two ends did not change keeps its path, the rest come from `newLeg`.
    public static func relink(
        _ old: [Coordinate], _ legs: [RouteLeg], to new: [Coordinate], newLeg: (Coordinate, Coordinate) -> RouteLeg
    ) -> [RouteLeg] {
        var spare = zip(zip(old, old.dropFirst()), legs).map { (from: $0.0, to: $0.1, leg: $1) }
        return zip(new, new.dropFirst()).map { from, to in
            guard let index = spare.firstIndex(where: { $0.from == from && $0.to == to }) else {
                return newLeg(from, to)
            }
            return spare.remove(at: index).leg
        }
    }

    /// Where a new stop adds the least detour. Never inside an imported or drawn line, which it would replace.
    public static func insertIndex(_ waypoints: [Coordinate], _ legs: [RouteLeg], stop: Coordinate) -> Int {
        func detour(_ index: Int) -> Double {
            let (from, to) = (waypoints[index], waypoints[index + 1])
            return Geodesy.sphericalMeters(from: from, to: stop) + Geodesy.sphericalMeters(from: stop, to: to)
                - Geodesy.sphericalMeters(from: from, to: to)
        }
        let open = legs.indices.filter { legs[$0].kind != .fixed }
        return open.min { detour($0) < detour($1) }.map { $0 + 1 } ?? waypoints.count
    }

    /// Flat-ground time plus climbing time (Naismith's rule, with speeds per sport).
    public static func estimatedMillis(sport: SportType, distanceMeters: Double, gainMeters: Double) -> Int64 {
        let (flatKmh, climbMetersPerHour): (Double, Double) = switch sport {
        case .run: (10, 1000)
        case .ride: (20, 700)
        case .walk: (5, 600)
        default: (4, 600)
        }
        let hours: Double = distanceMeters / 1000 / flatKmh + gainMeters / climbMetersPerHour
        return Int64(hours * 3_600_000)
    }
}
