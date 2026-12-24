import SwiftUI
import XCTest
@testable import FreeStride

@MainActor
final class ThemeTests: XCTestCase {
    func testTokensAreReadAndFollowDarkMode() {
        let theme = Theme.current
        XCTAssertEqual(theme.radii.squircle, 24)
        XCTAssertEqual(theme.springs.iconBounce.damping, 0.5)

        let primary = theme.colors.primary.uiColor
        XCTAssertEqual(hex(primary, .light), "FF4D1C")
        XCTAssertEqual(hex(primary, .dark), "FF7A4D")
        XCTAssertEqual(hex(theme.brand.voltLime.uiColor, .light), "C6FF00")
        XCTAssertEqual(hex(theme.brand.voltLime.uiColor, .dark), "C6FF00")
    }

    private func hex(_ color: UIColor, _ style: UIUserInterfaceStyle) -> String {
        var (red, green, blue): (CGFloat, CGFloat, CGFloat) = (0, 0, 0)
        color.resolvedColor(with: UITraitCollection(userInterfaceStyle: style))
            .getRed(&red, green: &green, blue: &blue, alpha: nil)
        return [red, green, blue].map { String(format: "%02X", Int(($0 * 255).rounded())) }.joined()
    }
}
