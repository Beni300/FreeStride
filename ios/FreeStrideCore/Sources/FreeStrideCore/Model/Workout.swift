import Foundation

/// One recorded GPS point. Times are milliseconds since 1970, as on Android.
public struct TrackPoint: Hashable, Sendable {
    public var coordinate: Coordinate
    /// Meters above sea level; NaN while unknown.
    public var altitude: Double
    public var timestampMillis: Int64
    public var speedMps: Float
    public var accuracyMeters: Float
    /// Recorded while riding a ski lift. Lifts are drawn, but never counted.
    public var isLift: Bool

    public init(
        coordinate: Coordinate, altitude: Double, timestampMillis: Int64,
        speedMps: Float = 0, accuracyMeters: Float = 5, isLift: Bool = false
    ) {
        self.coordinate = coordinate
        self.altitude = altitude
        self.timestampMillis = timestampMillis
        self.speedMps = speedMps
        self.accuracyMeters = accuracyMeters
        self.isLift = isLift
    }
}

/// The figures of a saved workout, without its track.
public struct Activity: Identifiable, Hashable, Sendable {
    public var id: UUID
    public var title: String
    public var sport: SportType
    public var startTimeMillis: Int64
    public var durationMillis: Int64
    public var movingDurationMillis: Int64
    public var distanceMeters: Double
    public var averagePaceSecondsPerKm: Double
    public var elevationGainMeters: Double
    public var elevationLossMeters: Double
    public var minElevationMeters: Double
    public var maxElevationMeters: Double
    public var maxSpeedMps: Double
    public var runsCount: Int
    public var downhillDistanceMeters: Double
    public var downhillDurationMillis: Int64
    public var verticalDropMeters: Double
    public var maxDownhillSpeedMps: Double
    /// The simplified route for list thumbnails.
    public var encodedPolyline: String
    public var gearID: UUID?
    public var pisteSummary: String

    public init(
        id: UUID = UUID(), title: String, sport: SportType, startTimeMillis: Int64, durationMillis: Int64,
        movingDurationMillis: Int64 = 0, distanceMeters: Double = 0, averagePaceSecondsPerKm: Double = 0,
        elevationGainMeters: Double = 0, elevationLossMeters: Double = 0,
        minElevationMeters: Double = 0, maxElevationMeters: Double = 0, maxSpeedMps: Double = 0,
        runsCount: Int = 0, downhillDistanceMeters: Double = 0, downhillDurationMillis: Int64 = 0,
        verticalDropMeters: Double = 0, maxDownhillSpeedMps: Double = 0,
        encodedPolyline: String = "", gearID: UUID? = nil, pisteSummary: String = ""
    ) {
        self.id = id
        self.title = title
        self.sport = sport
        self.startTimeMillis = startTimeMillis
        self.durationMillis = durationMillis
        self.movingDurationMillis = movingDurationMillis
        self.distanceMeters = distanceMeters
        self.averagePaceSecondsPerKm = averagePaceSecondsPerKm
        self.elevationGainMeters = elevationGainMeters
        self.elevationLossMeters = elevationLossMeters
        self.minElevationMeters = minElevationMeters
        self.maxElevationMeters = maxElevationMeters
        self.maxSpeedMps = maxSpeedMps
        self.runsCount = runsCount
        self.downhillDistanceMeters = downhillDistanceMeters
        self.downhillDurationMillis = downhillDurationMillis
        self.verticalDropMeters = verticalDropMeters
        self.maxDownhillSpeedMps = maxDownhillSpeedMps
        self.encodedPolyline = encodedPolyline
        self.gearID = gearID
        self.pisteSummary = pisteSummary
    }
}

/// A workout with its track, as imported, exported and saved.
public struct Workout: Hashable, Sendable {
    public var activity: Activity
    public var points: [TrackPoint]

    public init(activity: Activity, points: [TrackPoint]) {
        self.activity = activity
        self.points = points
    }
}
