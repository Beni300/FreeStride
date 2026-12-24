import Foundation

/// `distance` in km or miles, `value` in the unit of the chart.
public struct ChartPoint: Hashable, Sendable {
    public var distance: Double
    public var value: Double
}

/// Altitude in meters or feet.
public struct ElevationChart: Equatable, Sendable {
    public var points: [ChartPoint]
    public var minValue: Double
    public var maxValue: Double
    public var gainValue: Double

    /// Nil when there is nothing to draw.
    public init?(points: [TrackPoint], useMiles: Bool, maxPoints: Int = 80) {
        let altitudes = WorkoutMetrics.fillingUnknownAltitudes(points.map(\.altitude))
        guard points.count >= 2, let summary = WorkoutMetrics.elevationSummary(altitudes) else { return nil }
        let factor = useMiles ? WorkoutFormat.feetPerMeter : 1
        let series = chartSeries(
            route: points.map(\.coordinate), values: altitudes.map { $0 * factor },
            useMiles: useMiles, maxPoints: maxPoints
        )
        self.points = series
        minValue = series.map(\.value).min() ?? 0
        maxValue = series.map(\.value).max() ?? 0
        gainValue = summary.gainMeters * factor
    }
}

/// Speed in km/h or mph.
public struct SpeedChart: Equatable, Sendable {
    public var points: [ChartPoint]
    public var maxValue: Double
    public var averageValue: Double
    public var peak: ChartPoint

    /// Nil when there is nothing to draw. Without `averageSpeedMps` the average of all moving points is used.
    public init?(
        points: [TrackPoint], sport: SportType, useMiles: Bool, averageSpeedMps: Double = 0, maxPoints: Int = 80
    ) {
        guard points.count >= 2 else { return nil }
        let cap = sport.maxPlausibleSpeedMps
        let route = points.map(\.coordinate)
        let distances = WorkoutMetrics.cumulativeMeters(route)
        let speeds = points.indices.map { index -> Double in
            let reported = Double(points[index].speedMps)
            if reported > 0, reported <= cap { return reported }
            guard index > 0 else { return 0 }
            let millis = points[index].timestampMillis - points[index - 1].timestampMillis
            guard millis > 0 else { return 0 }
            let derived = (distances[index] - distances[index - 1]) / (Double(millis) / 1000)
            return derived <= cap ? derived : 0
        }

        let factor = WorkoutFormat.speedPerMps(useMiles: useMiles)
        let series = chartSeries(
            route: route, values: speeds.map { $0 * factor }, useMiles: useMiles, maxPoints: maxPoints
        )
        guard let peak = series.max(by: { $0.value < $1.value }) else { return nil }
        let highest = max(WorkoutMetrics.filteredMaxSpeed(speeds, sport: sport) * factor, peak.value)
        guard highest >= 0.5 else { return nil }

        let moving = speeds.filter { $0 >= WorkoutMetrics.minMovingSpeedMps }
        let movingAverage = moving.isEmpty ? 0 : moving.reduce(0, +) / Double(moving.count)
        let average = averageSpeedMps > 0 ? min(averageSpeedMps, cap) : movingAverage
        self.points = series
        self.peak = peak
        maxValue = highest
        averageValue = min(average * factor, highest)
    }
}

/// Smooths over five neighbours and keeps at most `maxPoints` points.
private func chartSeries(route: [Coordinate], values: [Double], useMiles: Bool, maxPoints: Int) -> [ChartPoint] {
    let metersPerUnit = WorkoutFormat.metersPerUnit(useMiles: useMiles)
    let points = zip(WorkoutMetrics.cumulativeMeters(route), values).map { meters, value in
        ChartPoint(distance: meters / metersPerUnit, value: value)
    }
    guard points.count > 2 else { return points }
    return points.indices.map { index in
        let window = points[max(0, index - 2)...min(points.count - 1, index + 2)]
        let sum = window.reduce(0) { $0 + $1.value }
        return ChartPoint(distance: points[index].distance, value: sum / Double(window.count))
    }
    .evenlySampled(maxPoints)
}
