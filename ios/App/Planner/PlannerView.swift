import FreeStrideCore
import SwiftUI

/// The route planner, over the Record screen.
struct PlannerView: View {
    let planner: RoutePlanner
    @Bindable var preferences: Preferences
    let follow: @MainActor ([RouteLeg], SportType) -> Void

    @Environment(\.dismiss) private var dismiss
    @Environment(\.verticalSizeClass) private var height
    @State private var luminance = MapLuminance()
    @State private var isFollowing = true
    @State private var isSearching = false
    @State private var query = ""
    @State private var isDrawing = false
    @State private var isLooping = false
    @State private var place: Place?
    @State private var selected: Int?
    /// The finger on the elevation profile, 0 to 1.
    @State private var scrub: Double?
    @State private var covered = (top: CGFloat(0), bottom: CGFloat(0))
    @State private var center: Coordinate?
    @State private var showsRoutes = false
    @State private var showsOptions = false
    @State private var isLeaving = false
    @State private var isNaming = false
    @State private var name = ""

    private var state: PlannerState { planner.state }

    var body: some View {
        GeometryReader { area in
            ZStack {
                map.ignoresSafeArea()
                // In landscape there is no room below each other
                let isLow = height == .compact
                let layout = isLow
                    ? AnyLayout(HStackLayout(alignment: .top, spacing: 12)) : AnyLayout(VStackLayout(spacing: 10))
                layout {
                    header
                        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { covered.top = $0 }
                    if !isLow { Spacer(minLength: 0) }
                    if !isSearching {
                        VStack(alignment: .trailing, spacing: 10) {
                            MapAttribution(text: preferences.mapLayer.attribution)
                            panel(maxHeight: isLow ? area.size.height - 50 : area.size.height * 0.6)
                        }
                        .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { covered.bottom = isLow ? 0 : $0 }
                        .frame(maxWidth: isLow ? 340 : nil, maxHeight: isLow ? .infinity : nil, alignment: .bottomTrailing)
                    }
                }
                .padding(.horizontal)
                .padding(.vertical, 10)
                .frame(maxWidth: isLow ? .infinity : 560, maxHeight: .infinity, alignment: .top)
            }
        }
        .environment(\.mapLuminance, luminance)
        // Larger text would leave no room for the map
        .dynamicTypeSize(...DynamicTypeSize.accessibility1)
        .preferredColorScheme(preferences.mapLayer == .satellite ? .dark : preferences.themeMode.colorScheme)
        .sheet(isPresented: $showsOptions) {
            RouteOptionsView(planner: planner)
        }
        .sheet(isPresented: $showsRoutes) {
            SavedRoutesView(planner: planner, useMiles: preferences.useMiles) { route in
                follow(RouteCodec.decodeLegs(route.legs), route.sport)
                dismiss()
            }
        }
        .alert("label_route_name", isPresented: $isNaming) {
            TextField("label_route_name", text: $name)
            Button("action_save") {
                Task {
                    // Then shows the stored route, with share and export at hand
                    if await planner.save(name: name) { showsRoutes = true }
                }
            }
            .disabled(name.allSatisfy(\.isWhitespace))
            Button("action_cancel", role: .cancel) {}
        }
        .confirmationDialog(Text(verbatim: suggestedName), isPresented: $isLeaving, titleVisibility: .visible) {
            if state.isReady {
                Button("action_save") {
                    Task {
                        if await planner.save(name: suggestedName) { dismiss() }
                    }
                }
            }
            Button("action_discard", role: .destructive) { dismiss() }
            Button("action_cancel", role: .cancel) {}
        }
        .plannerError(of: planner, isActive: !showsRoutes)
        .task { await planner.reloadRoutes() }
        .onChange(of: query) {
            planner.search(query, near: center ?? planner.location, language: Self.language)
        }
        // An index means another point after a change
        .onChange(of: state.draft.waypoints) { selected = nil }
        .onDisappear { planner.close() }
    }

    private static var language: String {
        String((Bundle.main.preferredLocalizations.first ?? "en").prefix { $0 != "-" })
    }

    private var suggestedName: String {
        let draft = state.draft
        if !draft.name.isEmpty { return draft.name }
        let sport = NSLocalizedString("sport_\(draft.sport.rawValue.lowercased())", comment: "")
        return "\(sport) \(WorkoutFormat.distance(meters: draft.distanceMeters, useMiles: preferences.useMiles))"
    }

    // MARK: Map

    private var map: some View {
        RouteMapView(
            layer: preferences.mapLayer, points: [], showsLocation: true, isFollowing: $isFollowing,
            guide: state.draft.legs,
            editing: MapEditing(
                marks: MapEditing.Marks(
                    waypoints: state.draft.waypoints, selected: selected, pin: place?.coordinate,
                    cursor: scrub.flatMap { RoutePlanning.point(on: state.draft.points, at: $0) }
                ),
                fit: state.fit, covered: covered, isDrawing: isDrawing, onTap: tap,
                onWaypointTap: { index in
                    if isSearching { closeSearch() }
                    place = nil
                    selected = index
                },
                onWaypointMoved: { planner.moveWaypoint($0, to: $1) },
                onDrawn: { planner.addDrawing($0) },
                onCenter: { center = $0 },
                onLocation: { planner.location = $0 }
            )
        )
    }

    private func tap(_ point: Coordinate) {
        hideKeyboard()
        if isSearching {
            closeSearch()
        } else if place != nil || selected != nil {
            place = nil
            selected = nil
        } else if isLooping {
            planner.setLoopStart(point)
        } else {
            planner.addWaypoint(point)
        }
    }

    // MARK: Top

    private var header: some View {
        VStack(alignment: .trailing, spacing: 10) {
            HStack(spacing: 8) {
                Button(action: goBack) { MapButtonIcon(name: "chevron.backward") }
                    .accessibilityLabel("action_back")
                PlaceSearchField(
                    query: $query, isSearching: $isSearching, isLoading: planner.results.status == .loading,
                    clear: closeSearch
                )
                if !isSearching {
                    Button { showsRoutes = true } label: { MapButtonIcon(name: "bookmark") }
                        .accessibilityLabel("label_saved_routes")
                }
            }
            if isSearching {
                PlaceResultList(results: planner.results) { picked in
                    closeSearch()
                    isDrawing = false
                    selected = nil
                    place = picked
                }
            } else {
                SportChips(sport: state.draft.sport) { planner.setSport($0) }
                MapLayerMenu(layer: $preferences.mapLayer)
                Button { isFollowing = true } label: {
                    MapButtonIcon(name: isFollowing ? "location.fill" : "location")
                }
                .accessibilityLabel("Show My Location")
            }
        }
    }

    private func goBack() {
        if isSearching {
            closeSearch()
        } else if state.hasUnsavedChanges {
            isLeaving = true
        } else {
            dismiss()
        }
    }

    private func closeSearch() {
        hideKeyboard()
        isSearching = false
        query = ""
    }

    private func hideKeyboard() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    // MARK: Bottom

    @ViewBuilder
    private func panel(maxHeight: CGFloat) -> some View {
        if let place {
            PlaceCard(
                place: place, canAddStop: state.hasRoute && !isLooping,
                canSetDestination: !isLooping && (!state.draft.waypoints.isEmpty || planner.location != nil),
                isLoopStart: isLooping,
                start: {
                    if isLooping { planner.setLoopStart(place.coordinate) } else { planner.setStart(place.coordinate) }
                },
                stop: { planner.addStop(place.coordinate) },
                destination: { planner.setDestination(place.coordinate) },
                close: { self.place = nil }
            )
        } else if let selected {
            HStack {
                Button(role: .destructive) {
                    planner.deleteWaypoint(selected)
                    self.selected = nil
                } label: {
                    Label("action_delete_point", systemImage: "trash").frame(maxWidth: .infinity, minHeight: 44)
                }
                .foregroundStyle(.red)
                CloseButton { self.selected = nil }
            }
            .plannerPanel()
        } else if isLooping {
            LoopPanel(
                draft: state.draft, useMiles: preferences.useMiles, maxHeight: maxHeight,
                hasStart: !state.draft.waypoints.isEmpty || planner.location != nil,
                startHere: planner.location == nil ? nil : startLoopHere,
                create: { target, preferences in
                    hideKeyboard()
                    isLooping = false
                    planner.createLoops(target, preferences)
                },
                close: {
                    hideKeyboard()
                    isLooping = false
                }
            )
        } else {
            PlannerCard(
                planner: planner, useMiles: preferences.useMiles, maxHeight: maxHeight, isDrawing: $isDrawing,
                scrub: $scrub,
                startHere: {
                    planner.startFromLocation()
                    isFollowing = true
                },
                showOptions: { showsOptions = true },
                createLoop: {
                    isDrawing = false
                    isLooping = true
                },
                save: {
                    // The loop being named must not change behind the question
                    planner.stopLoopSearch()
                    name = suggestedName
                    isNaming = true
                },
                follow: saveAndFollow
            )
        }
    }

    private func startLoopHere() {
        guard let location = planner.location else { return }
        planner.setLoopStart(location)
        isFollowing = true
    }

    /// Saved first, so that a followed route is never lost when the guide is switched off.
    private func saveAndFollow() {
        Task {
            if state.hasUnsavedChanges {
                guard await planner.save(name: suggestedName) else { return }
            }
            follow(state.draft.legs, state.draft.sport)
            dismiss()
        }
    }
}

/// The sports that have paths of their own.
private struct SportChips: View {
    let sport: SportType
    let pick: @MainActor (SportType) -> Void

    var body: some View {
        HStack(spacing: 6) {
            ForEach(RoutePlanner.sports, id: \.self) { option in
                Button { pick(option) } label: {
                    HStack(spacing: 4) {
                        Image(systemName: option.icon)
                        Text(option.title).lineLimit(1).minimumScaleFactor(0.6)
                    }
                    .font(.subheadline.weight(.semibold))
                    .padding(.horizontal, 6)
                    .frame(maxWidth: .infinity, minHeight: 44)
                    .glass(.capsule, option == sport ? .selected : .control)
                    .contentShape(.capsule)
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(option == sport ? .isSelected : [])
            }
        }
        .dynamicTypeSize(...DynamicTypeSize.xLarge)
    }
}

struct CloseButton: View {
    let action: @MainActor () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: "xmark").frame(width: 44, height: 44).contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityLabel("action_cancel")
    }
}

/// As high as its content, up to a limit from which on it scrolls.
struct FittingScroll<Content: View>: View {
    let maxHeight: CGFloat
    @ViewBuilder let content: Content
    @State private var height: CGFloat = 0

    var body: some View {
        ScrollView {
            content
                .frame(maxWidth: .infinity, alignment: .leading)
                .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { height = $0 }
        }
        .scrollBounceBehavior(.basedOnSize)
        .scrollDismissesKeyboard(.interactively)
        .frame(height: min(height, max(maxHeight, 80)))
    }
}

extension View {
    func plannerPanel() -> some View {
        padding()
            .frame(maxWidth: .infinity)
            .glass(.rect(cornerRadius: Theme.current.radii.large), .panel)
    }

    /// Tells about the last problem of the planner, on the screen that is in front.
    func plannerError(of planner: RoutePlanner, isActive: Bool) -> some View {
        alert(
            Text(LocalizedStringKey(planner.error ?? "")),
            isPresented: Binding { isActive && planner.error != nil } set: { if !$0 { planner.error = nil } }
        ) {}
    }
}
