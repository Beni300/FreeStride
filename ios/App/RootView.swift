import SwiftUI

struct RootView: View {
    let preferences: Preferences
    let location: LocationUpdates

    var body: some View {
        Group {
            if preferences.hasCompletedOnboarding {
                MainTabs(preferences: preferences, location: location)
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
    @State private var selection = MainTab.feed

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
        // TODO(ios-port): once the recorder is here, only without a workout. Otherwise a workout could not be saved
        // or discarded after access was lost.
        if tab == .record {
            if location.access == .ready {
                RecordView(preferences: preferences)
            } else {
                LocationAccessView(access: location.access, request: location.requestAccess)
            }
        } else {
            // TODO(ios-port): the other three screens, one commit each
            ContentUnavailableView(tab.title, systemImage: tab.icon)
        }
    }
}
