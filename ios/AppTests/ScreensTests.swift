import CoreLocation
import FreeStrideCore
import MapLibre
import SwiftUI
import XCTest
@testable import FreeStride

/// Checks what the compiler cannot: names that are looked up at runtime, and that every screen can be shown.
@MainActor
final class ScreensTests: XCTestCase {
    private func makePreferences() throws -> Preferences {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "ScreensTests"))
        defaults.removePersistentDomain(forName: "ScreensTests")
        return Preferences(defaults: defaults)
    }

    private func makeRecorder(
        _ preferences: Preferences, source: FakeLocationSource = FakeLocationSource(),
        clock: @escaping () -> Int64 = { 0 }
    ) throws -> WorkoutRecorder {
        let file = FileManager.default.temporaryDirectory.appending(path: "\(UUID().uuidString).journal")
        addTeardownBlock { try? FileManager.default.removeItem(at: file) }
        return WorkoutRecorder(
            store: FullDisk(), preferences: preferences, source: source, journal: RecordingJournal(url: file),
            clock: clock, wallClock: clock
        )
    }

    /// Saves pictures of the view to `ios/Screenshots`, which CI uploads. Fails only by crashing or when a file
    /// cannot be written: whether the pictures look right is for a person to judge.
    /// shortcut: shows only what fits on the screen, scroll down here once something further down needs a look.
    private func takeScreenshots(
        of view: some View, name: String, looks: [String] = ["light", "dark", "large-text", "right-to-left"],
        after seconds: TimeInterval = 0.5
    ) throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        // The simulator can write to the disk of the Mac it runs on
        let folder = URL(filePath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .appending(path: "Screenshots")
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        for look in looks {
            let window = UIWindow(windowScene: scene)
            if look == "landscape" {
                window.frame = CGRect(x: 0, y: 0, width: 852, height: 393)
                window.traitOverrides.verticalSizeClass = .compact
            }
            window.traitOverrides.userInterfaceStyle = look == "dark" ? .dark : .light
            if look == "large-text" {
                window.traitOverrides.preferredContentSizeCategory = .accessibilityExtraExtraExtraLarge
            }
            if look == "right-to-left" {
                window.traitOverrides.layoutDirection = .rightToLeft
            }
            window.rootViewController = UIHostingController(rootView: view)
            window.isHidden = false
            // Lists and the tab bar are not complete right after the first layout
            RunLoop.main.run(until: Date(timeIntervalSinceNow: seconds))
            let picture = UIGraphicsImageRenderer(bounds: window.bounds).pngData { _ in
                window.drawHierarchy(in: window.bounds, afterScreenUpdates: true)
            }
            window.isHidden = true
            // Otherwise its map goes on measuring, for the same view in the next window
            window.rootViewController = nil
            try picture.write(to: folder.appending(path: "\(name)-\(look).png"))
        }
    }

    func testEveryScreenCanBeShown() throws {
        let preferences = try makePreferences()
        let page = RootView(
            preferences: preferences, location: LocationUpdates(), recorder: try makeRecorder(preferences),
            library: WorkoutLibrary(store: FullDisk()), routes: MemoryRoutes()
        )
        try takeScreenshots(of: page, name: "onboarding")
        preferences.completeOnboarding(name: "Alex")
        try takeScreenshots(of: page, name: "tabs")
        // With access, the map is shown instead
        for access in LocationAccess.allCases where access != .ready {
            // The tint comes from RootView in the app
            let page = LocationAccessView(access: access) {}.themed(preferences)
            try takeScreenshots(of: page, name: "location-\(access)")
        }
    }

    /// Needs the network to show streets, but does not fail without it. The map starts in Paris, because the tests
    /// have no access to the location.
    func testTheMapCanBeShown() throws {
        let preferences = try makePreferences()
        let recorder = try makeRecorder(preferences)
        let page = RecordView(preferences: preferences, recorder: recorder, routes: MemoryRoutes(), canRecord: true) { _ in }
            .themed(preferences)
        try takeScreenshots(of: page, name: "record", after: 5)
        for layer in [MapLayer.terrain, .satellite] {
            preferences.mapLayer = layer
            try takeScreenshots(of: page, name: "record-\(layer)", looks: ["light", "dark"], after: 5)
        }
    }

    /// Runs 100 m to the east and 200 m to the south, in the part of Paris that the map shows.
    func testAWorkoutCanBeShownAndSaved() throws {
        let preferences = try makePreferences()
        let source = FakeLocationSource()
        var millis: Int64 = 1_766_000_000_000
        let recorder = try makeRecorder(preferences, source: source) { millis }
        recorder.start(sport: .run)
        for step in 0..<45 {
            millis += 2000
            let place = Coordinate(
                latitude: 48.8585 - Double(max(0, step - 15)) * 0.000063,
                longitude: 2.3510 + Double(min(step, 15)) * 0.000096
            )
            source.onFixes([Fix(coordinate: place, timestampMillis: millis, accuracyMeters: 5, speedMps: 3.5)])
        }
        XCTAssertEqual(try XCTUnwrap(recorder.workout).distanceMeters, 308, accuracy: 5)
        // Runs past the end of the guide
        recorder.follow([RouteLeg([
            Coordinate(latitude: 48.8585, longitude: 2.3490), Coordinate(latitude: 48.8585, longitude: 2.3524),
            Coordinate(latitude: 48.8572, longitude: 2.3524),
        ], .snapped)])
        millis += 2000
        let beyond = Coordinate(latitude: 48.8566, longitude: 2.35244)
        source.onFixes([Fix(coordinate: beyond, timestampMillis: millis, accuracyMeters: 5, speedMps: 3.5)])
        XCTAssertTrue(recorder.course.isOffCourse)

        let page = RecordView(preferences: preferences, recorder: recorder, routes: MemoryRoutes(), canRecord: true) { _ in }
            .themed(preferences)
        try takeScreenshots(of: page, name: "recording", after: 5)
        recorder.pause()
        try takeScreenshots(of: page, name: "recording-paused", looks: ["light", "dark"], after: 5)
        let paused = try XCTUnwrap(recorder.workout)
        let sheet = SaveWorkoutView(workout: paused, recorder: recorder, useMiles: false) { _ in }
            .themed(preferences)
        try takeScreenshots(of: sheet, name: "save")
        try takeScreenshots(of: sheet.hungarian, name: "save-hungarian", looks: ["light"])
        try takeScreenshots(of: page.hungarian, name: "recording-hungarian", looks: ["light"], after: 5)
    }

    func testSavedWorkoutsCanBeShown() throws {
        let preferences = try makePreferences()
        let library = WorkoutLibrary(store: MemoryStore([.sampleRun, .sampleSkiDay]))
        let isLoaded = expectation(description: "loaded")
        Task {
            await library.reload()
            isLoaded.fulfill()
        }
        wait(for: [isLoaded], timeout: 10)
        XCTAssertEqual(library.activities?.count, 2)

        let feed = NavigationStack { FeedView(library: library, useMiles: false) {} }
            .themed(preferences)
        try takeScreenshots(of: feed, name: "feed")
        try takeScreenshots(of: feed.hungarian, name: "feed-hungarian", looks: ["light"])

        let stats = NavigationStack { StatsView(library: library, useMiles: false) }
            .themed(preferences)
        try takeScreenshots(of: stats, name: "stats", after: 1)
        try takeScreenshots(of: stats.defaultScrollAnchor(.bottom), name: "stats-bottom", looks: ["light"], after: 1)
        try takeScreenshots(of: stats.hungarian, name: "stats-hungarian", looks: ["light"], after: 1)

        func detail(of workout: Workout) -> some View {
            NavigationStack {
                WorkoutDetailView(id: workout.activity.id, library: library, preferences: preferences, isNew: false)
            }
            .themed(preferences)
        }
        let run = detail(of: .sampleRun)
        try takeScreenshots(of: run, name: "workout", after: 5)
        try takeScreenshots(of: run.defaultScrollAnchor(.bottom), name: "workout-bottom", looks: ["light"], after: 2)
        try takeScreenshots(of: run.hungarian, name: "workout-hungarian", looks: ["light"], after: 5)
        try takeScreenshots(of: detail(of: .sampleSkiDay), name: "workout-ski", looks: ["light"], after: 5)
    }

    /// Needs the network to show the ground. Starts by itself once the map is loaded, after 6 seconds at the latest.
    func testTheFlyoverCanBeShown() throws {
        let path = try XCTUnwrap(FlyoverPath(.sampleRun))
        for look in ["light", "large-text"] {
            let player = FlyoverPlayer(path: path)
            let page = FlyoverView(player: player, title: "Morning Run", useMiles: false)
            try takeScreenshots(of: page, name: "flyover", looks: [look], after: 12)
            XCTAssertTrue(player.isReady)
            if !UIAccessibility.isReduceMotionEnabled {
                XCTAssertGreaterThan(player.progress, 0)
            }
        }
    }

    /// Paths and hills are made up; only the map itself needs the network.
    func testThePlannerCanBeShown() throws {
        let preferences = try makePreferences()
        let start = Coordinate(latitude: 48.8530, longitude: 2.3380)
        func wait(for planner: RoutePlanner, until condition: (RoutePlanner) -> Bool) {
            let end = Date(timeIntervalSinceNow: 20)
            while !condition(planner), end > .now { RunLoop.main.run(until: Date(timeIntervalSinceNow: 0.05)) }
            XCTAssertTrue(condition(planner))
        }
        func page(_ planner: RoutePlanner) -> some View {
            PlannerView(planner: planner, preferences: preferences) { _, _ in }.themed(preferences)
        }

        let planner = RoutePlanner(sport: .run, store: MemoryRoutes(), services: .fake(FakeRouter()), location: start)
        try takeScreenshots(
            of: page(planner), name: "planner-empty",
            looks: ["light", "dark", "large-text", "right-to-left", "landscape"], after: 4
        )

        // Closing the page stops its planner, so each picture starts with a new one
        for look in ["light", "dark", "large-text", "right-to-left", "landscape"] {
            let planner = RoutePlanner(sport: .run, store: MemoryRoutes(), services: .fake(FakeRouter()), location: start)
            planner.addWaypoint(start)
            planner.addWaypoint(Coordinate(latitude: 48.8600, longitude: 2.3520))
            planner.setShowsDetails(true)
            wait(for: planner) {
                $0.state.climbing != nil && $0.state.currentAlternatives.count == 2
                && $0.state.currentSurfaceMix != nil
            }
            try takeScreenshots(of: page(planner), name: "planner-details", looks: [look], after: 5)
        }

        // Beside a path: a straight line drawn on purpose, and a gap
        let water = 48.8560
        for (name, looks) in [("planner-straight", ["light", "dark"]), ("planner-no-path", ["light", "dark"])] {
            for look in looks {
                let planner = RoutePlanner(sport: .hike, store: MemoryRoutes(), services: .fake(FakeRouter(water: water)), location: start)
                planner.addWaypoint(start)
                planner.addWaypoint(Coordinate(latitude: 48.8600, longitude: 2.3520))
                wait(for: planner) { !$0.state.isRouting }
                if name == "planner-straight" { planner.setSnapsToPaths(false) }
                planner.setDestination(Coordinate(latitude: water, longitude: 2.3600))
                wait(for: planner) { !$0.state.isRouting }
                try takeScreenshots(of: page(planner), name: name, looks: [look], after: 5)
            }
        }

        let looper = RoutePlanner(sport: .run, store: MemoryRoutes(), services: .fake(FakeRouter()), location: start)
        looper.addWaypoint(start)
        looper.createLoops(LoopTarget(distanceMeters: 5000, climbMeters: 900), RoutePreferences(surface: .trail))
        wait(for: looper) { $0.state.loopSearch == nil }
        try takeScreenshots(of: page(looper), name: "planner-loops", looks: ["light"], after: 5)

        for style in AppearanceStyle.allCases {
            preferences.appearanceStyle = style
            for (layer, accent) in [(MapLayer.satellite, AccentColor.orange), (.standard, .electricBlue)] {
                preferences.mapLayer = layer
                preferences.accentColor = accent
                let planner = RoutePlanner(sport: .ride, store: MemoryRoutes(), services: .fake(FakeRouter()))
                planner.addWaypoint(start)
                planner.addWaypoint(Coordinate(latitude: 48.8600, longitude: 2.3520))
                wait(for: planner) { $0.state.climbing != nil }
                let name = "planner-\(style)-\(layer)"
                try takeScreenshots(of: page(planner), name: name, looks: ["light", "dark"], after: 5)
            }
        }
    }

    func testThePanelsOfThePlannerCanBeShown() throws {
        let preferences = try makePreferences()
        let panel = LoopPanel(
            draft: RouteDraft(sport: .ride), useMiles: false, maxHeight: 460, hasStart: true, startHere: {},
            create: { _, _ in }, close: {}
        )
        .padding()
        .themed(preferences)
        try takeScreenshots(of: panel, name: "loop-panel")
        try takeScreenshots(of: panel.hungarian, name: "loop-panel-hungarian", looks: ["light"])

        let planner = RoutePlanner(sport: .hike, store: MemoryRoutes(), services: .fake(FakeRouter()))
        try takeScreenshots(of: RouteOptionsView(planner: planner).themed(preferences), name: "route-options")
        let isSaved = expectation(description: "saved")
        Task {
            planner.setSnapsToPaths(false)
            planner.addWaypoint(Coordinate(latitude: 48.8530, longitude: 2.3380))
            planner.addWaypoint(Coordinate(latitude: 48.8600, longitude: 2.3520))
            _ = await planner.save(name: "Along the Seine")
            isSaved.fulfill()
        }
        wait(for: [isSaved], timeout: 10)
        let routes = SavedRoutesView(planner: planner, useMiles: false) { _ in }.themed(preferences)
        try takeScreenshots(of: routes, name: "saved-routes")
    }

    func testTheProfileCanBeShown() throws {
        let preferences = try makePreferences()
        let page = NavigationStack { ProfileView(preferences: preferences) }
            .themed(preferences)
        try takeScreenshots(of: page, name: "profile")
        try takeScreenshots(of: page.hungarian, name: "profile-hungarian", looks: ["light"])
    }

    /// The ink of the controls depends on it. Satellite pictures are dark in light mode too, but without a network
    /// there is only the light background.
    func testTheMapReportsItsLuminance() throws {
        let scene = try XCTUnwrap(UIApplication.shared.connectedScenes.first as? UIWindowScene)
        let cases = [
            (MapLayer.standard, ColorScheme.dark, false), (.standard, .light, true), (.satellite, .light, false),
        ]
        for (layer, scheme, isLight) in cases {
            let luminance = MapLuminance()
            let window = UIWindow(windowScene: scene)
            window.rootViewController = UIHostingController(rootView: RouteMapView(
                layer: layer, points: [], showsLocation: true, isFollowing: .constant(true)
            )
            .ignoresSafeArea()
            .environment(\.mapLuminance, luminance)
            .environment(\.colorScheme, scheme))
            window.isHidden = false
            defer { window.isHidden = true }
            RunLoop.main.run(until: Date(timeIntervalSinceNow: 6))
            // The lower left corner, where the attribution is
            let area = CGRect(x: 16, y: 600, width: 100, height: 60)
            let reported = luminance.average(in: area)
            func find(in view: UIView) -> MLNMapView? {
                view as? MLNMapView ?? view.subviews.lazy.compactMap { find(in: $0) }.first
            }
            luminance.update(from: try XCTUnwrap(find(in: window)))
            let direct = luminance.average(in: area)
            let what = "\(layer) \(scheme): reported \(reported ?? -1), direct \(direct ?? -1)"
            print("LUMINANCE \(what)")
            XCTAssertEqual(MapLuminance.isLight(try XCTUnwrap(reported, what), before: nil), isLight, what)
        }
    }

    /// MapLibre shows an empty map if it cannot read the style.
    func testMapStylesAreValidJSON() throws {
        for layer in MapLayer.allCases {
            XCTAssertNoThrow(try JSONSerialization.jsonObject(with: Data(layer.flyoverStyle(accent: .lime).utf8)))
            for isDark in [true, false] {
                XCTAssertNoThrow(try JSONSerialization.jsonObject(with: Data(layer.style(isDark: isDark, accent: .lime).utf8)))
            }
        }
    }

    func testImagesExist() {
        let icons: [String] = SportType.allCases.map(\.icon) + MainTab.allCases.map(\.icon)
            + MapLayer.allCases.map(\.icon)
        for icon in icons + [
            "location.slash", "location", "location.fill", "square.3.stack.3d", "play.fill", "pause.fill", "stop.fill",
            "airplane", "arrow.up.left.and.arrow.down.right", "checkmark.circle.fill", "exclamationmark.triangle",
            "line.3.horizontal.decrease", "trash", "xmark", "arrow.clockwise", "arrow.left.arrow.right",
            "arrow.triangle.2.circlepath", "arrow.up.arrow.down", "arrow.uturn.backward", "arrow.uturn.left", "bookmark",
            "checkmark", "chevron.backward", "chevron.down", "chevron.up", "ellipsis", "exclamationmark.triangle.fill",
            "keyboard.chevron.compact.down", "location.north.fill", "magnifyingglass",
            "point.topleft.down.to.point.bottomright.curvepath", "scribble.variable", "slider.horizontal.3",
            "square.and.arrow.down", "square.and.arrow.up", "wifi.slash", "xmark.circle.fill",
        ] {
            XCTAssertNotNil(UIImage(systemName: icon), icon)
        }
        XCTAssertNotNil(UIImage(named: "Logo"))
    }

    func testCompletingOnboardingIsSaved() throws {
        let preferences = try makePreferences()
        XCTAssertFalse(preferences.hasCompletedOnboarding)
        preferences.completeOnboarding(name: " Alex ")
        let reloaded = Preferences(defaults: try XCTUnwrap(UserDefaults(suiteName: "ScreensTests")))
        XCTAssertTrue(reloaded.hasCompletedOnboarding)
        XCTAssertEqual(reloaded.athleteName, "Alex")
    }

    func testOnlyPreciseLocationIsReady() {
        XCTAssertEqual(LocationAccess(.notDetermined, .fullAccuracy), .notAsked)
        XCTAssertEqual(LocationAccess(.denied, .fullAccuracy), .denied)
        XCTAssertEqual(LocationAccess(.restricted, .fullAccuracy), .denied)
        for status in [CLAuthorizationStatus.authorizedWhenInUse, .authorizedAlways] {
            XCTAssertEqual(LocationAccess(status, .fullAccuracy), .ready)
            XCTAssertEqual(LocationAccess(status, .reducedAccuracy), .approximate)
        }
    }

    func testThePreciseLocationQuestionHasItsExplanation() throws {
        let key = "NSLocationTemporaryUsageDescriptionDictionary"
        let texts = try XCTUnwrap(Bundle.main.object(forInfoDictionaryKey: key) as? [String: String])
        XCTAssertNotNil(texts[LocationUpdates.purposeKey])
    }
}

extension View {
    /// Only the texts of views. What the code looks up itself stays in the language of the simulator.
    fileprivate var hungarian: some View { environment(\.locale, Locale(identifier: "hu")) }
}
