import XCTest
@testable import FreeStrideCore

final class RecordingJournalTests: XCTestCase {
    private func makeFile() -> URL {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        addTeardownBlock { try? FileManager.default.removeItem(at: folder) }
        return folder.appendingPathComponent("recording.journal")
    }

    /// The ski day with a pause of one minute in the middle.
    private func skiDay() throws -> [RecordingEvent] {
        let fixture = try Fixture.load("ski_two_runs_one_lift")
        let begin = fixture.points[0].timestampMillis
        var events = [RecordingEvent.start(id: UUID(), sport: .ski, timeMillis: begin, now: 0)]
        for (index, point) in fixture.points.enumerated() {
            var now = point.timestampMillis - begin
            if index >= fixture.points.count / 2 { now += 60_000 }
            if index == fixture.points.count / 2 {
                events += [.pause(now: now - 60_000), .resume(now: now)]
            }
            let fix = Fix(
                coordinate: point.coordinate, timestampMillis: point.timestampMillis,
                accuracyMeters: point.accuracyMeters, altitude: point.altitude, speedMps: point.speedMps,
                bearingDegrees: Double(fixture.bearings[index])
            )
            events.append(.fix(fix, isAutoPauseEnabled: true, now: now))
        }
        return events
    }

    func testReplayingTheFileGivesTheSameWorkout() throws {
        let events = try skiDay()
        let url = makeFile()
        var live = try XCTUnwrap(LiveWorkout(replaying: [events[0]]))
        let journal = RecordingJournal(url: url)
        try journal.append(events[0])
        for event in events.dropFirst() {
            try journal.append(event)
            live.apply(event)
        }

        // A new journal, as after a restart of the app
        let read = RecordingJournal(url: url).read()
        XCTAssertEqual(read, events)
        let replayed = try XCTUnwrap(LiveWorkout(replaying: read))
        let now = try XCTUnwrap(events.last).now
        XCTAssertEqual(replayed.finished(title: "", sport: .ski, now: now), live.finished(title: "", sport: .ski, now: now))
        XCTAssertEqual(replayed.status, live.status)
        XCTAssertGreaterThan(replayed.points.count, 50)
    }

    func testAnUnfinishedLineLosesOnlyItself() throws {
        let events: [RecordingEvent] = [
            .start(id: UUID(), sport: .run, timeMillis: 5, now: 0), .pause(now: 10), .resume(now: 20), .pause(now: 30),
        ]
        let url = makeFile()
        let journal = RecordingJournal(url: url)
        for event in events.prefix(3) { try journal.append(event) }
        try Data(contentsOf: url).dropLast(4).write(to: url)

        let reopened = RecordingJournal(url: url)
        XCTAssertEqual(reopened.read(), Array(events[0...1]))
        try reopened.append(events[3])
        XCTAssertEqual(reopened.read(), [events[0], events[1], events[3]])
    }

    func testUnknownValuesAreKept() throws {
        let journal = RecordingJournal(url: makeFile())
        let place = Coordinate(latitude: 47, longitude: 8)
        let empty = Fix(coordinate: place, timestampMillis: 1, accuracyMeters: nil)
        let unknown = Fix(coordinate: place, timestampMillis: 2, accuracyMeters: 5, altitude: .nan)
        try journal.append(.fix(empty, isAutoPauseEnabled: false, now: 1))
        try journal.append(.fix(unknown, isAutoPauseEnabled: false, now: 2))
        let events = journal.read()
        XCTAssertEqual(events.count, 2)
        XCTAssertEqual(events.first, .fix(empty, isAutoPauseEnabled: false, now: 1))
    }

    func testWithoutAStartThereIsNoWorkout() throws {
        let journal = RecordingJournal(url: makeFile())
        XCTAssertEqual(journal.read(), [])
        XCTAssertNil(LiveWorkout(replaying: []))
        XCTAssertNil(LiveWorkout(replaying: [.pause(now: 1)]))

        try journal.append(.pause(now: 1))
        journal.delete()
        XCTAssertEqual(journal.read(), [])
        try journal.append(.resume(now: 2))
        XCTAssertEqual(journal.read(), [.resume(now: 2)], "usable again after deleting")
    }
}
