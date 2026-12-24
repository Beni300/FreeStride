import Foundation

public struct ElevationChange: Equatable, Sendable {
    public var gainMeters = 0.0
    public var lossMeters = 0.0
    public var downhillMeters = 0.0
}

/// Turns noisy altitudes into confirmed climbs and drops.
/// Distance counts as downhill once a drop is confirmed, measured from the last point at or above the
/// previous level, so flat traverses and climbs never count.
public struct ElevationTracker: Sendable {
    private var anchor: Double?
    private var pendingMeters = 0.0

    public init() {}

    public mutating func add(altitude: Double?, distanceMeters: Double) -> ElevationChange {
        pendingMeters += distanceMeters
        var change = ElevationChange()
        guard let altitude else { return change }
        let difference = altitude - (anchor ?? altitude)
        if difference >= WorkoutMetrics.elevationHysteresisMeters {
            change.gainMeters = difference
        } else if difference <= -WorkoutMetrics.elevationHysteresisMeters {
            change.lossMeters = -difference
            change.downhillMeters = pendingMeters
        }
        if anchor == nil || abs(difference) >= WorkoutMetrics.elevationHysteresisMeters {
            anchor = altitude
        }
        if difference >= 0 || change.lossMeters > 0 {
            pendingMeters = 0
        }
        return change
    }
}
