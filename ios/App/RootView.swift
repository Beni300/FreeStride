import SwiftUI

struct RootView: View {
    let preferences: Preferences
    let location: LocationUpdates
    let recorder: WorkoutRecorder
    let library: WorkoutLibrary

    var body: some View {
        Group {
            if preferences.hasCompletedOnboarding {
                MainTabs(preferences: preferences, location: location, recorder: recorder, library: library)
            } else {
                OnboardingView(preferences: preferences)
            }
        }
        .tint(Theme.current.colors.primary.color)
        .preferredColorScheme(preferences.themeMode.colorScheme)
    }
}

enum MainTab: CaseIterable {
    case feed, record, stats, profile

    var title: LocalizedStringKey {
        switch self {
        case .feed: "nav_feed"
        case .record: "nav_record"
        case .stats: "nav_stats"
        case .profile: "nav_profile"
        }
    }

    var icon: String {
        switch self {
        case .feed: "list.bullet.rectangle.portrait"
        case .record: "record.circle"
        case .stats: "chart.bar"
        case .profile: "person.crop.circle"
        }
    }
}

struct MainTabs: View {
    let preferences: Preferences
    let location: LocationUpdates
    let recorder: WorkoutRecorder
    let library: WorkoutLibrary
    @State private var selection: MainTab
    /// The IDs of the opened workouts.
    @State private var feedPath: [UUID] = []
    /// Until the user leaves it.
    @State private var newWorkout: UUID?

    init(preferences: Preferences, location: LocationUpdates, recorder: WorkoutRecorder, library: WorkoutLibrary) {
        self.preferences = preferences
        self.location = location
        self.recorder = recorder
        self.library = library
        // After the app was closed during a workout, that comes first
        _selection = State(initialValue: recorder.workout == nil ? .feed : .record)
    }

    var body: some View {
        TabView(selection: $selection) {
            ForEach(MainTab.allCases, id: \.self) { tab in
                content(of: tab)
                    .tabItem { Label(tab.title, systemImage: tab.icon) }
                    .tag(tab)
            }
        }
        // At the start, and when a workout was saved
        .task(id: recorder.workout == nil) { await library.reload() }
        .onChange(of: feedPath) {
            if feedPath.isEmpty { newWorkout = nil }
        }
    }

    @ViewBuilder
    private func content(of tab: MainTab) -> some View {
        switch tab {
        case .feed:
            NavigationStack(path: $feedPath) {
                FeedView(library: library, useMiles: preferences.useMiles) { selection = .record }
                    .navigationDestination(for: UUID.self) { id in
                        WorkoutDetailView(id: id, library: library, preferences: preferences, isNew: id == newWorkout)
                            // Saving a workout can replace the one that is open
                            .id(id)
                    }
            }
        case .record:
            NavigationStack { record }
        case .stats:
            NavigationStack { StatsView(library: library, useMiles: preferences.useMiles) }
        case .profile:
            NavigationStack { ProfileView(preferences: preferences) }
        }
    }

    @ViewBuilder
    private var record: some View {
        // A workout can also be saved or discarded after access was lost
        if location.access == .ready || recorder.workout != nil {
            RecordView(preferences: preferences, recorder: recorder, canRecord: location.canRecord) { id in
                newWorkout = id
                feedPath = [id]
                selection = .feed
            }
        } else {
            LocationAccessView(access: location.access, request: location.requestAccess)
        }
    }
}
