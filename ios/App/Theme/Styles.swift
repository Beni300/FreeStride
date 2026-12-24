import FreeStrideCore
import SwiftUI

/// The main action of a screen, or an equally large one beside it that is not filled with colour.
struct ProminentButtonStyle: ButtonStyle {
    var isFilled = true
    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.headline)
            .multilineTextAlignment(.center)
            .padding(.horizontal, 24)
            .padding(.vertical, 14)
            .foregroundStyle(isFilled ? Theme.current.brand.obsidian.color : .primary)
            .background(
                isFilled ? AnyShapeStyle(Theme.current.brand.voltLime.color) : AnyShapeStyle(.quaternary), in: .capsule
            )
            .opacity(isEnabled ? (configuration.isPressed ? 0.7 : 1) : 0.4)
    }
}

extension ThemeMode {
    /// Nil follows the device.
    var colorScheme: ColorScheme? {
        switch self {
        case .system: nil
        case .light: .light
        case .dark: .dark
        }
    }
}

extension SportType {
    var title: LocalizedStringKey {
        switch self {
        case .run: "sport_run"
        case .ride: "sport_ride"
        case .walk: "sport_walk"
        case .hike: "sport_hike"
        case .ski: "sport_ski"
        case .snowboard: "sport_snowboard"
        }
    }

    var icon: String {
        switch self {
        case .run: "figure.run"
        case .ride: "figure.outdoor.cycle"
        case .walk: "figure.walk"
        case .hike: "figure.hiking"
        case .ski: "figure.skiing.downhill"
        case .snowboard: "figure.snowboarding"
        }
    }
}
