import Foundation

/// Turns a rough line drawn by hand into stops the router can follow. Only iOS snaps drawings; with snapping off,
/// and always on Android, they stay exactly as drawn.
public enum Freehand {
    /// Most detailed first. Fewer stops follow the drawing less closely, which gives the other ways to choose from
    /// and leaves out points that no path leads to. Ten is the most one request may have.
    static let stopCounts = [10, 6, 4]
    static let maxWays = 3
    /// The ends of a loop drawn by hand rarely meet; this share of its length still counts as closed.
    private static let closingShare = 0.15
    /// Bends smaller than this share of the length are the tremble of the finger.
    private static let bendShare = 0.02
    private static let minBendMeters = 15.0

    /// False for a touch that hardly moved, which was no drawing. `points` are places on the screen.
    public static func isStroke(_ points: [CGPoint]) -> Bool {
        guard let first = points.first else { return false }
        return points.contains { hypot($0.x - first.x, $0.y - first.y) >= 24 }
    }

    public static func isLoop(_ line: [Coordinate]) -> Bool {
        guard line.count >= 4, let first = line.first, let last = line.last else { return false }
        return Geodesy.sphericalMeters(from: first, to: last) <= closingShare * RoutePlanning.meters(line)
    }

    /// The ends of the line and its most distinct bends, at most `maxCount` points. A loop ends where it starts.
    public static func stops(along line: [Coordinate], maxCount: Int) -> [Coordinate] {
        guard line.count >= 3 else { return line }
        var line = line
        if isLoop(line) { line[line.count - 1] = line[0] }
        let tolerance = max(minBendMeters, bendShare * RoutePlanning.meters(line))
        var kept = [0, line.count - 1]
        while kept.count < maxCount {
            var farthest = (index: 0, meters: tolerance)
            for (start, end) in zip(kept, kept.dropFirst()) {
                for index in start..<end where index > start {
                    let meters = RouteNavigator.distanceMeters(
                        from: line[index], toSegmentFrom: line[start], to: line[end]
                    )
                    if meters > farthest.meters { farthest = (index, meters) }
                }
            }
            guard farthest.index > 0 else { break }
            kept.append(farthest.index)
            kept.sort()
        }
        return kept.map { line[$0] }
    }

    /// Drops points that lie less than `toleranceMeters` off the line, but keeps its shape.
    public static func thinned(_ line: [Coordinate], toleranceMeters: Double) -> [Coordinate] {
        guard line.count > 2 else { return line }
        var isKept = [Bool](repeating: false, count: line.count)
        isKept[0] = true
        isKept[line.count - 1] = true
        var open = [(0, line.count - 1)]
        while let (start, end) = open.popLast() {
            var farthest = (index: 0, meters: toleranceMeters)
            for index in start..<end where index > start {
                let meters = RouteNavigator.distanceMeters(
                    from: line[index], toSegmentFrom: line[start], to: line[end]
                )
                if meters > farthest.meters { farthest = (index, meters) }
            }
            guard farthest.index > 0 else { continue }
            isKept[farthest.index] = true
            open.append((start, farthest.index))
            open.append((farthest.index, end))
        }
        return zip(line, isKept).filter(\.1).map(\.0)
    }
}
