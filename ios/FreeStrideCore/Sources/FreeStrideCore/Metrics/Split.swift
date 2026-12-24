import Foundation

public struct Split: Hashable, Sendable {
    /// Counted from 1.
    public var index: Int
    public var distanceMeters: Double
    public var durationMillis: Int64
    public var paceSecondsPerKm: Double
    public var elevationDeltaMeters: Double

    /// One split per km or mile. A remainder of at least 50 m becomes the last, shorter split.
    public static func splits(of points: [TrackPoint], useMiles: Bool) -> [Split] {
        let length = WorkoutFormat.metersPerUnit(useMiles: useMiles)
        var splits: [Split] = []
        var start = 0
        var meters = 0.0
        for index in points.indices.dropFirst() {
            meters += Geodesy.ellipsoidalMeters(from: points[index - 1].coordinate, to: points[index].coordinate)
            let isRemainder = index == points.count - 1 && meters >= 50
            guard meters >= length || isRemainder else { continue }
            let millis = max(1000, points[index].timestampMillis - points[start].timestampMillis)
            splits.append(Split(
                index: splits.count + 1,
                distanceMeters: meters,
                durationMillis: millis,
                paceSecondsPerKm: Double(millis) / meters,
                elevationDeltaMeters: points[index].altitude - points[start].altitude
            ))
            start = index
            meters = 0
        }
        return splits
    }
}
