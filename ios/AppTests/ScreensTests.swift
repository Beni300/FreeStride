import CoreLocation
import FreeStrideCore
import SwiftUI
import XCTest
@testable import FreeStride

/// Checks what the compiler cannot: names that are looked up at runtime, and that every screen can be shown.
@MainActor
final class ScreensTests: XCTestCase {
    private func makePreferences() throws -> Preferences {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "ScreensTests"))
        defaults.removePersistentDomain(forName: "ScreensTests")
        return Preferences(defaults: defaults)
    }

    /// Saves pictures of the view to `ios/Screenshots`, which CI uploads. Fails only by crashing or when a file
    /// cannot be written: whether the pictures look right is for a person to judge.
    /// shortcut: shows only what fits on the screen, scroll down here once something further down needs a look.
    private func takeScreenshots(
        of view: some View, name: String, looks: [String] = ["light", "dark", "large-text", "right-to-left"],
        after seconds: TimeInterval = 0.5
    ) throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        // The simulator can write to the disk of the Mac it runs on
        let folder = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .appending(path: "Screenshots")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for look in looks {
            let window = UIWindow(windowScene: scene)
            window.traitOverrides.userInterfaceStyle = look == "dark" ? .dark : .light
            if look == "large-text" {
                window.traitOverrides.preferredContentSizeCategory = .accessibilityExtraExtraExtraLarge
            }
            if look == "right-to-left" {
                window.traitOverrides.layoutDirection = .rightToLeft
            }
            window.rootViewController = UIHostingController(rootView: view)
            window.isHidden = false
            // Lists and the tab bar are not complete right after the first layout
            RunLoop.main.run(until: Date(timeIntervalSinceNow: seconds))
            let picture = UIGraphicsImageRenderer(bounds: window.bounds).pngData { _ in
                window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
            }
            window.isHidden = true
            try picture.write(to: folder.appending(path: "\(name)-\(look).png"))
        }
    }

    func testEveryScreenCanBeShown() throws {
        let preferences = try makePreferences()
        try takeScreenshots(of: RootView(preferences: preferences, location: LocationUpdates()), name: "onboarding")
        preferences.completeOnboarding(name: "Alex")
        try takeScreenshots(of: RootView(preferences: preferences, location: LocationUpdates()), name: "tabs")
        // With access, the map is shown instead
        for access in LocationAccess.allCases where access != .ready {
            // The tint comes from RootView in the app
            let page = LocationAccessView(access: access) {}.tint(Theme.current.colors.primary.color)
            try takeScreenshots(of: page, name: "location-\(access)")
        }
    }

    /// Needs the network to show streets, but does not fail without it. The map starts in Paris, because the tests
    /// have no access to the location.
    func testTheMapCanBeShown() throws {
        let preferences = try makePreferences()
        let page = RecordView(preferences: preferences).tint(Theme.current.colors.primary.color)
        try takeScreenshots(of: page, name: "record", after: 5)
        for layer in [MapLayer.terrain, .satellite] {
            preferences.mapLayer = layer
            try takeScreenshots(of: page, name: "record-\(layer)", looks: ["light", "dark"], after: 5)
        }
    }

    /// MapLibre shows an empty map if it cannot read the style.
    func testMapStylesAreValidJSON() throws {
        for layer in MapLayer.allCases {
            for isDark in [true, false] {
                XCTAssertNoThrow(try JSONSerialization.jsonObject(with: Data(layer.style(isDark: isDark).utf8)))
            }
        }
    }

    func testImagesExist() {
        let icons: [String] = SportType.allCases.map(\.icon) + MainTab.allCases.map(\.icon)
            + MapLayer.allCases.map(\.icon)
        for icon in icons + ["location.slash", "location", "location.fill", "square.3.stack.3d"] {
            XCTAssertNotNil(UIImage(systemName: icon), icon)
        }
        XCTAssertNotNil(UIImage(named: "Logo"))
    }

    func testCompletingOnboardingIsSaved() throws {
        let preferences = try makePreferences()
        XCTAssertFalse(preferences.hasCompletedOnboarding)
        preferences.completeOnboarding(name: " Alex ")
        let reloaded = Preferences(defaults: try XCTUnwrap(UserDefaults(suiteName: "ScreensTests")))
        XCTAssertTrue(reloaded.hasCompletedOnboarding)
        XCTAssertEqual(reloaded.athleteName, "Alex")
    }

    func testOnlyPreciseLocationIsReady() {
        XCTAssertEqual(LocationAccess(.notDetermined, .fullAccuracy), .notAsked)
        XCTAssertEqual(LocationAccess(.denied, .fullAccuracy), .denied)
        XCTAssertEqual(LocationAccess(.restricted, .fullAccuracy), .denied)
        for status in [CLAuthorizationStatus.authorizedWhenInUse, .authorizedAlways] {
            XCTAssertEqual(LocationAccess(status, .fullAccuracy), .ready)
            XCTAssertEqual(LocationAccess(status, .reducedAccuracy), .approximate)
        }
    }

    func testThePreciseLocationQuestionHasItsExplanation() throws {
        let key = "NSLocationTemporaryUsageDescriptionDictionary"
        let texts = try XCTUnwrap(Bundle.main.object(forInfoDictionaryKey: key) as? [String: String])
        XCTAssertNotNil(texts[LocationUpdates.purposeKey])
    }
}
