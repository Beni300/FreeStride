import Foundation

public enum LiftEvent: Sendable {
    case none
    case enteredLift
    /// Left the lift and started the next downhill run.
    case startedRun
}

/// Recognises ski lifts by a steady climb at a steady speed in a steady direction, and counts downhill runs.
public struct SkiLiftDetector: Sendable {
    public struct Sample: Sendable {
        public var timestampMillis: Int64
        public var speedMps: Float
        public var altitudeMeters: Double
        public var bearingDegrees: Double?

        public init(timestampMillis: Int64, speedMps: Float, altitudeMeters: Double, bearingDegrees: Double?) {
            self.timestampMillis = timestampMillis
            self.speedMps = speedMps
            self.altitudeMeters = altitudeMeters
            self.bearingDegrees = bearingDegrees
        }
    }

    private static let windowMillis: Int64 = 20_000
    private static let minWindowSpanMillis: Int64 = 10_000
    private static let minSamples = 4
    private static let minAscentMeters = 6.0
    private static let minDescentMeters = 5.0
    private static let minDescentSpeedMps: Float = 1.5
    private static let liftSpeedMps = 1.8...8.5
    private static let maxSpeedDeviationMps = 1.8
    private static let maxBearingDifference = 35.0

    public private(set) var isOnLift = false
    public private(set) var runsCount = 0
    /// Highest point of the current lift ride; minus infinity otherwise.
    public private(set) var peakLiftAltitude = -Double.infinity
    private var highestBeforeFirstRun = -Double.infinity
    /// Emptied at every change, so that old climbing samples cannot trigger the next lift.
    private var window: [Sample] = []

    public init() {}

    public mutating func add(_ sample: Sample) -> LiftEvent {
        guard sample.altitudeMeters.isFinite, sample.speedMps.isFinite else { return .none }
        if let last = window.last, sample.timestampMillis < last.timestampMillis {
            window.removeAll() // the clock was set back
        }
        window.append(sample)
        window.removeAll { $0.timestampMillis < sample.timestampMillis - Self.windowMillis }

        if isOnLift {
            return leaveLift(with: sample)
        }
        countFirstRun(with: sample)
        guard isLiftRide else { return .none }
        isOnLift = true
        peakLiftAltitude = window.map(\.altitudeMeters).max() ?? sample.altitudeMeters
        window.removeAll()
        return .enteredLift
    }

    private mutating func leaveLift(with sample: Sample) -> LiftEvent {
        peakLiftAltitude = max(peakLiftAltitude, sample.altitudeMeters)
        let windowDrop = window[0].altitudeMeters - sample.altitudeMeters
        let drop = max(peakLiftAltitude - sample.altitudeMeters, windowDrop)
        guard drop >= Self.minDescentMeters, sample.speedMps >= Self.minDescentSpeedMps else { return .none }
        isOnLift = false
        runsCount += 1
        peakLiftAltitude = -Double.infinity
        window.removeAll()
        return .startedRun
    }

    /// Someone who starts at the top skis the first run without a lift.
    private mutating func countFirstRun(with sample: Sample) {
        guard runsCount == 0 else { return }
        highestBeforeFirstRun = max(highestBeforeFirstRun, sample.altitudeMeters)
        if highestBeforeFirstRun - sample.altitudeMeters >= Self.minDescentMeters,
           sample.speedMps >= Self.minDescentSpeedMps {
            runsCount = 1
        }
    }

    private var isLiftRide: Bool {
        guard window.count >= Self.minSamples, let first = window.first, let last = window.last,
              last.timestampMillis - first.timestampMillis >= Self.minWindowSpanMillis,
              last.altitudeMeters - first.altitudeMeters >= Self.minAscentMeters
        else { return false }

        let speeds = window.map { Double($0.speedMps) }
        let average = speeds.reduce(0, +) / Double(speeds.count)
        guard Self.liftSpeedMps.contains(average) else { return false }
        let squares = speeds.map { ($0 - average) * ($0 - average) }
        let variance = squares.reduce(0, +) / Double(speeds.count)
        guard variance.squareRoot() <= Self.maxSpeedDeviationMps else { return false }

        let bearings = window.compactMap(\.bearingDegrees)
        guard let direction = bearings.first else { return true }
        return bearings.allSatisfy { Geodesy.angleBetween(direction, $0) <= Self.maxBearingDifference }
    }
}
