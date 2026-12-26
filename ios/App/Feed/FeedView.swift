import FreeStrideCore
import SwiftUI

/// The saved workouts. Tapping one pushes its ID.
struct FeedView: View {
    let library: WorkoutLibrary
    let useMiles: Bool
    let record: @MainActor () -> Void

    @State private var sport: SportType?
    @State private var activityToDelete: Activity?

    var body: some View {
        Group {
            if let activities = library.activities {
                let shown = activities.filter { sport == nil || $0.sport == sport }
                if shown.isEmpty {
                    empty
                } else {
                    list(of: shown)
                }
            } else {
                LoadingView(library: library)
            }
        }
        .navigationTitle("nav_feed")
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                SportFilterMenu(sport: $sport)
            }
        }
        .deletionAlert(for: $activityToDelete, in: library)
    }

    private func list(of activities: [Activity]) -> some View {
        List(activities) { activity in
            NavigationLink(value: activity.id) {
                FeedRow(activity: activity, useMiles: useMiles)
            }
            .swipeActions {
                // Without the destructive role, which would hide the row before the question is answered
                Button { activityToDelete = activity } label: {
                    Label("action_delete", systemImage: "trash")
                }
                .tint(.red)
            }
        }
    }

    private var empty: some View {
        let title: LocalizedStringKey = sport == nil ? "feed_empty_title" : "feed_empty_filtered_title"
        let text: LocalizedStringKey = sport == nil ? "feed_empty_body" : "feed_empty_filtered_body"
        return ContentUnavailableView {
            Label(title, systemImage: "figure.run")
        } description: {
            Text(text)
        } actions: {
            if sport == nil {
                Button("action_record_workout", action: record).buttonStyle(ProminentButtonStyle())
            } else {
                Button("action_show_all_workouts") { sport = nil }
            }
        }
    }
}

private struct FeedRow: View {
    let activity: Activity
    let useMiles: Bool
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top, spacing: 12) {
                Image(systemName: activity.sport.icon)
                    .foregroundStyle(.tint)
                    .font(.title2)
                    .accessibilityLabel(Text(activity.sport.title))
                VStack(alignment: .leading, spacing: 4) {
                    Text(verbatim: activity.title).font(.headline)
                    Text(activity.startDate, format: Date.FormatStyle(date: .abbreviated, time: .shortened))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                Spacer(minLength: 0)
                if !textSize.isAccessibilitySize {
                    RouteThumbnail(encodedPolyline: activity.encodedPolyline)
                }
            }
            MetricRow {
                Metric(
                    title: "label_distance",
                    value: WorkoutFormat.distance(meters: activity.distanceMeters, useMiles: useMiles),
                    font: .headline
                )
                Metric(
                    title: "label_time", value: WorkoutFormat.duration(millis: activity.durationMillis), font: .headline
                )
                if activity.sport.isWinterSport {
                    Metric(
                        title: "label_vertical_drop",
                        value: WorkoutFormat.elevation(meters: activity.verticalDropMeters, useMiles: useMiles),
                        font: .headline
                    )
                } else {
                    Metric(
                        title: "label_avg_pace",
                        value: WorkoutFormat.pace(secondsPerKm: activity.averagePaceSecondsPerKm, useMiles: useMiles),
                        font: .headline
                    )
                }
            }
        }
        .padding(.vertical, 4)
    }
}

/// The shape of a route, without a map.
struct RouteThumbnail: View {
    let encodedPolyline: String
    @Environment(\.accent) private var accent

    var body: some View {
        let route = Polyline.decode(encodedPolyline)
        Canvas { context, size in
            guard route.count >= 2 else { return }
            // Degrees of longitude get shorter towards the poles
            let shrink: Double = cos(route[0].latitude * .pi / 180)
            let points = route.map { CGPoint(x: $0.longitude * shrink, y: -$0.latitude) }
            let (left, right) = (points.map(\.x).min() ?? 0, points.map(\.x).max() ?? 0)
            let (top, bottom) = (points.map(\.y).min() ?? 0, points.map(\.y).max() ?? 0)
            let scale = (min(size.width, size.height) - 16) / max(right - left, bottom - top, 0.0001)
            let middleX: CGFloat = (left + right) / 2
            let middleY: CGFloat = (top + bottom) / 2
            var path = Path()
            path.addLines(points.map { point in
                let x: CGFloat = size.width / 2 + (point.x - middleX) * scale
                let y: CGFloat = size.height / 2 + (point.y - middleY) * scale
                return CGPoint(x: x, y: y)
            })
            context.stroke(
                path, with: .color(accent.primary),
                style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round)
            )
        }
        .frame(width: 60, height: 60)
        .background(.quaternary, in: .rect(cornerRadius: Theme.current.radii.small))
        .accessibilityHidden(true)
    }
}

/// While the workouts are loaded, or when that failed.
struct LoadingView: View {
    let library: WorkoutLibrary

    var body: some View {
        if library.hasFailed {
            ContentUnavailableView {
                Label("Your workouts could not be loaded.", systemImage: "exclamationmark.triangle")
            } actions: {
                Button("Try Again") {
                    Task { await library.reload() }
                }
            }
        } else {
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}

/// Nil shows all sports.
struct SportFilterMenu: View {
    @Binding var sport: SportType?

    var body: some View {
        Menu {
            Picker("label_sport_type", selection: $sport) {
                Text("sport_all").tag(SportType?.none)
                ForEach(SportType.allCases, id: \.self) { sport in
                    Label(sport.title, systemImage: sport.icon).tag(SportType?.some(sport))
                }
            }
        } label: {
            Label(sport?.title ?? "sport_all", systemImage: "line.3.horizontal.decrease")
                .labelStyle(.titleAndIcon)
        }
    }
}

extension View {
    /// Asks before the workout is deleted.
    func deletionAlert(
        for activity: Binding<Activity?>, in library: WorkoutLibrary, onDeleted: @escaping @MainActor () -> Void = {}
    ) -> some View {
        modifier(DeletionAlert(activity: activity, library: library, onDeleted: onDeleted))
    }
}

private struct DeletionAlert: ViewModifier {
    @Binding var activity: Activity?
    let library: WorkoutLibrary
    let onDeleted: @MainActor () -> Void
    @State private var hasFailed = false

    func body(content: Content) -> some View {
        let isAsking = Binding<Bool>(get: { activity != nil }, set: { if !$0 { activity = nil } })
        return content
            .alert("action_delete_workout_title", isPresented: isAsking, presenting: activity) { activity in
                Button("action_delete", role: .destructive) { delete(activity) }
                Button("action_cancel", role: .cancel) {}
            } message: { activity in
                Text(verbatim: String.localizedStringWithFormat(
                    NSLocalizedString("delete_workout_confirm_fmt", comment: ""), activity.title
                ))
            }
            .alert("The workout could not be deleted. Please try again.", isPresented: $hasFailed) {}
    }

    private func delete(_ activity: Activity) {
        Task {
            do {
                try await library.delete(id: activity.id)
                onDeleted()
            } catch {
                hasFailed = true
            }
        }
    }
}
