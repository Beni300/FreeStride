import XCTest

/// The tests run inside the app, so `Bundle.main` is the app itself.
final class AppConfigurationTests: XCTestCase {
    func testBackgroundLocationAndDeepLinkAreDeclared() throws {
        let info = try XCTUnwrap(Bundle.main.infoDictionary)
        XCTAssertEqual(info["UIBackgroundModes"] as? [String], ["location"])
        XCTAssertNotNil(info["NSLocationWhenInUseUsageDescription"])

        let urlTypes = try XCTUnwrap(info["CFBundleURLTypes"] as? [[String: Any]])
        XCTAssertEqual(urlTypes.first?["CFBundleURLSchemes"] as? [String], ["freestride"])
    }

    func testPrivacyManifestAndWidgetsAreBundled() throws {
        XCTAssertNotNil(Bundle.main.url(forResource: "PrivacyInfo", withExtension: "xcprivacy"))
        let plugIns = try XCTUnwrap(Bundle.main.builtInPlugInsURL)
        let extensions = try FileManager.default.contentsOfDirectory(atPath: plugIns.path)
        XCTAssertTrue(extensions.contains("FreeStrideWidgets.appex"), "found \(extensions)")
    }

    /// Its licence demands that the text comes with the app.
    func testLicenceOfTheMapLibraryIsBundled() {
        XCTAssertNotNil(Bundle.main.url(forResource: "MapLibre-License", withExtension: "txt"))
    }

    func testTheAppHasAnIcon() throws {
        let icons = try XCTUnwrap(Bundle.main.object(forInfoDictionaryKey: "CFBundleIcons") as? [String: Any])
        XCTAssertNotNil(icons["CFBundlePrimaryIcon"])
    }

    /// Texts that Android does not have, and the questions that iOS asks.
    func testTextsOfIOSAreInHungarian() throws {
        let path = try XCTUnwrap(Bundle.main.path(forResource: "hu", ofType: "lproj"))
        let bundle = try XCTUnwrap(Bundle(path: path))
        XCTAssertEqual(bundle.localizedString(forKey: "Morning Run", value: nil, table: nil), "Reggeli futás")
        for key in ["NSLocationWhenInUseUsageDescription", "RecordWorkout"] {
            let text = bundle.localizedString(forKey: key, value: "missing", table: "InfoPlist")
            XCTAssertNotEqual(text, "missing", key)
        }
    }

    func testEveryLanguageIsBundled() throws {
        let languages = Bundle.main.localizations.filter { $0 != "Base" }
        XCTAssertEqual(languages.count, 51, "found \(languages.sorted())")
        for language in languages {
            let path = try XCTUnwrap(Bundle.main.path(forResource: language, ofType: "lproj"), language)
            let bundle = try XCTUnwrap(Bundle(path: path), language)
            XCTAssertNotEqual(bundle.localizedString(forKey: "nav_feed", value: "missing", table: nil), "missing", language)

            let runs = bundle.localizedString(forKey: "runs_count", value: "missing", table: nil)
            let text = String(format: runs, locale: Locale(identifier: language), 7)
            XCTAssertNotEqual(text, "missing", language)
            XCTAssertFalse(text.contains("%"), "\(language): \(text)")
        }
    }

    func testPluralsAndPlaceholders() {
        let english = Locale(identifier: "en")
        let runs = NSLocalizedString("runs_count", comment: "")
        XCTAssertEqual(String(format: runs, locale: english, 1), "1 run")
        XCTAssertEqual(String(format: runs, locale: english, 2), "2 runs")
        let cue = NSLocalizedString("tts_ski_run_cue", comment: "")
        XCTAssertEqual(String(format: cue, locale: english, 3, "120 m"), "Run 3 complete. Vertical drop 120 m.")
    }
}
