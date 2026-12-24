import Foundation
import FreeStrideCore
@testable import FreeStride

/// Sends only the readings that a test hands to `onFixes`.
@MainActor
final class FakeLocationSource: LocationSource {
    var onFixes: ([Fix]) -> Void = { _ in }
    var canRecord = true
    var isRunning = false
    func start() { isRunning = true }
    func stop() { isRunning = false }
}

/// Holds nothing and saves nothing.
actor FullDisk: ActivityStore {
    struct Full: Error {}
    func activities() -> [Activity] { [] }
    func workout(id: UUID) -> Workout? { nil }
    func save(_ workout: Workout) throws { throw Full() }
    func delete(id: UUID) {}
    func importNew(_ workouts: [Workout]) -> Int { 0 }
}

/// Newest first, as they are handed in.
actor MemoryStore: ActivityStore {
    struct Broken: Error {}
    private var workouts: [Workout]
    private var isBroken = false

    init(_ workouts: [Workout]) {
        self.workouts = workouts
    }

    func breakDown() { isBroken = true }

    func activities() throws -> [Activity] {
        if isBroken { throw Broken() }
        return workouts.map(\.activity)
    }

    func workout(id: UUID) -> Workout? { workouts.first { $0.activity.id == id } }
    func save(_ workout: Workout) { workouts.insert(workout, at: 0) }
    func delete(id: UUID) { workouts.removeAll { $0.activity.id == id } }
    func importNew(_ workouts: [Workout]) -> Int { 0 }
}

extension Workout {
    /// 2 km around the Île de la Cité in Paris, an hour ago.
    static let sampleRun: Workout = {
        let start = Int64(Date.now.timeIntervalSince1970 * 1000) - 3_600_000
        let points = (0...180).map { (step: Int) -> TrackPoint in
            let angle: Double = Double(step) * Double.pi / 90
            let latitude: Double = 48.8555 + 0.0025 * sin(angle)
            let longitude: Double = 2.3470 + 0.0055 * cos(angle)
            let altitude: Double = 40 + 8 * sin(angle * 3)
            return TrackPoint(
                coordinate: Coordinate(latitude: latitude, longitude: longitude),
                altitude: altitude, timestampMillis: start + Int64(step) * 4000, speedMps: 3.5
            )
        }
        return Workout(
            activity: Activity(
                title: "Morning Run", sport: .run, startTimeMillis: start, durationMillis: 760_000,
                movingDurationMillis: 720_000, distanceMeters: 2180, averagePaceSecondsPerKm: 330,
                elevationGainMeters: 48, elevationLossMeters: 48, minElevationMeters: 32, maxElevationMeters: 48,
                maxSpeedMps: 4.2, encodedPolyline: Polyline.encode(points.map(\.coordinate))
            ),
            points: points
        )
    }()

    /// Up with a lift and down again near Zermatt, three weeks ago.
    static let sampleSkiDay: Workout = {
        let start = Int64(Date.now.timeIntervalSince1970 * 1000) - 21 * 86_400_000
        let points = (0...120).map { (step: Int) -> TrackPoint in
            let height: Double = 1 - abs(Double(step) - 60) / 60
            let turn: Double = step > 60 ? 0.0040 * sin(height * 9) : 0
            let altitude: Double = 2200 + 600 * height
            return TrackPoint(
                coordinate: Coordinate(latitude: 45.9850 - 0.0200 * height, longitude: 7.7200 + turn),
                altitude: altitude, timestampMillis: start + Int64(step) * 10_000, speedMps: 9,
                isLift: step < 60
            )
        }
        return Workout(
            activity: Activity(
                title: "Afternoon Ski", sport: .ski, startTimeMillis: start, durationMillis: 1_200_000,
                movingDurationMillis: 600_000, distanceMeters: 3400, averagePaceSecondsPerKm: 176,
                elevationLossMeters: 600, minElevationMeters: 2200, maxElevationMeters: 2800, maxSpeedMps: 16,
                runsCount: 1, downhillDistanceMeters: 3400, downhillDurationMillis: 600_000,
                verticalDropMeters: 600, maxDownhillSpeedMps: 16,
                encodedPolyline: Polyline.encode(points.map(\.coordinate))
            ),
            points: points
        )
    }()
}
