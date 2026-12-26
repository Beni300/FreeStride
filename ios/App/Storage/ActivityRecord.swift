import Foundation
import FreeStrideCore
import SwiftData

/// Change a released version only by adding a new one and a migration stage.
enum SchemaV1: VersionedSchema {
    static var versionIdentifier: Schema.Version { Schema.Version(1, 0, 0) }
    static var models: [any PersistentModel.Type] { [ActivityRecord.self] }

    /// The columns of Android's `activities` table, with the whole track as one block.
    /// Never leaves the store; everything else works with `Activity` and `Workout`.
    @Model
    final class ActivityRecord {
        @Attribute(.unique) var uuid: UUID
        var title: String
        var sport: String
        var startTimeMillis: Int64
        var durationMillis: Int64
        var movingDurationMillis: Int64
        var distanceMeters: Double
        var averagePaceSecondsPerKm: Double
        var elevationGainMeters: Double
        var elevationLossMeters: Double
        var minElevationMeters: Double
        var maxElevationMeters: Double
        var maxSpeedMps: Double
        var runsCount: Int
        var downhillDistanceMeters: Double
        var downhillDurationMillis: Int64
        var verticalDropMeters: Double
        var maxDownhillSpeedMps: Double
        var encodedPolyline: String
        var gearID: UUID?
        var pisteSummary: String
        /// See `TrackCodec`.
        @Attribute(.externalStorage) var trackData: Data

        init(_ workout: Workout) {
            let activity = workout.activity
            uuid = activity.id
            title = activity.title
            sport = activity.sport.rawValue
            startTimeMillis = activity.startTimeMillis
            durationMillis = activity.durationMillis
            movingDurationMillis = activity.movingDurationMillis
            distanceMeters = activity.distanceMeters
            averagePaceSecondsPerKm = activity.averagePaceSecondsPerKm
            elevationGainMeters = activity.elevationGainMeters
            elevationLossMeters = activity.elevationLossMeters
            minElevationMeters = activity.minElevationMeters
            maxElevationMeters = activity.maxElevationMeters
            maxSpeedMps = activity.maxSpeedMps
            runsCount = activity.runsCount
            downhillDistanceMeters = activity.downhillDistanceMeters
            downhillDurationMillis = activity.downhillDurationMillis
            verticalDropMeters = activity.verticalDropMeters
            maxDownhillSpeedMps = activity.maxDownhillSpeedMps
            encodedPolyline = activity.encodedPolyline
            gearID = activity.gearID
            pisteSummary = activity.pisteSummary
            trackData = TrackCodec.encode(workout.points.sorted { $0.timestampMillis < $1.timestampMillis })
        }

        var activity: Activity {
            Activity(
                id: uuid, title: title, sport: SportType(matching: sport),
                startTimeMillis: startTimeMillis, durationMillis: durationMillis,
                movingDurationMillis: movingDurationMillis, distanceMeters: distanceMeters,
                averagePaceSecondsPerKm: averagePaceSecondsPerKm,
                elevationGainMeters: elevationGainMeters, elevationLossMeters: elevationLossMeters,
                minElevationMeters: minElevationMeters, maxElevationMeters: maxElevationMeters,
                maxSpeedMps: maxSpeedMps, runsCount: runsCount,
                downhillDistanceMeters: downhillDistanceMeters, downhillDurationMillis: downhillDurationMillis,
                verticalDropMeters: verticalDropMeters, maxDownhillSpeedMps: maxDownhillSpeedMps,
                encodedPolyline: encodedPolyline, gearID: gearID, pisteSummary: pisteSummary
            )
        }

        func workout() throws -> Workout {
            Workout(activity: activity, points: try TrackCodec.decode(trackData))
        }
    }
}

typealias ActivityRecord = SchemaV1.ActivityRecord

enum StoreMigrationPlan: SchemaMigrationPlan {
    static var schemas: [any VersionedSchema.Type] { [SchemaV1.self, SchemaV2.self] }
    static var stages: [MigrationStage] { [.lightweight(fromVersion: SchemaV1.self, toVersion: SchemaV2.self)] }
}

extension ModelContainer {
    /// `url` is for tests.
    static func freeStride(inMemory: Bool = false, url: URL? = nil) throws -> ModelContainer {
        let schema = Schema(versionedSchema: SchemaV2.self)
        // The automatic choices follow the entitlements: adding an App Group for the widgets later would move
        // the store, and iCloud would upload the workouts.
        let configuration = if let url {
            ModelConfiguration(schema: schema, url: url, cloudKitDatabase: .none)
        } else {
            ModelConfiguration(
                schema: schema, isStoredInMemoryOnly: inMemory, groupContainer: .none, cloudKitDatabase: .none
            )
        }
        return try ModelContainer(for: schema, migrationPlan: StoreMigrationPlan.self, configurations: [configuration])
    }
}
