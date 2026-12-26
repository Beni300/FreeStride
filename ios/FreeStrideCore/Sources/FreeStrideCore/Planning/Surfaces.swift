/// What the server's data can tell apart. Paved paths include pavements beside streets.
public enum SurfaceType: String, CaseIterable, Sendable {
    case pavedRoad = "PAVED_ROAD"
    case pavedPath = "PAVED_PATH"
    case gravel = "GRAVEL"
    case trail = "TRAIL"

    private static let paths: Set<String> = [
        "footway", "path", "cycleway", "pedestrian", "sidewalk", "steps", "pedestrian_crossing", "bridleway",
        "mountain_bike", "track",
    ]

    /// From the server's `edge.surface` and `edge.use`; nil when they do not say.
    public init?(surface: String, use: String) {
        if use == "ferry" || use == "rail-ferry" { return nil }
        switch surface {
        case "paved_smooth", "paved", "paved_rough": self = Self.paths.contains(use) ? .pavedPath : .pavedRoad
        case "compacted", "gravel": self = .gravel
        case "dirt", "path": self = .trail
        default: return nil
        }
    }
}

/// Raw values are the names Android stores.
public enum SurfacePreference: String, CaseIterable, Sendable {
    case mixed = "MIXED"
    case pavedRoad = "PAVED_ROAD"
    case pavedPath = "PAVED_PATH"
    case unpaved = "UNPAVED"
    case gravel = "GRAVEL"
    case trail = "TRAIL"

    /// What finished loops are measured for.
    public var type: SurfaceType? {
        switch self {
        case .mixed, .unpaved: nil
        case .pavedRoad: .pavedRoad
        case .pavedPath: .pavedPath
        case .gravel: .gravel
        case .trail: .trail
        }
    }

    /// On foot the server ignores the surface and only knows kinds of ways; for bikes it weighs gravel and trails
    /// alike. Only choices that lead to other paths are offered. A loop can be picked by its measured surface.
    public static func choices(for sport: SportType, isLoop: Bool) -> [SurfacePreference] {
        if isLoop { return allCases.filter { $0 != .unpaved } }
        return sport == .ride ? [.mixed, .pavedRoad, .pavedPath, .unpaved] : [.mixed, .pavedRoad, .unpaved]
    }
}

public struct RoutePreferences: Hashable, Sendable {
    public var surface: SurfacePreference
    public var avoidsBusyRoads: Bool

    public init(surface: SurfacePreference = .mixed, avoidsBusyRoads: Bool = false) {
        self.surface = surface
        self.avoidsBusyRoads = avoidsBusyRoads
    }

    /// With the closest surface choice that is offered.
    public func offered(for sport: SportType, isLoop: Bool) -> RoutePreferences {
        if SurfacePreference.choices(for: sport, isLoop: isLoop).contains(surface) { return self }
        return RoutePreferences(surface: isLoop ? .gravel : .unpaved, avoidsBusyRoads: avoidsBusyRoads)
    }

    /// Not with paved roads, which are the busy ones, nor with paved paths, which avoid them anyway.
    /// On foot it changes nothing for the other surfaces.
    public func canAvoidBusyRoads(for sport: SportType) -> Bool {
        surface == .mixed || sport == .ride && surface != .pavedRoad && surface != .pavedPath
    }
}

/// What the router is asked for. Two equal costings give the same paths.
public struct Costing: Hashable, Sendable {
    public enum Value: Hashable, Encodable, Sendable, ExpressibleByFloatLiteral, ExpressibleByStringLiteral,
        ExpressibleByBooleanLiteral {
        case number(Double)
        case text(String)
        case flag(Bool)

        public init(floatLiteral value: Double) { self = .number(value) }
        public init(stringLiteral value: String) { self = .text(value) }
        public init(booleanLiteral value: Bool) { self = .flag(value) }

        public func encode(to encoder: any Encoder) throws {
            var container = encoder.singleValueContainer()
            switch self {
            case .number(let number): try container.encode(number)
            case .text(let text): try container.encode(text)
            case .flag(let flag): try container.encode(flag)
            }
        }
    }

    /// No ferries, boats and car trains, whatever the sport. `exclude_ferries` forbids them all; the others only make
    /// them unattractive, and still count should the server ever switch off its strict exclusions. There is no
    /// `use_rail`, which the server ignores without a word.
    private static let noFerries: [String: Value] = [
        "exclude_ferries": true, "use_ferry": 0.0, "use_rail_ferry": 0.0, "ferry_cost": 43200.0,
        "rail_ferry_cost": 43200.0,
    ]

    public let name: String
    public let options: [String: Value]
    /// The server cannot prefer unpaved ground, so its ways are measured and the most unpaved one is taken.
    let prefersUnpaved: Bool

    /// Android compared each value with the default on real routes in several cities.
    public init(sport: SportType, preferences: RoutePreferences) {
        let avoidsBusy = preferences.avoidsBusyRoads && preferences.canAvoidBusyRoads(for: sport)
        var options: [String: Value] = [:]
        if sport == .ride {
            switch preferences.surface {
            case .mixed:
                // A mountain bike is the only type that reliably leaves busy roads
                if avoidsBusy { options = ["bicycle_type": "Mountain"] }
            case .pavedRoad:
                // Not 1.0 for bad surfaces, which finds no route at all in some places
                options = ["bicycle_type": "Road", "avoid_bad_surfaces": 0.9, "use_roads": 1.0]
            case .pavedPath:
                options = ["bicycle_type": "Road", "avoid_bad_surfaces": 0.9, "use_roads": 0.0]
            case .unpaved:
                // Trails are where the hills are
                options = ["bicycle_type": "Mountain", "avoid_bad_surfaces": 0.0, "use_hills": 1.0, "use_roads": 0.1]
            case .gravel, .trail:
                options = ["bicycle_type": "Mountain", "avoid_bad_surfaces": 0.0]
            }
            if avoidsBusy { options["use_roads"] = 0.0 }
            name = "bicycle"
        } else {
            switch preferences.surface {
            case .mixed:
                if avoidsBusy { options = ["walkway_factor": 0.3, "use_living_streets": 1.0] }
            case .pavedRoad:
                // More than 2.0 leads through parks instead, on ways the factor does not cover
                options = ["use_tracks": 0.0, "walkway_factor": 2.0]
            case .pavedPath:
                options = ["use_tracks": 0.0, "walkway_factor": 0.3]
            case .unpaved, .gravel, .trail:
                options = ["use_tracks": 1.0, "walkway_factor": 0.3]
            }
            // Mountain trails (SAC scale T2, for hikes T3); the server's default finds no way up many mountains
            options["max_hiking_difficulty"] = sport == .hike ? 3.0 : 2.0
            name = "pedestrian"
        }
        self.options = options.merging(Self.noFerries) { own, _ in own }
        prefersUnpaved = preferences.surface == .unpaved
    }

    private init(name: String, options: [String: Value], prefersUnpaved: Bool) {
        self.name = name
        self.options = options
        self.prefersUnpaved = prefersUnpaved
    }

    /// Nil when it does not ask for hills.
    var withoutHills: Costing? {
        guard options["use_hills"] != nil else { return nil }
        return Costing(name: name, options: options.filter { $0.key != "use_hills" }, prefersUnpaved: prefersUnpaved)
    }
}

public struct SurfaceMix: Equatable, Sendable {
    public var meters: [SurfaceType: Double]
    public var busyMeters: Double

    public init(meters: [SurfaceType: Double] = [:], busyMeters: Double = 0) {
        self.meters = meters
        self.busyMeters = busyMeters
    }

    var unpavedMeters: Double { (meters[.gravel] ?? 0) + (meters[.trail] ?? 0) }

    public static func += (sum: inout SurfaceMix, other: SurfaceMix) {
        sum.meters.merge(other.meters, uniquingKeysWith: +)
        sum.busyMeters += other.busyMeters
    }
}
