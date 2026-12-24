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
}
