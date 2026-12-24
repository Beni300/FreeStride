import Foundation
import FreeStrideCore
import SwiftData

/// All access to saved workouts.
protocol ActivityStore: Sendable {
    /// Newest first.
    func activities() async throws -> [Activity]
    func workout(id: UUID) async throws -> Workout?
    func save(_ workout: Workout) async throws
    func delete(id: UUID) async throws
    /// Adds the workouts that are not stored yet, or none if anything fails. Returns how many were added.
    func importNew(_ workouts: [Workout]) async throws -> Int
}

@ModelActor
actor SwiftDataActivityStore: ActivityStore {
    struct EmptyWorkout: Error {}

    // shortcut: also loads tracks, set `propertiesToFetch` when the list is slow with hundreds of workouts
    func activities() throws -> [Activity] {
        let newestFirst = SortDescriptor(\ActivityRecord.startTimeMillis, order: .reverse)
        return try modelContext.fetch(FetchDescriptor<ActivityRecord>(sortBy: [newestFirst])).map(\.activity)
    }

    func workout(id: UUID) throws -> Workout? {
        try find(id)?.workout()
    }

    func save(_ workout: Workout) throws {
        try insert([workout])
    }

    func delete(id: UUID) throws {
        guard let record = try find(id) else { return }
        modelContext.delete(record)
        try commit()
    }

    func importNew(_ workouts: [Workout]) throws -> Int {
        var new: [Workout] = []
        for workout in workouts {
            guard let first = workout.points.first else { throw EmptyWorkout() }
            // A backup can also list the same workout twice
            let isKnown = try new.contains { $0.contains(first) } || isStored(first)
            if !isKnown { new.append(workout) }
        }
        try insert(new)
        return new.count
    }

    private func find(_ id: UUID) throws -> ActivityRecord? {
        try modelContext.fetch(FetchDescriptor<ActivityRecord>(predicate: #Predicate { $0.uuid == id })).first
    }

    /// Only workouts that started within a week are compared, because their tracks have to be read.
    private func isStored(_ point: TrackPoint) throws -> Bool {
        let week: Int64 = 604_800_000
        let earliest = point.timestampMillis - week
        let latest = point.timestampMillis + week
        let nearby = FetchDescriptor<ActivityRecord>(
            predicate: #Predicate { $0.startTimeMillis >= earliest && $0.startTimeMillis <= latest }
        )
        return try modelContext.fetch(nearby).contains { try $0.workout().contains(point) }
    }

    private func insert(_ workouts: [Workout]) throws {
        for workout in workouts {
            modelContext.insert(ActivityRecord(workout))
        }
        try commit()
    }

    private func commit() throws {
        do {
            try modelContext.save()
        } catch {
            modelContext.rollback()
            throw error
        }
    }
}
