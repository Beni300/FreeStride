import Foundation

/// Android measures live distance, splits and imports on the ellipsoid and everything else on a sphere.
/// Both are kept, so that numbers match between the platforms.
public enum Geodesy {
    /// Great-circle distance on a sphere.
    public static func sphericalMeters(from start: Coordinate, to end: Coordinate) -> Double {
        let cosines: Double = cos(radians(start.latitude)) * cos(radians(end.latitude))
        let sinHalfLatitude = sin(radians(end.latitude - start.latitude) / 2)
        let sinHalfLongitude = sin(radians(end.longitude - start.longitude) / 2)
        let a: Double = sinHalfLatitude * sinHalfLatitude + cosines * sinHalfLongitude * sinHalfLongitude
        let halfAngle: Double = atan2(a.squareRoot(), max(0, 1 - a).squareRoot())
        return 6_371_000.0 * 2 * halfAngle
    }

    /// Distance on the WGS84 ellipsoid, like `Location.distanceTo` on Android.
    public static func ellipsoidalMeters(from start: Coordinate, to end: Coordinate) -> Double {
        ellipsoidal(from: start, to: end).meters
    }

    /// Direction of travel at `start` on the WGS84 ellipsoid, 0..<360 degrees.
    public static func bearingDegrees(from start: Coordinate, to end: Coordinate) -> Double {
        let degrees = ellipsoidal(from: start, to: end).bearing * 180 / .pi
        return (degrees + 360).truncatingRemainder(dividingBy: 360)
    }

    /// Smallest angle between two directions, 0...180 degrees.
    static func angleBetween(_ a: Double, _ b: Double) -> Double {
        let difference = abs(a - b).truncatingRemainder(dividingBy: 360)
        return difference > 180 ? 360 - difference : difference
    }

    static func radians(_ degrees: Double) -> Double {
        degrees * .pi / 180
    }

    /// Vincenty's inverse formula, in small typed steps to keep compile times low. Only points on opposite sides of the globe do not converge.
    private static func ellipsoidal(from start: Coordinate, to end: Coordinate) -> (meters: Double, bearing: Double) {
        let majorAxis = 6_378_137.0
        let minorAxis = 6_356_752.3142
        let flattening = (majorAxis - minorAxis) / majorAxis
        let eccentricity: Double = (majorAxis * majorAxis - minorAxis * minorAxis) / (minorAxis * minorAxis)

        let longitudeDifference = radians(end.longitude - start.longitude)
        let u1 = atan((1 - flattening) * tan(radians(start.latitude)))
        let u2 = atan((1 - flattening) * tan(radians(end.latitude)))
        let (sinU1, cosU1) = (sin(u1), cos(u1))
        let (sinU2, cosU2) = (sin(u2), cos(u2))

        var lambda = longitudeDifference
        var meters = 0.0
        var bearing = 0.0
        for _ in 0..<20 {
            let previousLambda = lambda
            let sinLambda = sin(lambda)
            let cosLambda = cos(lambda)
            let east = cosU2 * sinLambda
            let north: Double = cosU1 * sinU2 - sinU1 * cosU2 * cosLambda
            bearing = atan2(east, north)

            let sinSigma = (east * east + north * north).squareRoot()
            let cosSigma: Double = sinU1 * sinU2 + cosU1 * cosU2 * cosLambda
            let sigma = atan2(sinSigma, cosSigma)
            let sinAlpha: Double = sinSigma == 0 ? 0 : cosU1 * cosU2 * sinLambda / sinSigma
            let cosSquaredAlpha: Double = 1 - sinAlpha * sinAlpha
            let cos2SigmaM: Double = cosSquaredAlpha == 0 ? 0 : cosSigma - 2 * sinU1 * sinU2 / cosSquaredAlpha
            let cosSquared2SigmaM = cos2SigmaM * cos2SigmaM

            let uSquared = cosSquaredAlpha * eccentricity
            let a1: Double = 320 - 175 * uSquared
            let a2: Double = uSquared * a1 - 768
            let a3: Double = uSquared * a2 + 4096
            let a: Double = 1 + uSquared / 16384 * a3
            let b1: Double = 74 - 47 * uSquared
            let b2: Double = uSquared * b1 - 128
            let b3: Double = uSquared * b2 + 256
            let b: Double = uSquared / 1024 * b3
            let c1: Double = 4 - 3 * cosSquaredAlpha
            let c: Double = flattening / 16 * cosSquaredAlpha * (4 + flattening * c1)

            let innerSigma: Double = cosSigma * (2 * cosSquared2SigmaM - 1)
            let cubic1: Double = 4 * sinSigma * sinSigma - 3
            let cubic2: Double = 4 * cosSquared2SigmaM - 3
            let innerCubic: Double = b / 6 * cos2SigmaM * cubic1 * cubic2
            let deltaSigma: Double = b * sinSigma * (cos2SigmaM + b / 4 * (innerSigma - innerCubic))
            meters = minorAxis * a * (sigma - deltaSigma)

            let correction: Double = sigma + c * sinSigma * (cos2SigmaM + c * innerSigma)
            lambda = longitudeDifference + (1 - c) * flattening * sinAlpha * correction
            if abs(lambda - previousLambda) < 1e-12 { break }
        }
        return (meters, bearing)
    }
}
