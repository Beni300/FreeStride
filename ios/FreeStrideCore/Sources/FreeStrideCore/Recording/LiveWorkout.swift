import Foundation

/// One GPS reading.
public struct Fix: Equatable, Codable, Sendable {
    public var coordinate: Coordinate
    public var timestampMillis: Int64
    public var accuracyMeters: Float?
    /// Above sea level.
    public var altitude: Double?
    public var speedMps: Float?
    public var bearingDegrees: Double?

    public init(
        coordinate: Coordinate, timestampMillis: Int64, accuracyMeters: Float?,
        altitude: Double? = nil, speedMps: Float? = nil, bearingDegrees: Double? = nil
    ) {
        self.coordinate = coordinate
        self.timestampMillis = timestampMillis
        self.accuracyMeters = accuracyMeters
        self.altitude = altitude
        self.speedMps = speedMps
        self.bearingDegrees = bearingDegrees
    }
}

public enum TrackingStatus: String, Codable, Sendable {
    case recording, paused, autoPaused, onLift
}

/// A workout while it is being recorded: turns GPS readings into points and live figures.
///
/// `now` is always a clock in milliseconds that never jumps, such as the system uptime. Time on a lift and
/// in pauses is not part of the elapsed time.
public struct LiveWorkout: Identifiable, Sendable {
    public static let maxAccuracyMeters: Float = 20

    /// Stays the same when the workout is saved, so that saving it twice cannot create a copy.
    public let id: UUID
    public let sport: SportType
    public let startTimeMillis: Int64
    public private(set) var status = TrackingStatus.recording
    public private(set) var points: [TrackPoint] = []

    public private(set) var distanceMeters = 0.0
    public private(set) var movingMillis: Int64 = 0
    /// Zero while standing, paused or on a lift.
    public private(set) var paceSecondsPerKm = 0.0
    public private(set) var maxSpeedMps = 0.0
    public private(set) var elevationGainMeters = 0.0
    public private(set) var elevationLossMeters = 0.0
    public private(set) var minElevationMeters: Double?
    public private(set) var maxElevationMeters: Double?

    // Winter sports only
    public private(set) var runsCount = 0
    public private(set) var downhillDistanceMeters = 0.0
    public private(set) var downhillMillis: Int64 = 0
    public private(set) var verticalDropMeters = 0.0

    public private(set) var currentCoordinate: Coordinate?
    public private(set) var currentAltitude: Double?
    public private(set) var currentAccuracyMeters: Float?

    private var finishedMillis: Int64 = 0
    private var runningSince: Int64?
    private var previousFix: Fix?
    private var lastSampleMillis: Int64?
    private var autoPause = AutoPauseController()
    private var liftDetector = SkiLiftDetector()
    private var elevationTracker = ElevationTracker()
    private var recentSpeeds: [Double] = []
    private var paceWindow: [(millis: Int64, meters: Double)] = []

    public init(id: UUID = UUID(), sport: SportType, startTimeMillis: Int64, now: Int64) {
        self.id = id
        self.sport = sport
        self.startTimeMillis = startTimeMillis
        runningSince = now
    }

    public func elapsedMillis(now: Int64) -> Int64 {
        finishedMillis + (runningSince.map { now - $0 } ?? 0)
    }

    public func averagePaceSecondsPerKm(now: Int64) -> Double {
        WorkoutMetrics.averagePace(millis: elapsedMillis(now: now), meters: distanceMeters)
    }

    public mutating func pause(now: Int64) {
        guard status != .paused else { return }
        stopClock(now: now)
        autoPause.pauseManually()
        previousFix = nil // the way between pausing and resuming does not count
        status = .paused
    }

    /// Resuming before the top of a lift continues the lift, not a downhill run.
    public mutating func resume(now: Int64) {
        guard status == .paused || status == .autoPaused else { return }
        autoPause.resumeManually()
        if liftDetector.isOnLift {
            status = .onLift
        } else {
            status = .recording
            runningSince = now
        }
    }

    /// Ignores readings that are too inaccurate or come faster than needed.
    public mutating func add(_ fix: Fix, isAutoPauseEnabled: Bool, now: Int64) {
        guard status != .paused else { return }
        currentAccuracyMeters = fix.accuracyMeters
        guard let accuracy = fix.accuracyMeters, (0...Self.maxAccuracyMeters).contains(accuracy),
              fix.coordinate.isValid, isDue(fix)
        else { return }
        lastSampleMillis = fix.timestampMillis

        let altitude = fix.altitude.flatMap { $0.isFinite ? $0 : nil }
        let meters = previousFix.map { Geodesy.ellipsoidalMeters(from: $0.coordinate, to: fix.coordinate) } ?? 0
        let millis = previousFix.map { fix.timestampMillis - $0.timestampMillis } ?? 0
        let speed = effectiveSpeedMps(
            reported: fix.speedMps, distanceMeters: meters, elapsedMillis: millis, sport: sport
        )

        if status != .onLift {
            switch autoPause.addSpeed(speed, sport: sport, isEnabled: isAutoPauseEnabled) {
            case .pause:
                stopClock(now: now)
                status = .autoPaused
            case .resume:
                resume(now: now)
            case .none:
                break
            }
            if status == .autoPaused {
                previousFix = fix
                showPosition(fix, altitude: altitude)
                return
            }
        }
        detectLift(fix, altitude: altitude, speed: speed, meters: meters, now: now)

        if previousFix != nil, meters > 100, millis < 2000 { return } // GPS jump
        showPosition(fix, altitude: altitude)
        // Too close: the distance counts with the next point
        if previousFix != nil, meters < 1.5, status != .onLift { return }
        previousFix = fix
        points.append(TrackPoint(
            coordinate: fix.coordinate, altitude: altitude ?? .nan, timestampMillis: fix.timestampMillis,
            speedMps: speed, accuracyMeters: accuracy, isLift: status == .onLift
        ))
        if status != .onLift {
            count(meters: meters, millis: millis, speed: speed, altitude: altitude, fix: fix)
        }
    }

    /// The workout as it gets saved. The user may correct the sport when saving.
    public func finished(title: String, sport: SportType, gearID: UUID? = nil, now: Int64) -> Workout {
        let altitudes = WorkoutMetrics.fillingUnknownAltitudes(points.map(\.altitude))
        let savedPoints = zip(points, altitudes).map { point, altitude in
            var point = point
            point.altitude = altitude
            return point
        }
        // The track includes lift rides, which must not count as climbing or descending
        let track = WorkoutMetrics.elevationSummary(altitudes) ?? ElevationSummary()
        let hasLift = points.contains(where: \.isLift)
        let trackMaxSpeed = WorkoutMetrics.filteredMaxSpeed(points.map { Double($0.speedMps) }, sport: sport)
        let duration = max(1000, elapsedMillis(now: now))

        let activity = Activity(
            id: id, title: title, sport: sport, startTimeMillis: startTimeMillis, durationMillis: duration,
            movingDurationMillis: movingMillis > 0 ? movingMillis : duration,
            distanceMeters: distanceMeters,
            averagePaceSecondsPerKm: WorkoutMetrics.averagePace(millis: duration, meters: distanceMeters),
            elevationGainMeters: hasLift ? elevationGainMeters : max(elevationGainMeters, track.gainMeters),
            elevationLossMeters: hasLift ? elevationLossMeters : max(elevationLossMeters, track.lossMeters),
            minElevationMeters: track.minMeters, maxElevationMeters: track.maxMeters,
            maxSpeedMps: max(maxSpeedMps, trackMaxSpeed),
            runsCount: runsCount, downhillDistanceMeters: downhillDistanceMeters,
            downhillDurationMillis: downhillMillis, verticalDropMeters: verticalDropMeters,
            maxDownhillSpeedMps: self.sport.isWinterSport ? maxSpeedMps : 0,
            encodedPolyline: Polyline.encode(points.map(\.coordinate)), gearID: gearID
        )
        return Workout(activity: activity, points: savedPoints)
    }

    /// Core Location has no update interval, but auto-pause and the lift detector count samples.
    /// So samples are taken every 2 s, and every 7 s while auto-paused or on a lift, as on Android.
    private func isDue(_ fix: Fix) -> Bool {
        guard let lastSampleMillis else { return true }
        let elapsed = fix.timestampMillis - lastSampleMillis
        let interval: Int64 = status == .recording ? 2000 : 7000
        let jitter: Int64 = 200
        return elapsed < 0 || elapsed >= interval - jitter
    }

    private mutating func stopClock(now: Int64) {
        finishedMillis = elapsedMillis(now: now)
        runningSince = nil
        paceSecondsPerKm = 0
    }

    private mutating func showPosition(_ fix: Fix, altitude: Double?) {
        currentCoordinate = fix.coordinate
        currentAltitude = altitude ?? currentAltitude
    }

    private mutating func detectLift(_ fix: Fix, altitude: Double?, speed: Float, meters: Double, now: Int64) {
        guard sport.isWinterSport, let altitude else { return }
        var bearing = fix.bearingDegrees
        if bearing == nil, let previousFix, meters >= 2 {
            bearing = Geodesy.bearingDegrees(from: previousFix.coordinate, to: fix.coordinate)
        }
        let sample = SkiLiftDetector.Sample(
            timestampMillis: fix.timestampMillis, speedMps: speed, altitudeMeters: altitude, bearingDegrees: bearing
        )
        switch liftDetector.add(sample) {
        case .enteredLift:
            stopClock(now: now)
            status = .onLift
        case .startedRun:
            elevationTracker = ElevationTracker() // the lift's climb is not the athlete's
            status = .recording
            runningSince = now
        case .none:
            break
        }
        runsCount = liftDetector.runsCount
    }

    private mutating func count(meters: Double, millis: Int64, speed: Float, altitude: Double?, fix: Fix) {
        distanceMeters += meters

        recentSpeeds.append(Double(speed))
        if recentSpeeds.count > 120 { recentSpeeds.removeFirst() }
        maxSpeedMps = max(maxSpeedMps, WorkoutMetrics.filteredMaxSpeed(recentSpeeds, sport: sport))

        let isMoving = millis > 0 && millis <= WorkoutMetrics.maxMovingGapMillis
            && Double(speed) >= WorkoutMetrics.minMovingSpeedMps
        let moved = isMoving ? millis : 0
        movingMillis += moved

        if let altitude {
            minElevationMeters = min(minElevationMeters ?? altitude, altitude)
            maxElevationMeters = max(maxElevationMeters ?? altitude, altitude)
        }
        let change = elevationTracker.add(altitude: altitude, distanceMeters: meters)
        elevationGainMeters += change.gainMeters
        elevationLossMeters += change.lossMeters
        if sport.isWinterSport {
            downhillDistanceMeters += change.downhillMeters
            downhillMillis += moved
            verticalDropMeters += change.lossMeters
        }

        paceWindow.append((fix.timestampMillis, distanceMeters))
        while paceWindow.count > 2, paceWindow[0].millis < fix.timestampMillis - 15_000 {
            paceWindow.removeFirst()
        }
        paceSecondsPerKm = rollingPace(reportedSpeed: fix.speedMps)
    }

    /// Over the last 15 seconds, or from the reported speed until there is enough movement.
    private func rollingPace(reportedSpeed: Float?) -> Double {
        let meters = distanceMeters - paceWindow[0].meters
        let seconds = Double((lastSampleMillis ?? 0) - paceWindow[0].millis) / 1000
        if meters >= 10, seconds >= 3, meters / seconds > 0.4 {
            return seconds / meters * 1000
        }
        if let reportedSpeed, reportedSpeed > 0.4 {
            return 1000 / Double(reportedSpeed)
        }
        return 0
    }
}
