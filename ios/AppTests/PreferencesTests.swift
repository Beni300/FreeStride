import XCTest
@testable import FreeStride

@MainActor
final class PreferencesTests: XCTestCase {
    private func emptyDefaults() throws -> UserDefaults {
        let name = "PreferencesTests"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defaults.removePersistentDomain(forName: name)
        return defaults
    }

    func testDefaultsAreThoseOfAndroid() throws {
        let preferences = Preferences(defaults: try emptyDefaults())
        XCTAssertEqual(preferences.athleteName, "Athlete")
        XCTAssertFalse(preferences.useMiles)
        XCTAssertEqual(preferences.themeMode, .system)
        XCTAssertEqual(preferences.appearanceStyle, .liquidGlass, "Android starts with the standard style")
        XCTAssertEqual(preferences.accentColor, .lime)
        XCTAssertEqual(preferences.preferredSport, .run)
        XCTAssertEqual(preferences.mapLayer, .standard)
        XCTAssertFalse(preferences.hasCompletedOnboarding)
        XCTAssertTrue(preferences.isAutoPauseEnabled)
        XCTAssertFalse(preferences.areAudioCuesEnabled)
        XCTAssertEqual(preferences.weeklyDistanceGoalMeters, 25_000)
        XCTAssertEqual(preferences.weeklyVerticalGoalMeters, 500)
        XCTAssertEqual(preferences.lastBackupMillis, 0)
    }

    func testChangesAreSaved() throws {
        let defaults = try emptyDefaults()
        let preferences = Preferences(defaults: defaults)
        preferences.setAthleteName("  Mia ")
        preferences.setWeeklyGoals(distanceMeters: 10, verticalMeters: 800)
        preferences.useMiles = true
        preferences.themeMode = .dark
        preferences.appearanceStyle = .frostedGlass
        preferences.accentColor = .coral
        preferences.preferredSport = .snowboard
        preferences.mapLayer = .terrain
        preferences.hasCompletedOnboarding = true
        preferences.isAutoPauseEnabled = false
        preferences.areAudioCuesEnabled = true
        preferences.lastBackupMillis = 1_766_000_000_123

        let reopened = Preferences(defaults: defaults)
        XCTAssertEqual(reopened.athleteName, "Mia")
        XCTAssertEqual(reopened.weeklyDistanceGoalMeters, 1000, "the smallest goal")
        XCTAssertEqual(reopened.weeklyVerticalGoalMeters, 800)
        XCTAssertTrue(reopened.useMiles)
        XCTAssertEqual(reopened.themeMode, .dark)
        XCTAssertEqual(reopened.appearanceStyle, .frostedGlass)
        XCTAssertEqual(reopened.accentColor, .coral)
        XCTAssertEqual(reopened.preferredSport, .snowboard)
        XCTAssertEqual(reopened.mapLayer, .terrain)
        XCTAssertTrue(reopened.hasCompletedOnboarding)
        XCTAssertFalse(reopened.isAutoPauseEnabled)
        XCTAssertTrue(reopened.areAudioCuesEnabled)
        XCTAssertEqual(reopened.lastBackupMillis, 1_766_000_000_123)

        reopened.setAthleteName("  ")
        XCTAssertEqual(reopened.athleteName, "Athlete")
        defaults.set("NEON", forKey: "theme_mode")
        XCTAssertEqual(Preferences(defaults: defaults).themeMode, .system, "unknown values")
        defaults.set("GONE", forKey: "accent_color")
        XCTAssertEqual(Preferences(defaults: defaults).accentColor, .lime)
    }
}
