/// Raw values are the letters Android stores.
public enum LegKind: Character, CaseIterable, Sendable {
    /// Straight for now, waiting for the routing service.
    case pending = "P"
    case snapped = "S"
    /// Straight on purpose: snapping is off.
    case straight = "L"
    /// Straight because this sport and these preferences have no path here.
    case noPath = "N"
    /// Straight because the routing service could not be reached; worth a retry.
    case offline = "O"
    /// Drawn or imported, never re-routed.
    case fixed = "F"
}

/// The way between two stops of a planned route.
public struct RouteLeg: Hashable, Sendable {
    public var points: [Coordinate]
    public var kind: LegKind

    public init(_ points: [Coordinate], _ kind: LegKind) {
        self.points = points
        self.kind = kind
    }

    public static func straight(from start: Coordinate, to end: Coordinate, _ kind: LegKind) -> RouteLeg {
        RouteLeg([start, end], kind)
    }
}

/// What generated loops aim for; without `climbMeters` any climb will do.
public struct LoopTarget: Hashable, Sendable {
    public var distanceMeters: Double
    public var climbMeters: Double?

    public init(distanceMeters: Double, climbMeters: Double? = nil) {
        self.distanceMeters = distanceMeters
        self.climbMeters = climbMeters
    }
}

/// One of several ways to choose from. `climb` and `mix` are nil while unknown.
public struct RouteAlternative: Equatable, Sendable {
    public let waypoints: [Coordinate]
    public let legs: [RouteLeg]
    public let climb: ElevationSummary?
    public let mix: SurfaceMix?
    public let points: [Coordinate]
    public let distanceMeters: Double

    public init(waypoints: [Coordinate], legs: [RouteLeg], climb: ElevationSummary? = nil, mix: SurfaceMix? = nil) {
        self.waypoints = waypoints
        self.legs = legs
        self.climb = climb
        self.mix = mix
        points = RoutePlanning.join(legs)
        distanceMeters = RoutePlanning.meters(points)
    }
}
