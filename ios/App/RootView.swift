import SwiftUI

struct RootView: View {
    let preferences: Preferences
    let location: LocationUpdates
    let recorder: WorkoutRecorder

    var body: some View {
        Group {
            if preferences.hasCompletedOnboarding {
                MainTabs(preferences: preferences, location: location, recorder: recorder)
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
    @State private var selection: MainTab

    init(preferences: Preferences, location: LocationUpdates, recorder: WorkoutRecorder) {
        self.preferences = preferences
        self.location = location
        self.recorder = recorder
        // After the app was closed during a workout, that comes first
        _selection = State(initialValue: recorder.workout == nil ? .feed : .record)
    }

    var body: some View {
        TabView(selection: $selection) {
            ForEach(MainTab.allCases, id: \.self) { tab in
                NavigationStack { content(of: tab) }
                    .tabItem { Label(tab.title, systemImage: tab.icon) }
                    .tag(tab)
            }
        }
    }

    @ViewBuilder
    private func content(of tab: MainTab) -> some View {
        if tab == .record {
            // A workout can also be saved or discarded after access was lost
            if location.access == .ready || recorder.workout != nil {
                RecordView(preferences: preferences, recorder: recorder, canRecord: location.canRecord)
            } else {
                LocationAccessView(access: location.access, request: location.requestAccess)
            }
        } else {
            // TODO(ios-port): the other three screens, one commit each
            ContentUnavailableView(tab.title, systemImage: tab.icon)
        }
    }
}
