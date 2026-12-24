import CoreLocation
import FreeStrideCore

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

@MainActor
final class LocationUpdates: NSObject, LocationSource, CLLocationManagerDelegate {
    var onFixes: ([Fix]) -> Void = { _ in }

    private let manager: CLLocationManager
    private var backgroundSession: CLBackgroundActivitySession?

    init(manager: CLLocationManager = CLLocationManager()) {
        self.manager = manager
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyBest
        manager.activityType = .fitness
        // iOS would not resume by itself, and auto-pause needs the readings
        manager.pausesLocationUpdatesAutomatically = false
    }

    var canRecord: Bool {
        let isAllowed = [.authorizedWhenInUse, .authorizedAlways].contains(manager.authorizationStatus)
        return isAllowed && manager.accuracyAuthorization == .fullAccuracy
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

    /// Called on the main thread, because the manager was created there.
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
