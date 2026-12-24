import FreeStrideCore
import SwiftUI

/// One figure with its name.
struct Metric: View {
    let title: LocalizedStringKey
    let value: String
    var font = Font.title2.weight(.bold)

    var body: some View {
        VStack(spacing: 2) {
            Text(verbatim: value)
                .font(font.monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.5)
            Text(title)
                .font(.caption)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }
}

/// Figures side by side, or one below the other when the text is very large.
struct MetricRow<Content: View>: View {
    @ViewBuilder let content: Content
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        let layout = textSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(spacing: 12))
            : AnyLayout(HStackLayout(alignment: .top, spacing: 8))
        layout { content }
    }
}
