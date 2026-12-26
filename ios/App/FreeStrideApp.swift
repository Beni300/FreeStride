import SwiftData
import SwiftUI

// TODO(ios-port): open freestride://record links, with the widget that sends them.
@main
struct FreeStrideApp: App {
    @State private var preferences: Preferences
    @State private var location: LocationUpdates
    @State private var recorder: WorkoutRecorder
    @State private var library: WorkoutLibrary
    private let routes: any RouteStore

    init() {
        let preferences = Preferences()
        let location = LocationUpdates()
        let store: SwiftDataActivityStore
        do {
            let container = try ModelContainer.freeStride()
            store = SwiftDataActivityStore(modelContainer: container)
            routes = SwiftDataRouteStore(modelContainer: container)
        } catch {
            // Without its store the app could only lose workouts. The files stay as they are.
            fatalError("The workouts cannot be opened: \(error)")
        }
        _preferences = State(initialValue: preferences)
        _location = State(initialValue: location)
        _recorder = State(initialValue: WorkoutRecorder(store: store, preferences: preferences, source: location))
        _library = State(initialValue: WorkoutLibrary(store: store))
    }

    var body: some Scene {
        WindowGroup {
            RootView(
                preferences: preferences, location: location, recorder: recorder, library: library, routes: routes
            )
        }
    }
}
