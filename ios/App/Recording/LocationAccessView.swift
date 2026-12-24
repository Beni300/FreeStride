import SwiftUI

/// Shown in place of the Record screen until workouts can be recorded.
struct LocationAccessView: View {
    let access: LocationAccess
    let request: @MainActor () -> Void

    var body: some View {
        // Scrolls, because in large text sizes the buttons would not fit on the screen
        GeometryReader { area in
            ScrollView {
                ContentUnavailableView {
                    Label("permission_location_title", systemImage: "location.slash")
                } description: {
                    // The sentences without a key are only in English so far (porting plan, open question 16)
                    switch access {
                    case .denied:
                        VStack(spacing: 8) {
                            Text("permission_location_body")
                            Text("Turn on Location Services and allow location access for FreeStride in Settings.")
                        }
                    case .approximate:
                        Text("FreeStride only gets your approximate location. Distance and pace need Precise Location.")
                    case .notAsked, .ready:
                        Text("permission_location_body")
                    }
                } actions: {
                    switch access {
                    case .denied:
                        settingsLink.buttonStyle(ProminentButtonStyle())
                    case .approximate:
                        Button("Use Precise Location", action: request).buttonStyle(ProminentButtonStyle())
                        settingsLink
                    case .notAsked, .ready:
                        // Apple rejects wording like "Allow" on a button that leads to its own question
                        Button("action_get_started", action: request).buttonStyle(ProminentButtonStyle())
                    }
                }
                .frame(minHeight: area.size.height)
            }
            .scrollBounceBehavior(.basedOnSize)
        }
    }

    private var settingsLink: some View {
        Link("Open Settings", destination: .appSettings)
    }
}

extension URL {
    /// The page of this app in Settings.
    static let appSettings = URL(string: UIApplication.openSettingsURLString)!
}
