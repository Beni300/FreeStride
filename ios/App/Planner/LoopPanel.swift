import FreeStrideCore
import SwiftUI

/// Start, length, climb and surface of loops to look for.
struct LoopPanel: View {
    private static let maxClimbMeters = 5000.0

    let draft: RouteDraft
    let useMiles: Bool
    let maxHeight: CGFloat
    let hasStart: Bool
    /// Nil while the position is unknown.
    let startHere: (@MainActor () -> Void)?
    let create: @MainActor (LoopTarget, RoutePreferences) -> Void
    let close: @MainActor () -> Void

    @State private var distanceText: String
    @State private var climbText: String
    @State private var preferences: RoutePreferences
    @FocusState private var isTyping: Bool

    init(
        draft: RouteDraft, useMiles: Bool, maxHeight: CGFloat, hasStart: Bool, startHere: (@MainActor () -> Void)?,
        create: @escaping @MainActor (LoopTarget, RoutePreferences) -> Void, close: @escaping @MainActor () -> Void
    ) {
        self.draft = draft
        self.useMiles = useMiles
        self.maxHeight = maxHeight
        self.hasStart = hasStart
        self.startHere = startHere
        self.create = create
        self.close = close
        let distance = (draft.loop?.distanceMeters ?? 10_000) / WorkoutFormat.metersPerUnit(useMiles: useMiles)
        _distanceText = State(initialValue: Self.text(distance, decimals: 2))
        _climbText = State(initialValue: draft.loop?.climbMeters.map {
            Self.text(useMiles ? $0 * WorkoutFormat.feetPerMeter : $0, decimals: 0)
        } ?? "")
        _preferences = State(initialValue: draft.preferences.offered(for: draft.sport, isLoop: true))
    }

    private var range: ClosedRange<Double> {
        let unit = WorkoutFormat.metersPerUnit(useMiles: useMiles)
        return (LoopPlanning.minDistanceMeters / unit).rounded(.up)
            ... (LoopPlanning.maxDistanceMeters(for: draft.sport) / unit).rounded(.down)
    }

    private var distance: Double? {
        Self.number(distanceText).flatMap { range.contains($0) ? $0 : nil }
    }

    private var climbMeters: Double? {
        Self.number(climbText).map { useMiles ? $0 / WorkoutFormat.feetPerMeter : $0 }
            .flatMap { $0 <= Self.maxClimbMeters ? $0 : nil }
    }

    private var isClimbValid: Bool { climbText.allSatisfy(\.isWhitespace) || climbMeters != nil }

    var body: some View {
        VStack(spacing: 10) {
            HStack {
                Text("action_create_loop").font(.headline).accessibilityAddTraits(.isHeader)
                Spacer()
                CloseButton(action: close)
            }
            FittingScroll(maxHeight: maxHeight - 150) {
                VStack(alignment: .leading, spacing: 12) {
                    Text("loop_start_hint").font(.footnote).foregroundStyle(.secondary)
                    if let startHere {
                        Button(action: startHere) { wideLabel("action_start_from_location", icon: "location") }
                            .buttonStyle(.plain)
                    }
                    HStack(alignment: .top, spacing: 12) {
                        field(
                            "label_distance", unit: WorkoutFormat.distanceUnit(useMiles: useMiles), text: $distanceText,
                            isValid: distance != nil,
                            hint: "\(range.lowerBound.formatted())–\(range.upperBound.formatted())"
                        )
                        field(
                            "label_climb_target", unit: WorkoutFormat.elevationUnit(useMiles: useMiles),
                            text: $climbText, isValid: isClimbValid
                        )
                    }
                    Slider(
                        value: Binding { distance ?? range.lowerBound } set: { distanceText = Self.text($0, decimals: 0) },
                        in: range
                    ) {
                        Text("label_distance")
                    }
                    SurfaceChoice(sport: draft.sport, isLoop: true, preferences: $preferences).font(.subheadline)
                }
            }
            Button {
                guard let distance else { return }
                let meters = distance * WorkoutFormat.metersPerUnit(useMiles: useMiles)
                create(LoopTarget(distanceMeters: meters, climbMeters: climbMeters), preferences)
            } label: {
                Text("action_create_loop").frame(maxWidth: .infinity)
            }
            .buttonStyle(ProminentButtonStyle())
            .disabled(!hasStart || distance == nil || !isClimbValid)
        }
        .plannerPanel()
        .toolbar {
            // The number pad has no key for this
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                Button { isTyping = false } label: { Image(systemName: "keyboard.chevron.compact.down") }
                    .accessibilityLabel("Hide Keyboard")
            }
        }
    }

    private func field(
        _ title: LocalizedStringKey, unit: String, text: Binding<String>, isValid: Bool, hint: String? = nil
    ) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.caption).foregroundStyle(.secondary)
            HStack {
                TextField(title, text: Binding { text.wrappedValue } set: { text.wrappedValue = String($0.prefix(6)) }, prompt: Text(verbatim: ""))
                    .keyboardType(.decimalPad)
                    .focused($isTyping)
                Text(verbatim: unit).foregroundStyle(.secondary)
            }
            .padding(.horizontal, 12)
            .frame(minHeight: 44)
            .background(.quaternary, in: .rect(cornerRadius: Theme.current.radii.small))
            .overlay {
                RoundedRectangle(cornerRadius: Theme.current.radii.small)
                    .strokeBorder(isValid ? .clear : .red, lineWidth: 1.5)
            }
            if let hint, !isValid { Text(verbatim: hint).font(.caption).foregroundStyle(.red) }
        }
        .frame(maxWidth: .infinity)
    }

    /// In the digits of the user, without a separator for thousands.
    private static func text(_ value: Double, decimals: Int) -> String {
        value.formatted(.number.grouping(.never).precision(.fractionLength(0...decimals)))
    }

    /// Reads digits of every script and any decimal sign; nil when the text is no number.
    static func number(_ text: String) -> Double? {
        var plain = ""
        for character in text.trimmingCharacters(in: .whitespaces) {
            if let digit = character.wholeNumberValue, (0...9).contains(digit) {
                plain += "\(digit)"
            } else if [".", ",", "٫"].contains(character) {
                plain += "."
            } else {
                return nil
            }
        }
        return Double(plain)
    }
}
