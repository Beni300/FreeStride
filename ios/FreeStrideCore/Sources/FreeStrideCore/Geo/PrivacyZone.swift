import Foundation

/// The start and end of a route inside a zone are removed from everything that leaves the device.
public struct PrivacyZone: Identifiable, Hashable, Sendable {
    public var id: UUID
    public var name: String
    public var center: Coordinate
    public var radiusMeters: Double

    public init(id: UUID = UUID(), name: String, center: Coordinate, radiusMeters: Double = 300) {
        self.id = id
        self.name = name
        self.center = center
        self.radiusMeters = radiusMeters
    }

    public func contains(_ coordinate: Coordinate) -> Bool {
        Geodesy.sphericalMeters(from: coordinate, to: center) <= radiusMeters
    }

    /// Removes the elements at both ends that lie inside a zone.
    public static func clip<Element>(
        _ elements: [Element], zones: [PrivacyZone], coordinate: (Element) -> Coordinate
    ) -> [Element] {
        let isPrivate = elements.map { element in
            let position = coordinate(element)
            return zones.contains { $0.contains(position) }
        }
        guard let first = isPrivate.firstIndex(of: false), let last = isPrivate.lastIndex(of: false) else {
            return []
        }
        return Array(elements[first...last])
    }

    /// Every GPX export must go through this; backups keep the full route. The stored route line is clipped
    /// as well, because `GpxWriter` falls back to it when there are no points.
    public static func clipForExport(_ workout: Workout, zones: [PrivacyZone]) -> Workout {
        guard !zones.isEmpty else { return workout }
        var clipped = workout
        clipped.points = clip(workout.points, zones: zones, coordinate: \.coordinate)
        if workout.points.isEmpty {
            let route = Polyline.decode(workout.activity.encodedPolyline)
            clipped.activity.encodedPolyline = Polyline.encode(clip(route, zones: zones) { $0 })
        } else {
            clipped.activity.encodedPolyline = ""
        }
        return clipped
    }
}
