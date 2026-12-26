import SwiftUI

/// The design tokens in `shared/design/tokens.json`, which hold the values of the Android theme.
struct Theme: Decodable {
    static let current: Theme = {
        guard let url = Bundle.main.url(forResource: "tokens", withExtension: "json") else {
            fatalError("tokens.json is not in the app")
        }
        do {
            return try JSONDecoder().decode(Theme.self, from: Data(contentsOf: url))
        } catch {
            fatalError("tokens.json is not readable: \(error)")
        }
    }()

    let colors: Colors
    let brand: Brand
    /// By the name Android stores.
    let accents: [String: Accent]
    let map: Map
    let radii: Radii
    let springs: Springs

    /// The roles of the Android colour scheme.
    struct Colors: Decodable {
        let primary: ColorToken
        let onPrimary: ColorToken
        let primaryContainer: ColorToken
        let onPrimaryContainer: ColorToken
        let secondary: ColorToken
        let onSecondary: ColorToken
        let secondaryContainer: ColorToken
        let onSecondaryContainer: ColorToken
        let tertiary: ColorToken
        let onTertiary: ColorToken
        let tertiaryContainer: ColorToken
        let onTertiaryContainer: ColorToken
        let background: ColorToken
        let onBackground: ColorToken
        let surface: ColorToken
        let onSurface: ColorToken
        let surfaceVariant: ColorToken
        let onSurfaceVariant: ColorToken
        let outline: ColorToken
        let outlineVariant: ColorToken
        let surfaceContainerLowest: ColorToken
        let surfaceContainerLow: ColorToken
        let surfaceContainer: ColorToken
        let surfaceContainerHigh: ColorToken
        let surfaceContainerHighest: ColorToken
    }

    struct Brand: Decodable {
        let obsidian: ColorToken
        let voltLime: ColorToken
        let darkSlate: ColorToken
    }

    struct Accent: Decodable {
        let vivid: ColorToken
        let onVivid: ColorToken
        let onLight: ColorToken
    }

    struct Map: Decodable {
        let start: ColorToken
        let finish: ColorToken
        let liveDot: ColorToken
        let routeCore: ColorToken
        let gpsGood: ColorToken
        let gpsWarning: ColorToken
    }

    struct Radii: Decodable {
        let extraSmall: CGFloat
        let small: CGFloat
        let medium: CGFloat
        let large: CGFloat
        let extraLarge: CGFloat
        let squircle: CGFloat
    }

    struct Springs: Decodable {
        let tabChange: SpringToken
        let iconBounce: SpringToken
        let detailOpen: SpringToken
        let detailClose: SpringToken
    }

    /// Written as `"#RRGGBB"`, or as one such text each for `light` and `dark`.
    struct ColorToken: Decodable {
        let light: UInt32
        let dark: UInt32

        /// Follows light and dark mode.
        var color: Color { Color(uiColor: uiColor) }

        var uiColor: UIColor {
            UIColor { [light, dark] traits in
                let value = traits.userInterfaceStyle == .dark ? dark : light
                return UIColor(
                    red: CGFloat(value >> 16 & 0xFF) / 255, green: CGFloat(value >> 8 & 0xFF) / 255,
                    blue: CGFloat(value & 0xFF) / 255, alpha: 1
                )
            }
        }

        private enum CodingKeys: CodingKey {
            case light, dark
        }

        init(from decoder: any Decoder) throws {
            if let container = try? decoder.container(keyedBy: CodingKeys.self) {
                light = try Self.value(container.decode(String.self, forKey: .light), decoder)
                dark = try Self.value(container.decode(String.self, forKey: .dark), decoder)
            } else {
                light = try Self.value(decoder.singleValueContainer().decode(String.self), decoder)
                dark = light
            }
        }

        private static func value(_ text: String, _ decoder: any Decoder) throws -> UInt32 {
            guard text.count == 7, text.hasPrefix("#"), let value = UInt32(text.dropFirst(), radix: 16) else {
                throw DecodingError.dataCorrupted(
                    .init(codingPath: decoder.codingPath, debugDescription: "\(text) is not a colour")
                )
            }
            return value
        }
    }

    struct SpringToken: Decodable {
        let response: Double
        let damping: Double

        var animation: Animation { .spring(response: response, dampingFraction: damping) }
    }
}
