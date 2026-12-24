import CoreLocation
import FreeStrideCore
import Observation

/// Where the recorder gets its GPS readings from.
@MainActor
protocol LocationSource: AnyObject {
    var onFixes: ([Fix]) -> Void { get set }
    /// Allowed, and with precise location: approximate readings are all too inaccurate to record.
    var canRecord: Bool { get }
    /// Continues in the background if called while the app is open.
    func start()
    func stop()
}

enum LocationAccess: CaseIterable {
    /// `denied` includes devices where location is off or restricted. iOS does not ask again after that.
    case notAsked, denied, approximate, ready

    init(_ status: CLAuthorizationStatus, _ accuracy: CLAccuracyAuthorization) {
        switch status {
        case .notDetermined: self = .notAsked
        case .authorizedWhenInUse, .authorizedAlways: self = accuracy == .fullAccuracy ? .ready : .approximate
        default: self = .denied
        }
    }
}

@MainActor
@Observable
final class LocationUpdates: NSObject, LocationSource, CLLocationManagerDelegate {
    /// The entry of NSLocationTemporaryUsageDescriptionDictionary that explains the question.
    static let purposeKey = "RecordWorkout"

    private(set) var access = LocationAccess.notAsked
    @ObservationIgnored var onFixes: ([Fix]) -> Void = { _ in }

    @ObservationIgnored private let manager: CLLocationManager
    @ObservationIgnored private var backgroundSession: CLBackgroundActivitySession?

    init(manager: CLLocationManager = CLLocationManager()) {
        self.manager = manager
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.activityType = .fitness
        // iOS would not resume by itself, and auto-pause needs the readings
        manager.pausesLocationUpdatesAutomatically = false
        updateAccess()
    }

    var canRecord: Bool { access == .ready }

    /// Lets iOS ask the user. Has no effect once access is denied.
    func requestAccess() {
        if access == .approximate {
            manager.requestTemporaryFullAccuracyAuthorization(withPurposeKey: Self.purposeKey)
        } else {
            manager.requestWhenInUseAuthorization()
        }
    }

    private func updateAccess() {
        access = LocationAccess(manager.authorizationStatus, manager.accuracyAuthorization)
    }

    func start() {
        guard backgroundSession == nil else { return }
        backgroundSession = CLBackgroundActivitySession()
        manager.allowsBackgroundLocationUpdates = true
        manager.startUpdatingLocation()
    }

    func stop() {
        manager.stopUpdatingLocation()
        manager.allowsBackgroundLocationUpdates = false
        backgroundSession?.invalidate()
        backgroundSession = nil
    }

    /// Both are called on the main thread, because the manager was created there. This one also reports changes
    /// made in Settings.
    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        MainActor.assumeIsolated { updateAccess() }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        let fixes = locations.map { Fix($0) }
        MainActor.assumeIsolated { onFixes(fixes) }
    }
}

extension Fix {
    /// Core Location marks unknown values with negative numbers.
    init(_ location: CLLocation) {
        self.init(
            coordinate: Coordinate(latitude: location.coordinate.latitude, longitude: location.coordinate.longitude),
            timestampMillis: location.timestamp.millis,
            accuracyMeters: location.horizontalAccuracy >= 0 ? Float(location.horizontalAccuracy) : nil,
            altitude: location.verticalAccuracy > 0 ? location.altitude : nil,
            speedMps: location.speed >= 0 ? Float(location.speed) : nil,
            bearingDegrees: location.course >= 0 ? location.course : nil
        )
    }
}

extension Date {
    /// Since 1970.
    var millis: Int64 { Int64((timeIntervalSince1970 * 1000).rounded()) }
}
