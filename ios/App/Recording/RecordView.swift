import FreeStrideCore
import SwiftUI

/// The map with its buttons, and the panel that records.
struct RecordView: View {
    @Bindable var preferences: Preferences
    let recorder: WorkoutRecorder
    let routes: any RouteStore
    let canRecord: Bool
    /// With the ID of the saved workout, once the sheet is closed.
    let onSaved: @MainActor (UUID) -> Void

    @Environment(\.verticalSizeClass) private var height
    @State private var isFollowing = true
    @State private var isVisible = false
    /// The preferred one until the user picks another.
    @State private var pickedSport: SportType?
    /// The paused workout while the user decides what happens with it.
    @State private var finished: LiveWorkout?
    @State private var savedID: UUID?
    @State private var planner: RoutePlanner?
    @State private var luminance = MapLuminance()

    var body: some View {
        ZStack {
            RouteMapView(
                layer: preferences.mapLayer, points: recorder.workout?.points ?? [], showsLocation: isVisible,
                isFollowing: $isFollowing, guide: recorder.guide
            )
            .ignoresSafeArea()
            // In landscape the panel would cover the map and its buttons
            if height == .compact {
                HStack(alignment: .bottom, spacing: 12) {
                    mapControls
                    panel.frame(width: 320)
                }
                .padding()
            } else {
                VStack(spacing: 12) {
                    mapControls
                    panel
                }
                .padding()
            }
        }
        .environment(\.mapLuminance, luminance)
        .toolbar(.hidden, for: .navigationBar)
        .sensoryFeedback(.warning, trigger: recorder.courseAlerts)
        .fullScreenCover(item: $planner) { planner in
            PlannerView(planner: planner, preferences: preferences) { route, sport in
                recorder.follow(route)
                if recorder.workout == nil { pickedSport = sport }
            }
        }
        .sheet(item: $finished, onDismiss: openSaved) { workout in
            SaveWorkoutView(workout: workout, recorder: recorder, useMiles: preferences.useMiles) { savedID = $0 }
        }
        // The view stays alive while another tab is shown
        .onAppear { isVisible = true }
        .onDisappear { isVisible = false }
    }

    private var mapControls: some View {
        VStack {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 8) {
                    if let workout = recorder.workout {
                        StatusPill(workout: workout)
                    }
                    if recorder.course.isOffCourse {
                        OffCoursePill(meters: recorder.course.distanceMeters)
                    }
                }
                Spacer()
                VStack(spacing: 12) {
                    routeButton
                    MapLayerMenu(layer: $preferences.mapLayer)
                    followButton
                }
            }
            Spacer()
            HStack {
                MapAttribution(text: preferences.mapLayer.attribution)
                Spacer()
            }
        }
    }

    private var panel: some View {
        RecordPanel(
            recorder: recorder, useMiles: preferences.useMiles, canRecord: canRecord,
            sport: Binding { pickedSport ?? preferences.preferredSport } set: { pickedSport = $0 },
            finish: finish
        )
        // Larger text would leave no room for the map
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }

    private func finish() {
        recorder.pause()
        finished = recorder.workout
    }

    private func openSaved() {
        if let savedID { onSaved(savedID) }
        savedID = nil
    }

    /// Plans a route, or ends following one.
    private var routeButton: some View {
        let isGuided = !recorder.guide.isEmpty
        let title: LocalizedStringKey = isGuided ? "action_stop_following" : "action_plan_route"
        let icon = "point.topleft.down.to.point.bottomright.curvepath"
        return Button {
            if isGuided {
                recorder.follow([])
            } else {
                planner = RoutePlanner(
                    sport: recorder.workout?.sport ?? pickedSport ?? preferences.preferredSport, store: routes
                )
            }
        } label: {
            MapButtonIcon(name: icon, isSelected: isGuided)
        }
        .accessibilityLabel(title)
        .accessibilityShowsLargeContentViewer { Label(title, systemImage: icon) }
    }

    private var followButton: some View {
        Button { isFollowing = true } label: {
            MapButtonIcon(name: isFollowing ? "location.fill" : "location")
        }
        .accessibilityLabel("Show My Location")
        .accessibilityShowsLargeContentViewer { Label("Show My Location", systemImage: "location") }
    }
}

/// Whether the workout is running, and how good the GPS is while it does.
private struct StatusPill: View {
    let workout: LiveWorkout

    var body: some View {
        Label {
            switch workout.status {
            case .recording:
                Text(verbatim: workout.currentAccuracyMeters.map { "GPS ±\(Int($0.rounded())) m" } ?? "GPS…")
            case .paused:
                Text("notif_status_paused")
            case .autoPaused:
                Text("notif_status_auto_paused")
            case .onLift:
                Text("notif_status_on_lift")
            }
        } icon: {
            Image(systemName: isGood ? "location.fill" : "location.slash")
                .foregroundStyle(isGood ? Theme.current.map.gpsGood.color : Theme.current.map.gpsWarning.color)
        }
        .font(.subheadline.weight(.semibold))
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        .glass(.capsule)
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }

    /// Readings that are less accurate are not recorded.
    private var isGood: Bool {
        workout.currentAccuracyMeters.map { $0 <= LiveWorkout.maxAccuracyMeters } ?? false
    }
}

/// The followed route is too far away.
private struct OffCoursePill: View {
    let meters: Double

    var body: some View {
        Label {
            HStack(spacing: 4) {
                Text("label_off_course")
                Text(verbatim: "(\(Int(meters)) m)")
            }
        } icon: {
            Image(systemName: "exclamationmark.triangle.fill")
        }
        .font(.subheadline.weight(.bold))
        .foregroundStyle(.white)
        .padding(.horizontal, 12)
        .padding(.vertical, 8)
        // #B45309 instead of the #D97706 of Android, on which white text is hard to read
        .background(Color(red: 0xB4 / 255, green: 0x53 / 255, blue: 0x09 / 255), in: .capsule)
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }
}
