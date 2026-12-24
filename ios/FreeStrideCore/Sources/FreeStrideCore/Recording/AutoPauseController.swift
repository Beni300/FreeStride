import Foundation

public enum AutoPauseTransition: Sendable {
    case none, pause, resume
}

/// Pauses after three slow readings in a row and resumes after two fast ones.
/// A manual pause always wins until the user resumes.
public struct AutoPauseController: Sendable {
    public private(set) var isAutoPaused = false
    public private(set) var isManuallyPaused = false
    private var slowCount = 0
    private var fastCount = 0

    public init() {}

    public mutating func pauseManually() {
        self = AutoPauseController()
        isManuallyPaused = true
    }

    public mutating func resumeManually() {
        self = AutoPauseController()
    }

    /// Switching auto-pause off while auto-paused resumes, so that the workout is not stuck.
    public mutating func addSpeed(_ speedMps: Float, sport: SportType, isEnabled: Bool) -> AutoPauseTransition {
        guard !isManuallyPaused else { return .none }
        guard isEnabled else {
            let wasAutoPaused = isAutoPaused
            self = AutoPauseController()
            return wasAutoPaused ? .resume : .none
        }

        if speedMps < Self.movingThresholdMps(sport) {
            fastCount = 0
            slowCount += 1
            guard !isAutoPaused, slowCount >= 3 else { return .none }
            isAutoPaused = true
            return .pause
        }
        slowCount = 0
        fastCount += 1
        guard isAutoPaused, fastCount >= 2 else { return .none }
        isAutoPaused = false
        return .resume
    }

    static func movingThresholdMps(_ sport: SportType) -> Float {
        switch sport {
        case .walk, .hike: 0.55
        case .run: 0.9
        case .ride: 1.5
        case .ski, .snowboard: 1.2
        }
    }
}

/// The reported speed, or the speed derived from the distance when the GPS reports none.
/// Never above what is plausible for the sport.
public func effectiveSpeedMps(
    reported: Float?, distanceMeters: Double, elapsedMillis: Int64, sport: SportType
) -> Float {
    let cap = Float(sport.maxPlausibleSpeedMps)
    let known = reported.flatMap { $0.isFinite && $0 >= 0 ? $0 : nil }
    if let known, known > 0.25 {
        return min(known, cap)
    }
    if (250...30_000).contains(elapsedMillis), distanceMeters >= 2 {
        let derived = min(Float(distanceMeters / (Double(elapsedMillis) / 1000)), cap)
        if derived > 0.25 { return derived }
    }
    return known ?? 0
}
