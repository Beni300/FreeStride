import Foundation

/// Google's encoded polyline format. `factor` is 1e5 everywhere in the app; the routing server uses 1e6.
public enum Polyline {
    public static func encode(_ route: [Coordinate], maxPoints: Int = 500, factor: Double = 1e5) -> String {
        var bytes: [UInt8] = []
        var previousLatitude: Int64 = 0
        var previousLongitude: Int64 = 0
        for point in route.filter(\.isValid).evenlySampled(maxPoints) {
            let latitude = scaled(point.latitude, factor)
            let longitude = scaled(point.longitude, factor)
            append(latitude - previousLatitude, to: &bytes)
            append(longitude - previousLongitude, to: &bytes)
            previousLatitude = latitude
            previousLongitude = longitude
        }
        return String(decoding: bytes, as: UTF8.self)
    }

    /// Stops at the first incomplete value.
    public static func decode(_ encoded: String, factor: Double = 1e5) -> [Coordinate] {
        var bytes = encoded.utf8.makeIterator()
        var route: [Coordinate] = []
        var latitude: Int64 = 0
        var longitude: Int64 = 0
        while let latitudeStep = nextValue(&bytes), let longitudeStep = nextValue(&bytes) {
            latitude &+= latitudeStep
            longitude &+= longitudeStep
            route.append(Coordinate(latitude: Double(latitude) / factor, longitude: Double(longitude) / factor))
        }
        return route
    }

    /// Rounds halves up, like Kotlin's `roundToLong`.
    private static func scaled(_ degrees: Double, _ factor: Double) -> Int64 {
        Int64((degrees * factor + 0.5).rounded(.down))
    }

    private static func append(_ step: Int64, to bytes: inout [UInt8]) {
        var value = step < 0 ? ~(step << 1) : step << 1
        while value >= 0x20 {
            bytes.append(UInt8((0x20 | (value & 0x1F)) + 63))
            value >>= 5
        }
        bytes.append(UInt8(value + 63))
    }

    private static func nextValue(_ bytes: inout String.UTF8View.Iterator) -> Int64? {
        var result: Int64 = 0
        var shift: Int64 = 0
        while let byte = bytes.next() {
            let bits = Int64(byte) - 63
            result |= (bits & 0x1F) << shift
            shift += 5
            if bits < 0x20 {
                return result & 1 != 0 ? ~(result >> 1) : result >> 1
            }
        }
        return nil
    }
}

extension Array {
    /// At most `maxCount` evenly spaced elements, always with the first and the last one.
    func evenlySampled(_ maxCount: Int) -> [Element] {
        guard count > maxCount, maxCount >= 2 else { return self }
        let step = Double(count - 1) / Double(maxCount - 1)
        var sampled: [Element] = []
        sampled.reserveCapacity(maxCount)
        for index in 0..<(maxCount - 1) {
            sampled.append(self[Int(Double(index) * step)])
        }
        sampled.append(self[count - 1])
        return sampled
    }
}
