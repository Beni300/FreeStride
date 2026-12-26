import CoreGraphics
import ImageIO
import UniformTypeIdentifiers
import XCTest
@testable import FreeStrideCore

/// The cases of Android's `RoutePlanningTest`, and drawings that snap to paths.
final class RoutePlanningTests: XCTestCase {
    private let a = Coordinate(latitude: 48, longitude: 2)
    private let b = Coordinate(latitude: 48.01, longitude: 2)
    private let c = Coordinate(latitude: 48.02, longitude: 2.01)
    private let walk = Costing(sport: .walk, preferences: RoutePreferences())
    private let ride = Costing(sport: .ride, preferences: RoutePreferences())

    private func at(_ latitude: Double, _ longitude: Double) -> Coordinate {
        Coordinate(latitude: latitude, longitude: longitude)
    }

    private func services(_ server: FakeRouter) -> RouteServices {
        RouteServices(minRoutingGap: .zero, fetchTile: { _ in throw URLError(.notConnectedToInternet) }) { _, body in
            try await server.answer(body)
        }
    }

    // MARK: Routing

    func testSnapsEachLegAndAnswersRepeatsFromTheCache() async throws {
        let server = FakeRouter()
        let services = services(server)
        let legs = try await services.route(walk, [a, b, c])
        XCTAssertEqual(legs.map(\.kind), [.snapped, .snapped])
        XCTAssertEqual(legs[0].points, [a, at(48.005, 2.001), b])
        let run = Costing(sport: .run, preferences: RoutePreferences())
        let again = try await services.route(run, [a, b, c])
        XCTAssertEqual(again, legs)
        var requests = await server.requests
        XCTAssertEqual(requests.count, 1, "running and walking share their paths")
        _ = try await services.route(ride, [a, b])
        requests = await server.requests
        XCTAssertEqual(requests.last?.costing, "bicycle")
    }

    func testEveryOfferedPreferenceAsksForOtherPaths() {
        for sport in [SportType.run, .hike, .ride] {
            let offered = SurfacePreference.choices(for: sport, isLoop: false).flatMap { surface in
                [false, true].map { RoutePreferences(surface: surface, avoidsBusyRoads: $0) }
                    .filter { !$0.avoidsBusyRoads || $0.canAvoidBusyRoads(for: sport) }
                    .map { Costing(sport: sport, preferences: $0) }
            }
            XCTAssertEqual(Set(offered).count, offered.count, "no switch without an effect for \(sport)")
        }
    }

    func testOffersTheOtherWaysBetweenTwoStops() async throws {
        let services = services(FakeRouter(alternates: 2))
        let best = try await services.route(walk, [a, b])
        let ways = await services.alternatives(walk, from: a, to: b)
        XCTAssertEqual(ways.first, best.first)
        XCTAssertEqual(Set(ways).count, 3)
        let others = await services.alternatives(ride, from: a, to: b)
        XCTAssertEqual(others, [])
    }

    func testOneUnreachableStopOnlyLosesItsOwnLegs() async throws {
        let services = services(FakeRouter(badLatitude: 48.02))
        let legs = try await services.route(walk, [a, b, c, at(48.03, 2), at(48.04, 2)])
        XCTAssertEqual(legs.map(\.kind), [.snapped, .noPath, .noPath, .snapped])
        XCTAssertEqual(legs[1].points, [b, c])
    }

    func testOfflineGivesStraightLinesAndIsNotCached() async throws {
        let server = FakeRouter(isOnline: false)
        let services = services(server)
        let offline = try await services.route(walk, [a, b])
        XCTAssertEqual(offline, [.straight(from: a, to: b, .offline)])
        let heights = try await services.elevationProfile([a, b])
        XCTAssertNil(heights)
        await server.goOnline()
        let online = try await services.route(walk, [a, b])
        XCTAssertEqual(online.map(\.kind), [.snapped])
    }

    func testOnlyAMissingNetworkGivesAStraightLine() async throws {
        let answers: [(Int, String, LegKind)] = [
            (400, #"{"error_code":170}"#, .noPath), (400, #"{"error_code":171}"#, .noPath),
            (400, #"{"error_code":442}"#, .noPath), (400, #"{"error_code":154}"#, .tooFar),
            (429, #"{"error":"slow down"}"#, .unavailable), (502, "", .unavailable),
            (200, "<html>busy</html>", .unavailable), (400, "{}", .unavailable),
        ]
        for (code, body, kind) in answers {
            let services = RouteServices(minRoutingGap: .zero, fetch: { _, _ in HttpReply(code: code, body: Data(body.utf8)) })
            let legs = try await services.route(walk, [a, b])
            XCTAssertEqual(legs.map(\.kind), [kind], "\(code) \(body)")
        }
        let errors: [(URLError.Code, LegKind)] = [
            (.timedOut, .unavailable), (.cannotConnectToHost, .unavailable), (.notConnectedToInternet, .offline),
            (.networkConnectionLost, .unavailable), (.cannotFindHost, .offline),
        ]
        for (code, kind) in errors {
            let services = RouteServices(minRoutingGap: .zero, fetch: { _, _ in throw URLError(code) })
            let legs = try await services.route(walk, [a, b])
            XCTAssertEqual(legs.map(\.kind), [kind], "\(code)")
        }
    }

    func testGapsAreNeitherDrawnNorMeasured() {
        let (d, e) = (at(48.03, 2), at(48.04, 2))
        let legs = [RouteLeg([a, b], .snapped), RouteLeg([b, c], .noPath), RouteLeg([c, d], .fixed), RouteLeg([d, e], .offline)]
        XCTAssertEqual(RoutePlanning.runs(of: legs, where: \.isPath), [[a, b], [c, d]])
        XCTAssertEqual(RoutePlanning.runs(of: legs, where: \.isStraight), [[d, e]])
        let measured = RoutePlanning.meters([a, b]) + RoutePlanning.meters([c, d, e])
        XCTAssertEqual(RoutePlanning.meters(of: legs), measured, accuracy: 1e-6)
        XCTAssertEqual(RoutePlanning.meters(of: [legs[1]]), 0)
        XCTAssertEqual(RoutePlanning.join([legs[1]]), [])
    }

    // MARK: Ferries

    private func json(_ request: RouteServices.RouteRequest) throws -> [String: Any] {
        try XCTUnwrap(try JSONSerialization.jsonObject(with: JSONEncoder().encode(request)) as? [String: Any])
    }

    func testEveryRequestForbidsFerriesAndCarTrains() throws {
        for sport in [SportType.run, .ride, .walk, .hike] {
            for surface in SurfacePreference.allCases {
                for avoidsBusy in [false, true] {
                    let preferences = RoutePreferences(surface: surface, avoidsBusyRoads: avoidsBusy)
                    let costing = Costing(sport: sport, preferences: preferences)
                    for isLoose in [false, true] { // also for loops and drawings
                        let request = try json(RouteServices.RouteRequest(costing, [a, b, c, a], isLoose: isLoose))
                        let all = try XCTUnwrap(request["costing_options"] as? [String: [String: Any]])
                        let options = try XCTUnwrap(all[costing.name])
                        XCTAssertEqual(options["exclude_ferries"] as? Bool, true)
                        XCTAssertEqual(options["use_ferry"] as? Double, 0)
                        XCTAssertEqual(options["use_rail_ferry"] as? Double, 0)
                        let stops = try XCTUnwrap(request["locations"] as? [[String: Any]])
                        XCTAssertEqual(stops.compactMap { $0["search_filter"] as? [String: Bool] }, Array(repeating: ["exclude_ferry": true], count: 4))
                        XCTAssertEqual(request["directions_type"] as? String, "maneuvers", "else nobody notices a car train")
                    }
                }
            }
        }
    }

    /// One way per entry: nil uses no ferry, else the text in its leg says so.
    private func ferryServices(_ ferries: [String?]) -> RouteServices {
        RouteServices(minRoutingGap: .zero, fetch: { _, body in
            let request = try JSONDecoder().decode(FakeRouter.Request.self, from: body ?? Data())
            let stops = request.locations.map { Coordinate(latitude: $0.lat, longitude: $0.lon) }
            let trips = try ferries.enumerated().map { index, ferry -> String in
                let legs = try zip(stops, stops.dropFirst()).map { from, to -> String in
                    let bend = Coordinate(latitude: from.latitude, longitude: from.longitude + 0.001 * Double(index + 1))
                    let shape = try JSONEncoder().encode(Polyline.encode([from, bend, to], factor: 1e6))
                    return "{\(ferry.map { $0 + "," } ?? "")\"shape\":\(String(decoding: shape, as: UTF8.self))}"
                }
                return "\"trip\":{\"legs\":[\(legs.joined(separator: ","))]}"
            }
            let others = trips.dropFirst().map { "{\($0)}" }.joined(separator: ",")
            return HttpReply(code: 200, body: Data("{\(trips[0]),\"alternates\":[\(others)]}".utf8))
        })
    }

    func testAWayOverAFerryIsNoWay() async throws {
        let boat = #""summary":{"has_ferry":true}"#
        let carTrain = #""summary":{"has_ferry":false},"maneuvers":[{"type":1},{"type":28},{"type":29}]"#
        for ferry in [boat, carTrain] {
            let only = ferryServices([ferry])
            let none = try await only.route(walk, [a, b])
            XCTAssertEqual(none, [.straight(from: a, to: b, .noPath)])
            let loop = try await only.loop(walk, from: a, heading: 0, meters: 10_000)
            XCTAssertEqual(loop, [])
            let services = ferryServices([ferry, nil, ferry, nil])
            let best = try await services.route(ride, [a, b])
            XCTAssertEqual(best.map(\.kind), [.snapped])
            XCTAssertEqual(best[0].points[1].longitude, 2.002, accuracy: 1e-9, "the first way on land")
            let ways = await services.alternatives(ride, from: a, to: b)
            XCTAssertEqual(ways.count, 2)
        }
    }

    // MARK: Unpaved ground

    func testTheMostUnpavedWayComesFirst() async throws {
        let unpaved = Costing(sport: .ride, preferences: RoutePreferences(surface: .unpaved, avoidsBusyRoads: true))
        XCTAssertEqual(unpaved.options["bicycle_type"], .text("Mountain"))
        XCTAssertEqual(unpaved.options["avoid_bad_surfaces"], .number(0))
        XCTAssertEqual(unpaved.options["use_roads"], .number(0))
        XCTAssertEqual(unpaved.options["use_hills"], .number(1))
        /// The way that bends the most is the one off the road.
        func services(canMeasure: Bool = true) -> RouteServices {
            let router = FakeRouter(alternates: 2)
            return RouteServices(minRoutingGap: .zero, fetch: { url, body in
                guard url.hasSuffix("trace_attributes") else { return try await router.answer(body) }
                guard canMeasure else { return HttpReply(code: 500, body: Data()) }
                struct Trace: Decodable { let encoded_polyline: String }
                let shape = try JSONDecoder().decode(Trace.self, from: body ?? Data()).encoded_polyline
                let isOffRoad = Polyline.decode(shape, factor: 1e6)[1].longitude > 2.0035
                let edge: [String: Any] = [
                    "surface": isOffRoad ? "gravel" : "paved", "use": "track", "begin_shape_index": 0, "end_shape_index": 2,
                ]
                return HttpReply(code: 200, body: try JSONSerialization.data(withJSONObject: ["shape": shape, "edges": [edge]]))
            })
        }
        func bends(_ legs: [RouteLeg]) -> [Double] { legs.map { ($0.points[1].longitude * 1000).rounded() / 1000 } }
        for costing in [unpaved, Costing(sport: .hike, preferences: RoutePreferences(surface: .unpaved))] {
            let ranked = services()
            let best = try await ranked.route(costing, [a, b])
            XCTAssertEqual(bends(best), [2.004])
            let ways = await ranked.alternatives(costing, from: a, to: b)
            XCTAssertEqual(bends(ways), [2.004, 2.001, 2.002])
        }
        let other = try await services().route(ride, [a, b])
        XCTAssertEqual(bends(other), [2.001], "other surfaces keep the best way of the server")
        let unmeasured = try await services(canMeasure: false).route(unpaved, [a, b])
        XCTAssertEqual(bends(unmeasured), [2.001])
    }

    func testAMostlyPavedRideIsAlsoLookedForWithoutHills() async throws {
        // With hills all ways are paved, without them the server knows a gravel one
        let services = RouteServices(minRoutingGap: .zero, fetch: { url, body in
            let body = body ?? Data()
            guard url.hasSuffix("trace_attributes") else {
                let hasHills = String(decoding: body, as: UTF8.self).contains("use_hills")
                return try await FakeRouter(alternates: hasHills ? 1 : 2).answer(body)
            }
            struct Trace: Decodable { let encoded_polyline: String }
            let shape = try JSONDecoder().decode(Trace.self, from: body).encoded_polyline
            let isOffRoad = Polyline.decode(shape, factor: 1e6)[1].longitude > 2.0035
            let edge: [String: Any] = [
                "surface": isOffRoad ? "gravel" : "paved", "use": "track", "begin_shape_index": 0, "end_shape_index": 2,
            ]
            return HttpReply(code: 200, body: try JSONSerialization.data(withJSONObject: ["shape": shape, "edges": [edge]]))
        })
        let unpaved = Costing(sport: .ride, preferences: RoutePreferences(surface: .unpaved))
        let best = try await services.route(unpaved, [a, b])
        XCTAssertEqual(best[0].points[1].longitude, 2.004, accuracy: 1e-9)
        let ways = await services.alternatives(unpaved, from: a, to: b)
        XCTAssertEqual(ways.map { ($0.points[1].longitude * 1000).rounded() / 1000 }, [2.004, 2.001, 2.002])
    }

    func testMoreStopsThanOneRequestAllowsKeepEveryLeg() async throws {
        let stops = (0..<26).map { at(48 + Double($0) * 0.01, 2) }
        let legs = try await services(FakeRouter()).route(walk, stops)
        XCTAssertEqual(legs.count, 25)
        XCTAssertEqual(legs.last?.points.last, stops.last)
    }

    func testACancelledRequestThrowsInsteadOfPretendingToBeOffline() async throws {
        let services = RouteServices(minRoutingGap: .zero, fetch: { _, _ in
            try await Task.sleep(for: .seconds(30))
            throw URLError(.cancelled)
        })
        let task = Task { [walk, a, b] in try await services.route(walk, [a, b]) }
        try await Task.sleep(for: .milliseconds(50))
        task.cancel()
        do {
            _ = try await task.value
            XCTFail("it has no result")
        } catch {
            XCTAssertTrue(error is CancellationError)
        }
    }

    func testRequestsNeverOverlapAndKeepTheirDistance() async throws {
        let server = FakeRouter()
        let services = RouteServices(minRoutingGap: .milliseconds(80), fetch: { _, body in try await server.answer(body) })
        let (walk, ride, a, b, c) = (self.walk, self.ride, self.a, self.b, self.c)
        let clock = ContinuousClock()
        let duration = try await clock.measure {
            async let first = services.route(walk, [a, b])
            async let second = services.route(ride, [a, b])
            async let third = services.route(walk, [b, c])
            _ = try await (first, second, third)
        }
        XCTAssertGreaterThanOrEqual(duration, .milliseconds(160))
    }

    func testAddsUpSurfacesAndBusyRoads() async throws {
        let line = [a, b, at(48.03, 2)]
        let shape = try XCTUnwrap(String(data: JSONEncoder().encode(Polyline.encode(line, factor: 1e6)), encoding: .utf8))
        let reply = """
        {"shape": \(shape), "edges": [
          {"surface":"paved_smooth","use":"road","road_class":"primary","begin_shape_index":0,"end_shape_index":1},
          {"surface":"compacted","use":"track","road_class":"service_other","begin_shape_index":1,"end_shape_index":2}
        ]}
        """
        let services = RouteServices(minRoutingGap: .zero, fetch: { _, _ in HttpReply(code: 200, body: Data(reply.utf8)) })
        let found = try await services.surfaceMix(walk, line)
        let mix = try XCTUnwrap(found)
        XCTAssertEqual(mix.meters[.pavedRoad] ?? 0, 1112, accuracy: 2)
        XCTAssertEqual(mix.meters[.gravel] ?? 0, 2224, accuracy: 3)
        XCTAssertEqual(mix.busyMeters, mix.meters[.pavedRoad] ?? 0, accuracy: 0.01)
    }

    // MARK: Loops

    func testLoopsAreClosedAndTouchTheStart() {
        let ring = LoopPlanning.circle(from: a, heading: 90, meters: 10_000)
        XCTAssertEqual(ring.count, 6)
        XCTAssertEqual([ring[0], ring[5]], [a, a])
        XCTAssertTrue(ring[1...4].allSatisfy { $0.longitude > a.longitude }, "the loop lies east of the start")
        let fine = LoopPlanning.circle(from: a, heading: 90, meters: 10_000, count: 200)
        XCTAssertEqual(RoutePlanning.meters(fine), 10_000, accuracy: 20)
    }

    func testDeadEndsAreCutOffTheLoop() {
        func trimmed(_ legs: [[Coordinate]]) -> [[Coordinate]] {
            LoopPlanning.trimSpurs(legs.map { RouteLeg($0, .snapped) }).map(\.points)
        }
        let (via, d) = (at(48, 2.05), at(48.01, 2.05))
        XCTAssertEqual(trimmed([[a, b, d, via], [via, d, c], [c, a]]), [[a, b, d], [d, c], [c, a]])
        XCTAssertEqual(trimmed([[a, b], [b, d], [d, b, c]]), [[a, b], [b, c]], "a whole leg can be a dead end")
        let (e, f, g) = (at(48.0101, 2.0501), at(48.0112, 2.0501), at(48.0112, 2.0512))
        let between = at(48.01005, 2.05005)
        XCTAssertEqual(
            trimmed([[a, b, d, between], [between, e, f, g, e, d, c], [c, a]]), [[a, b, d], [d, c], [c, a]]
        )
        XCTAssertEqual(LoopPlanning.repeatedShare([a, b, a]), 1, accuracy: 1e-9)
        XCTAssertEqual(LoopPlanning.repeatedShare([a, b, c, a]), 0, accuracy: 1e-9)
    }

    func testALoopOfTheWrongLengthIsCorrectedOnce() async throws {
        // Straight lines, so every loop is shorter than the usual detour expects
        let server = FakeRouter(bend: 0)
        let found = try await services(server).loop(walk, from: a, heading: 0, meters: 10_000)
        let loop = try XCTUnwrap(found)
        XCTAssertEqual(loop.reduce(0) { $0 + RoutePlanning.meters($1.points) }, 10_000, accuracy: 100)
        let requests = await server.requests
        XCTAssertEqual(requests.count, 2)
        XCTAssertEqual(requests[0].locations.map(\.type), [nil] + Array(repeating: "break_through", count: 4) + [nil])
        XCTAssertEqual(requests[0].locations.map(\.search_cutoff), [150, 1000, 1000, 1000, 1000, 150])

        let offline = try await services(FakeRouter(isOnline: false)).loop(walk, from: a, heading: 0, meters: 10_000)
        XCTAssertNil(offline)
        let none = try await services(FakeRouter(badLatitude: a.latitude)).loop(walk, from: a, heading: 0, meters: 10_000)
        XCTAssertEqual(none, [])
    }

    func testTheNextHeadingLearnsFromMeasuredClimbs() {
        let headings = LoopPlanning.forecastCircles(from: a, meters: 10_000).map(\.heading)
        let forecast = Dictionary(uniqueKeysWithValues: headings.map { ($0, Double($0)) }) // 0 to 330 m
        XCTAssertEqual(LoopPlanning.nextHeading(tried: [], targetClimb: nil, forecast: nil, measured: [:]), 0)
        XCTAssertEqual(LoopPlanning.nextHeading(tried: [], targetClimb: 900, forecast: forecast, measured: [:]), 330)
        XCTAssertEqual(
            LoopPlanning.nextHeading(tried: [300], targetClimb: 100, forecast: forecast, measured: [300: 150]), 210,
            "only half of the forecast came true"
        )
    }

    func testLoopsAreRankedByWhatWasAskedFor() {
        func loop(_ meters: Double, climb: Double, trail: Double) -> RouteAlternative {
            RouteAlternative(
                waypoints: [a, b, a], legs: [RouteLeg([a, at(48 + meters / 111_195, 2)], .snapped)],
                climb: ElevationSummary(gainMeters: climb, lossMeters: climb),
                mix: SurfaceMix(meters: [.trail: trail * meters])
            )
        }
        let flat = loop(10_000, climb: 20, trail: 0.1)
        let hilly = loop(9500, climb: 300, trail: 0.2)
        let trail = loop(10_800, climb: 100, trail: 0.9)
        let tooLong = loop(20_000, climb: 300, trail: 1)
        let all = [tooLong, trail, hilly, flat]
        let target = LoopTarget(distanceMeters: 10_000)
        XCTAssertEqual(LoopPlanning.rank(all, target: target, surface: .mixed), [flat, hilly, trail, tooLong])
        let climb = LoopTarget(distanceMeters: 10_000, climbMeters: 320)
        XCTAssertEqual(LoopPlanning.rank(all, target: climb, surface: .mixed).first, hilly)
        XCTAssertEqual(LoopPlanning.rank(all, target: target, surface: .trail).first, trail)
    }

    // MARK: Drawings

    /// Wobbles 5 m around an L of 2 km.
    private var drawnCorner: [Coordinate] {
        let up = (0...50).map { at(48 + Double($0) * 0.0002, 2 + ($0 % 2 == 0 ? 0 : 0.00007)) }
        let right = (1...50).map { at(48.01 + ($0 % 2 == 0 ? 0 : 0.00005), 2 + Double($0) * 0.0003) }
        return up + right
    }

    private var drawnRing: [Coordinate] {
        (0...58).map { step in
            let angle: Double = Double(step) / 60 * 2 * .pi
            return at(48 + 0.01 * cos(angle), 2 + 0.015 * sin(angle))
        }
    }

    func testADrawingIsReducedToItsBends() {
        let stops = Freehand.stops(along: drawnCorner, maxCount: 10)
        XCTAssertEqual(stops.count, 3, "the tremble of the finger is no bend")
        XCTAssertEqual(stops.first, drawnCorner.first)
        XCTAssertEqual(stops.last, drawnCorner.last)
        XCTAssertEqual(stops[1].latitude, 48.01, accuracy: 0.0003)

        let ring = Freehand.stops(along: drawnRing, maxCount: 6)
        XCTAssertEqual(ring.count, 6)
        XCTAssertEqual(ring.first, ring.last, "almost closed counts as closed")
        XCTAssertEqual(Freehand.thinned(drawnCorner, toleranceMeters: 10).count, 3)
    }

    func testATapIsNoDrawing() {
        XCTAssertFalse(Freehand.isStroke([]))
        XCTAssertFalse(Freehand.isStroke([CGPoint(x: 10, y: 10), CGPoint(x: 14, y: 12)]))
        XCTAssertTrue(Freehand.isStroke([CGPoint(x: 10, y: 10), CGPoint(x: 60, y: 12), CGPoint(x: 11, y: 10)]))
    }

    private func ways(along line: [Coordinate], _ server: FakeRouter) async throws -> [[RouteLeg]] {
        let found = Collector()
        try await services(server).ways(walk, along: line) { await found.add($0) }
        return await found.ways
    }

    func testADrawnLoopGetsSeveralWays() async throws {
        let server = FakeRouter()
        let ways = try await ways(along: drawnRing, server)
        XCTAssertEqual(ways.count, 3)
        for way in ways {
            XCTAssertEqual(way.first?.points.first, way.last?.points.last)
            XCTAssertTrue(way.allSatisfy { $0.kind == .snapped })
        }
        let requests = await server.requests
        XCTAssertEqual(requests.map(\.locations.count), [9, 6, 4], "nine bends are enough for a ring")
        XCTAssertTrue(requests[0].locations.allSatisfy { $0.search_cutoff == 1000 })
    }

    func testAStraightDrawingOffersTheAlternativesOfTheServer() async throws {
        let line = (0...20).map { at(48 + Double($0) * 0.0005, 2) }
        let server = FakeRouter(alternates: 2)
        let ways = try await ways(along: line, server)
        XCTAssertEqual(ways.count, 3)
        let requests = await server.requests
        XCTAssertEqual(requests.count, 1)
    }

    func testBendsWithoutAPathAreLeftOut() async throws {
        // Only the corner itself is out of reach
        let line = drawnCorner + [at(48.0102, 2.0153)]
        let corner = Freehand.stops(along: line, maxCount: 10)[1]
        let ways = try await ways(along: line, FakeRouter(badLatitude: corner.latitude))
        XCTAssertEqual(ways.count, 1)
        XCTAssertEqual(ways.first?.count, 1)
        XCTAssertEqual(ways.first?.first?.kind, .snapped)
    }

    func testADrawingWithoutAnAnswerHasNoWays() async throws {
        let ways = try await ways(along: drawnRing, FakeRouter(isOnline: false))
        XCTAssertTrue(ways.isEmpty)
    }

    // MARK: Places

    func testReadsPlacesAndMergesDuplicates() throws {
        func place(_ latitude: Double, _ info: String) -> String {
            #"{"geometry":{"coordinates":[2.37,\#(latitude)]},"properties":{\#(info)}}"#
        }
        let station = #""name":"Gare de Lyon","city":"Paris","state":"Ile-de-France","country":"France""#
        let street = #""street":"Rue de Lyon","housenumber":"4","city":"Paris","country":"France""#
        let features = [
            place(48.844, station), place(48.845, station), place(48.8, street), place(1, #""country":"France""#),
        ]
        let places = try PlaceSearch.places(in: Data(#"{"features":[\#(features.joined(separator: ","))]}"#.utf8))
        XCTAssertEqual(places.map(\.name), ["Gare de Lyon", "Rue de Lyon 4"])
        XCTAssertEqual(places.map(\.detail), ["Paris, France", "Paris, France"])
        XCTAssertEqual(places[0].coordinate, at(48.844, 2.37))
    }

    func testTheSearchUrlIsTheOneOfAndroid() {
        let url = PlaceSearch.url("Köln Dom", near: at(48.5, 2.25), language: "ar")
        XCTAssertTrue(url.hasSuffix("?q=K%C3%B6ln+Dom&limit=10&lang=default&lat=48.50&lon=2.25"), url)
        XCTAssertTrue(PlaceSearch.url("a+b & c", near: nil, language: "de").hasSuffix("?q=a%2Bb+%26+c&limit=10&lang=de"))
    }

    // MARK: Geometry

    func testDeletingAndMovingStopsKeepsTheOtherLegs() {
        let legs = [RouteLeg([a, b], .snapped), RouteLeg([b, c], .fixed)]
        let d = at(48.03, 2)
        func fresh(_ from: Coordinate, _ to: Coordinate) -> RouteLeg { .straight(from: from, to: to, .pending) }
        XCTAssertEqual(RoutePlanning.relink([a, b, c], legs, to: [d, b, c], newLeg: fresh), [fresh(d, b), legs[1]])
        XCTAssertEqual(RoutePlanning.relink([a, b, c], legs, to: [a, c], newLeg: fresh), [fresh(a, c)])
        XCTAssertEqual(
            RoutePlanning.insertIndex([a, b, c], legs, stop: at(48.015, 2.005)), 1, "a drawn line is never split"
        )
        let drawn = legs.map { RouteLeg($0.points, .fixed) }
        XCTAssertEqual(RoutePlanning.insertIndex([a, b, c], drawn, stop: d), 3)
    }

    func testASpotOnTheElevationProfileIsFoundOnTheRoute() throws {
        let half = try XCTUnwrap(RoutePlanning.point(on: [a, at(48.001, 2), b], at: 0.5))
        XCTAssertEqual(half.latitude, 48.005, accuracy: 1e-6, "by distance, not by point")
        XCTAssertEqual(RoutePlanning.elevation(in: [0, 10, 20], at: 0.75), 15, accuracy: 1e-9)
        XCTAssertEqual(RoutePlanning.elevation(in: [0, 10, 20], at: 1), 20, accuracy: 1e-9)
    }

    func testElevationSamplesLineUpWithTheRoute() throws {
        let samples = RoutePlanning.sampleEvenly([a, b, c])
        XCTAssertEqual(samples.count, 122, "one about every 20 m")
        XCTAssertEqual(samples.first, a)
        XCTAssertEqual(samples.last?.latitude ?? 0, c.latitude, accuracy: 1e-9)
        let climb = (0..<100).map { Double($0) }
        let altitudes = try XCTUnwrap(RoutePlanning.altitudes(at: [a, b, c], elevations: climb))
        XCTAssertEqual(altitudes[0], 0, accuracy: 1e-9)
        XCTAssertEqual(altitudes[2], 99, accuracy: 1e-9)
        let noise = (0..<50).map { 30 + Double($0 % 2) * 4 }
        XCTAssertEqual(RoutePlanning.climbing(noise).gainMeters, 0, "terrain noise is not climbing")
        XCTAssertGreaterThan(RoutePlanning.climbing(climb).gainMeters, 90)
    }

    func testABuildingIsSmoothedAwayButAHillIsNot() {
        let street = (0..<100).map { (40...42).contains($0) ? 60.0 : 30.0 }
        XCTAssertLessThan(RoutePlanning.smoothTerrain(street, totalMeters: 2000).max() ?? 99, 40)
        let hill = RoutePlanning.smoothTerrain((0..<100).map { Double($0) * 2 }, totalMeters: 2000)
        XCTAssertGreaterThan(RoutePlanning.climbing(hill).gainMeters, 180)
    }

    func testDurationDependsOnSportAndClimb() {
        func minutes(_ sport: SportType, gain: Double = 0) -> Int64 {
            RoutePlanning.estimatedMillis(sport: sport, distanceMeters: 10_000, gainMeters: gain) / 60_000
        }
        XCTAssertEqual([minutes(.run), minutes(.ride), minutes(.walk), minutes(.hike)], [60, 30, 120, 150])
        XCTAssertEqual(minutes(.hike, gain: 600), 210)
    }

    // MARK: Terrain

    func testReadsTerrainTilesAlongTheRoute() async throws {
        let log = Collector()
        // red * 256 + green + blue / 256 - 32768. Here every tile is 1,234.5 m high.
        let plateau = [UInt32](repeating: 132 << 16 | 210 << 8 | 128, count: 256 * 256)
        let services = RouteServices(minRoutingGap: .zero, fetchTile: { url in
            await log.add(url)
            return plateau
        }, fetch: { _, _ in throw URLError(.notConnectedToInternet) })
        let heights = try await services.elevationProfile([a, b, c])
        XCTAssertEqual(Set(try XCTUnwrap(heights)), [1234.5])
        _ = try await services.elevationProfile([a, b, c])
        let near = await log.urls
        XCTAssertEqual(Set(near).count, near.count, "tiles are reused")
        _ = try await services.elevationProfile([a, at(44, 7)])
        let all = await log.urls
        XCTAssertTrue((1...12).contains(all.count - near.count), "a long route stays cheap")
        XCTAssertEqual(TilePixel(at(0.001, 0), zoom: 1), TilePixel(tile: "1/1/0", x: 0, y: 255))
    }

    /// Any colour management would move mountains.
    func testTilePixelsKeepTheirExactColours() throws {
        for name in [CGColorSpace.sRGB, CGColorSpace.displayP3] {
            var bytes: [UInt8] = []
            for index in 0..<(256 * 256) { bytes += [UInt8(index % 256), UInt8(index / 256), UInt8(index % 251), 255] }
            let provider = try XCTUnwrap(CGDataProvider(data: Data(bytes) as CFData))
            let space = try XCTUnwrap(CGColorSpace(name: name))
            let image = try XCTUnwrap(CGImage(
                width: 256, height: 256, bitsPerComponent: 8, bitsPerPixel: 32, bytesPerRow: 1024, space: space,
                bitmapInfo: CGBitmapInfo(rawValue: CGImageAlphaInfo.noneSkipLast.rawValue), provider: provider,
                decode: nil, shouldInterpolate: false, intent: .defaultIntent
            ))
            let png = NSMutableData()
            let writer = try XCTUnwrap(CGImageDestinationCreateWithData(png, UTType.png.identifier as CFString, 1, nil))
            CGImageDestinationAddImage(writer, image, nil)
            XCTAssertTrue(CGImageDestinationFinalize(writer))
            let pixels = try XCTUnwrap(Http.pixels(ofPNG: png as Data))
            for index in [0, 1, 255, 256, 12_345, 65_535] {
                let expected = UInt32(index % 256) << 16 | UInt32(index / 256) << 8 | UInt32(index % 251)
                XCTAssertEqual(pixels[index], expected, "\(name) \(index)")
            }
        }
        XCTAssertNil(Http.pixels(ofPNG: Data("no picture".utf8)))
    }

    // MARK: Files

    func testSavedLegsKeepEveryPointAndKind() {
        let long = (0..<1200).map { at(48 + Double($0) * 1e-4, 2 + Double($0 % 7) * 1e-4) }
        let legs = [RouteLeg(long, .fixed), .straight(from: long[1199], to: a, .offline)]
        let back = RouteCodec.decodeLegs(RouteCodec.encodeLegs(legs))
        XCTAssertEqual(back.map(\.kind), [.fixed, .offline])
        XCTAssertEqual(back[0].points.count, 1200)
        for (point, other) in zip(back[0].points, long) {
            XCTAssertEqual(point.latitude, other.latitude, accuracy: 1e-5)
            XCTAssertEqual(point.longitude, other.longitude, accuracy: 1e-5)
        }
        XCTAssertEqual(RouteCodec.decodeElevations(RouteCodec.encodeElevations([1.5, 2])), [1.5, 2])
        XCTAssertEqual(RouteCodec.decodeElevations(""), [])
    }

    func testGpxRoundTripKeepsNamePointsAndAltitudes() throws {
        let points = (0..<1500).map { at(46 + Double($0) * 1e-4, 7) }
        let altitudes = (0..<1500).map { 500 + Double($0) }
        let xml = RouteGpx.write(name: "Tom & Jerry's <loop>", type: "hiking", points: points, altitudes: altitudes)
        // Byte for byte what Android writes
        XCTAssertTrue(xml.contains("\n      <trkpt lat=\"46.000000\" lon=\"7.000000\"><ele>500.0</ele></trkpt>\n"))
        let back = try XCTUnwrap(RouteGpx.read(Data(xml.utf8)))
        XCTAssertEqual(back.name, "Tom & Jerry's <loop>")
        XCTAssertEqual(back.type, "hiking")
        XCTAssertEqual(back.points.count, 1500)
        XCTAssertEqual(back.altitudes, altitudes)
        let flat = try XCTUnwrap(RouteGpx.read(Data(
            RouteGpx.write(name: "x", type: "running", points: points, altitudes: nil).utf8
        )))
        XCTAssertTrue(flat.altitudes.allSatisfy { $0 == nil }, "unknown altitude must not become 0 m")
        XCTAssertEqual(RoutePlanning.evenAltitudes(flat.points, flat.altitudes), [])
    }

    func testReadsRouteFilesInFileOrderAndSkipsBadPoints() throws {
        let gpx = """
        <?xml version="1.0"?><gpx><metadata><name>File</name></metadata>
        <wpt lat="1" lon="1"><name>Cafe</name></wpt>
        <rte><name>Lake</name>
          <rtept lat="47.2" lon="8.1"><ele>400</ele><name>Start</name></rtept>
          <rtept lat="999" lon="8.2"><ele>1</ele></rtept>
          <rtept lat="47.1" lon="8.3"/>
          <rtept lat="47.3" lon="8.4"><ele>450</ele></rtept>
        </rte></gpx>
        """
        let route = try XCTUnwrap(RouteGpx.read(Data(gpx.utf8)))
        XCTAssertEqual(route.name, "Lake")
        XCTAssertEqual(route.points, [at(47.2, 8.1), at(47.1, 8.3), at(47.3, 8.4)])
        XCTAssertEqual(route.altitudes, [400, nil, 450])
        XCTAssertNil(RouteGpx.read(Data("<gpx></gpx>".utf8)))
        XCTAssertNil(RouteGpx.read(Data("no xml".utf8)))
    }
}

private actor Collector {
    private(set) var ways: [[RouteLeg]] = []
    private(set) var urls: [String] = []
    func add(_ way: [RouteLeg]) { ways.append(way) }
    func add(_ url: String) { urls.append(url) }
}

/// Answers like the routing server: 400 if a stop is at `badLatitude`, else one dog-leg per pair of stops.
actor FakeRouter {
    struct Request: Decodable, Sendable {
        struct Location: Decodable, Sendable {
            let lat: Double
            let lon: Double
            let search_cutoff: Int
            let type: String?
        }

        let costing: String
        let locations: [Location]
    }

    private(set) var requests: [Request] = []
    private var isOnline: Bool
    private let badLatitude: Double?
    private let alternates: Int
    private let bend: Double

    init(isOnline: Bool = true, badLatitude: Double? = nil, alternates: Int = 0, bend: Double = 0.001) {
        self.isOnline = isOnline
        self.badLatitude = badLatitude
        self.alternates = alternates
        self.bend = bend
    }

    func goOnline() { isOnline = true }

    func answer(_ body: Data?) throws -> HttpReply {
        guard isOnline else { throw URLError(.notConnectedToInternet) }
        let request = try JSONDecoder().decode(Request.self, from: body ?? Data())
        requests.append(request)
        let stops = request.locations.map { Coordinate(latitude: $0.lat, longitude: $0.lon) }
        if stops.count > 10 { return HttpReply(code: 400, body: Data(#"{"error_code":150}"#.utf8)) }
        if stops.contains(where: { $0.latitude == badLatitude }) {
            return HttpReply(code: 400, body: Data(#"{"error_code":171}"#.utf8))
        }
        func trip(_ bend: Double) -> [String: Any] {
            let legs = zip(stops, stops.dropFirst()).map { from, to -> [String: Any] in
                let middle = Coordinate(
                    latitude: (from.latitude + to.latitude) / 2, longitude: (from.longitude + to.longitude) / 2 + bend
                )
                let line = bend == 0 ? [from, to] : [from, middle, to]
                return ["shape": Polyline.encode(line, factor: 1e6)]
            }
            return ["legs": legs]
        }
        let others = (0..<alternates).map { ["trip": trip(0.002 * Double($0 + 1))] }
        let reply: [String: Any] = ["trip": trip(bend), "alternates": others]
        return HttpReply(code: 200, body: try JSONSerialization.data(withJSONObject: reply))
    }
}
