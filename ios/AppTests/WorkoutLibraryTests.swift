import FreeStrideCore
import XCTest
@testable import FreeStride

@MainActor
final class WorkoutLibraryTests: XCTestCase {
    func testShowsAndDeletesWorkouts() async throws {
        let (run, ski) = (Workout.sampleRun, Workout.sampleSkiDay)
        let library = WorkoutLibrary(store: MemoryStore([run, ski]))
        XCTAssertNil(library.activities)
        await library.reload()
        XCTAssertEqual(library.activities, [run.activity, ski.activity])

        try await library.delete(id: run.activity.id)
        XCTAssertEqual(library.activities, [ski.activity])
        let deleted = try await library.workout(id: run.activity.id)
        XCTAssertNil(deleted)
        XCTAssertFalse(library.hasFailed)
    }

    func testAFailureKeepsTheWorkoutsThatAreShown() async {
        let store = MemoryStore([.sampleRun])
        let library = WorkoutLibrary(store: store)
        await library.reload()
        await store.breakDown()
        await library.reload()
        XCTAssertTrue(library.hasFailed)
        XCTAssertEqual(library.activities?.count, 1)
    }

    func testTheFlyoverStopsAtTheEndAndStartsAgain() throws {
        let player = FlyoverPlayer(path: try XCTUnwrap(FlyoverPath(.sampleRun)))
        player.advance(seconds: 1)
        XCTAssertEqual(player.progress, 0)

        player.play()
        player.speed = 2
        player.advance(seconds: 7)
        XCTAssertEqual(player.progress, 0.5, accuracy: 1e-9)
        player.isScrubbing = true
        player.advance(seconds: 7)
        XCTAssertEqual(player.progress, 0.5, accuracy: 1e-9)

        player.isScrubbing = false
        player.advance(seconds: 100)
        XCTAssertEqual(player.progress, 1)
        XCTAssertFalse(player.isPlaying)
        player.play()
        XCTAssertEqual(player.progress, 0)
        player.seek(to: 3)
        XCTAssertEqual(player.progress, 1)
    }
}
