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

    /// Lays the view out in the dark, right-to-left and in the largest text size. Fails only by crashing: it
    /// cannot tell whether the result looks right.
    private func show(_ view: some View) {
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 375, height: 667))
        window.windowScene = UIApplication.shared.connectedScenes.first as? UIWindowScene
        let host = UIHostingController(rootView: view)
        window.traitOverrides.userInterfaceStyle = .dark
        window.traitOverrides.layoutDirection = .rightToLeft
        window.traitOverrides.preferredContentSizeCategory = .accessibilityExtraExtraExtraLarge
        window.rootViewController = host
        window.isHidden = false
        window.layoutIfNeeded()
        host.view.layoutIfNeeded()
        window.isHidden = true
    }

    func testEveryScreenCanBeShown() throws {
        let preferences = try makePreferences()
        show(RootView(preferences: preferences, location: LocationUpdates()))
        preferences.completeOnboarding(name: "Alex")
        show(RootView(preferences: preferences, location: LocationUpdates()))
        for access in LocationAccess.allCases {
            show(LocationAccessView(access: access) {})
        }
    }

    func testImagesExist() {
        let icons: [String] = SportType.allCases.map(\.icon) + MainTab.allCases.map(\.icon)
        for icon in icons + ["location.slash"] {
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
