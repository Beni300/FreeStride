import Foundation

/// Writes FreeStride GPX v1 (`shared/backup/gpx-v1.md`), in the same layout as Android.
public enum GpxWriter {
    private static let rootTag = #"""
        <gpx version="1.1" creator="FreeStride" xmlns="http://www.topografix.com/GPX/1/1" \#
        xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" \#
        xsi:schemaLocation="http://www.topografix.com/GPX/1/1 http://www.topografix.com/GPX/1/1/gpx.xsd">
        """#

    public static func write(_ workouts: [Workout], now: Int64) -> String {
        let time = GpxTime()
        let title = workouts.count == 1 ? workouts[0].activity.title : "FreeStride Export (\(workouts.count) activities)"
        var lines: [String] = [
            #"<?xml version="1.0" encoding="UTF-8"?>"#,
            rootTag,
            "  <metadata>",
            "    <name>\(escaped(title))</name>",
            "    <time>\(time.string(millis: workouts.first?.activity.startTimeMillis ?? now))</time>",
            "  </metadata>",
        ]
        for workout in workouts {
            let activity = workout.activity
            lines.append("  <trk>")
            lines.append("    <name>\(escaped(activity.title))</name>")
            lines.append("    <type>\(activity.sport.gpxType)</type>")
            lines.append("    <trkseg>")
            for point in workout.points {
                let elevation = String(format: "%.2f", point.altitude.isFinite ? point.altitude : 0)
                lines.append(position(point.coordinate))
                lines.append("        <ele>\(elevation)</ele>")
                lines.append("        <time>\(time.string(millis: point.timestampMillis))</time>")
                lines.append("      </trkpt>")
            }
            if workout.points.isEmpty {
                // Old workouts have only the route line; their times are spread evenly
                let route = Polyline.decode(activity.encodedPolyline)
                let step = route.count > 1 ? activity.durationMillis / Int64(route.count - 1) : 0
                for (index, coordinate) in route.enumerated() {
                    lines.append(position(coordinate))
                    lines.append("        <time>\(time.string(millis: activity.startTimeMillis + Int64(index) * step))</time>")
                    lines.append("      </trkpt>")
                }
            }
            lines.append("    </trkseg>")
            lines.append("  </trk>")
        }
        lines.append("</gpx>\n")
        return lines.joined(separator: "\n")
    }

    /// Workouts that lie entirely inside a privacy zone have no route left and must not be reported as saved.
    public static func hasRoute(_ workout: Workout) -> Bool {
        !workout.points.isEmpty || !workout.activity.encodedPolyline.isEmpty
    }

    private static func position(_ coordinate: Coordinate) -> String {
        String(format: #"      <trkpt lat="%.7f" lon="%.7f">"#, coordinate.latitude, coordinate.longitude)
    }

    private static func escaped(_ text: String) -> String {
        text
            // XML 1.0 has no way to write other control characters, and one would make the backup unreadable
            .filter { character in !character.unicodeScalars.contains { $0.value < 0x20 && !"\t\n\r".unicodeScalars.contains($0) } }
            .replacingOccurrences(of: "&", with: "&amp;")
            .replacingOccurrences(of: "<", with: "&lt;")
            .replacingOccurrences(of: ">", with: "&gt;")
            .replacingOccurrences(of: "\"", with: "&quot;")
            .replacingOccurrences(of: "'", with: "&apos;")
    }
}
