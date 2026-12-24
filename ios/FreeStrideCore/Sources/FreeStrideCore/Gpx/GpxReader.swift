import Foundation

public enum GpxError: Error {
    case unreadable
    case noTracks
}

/// Reads tracks from GPX files by FreeStride and other apps.
public enum GpxReader {
    /// `now` is used for points without a time.
    public static func read(_ data: Data, now: Int64) throws -> [Workout] {
        let delegate = GpxParserDelegate()
        let parser = XMLParser(data: data)
        parser.delegate = delegate
        guard parser.parse() else { throw GpxError.unreadable }
        guard !delegate.tracks.isEmpty else { throw GpxError.noTracks }
        return delegate.tracks.map { workout(from: $0, now: now) }
    }

    private static func workout(from track: GpxTrack, now: Int64) -> Workout {
        let sport = SportType(matching: track.type ?? track.name ?? "")
        let hasTimes = track.points.contains { $0.timestampMillis > 0 }
        var points = track.points
        for index in points.indices where points[index].timestampMillis <= 0 {
            points[index].timestampMillis = now + Int64(index) * 1000
        }
        points.sort { $0.timestampMillis < $1.timestampMillis }

        var segments: [Double] = []
        for index in points.indices.dropFirst() {
            let previous = points[index - 1]
            let meters = Geodesy.ellipsoidalMeters(from: previous.coordinate, to: points[index].coordinate)
            segments.append(meters)
            let millis = points[index].timestampMillis - previous.timestampMillis
            if millis > 0 {
                let speed = meters / (Double(millis) / 1000)
                points[index].speedMps = speed <= sport.maxPlausibleSpeedMps ? Float(speed) : 0
            }
        }

        let start = points[0].timestampMillis
        let duration = hasTimes && points.count > 1
            ? max(1000, points[points.count - 1].timestampMillis - start)
            : Int64(points.count) * 1000
        let distance = segments.reduce(0, +)
        let moving = WorkoutMetrics.movingTimeMillis(timestamps: points.map(\.timestampMillis), segmentMeters: segments)
        let elevation = WorkoutMetrics.elevationSummary(points.map(\.altitude)) ?? ElevationSummary()
        let activity = Activity(
            title: track.name ?? "Imported \(sport.displayName)", sport: sport,
            startTimeMillis: start, durationMillis: duration,
            movingDurationMillis: moving > 0 ? moving : duration, distanceMeters: distance,
            averagePaceSecondsPerKm: WorkoutMetrics.averagePace(millis: duration, meters: distance),
            elevationGainMeters: elevation.gainMeters, elevationLossMeters: elevation.lossMeters,
            minElevationMeters: elevation.minMeters, maxElevationMeters: elevation.maxMeters,
            maxSpeedMps: WorkoutMetrics.filteredMaxSpeed(points.map { Double($0.speedMps) }, sport: sport),
            encodedPolyline: Polyline.encode(points.map(\.coordinate))
        )
        return Workout(activity: activity, points: points)
    }
}

private struct GpxTrack {
    var name: String?
    var type: String?
    var points: [TrackPoint] = []
}

/// Points without a usable position are skipped.
private final class GpxParserDelegate: NSObject, XMLParserDelegate {
    private(set) var tracks: [GpxTrack] = []
    private var track: GpxTrack?
    private var isInPoint = false
    private var point: TrackPoint?
    private var text = ""
    private let time = GpxTime()

    func parser(
        _ parser: XMLParser, didStartElement elementName: String, namespaceURI: String?,
        qualifiedName qName: String?, attributes attributeDict: [String: String]
    ) {
        text = ""
        switch elementName.lowercased() {
        case "trk":
            track = GpxTrack()
        case "trkpt":
            isInPoint = true
            guard let latitude = attributeDict["lat"].flatMap({ Double($0) }),
                  let longitude = attributeDict["lon"].flatMap({ Double($0) })
            else { return }
            let coordinate = Coordinate(latitude: latitude, longitude: longitude)
            if coordinate.isValid {
                point = TrackPoint(coordinate: coordinate, altitude: 0, timestampMillis: 0)
            }
        default:
            break
        }
    }

    func parser(_ parser: XMLParser, foundCharacters string: String) {
        text += string
    }

    func parser(_ parser: XMLParser, foundCDATA CDATABlock: Data) {
        text += String(decoding: CDATABlock, as: UTF8.self)
    }

    func parser(
        _ parser: XMLParser, didEndElement elementName: String, namespaceURI: String?, qualifiedName qName: String?
    ) {
        let value = text.trimmingCharacters(in: .whitespacesAndNewlines)
        text = ""
        switch elementName.lowercased() {
        case "trk":
            if let track, !track.points.isEmpty { tracks.append(track) }
            track = nil
        case "trkpt":
            if let point { track?.points.append(point) }
            point = nil
            isInPoint = false
        case "ele":
            if let altitude = Double(value), altitude.isFinite { point?.altitude = altitude }
        case "time":
            if let millis = time.millis(value) { point?.timestampMillis = millis }
        case "name" where !isInPoint && !value.isEmpty && track?.name == nil:
            track?.name = value
        case "type" where !isInPoint && !value.isEmpty && track?.type == nil:
            track?.type = value
        default:
            break
        }
    }
}
