import FreeStrideCore
import SwiftUI

/// One saved workout with its route, figures and splits.
struct WorkoutDetailView: View {
    let id: UUID
    let library: WorkoutLibrary
    @Bindable var preferences: Preferences
    /// Opened right after it was saved.
    let isNew: Bool

    @Environment(\.dismiss) private var dismiss
    @Environment(\.accent) private var accent
    @State private var workout: Workout?
    @State private var splits: [Split] = []
    @State private var hasFailed = false
    /// Every new value shows the whole route.
    @State private var overview = 0
    @State private var flyover: FlyoverPlayer?
    @State private var activityToDelete: Activity?
    @State private var luminance = MapLuminance()

    var body: some View {
        Group {
            if let workout {
                ScrollView {
                    VStack(spacing: 16) {
                        header(of: workout.activity)
                        if !workout.points.isEmpty {
                            map(of: workout)
                        }
                        if workout.points.count >= 2 {
                            Button { flyover = FlyoverPath(workout).map { FlyoverPlayer(path: $0) } } label: {
                                Label("action_3d_flyover", systemImage: "airplane").frame(maxWidth: .infinity)
                            }
                            .buttonStyle(ProminentButtonStyle())
                        }
                        figures(of: workout.activity)
                        if !splits.isEmpty {
                            splitList
                        }
                    }
                    .padding()
                }
                .background(Theme.current.colors.background.color)
            } else if hasFailed {
                ContentUnavailableView("The workout could not be loaded.", systemImage: "exclamationmark.triangle")
            } else {
                ProgressView()
            }
        }
        .navigationTitle(workout?.activity.title ?? "")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let workout {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("action_delete", systemImage: "trash") { activityToDelete = workout.activity }
                }
            }
        }
        .deletionAlert(for: $activityToDelete, in: library) { dismiss() }
        .fullScreenCover(item: $flyover) { player in
            FlyoverView(player: player, title: workout?.activity.title ?? "", useMiles: preferences.useMiles)
        }
        // The length of the splits depends on the unit
        .task(id: preferences.useMiles) { await load() }
    }

    private func load() async {
        do {
            guard let loaded = try await library.workout(id: id) else {
                hasFailed = true
                return
            }
            splits = Split.splits(of: loaded.points, useMiles: preferences.useMiles)
            workout = loaded
        } catch {
            hasFailed = true
        }
    }

    private func header(of activity: Activity) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if isNew {
                Label("label_activity_saved", systemImage: "checkmark.circle.fill")
                    .font(.headline)
                    .foregroundStyle(accent.onFill)
                    .frame(maxWidth: .infinity)
                    .padding()
                    .background(accent.fill, in: .rect(cornerRadius: Theme.current.radii.medium))
            }
            Label(activity.sport.title, systemImage: activity.sport.icon).font(.headline)
            Text(activity.startDate, format: Date.FormatStyle(date: .complete, time: .shortened))
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func map(of workout: Workout) -> some View {
        RouteMapView(
            layer: preferences.mapLayer, points: workout.points, showsLocation: false, isFollowing: .constant(false),
            overview: overview
        )
        .overlay(alignment: .topTrailing) {
            VStack(spacing: 12) {
                MapLayerMenu(layer: $preferences.mapLayer)
                Button { overview += 1 } label: {
                    MapButtonIcon(name: "arrow.up.left.and.arrow.down.right")
                }
                .accessibilityLabel("Show Whole Route")
                .accessibilityShowsLargeContentViewer {
                    Label("Show Whole Route", systemImage: "arrow.up.left.and.arrow.down.right")
                }
            }
            .padding(12)
        }
        .overlay(alignment: .bottomLeading) {
            MapAttribution(text: preferences.mapLayer.attribution).padding(12)
        }
        .environment(\.mapLuminance, luminance)
        .frame(height: 320)
        .clipShape(.rect(cornerRadius: Theme.current.radii.large))
    }

    private func figures(of activity: Activity) -> some View {
        let useMiles = preferences.useMiles
        let moving = Double(activity.movingDurationMillis) / 1000
        return VStack(spacing: 16) {
            MetricRow {
                Metric(
                    title: "label_distance",
                    value: WorkoutFormat.distance(meters: activity.distanceMeters, useMiles: useMiles)
                )
                Metric(
                    title: "label_avg_pace",
                    value: WorkoutFormat.pace(secondsPerKm: activity.averagePaceSecondsPerKm, useMiles: useMiles)
                )
            }
            MetricRow {
                Metric(title: "label_moving_time", value: WorkoutFormat.duration(millis: activity.movingDurationMillis))
                Metric(title: "label_total_time", value: WorkoutFormat.duration(millis: activity.durationMillis))
            }
            MetricRow {
                Metric(
                    title: "label_avg_speed",
                    value: WorkoutFormat.speed(
                        metersPerSecond: moving > 0 ? activity.distanceMeters / moving : 0, useMiles: useMiles
                    )
                )
                Metric(
                    title: "label_max_speed",
                    value: WorkoutFormat.speed(metersPerSecond: activity.maxSpeedMps, useMiles: useMiles)
                )
            }
            MetricRow {
                Metric(title: "label_elev_gain", value: elevation(activity.elevationGainMeters))
                Metric(title: "label_elev_loss", value: elevation(activity.elevationLossMeters))
            }
            MetricRow {
                Metric(title: "label_min_elevation", value: elevation(activity.minElevationMeters))
                Metric(title: "label_max_elevation", value: elevation(activity.maxElevationMeters))
            }
            if activity.sport.isWinterSport {
                winterFigures(of: activity)
            }
        }
        .padding()
        .background(
            Theme.current.colors.surfaceContainer.color, in: .rect(cornerRadius: Theme.current.radii.large)
        )
    }

    @ViewBuilder
    private func winterFigures(of activity: Activity) -> some View {
        MetricRow {
            Metric(title: "label_runs", value: "\(activity.runsCount)")
            Metric(title: "label_vertical_drop", value: elevation(activity.verticalDropMeters))
        }
        MetricRow {
            Metric(
                title: "label_downhill_dist",
                value: WorkoutFormat.distance(
                    meters: activity.downhillDistanceMeters, useMiles: preferences.useMiles
                )
            )
            Metric(title: "label_downhill_time", value: WorkoutFormat.duration(millis: activity.downhillDurationMillis))
        }
        Metric(
            title: "label_max_downhill_speed",
            value: WorkoutFormat.speed(
                metersPerSecond: activity.maxDownhillSpeedMps, useMiles: preferences.useMiles
            )
        )
    }

    private var splitList: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("label_splits")
                .font(.title3.weight(.bold))
                .accessibilityAddTraits(.isHeader)
            ForEach(splits, id: \.index) { split in
                HStack {
                    Text(verbatim: "\(split.index)").bold().frame(minWidth: 28, alignment: .leading)
                    Text(verbatim: WorkoutFormat.distance(meters: split.distanceMeters, useMiles: preferences.useMiles))
                    Spacer()
                    Text(verbatim: WorkoutFormat.pace(
                        secondsPerKm: split.paceSecondsPerKm, useMiles: preferences.useMiles
                    ))
                    .bold()
                    Spacer()
                    Text(verbatim: (split.elevationDeltaMeters > 0 ? "+" : "") + elevation(split.elevationDeltaMeters))
                        .foregroundStyle(.secondary)
                }
                .font(.subheadline.monospacedDigit())
                .lineLimit(1)
                .minimumScaleFactor(0.5)
                .accessibilityElement(children: .combine)
            }
        }
        .padding()
        .background(
            Theme.current.colors.surfaceContainer.color, in: .rect(cornerRadius: Theme.current.radii.large)
        )
    }

    private func elevation(_ meters: Double) -> String {
        WorkoutFormat.elevation(meters: meters, useMiles: preferences.useMiles)
    }
}
