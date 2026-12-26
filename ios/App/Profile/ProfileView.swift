import FreeStrideCore
import SwiftUI

/// The settings, which are saved as they change.
// TODO(ios-port): weekly goals, gear, privacy zones and backups.
struct ProfileView: View {
    @Bindable var preferences: Preferences
    @State private var name: String

    init(preferences: Preferences) {
        self.preferences = preferences
        _name = State(initialValue: preferences.athleteName)
    }

    var body: some View {
        Form {
            Section("label_name") {
                TextField("label_name", text: $name, prompt: Text("onboarding_name_placeholder"))
                    .textContentType(.name)
                    .submitLabel(.done)
                    .onChange(of: name) { preferences.setAthleteName(name) }
            }
            Section {
                SettingPickers(preferences: preferences)
                Toggle("label_auto_pause", isOn: $preferences.isAutoPauseEnabled)
            }
            Section("label_accent_color") {
                AccentPicker(selection: $preferences.accentColor)
            }
            Section {
                LanguageLink()
            }
            Section {
                NavigationLink("Map Library License") { LicenseView() }
            }
        }
        .scrollDismissesKeyboard(.interactively)
        .navigationTitle("nav_profile")
    }
}

/// The settings that the first launch asks for too.
struct SettingPickers: View {
    @Bindable var preferences: Preferences

    var body: some View {
        Picker("label_distance_units", selection: $preferences.useMiles) {
            Text("label_units_km").tag(false)
            Text("label_units_mi").tag(true)
        }
        Picker("label_app_theme", selection: $preferences.themeMode) {
            Text("label_theme_dark").tag(ThemeMode.dark)
            Text("label_theme_light").tag(ThemeMode.light)
            Text("label_theme_system").tag(ThemeMode.system)
        }
        Picker("label_appearance", selection: $preferences.appearanceStyle) {
            Text("label_style_liquid_glass").tag(AppearanceStyle.liquidGlass)
            Text("label_style_frosted_glass").tag(AppearanceStyle.frostedGlass)
            Text("label_style_standard").tag(AppearanceStyle.standard)
        }
        Picker("label_sport_preference", selection: $preferences.preferredSport) {
            ForEach(SportType.allCases, id: \.self) { sport in
                Label(sport.title, systemImage: sport.icon)
            }
        }
    }
}

/// iOS changes the language of an app in Settings.
struct LanguageLink: View {
    var body: some View {
        Link(destination: .appSettings) {
            LabeledContent("label_language", value: Self.language)
        }
    }

    /// The language the app is shown in, by its own name.
    private static var language: String {
        let code = Bundle.main.preferredLocalizations.first ?? "en"
        return Locale(identifier: code).localizedString(forIdentifier: code) ?? code
    }
}

/// The licence of MapLibre demands that its text comes with the app.
private struct LicenseView: View {
    var body: some View {
        ScrollView {
            Text(verbatim: Self.text)
                .font(.footnote)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding()
        }
        // In English, in every language
        .environment(\.layoutDirection, .leftToRight)
        .navigationTitle("Map Library License")
        .navigationBarTitleDisplayMode(.inline)
    }

    private static let text = Bundle.main.url(forResource: "MapLibre-License", withExtension: "txt")
        .flatMap { try? String(contentsOf: $0, encoding: .utf8) } ?? ""
}
