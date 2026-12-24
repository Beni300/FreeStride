import Foundation
import FreeStrideCore
import Observation
import os

/// The saved workouts, as the screens show them.
@MainActor
@Observable
final class WorkoutLibrary {
    /// Newest first. Nil until they are loaded.
    private(set) var activities: [Activity]?
    private(set) var hasFailed = false

    @ObservationIgnored private let store: any ActivityStore

    init(store: any ActivityStore) {
        self.store = store
    }

    /// Needed after a workout was saved.
    func reload() async {
        do {
            activities = try await store.activities()
            hasFailed = false
        } catch {
            hasFailed = true
            Logger().error("The workouts cannot be loaded: \(error.localizedDescription)")
        }
    }

    /// The workout with its track. Nil if it was deleted.
    func workout(id: UUID) async throws -> Workout? {
        try await store.workout(id: id)
    }

    func delete(id: UUID) async throws {
        try await store.delete(id: id)
        await reload()
    }
}
