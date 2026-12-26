import FreeStrideCore
import XCTest
@testable import FreeStride

/// The cases of Android's `RoutePlannerViewModelTest`, and drawings that snap to paths. No test asks a real server.
@MainActor
final class RoutePlannerTests: XCTestCase {
    private let a = Coordinate(latitude: 48, longitude: 2)
    private let b = Coordinate(latitude: 48.01, longitude: 2)
    private let c = Coordinate(latitude: 48.02, longitude: 2.01)
    /// 2 km around the point `a`, almost closed.
    private var ring: [Coordinate] {
        (0...58).map { step in
            let angle: Double = Double(step) / 60 * 2 * .pi
            return Coordinate(latitude: 48 + 0.01 * cos(angle), longitude: 2 + 0.015 * sin(angle))
        }
    }

    private func makePlanner(
        _ server: FakeRouter = FakeRouter(), store: MemoryRoutes = MemoryRoutes(), location: Coordinate? = nil,
        search: @escaping HttpFetch = { _, _ in throw URLError(.notConnectedToInternet) }
    ) -> RoutePlanner {
        let planner = RoutePlanner(sport: .run, store: store, services: .fake(server), placeSearch: PlaceSearch(fetch: search), location: location)
        addTeardownBlock { await planner.close() }
        return planner
    }

    private func wait(
        _ planner: RoutePlanner, _ what: String = "", file: StaticString = #filePath, line: UInt = #line,
        until condition: (RoutePlanner) -> Bool
    ) async throws {
        for _ in 0..<1000 {
            if condition(planner) { return }
            try await Task.sleep(for: .milliseconds(10))
        }
        XCTFail("Nothing happened in 10 seconds. \(what)", file: file, line: line)
        throw URLError(.timedOut)
    }

    private func waitForPaths(
        _ planner: RoutePlanner, file: StaticString = #filePath, line: UInt = #line
    ) async throws {
        try await wait(planner, "paths", file: file, line: line) { !$0.state.isRouting }
    }

    private func waitForLoops(
        _ planner: RoutePlanner, file: StaticString = #filePath, line: UInt = #line
    ) async throws {
        try await wait(planner, "loops", file: file, line: line) { $0.state.loopSearch?.isRunning != true }
    }

    // MARK: Paths

    func testALateAnswerCannotUndoAnUndo() async throws {
        let server = FakeRouter()
        await server.hold()
        let planner = makePlanner(server)
        for point in [a, b, c] { planner.addWaypoint(point) }
        try await Task.sleep(for: .milliseconds(600)) // the request is now waiting for its answer
        planner.undo()
        await server.release()
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.waypoints, [a, b])
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.snapped])
    }

    func testSwitchingToRideReroutesEvenWithAWalkingAnswerOnItsWay() async throws {
        let server = FakeRouter()
        await server.hold()
        let planner = makePlanner(server)
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await Task.sleep(for: .milliseconds(600))
        planner.setSport(.ride)
        await server.release()
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.legs.first?.points[1].longitude ?? 0, 1.999, accuracy: 1e-9, "the bike path")
    }

    func testLoopsBackMovesBothEndsAndUndoesClear() {
        let planner = makePlanner()
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        planner.loopBack()
        XCTAssertTrue(planner.state.draft.isLoop)
        planner.loopBack()
        XCTAssertEqual(planner.state.draft.waypoints.count, 3, "already closed")
        planner.moveWaypoint(0, to: c)
        XCTAssertEqual(planner.state.draft.waypoints, [c, b, c])
        planner.clear()
        XCTAssertEqual(planner.state.draft.waypoints, [])
        planner.undo()
        XCTAssertEqual(planner.state.draft.waypoints, [c, b, c])
    }

    func testOfflineLegsAreStraightAndRetryable() async throws {
        let server = FakeRouter(isOnline: false)
        let planner = makePlanner(server)
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await wait(planner) { $0.state.draft.has(.offline) }
        XCTAssertEqual(planner.state.draft.points, [a, b])
        XCTAssertGreaterThan(planner.state.draft.distanceMeters, 1000)
        XCTAssertGreaterThan(planner.state.estimatedMillis, 0)
        await server.set(isOnline: true)
        planner.retryRouting()
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.snapped])
        try await wait(planner, "elevations") { $0.state.climbing != nil }
    }

    func testAPlaceBecomesStartStopOrDestination() async throws {
        let planner = makePlanner(location: a)
        planner.setDestination(c)
        XCTAssertEqual(planner.state.draft.waypoints, [a, c], "starts where the user is")
        planner.addStop(b)
        XCTAssertEqual(planner.state.draft.waypoints, [a, b, c])
        let d = Coordinate(latitude: 47.99, longitude: 2)
        planner.setStart(d)
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.waypoints, [d, a, b, c])
        XCTAssertTrue(planner.state.draft.legs.allSatisfy { $0.kind == .snapped })

        let other = makePlanner(location: a)
        other.startFromLocation()
        XCTAssertEqual(other.state.draft.waypoints, [a])
    }

    func testOutAndBackMovesAndDeletesBothPasses() async throws {
        let planner = makePlanner()
        for point in [a, b, c] { planner.addWaypoint(point) }
        try await waitForPaths(planner)
        planner.outAndBack()
        let there = planner.state.draft
        XCTAssertEqual(there.waypoints, [a, b, c, b, a])
        XCTAssertFalse(there.isRouting, "on foot the same path leads back")
        XCTAssertEqual(there.points, there.points.reversed())
        let d = Coordinate(latitude: 48.01, longitude: 2.02)
        planner.moveWaypoint(1, to: d)
        XCTAssertEqual(planner.state.draft.waypoints, [a, d, c, d, a])
        planner.deleteWaypoint(2)
        XCTAssertEqual(planner.state.draft.waypoints, [a, d, a], "no stop follows itself")
        planner.deleteWaypoint(0)
        XCTAssertEqual(planner.state.draft.waypoints, [d])
        XCTAssertEqual(planner.state.draft.legs, [])
    }

    func testARideLooksForItsOwnWayBack() async throws {
        let planner = makePlanner()
        planner.setSport(.ride)
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        planner.reverse()
        XCTAssertTrue(planner.state.draft.isRouting)
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.points.first, b)
        XCTAssertEqual(planner.state.draft.points.last, a)
    }

    func testPreferencesRerouteAndUndoBringsBoth() async throws {
        let planner = makePlanner()
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        let before = planner.state.draft
        planner.setPreferences(RoutePreferences(surface: .unpaved))
        XCTAssertTrue(planner.state.draft.isRouting)
        try await waitForPaths(planner)
        planner.undo()
        XCTAssertEqual(planner.state.draft, before)
    }

    func testAnotherWayCanBeChosenAndUndone() async throws {
        let planner = makePlanner()
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        planner.setShowsDetails(true)
        try await wait(planner, "alternatives") { $0.state.currentAlternatives.count == 2 }
        let ways = planner.state.currentAlternatives
        XCTAssertTrue(ways.allSatisfy { $0.climb != nil })
        planner.choose(ways[1])
        XCTAssertEqual(planner.state.draft.legs, ways[1].legs)
        XCTAssertEqual(planner.state.currentAlternatives.count, 2, "the choice stays on offer")
        planner.addWaypoint(c)
        XCTAssertEqual(planner.state.currentAlternatives, [])
    }

    func testSurfacesAreMeasuredOnlyWhereThereArePaths() async throws {
        let planner = makePlanner()
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        planner.addWaypoint(c)
        planner.setSnapsToPaths(false)
        planner.addWaypoint(Coordinate(latitude: 48.03, longitude: 2.01))
        planner.setShowsDetails(true)
        try await wait(planner, "surfaces") { $0.state.currentSurfaceMix != nil }
        let mix = try XCTUnwrap(planner.state.currentSurfaceMix)
        let known = mix.meters.values.reduce(0, +)
        XCTAssertGreaterThan(mix.meters[.pavedRoad] ?? 0, 0)
        XCTAssertGreaterThan(mix.busyMeters, 0)
        XCTAssertEqual(planner.state.draft.distanceMeters - known, 1112, accuracy: 5, "the straight part is unknown")
    }

    func testOnlineAMissingPathIsAGapAndNeverAStraightLine() async throws {
        let planner = makePlanner(FakeRouter(water: c.latitude))
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        let before = planner.state.draft
        planner.addWaypoint(c)
        try await waitForPaths(planner)
        let draft = planner.state.draft
        XCTAssertEqual(draft.legs.map(\.kind), [.snapped, .noPath], "the path so far stays")
        XCTAssertEqual(draft.points, before.points)
        XCTAssertEqual(draft.distanceMeters, before.distanceMeters, accuracy: 1e-6)
        XCTAssertFalse(planner.state.isReady, "neither saved nor followed")
        planner.deleteWaypoint(2)
        XCTAssertTrue(planner.state.isReady)
    }

    func testATapClosesAStretchThatIsTooLong() async throws {
        let planner = makePlanner(FakeRouter(reach: 0.015))
        planner.addWaypoint(a)
        planner.addWaypoint(c)
        try await waitForPaths(planner)
        XCTAssertTrue(planner.state.draft.has(.tooFar))
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.waypoints, [a, b, c])
        XCTAssertTrue(planner.state.isReady)
    }

    func testAnUnusableAnswerIsAGapThatCanBeRetried() async throws {
        let server = FakeRouter(isBusy: true)
        let planner = makePlanner(server)
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.unavailable])
        XCTAssertEqual(planner.state.draft.points, [])
        await server.set(isBusy: false)
        planner.retryRouting()
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.snapped])
    }

    func testWithSnappingOffLinesAreStraightOnPurpose() {
        let planner = makePlanner()
        planner.setSnapsToPaths(false)
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.straight])
        XCTAssertEqual(planner.state.draft.points, [a, b])
        XCTAssertTrue(planner.state.isReady)
    }

    func testADrawingOnWaterLeavesNoLine() async throws {
        let planner = makePlanner(FakeRouter(refused: "pedestrian"))
        planner.addDrawing(ring)
        try await waitForPaths(planner)
        XCTAssertTrue(planner.state.draft.legs.allSatisfy { $0.kind == .noPath })
        XCTAssertEqual(planner.state.draft.points, [])
        planner.undo()
        XCTAssertEqual(planner.state.draft.waypoints, [])
    }

    func testASportWithAPathFillsTheGapOfOneWithout() async throws {
        let planner = makePlanner(FakeRouter(refused: "pedestrian"))
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        XCTAssertTrue(planner.state.draft.has(.noPath))
        planner.setSport(.ride)
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.snapped])
    }

    // MARK: Drawings

    func testDrawingsKeepTheirShapeWithSnappingOff() {
        let planner = makePlanner()
        planner.setSnapsToPaths(false)
        let line = [a, Coordinate(latitude: 48.003, longitude: 2.004), b]
        planner.addDrawing(line)
        // Starts 11 m from the last point, so it continues from there
        planner.addDrawing([Coordinate(latitude: 48.0101, longitude: 2), c])
        XCTAssertEqual(planner.state.draft.waypoints, [a, b, c])
        planner.setPreferences(RoutePreferences(surface: .pavedRoad))
        planner.reverse()
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.fixed, .fixed])
        XCTAssertEqual(planner.state.draft.legs[1].points, line.reversed())
    }

    func testADrawnLoopSnapsToPathsAndOffersOthers() async throws {
        let planner = makePlanner()
        planner.addDrawing(ring)
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.fixed], "the line is there at once")
        XCTAssertTrue(planner.state.isRouting)
        try await waitForPaths(planner)
        let draft = planner.state.draft
        XCTAssertTrue(draft.isLoop)
        XCTAssertTrue(draft.legs.allSatisfy { $0.kind == .snapped })
        XCTAssertEqual(draft.waypoints.count, draft.legs.count + 1)
        XCTAssertEqual(planner.state.currentAlternatives.count, 3)
        XCTAssertTrue(planner.state.currentAlternatives.allSatisfy { $0.climb != nil })
        planner.choose(planner.state.currentAlternatives[2])
        XCTAssertNotEqual(planner.state.draft.legs, draft.legs)
        planner.undo()
        XCTAssertEqual(planner.state.draft, draft)
        planner.undo()
        XCTAssertEqual(planner.state.draft.waypoints, [])
    }

    func testAnUndoneDrawingDoesNotComeBack() async throws {
        let server = FakeRouter()
        await server.hold()
        let planner = makePlanner(server)
        planner.addDrawing(ring)
        try await Task.sleep(for: .milliseconds(100))
        planner.undo()
        await server.release()
        try await waitForPaths(planner)
        XCTAssertEqual(planner.state.draft.waypoints, [])
        XCTAssertEqual(planner.state.currentAlternatives, [])
    }

    func testAnOfflineDrawingBecomesStraightLinesThatCanBeRetried() async throws {
        let server = FakeRouter(isOnline: false)
        let planner = makePlanner(server)
        planner.addDrawing(ring)
        try await waitForPaths(planner)
        XCTAssertTrue(planner.state.draft.legs.allSatisfy { $0.kind == .offline })
        XCTAssertTrue(planner.state.draft.isLoop)
        await server.set(isOnline: true)
        planner.retryRouting()
        try await waitForPaths(planner)
        XCTAssertTrue(planner.state.draft.legs.allSatisfy { $0.kind == .snapped })
    }

    // MARK: Loops

    func testLoopsAreFoundRankedAndEditable() async throws {
        let planner = makePlanner()
        planner.addWaypoint(a)
        let target = LoopTarget(distanceMeters: 5000, climbMeters: 100)
        planner.createLoops(target, RoutePreferences(surface: .trail))
        XCTAssertEqual(planner.state.loopSearch?.isRunning, true)
        try await waitForLoops(planner)
        XCTAssertNil(planner.state.loopSearch)
        XCTAssertEqual(planner.state.currentAlternatives.count, LoopPlanning.loopCount)
        XCTAssertEqual(planner.state.currentAlternatives.first?.legs, planner.state.draft.legs, "the best one is shown")
        XCTAssertTrue(planner.state.draft.isLoop)
        XCTAssertEqual(planner.state.draft.waypoints.first, a)
        XCTAssertEqual(planner.state.draft.distanceMeters, 5000, accuracy: 750)
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        XCTAssertTrue(planner.state.draft.isLoop && planner.state.draft.waypoints.contains(b), "the point is in the loop")
        XCTAssertEqual(planner.state.draft.loop, target)
        planner.deleteWaypoint(0)
        XCTAssertNil(planner.state.draft.loop, "no loop any more")
        XCTAssertEqual(planner.state.draft.preferences.surface, .unpaved)
    }

    func testAnotherSportLooksForNewLoopsAndUndoBringsTheOldOneBack() async throws {
        let planner = makePlanner()
        planner.addWaypoint(a)
        planner.createLoops(LoopTarget(distanceMeters: 90_000), RoutePreferences())
        try await waitForLoops(planner)
        let walked = planner.state.draft
        XCTAssertEqual(walked.loop?.distanceMeters, 60_000, "no longer than was tried on foot")
        planner.setSport(.ride)
        XCTAssertEqual(planner.state.loopSearch?.isRunning, true)
        try await waitForLoops(planner)
        XCTAssertTrue(planner.state.draft.isLoop)
        planner.undo()
        XCTAssertEqual(planner.state.draft, walked)
    }

    func testAStoppedLoopSearchStaysStopped() async throws {
        let server = FakeRouter()
        await server.hold()
        let planner = makePlanner(server)
        planner.addWaypoint(a)
        planner.createLoops(LoopTarget(distanceMeters: 5000), RoutePreferences())
        try await Task.sleep(for: .milliseconds(600))
        planner.stopLoopSearch()
        await server.release()
        try await Task.sleep(for: .milliseconds(200))
        XCTAssertNil(planner.state.loopSearch)
        XCTAssertEqual(planner.state.draft.legs, [])
    }

    func testAFailedLoopSearchSaysWhyAndCanBeRetried() async throws {
        let server = FakeRouter(isOnline: false)
        let planner = makePlanner(server)
        planner.addWaypoint(a)
        planner.createLoops(LoopTarget(distanceMeters: 5000), RoutePreferences())
        try await waitForLoops(planner)
        XCTAssertEqual(planner.state.loopSearch?.failure, "loop_failed")
        await server.set(isOnline: true)
        planner.retryLoops()
        try await waitForLoops(planner)
        XCTAssertTrue(planner.state.draft.isLoop)

        let nowhere = makePlanner(FakeRouter(refused: "pedestrian"))
        nowhere.addWaypoint(a)
        nowhere.createLoops(LoopTarget(distanceMeters: 5000), RoutePreferences())
        try await waitForLoops(nowhere)
        XCTAssertEqual(nowhere.state.loopSearch?.failure, "loop_none")
    }

    func testTheClosestLoopTellsHowFarItIsOff() {
        let loop = RouteAlternative(
            waypoints: [a, b, a], legs: [RouteLeg([a, b], .snapped)],
            climb: RoutePlanning.climbing([0, 120])
        )
        let exact = LoopTarget(distanceMeters: loop.distanceMeters, climbMeters: 110)
        XCTAssertEqual(LoopMiss.all(of: loop, target: exact), [])
        let steep = LoopTarget(distanceMeters: loop.distanceMeters, climbMeters: 500)
        XCTAssertEqual(LoopMiss.all(of: loop, target: steep), [.climb(found: 120, wanted: 500)])
        let text = LoopMiss.climb(found: 120, wanted: 500).text(useMiles: false)
        XCTAssertTrue(text.contains("+120 m") && text.contains("+500 m"), text)
    }

    func testNumbersOfEveryScriptAreRead() {
        XCTAssertEqual(LoopPanel.number(" 12,5 "), 12.5)
        XCTAssertEqual(LoopPanel.number("١٢٫٥"), 12.5)
        XCTAssertEqual(LoopPanel.number("१०"), 10)
        for text in ["", "abc", "1.2.3", "-5"] { XCTAssertNil(LoopPanel.number(text), text) }
    }

    // MARK: Saved routes

    func testSavingAgainAfterUndoUpdatesTheSameRouteAndOpeningNeedsNoNetwork() async throws {
        let store = MemoryRoutes()
        let planner = makePlanner(store: store)
        for point in [a, b, c] { planner.addWaypoint(point) }
        try await waitForPaths(planner)
        var isSaved = await planner.save(name: "Morning")
        XCTAssertTrue(isSaved)
        XCTAssertFalse(planner.state.hasUnsavedChanges)
        planner.undo()
        try await waitForPaths(planner)
        isSaved = await planner.save(name: "Shorter")
        XCTAssertTrue(isSaved)
        XCTAssertEqual(planner.routes.map(\.name), ["Shorter"])

        let offline = makePlanner(FakeRouter(isOnline: false), store: store)
        offline.open(planner.routes[0])
        XCTAssertEqual(offline.state.draft.legs.map(\.kind), [.snapped])
        XCTAssertFalse(offline.state.hasUnsavedChanges)
        offline.addWaypoint(c)
        try await waitForPaths(offline)
        XCTAssertEqual(offline.state.draft.legs.map(\.kind), [.snapped, .offline], "the stored part keeps its path")
    }

    func testASavedRouteBringsItsSettingsBack() async throws {
        let store = MemoryRoutes()
        let planner = makePlanner(store: store)
        planner.addWaypoint(a)
        let target = LoopTarget(distanceMeters: 5000, climbMeters: 50)
        planner.createLoops(target, RoutePreferences(surface: .gravel))
        try await waitForLoops(planner)
        _ = await planner.save(name: "Loop")
        planner.clear()
        planner.setSport(.ride)
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        let unpaved = RoutePreferences(surface: .unpaved, avoidsBusyRoads: true)
        planner.setPreferences(unpaved)
        try await waitForPaths(planner)
        _ = await planner.save(name: "Ride")
        planner.setPreferences(RoutePreferences())
        try await waitForPaths(planner)
        XCTAssertTrue(planner.state.hasUnsavedChanges, "settings are part of the route")

        let other = makePlanner(FakeRouter(isOnline: false), store: store)
        await other.reloadRoutes()
        other.open(try XCTUnwrap(other.routes.first { $0.name == "Loop" }))
        XCTAssertEqual(other.state.draft.loop, target)
        XCTAssertEqual(other.state.draft.preferences.surface, .gravel)
        var ride = try XCTUnwrap(other.routes.first { $0.name == "Ride" })
        other.open(ride)
        XCTAssertEqual(other.state.draft.preferences, unpaved)
        ride.settings = nil
        other.open(ride)
        XCTAssertEqual(other.state.draft.preferences, RoutePreferences(), "as saved without settings")
        XCTAssertEqual(other.state.draft.legs.map(\.kind), [.snapped], "its path is kept")
        XCTAssertFalse(other.state.hasUnsavedChanges)
    }

    func testADeletedRouteIsSavedAsANewOne() async throws {
        let planner = makePlanner()
        planner.addWaypoint(a)
        planner.addWaypoint(b)
        try await waitForPaths(planner)
        _ = await planner.save(name: "One")
        await planner.delete(planner.routes[0])
        XCTAssertEqual(planner.routes, [])
        XCTAssertTrue(planner.state.hasUnsavedChanges)
        _ = await planner.save(name: "Two")
        XCTAssertEqual(planner.routes.map(\.name), ["Two"])
    }

    func testAnExportComesBackAndTrimsPrivacyZones() async throws {
        let points = (0..<11).map { Coordinate(latitude: 48 + Double($0) * 0.001, longitude: 2) }
        let route = PlannedRoute(
            name: "Home", sport: .hike, waypoints: RouteCodec.encodePoints([points[0], points[10]]),
            legs: RouteCodec.encodeLegs([RouteLeg(points, .fixed)]),
            elevations: RouteCodec.encodeElevations((0..<11).map { 100 + Double($0) * 10 }), distanceMeters: 1100,
            elevationGainMeters: 100, createdAtMillis: 0
        )
        let home = PrivacyZone(name: "Home", center: a, radiusMeters: 250)
        let clipped = try XCTUnwrap(RouteGpx.read(Data(route.gpx(zones: [home]).utf8)))
        XCTAssertEqual(clipped.points.count, 8)
        XCTAssertEqual(clipped.altitudes.first??.rounded(), 130)
        XCTAssertEqual(clipped.altitudes.last??.rounded(), 200)

        let planner = makePlanner()
        var isImported = await planner.importGpx(Data(route.gpx(zones: []).utf8), fallbackName: "Import")
        XCTAssertTrue(isImported)
        XCTAssertEqual(planner.routes.map(\.name), ["Home"])
        XCTAssertEqual(planner.state.draft.sport, .hike)
        XCTAssertEqual(planner.state.draft.legs.map(\.kind), [.fixed])
        XCTAssertEqual(planner.state.draft.points.count, 11)
        isImported = await planner.importGpx(Data("no route".utf8), fallbackName: "Import")
        XCTAssertFalse(isImported)
        XCTAssertEqual(planner.error, "route_import_failed")
    }

    // MARK: Search

    func testSearchKeepsOnlyTheLastQueryAndReportsFailure() async throws {
        let log = SearchLog()
        let planner = makePlanner(search: { url, _ in try await log.answer(url) })
        planner.search("ly", near: nil, language: "fr")
        planner.search("lyon", near: nil, language: "fr")
        try await wait(planner) { $0.results.status == .done }
        XCTAssertEqual(planner.results.places.map(\.name), ["Lyon"])
        let count = await log.urls.count
        XCTAssertEqual(count, 1, "typing on cancels the earlier search")
        await log.goOffline()
        planner.search("paris", near: nil, language: "fr")
        try await wait(planner) { $0.results.status == .failed }
        planner.search("", near: nil, language: "fr")
        XCTAssertEqual(planner.results.status, .idle)
    }
}

private actor SearchLog {
    private(set) var urls: [String] = []
    private var isOnline = true

    func goOffline() { isOnline = false }

    func answer(_ url: String) throws -> HttpReply {
        urls.append(url)
        guard isOnline else { throw URLError(.notConnectedToInternet) }
        let place = """
        {"features":[{"geometry":{"coordinates":[2.0,48.0]},"properties":{"name":"Lyon","country":"France"}}]}
        """
        return HttpReply(code: 200, body: Data(place.utf8))
    }
}
