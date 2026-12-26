import FreeStrideCore
import SwiftData
import XCTest
@testable import FreeStride

/// The cases of Android's `BackupRestoreTest`, in a store that exists only in memory.
final class ActivityStoreTests: XCTestCase {
    private let start: Int64 = 1_766_000_000_123

    private func makeStore() throws -> any ActivityStore {
        SwiftDataActivityStore(modelContainer: try ModelContainer.freeStride(inMemory: true))
    }

    private func makeWorkout(longitude: Double = 2.3522, startTimeMillis: Int64? = nil) -> Workout {
        let start = startTimeMillis ?? self.start
        let points = (0..<20).map { index in
            TrackPoint(
                coordinate: Coordinate(latitude: 48.85661234567 + Double(index) * 0.001, longitude: longitude),
                altitude: 35, timestampMillis: start + 1500 + Int64(index) * 30_000,
                speedMps: 3, accuracyMeters: 5, isLift: index == 7
            )
        }
        let activity = Activity(
            title: "Run", sport: .run, startTimeMillis: start, durationMillis: 600_000,
            movingDurationMillis: 1, distanceMeters: 2, averagePaceSecondsPerKm: 3,
            elevationGainMeters: 4, elevationLossMeters: 5, minElevationMeters: 6, maxElevationMeters: 7,
            maxSpeedMps: 8, runsCount: 9, downhillDistanceMeters: 10, downhillDurationMillis: 11,
            verticalDropMeters: 12, maxDownhillSpeedMps: 13,
            encodedPolyline: Polyline.encode(points.map(\.coordinate)), gearID: UUID(), pisteSummary: "Blue Valley"
        )
        return Workout(activity: activity, points: points)
    }

    private func exportAndRead(_ workout: Workout, zones: [PrivacyZone] = []) throws -> [Workout] {
        let xml = GpxWriter.write([PrivacyZone.clipForExport(workout, zones: zones)], now: 0)
        return try GpxReader.read(Data(xml.utf8), now: 0)
    }

    /// As written by the first version of the app, which had no planned routes.
    func testAnOlderStoreKeepsItsWorkoutsAndTakesRoutes() async throws {
        let folder = FileManager.default.temporaryDirectory.appending(path: UUID().uuidString)
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        addTeardownBlock { try? FileManager.default.removeItem(at: folder) }
        let url = folder.appending(path: "old.store")
        let workout = makeWorkout()
        do {
            let schema = Schema(versionedSchema: SchemaV1.self)
            let old = try ModelContainer(
                for: schema, configurations: [ModelConfiguration(schema: schema, url: url, cloudKitDatabase: .none)]
            )
            try await SwiftDataActivityStore(modelContainer: old).save(workout)
        }
        let container = try ModelContainer.freeStride(url: url)
        let kept = try await SwiftDataActivityStore(modelContainer: container).workout(id: workout.activity.id)
        XCTAssertEqual(kept, workout)

        let routes = SwiftDataRouteStore(modelContainer: container)
        var route = PlannedRoute(
            name: "Lake", sport: .hike, waypoints: "w", legs: "l", elevations: "", distanceMeters: 1,
            elevationGainMeters: 2, createdAtMillis: 3
        )
        try await routes.save(route)
        route.name = "Lake and back"
        route.settings = "{}"
        try await routes.save(route)
        let newer = PlannedRoute(
            name: "New", sport: .run, waypoints: "", legs: "", elevations: "", distanceMeters: 0,
            elevationGainMeters: 0, createdAtMillis: 4
        )
        try await routes.save(newer)
        var stored = try await routes.routes()
        XCTAssertEqual(stored, [newer, route])
        try await routes.delete(id: newer.id)
        stored = try await routes.routes()
        XCTAssertEqual(stored, [route])
    }

    func testSavedWorkoutComesBackUnchanged() async throws {
        let store = try makeStore()
        let older = makeWorkout()
        let newer = makeWorkout(startTimeMillis: start + 86_400_000)
        try await store.save(older)
        try await store.save(newer)
        try await store.save(older) // saving again replaces it

        let restored = try await store.workout(id: older.activity.id)
        XCTAssertEqual(restored, older)
        let list = try await store.activities()
        XCTAssertEqual(list, [newer.activity, older.activity], "newest first")

        try await store.delete(id: older.activity.id)
        let deleted = try await store.workout(id: older.activity.id)
        XCTAssertNil(deleted)
        let remaining = try await store.activities()
        XCTAssertEqual(remaining, [newer.activity])
    }

    func testWorkoutsSurviveARestart() async throws {
        let container = try ModelContainer.freeStride(inMemory: true)
        let workout = makeWorkout()
        try await SwiftDataActivityStore(modelContainer: container).save(workout)
        // A new store has a new context, so it sees only what was really saved
        let restored = try await SwiftDataActivityStore(modelContainer: container).workout(id: workout.activity.id)
        XCTAssertEqual(restored, workout)
    }

    func testRestoringABackupTwiceAddsNothingEvenWhenItsStartWasClipped() async throws {
        let store = try makeStore()
        let workout = makeWorkout()
        try await store.save(workout)
        let center = Coordinate(latitude: 48.8566, longitude: 2.3522)
        let home = PrivacyZone(name: "Home", center: center, radiusMeters: 250)
        let cases: [(zones: [PrivacyZone], count: Int)] = [([], 20), ([home], 17)]
        for (zones, count) in cases {
            let backup = try exportAndRead(workout, zones: zones)
            XCTAssertEqual(backup.first?.points.count, count)
            let added = try await store.importNew(backup)
            XCTAssertEqual(added, 0)
        }

        try await store.delete(id: workout.activity.id)
        let backup = try exportAndRead(workout)
        let added = try await store.importNew(backup + backup)
        XCTAssertEqual(added, 1, "a deleted workout comes back once")
        let list = try await store.activities()
        XCTAssertEqual(list.count, 1)
    }

    func testAnotherRunnerWhoStartedInTheSameMomentIsNotADuplicate() async throws {
        let store = try makeStore()
        try await store.save(makeWorkout())
        let added = try await store.importNew([makeWorkout(longitude: 2.3523)])
        XCTAssertEqual(added, 1)
    }

    func testAFailedImportAddsNothing() async throws {
        let store = try makeStore()
        var broken = makeWorkout(longitude: 7)
        broken.points = []
        do {
            _ = try await store.importNew([makeWorkout(), broken])
            XCTFail("a workout without points must be refused")
        } catch is SwiftDataActivityStore.EmptyWorkout {}
        let list = try await store.activities()
        XCTAssertEqual(list, [])
    }
}
