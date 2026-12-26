import SwiftUI

struct RootView: View {
    let preferences: Preferences
    let location: LocationUpdates
    let recorder: WorkoutRecorder
    let library: WorkoutLibrary
    let routes: any RouteStore

    var body: some View {
        Group {
            if preferences.hasCompletedOnboarding {
                MainTabs(
                    preferences: preferences, location: location, recorder: recorder, library: library, routes: routes
                )
            } else {
                OnboardingView(preferences: preferences)
                    .preferredColorScheme(preferences.themeMode.colorScheme)
            }
        }
        .themed(preferences)
    }
}

extension View {
    /// The accent and the style of glass that the user chose.
    func themed(_ preferences: Preferences) -> some View {
        let accent = preferences.accentColor.palette
        return tint(accent.primary)
            .environment(\.accent, accent)
            .environment(\.appearanceStyle, preferences.appearanceStyle)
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
    let routes: any RouteStore
    @State private var selection: MainTab
    /// The IDs of the opened workouts.
    @State private var feedPath: [UUID] = []
    /// Until the user leaves it.
    @State private var newWorkout: UUID?

    init(
        preferences: Preferences, location: LocationUpdates, recorder: WorkoutRecorder, library: WorkoutLibrary,
        routes: any RouteStore
    ) {
        self.preferences = preferences
        self.location = location
        self.recorder = recorder
        self.library = library
        self.routes = routes
        // After the app was closed during a workout, that comes first
        _selection = State(initialValue: recorder.workout == nil ? .feed : .record)
    }

    var body: some View {
        TabView(selection: $selection) {
            ForEach(MainTab.allCases, id: \.self) { tab in
                content(of: tab)
                    .tabItem { Label(tab.title, systemImage: tab.icon) }
                    .tag(tab)
                    .modifier(TabBarStyle(style: preferences.appearanceStyle))
            }
        }
        // Satellite pictures are dark, so the clock above them has to be light
        .preferredColorScheme(
            selection == .record && preferences.mapLayer == .satellite ? .dark : preferences.themeMode.colorScheme
        )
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
            RecordView(
                preferences: preferences, recorder: recorder, routes: routes, canRecord: location.canRecord
            ) { id in
                newWorkout = id
                feedPath = [id]
                selection = .feed
            }
        } else {
            LocationAccessView(access: location.access, request: location.requestAccess)
        }
    }
}

/// Clear glass is what the system draws by itself.
private struct TabBarStyle: ViewModifier {
    let style: AppearanceStyle

    func body(content: Content) -> some View {
        switch style {
        case .liquidGlass:
            content
        case .frostedGlass:
            content.toolbarBackground(.regularMaterial, for: .tabBar).toolbarBackground(.visible, for: .tabBar)
        case .standard:
            content
                .toolbarBackground(Theme.current.colors.surfaceContainer.color, for: .tabBar)
                .toolbarBackground(.visible, for: .tabBar)
        }
    }
}
