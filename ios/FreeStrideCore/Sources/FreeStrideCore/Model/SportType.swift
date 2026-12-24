import Foundation

/// Raw values are the names Android stores, so backups and links work on both platforms.
public enum SportType: String, CaseIterable, Codable, Sendable {
    case run = "RUN"
    case ride = "RIDE"
    case walk = "WALK"
    case hike = "HIKE"
    case ski = "SKI"
    case snowboard = "SNOWBOARD"

    /// Matches loosely, because imported files name sports in many ways. Unknown names are runs.
    public init(matching text: String) {
        let name = text.lowercased()
        if name.contains("board") {
            self = .snowboard
        } else if name.contains("ski") {
            self = .ski
        } else if name.contains("hik") {
            self = .hike
        } else if name.contains("ride") || name.contains("cycl") || name.contains("bike") {
            self = .ride
        } else if name.contains("walk") {
            self = .walk
        } else {
            self = .run
        }
    }

    public var gpxType: String {
        switch self {
        case .run: "running"
        case .ride: "cycling"
        case .walk: "walking"
        case .hike: "hiking"
        case .ski: "skiing"
        case .snowboard: "snowboarding"
        }
    }

    /// English name, used for default titles as on Android.
    public var displayName: String {
        rawValue.capitalized
    }

    public var isWinterSport: Bool {
        self == .ski || self == .snowboard
    }

    /// Faster readings are GPS errors.
    public var maxPlausibleSpeedMps: Double {
        switch self {
        case .walk: 5.0
        case .hike: 6.0
        case .run: 12.5
        case .ride: 28.0
        case .ski: 38.0
        case .snowboard: 33.0
        }
    }
}
