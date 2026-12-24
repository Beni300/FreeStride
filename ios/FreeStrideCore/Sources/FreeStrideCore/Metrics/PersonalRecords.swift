import Foundation

public struct PersonalRecords: Equatable, Sendable {
    public struct Record: Equatable, Sendable {
        public var value: Double
        /// Title of the workout that holds the record.
        public var title: String
    }

    public var longestRunMeters: Record?
    public var longestRideMeters: Record?
    public var fastestPaceSecondsPerKm: Record?
    public var biggestClimbMeters: Record?
    /// Estimated from the average pace of runs that are at least this long.
    public var fastest1kSeconds: Record?
    public var fastest5kSeconds: Record?
    public var fastest10kSeconds: Record?
    public var biggestSkiVerticalMeters: Record?
    public var maxDownhillSpeedMps: Record?

    /// Pace and climb come from `filtered`, the workouts of the selected sport; the rest from `all`.
    public init(all: [Activity], filtered: [Activity]) {
        let runs = all.filter { $0.sport == .run }
        let rides = all.filter { $0.sport == .ride }
        let winter = all.filter(\.sport.isWinterSport)

        longestRunMeters = Self.highest(runs, by: \.distanceMeters)
        longestRideMeters = Self.highest(rides, by: \.distanceMeters)
        fastestPaceSecondsPerKm = Self.fastestPace(filtered, atLeast: 100)
        biggestClimbMeters = Self.highest(filtered, by: \.elevationGainMeters)
        fastest1kSeconds = Self.estimatedTime(runs, kilometers: 1)
        fastest5kSeconds = Self.estimatedTime(runs, kilometers: 5)
        fastest10kSeconds = Self.estimatedTime(runs, kilometers: 10)
        biggestSkiVerticalMeters = Self.highest(winter.filter { $0.verticalDropMeters > 0 }, by: \.verticalDropMeters)
        maxDownhillSpeedMps = winter
            .map { Record(value: max($0.maxDownhillSpeedMps, $0.maxSpeedMps), title: $0.title) }
            .filter { $0.value > 0 }
            .max { $0.value < $1.value }
    }

    private static func highest(_ activities: [Activity], by value: KeyPath<Activity, Double>) -> Record? {
        activities
            .max { $0[keyPath: value] < $1[keyPath: value] }
            .map { Record(value: $0[keyPath: value], title: $0.title) }
    }

    private static func fastestPace(_ activities: [Activity], atLeast meters: Double) -> Record? {
        activities
            .filter { $0.distanceMeters >= meters && $0.averagePaceSecondsPerKm > 0 }
            .min { $0.averagePaceSecondsPerKm < $1.averagePaceSecondsPerKm }
            .map { Record(value: $0.averagePaceSecondsPerKm, title: $0.title) }
    }

    private static func estimatedTime(_ runs: [Activity], kilometers: Double) -> Record? {
        fastestPace(runs, atLeast: kilometers * 1000)
            .map { Record(value: $0.value * kilometers, title: $0.title) }
    }
}
