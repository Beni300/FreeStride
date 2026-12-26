import SwiftUI

enum GlassMode {
    case solid, frosted, clear

    /// iOS users who reduce transparency get none, whatever the style.
    init(_ style: AppearanceStyle, reducesTransparency: Bool) {
        switch style {
        case .standard: self = .solid
        case .liquidGlass: self = reducesTransparency ? .solid : .clear
        case .frostedGlass: self = reducesTransparency ? .solid : .frosted
        }
    }
}

enum GlassRole {
    /// Small controls over the map. On clear glass their ink follows the map behind them.
    case control
    /// The same, filled with the accent.
    case selected
    /// Large panels with small text, which need a denser tint.
    case panel
}

extension EnvironmentValues {
    @Entry var appearanceStyle = AppearanceStyle.liquidGlass
    /// Set by screens that have a map behind their controls.
    @Entry var mapLuminance: MapLuminance?
}

extension View {
    /// The background of everything that floats over a map, in the chosen style. It is the same on every version
    /// and with every system setting for glass, because the tints are the app's own.
    func glass(_ shape: some InsettableShape, _ role: GlassRole = .control) -> some View {
        modifier(GlassModifier(shape: shape, role: role))
    }
}

private struct GlassModifier<Outline: InsettableShape>: ViewModifier {
    let shape: Outline
    let role: GlassRole

    @Environment(\.appearanceStyle) private var style
    @Environment(\.accessibilityReduceTransparency) private var reducesTransparency
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accent) private var accent
    @Environment(\.mapLuminance) private var luminance
    @State private var frame = CGRect.zero
    /// Nil until the map was looked at.
    @State private var isMapLight: Bool?

    func body(content: Content) -> some View {
        let mode = GlassMode(style, reducesTransparency: reducesTransparency)
        let followsMap = mode == .clear && role != .panel
        let isDark = followsMap ? isMapLight.map { !$0 } ?? (colorScheme == .dark) : colorScheme == .dark
        content
            .foregroundStyle(Color.primary)
            // Keeps glyphs apart from streets of their own colour
            .shadow(
                color: followsMap ? (isDark ? Color.black.opacity(0.55) : .white.opacity(0.6)) : .clear, radius: 2,
                y: isDark ? 1 : 0
            )
            .background { background(mode, isDark: isDark) }
            .modifier(SystemGlass(shape: shape, isOn: mode == .clear))
            .environment(\.colorScheme, isDark ? .dark : .light)
            .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { frame = $0 }
            .onChange(of: followsMap ? luminance?.average(in: frame) : nil, initial: true) { _, average in
                isMapLight = average.map { MapLuminance.isLight($0, before: isMapLight) }
                print("LUMINANCE ink \(frame) \(average ?? -1) \(String(describing: isMapLight))") // TEMPORARY
            }
    }

    @ViewBuilder
    private func background(_ mode: GlassMode, isDark: Bool) -> some View {
        let obsidian = Theme.current.brand.obsidian.color
        let accentTint = accent.fill.opacity(isDark || mode != .clear ? 0.32 : 0.72)
        ZStack {
            switch mode {
            case .solid:
                shape.fill(Theme.current.colors.surfaceContainerHigh.color)
                    .shadow(color: .black.opacity(0.18), radius: 5, y: 2)
            case .frosted:
                shape.fill(.regularMaterial)
                shape.fill(isDark ? obsidian.opacity(0.5) : .white.opacity(0.7))
            case .clear:
                if #unavailable(iOS 26.0) {
                    shape.fill(.ultraThinMaterial).opacity(0.5)
                }
                if role == .panel {
                    shape.fill(isDark ? obsidian.opacity(0.62) : .white.opacity(0.78))
                } else if role == .control {
                    shape.fill(isDark ? obsidian.opacity(0.14) : .white.opacity(0.22))
                }
            }
            if role == .selected { shape.fill(accentTint) }
            if mode != .solid {
                shape.strokeBorder(
                    LinearGradient(
                        colors: isDark
                            ? [.white.opacity(0.28), .white.opacity(0.06)]
                            : [.white.opacity(0.82), .black.opacity(0.10)],
                        startPoint: .topLeading, endPoint: .bottomTrailing
                    ),
                    lineWidth: 1
                )
            }
        }
    }
}

/// The lens of iOS 26, without the tint that the system would choose.
private struct SystemGlass<Outline: Shape>: ViewModifier {
    let shape: Outline
    let isOn: Bool

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *), isOn {
            content.glassEffect(.clear, in: shape)
        } else {
            content
        }
    }
}
