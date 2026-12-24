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
