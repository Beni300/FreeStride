import Foundation
import FreeStrideCore
import SwiftData

/// A saved route. The texts are written and read by `RouteCodec`, as on Android.
struct PlannedRoute: Identifiable, Equatable, Sendable {
    var id = UUID()
    var name: String
    var sport: SportType
    var waypoints: String
    var legs: String
    var elevations: String
    var distanceMeters: Double
    var elevationGainMeters: Double
    var createdAtMillis: Int64
    /// Preferences and loop target. Nil for imported routes, which then have the defaults.
    var settings: String?

    var points: [Coordinate] { RoutePlanning.join(RouteCodec.decodeLegs(legs)) }
}

/// Adds planned routes; the workouts stay as they are.
enum SchemaV2: VersionedSchema {
    static var versionIdentifier: Schema.Version { Schema.Version(2, 0, 0) }
    static var models: [any PersistentModel.Type] { [SchemaV1.ActivityRecord.self, PlannedRouteRecord.self] }

    /// The columns of Android's `planned_routes` table.
    @Model
    final class PlannedRouteRecord {
        @Attribute(.unique) var uuid: UUID
        var name: String
        var sport: String
        var waypoints: String
        var legs: String
        var elevations: String
        var distanceMeters: Double
        var elevationGainMeters: Double
        var createdAtMillis: Int64
        var settings: String?

        init(_ route: PlannedRoute) {
            uuid = route.id
            name = route.name
            sport = route.sport.rawValue
            waypoints = route.waypoints
            legs = route.legs
            elevations = route.elevations
            distanceMeters = route.distanceMeters
            elevationGainMeters = route.elevationGainMeters
            createdAtMillis = route.createdAtMillis
            settings = route.settings
        }

        var route: PlannedRoute {
            PlannedRoute(
                id: uuid, name: name, sport: SportType(matching: sport), waypoints: waypoints, legs: legs,
                elevations: elevations, distanceMeters: distanceMeters, elevationGainMeters: elevationGainMeters,
                createdAtMillis: createdAtMillis, settings: settings
            )
        }
    }
}

typealias PlannedRouteRecord = SchemaV2.PlannedRouteRecord

/// All access to saved routes.
protocol RouteStore: Sendable {
    /// Newest first.
    func routes() async throws -> [PlannedRoute]
    /// Replaces the route with the same ID.
    func save(_ route: PlannedRoute) async throws
    func delete(id: UUID) async throws
}

@ModelActor
actor SwiftDataRouteStore: RouteStore {
    func routes() throws -> [PlannedRoute] {
        let newestFirst = SortDescriptor(\PlannedRouteRecord.createdAtMillis, order: .reverse)
        return try modelContext.fetch(FetchDescriptor<PlannedRouteRecord>(sortBy: [newestFirst])).map(\.route)
    }

    func save(_ route: PlannedRoute) throws {
        modelContext.insert(PlannedRouteRecord(route))
        try commit()
    }

    func delete(id: UUID) throws {
        try modelContext.delete(model: PlannedRouteRecord.self, where: #Predicate { $0.uuid == id })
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
