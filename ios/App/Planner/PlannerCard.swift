import FreeStrideCore
import SwiftUI

/// The figures of the route and the buttons that change it.
struct PlannerCard: View {
    let planner: RoutePlanner
    let useMiles: Bool
    let maxHeight: CGFloat
    @Binding var isDrawing: Bool
    @Binding var scrub: Double?
    let startHere: @MainActor () -> Void
    let showOptions: @MainActor () -> Void
    let createLoop: @MainActor () -> Void
    let save: @MainActor () -> Void
    let follow: @MainActor () -> Void

    private var state: PlannerState { planner.state }

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            if state.hasRoute {
                figures
                if state.showsDetails {
                    FittingScroll(maxHeight: maxHeight - 220) {
                        RouteDetails(planner: planner, useMiles: useMiles, scrub: $scrub)
                    }
                }
            } else if !isDrawing, state.loopSearch == nil {
                FittingScroll(maxHeight: maxHeight - 90) {
                    VStack(alignment: .leading, spacing: 10) { introduction }
                }
            }
            LoopResults(planner: planner, useMiles: useMiles)
            if state.areAlternativesDrawn, state.draft.loop == nil, !state.currentAlternatives.isEmpty {
                AlternativeChips(planner: planner, useMiles: useMiles)
            }
            if isDrawing { Text("route_draw_hint").font(.subheadline) }
            notices
            tools
            if state.hasRoute {
                HStack(spacing: 10) {
                    Button(action: save) { label("action_save") }
                        .buttonStyle(ProminentButtonStyle(isFilled: false))
                        .disabled(!state.hasUnsavedChanges || !state.isReady)
                    Button(action: follow) { label("action_follow_route") }
                        .buttonStyle(ProminentButtonStyle())
                        .disabled(!state.isReady)
                }
            }
        }
        .plannerPanel()
    }

    /// Why part of the route is missing or straight.
    @ViewBuilder
    private var notices: some View {
        let draft = state.draft
        if draft.has(.noPath) { notice("route_no_path_notice", icon: "exclamationmark.triangle") }
        if draft.has(.tooFar) { notice("route_too_far_notice", icon: "exclamationmark.triangle") }
        if draft.has(.unavailable) { retry("route_unavailable_notice", icon: "exclamationmark.icloud") }
        if draft.has(.offline) { retry("route_straight_notice", icon: "wifi.slash") }
        if draft.legs.contains(where: \.kind.isStraight) { notice("route_straight_legend", icon: "ellipsis") }
    }

    private func notice(_ text: LocalizedStringKey, icon: String) -> some View {
        Label(text, systemImage: icon).font(.footnote).multilineTextAlignment(.leading)
    }

    private func retry(_ text: LocalizedStringKey, icon: String) -> some View {
        Button { planner.retryRouting() } label: {
            notice(text, icon: icon).frame(minHeight: 44).contentShape(.rect)
        }
        .buttonStyle(.plain)
    }

    private func label(_ title: LocalizedStringKey) -> some View {
        Text(title).lineLimit(1).minimumScaleFactor(0.6).frame(maxWidth: .infinity)
    }

    /// Tapping or dragging it opens and closes the details.
    private var figures: some View {
        HStack(alignment: .top) {
            Metric(
                title: "label_distance",
                value: WorkoutFormat.distance(meters: state.draft.distanceMeters, useMiles: useMiles), font: .headline
            )
            Metric(
                title: "label_elev_gain",
                value: state.climbing.map { WorkoutFormat.elevation(meters: $0.gainMeters, useMiles: useMiles) } ?? "–",
                font: .headline
            )
            Metric(
                title: "label_est_time", value: WorkoutFormat.duration(millis: state.estimatedMillis), font: .headline
            )
            Image(systemName: state.showsDetails ? "chevron.down" : "chevron.up")
                .font(.headline)
                .foregroundStyle(.secondary)
        }
        .contentShape(.rect)
        .onTapGesture { planner.setShowsDetails(!state.showsDetails) }
        .gesture(DragGesture(minimumDistance: 12).onEnded { drag in
            if abs(drag.translation.height) > 20 { planner.setShowsDetails(drag.translation.height < 0) }
        })
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.isButton)
        .accessibilityHint("label_details")
        .accessibilityAction { planner.setShowsDetails(!state.showsDetails) }
    }

    @ViewBuilder
    private var introduction: some View {
        Text("route_tap_hint").font(.subheadline)
        if state.draft.waypoints.isEmpty {
            Button(action: startHere) { wideLabel("action_start_from_location", icon: "location") }
                .disabled(planner.location == nil)
        }
        Button(action: createLoop) { wideLabel("action_create_loop", icon: "arrow.triangle.2.circlepath") }
        Text("route_privacy_note").font(.caption).foregroundStyle(.secondary)
        ServiceCredits()
    }

    private var tools: some View {
        HStack(spacing: 4) {
            Button { planner.undo() } label: { ToolIcon(name: "arrow.uturn.backward") }
                .disabled(state.undoStack.isEmpty)
                .accessibilityLabel("action_undo")
            Button { planner.clear() } label: { ToolIcon(name: "trash") }
                .disabled(state.draft.waypoints.isEmpty)
                .accessibilityLabel("action_clear")
            Button { isDrawing.toggle() } label: { ToolIcon(name: "scribble.variable", isOn: isDrawing) }
                .accessibilityLabel("action_draw_route")
                .accessibilityAddTraits(isDrawing ? .isSelected : [])
            Button(action: showOptions) {
                ToolIcon(
                    name: "slider.horizontal.3",
                    isOn: !state.snapsToPaths || state.draft.preferences != RoutePreferences()
                )
            }
            .accessibilityLabel("label_route_options")
            Spacer(minLength: 0)
            if state.isRouting { ProgressView() }
            Spacer(minLength: 0)
            shapeMenu
        }
        .buttonStyle(.borderless)
        .foregroundStyle(Color.primary)
    }

    private var shapeMenu: some View {
        let isOpenRoute = state.hasRoute && !state.draft.isLoop
        return Menu {
            Button(action: createLoop) { Label("action_create_loop", systemImage: "arrow.triangle.2.circlepath") }
            Button { planner.loopBack() } label: { Label("action_loop_back", systemImage: "arrow.uturn.left") }
                .disabled(!isOpenRoute)
            Button { planner.outAndBack() } label: {
                Label("action_out_and_back", systemImage: "arrow.left.arrow.right")
            }
            .disabled(!isOpenRoute)
            Button { planner.reverse() } label: { Label("action_reverse_route", systemImage: "arrow.up.arrow.down") }
                .disabled(!state.hasRoute)
        } label: {
            ToolIcon(name: "ellipsis")
        }
        .accessibilityLabel("action_more")
    }
}

/// For a second choice below a panel's text.
func wideLabel(_ title: LocalizedStringKey, icon: String) -> some View {
    Label(title, systemImage: icon)
        .font(.subheadline.weight(.semibold))
        .frame(maxWidth: .infinity, minHeight: 44)
        .background(.quaternary, in: .capsule)
        .contentShape(.capsule)
}

private struct ToolIcon: View {
    let name: String
    var isOn = false
    @Environment(\.accent) private var accent
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        Image(systemName: name)
            .font(.system(size: 19))
            .foregroundStyle(isOn ? accent.onFill : .primary)
            .frame(width: 44, height: 44)
            .background(isOn ? accent.fill : .clear, in: .circle)
            .contentShape(.circle)
            .opacity(isEnabled ? 1 : 0.35)
    }
}

private struct ServiceCredits: View {
    var body: some View {
        Link(destination: URL(string: "https://www.openstreetmap.org/fixthemap")!) {
            Text("route_service_credits")
                .font(.caption2)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.leading)
        }
    }
}

private struct RouteDetails: View {
    let planner: RoutePlanner
    let useMiles: Bool
    @Binding var scrub: Double?

    var body: some View {
        let state = planner.state
        VStack(alignment: .leading, spacing: 12) {
            if let climbing = state.climbing {
                LabeledContent(
                    "label_elev_loss", value: WorkoutFormat.elevation(meters: climbing.lossMeters, useMiles: useMiles)
                )
                .font(.subheadline)
            }
            if state.currentElevations.count >= 2 {
                ElevationChart(
                    elevations: state.currentElevations, distanceMeters: state.draft.distanceMeters,
                    useMiles: useMiles, scrub: $scrub
                )
            }
            if let mix = state.currentSurfaceMix {
                SurfaceBreakdown(mix: mix, totalMeters: state.draft.distanceMeters)
            }
            if state.draft.loop == nil, !state.areAlternativesDrawn, !state.currentAlternatives.isEmpty {
                Text("label_alternatives").font(.caption).foregroundStyle(.secondary)
                AlternativeChips(planner: planner, useMiles: useMiles)
            }
            ServiceCredits()
        }
    }
}

/// The progress of a loop search, the loops found so far, and how far the best one is off.
private struct LoopResults: View {
    let planner: RoutePlanner
    let useMiles: Bool

    var body: some View {
        let state = planner.state
        if let search = state.loopSearch {
            if search.isRunning {
                HStack(spacing: 10) {
                    ProgressView()
                    Text(verbatim: String.localizedStringWithFormat(
                        NSLocalizedString("loop_searching", comment: ""), search.tried, LoopPlanning.loopCount
                    ))
                    .font(.footnote)
                    Spacer(minLength: 0)
                    Button("action_cancel") { planner.stopLoopSearch() }.font(.footnote.weight(.semibold))
                }
            }
            if let failure = search.failure {
                Button { planner.retryLoops() } label: {
                    Label(LocalizedStringKey(failure), systemImage: "arrow.clockwise")
                        .font(.subheadline)
                        .multilineTextAlignment(.leading)
                        .frame(minHeight: 44)
                }
                .buttonStyle(.plain)
            }
        }
        if let target = state.draft.loop, let best = state.currentAlternatives.first {
            AlternativeChips(planner: planner, useMiles: useMiles)
            if state.loopSearch == nil {
                ForEach(LoopMiss.all(of: best, target: target), id: \.self) { miss in
                    Text(verbatim: miss.text(useMiles: useMiles)).font(.footnote).foregroundStyle(.secondary)
                }
            }
        }
    }
}

/// Where the best loop is clearly not what was asked for.
enum LoopMiss: Hashable {
    case climb(found: Double, wanted: Double)
    case distance(found: Double, wanted: Double)

    static func all(of best: RouteAlternative, target: LoopTarget) -> [LoopMiss] {
        var misses: [LoopMiss] = []
        if let wanted = target.climbMeters, let found = best.climb?.gainMeters,
           abs(found - wanted) > max(wanted * 0.2, 20) {
            misses.append(.climb(found: found, wanted: wanted))
        }
        if abs(best.distanceMeters / target.distanceMeters - 1) > LoopPlanning.distanceTolerance {
            misses.append(.distance(found: best.distanceMeters, wanted: target.distanceMeters))
        }
        return misses
    }

    func text(useMiles: Bool) -> String {
        let (found, wanted) = switch self {
        case .climb(let found, let wanted):
            ("+" + WorkoutFormat.elevation(meters: found, useMiles: useMiles),
             "+" + WorkoutFormat.elevation(meters: wanted, useMiles: useMiles))
        case .distance(let found, let wanted):
            (WorkoutFormat.distance(meters: found, useMiles: useMiles),
             WorkoutFormat.distance(meters: wanted, useMiles: useMiles))
        }
        return String.localizedStringWithFormat(NSLocalizedString("loop_closest", comment: ""), found, wanted)
    }
}

private struct AlternativeChips: View {
    let planner: RoutePlanner
    let useMiles: Bool
    @Environment(\.accent) private var accent

    var body: some View {
        let state = planner.state
        let surface = state.draft.preferences.surface
        ScrollView(.horizontal) {
            HStack(spacing: 8) {
                ForEach(state.currentAlternatives.indices, id: \.self) { index in
                    let way = state.currentAlternatives[index]
                    let isChosen = way.legs == state.draft.legs
                    Button { planner.choose(way) } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(verbatim: figures(of: way)).font(.footnote.weight(.semibold))
                                // Keeps numbers with their units
                                .environment(\.layoutDirection, .leftToRight)
                            if let type = surface.type, let mix = way.mix {
                                HStack(spacing: 4) {
                                    Text(surface.title(for: state.draft.sport))
                                    Text((mix.meters[type] ?? 0) / way.distanceMeters, format: .wholePercent)
                                }
                                .font(.caption2)
                            }
                        }
                        .foregroundStyle(isChosen ? accent.onFill : .primary)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 44)
                        .background(
                            isChosen ? AnyShapeStyle(accent.fill) : AnyShapeStyle(.quaternary),
                            in: .rect(cornerRadius: Theme.current.radii.medium)
                        )
                        .contentShape(.rect)
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(isChosen ? .isSelected : [])
                }
            }
        }
        .scrollIndicators(.hidden)
    }

    private func figures(of way: RouteAlternative) -> String {
        let distance = WorkoutFormat.distance(meters: way.distanceMeters, useMiles: useMiles)
        guard let climb = way.climb else { return distance }
        let gain = WorkoutFormat.elevation(meters: climb.gainMeters, useMiles: useMiles)
        let loss = WorkoutFormat.elevation(meters: climb.lossMeters, useMiles: useMiles)
        return "\(distance) · +\(gain) \u{2212}\(loss)"
    }
}

extension FormatStyle where Self == FloatingPointFormatStyle<Double>.Percent {
    static var wholePercent: Self { .percent.precision(.fractionLength(0)) }
}

extension SurfacePreference {
    func title(for sport: SportType) -> LocalizedStringKey {
        switch self {
        case .mixed: "surface_mixed"
        case .pavedRoad: "surface_paved_road"
        case .pavedPath: "surface_paved_path"
        // On foot the server only knows kinds of ways, not their surface
        case .unpaved: sport == .ride ? "surface_unpaved" : "surface_paths_trails"
        case .gravel: "surface_gravel"
        case .trail: "surface_trail"
        }
    }
}

private struct SurfaceBreakdown: View {
    let mix: SurfaceMix
    let totalMeters: Double
    @Environment(\.accent) private var accent

    private struct Part {
        let title: LocalizedStringKey
        let share: Double
        let color: Color
    }

    private var parts: [Part] {
        let known = mix.meters.values.reduce(0, +)
        guard known > 0, totalMeters > 0 else { return [] }
        func part(_ title: LocalizedStringKey, _ type: SurfaceType, _ color: Color) -> Part {
            Part(title: title, share: (mix.meters[type] ?? 0) / totalMeters, color: color)
        }
        return [
            part("surface_paved_road", .pavedRoad, accent.primary),
            part("surface_paved_path", .pavedPath, accent.primary.opacity(0.45)),
            part("surface_gravel", .gravel, Color(red: 0xD9 / 255, green: 0xA4 / 255, blue: 0x41 / 255)),
            part("surface_trail", .trail, Color(red: 0x2E / 255, green: 0x9E / 255, blue: 0x83 / 255)),
            // Ferries, and drawn, imported and straight parts
            Part(title: "surface_unknown", share: (totalMeters - known) / totalMeters, color: .gray),
        ].filter { $0.share >= 0.005 }
    }

    var body: some View {
        let parts = parts
        if !parts.isEmpty {
            VStack(alignment: .leading, spacing: 8) {
                GeometryReader { area in
                    let width = area.size.width - 2 * CGFloat(parts.count - 1)
                    HStack(spacing: 2) {
                        ForEach(parts.indices, id: \.self) { index in
                            parts[index].color.frame(width: max(0, width * min(parts[index].share, 1)))
                        }
                    }
                }
                .frame(height: 10)
                .clipShape(.capsule)
                .accessibilityHidden(true)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 130), alignment: .leading)], spacing: 6) {
                    ForEach(parts.indices, id: \.self) { index in
                        HStack(spacing: 5) {
                            Circle().fill(parts[index].color).frame(width: 8, height: 8)
                            Text(parts[index].title)
                            Text(parts[index].share, format: .wholePercent)
                        }
                        .accessibilityElement(children: .combine)
                    }
                    HStack(spacing: 5) {
                        Text("label_busy_roads")
                        Text(mix.busyMeters / totalMeters, format: .wholePercent)
                    }
                    .foregroundStyle(.secondary)
                    .accessibilityElement(children: .combine)
                }
                .font(.caption)
                Text("surface_note").font(.caption2).foregroundStyle(.secondary)
            }
        }
    }
}

/// Dragging along it shows that spot on the map. Not Swift Charts, which would draw all marks again with every
/// step of the finger.
private struct ElevationChart: View {
    let elevations: [Double]
    let distanceMeters: Double
    let useMiles: Bool
    @Binding var scrub: Double?
    @Environment(\.accent) private var accent
    /// Ends by itself, also when scrolling takes the finger over.
    @GestureState private var finger: Double?
    @State private var width: CGFloat = 1

    var body: some View {
        let low = elevations.min() ?? 0
        let high = elevations.max() ?? 0
        let range = "\(format(low)) – \(format(high))"
        VStack(alignment: .leading, spacing: 4) {
            Text(verbatim: finger.map { at in
                let distance = WorkoutFormat.distance(meters: distanceMeters * at, useMiles: useMiles)
                return "\(distance) · \(format(RoutePlanning.elevation(in: elevations, at: at)))"
            } ?? range)
            .font(.caption.monospacedDigit())
            // The scroll view takes vertical moves over before 14 points
            profile(low: low, high: high)
                .frame(height: 72)
                .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = max($0, 1) }
                .contentShape(.rect)
                .gesture(DragGesture(minimumDistance: 14).updating($finger) { drag, finger, _ in
                    finger = min(max(drag.location.x / width, 0), 1)
                })
        }
        // A route runs from left to right in every language
        .environment(\.layoutDirection, .leftToRight)
        .onChange(of: finger) { scrub = finger }
        .onDisappear { scrub = nil }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("label_elevation_profile")
        .accessibilityValue(Text(verbatim: range))
    }

    private func format(_ meters: Double) -> String { WorkoutFormat.elevation(meters: meters, useMiles: useMiles) }

    private func profile(low: Double, high: Double) -> some View {
        // At least 20 m of scale, so that flat ground looks flat
        let span = max(high - low, 20)
        return Canvas { context, size in
            func place(_ share: Double, _ value: Double) -> CGPoint {
                CGPoint(x: size.width * share, y: size.height * (0.95 - 0.9 * (value - low) / span))
            }
            var line = Path()
            line.addLines(elevations.enumerated().map { index, value in
                place(Double(index) / Double(elevations.count - 1), value)
            })
            var ground = line
            ground.addLine(to: CGPoint(x: size.width, y: size.height))
            ground.addLine(to: CGPoint(x: 0, y: size.height))
            ground.closeSubpath()
            context.fill(ground, with: .color(accent.primary.opacity(0.22)))
            context.stroke(line, with: .color(accent.primary), style: StrokeStyle(lineWidth: 2.5, lineJoin: .round))
            guard let finger else { return }
            let spot = place(finger, RoutePlanning.elevation(in: elevations, at: finger))
            var marker = Path()
            marker.move(to: CGPoint(x: spot.x, y: 0))
            marker.addLine(to: CGPoint(x: spot.x, y: size.height))
            context.stroke(marker, with: .color(.primary), lineWidth: 1.5)
            context.fill(
                Path(ellipseIn: CGRect(x: spot.x - 4, y: spot.y - 4, width: 8, height: 8)), with: .color(.primary)
            )
        }
    }
}

/// The surface and busy roads, for the options and for new loops.
struct SurfaceChoice: View {
    let sport: SportType
    let isLoop: Bool
    @Binding var preferences: RoutePreferences

    var body: some View {
        // Outside of a form a picker does not show its own label
        LabeledContent("label_surface") {
            Picker("label_surface", selection: $preferences.surface) {
                ForEach(SurfacePreference.choices(for: sport, isLoop: isLoop), id: \.self) { surface in
                    Text(surface.title(for: sport)).tag(surface)
                }
            }
            .labelsHidden()
        }
        if sport == .ride, preferences.surface == .pavedRoad {
            Text("route_busy_note").font(.footnote).foregroundStyle(.secondary)
        }
        // Only offered where it changes the path
        if preferences.canAvoidBusyRoads(for: sport) {
            Toggle("label_avoid_busy_roads", isOn: $preferences.avoidsBusyRoads)
        }
    }
}

struct RouteOptionsView: View {
    let planner: RoutePlanner
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let state = planner.state
        NavigationStack {
            Form {
                Section {
                    Toggle("label_snap_to_paths", isOn: Binding { state.snapsToPaths } set: { planner.setSnapsToPaths($0) })
                }
                if state.snapsToPaths {
                    Section {
                        SurfaceChoice(
                            sport: state.draft.sport, isLoop: state.draft.loop != nil,
                            preferences: Binding { state.draft.preferences } set: { planner.setPreferences($0) }
                        )
                    } footer: {
                        Text("route_options_note")
                    }
                }
            }
            .navigationTitle("label_route_options")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { dismiss() } label: { Image(systemName: "xmark") }.accessibilityLabel("action_back")
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
