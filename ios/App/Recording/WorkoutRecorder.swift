import Foundation
import FreeStrideCore
import Observation
import os

/// Records one workout at a time. To finish, pause it, then save, discard or resume.
@MainActor
@Observable
final class WorkoutRecorder {
    /// Nil while nothing is recorded.
    private(set) var workout: LiveWorkout?
    /// The app was closed during this workout, so the user has to decide what happens with it.
    private(set) var wasInterrupted = false
    private(set) var isSaving = false
    /// The planned route to follow, or empty. As on Android it is only in memory, and has no part in the recording.
    private(set) var guide: [RouteLeg] = []
    /// Where the workout is relative to the guide.
    private(set) var course = RouteNavigator.Result()
    /// Goes up with each alert about leaving the guide.
    private(set) var courseAlerts = 0

    @ObservationIgnored private let store: any ActivityStore
    @ObservationIgnored private let preferences: Preferences
    @ObservationIgnored private let source: any LocationSource
    @ObservationIgnored private let journal: RecordingJournal
    @ObservationIgnored private let clock: () -> Int64
    @ObservationIgnored private let wallClock: () -> Int64
    @ObservationIgnored private var navigator = RouteNavigator()
    /// The points of the guide.
    @ObservationIgnored private var guideLine: [Coordinate] = []
    @ObservationIgnored private var updatesSince: Int64 = 0

    /// `clock` never jumps and also runs while the device sleeps; `wallClock` is the time of day.
    init(
        store: any ActivityStore, preferences: Preferences, source: any LocationSource,
        journal: RecordingJournal = RecordingJournal(
            url: .applicationSupportDirectory.appending(path: "recording.journal")
        ),
        clock: @escaping () -> Int64 = { Int64(clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW) / 1_000_000) },
        wallClock: @escaping () -> Int64 = { Date.now.millis }
    ) {
        self.store = store
        self.preferences = preferences
        self.source = source
        self.journal = journal
        self.clock = clock
        self.wallClock = wallClock
        source.onFixes = { [weak self] fixes in self?.add(fixes) }
        recover()
    }

    /// Without pauses and lifts. 0 while nothing is recorded.
    var elapsedMillis: Int64 { workout?.elapsedMillis(now: clock()) ?? 0 }

    func start(sport: SportType) {
        guard workout == nil, source.canRecord else { return }
        journal.delete()
        let event = RecordingEvent.start(id: UUID(), sport: sport, timeMillis: wallClock(), now: clock())
        workout = LiveWorkout(replaying: [event])
        record(event)
        startUpdates()
    }

    func pause() {
        guard workout != nil, !isSaving else { return }
        record(.pause(now: clock()))
        source.stop()
    }

    func resume() {
        guard workout != nil, !isSaving, source.canRecord else { return }
        record(.resume(now: clock()))
        wasInterrupted = false
        startUpdates()
    }

    /// Returns the ID of the saved workout. If saving fails, the workout stays and can be saved again.
    func save(title: String, sport: SportType, gearID: UUID? = nil) async throws -> UUID? {
        guard !isSaving else { return nil }
        pause()
        guard let finished = workout?.finished(title: title, sport: sport, gearID: gearID, now: clock()) else {
            return nil
        }
        isSaving = true
        defer { isSaving = false }
        try await store.save(finished)
        clear()
        return finished.activity.id
    }

    func discard() {
        guard !isSaving else { return }
        source.stop()
        clear()
    }

    /// An empty route ends following.
    func follow(_ route: [RouteLeg]) {
        guide = route
        guideLine = RoutePlanning.join(route)
        navigator = RouteNavigator()
        course = RouteNavigator.Result()
    }

    /// The time since the last event is unknown, so the workout continues as paused from there.
    private func recover() {
        let events = journal.read()
        guard let last = events.last, let recovered = LiveWorkout(replaying: events) else { return }
        workout = recovered
        wasInterrupted = true
        record(.pause(now: last.now))
    }

    private func startUpdates() {
        updatesSince = wallClock()
        source.start()
    }

    private func add(_ fixes: [Fix]) {
        // Core Location first repeats its last known position, which can be old and far away
        for fix in fixes where fix.timestampMillis >= updatesSince {
            guard let status = workout?.status, status != .paused else { return }
            record(.fix(fix, isAutoPauseEnabled: preferences.isAutoPauseEnabled, now: clock()))
            checkCourse(of: fix)
        }
    }

    private func checkCourse(of fix: Fix) {
        // An inaccurate reading would raise false alarms
        guard guideLine.count >= 2, let accuracy = fix.accuracyMeters, Double(accuracy) <= Double(LiveWorkout.maxAccuracyMeters)
        else { return }
        course = navigator.evaluate(fix.coordinate, route: guideLine, now: clock())
        if course.shouldAlert { courseAlerts += 1 }
    }

    /// All changes go through the journal, so that it always describes the whole workout.
    private func record(_ event: RecordingEvent) {
        do {
            try journal.append(event)
        } catch {
            // Recording goes on in memory
            Logger().error("The recording journal cannot be written: \(error.localizedDescription)")
        }
        workout?.apply(event)
    }

    private func clear() {
        journal.delete()
        workout = nil
        wasInterrupted = false
        course = RouteNavigator.Result()
    }
}
