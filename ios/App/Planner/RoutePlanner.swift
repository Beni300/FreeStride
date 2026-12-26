import Foundation
import FreeStrideCore
import Observation
import os

/// Plans one route: edits it, finds its paths and saves it. The rules are those of Android's
/// `RoutePlannerViewModel`; in addition, drawings snap to paths.
@MainActor
@Observable
final class RoutePlanner: Identifiable {
    static let sports: [SportType] = [.run, .ride, .walk, .hike]
    private static let routingDelay = Duration.milliseconds(350)
    private static let elevationDelay = Duration.milliseconds(700)
    private static let searchDelay = Duration.milliseconds(350)
    /// A drawing that starts this close to the last point continues from it.
    private static let joinDrawingMeters = 60.0

    private(set) var state: PlannerState {
        didSet {
            if oldValue.draft.points != state.draft.points || oldValue.isRouting != state.isRouting
                || oldValue.showsDetails != state.showsDetails {
                loadDetails()
            }
        }
    }
    private(set) var results = PlaceResults()
    /// Newest first.
    private(set) var routes: [PlannedRoute] = []
    /// The name of a text about the last problem.
    var error: String?
    /// Where the user is, or nil while unknown.
    var location: Coordinate?

    @ObservationIgnored private let store: any RouteStore
    @ObservationIgnored private let services: RouteServices
    @ObservationIgnored private let placeSearch: PlaceSearch
    @ObservationIgnored private var routingTask: Task<Void, Never>?
    @ObservationIgnored private var searchTask: Task<Void, Never>?
    @ObservationIgnored private var loopTask: Task<Void, Never>?
    @ObservationIgnored private var detailsTask: Task<Void, Never>?
    @ObservationIgnored private var snapTasks: [Task<Void, Never>] = []

    init(
        sport: SportType, store: any RouteStore, services: RouteServices = RouteServices(),
        placeSearch: PlaceSearch = PlaceSearch(), location: Coordinate? = nil
    ) {
        state = PlannerState(draft: RouteDraft(sport: Self.sports.contains(sport) ? sport : .hike))
        self.store = store
        self.services = services
        self.placeSearch = placeSearch
        self.location = location
    }

    /// Ends everything that still runs, once the planner is closed.
    func close() {
        for task in [routingTask, searchTask, loopTask, detailsTask] + snapTasks { task?.cancel() }
    }

    private func update(_ change: (inout PlannerState) -> Void) {
        var next = state
        change(&next)
        state = next
    }

    func setShowsDetails(_ shows: Bool) { update { $0.showsDetails = shows } }

    func setSnapsToPaths(_ snaps: Bool) { update { $0.snapsToPaths = snaps } }

    // MARK: Search

    /// Looks for places a moment after the last keystroke; a newer query replaces a running search.
    func search(_ query: String, near: Coordinate?, language: String) {
        searchTask?.cancel()
        guard !query.allSatisfy(\.isWhitespace) else {
            results = PlaceResults()
            return
        }
        results.status = .loading
        searchTask = Task {
            guard (try? await Task.sleep(for: Self.searchDelay)) != nil else { return }
            let places = try? await placeSearch.places(matching: query, near: near, language: language)
            guard !Task.isCancelled else { return }
            results = PlaceResults(status: places == nil ? .failed : .done, places: places ?? [])
        }
    }

    // MARK: Editing

    /// Extends the route. A generated loop stays closed: the point goes where it adds the least detour.
    func addWaypoint(_ point: Coordinate) {
        edit { draft in
            if draft.loop != nil, draft.isLoop {
                insert(point, into: &draft)
            } else {
                append(point, to: &draft)
            }
        }
    }

    func startFromLocation() {
        if let location { setStart(location) }
    }

    func setStart(_ point: Coordinate) {
        edit(fits: true) { relink(&$0, to: [point] + $0.waypoints) }
    }

    /// Puts the point between two stops, where it adds the least detour.
    func addStop(_ point: Coordinate) {
        edit(fits: true) { insert(point, into: &$0) }
    }

    /// Ends the route at the point. Without a start yet, it begins at the current position.
    func setDestination(_ point: Coordinate) {
        edit(fits: true) { draft in
            let start = draft.waypoints.isEmpty ? [location].compactMap(\.self) : draft.waypoints
            relink(&draft, to: start + [point])
        }
    }

    /// Also removes the other passes through the same point, as at both ends of a loop.
    func deleteWaypoint(_ index: Int) {
        guard state.draft.waypoints.indices.contains(index) else { return }
        edit { draft in
            let gone = draft.waypoints[index]
            var left: [Coordinate] = []
            for point in draft.waypoints where point != gone && point != left.last { left.append(point) }
            relink(&draft, to: left)
        }
    }

    func moveWaypoint(_ index: Int, to place: Coordinate) {
        guard state.draft.waypoints.indices.contains(index) else { return }
        edit { draft in
            // A loop or an out-and-back passes the same point twice, and both passes move
            let from = draft.waypoints[index]
            relink(&draft, to: draft.waypoints.map { $0 == from ? place : $0 })
        }
    }

    func reverse() {
        edit { draft in
            draft.legs = wayBack(draft)
            draft.waypoints.reverse()
        }
    }

    func outAndBack() {
        edit { draft in
            draft.legs += wayBack(draft)
            draft.waypoints += draft.waypoints.reversed().dropFirst()
        }
    }

    func loopBack() {
        let draft = state.draft
        if draft.waypoints.count >= 2, !draft.isLoop { addWaypoint(draft.waypoints[0]) }
    }

    func clear() {
        edit { $0 = RouteDraft(sport: $0.sport, preferences: $0.preferences) }
    }

    func choose(_ alternative: RouteAlternative) {
        edit(keepsLoopSearch: true) { draft in
            draft.waypoints = alternative.waypoints
            draft.legs = alternative.legs
        }
    }

    func undo() {
        stopLoopSearch()
        update { state in
            if let previous = state.undoStack.popLast() { state.draft = previous }
        }
        findPendingPaths()
    }

    /// Gives legs that failed while offline another chance.
    func retryRouting() {
        edit(isUndoable: false) { _ in }
    }

    private func append(_ point: Coordinate, to draft: inout RouteDraft) {
        if let last = draft.waypoints.last { draft.legs.append(newLeg(last, point)) }
        draft.waypoints.append(point)
    }

    private func insert(_ point: Coordinate, into draft: inout RouteDraft) {
        var waypoints = draft.waypoints
        waypoints.insert(point, at: RoutePlanning.insertIndex(waypoints, draft.legs, stop: point))
        relink(&draft, to: waypoints)
    }

    private func relink(_ draft: inout RouteDraft, to waypoints: [Coordinate]) {
        draft.legs = RoutePlanning.relink(draft.waypoints, draft.legs, to: waypoints, newLeg: newLeg)
        draft.waypoints = waypoints
    }

    private func newLeg(_ from: Coordinate, _ to: Coordinate) -> RouteLeg {
        .straight(from: from, to: to, state.snapsToPaths ? .pending : .straight)
    }

    /// The legs from the end to the start. One-way streets make a ride look for its own way back.
    private func wayBack(_ draft: RouteDraft) -> [RouteLeg] {
        draft.legs.indices.reversed().map { index in
            let leg = draft.legs[index]
            return draft.sport == .ride && leg.kind == .snapped
                ? .straight(from: draft.waypoints[index + 1], to: draft.waypoints[index], .pending)
                : RouteLeg(leg.points.reversed(), leg.kind)
        }
    }

    private func edit(
        isUndoable: Bool = true, fits: Bool = false, keepsLoopSearch: Bool = false,
        _ change: (inout RouteDraft) -> Void
    ) {
        if !keepsLoopSearch { stopLoopSearch() }
        update { state in
            var draft = state.draft
            change(&draft)
            draft = draft.tidied()
            if draft.hasOfflineLegs {
                draft.legs = draft.legs.map { RouteLeg($0.points, $0.kind == .offline ? .pending : $0.kind) }
            }
            if isUndoable { state.remember(state.draft) }
            state.draft = draft
            if fits, draft.waypoints.count >= 2 { state.fit += 1 }
        }
        findPendingPaths()
    }

    // MARK: Drawing

    /// Adds a line drawn by hand. It then snaps to paths nearby, or stays exactly as drawn when snapping is off.
    func addDrawing(_ drawn: [Coordinate]) {
        guard drawn.count >= 2 else { return }
        var line = drawn
        if let last = state.draft.waypoints.last,
           Geodesy.sphericalMeters(from: last, to: line[0]) <= Self.joinDrawingMeters {
            line.insert(last, at: 0)
        }
        let leg = RouteLeg(line, .fixed)
        edit { draft in
            if draft.waypoints.last != line[0] { append(line[0], to: &draft) }
            draft.waypoints.append(line[line.count - 1])
            draft.legs.append(leg)
        }
        guard state.snapsToPaths else { return }
        update { $0.snapping.append(leg) }
        snapTasks.append(Task {
            await snap(leg)
            update { $0.snapping.removeAll { $0 == leg } }
        })
    }

    /// Results are matched by the drawn leg, so other changes meanwhile do not matter.
    private func snap(_ leg: RouteLeg) async {
        while !Task.isCancelled, state.draft.legs.contains(leg) {
            let costing = state.draft.costing
            let ways = DrawnWays()
            guard let isAnswered = try? await services.ways(costing, along: leg.points, onFound: { way in
                await self.use(way, for: leg, costing, ways)
            }) else { return }
            // Other preferences meanwhile lead to other paths
            guard costing == state.draft.costing else { continue }
            if ways.found.isEmpty {
                let stops = Freehand.stops(along: leg.points, maxCount: 10)
                var straight = zip(stops, stops.dropFirst()).map { RouteLeg.straight(from: $0, to: $1, .offline) }
                if isAnswered {
                    // Stops without a path get straight lines, the others their paths
                    guard let legs = try? await services.route(costing, stops) else { return }
                    straight = legs
                }
                replace(leg, with: straight, costing)
            }
            return
        }
    }

    /// The ways found for one drawing.
    @MainActor
    private final class DrawnWays {
        var base: RouteDraft?
        var found: [RouteAlternative] = []
    }

    /// Shows the first way at once and offers the others.
    private func use(_ way: [RouteLeg], for leg: RouteLeg, _ costing: Costing, _ ways: DrawnWays) async {
        guard costing == state.draft.costing else { return }
        if ways.base == nil {
            guard state.draft.legs.contains(leg) else { return }
            ways.base = state.draft
            replace(leg, with: way, costing)
        }
        guard let draft = ways.base?.replacing(leg, with: way) else { return }
        let elevations = try? await services.elevationProfile(draft.points)
        ways.found.append(RouteAlternative(
            waypoints: draft.waypoints, legs: draft.legs, climb: elevations.map(RoutePlanning.climbing)
        ))
        if ways.found.count > 1, ways.found.contains(where: { $0.legs == state.draft.legs }) {
            update { state in
                state.alternatives = ways.found
                state.areAlternativesDrawn = true
            }
        }
    }

    /// Also in the steps before, so that Undo does not bring the raw drawing back.
    private func replace(_ leg: RouteLeg, with way: [RouteLeg], _ costing: Costing) {
        update { state in
            func replaced(_ draft: RouteDraft) -> RouteDraft {
                draft.costing == costing ? draft.replacing(leg, with: way) ?? draft : draft
            }
            state.draft = replaced(state.draft)
            state.undoStack = state.undoStack.map(replaced)
        }
    }

    // MARK: Paths

    func setSport(_ sport: SportType) {
        editCosting { $0.sport = sport }
    }

    func setPreferences(_ preferences: RoutePreferences) {
        editCosting { $0.preferences = preferences }
    }

    private func editCosting(_ change: (inout RouteDraft) -> Void) {
        let before = state.draft
        var changed = before
        change(&changed)
        // Other paths would change the length of a loop, so it takes new loops
        if before.loop != nil, state.hasRoute || state.loopSearch?.isRunning == true,
           changed.costing != before.costing || changed.preferences.surface != before.preferences.surface {
            searchLoops(change)
            return
        }
        edit(isUndoable: !before.waypoints.isEmpty) { draft in
            change(&draft)
            draft = draft.tidied()
            guard draft.costing != before.costing else { return }
            draft.legs = draft.legs.enumerated().map { index, leg in
                leg.kind == .snapped || leg.kind == .noPath
                    ? .straight(from: draft.waypoints[index], to: draft.waypoints[index + 1], .pending) : leg
            }
        }
    }

    private struct Stretch: Hashable {
        let from: Coordinate
        let to: Coordinate
    }

    /// One worker at a time. Results are matched by their end points and only fill legs still waiting, so an
    /// answer that arrives after an undo, a move or other preferences cannot overwrite newer work.
    private func findPendingPaths() {
        guard routingTask == nil, state.draft.isRouting else { return }
        routingTask = Task {
            defer { routingTask = nil }
            while state.draft.isRouting {
                guard (try? await Task.sleep(for: Self.routingDelay)) != nil else { return }
                let draft = state.draft
                guard let start = draft.legs.firstIndex(where: { $0.kind == .pending }) else { return }
                let count = draft.legs[start...].prefix { $0.kind == .pending }.count
                let stops = Array(draft.waypoints[start...(start + count)])
                guard let legs = try? await services.route(draft.costing, stops) else { return }
                let isOffline = legs.contains { $0.kind == .offline }
                let stretches = zip(stops, stops.dropFirst()).map { Stretch(from: $0, to: $1) }
                let found = Dictionary(zip(stretches, legs), uniquingKeysWith: { first, _ in first })
                update { state in
                    guard state.draft.costing == draft.costing else { return }
                    let waypoints = state.draft.waypoints
                    state.draft.legs = state.draft.legs.enumerated().map { index, leg in
                        guard leg.kind == .pending else { return leg }
                        // Do not make each remaining leg wait for its own time-out
                        return found[Stretch(from: waypoints[index], to: waypoints[index + 1])]
                            ?? (isOffline ? RouteLeg(leg.points, .offline) : leg)
                    }
                }
            }
        }
    }

    // MARK: Loops

    /// Begins a new drawing at the point, for a loop that will start there.
    func setLoopStart(_ point: Coordinate) {
        edit { $0 = RouteDraft(sport: $0.sport, waypoints: [point], preferences: $0.preferences) }
    }

    /// Looks for loops from the first point of the route, or else from the current position. They replace it;
    /// Undo brings it back.
    func createLoops(_ target: LoopTarget, _ preferences: RoutePreferences) {
        searchLoops { draft in
            draft.preferences = preferences
            draft.loop = target
        }
    }

    func retryLoops() {
        searchLoops { _ in }
    }

    /// Keeps the loops found so far.
    func stopLoopSearch() {
        loopTask?.cancel()
        if state.loopSearch != nil { update { $0.loopSearch = nil } }
    }

    private func searchLoops(_ change: (inout RouteDraft) -> Void) {
        stopLoopSearch()
        let before = state.draft
        var wanted = before
        change(&wanted)
        guard var target = wanted.loop, let start = before.waypoints.first ?? location else { return }
        target.distanceMeters = min(target.distanceMeters, LoopPlanning.maxDistanceMeters(for: wanted.sport))
        // Other loops for a stored loop update it; a loop from another route is a new one
        let isUpdate = before.loop != nil
        let draft = RouteDraft(
            sport: wanted.sport, waypoints: [start], routeID: isUpdate ? before.routeID : nil,
            name: isUpdate ? before.name : "",
            preferences: wanted.preferences.offered(for: wanted.sport, isLoop: true), loop: target
        )
        update { state in
            // A search that showed nothing yet is no step worth going back to
            if !before.legs.isEmpty || before.loop == nil { state.remember(before) }
            state.draft = draft
            state.alternatives = []
            state.areAlternativesDrawn = false
            state.loopSearch = LoopSearch()
        }
        loopTask = Task {
            guard (try? await Task.sleep(for: Self.routingDelay)) != nil else { return }
            try? await findLoops(for: draft, from: start, target)
        }
    }

    /// One loop after the other, as the server allows one request per second. The first is shown at once, the
    /// best at the end. Throws when it is cancelled, and then changes nothing any more.
    private func findLoops(for draft: RouteDraft, from start: Coordinate, _ target: LoopTarget) async throws {
        var forecast: [Int: Double]?
        if target.climbMeters != nil {
            let circles = LoopPlanning.forecastCircles(from: start, meters: target.distanceMeters)
            if let climbs = try await services.climbForecast(circles.map(\.route)) {
                forecast = Dictionary(uniqueKeysWithValues: zip(circles.map(\.heading), climbs))
            }
        }
        var tried: Set<Int> = []
        var climbs: [Int: Double] = [:]
        var isOffline = false
        while tried.count < LoopPlanning.loopCount, !isOffline, let heading = LoopPlanning.nextHeading(
            tried: tried, targetClimb: target.climbMeters, forecast: forecast, measured: climbs
        ) {
            tried.insert(heading)
            let legs = try await services.loop(
                draft.costing, from: start, heading: heading, meters: target.distanceMeters
            )
            isOffline = legs == nil
            var loop: RouteAlternative?
            if let legs, !legs.isEmpty {
                let points = RoutePlanning.join(legs)
                let climb = try await services.elevationProfile(points).map(RoutePlanning.climbing)
                climbs[heading] = climb?.gainMeters
                let mix = draft.preferences.surface.type == nil
                    ? nil : try await services.surfaceMix(draft.costing, points)
                let vias = legs.dropLast().compactMap(\.points.last)
                loop = RouteAlternative(waypoints: [start] + vias + [start], legs: legs, climb: climb, mix: mix)
            }
            try Task.checkCancellation()
            update { state in
                if let loop, !state.alternatives.contains(where: { $0.points == loop.points }) {
                    state.alternatives.append(loop)
                    if state.alternatives.count == 1 { Self.show(loop, in: &state) }
                }
                state.loopSearch = LoopSearch(tried: tried.count)
            }
        }
        update { state in
            let ranked = LoopPlanning.rank(
                state.alternatives, target: target, surface: draft.preferences.surface
            )
            // Unless another one was chosen meanwhile
            if let best = ranked.first, state.draft.legs == state.alternatives.first?.legs {
                Self.show(best, in: &state)
            }
            state.alternatives = ranked
            state.loopSearch = ranked.isEmpty
                ? LoopSearch(tried: tried.count, isRunning: false, failure: isOffline ? "loop_failed" : "loop_none")
                : nil
        }
    }

    private static func show(_ loop: RouteAlternative, in state: inout PlannerState) {
        guard loop.legs != state.draft.legs else { return }
        state.draft.waypoints = loop.waypoints
        state.draft.legs = loop.legs
        state.fit += 1
    }

    // MARK: Details

    /// Starts again with every change of the route.
    private func loadDetails() {
        detailsTask?.cancel()
        let (draft, showsDetails) = (state.draft, state.showsDetails)
        guard !state.isRouting, draft.points.count >= 2 else { return }
        detailsTask = Task {
            try? await loadElevations(for: draft)
            guard showsDetails, !Task.isCancelled else { return }
            if draft.loop == nil { try? await loadAlternatives(for: draft) }
            try? await loadSurfaceMix(for: draft)
        }
    }

    private func loadElevations(for draft: RouteDraft) async throws {
        guard state.elevationsFor != draft.points else { return }
        try await Task.sleep(for: Self.elevationDelay)
        guard let elevations = try await services.elevationProfile(draft.points) else { return }
        try Task.checkCancellation()
        update { state in
            state.elevations = elevations
            state.elevationsFor = draft.points
        }
    }

    private func loadAlternatives(for draft: RouteDraft) async throws {
        guard state.currentAlternatives.isEmpty else { return }
        var ways: [RouteLeg] = []
        if draft.legs.count == 1 {
            ways = await services.alternatives(draft.costing, from: draft.waypoints[0], to: draft.waypoints[1])
        }
        var measured: [RouteAlternative] = []
        for way in ways {
            let elevations = try await services.elevationProfile(way.points)
            measured.append(RouteAlternative(
                waypoints: draft.waypoints, legs: [way], climb: elevations.map(RoutePlanning.climbing)
            ))
        }
        try Task.checkCancellation()
        update { state in
            state.alternatives = measured
            state.areAlternativesDrawn = false
        }
    }

    /// Drawn, imported and straight parts stay out of it: nobody knows what lies under them.
    private func loadSurfaceMix(for draft: RouteDraft) async throws {
        guard state.surfaceMixFor != draft.points else { return }
        let snapped = draft.legs.filter { $0.kind == .snapped }
        // A generated loop was routed in one piece and is measured in one request
        let isWhole = draft.loop != nil && snapped.count == draft.legs.count
        var total = SurfaceMix()
        for line in isWhole ? [draft.points] : snapped.map(\.points) {
            guard let mix = try await services.surfaceMix(draft.costing, line) else { return }
            total += mix
        }
        try Task.checkCancellation()
        update { state in
            state.surfaceMix = total
            state.surfaceMixFor = draft.points
        }
    }

    // MARK: Saved routes

    func reloadRoutes() async {
        do {
            routes = try await store.routes()
        } catch {
            Logger().error("The routes cannot be loaded: \(error.localizedDescription)")
        }
    }

    /// Returns once the route is stored; false if that failed.
    func save(name: String) async -> Bool {
        stopLoopSearch()
        let before = state.draft
        var draft = before
        draft.name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        let id = draft.routeID ?? UUID()
        let route = PlannedRoute(
            id: id, name: draft.name, sport: draft.sport, waypoints: RouteCodec.encodePoints(draft.waypoints),
            legs: RouteCodec.encodeLegs(draft.legs), elevations: RouteCodec.encodeElevations(state.currentElevations),
            distanceMeters: draft.distanceMeters, elevationGainMeters: state.climbing?.gainMeters ?? 0,
            createdAtMillis: routes.first { $0.id == id }?.createdAtMillis ?? Date.now.millis,
            settings: RouteCodec.encodeSettings(draft.preferences, loop: draft.loop)
        )
        guard await store(route) else { return false }
        draft.routeID = id
        update { state in
            // Earlier steps of this same drawing now belong to the stored route too, so undo + save updates it
            for index in state.undoStack.indices.reversed() {
                let step = state.undoStack[index]
                guard !step.waypoints.isEmpty, step.routeID == before.routeID else { break }
                state.undoStack[index].routeID = id
                state.undoStack[index].name = draft.name
            }
            state.draft.routeID = id
            state.draft.name = draft.name
            state.saved = draft
        }
        return true
    }

    private func store(_ route: PlannedRoute) async -> Bool {
        do {
            try await store.save(route)
        } catch {
            Logger().error("The route cannot be saved: \(error.localizedDescription)")
            self.error = "The route could not be saved. Please try again."
            return false
        }
        await reloadRoutes()
        return true
    }

    /// Opens a saved route. What was being drawn stays one Undo away.
    func open(_ route: PlannedRoute) {
        let legs = RouteCodec.decodeLegs(route.legs)
        let waypoints = Polyline.decode(route.waypoints)
        guard !legs.isEmpty, waypoints.count == legs.count + 1 else { return }
        stopLoopSearch()
        let (preferences, loop) = RouteCodec.decodeSettings(route.settings)
        let draft = RouteDraft(
            sport: route.sport, waypoints: waypoints, legs: legs, routeID: route.id, name: route.name,
            preferences: preferences, loop: loop
        )
        let elevations = RouteCodec.decodeElevations(route.elevations)
        update { state in
            if !state.draft.waypoints.isEmpty { state.remember(state.draft) }
            state.draft = draft
            state.saved = draft
            state.elevations = elevations
            state.elevationsFor = elevations.isEmpty ? [] : draft.points
            state.fit += 1
        }
    }

    func delete(_ route: PlannedRoute) async {
        do {
            try await store.delete(id: route.id)
        } catch {
            Logger().error("The route cannot be deleted: \(error.localizedDescription)")
            self.error = "The route could not be deleted. Please try again."
            return
        }
        // Still on screen, but no longer stored: saving again must create a new route
        update { state in
            if state.draft.routeID == route.id { state.draft.routeID = nil }
            for index in state.undoStack.indices where state.undoStack[index].routeID == route.id {
                state.undoStack[index].routeID = nil
            }
            if state.saved?.routeID == route.id { state.saved = nil }
        }
        await reloadRoutes()
    }

    /// Saves the route of a GPX file and opens it. False if there is none.
    func importGpx(_ data: Data, fallbackName: String) async -> Bool {
        guard let gpx = RouteGpx.read(data) else {
            error = "route_import_failed"
            return false
        }
        let type = gpx.type?.lowercased()
        let sport = Self.sports.first { $0.rawValue.lowercased() == type || $0.gpxType == type } ?? state.draft.sport
        let elevations = RoutePlanning.evenAltitudes(gpx.points, gpx.altitudes)
        let route = PlannedRoute(
            name: gpx.name ?? fallbackName, sport: sport,
            waypoints: RouteCodec.encodePoints([gpx.points[0], gpx.points[gpx.points.count - 1]]),
            legs: RouteCodec.encodeLegs([RouteLeg(gpx.points, .fixed)]),
            elevations: RouteCodec.encodeElevations(elevations), distanceMeters: RoutePlanning.meters(gpx.points),
            elevationGainMeters: RoutePlanning.climbing(elevations).gainMeters, createdAtMillis: Date.now.millis
        )
        guard await store(route) else { return false }
        open(route)
        return true
    }
}

extension PlannedRoute {
    /// GPX leaves the app here, so privacy zones are trimmed as in every other export.
    func gpx(zones: [PrivacyZone]) -> String {
        let route = points
        let altitudes = RoutePlanning.altitudes(at: route, elevations: RouteCodec.decodeElevations(elevations))
        let clipped = PrivacyZone.clip(Array(route.enumerated()), zones: zones) { $0.element }
        return RouteGpx.write(
            name: name, type: sport.gpxType, points: clipped.map(\.element),
            altitudes: altitudes.map { all in clipped.map { all[$0.offset] } }
        )
    }
}
