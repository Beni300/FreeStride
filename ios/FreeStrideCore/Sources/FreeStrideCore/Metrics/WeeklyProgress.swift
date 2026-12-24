import Foundation

/// The last seven days, today included, against the weekly goals.
public struct WeeklyProgress: Equatable, Sendable {
    public var distanceMeters = 0.0
    public var verticalMeters = 0.0
    /// 0...1
    public var distanceFraction: Double
    /// 0...1
    public var verticalFraction: Double
    /// Days in a row with a workout. A day without one ends the streak only once it is over.
    public var dayStreak = 0

    public init(
        activities: [Activity], distanceGoalMeters: Double, verticalGoalMeters: Double,
        now: Date = .now, calendar: Calendar = .autoupdatingCurrent
    ) {
        func dayStart(daysAgo: Int) -> Date {
            let sameTime = calendar.date(byAdding: .day, value: -daysAgo, to: now) ?? now
            return calendar.startOfDay(for: sameTime)
        }
        let week = dayStart(daysAgo: 6)..<dayStart(daysAgo: -1)
        var activeDays: Set<Date> = []
        for activity in activities {
            let start = Date(timeIntervalSince1970: Double(activity.startTimeMillis) / 1000)
            activeDays.insert(calendar.startOfDay(for: start))
            guard week.contains(start) else { continue }
            distanceMeters += activity.distanceMeters
            let isDescent = activity.sport.isWinterSport && activity.verticalDropMeters > 0
            verticalMeters += isDescent ? activity.verticalDropMeters : activity.elevationGainMeters
        }
        distanceFraction = min(max(distanceMeters / max(distanceGoalMeters, 1), 0), 1)
        verticalFraction = min(max(verticalMeters / max(verticalGoalMeters, 1), 0), 1)

        var daysAgo = activeDays.contains(dayStart(daysAgo: 0)) ? 0 : 1
        while activeDays.contains(dayStart(daysAgo: daysAgo)) {
            dayStreak += 1
            daysAgo += 1
        }
    }
}
