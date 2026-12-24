import FreeStrideCore
import SwiftUI

/// The map with its buttons, and the panel that records.
struct RecordView: View {
    @Bindable var preferences: Preferences
    let recorder: WorkoutRecorder
    let canRecord: Bool

    @Environment(\.verticalSizeClass) private var height
    @State private var isFollowing = true
    @State private var isVisible = false
    /// The preferred one until the user picks another.
    @State private var pickedSport: SportType?
    /// The paused workout while the user decides what happens with it.
    @State private var finished: LiveWorkout?
    @State private var wasSaved = false
    @State private var isShowingSaved = false

    var body: some View {
        ZStack {
            RouteMapView(
                layer: preferences.mapLayer, points: recorder.workout?.points ?? [], showsLocation: isVisible,
                isFollowing: $isFollowing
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
        .toolbar(.hidden, for: .navigationBar)
        .sheet(item: $finished, onDismiss: showSaved) { workout in
            SaveWorkoutView(workout: workout, recorder: recorder, useMiles: preferences.useMiles) { wasSaved = true }
        }
        // TODO(ios-port): open the saved workout instead, with the workout detail.
        .alert("label_activity_saved", isPresented: $isShowingSaved) {}
        // The view stays alive while another tab is shown
        .onAppear { isVisible = true }
        .onDisappear { isVisible = false }
    }

    private var mapControls: some View {
        VStack {
            HStack(alignment: .top) {
                if let workout = recorder.workout {
                    StatusPill(workout: workout)
                }
                Spacer()
                VStack(spacing: 12) {
                    layerMenu
                    followButton
                }
            }
            Spacer()
            HStack {
                attribution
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

    private func showSaved() {
        isShowingSaved = wasSaved
        wasSaved = false
    }

    // The sentences without a key are only in English so far (porting plan, open question 16)
    private var layerMenu: some View {
        Menu {
            Picker("Map Type", selection: $preferences.mapLayer) {
                ForEach(MapLayer.allCases, id: \.self) { layer in
                    Label(layer.title, systemImage: layer.icon).tag(layer)
                }
            }
        } label: {
            MapButtonIcon(name: "square.3.stack.3d")
        }
        .accessibilityLabel("Map Type")
        .accessibilityValue(Text(preferences.mapLayer.title))
        .accessibilityShowsLargeContentViewer { Label("Map Type", systemImage: "square.3.stack.3d") }
    }

    private var followButton: some View {
        Button { isFollowing = true } label: {
            MapButtonIcon(name: isFollowing ? "location.fill" : "location")
        }
        .accessibilityLabel("Show My Location")
        .accessibilityShowsLargeContentViewer { Label("Show My Location", systemImage: "location") }
    }

    private var attribution: some View {
        Text(preferences.mapLayer.attribution)
            .font(.caption2)
            .padding(.horizontal, 8)
            .padding(.vertical, 4)
            .background(.regularMaterial, in: .rect(cornerRadius: Theme.current.radii.small))
            // Names and signs in Latin script, in every language
            .environment(\.layoutDirection, .leftToRight)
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
        .background(.regularMaterial, in: .capsule)
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
    }

    /// Readings that are less accurate are not recorded.
    private var isGood: Bool {
        workout.currentAccuracyMeters.map { $0 <= LiveWorkout.maxAccuracyMeters } ?? false
    }
}

/// Does not grow with the text size, so that the map stays visible. Holding it shows it large instead.
private struct MapButtonIcon: View {
    let name: String

    var body: some View {
        Image(systemName: name)
            .font(.system(size: 20))
            .foregroundStyle(Color.primary)
            .frame(width: 44, height: 44)
            .background(.regularMaterial, in: .circle)
            .contentShape(.circle)
    }
}
