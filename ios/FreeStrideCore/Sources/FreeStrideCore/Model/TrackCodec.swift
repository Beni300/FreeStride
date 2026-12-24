import Foundation

/// Stores a track as one block of data. Version 1, little-endian: the letters `FST1`, the number of points
/// (UInt32), then 41 bytes per point in the order of `encode`.
public enum TrackCodec {
    public struct Unreadable: Error {}

    private static let magic = Array("FST1".utf8)
    private static let headerSize = 8
    private static let pointSize = 41

    public static func encode(_ points: [TrackPoint]) -> Data {
        var bytes: [UInt8] = []
        bytes.reserveCapacity(headerSize + points.count * pointSize)
        func append<Value: FixedWidthInteger>(_ value: Value) {
            withUnsafeBytes(of: value.littleEndian) { bytes.append(contentsOf: $0) }
        }
        bytes += magic
        append(UInt32(points.count))
        for point in points {
            append(point.coordinate.latitude.bitPattern)
            append(point.coordinate.longitude.bitPattern)
            append(point.altitude.bitPattern)
            append(point.timestampMillis)
            append(point.speedMps.bitPattern)
            append(point.accuracyMeters.bitPattern)
            append(UInt8(point.isLift ? 1 : 0))
        }
        return Data(bytes)
    }

    public static func decode(_ data: Data) throws -> [TrackPoint] {
        let bytes = [UInt8](data)
        guard bytes.count >= headerSize, bytes.starts(with: magic) else { throw Unreadable() }
        var position = magic.count
        func next<Value: FixedWidthInteger>(_ type: Value.Type) -> Value {
            var value: Value = 0
            for index in 0..<(Value.bitWidth / 8) {
                value |= Value(truncatingIfNeeded: bytes[position + index]) << (8 * index)
            }
            position += Value.bitWidth / 8
            return value
        }
        let count = Int(next(UInt32.self))
        guard bytes.count == headerSize + count * pointSize else { throw Unreadable() }
        return (0..<count).map { _ in
            // Evaluated from top to bottom, in the order of the file
            let latitude = Double(bitPattern: next(UInt64.self))
            let longitude = Double(bitPattern: next(UInt64.self))
            let altitude = Double(bitPattern: next(UInt64.self))
            let timestampMillis = next(Int64.self)
            let speed = Float(bitPattern: next(UInt32.self))
            let accuracy = Float(bitPattern: next(UInt32.self))
            return TrackPoint(
                coordinate: Coordinate(latitude: latitude, longitude: longitude), altitude: altitude,
                timestampMillis: timestampMillis, speedMps: speed, accuracyMeters: accuracy,
                isLift: next(UInt8.self) != 0
            )
        }
    }
}
