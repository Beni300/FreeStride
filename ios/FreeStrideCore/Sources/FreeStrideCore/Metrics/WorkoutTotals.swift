import Foundation

public struct WorkoutTotals: Equatable, Sendable {
    public var count = 0
    public var distanceMeters = 0.0
    public var durationMillis: Int64 = 0
    public var elevationGainMeters = 0.0

    public init(_ activities: [Activity]) {
        for activity in activities {
            count += 1
            distanceMeters += activity.distanceMeters
            durationMillis += activity.durationMillis
            elevationGainMeters += activity.elevationGainMeters
        }
    }
}

/// The totals of one week or month.
public struct PeriodTotals: Identifiable, Equatable, Sendable {
    /// Ends when the next period starts.
    public var interval: DateInterval
    public var totals: WorkoutTotals

    public var id: Date { interval.start }

    /// The current period and the ones before it, oldest first. Periods without a workout are included.
    /// Weeks start on the first weekday of the calendar.
    public static func last(
        _ count: Int, _ unit: Calendar.Component, of activities: [Activity],
        now: Date = .now, calendar: Calendar = .autoupdatingCurrent
    ) -> [PeriodTotals] {
        guard let current = calendar.dateInterval(of: unit, for: now) else { return [] }
        return (0..<count).reversed().compactMap { periodsAgo in
            guard
                let start = calendar.date(byAdding: unit, value: -periodsAgo, to: current.start),
                let interval = calendar.dateInterval(of: unit, for: start)
            else { return nil }
            let matching = activities.filter { activity in
                activity.startDate >= interval.start && activity.startDate < interval.end
            }
            return PeriodTotals(interval: interval, totals: WorkoutTotals(matching))
        }
    }
}
