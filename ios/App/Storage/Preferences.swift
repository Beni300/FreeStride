import Foundation
import FreeStrideCore
import Observation

/// Raw values are the names Android stores.
enum ThemeMode: String, CaseIterable {
    case system = "SYSTEM"
    case light = "LIGHT"
    case dark = "DARK"
}

enum AppearanceStyle: String, CaseIterable {
    case standard = "STANDARD"
    /// Clear glass.
    case liquidGlass = "LIQUID_GLASS"
    case frostedGlass = "FROSTED_GLASS"
}

enum AccentColor: String, CaseIterable {
    case lime = "LIME"
    case orange = "STRAVA_ORANGE"
    case electricBlue = "ELECTRIC_BLUE"
    case coral = "CORAL"
    case purple = "PURPLE"
    /// The wallpaper colours of Android; iOS has none, so it is the blue of the system.
    case dynamic = "DYNAMIC"
}

enum MapLayer: String, CaseIterable {
    case standard = "STANDARD"
    case terrain = "TERRAIN"
    case satellite = "SATELLITE"
}

/// The settings, saved as they change. Keys and defaults are those of Android, except for the style: here clear
/// glass is the default.
@MainActor
@Observable
final class Preferences {
    private enum Key {
        static let athleteName = "athlete_name"
        static let useMiles = "use_miles"
        static let themeMode = "theme_mode"
        static let appearanceStyle = "appearance_style"
        static let accentColor = "accent_color"
        static let preferredSport = "preferred_sport"
        static let mapLayer = "map_layer"
        static let hasCompletedOnboarding = "has_completed_onboarding"
        static let autoPauseEnabled = "auto_pause_enabled"
        static let audioCuesEnabled = "audio_cues_enabled"
        static let weeklyDistanceGoal = "weekly_distance_goal_meters"
        static let weeklyVerticalGoal = "weekly_vertical_goal_meters"
        static let lastBackupMillis = "last_backup_millis"
    }

    @ObservationIgnored private let defaults: UserDefaults

    private(set) var athleteName: String
    private(set) var weeklyDistanceGoalMeters: Double
    private(set) var weeklyVerticalGoalMeters: Double
    var useMiles: Bool { didSet { defaults.set(useMiles, forKey: Key.useMiles) } }
    var themeMode: ThemeMode { didSet { defaults.set(themeMode.rawValue, forKey: Key.themeMode) } }
    var appearanceStyle: AppearanceStyle {
        didSet { defaults.set(appearanceStyle.rawValue, forKey: Key.appearanceStyle) }
    }
    var accentColor: AccentColor { didSet { defaults.set(accentColor.rawValue, forKey: Key.accentColor) } }
    var preferredSport: SportType { didSet { defaults.set(preferredSport.rawValue, forKey: Key.preferredSport) } }
    var mapLayer: MapLayer { didSet { defaults.set(mapLayer.rawValue, forKey: Key.mapLayer) } }
    var hasCompletedOnboarding: Bool {
        didSet { defaults.set(hasCompletedOnboarding, forKey: Key.hasCompletedOnboarding) }
    }
    var isAutoPauseEnabled: Bool { didSet { defaults.set(isAutoPauseEnabled, forKey: Key.autoPauseEnabled) } }
    var areAudioCuesEnabled: Bool { didSet { defaults.set(areAudioCuesEnabled, forKey: Key.audioCuesEnabled) } }
    /// 0 if there was no backup yet.
    var lastBackupMillis: Int64 { didSet { defaults.set(lastBackupMillis, forKey: Key.lastBackupMillis) } }

    init(defaults: UserDefaults = .standard) {
        func text(_ key: String) -> String { defaults.string(forKey: key) ?? "" }

        self.defaults = defaults
        athleteName = Self.validName(text(Key.athleteName))
        weeklyDistanceGoalMeters = defaults.object(forKey: Key.weeklyDistanceGoal) as? Double ?? 25_000
        weeklyVerticalGoalMeters = defaults.object(forKey: Key.weeklyVerticalGoal) as? Double ?? 500
        useMiles = defaults.bool(forKey: Key.useMiles)
        themeMode = ThemeMode(rawValue: text(Key.themeMode)) ?? .system
        appearanceStyle = AppearanceStyle(rawValue: text(Key.appearanceStyle)) ?? .liquidGlass
        accentColor = AccentColor(rawValue: text(Key.accentColor)) ?? .lime
        preferredSport = SportType(matching: text(Key.preferredSport))
        mapLayer = MapLayer(rawValue: text(Key.mapLayer)) ?? .standard
        hasCompletedOnboarding = defaults.bool(forKey: Key.hasCompletedOnboarding)
        isAutoPauseEnabled = defaults.object(forKey: Key.autoPauseEnabled) as? Bool ?? true
        areAudioCuesEnabled = defaults.bool(forKey: Key.audioCuesEnabled)
        lastBackupMillis = defaults.object(forKey: Key.lastBackupMillis) as? Int64 ?? 0
    }

    func setAthleteName(_ name: String) {
        athleteName = Self.validName(name)
        defaults.set(athleteName, forKey: Key.athleteName)
    }

    func completeOnboarding(name: String) {
        setAthleteName(name)
        hasCompletedOnboarding = true
    }

    func setWeeklyGoals(distanceMeters: Double, verticalMeters: Double) {
        weeklyDistanceGoalMeters = max(distanceMeters, 1000)
        weeklyVerticalGoalMeters = max(verticalMeters, 50)
        defaults.set(weeklyDistanceGoalMeters, forKey: Key.weeklyDistanceGoal)
        defaults.set(weeklyVerticalGoalMeters, forKey: Key.weeklyVerticalGoal)
    }

    private static func validName(_ name: String) -> String {
        let trimmed = name.trimmingCharacters(in: .whitespacesAndNewlines)
        return trimmed.isEmpty ? NSLocalizedString("Athlete", comment: "") : trimmed
    }
}
