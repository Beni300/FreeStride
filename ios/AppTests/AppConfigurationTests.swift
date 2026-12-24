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

    /// The simulator runs in English, so this only passes if the app does not follow the language of the device.
    func testTheAppIsInHungarian() throws {
        XCTAssertEqual(Bundle.main.localizations.filter { $0 != "Base" }, ["hu"])
        XCTAssertEqual(Bundle.main.preferredLocalizations, ["hu"])
        XCTAssertEqual(NSLocalizedString("nav_record", comment: ""), "Rögzítés")
        XCTAssertEqual(NSLocalizedString("onboarding_subtitle", comment: ""), "Állítsuk be a profilod")
        // Android does not have this one
        XCTAssertEqual(NSLocalizedString("Morning Run", comment: ""), "Reggeli futás")

        let question = Bundle.main.object(forInfoDictionaryKey: "NSLocationWhenInUseUsageDescription") as? String
        XCTAssertTrue(try XCTUnwrap(question).hasPrefix("A FreeStride a helyzeted alapján"))
    }

    /// They are the same in every language, but must not be missing.
    func testTheMapSourcesAreNamed() {
        for key in ["attribution_osm", "attribution_esri", "attribution_opentopo", "attribution_flyover"] {
            XCTAssertTrue(NSLocalizedString(key, comment: "").contains("©"), key)
        }
    }

    func testPluralsAndPlaceholders() {
        let hungarian = Locale(identifier: "hu")
        let runs = String(format: NSLocalizedString("runs_count", comment: ""), locale: hungarian, 7)
        XCTAssertTrue(runs.contains("7"), runs)
        XCTAssertFalse(runs.contains("%"), runs)
        let cue = NSLocalizedString("tts_ski_run_cue", comment: "")
        XCTAssertEqual(
            String(format: cue, locale: hungarian, 3, "120 m"), "3. lesiklás kész. Szintcsökkenés 120 m."
        )
    }
}
