import SwiftUI

/// The colours of the chosen accent. Every fixed one keeps at least 4.5:1 in all three roles (see `ThemeTests`).
struct AccentPalette: Equatable, Sendable {
    /// Fills, map lines, and text or icons on dark surfaces.
    let vivid: UIColor
    /// Text and icons on `vivid`.
    let onVivid: UIColor
    /// Text and icons on light surfaces, where `vivid` is unreadable.
    let onLight: UIColor

    var fill: Color { Color(uiColor: vivid) }
    var onFill: Color { Color(uiColor: onVivid) }
    /// Text, icons and lines on the background of the app, in light and dark mode.
    var primary: Color {
        Color(uiColor: UIColor { [vivid, onLight] in $0.userInterfaceStyle == .dark ? vivid : onLight })
    }

    static let lime = AccentColor.lime.palette
}

extension AccentColor {
    var palette: AccentPalette {
        guard let accent = Theme.current.accents[rawValue] else {
            let dark = UITraitCollection(userInterfaceStyle: .dark)
            var (red, green, blue): (CGFloat, CGFloat, CGFloat) = (0, 0, 0)
            UIColor.systemBlue.resolvedColor(with: UITraitCollection(userInterfaceStyle: .light))
                .getRed(&red, green: &green, blue: &blue, alpha: nil)
            return AccentPalette(
                vivid: .systemBlue.resolvedColor(with: dark), onVivid: Theme.current.brand.obsidian.uiColor,
                // The colour itself is too light for text
                onLight: UIColor(red: red * 0.6, green: green * 0.6, blue: blue * 0.6, alpha: 1)
            )
        }
        return AccentPalette(
            vivid: accent.vivid.uiColor, onVivid: accent.onVivid.uiColor, onLight: accent.onLight.uiColor
        )
    }

    var title: LocalizedStringKey {
        switch self {
        case .lime: "accent_lime"
        case .orange: "accent_strava_orange"
        case .electricBlue: "accent_electric_blue"
        case .coral: "accent_coral"
        case .purple: "accent_purple"
        case .dynamic: "label_theme_system"
        }
    }
}

extension EnvironmentValues {
    @Entry var accent = AccentPalette.lime
}

extension UIColor {
    /// `#RRGGBB`, for map styles.
    var hex: String {
        var (red, green, blue): (CGFloat, CGFloat, CGFloat) = (0, 0, 0)
        getRed(&red, green: &green, blue: &blue, alpha: nil)
        let parts = [red, green, blue].map { Int((min(max($0, 0), 1) * 255).rounded()) }
        return String(format: "#%02X%02X%02X", parts[0], parts[1], parts[2])
    }
}

/// The whole app changes its colour on tap, so the screen itself is the preview.
struct AccentPicker: View {
    @Binding var selection: AccentColor

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 88), alignment: .top)], spacing: 16) {
            ForEach(AccentColor.allCases, id: \.self) { accent in
                let palette = accent.palette
                Button { selection = accent } label: {
                    VStack(spacing: 6) {
                        Circle()
                            .fill(palette.fill)
                            .frame(width: 36, height: 36)
                            .overlay {
                                if accent == selection {
                                    Image(systemName: "checkmark").font(.headline).foregroundStyle(palette.onFill)
                                }
                            }
                            .padding(4)
                            .overlay {
                                Circle().strokeBorder(accent == selection ? Color.primary : .clear, lineWidth: 2)
                            }
                        Text(accent.title)
                            .font(.caption)
                            .multilineTextAlignment(.center)
                            .foregroundStyle(Color.primary)
                    }
                    .frame(maxWidth: .infinity)
                    .contentShape(.rect)
                }
                // Without a style, a row of a form takes all taps for one button
                .buttonStyle(.plain)
                .accessibilityAddTraits(accent == selection ? .isSelected : [])
            }
        }
        .padding(.vertical, 8)
    }
}
