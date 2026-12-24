import FreeStrideCore
import SwiftUI

/// The first launch. There is no account on iOS, so it only asks for the name and the main settings.
struct OnboardingView: View {
    @Bindable var preferences: Preferences
    @State private var name = ""

    var body: some View {
        Form {
            Section {
                header.listRowBackground(Color.clear)
            }
            // First, because iOS restarts the app when the language changes
            Section {
                LanguageLink()
            }
            Section("onboarding_athlete_name") {
                TextField("onboarding_athlete_name", text: $name, prompt: Text("onboarding_name_placeholder"))
                    .textContentType(.name)
                    .submitLabel(.done)
            }
            Section {
                SettingPickers(preferences: preferences)
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.current.colors.background.color)
        .scrollDismissesKeyboard(.interactively)
        .safeAreaInset(edge: .bottom) {
            Button {
                preferences.completeOnboarding(name: name)
            } label: {
                Text("action_get_started")
                    .textCase(.uppercase)
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(ProminentButtonStyle())
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .background(.bar)
        }
    }

    private var header: some View {
        VStack(spacing: 8) {
            Image(decorative: "Logo")
                .resizable()
                .frame(width: 56, height: 56)
                .padding(14)
                .background(
                    Theme.current.brand.obsidian.color, in: .rect(cornerRadius: Theme.current.radii.squircle)
                )
            Text(verbatim: "FreeStride")
                .font(.largeTitle.weight(.black).italic())
                .accessibilityAddTraits(.isHeader)
            Text("onboarding_subtitle")
                .font(.headline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
    }
}
