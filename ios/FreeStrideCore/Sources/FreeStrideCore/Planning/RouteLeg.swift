/// Raw values are the letters Android stores.
public enum LegKind: Character, CaseIterable, Sendable {
    /// Straight for now, waiting for the routing service.
    case pending = "P"
    case snapped = "S"
    /// Straight on purpose: snapping is off.
    case straight = "L"
    /// A gap: this sport has no path here, or only a ferry.
    case noPath = "N"
    /// A gap: the stops are too far apart for the routing service.
    case tooFar = "D"
    /// A gap: online, but the routing service gave no usable answer; worth a retry.
    case unavailable = "U"
    /// Straight because there is no network; worth a retry.
    case offline = "O"
    /// Drawn or imported, never re-routed.
    case fixed = "F"

    /// Nothing leads from one end to the other, so nothing is drawn or measured there.
    public var isGap: Bool { self == .noPath || self == .tooFar || self == .unavailable }
    public var isStraight: Bool { self == .straight || self == .offline }
    public var isRetryable: Bool { self == .offline || self == .unavailable }
    /// Follows paths, or was drawn or imported.
    public var isPath: Bool { self == .snapped || self == .fixed }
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
        distanceMeters = RoutePlanning.meters(of: legs)
    }
}
