import FreeStrideCore
import SwiftUI

/// The route on the planner's map. There is one leg between each neighbouring pair of waypoints.
struct RouteDraft: Equatable {
    var sport: SportType
    var waypoints: [Coordinate] = []
    var legs: [RouteLeg] = [] { didSet { measure() } }
    /// Nil until it is saved.
    var routeID: UUID?
    var name = ""
    var preferences = RoutePreferences()
    /// Set while this is a generated loop, or the start of one.
    var loop: LoopTarget?

    private(set) var points: [Coordinate] = []
    private(set) var distanceMeters = 0.0

    init(
        sport: SportType, waypoints: [Coordinate] = [], legs: [RouteLeg] = [], routeID: UUID? = nil,
        name: String = "", preferences: RoutePreferences = RoutePreferences(), loop: LoopTarget? = nil
    ) {
        self.sport = sport
        self.waypoints = waypoints
        self.legs = legs
        self.routeID = routeID
        self.name = name
        self.preferences = preferences
        self.loop = loop
        measure()
    }

    private mutating func measure() {
        points = RoutePlanning.join(legs)
        distanceMeters = RoutePlanning.meters(of: legs)
    }

    var costing: Costing { Costing(sport: sport, preferences: preferences) }
    var isLoop: Bool { waypoints.count > 2 && waypoints.first == waypoints.last }
    var isRouting: Bool { legs.contains { $0.kind == .pending } }
    /// A route with gaps can neither be saved nor followed.
    var isComplete: Bool { !legs.contains { $0.kind == .pending || $0.kind.isGap } }
    func has(_ kind: LegKind) -> Bool { legs.contains { $0.kind == kind } }

    /// A loop that was opened up is an ordinary route, which has other surfaces to choose from.
    func tidied() -> RouteDraft {
        var draft = self
        if !isLoop { draft.loop = nil }
        draft.preferences = preferences.offered(for: sport, isLoop: draft.loop != nil)
        return draft
    }

    /// With the paths that `way` found in place of the drawn `leg`. Nil when the leg is gone.
    func replacing(_ leg: RouteLeg, with way: [RouteLeg]) -> RouteDraft? {
        guard let index = legs.firstIndex(of: leg), let first = way.first?.points.first,
              let last = way.last?.points.last
        else { return nil }
        let (isFirst, isLast) = (index == 0, index == legs.count - 1)
        var draft = self
        draft.legs.replaceSubrange(index...index, with: way)
        draft.waypoints.replaceSubrange((index + 1)..<(index + 1), with: way.dropLast().compactMap(\.points.last))
        // The ends of the route move to the path. Between other legs they stay, so that nothing comes apart
        if isFirst { draft.waypoints[0] = first }
        if isLast {
            draft.waypoints[draft.waypoints.count - 1] = isFirst && Freehand.isLoop(leg.points) ? first : last
        }
        return draft
    }
}

struct LoopSearch: Equatable {
    var tried = 0
    var isRunning = true
    /// The name of a text, or nil while no problem is known.
    var failure: String?
}

struct PlaceResults: Equatable {
    enum Status { case idle, loading, done, failed }

    var status = Status.idle
    var places: [Place] = []
}

struct PlannerState: Equatable {
    var draft: RouteDraft
    var saved: RouteDraft?
    var undoStack: [RouteDraft] = []
    var snapsToPaths = true
    /// Drawn legs that still look for their paths.
    var snapping: [RouteLeg] = []
    /// Evenly spaced along `elevationsFor`; empty when unknown.
    var elevations: [Double] = []
    var elevationsFor: [Coordinate] = []
    /// Path details cost extra requests, so they are only loaded while the card shows them.
    var showsDetails = false
    var surfaceMix: SurfaceMix?
    var surfaceMixFor: [Coordinate] = []
    var alternatives: [RouteAlternative] = []
    /// The alternatives come from a drawing, not from two stops.
    var areAlternativesDrawn = false
    var loopSearch: LoopSearch?
    /// Goes up each time the map should show the whole route.
    var fit = 0

    var currentElevations: [Double] { elevationsFor == draft.points && draft.isComplete ? elevations : [] }
    /// Nil while unknown.
    var climbing: ElevationSummary? {
        let elevations = currentElevations
        return elevations.isEmpty ? nil : RoutePlanning.climbing(elevations)
    }
    var currentSurfaceMix: SurfaceMix? { surfaceMixFor == draft.points ? surfaceMix : nil }
    var currentAlternatives: [RouteAlternative] {
        alternatives.contains { $0.legs == draft.legs } ? alternatives : []
    }
    var estimatedMillis: Int64 {
        RoutePlanning.estimatedMillis(
            sport: draft.sport, distanceMeters: draft.distanceMeters, gainMeters: climbing?.gainMeters ?? 0
        )
    }
    var isRouting: Bool { draft.isRouting || !snapping.isEmpty }
    var isReady: Bool { !isRouting && draft.isComplete }
    var hasRoute: Bool { draft.waypoints.count >= 2 }
    var hasUnsavedChanges: Bool { hasRoute && draft != saved }

    mutating func remember(_ draft: RouteDraft) {
        undoStack = Array((undoStack + [draft]).suffix(50))
    }
}
