import Foundation

public struct ElevationSummary: Equatable, Sendable {
    public var gainMeters = 0.0
    public var lossMeters = 0.0
    public var minMeters = 0.0
    public var maxMeters = 0.0
}

public enum WorkoutMetrics {
    /// Smaller altitude changes are noise.
    public static let elevationHysteresisMeters = 2.0
    public static let minMovingSpeedMps = 0.5
    /// Longer gaps between two points are pauses.
    public static let maxMovingGapMillis: Int64 = 15_000

    /// Replaces unknown altitudes with the nearest earlier one, or the first known one.
    public static func fillingUnknownAltitudes(_ altitudes: [Double]) -> [Double] {
        var last = altitudes.first(where: \.isFinite) ?? 0
        return altitudes.map { altitude in
            if altitude.isFinite { last = altitude }
            return last
        }
    }

    /// Nil without usable altitudes. Only zeros mean that the device had no altitude.
    public static func elevationSummary(
        _ altitudes: [Double], hysteresisMeters: Double = elevationHysteresisMeters
    ) -> ElevationSummary? {
        let known = altitudes.filter(\.isFinite)
        guard let first = known.first, known.contains(where: { $0 != 0 }) else { return nil }
        var summary = ElevationSummary(minMeters: first, maxMeters: first)
        var anchor = first
        for altitude in known {
            summary.minMeters = min(summary.minMeters, altitude)
            summary.maxMeters = max(summary.maxMeters, altitude)
            let change = altitude - anchor
            if change >= hysteresisMeters {
                summary.gainMeters += change
                anchor = altitude
            } else if change <= -hysteresisMeters {
                summary.lossMeters -= change
                anchor = altitude
            }
        }
        return summary
    }

    /// Highest median of three neighbours, so that single GPS spikes do not count.
    public static func filteredMaxSpeed(_ speedsMps: [Double], sport: SportType) -> Double {
        let plausible = speedsMps.filter { $0 >= 0 && $0 <= sport.maxPlausibleSpeedMps }
        guard plausible.count >= 3 else { return plausible.max() ?? 0 }
        var highest = 0.0
        for index in 1..<(plausible.count - 1) {
            let median = plausible[(index - 1)...(index + 1)].sorted()[1]
            highest = max(highest, median)
        }
        return highest
    }

    /// `segmentMeters[i]` is the distance between the points `i` and `i + 1`.
    public static func movingTimeMillis(timestamps: [Int64], segmentMeters: [Double]) -> Int64 {
        var moving: Int64 = 0
        for (index, meters) in segmentMeters.enumerated() where index + 1 < timestamps.count {
            let elapsed = timestamps[index + 1] - timestamps[index]
            guard elapsed > 0, elapsed <= maxMovingGapMillis else { continue }
            if meters / (Double(elapsed) / 1000) >= minMovingSpeedMps {
                moving += elapsed
            }
        }
        return moving
    }

    /// Distance from the start to every point.
    public static func cumulativeMeters(_ route: [Coordinate]) -> [Double] {
        var total = 0.0
        return route.indices.map { index in
            if index > 0 {
                total += Geodesy.sphericalMeters(from: route[index - 1], to: route[index])
            }
            return total
        }
    }

    /// Zero below 10 m, where a pace means nothing.
    public static func averagePace(millis: Int64, meters: Double) -> Double {
        meters >= 10 ? Double(millis) / meters : 0
    }
}
