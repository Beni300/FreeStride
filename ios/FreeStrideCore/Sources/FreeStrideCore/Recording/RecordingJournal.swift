import Foundation

/// Everything that changes a workout while it is recorded. Replaying the events gives the same workout again.
/// An update can meet a journal of the previous version, so only add cases and optional values.
public enum RecordingEvent: Equatable, Codable, Sendable {
    case start(id: UUID, sport: SportType, timeMillis: Int64, now: Int64)
    case fix(Fix, isAutoPauseEnabled: Bool, now: Int64)
    case pause(now: Int64)
    case resume(now: Int64)

    /// The clock that `LiveWorkout` describes.
    public var now: Int64 {
        switch self {
        case let .start(_, _, _, now), let .fix(_, _, now), let .pause(now), let .resume(now): now
        }
    }
}

extension LiveWorkout {
    /// Nil if the events do not begin with a start.
    public init?(replaying events: [RecordingEvent]) {
        guard let first = events.first, case let .start(id, sport, timeMillis, now) = first else { return nil }
        self.init(id: id, sport: sport, startTimeMillis: timeMillis, now: now)
        for event in events.dropFirst() {
            apply(event)
        }
    }

    public mutating func apply(_ event: RecordingEvent) {
        switch event {
        case .start: break
        case let .fix(fix, isAutoPauseEnabled, now): add(fix, isAutoPauseEnabled: isAutoPauseEnabled, now: now)
        case let .pause(now): pause(now: now)
        case let .resume(now): resume(now: now)
        }
    }
}

/// Keeps the events of the current workout in a file, because iOS can end the app at any time.
/// Every event is handed to the system at once, so it survives the end of the app without a flush.
public final class RecordingJournal {
    private let url: URL
    private var file: FileHandle?
    private let encoder = JSONEncoder()

    public init(url: URL) {
        self.url = url
        encoder.nonConformingFloatEncodingStrategy = .convertToString(
            positiveInfinity: "inf", negativeInfinity: "-inf", nan: "nan"
        )
    }

    public func append(_ event: RecordingEvent) throws {
        // The line break comes first: if the app ended in the middle of a line, only that line is lost
        let line = try Data("\n".utf8) + encoder.encode(event)
        try openFile().write(contentsOf: line)
    }

    /// The events of an unfinished workout, without lines that cannot be read.
    public func read() -> [RecordingEvent] {
        guard let data = try? Data(contentsOf: url) else { return [] }
        let decoder = JSONDecoder()
        decoder.nonConformingFloatDecodingStrategy = .convertFromString(
            positiveInfinity: "inf", negativeInfinity: "-inf", nan: "nan"
        )
        return data.split(separator: UInt8(ascii: "\n")).compactMap { line in
            try? decoder.decode(RecordingEvent.self, from: Data(line))
        }
    }

    public func delete() {
        try? file?.close()
        file = nil
        try? FileManager.default.removeItem(at: url)
    }

    private func openFile() throws -> FileHandle {
        if let file { return file }
        if !FileManager.default.fileExists(atPath: url.path) {
            let folder = url.deletingLastPathComponent()
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try Data().write(to: url)
        }
        let opened = try FileHandle(forWritingTo: url)
        try opened.seekToEnd()
        file = opened
        return opened
    }
}
