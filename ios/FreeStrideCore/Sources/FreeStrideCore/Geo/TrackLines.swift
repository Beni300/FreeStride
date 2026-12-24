/// A track as lines to draw. Where a lift begins or ends, both lines share a point, so that there is no gap.
public struct TrackLines: Equatable, Sendable {
    public private(set) var runs: [[Coordinate]] = []
    public private(set) var lifts: [[Coordinate]] = []

    public init(_ points: [TrackPoint]) {
        var line: [Coordinate] = []
        var isLift = false
        for point in points {
            if point.isLift != isLift {
                add(line, isLift: isLift)
                line = Array(line.suffix(1))
                isLift = point.isLift
            }
            line.append(point.coordinate)
        }
        add(line, isLift: isLift)
    }

    private mutating func add(_ line: [Coordinate], isLift: Bool) {
        guard line.count >= 2 else { return }
        if isLift {
            lifts.append(line)
        } else {
            runs.append(line)
        }
    }
}
