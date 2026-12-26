import CoreLocation
import FreeStrideCore
import SwiftData
import XCTest
@testable import FreeStride

@MainActor
final class WorkoutRecorderTests: XCTestCase {
    /// One time for both clocks. The device started at `boot`.
    private final class Time {
        var millis: Int64 = 1_766_000_000_000
        var boot: Int64 = 1_765_000_000_000
    }

    private let time = Time()
    private lazy var source = FakeLocationSource()
    private let file = FileManager.default.temporaryDirectory.appending(path: "\(UUID().uuidString).journal")

    /// A second recorder with the same file is what a restarted app sees.
    private func makeRecorder(store: any ActivityStore = FullDisk()) throws -> WorkoutRecorder {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "WorkoutRecorderTests"))
        defaults.removePersistentDomain(forName: "WorkoutRecorderTests")
        let time = self.time
        let file = self.file
        addTeardownBlock { try? FileManager.default.removeItem(at: file) }
        return WorkoutRecorder(
            store: store, preferences: Preferences(defaults: defaults), source: source,
            journal: RecordingJournal(url: file),
            clock: { time.millis - time.boot }, wallClock: { time.millis }
        )
    }

    /// Runs north at 3 m/s with a reading every two seconds.
    private func moveNorth(seconds: Int) {
        for _ in 0..<(seconds / 2) {
            time.millis += 2000
            source.onFixes([fix(at: time.millis)])
        }
    }

    private func fix(at millis: Int64) -> Fix {
        let meters = Double(millis - 1_766_000_000_000) / 1000 * 3
        let coordinate = Coordinate(latitude: 47 + meters / 111_170, longitude: 8)
        return Fix(coordinate: coordinate, timestampMillis: millis, accuracyMeters: 5, altitude: 400, speedMps: 3)
    }

    func testRecordsPausesAndSaves() async throws {
        let store = SwiftDataActivityStore(modelContainer: try ModelContainer.freeStride(inMemory: true))
        let recorder = try makeRecorder(store: store)
        recorder.start(sport: .run)
        XCTAssertTrue(source.isRunning)
        moveNorth(seconds: 60)

        recorder.pause()
        XCTAssertFalse(source.isRunning)
        moveNorth(seconds: 60)
        XCTAssertEqual(recorder.elapsedMillis, 60_000)
        recorder.resume()
        XCTAssertTrue(source.isRunning)
        moveNorth(seconds: 40)

        let id = try await recorder.save(title: "Lunch", sport: .walk)
        let list = try await store.activities()
        let saved = try XCTUnwrap(list.first)
        XCTAssertEqual(list.count, 1)
        XCTAssertEqual(saved.id, id)
        XCTAssertEqual(saved.title, "Lunch")
        XCTAssertEqual(saved.sport, .walk)
        XCTAssertEqual(saved.startTimeMillis, 1_766_000_000_000)
        XCTAssertEqual(saved.durationMillis, 100_000)
        // The first reading of each part only sets the position
        XCTAssertEqual(saved.distanceMeters, 58 * 3 + 38 * 3, accuracy: 0.5)

        XCTAssertNil(recorder.workout)
        XCTAssertEqual(recorder.elapsedMillis, 0)
        XCTAssertFalse(source.isRunning)
        XCTAssertNil(try makeRecorder().workout, "nothing is left to recover")
    }

    func testAnInterruptedWorkoutComesBackPausedAndCanContinue() throws {
        let first = try makeRecorder()
        first.start(sport: .run)
        moveNorth(seconds: 60)
        let before = try XCTUnwrap(first.workout)

        // The device restarts an hour later, so its clock starts again
        time.millis += 3_600_000
        time.boot = time.millis - 5000
        let second = try makeRecorder()
        let recovered = try XCTUnwrap(second.workout)
        XCTAssertTrue(second.wasInterrupted)
        XCTAssertEqual(recovered.id, before.id)
        XCTAssertEqual(recovered.status, .paused)
        XCTAssertEqual(recovered.points, before.points)
        XCTAssertEqual(recovered.elapsedMillis(now: 5000), 60_000)

        second.resume()
        XCTAssertFalse(second.wasInterrupted)
        moveNorth(seconds: 20)
        let third = try XCTUnwrap(try makeRecorder().workout)
        XCTAssertEqual(third.elapsedMillis(now: 0), 80_000)
        XCTAssertEqual(third.points.count, 40)
        XCTAssertEqual(third.distanceMeters, 58 * 3 + 18 * 3, accuracy: 0.5)
    }

    func testAFailedSaveKeepsTheWorkout() async throws {
        let recorder = try makeRecorder()
        recorder.start(sport: .run)
        moveNorth(seconds: 20)
        do {
            _ = try await recorder.save(title: "Run", sport: .run)
            XCTFail("the disk is full")
        } catch is FullDisk.Full {}
        XCTAssertEqual(recorder.workout?.points.count, 10)
        XCTAssertFalse(recorder.isSaving)
        XCTAssertNotNil(try makeRecorder().workout, "also after a restart")

        recorder.discard()
        XCTAssertNil(recorder.workout)
        XCTAssertNil(try makeRecorder().workout)
    }

    func testTheGuideWarnsWithoutChangingTheRecording() throws {
        let recorder = try makeRecorder()
        let line = [Coordinate(latitude: 47, longitude: 8), Coordinate(latitude: 47.001, longitude: 8)]
        recorder.follow([RouteLeg(line, .snapped)])
        recorder.start(sport: .run)
        moveNorth(seconds: 40) // 120 m, and the guide ends after 111 m
        XCTAssertFalse(recorder.course.isOffCourse)
        XCTAssertEqual(recorder.courseAlerts, 0)
        moveNorth(seconds: 20)
        XCTAssertTrue(recorder.course.isOffCourse)
        XCTAssertEqual(recorder.course.distanceMeters, 69, accuracy: 3)
        XCTAssertEqual(recorder.courseAlerts, 1)
        XCTAssertEqual(recorder.workout?.points.count, 30)
        recorder.follow([])
        XCTAssertFalse(recorder.course.isOffCourse)
        moveNorth(seconds: 20)
        XCTAssertEqual(recorder.courseAlerts, 1)
    }

    func testOldPositionsAndMissingPermissionAreIgnored() throws {
        let recorder = try makeRecorder()
        source.canRecord = false
        recorder.start(sport: .run)
        XCTAssertNil(recorder.workout)

        source.canRecord = true
        recorder.start(sport: .run)
        source.onFixes([fix(at: time.millis - 60_000)])
        XCTAssertEqual(recorder.workout?.points.count, 0)
        let id = recorder.workout?.id
        recorder.start(sport: .ride)
        XCTAssertEqual(recorder.workout?.id, id, "a running workout is never replaced")
    }

    func testUnknownValuesFromCoreLocation() {
        let place = CLLocationCoordinate2D(latitude: 47, longitude: 8)
        let date = Date(timeIntervalSince1970: 1_766_000_000.123)
        let known = Fix(CLLocation(
            coordinate: place, altitude: 400, horizontalAccuracy: 5, verticalAccuracy: 3, course: 90, speed: 2.5,
            timestamp: date
        ))
        XCTAssertEqual(known, Fix(
            coordinate: Coordinate(latitude: 47, longitude: 8), timestampMillis: 1_766_000_000_123,
            accuracyMeters: 5, altitude: 400, speedMps: 2.5, bearingDegrees: 90
        ))
        let unknown = Fix(CLLocation(
            coordinate: place, altitude: 0, horizontalAccuracy: -1, verticalAccuracy: -1, course: -1, speed: -1,
            timestamp: date
        ))
        XCTAssertEqual(unknown, Fix(
            coordinate: Coordinate(latitude: 47, longitude: 8), timestampMillis: 1_766_000_000_123, accuracyMeters: nil
        ))
    }
}
