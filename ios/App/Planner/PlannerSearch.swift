import FreeStrideCore
import SwiftUI

struct PlaceSearchField: View {
    @Binding var query: String
    @Binding var isSearching: Bool
    let isLoading: Bool
    let clear: @MainActor () -> Void
    @FocusState private var isFocused: Bool

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass").foregroundStyle(.secondary).accessibilityHidden(true)
            TextField("route_search_hint", text: $query)
                .focused($isFocused)
                .submitLabel(.search)
                .autocorrectionDisabled()
            if isLoading { ProgressView() }
            if !query.isEmpty {
                Button(action: clear) {
                    Image(systemName: "xmark.circle.fill").foregroundStyle(.secondary).frame(width: 32, height: 44)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("action_clear")
            }
        }
        .padding(.horizontal, 12)
        .frame(minHeight: 44)
        .glass(.capsule, .panel)
        .onChange(of: isFocused) {
            if isFocused { isSearching = true }
        }
    }
}

struct PlaceResultList: View {
    let results: PlaceResults
    let pick: @MainActor (Place) -> Void

    var body: some View {
        if results.status == .failed || results.status == .done || !results.places.isEmpty {
            FittingScroll(maxHeight: 300) {
                VStack(alignment: .leading, spacing: 0) {
                    if results.status == .failed {
                        Text("route_search_failed").padding(.vertical, 8)
                    } else if results.places.isEmpty {
                        Text("route_search_empty").padding(.vertical, 8)
                    }
                    ForEach(results.places, id: \.self) { place in
                        Button { pick(place) } label: {
                            PlaceText(place: place)
                                .frame(maxWidth: .infinity, minHeight: 48, alignment: .leading)
                                .contentShape(.rect)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .plannerPanel()
        }
    }
}

private struct PlaceText: View {
    let place: Place

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(verbatim: place.name).font(.subheadline.weight(.bold))
            if !place.detail.isEmpty {
                Text(verbatim: place.detail).font(.caption).foregroundStyle(.secondary)
            }
        }
        .lineLimit(1)
        .accessibilityElement(children: .combine)
    }
}

/// What to do with a place that was found.
struct PlaceCard: View {
    let place: Place
    let canAddStop: Bool
    let canSetDestination: Bool
    /// While a loop is set up, a place can only be its start.
    let isLoopStart: Bool
    let start: @MainActor () -> Void
    let stop: @MainActor () -> Void
    let destination: @MainActor () -> Void
    let close: @MainActor () -> Void

    var body: some View {
        VStack(spacing: 8) {
            HStack {
                PlaceText(place: place).frame(maxWidth: .infinity, alignment: .leading)
                CloseButton(action: close)
            }
            // Under each other: translated labels are too long for one row
            if !isLoopStart {
                button("action_set_destination", isFilled: true, destination).disabled(!canSetDestination)
            }
            if canAddStop {
                button("action_add_stop", isFilled: false, stop)
            }
            button("action_set_start", isFilled: isLoopStart, start)
        }
        .plannerPanel()
    }

    private func button(
        _ title: LocalizedStringKey, isFilled: Bool, _ action: @escaping @MainActor () -> Void
    ) -> some View {
        Button {
            action()
            close()
        } label: {
            Text(title).frame(maxWidth: .infinity)
        }
        .buttonStyle(ProminentButtonStyle(isFilled: isFilled))
    }
}
