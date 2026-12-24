import SwiftUI

// TODO(ios-port): create the store and the recorder here, and open freestride://record links, with the Record screen.
@main
struct FreeStrideApp: App {
    @State private var preferences = Preferences()
    @State private var location = LocationUpdates()

    var body: some Scene {
        WindowGroup {
            RootView(preferences: preferences, location: location)
        }
    }
}
