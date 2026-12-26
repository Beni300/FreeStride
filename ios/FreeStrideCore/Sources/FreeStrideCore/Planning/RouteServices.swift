import Foundation

/// Keyless routing (Valhalla, run by FOSSGIS) and terrain heights.
/// Both fail soft: straight lines without a network, gaps without a path, no elevation profile, no path details.
/// The methods only throw when cancelled.
public actor RouteServices {
    static let routerURL = "https://valhalla1.openstreetmap.de"
    private static let routerFactor = 1e6
    private static let maxStops = 10
    private static let snapRadiusMeters = 150
    /// Nobody chose the points between start and finish of a loop, so any path around will do.
    private static let looseSnapRadiusMeters = 1000
    /// Close enough to skip the second request.
    private static let goodLoopDistance = 0.08
    /// Enough not to look for other ways.
    private static let goodUnpavedShare = 0.2
    private static let maxWays = 3
    private static let terrainZoom = 13 // about 10-20 m per pixel
    private static let maxTerrainTiles = 12
    /// The server allows 100 km on foot and 150 km by bike, as the crow flies.
    private static let tooFarError = 154
    /// Unconnected, no road near a stop, no path between stops.
    private static let noPathErrors: Set<Int> = [170, 171, 442]
    /// The server's numbers for getting on and off a ferry or a car train.
    private static let ferryManeuvers: Set<Int> = [28, 29]
    /// Without these there is no way to the server. A time-out or a refusal is a problem of the server itself.
    private static let offlineErrors: Set<URLError.Code> = [
        .notConnectedToInternet, .networkConnectionLost, .cannotFindHost, .dnsLookupFailed, .dataNotAllowed,
        .internationalRoamingOff, .callIsActive,
    ]
    private static let busyRoads: Set<String> = ["motorway", "trunk", "primary", "secondary"]

    private struct LegKey: Hashable {
        let costing: Costing
        let from: Coordinate
        let to: Coordinate
    }

    private let minRoutingGap: Duration
    private let fetchTile: TileFetch
    private let fetch: HttpFetch
    private var isAsking = false
    private var lastAnswer: ContinuousClock.Instant?
    private var legCache = LruCache<LegKey, RouteLeg>(300)
    private var alternativesCache = LruCache<LegKey, [RouteLeg]>(50)
    private var mixCache = LruCache<[Coordinate], SurfaceMix>(300)
    private var tileCache = LruCache<String, [UInt32]>(maxTerrainTiles)

    /// The server allows one request per second.
    public init(
        minRoutingGap: Duration = .milliseconds(1100), fetchTile: @escaping TileFetch = Http.fetchTile,
        fetch: @escaping HttpFetch = Http.fetch
    ) {
        self.minRoutingGap = minRoutingGap
        self.fetchTile = fetchTile
        self.fetch = fetch
    }

    /// One leg between each neighbouring pair of stops.
    public func route(_ costing: Costing, _ stops: [Coordinate]) async throws -> [RouteLeg] {
        var legs: [RouteLeg] = []
        // Neighbouring requests share a stop, so no leg is lost between them
        for start in stride(from: 0, to: stops.count - 1, by: Self.maxStops - 1) {
            legs += try await routeChunk(costing, Array(stops[start..<min(start + Self.maxStops, stops.count)]))
        }
        return legs
    }

    /// The ways between two stops that came with their `route`, best one first; empty when there is no choice.
    public func alternatives(_ costing: Costing, from: Coordinate, to: Coordinate) -> [RouteLeg] {
        alternativesCache[LegKey(costing: costing, from: from, to: to)] ?? []
    }

    private func routeChunk(_ costing: Costing, _ stops: [Coordinate]) async throws -> [RouteLeg] {
        let pairs = Array(zip(stops, stops.dropFirst()))
        let keys = pairs.map { LegKey(costing: costing, from: $0, to: $1) }
        let cached = keys.compactMap { legCache[$0] }
        if cached.count == keys.count { return cached }

        guard let reply = try await ask("route", RouteRequest(costing, stops)) else {
            return pairs.map { .straight(from: $0, to: $1, .offline) }
        }
        var legs: [RouteLeg]
        if reply.code == 400, let refusal = Self.refusal(reply.body) {
            // The server rejects the whole request when one stop has no path nearby, so look for that one
            if stops.count > 2 {
                let middle = stops.count / 2
                let first = try await routeChunk(costing, Array(stops[...middle]))
                return first + (try await routeChunk(costing, Array(stops[middle...])))
            }
            legs = [.straight(from: stops[0], to: stops[1], refusal)]
        } else if reply.code == 200, let trips = try? Self.trips(of: reply.body, stops: stops) {
            legs = trips[0]
            if stops.count == 2 {
                var ways = Self.ways(of: trips)
                ways = try await ranked(costing, stops, ways)
                if ways.count > 1 { alternativesCache[keys[0]] = ways }
                if let best = ways.first { legs = [best] }
            }
        } else {
            return pairs.map { .straight(from: $0, to: $1, .unavailable) }
        }
        for (key, leg) in zip(keys, legs) { legCache[key] = leg }
        return legs
    }

    /// The different ways between two stops, without those over a ferry.
    private static func ways(of trips: [[RouteLeg]]) -> [RouteLeg] {
        var ways: [RouteLeg] = []
        for way in trips.joined() where way.kind == .snapped && !ways.contains(way) { ways.append(way) }
        return ways
    }

    /// In the order of the server, unless unpaved ground is wanted and the ways could be measured.
    private func ranked(_ costing: Costing, _ stops: [Coordinate], _ ways: [RouteLeg]) async throws -> [RouteLeg] {
        guard costing.prefersUnpaved, !ways.isEmpty else { return ways }
        var all: [RouteLeg] = []
        var mixes: [SurfaceMix] = []
        for way in ways {
            guard let mix = try await surfaceMix(costing, way.points) else { return ways }
            all.append(way)
            mixes.append(mix)
        }
        // With and without hills the server offers different ways, and either can have the better ones
        let isGood = zip(all, mixes).contains { way, mix in
            mix.unpavedMeters >= Self.goodUnpavedShare * RoutePlanning.meters(way.points)
        }
        if !isGood, let flat = costing.withoutHills {
            let reply = try await ask("route", RouteRequest(flat, stops))
            var others: [RouteLeg] = []
            if let reply, reply.code == 200, let trips = try? Self.trips(of: reply.body, stops: stops) {
                others = Self.ways(of: trips)
            }
            for way in others where !all.contains(way) {
                guard let mix = try await surfaceMix(costing, way.points) else { break }
                all.append(way)
                mixes.append(mix)
            }
        }
        let order = RoutePlanning.unpavedOrder(
            meters: all.map { RoutePlanning.meters($0.points) }, unpavedMeters: mixes.map(\.unpavedMeters),
            busyMeters: mixes.map(\.busyMeters)
        )
        return order.prefix(Self.maxWays).map { all[$0] }
    }

    /// The legs of the best way and of its alternatives, which only two stops have.
    private static func trips(of body: Data, stops: [Coordinate]) throws -> [[RouteLeg]] {
        let reply = try JSONDecoder().decode(RouteReply.self, from: body)
        return try ([reply.trip] + (reply.alternates ?? []).map(\.trip)).map { try legs(of: $0, stops: stops) }
    }

    /// A loop of about `meters` towards `heading`: empty when there is none, nil when the service did not answer.
    /// Takes one request, and a second one when the first loop is too long or too short.
    public func loop(
        _ costing: Costing, from start: Coordinate, heading: Int, meters: Double
    ) async throws -> [RouteLeg]? {
        func length(_ legs: [RouteLeg]) -> Double { legs.reduce(0) { $0 + RoutePlanning.meters($1.points) } }
        func circle(_ meters: Double) -> [Coordinate] {
            LoopPlanning.circle(from: start, heading: heading, meters: meters)
        }
        let size = meters / LoopPlanning.typicalDetour
        guard let first = try await askLoose(costing, circle(size)) else { return nil }
        let firstLength = length(first)
        if first.count < 2 { return [] }
        if abs(firstLength / meters - 1) <= Self.goodLoopDistance { return first }
        let second = try await askLoose(costing, circle(size * meters / firstLength)) ?? []
        return second.count >= 2 && abs(length(second) - meters) < abs(firstLength - meters) ? second : first
    }

    /// Up to three ways along a line drawn by hand, the closest one first. `onFound` gets them one by one.
    public func ways(
        _ costing: Costing, along line: [Coordinate], onFound: @Sendable ([RouteLeg]) async -> Void
    ) async throws {
        var asked: [[Coordinate]] = []
        var found: [[RouteLeg]] = []
        // Only the two ends if nothing else leads to a way, which is none for a loop
        for count in Freehand.stopCounts + [2] where found.count < Freehand.maxWays {
            if count == 2, !found.isEmpty { break }
            let stops = Freehand.stops(along: line, maxCount: count)
            if asked.contains(stops) || stops.count == 2 && stops[0] == stops[1] { continue }
            asked.append(stops)
            var ways: [[RouteLeg]] = []
            if stops.count == 2 {
                let legs = try await routeChunk(costing, stops)
                if legs[0].kind.isRetryable { return }
                let others = alternatives(costing, from: stops[0], to: stops[1])
                ways = legs[0].kind == .snapped ? (others.isEmpty ? legs : others).map { [$0] } : []
            } else {
                guard let legs = try await askLoose(costing, stops, endRadius: Self.looseSnapRadiusMeters) else { return }
                ways = legs.isEmpty ? [] : [legs]
            }
            for way in ways where found.count < Freehand.maxWays && !found.contains(where: {
                RoutePlanning.join($0) == RoutePlanning.join(way)
            }) {
                found.append(way)
                await onFound(way)
            }
        }
    }

    /// A way through points nobody insists on, without its dead ends.
    /// Empty when there is none, nil when the service did not answer.
    private func askLoose(
        _ costing: Costing, _ stops: [Coordinate], endRadius: Int = RouteServices.snapRadiusMeters
    ) async throws -> [RouteLeg]? {
        let reply = try await ask("route", RouteRequest(costing, stops, isLoose: true, endRadius: endRadius))
        switch reply?.code {
        case 200:
            guard let body = reply?.body, let legs = try? Self.trips(of: body, stops: stops)[0] else { return nil }
            if legs.contains(where: \.kind.isGap) { return [] } // over a ferry
            return LoopPlanning.trimSpurs(legs.filter { $0.kind == .snapped })
        case 400: return []
        default: return nil
        }
    }

    /// The surfaces and busy roads along a snapped line, or nil when unavailable.
    public func surfaceMix(_ costing: Costing, _ line: [Coordinate]) async throws -> SurfaceMix? {
        if let known = mixCache[line] { return known }
        let shape = Polyline.encode(line, maxPoints: .max, factor: Self.routerFactor)
        guard let reply = try await ask("trace_attributes", TraceRequest(costing, shape: shape)), reply.code == 200,
              let mix = try? Self.mix(of: reply.body)
        else { return nil }
        mixCache[line] = mix
        return mix
    }

    /// One request after the other, with a pause between them. Nil without a network. When the server cannot be used
    /// although there is one, the code is not 200.
    private func ask(_ action: String, _ request: some Encodable) async throws -> HttpReply? {
        guard let body = try? JSONEncoder().encode(request) else { return nil }
        while isAsking { try await Task.sleep(for: .milliseconds(20)) }
        isAsking = true
        defer {
            isAsking = false
            lastAnswer = .now
        }
        if let lastAnswer { try await Task.sleep(until: lastAnswer + minRoutingGap, clock: .continuous) }
        do {
            return try await fetch("\(Self.routerURL)/\(action)", body)
        } catch {
            try Task.checkCancellation()
            guard let code = (error as? URLError)?.code, Self.offlineErrors.contains(code) else {
                return HttpReply(code: 0, body: Data())
            }
            return nil
        }
    }

    /// Evenly spaced heights along the route in meters above sea level, or nil when unavailable.
    public func elevationProfile(_ route: [Coordinate]) async throws -> [Double]? {
        try await profiles([route])?.first
    }

    /// How hilly the ground is under each of the lines, in meters of climb, or nil when unavailable.
    public func climbForecast(_ lines: [[Coordinate]]) async throws -> [Double]? {
        try await profiles(lines)?.map { RoutePlanning.climbing($0).gainMeters }
    }

    private func profiles(_ lines: [[Coordinate]]) async throws -> [[Double]]? {
        let samples = lines.map(RoutePlanning.sampleEvenly)
        guard samples.allSatisfy({ $0.count >= 2 }) else { return nil }
        // Long routes use coarser tiles, so none needs more than a handful of downloads
        var zoom = Self.terrainZoom
        var pixels = samples.map { line in line.map { TilePixel($0, zoom: zoom) } }
        while zoom > 0, Set(pixels.joined().map(\.tile)).count > Self.maxTerrainTiles {
            zoom -= 1
            pixels = samples.map { line in line.map { TilePixel($0, zoom: zoom) } }
        }
        let tiles: [String: [UInt32]]
        do {
            tiles = try await terrainTiles(Set(pixels.joined().map(\.tile)))
        } catch {
            try Task.checkCancellation()
            return nil
        }
        return zip(lines, pixels).map { line, pixels in
            let heights = pixels.map { pixel -> Double in
                guard let tile = tiles[pixel.tile] else { return 0 }
                let color = tile[pixel.y * TilePixel.side + pixel.x]
                let blue: Double = Double(color & 0xFF) / 256
                return Double(color >> 16 & 0xFF) * 256 + Double(color >> 8 & 0xFF) + blue - 32768
            }
            return RoutePlanning.smoothTerrain(heights, totalMeters: RoutePlanning.meters(line))
        }
    }

    private func terrainTiles(_ names: Set<String>) async throws -> [String: [UInt32]] {
        var tiles: [String: [UInt32]] = [:]
        for name in names { tiles[name] = tileCache[name] }
        let missing = names.filter { tiles[$0] == nil }
        let fetch = self.fetchTile
        try await withThrowingTaskGroup(of: (String, [UInt32]).self) { group in
            for name in missing {
                group.addTask {
                    let url = "https://s3.amazonaws.com/elevation-tiles-prod/terrarium/\(name).png"
                    let pixels = try await fetch(url)
                    guard pixels.count == TilePixel.side * TilePixel.side else { throw URLError(.cannotDecodeContentData) }
                    return (name, pixels)
                }
            }
            for try await (name, pixels) in group {
                tiles[name] = pixels
                tileCache[name] = pixels
            }
        }
        return tiles
    }

    /// Why there is no way, or nil when the server means something else.
    private static func refusal(_ body: Data) -> LegKind? {
        guard let error = try? JSONDecoder().decode(RouterError.self, from: body) else { return nil }
        if error.code == tooFarError { return .tooFar }
        return noPathErrors.contains(error.code) ? .noPath : nil
    }

    private struct Unexpected: Error {}

    private static func legs(of trip: RouteReply.Trip, stops: [Coordinate]) throws -> [RouteLeg] {
        guard trip.legs.count == stops.count - 1 else { throw Unexpected() }
        return trip.legs.enumerated().map { index, leg in
            // `has_ferry` knows no car trains
            if leg.summary?.hasFerry == true || leg.maneuvers?.contains(where: { ferryManeuvers.contains($0.type) }) == true {
                return .straight(from: stops[index], to: stops[index + 1], .noPath)
            }
            let points = RoutePlanning.join([RouteLeg(Polyline.decode(leg.shape, factor: routerFactor), .snapped)])
            return points.count >= 2
                ? RouteLeg(points, .snapped) : .straight(from: stops[index], to: stops[index + 1], .straight)
        }
    }

    private static func mix(of body: Data) throws -> SurfaceMix {
        let reply = try JSONDecoder().decode(TraceReply.self, from: body)
        let along = WorkoutMetrics.cumulativeMeters(Polyline.decode(reply.shape, factor: routerFactor))
        var mix = SurfaceMix()
        for edge in reply.edges {
            guard along.indices.contains(edge.begin), along.indices.contains(edge.end) else { throw Unexpected() }
            let meters = along[edge.end] - along[edge.begin]
            if let type = SurfaceType(surface: edge.surface ?? "", use: edge.use ?? "") {
                mix.meters[type, default: 0] += meters
            }
            if let road = edge.roadClass, busyRoads.contains(road) { mix.busyMeters += meters }
        }
        return mix
    }
}

extension RouteServices {
    struct RouteRequest: Encodable {
        struct Location: Encodable {
            let lat: Double
            let lon: Double
            let searchCutoff: Int
            let type: String?
            /// A stop on a lake must not snap to its ferry.
            let searchFilter = ["exclude_ferry": true]

            enum CodingKeys: String, CodingKey {
                case lat, lon, type
                case searchCutoff = "search_cutoff"
                case searchFilter = "search_filter"
            }
        }

        let costing: String
        let costingOptions: [String: [String: Costing.Value]]
        let locations: [Location]
        let directionsType: String
        let alternates: Int?

        enum CodingKeys: String, CodingKey {
            case costing, locations, alternates
            case costingOptions = "costing_options"
            case directionsType = "directions_type"
        }

        /// `isLoose` when nobody insists on the points between the first and the last one.
        init(
            _ costing: Costing, _ stops: [Coordinate], isLoose: Bool = false, endRadius: Int = RouteServices.snapRadiusMeters
        ) {
            self.costing = costing.name
            costingOptions = [costing.name: costing.options]
            locations = stops.enumerated().map { index, stop in
                let isVia = isLoose && index != 0 && index != stops.count - 1
                return Location(
                    lat: stop.latitude, lon: stop.longitude,
                    searchCutoff: isVia ? RouteServices.looseSnapRadiusMeters : endRadius,
                    type: isVia ? "break_through" : nil // no turning back there
                )
            }
            directionsType = "maneuvers" // tells about ferries
            alternates = stops.count == 2 ? 2 : nil
        }
    }

    private struct TraceRequest: Encodable {
        struct Filters: Encodable {
            var action = "include"
            var attributes = [
                "edge.surface", "edge.use", "edge.road_class", "edge.begin_shape_index", "edge.end_shape_index",
                "shape",
            ]
        }

        let costing: String
        let costingOptions: [String: [String: Costing.Value]]
        let shape: String
        var shapeMatch = "walk_or_snap"
        var filters = Filters()

        enum CodingKeys: String, CodingKey {
            case costing, filters
            case costingOptions = "costing_options"
            case shape = "encoded_polyline"
            case shapeMatch = "shape_match"
        }

        init(_ costing: Costing, shape: String) {
            self.costing = costing.name
            costingOptions = [costing.name: costing.options]
            self.shape = shape
        }
    }

    private struct RouteReply: Decodable {
        struct Trip: Decodable {
            struct Leg: Decodable {
                struct Summary: Decodable {
                    let hasFerry: Bool?
                    enum CodingKeys: String, CodingKey { case hasFerry = "has_ferry" }
                }

                struct Maneuver: Decodable { let type: Int }

                let shape: String
                let summary: Summary?
                let maneuvers: [Maneuver]?
            }

            let legs: [Leg]
        }

        struct Alternate: Decodable { let trip: Trip }

        let trip: Trip
        let alternates: [Alternate]?
    }

    private struct RouterError: Decodable {
        let code: Int
        enum CodingKeys: String, CodingKey { case code = "error_code" }
    }

    private struct TraceReply: Decodable {
        struct Edge: Decodable {
            let surface: String?
            let use: String?
            let roadClass: String?
            let begin: Int
            let end: Int

            enum CodingKeys: String, CodingKey {
                case surface, use
                case roadClass = "road_class"
                case begin = "begin_shape_index"
                case end = "end_shape_index"
            }
        }

        let shape: String
        let edges: [Edge]
    }
}
