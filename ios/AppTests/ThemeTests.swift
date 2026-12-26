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

    /// The numbers of Android's `AccentPaletteTest`.
    func testEveryAccentIsReadableInEachRole() {
        let theme = Theme.current
        let light = UITraitCollection(userInterfaceStyle: .light)
        for accent in AccentColor.allCases {
            let palette = accent.palette
            let pairs = [
                (palette.onVivid, palette.vivid), (palette.vivid, theme.brand.obsidian.uiColor),
                (palette.vivid, theme.brand.darkSlate.uiColor),
                (palette.onLight, theme.colors.background.uiColor.resolvedColor(with: light)),
                (palette.onLight, theme.colors.surfaceContainerHighest.uiColor.resolvedColor(with: light)),
                (.white, palette.onLight),
            ]
            for (index, (text, ground)) in pairs.enumerated() {
                XCTAssertGreaterThanOrEqual(contrast(text, ground), 4.5, "\(accent) in role \(index)")
            }
        }
        XCTAssertEqual(AccentColor.lime.palette.vivid.hex, "#C6FF00")
    }

    func testTheInkFollowsTheMapWithoutFlickering() {
        XCTAssertTrue(MapLuminance.isLight(0.8, before: nil))
        XCTAssertFalse(MapLuminance.isLight(0.05, before: nil))
        XCTAssertTrue(MapLuminance.isLight(0.23, before: true))
        XCTAssertFalse(MapLuminance.isLight(0.23, before: false))
    }

    func testTheMapIsMeasuredWhereTheControlIs() throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        let window = UIWindow(windowScene: scene)
        window.rootViewController = UIViewController()
        window.isHidden = false
        defer { window.isHidden = true }
        let map = UIView(frame: CGRect(x: 0, y: 0, width: 240, height: 400))
        map.backgroundColor = .black
        let top = UIView(frame: CGRect(x: 0, y: 0, width: 240, height: 200))
        top.backgroundColor = .white
        map.addSubview(top)
        window.addSubview(map)
        RunLoop.main.run(until: Date(timeIntervalSinceNow: 0.2))
        let luminance = MapLuminance()
        XCTAssertNil(luminance.average(in: CGRect(x: 10, y: 10, width: 44, height: 44)))
        luminance.update(from: map)
        XCTAssertGreaterThan(luminance.average(in: CGRect(x: 10, y: 10, width: 44, height: 44)) ?? 0, 0.9)
        XCTAssertLessThan(luminance.average(in: CGRect(x: 10, y: 340, width: 44, height: 44)) ?? 1, 0.1)
        XCTAssertNil(luminance.average(in: CGRect(x: 900, y: 10, width: 44, height: 44)))
    }

    func testReducedTransparencyTurnsGlassOff() {
        XCTAssertEqual(GlassMode(.liquidGlass, reducesTransparency: false), .clear)
        XCTAssertEqual(GlassMode(.frostedGlass, reducesTransparency: false), .frosted)
        for style in AppearanceStyle.allCases {
            XCTAssertEqual(GlassMode(style, reducesTransparency: true), .solid)
        }
    }

    private func contrast(_ one: UIColor, _ other: UIColor) -> Double {
        func luminance(_ color: UIColor) -> Double {
            var parts: (CGFloat, CGFloat, CGFloat) = (0, 0, 0)
            color.getRed(&parts.0, green: &parts.1, blue: &parts.2, alpha: nil)
            func linear(_ value: CGFloat) -> Double {
                value <= 0.04045 ? Double(value) / 12.92 : pow((Double(value) + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * linear(parts.0) + 0.7152 * linear(parts.1) + 0.0722 * linear(parts.2)
        }
        let (first, second) = (luminance(one), luminance(other))
        return (max(first, second) + 0.05) / (min(first, second) + 0.05)
    }

    private func hex(_ color: UIColor, _ style: UIUserInterfaceStyle) -> String {
        var (red, green, blue): (CGFloat, CGFloat, CGFloat) = (0, 0, 0)
        color.resolvedColor(with: UITraitCollection(userInterfaceStyle: style))
            .getRed(&red, green: &green, blue: &blue, alpha: nil)
        return [red, green, blue].map { String(format: "%02X", Int(($0 * 255).rounded())) }.joined()
    }
}
