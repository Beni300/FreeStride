import Foundation

public struct Gear: Identifiable, Hashable, Sendable {
    /// Raw values as stored on Android.
    public enum Kind: String, CaseIterable, Codable, Sendable {
        case shoe = "SHOE"
        case bike = "BIKE"
        case skis = "SKIS"
    }

    public var id: UUID
    public var name: String
    public var kind: Kind
    public var distanceMeters: Double
    public var verticalMeters: Double
    /// Distance after which it should be replaced; 0 for never.
    public var thresholdMeters: Double
    public var isActive: Bool

    public init(
        id: UUID = UUID(), name: String, kind: Kind, distanceMeters: Double = 0, verticalMeters: Double = 0,
        thresholdMeters: Double = 500_000, isActive: Bool = true
    ) {
        self.id = id
        self.name = name
        self.kind = kind
        self.distanceMeters = distanceMeters
        self.verticalMeters = verticalMeters
        self.thresholdMeters = thresholdMeters
        self.isActive = isActive
    }

    public var isNearThreshold: Bool {
        thresholdMeters > 0 && distanceMeters >= thresholdMeters * 0.85
    }
}
