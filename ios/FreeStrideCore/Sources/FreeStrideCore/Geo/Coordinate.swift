/// Latitude and longitude in degrees, WGS84.
public struct Coordinate: Hashable, Codable, Sendable {
    public var latitude: Double
    public var longitude: Double

    public init(latitude: Double, longitude: Double) {
        self.latitude = latitude
        self.longitude = longitude
    }

    /// False for NaN, infinity and values outside the globe, which files from elsewhere can contain.
    public var isValid: Bool {
        abs(latitude) <= 90.0 && abs(longitude) <= 180.0
    }
}
