import Foundation
import FreeStrideCore
@testable import FreeStride

/// Sends only the readings that a test hands to `onFixes`.
@MainActor
final class FakeLocationSource: LocationSource {
    var onFixes: ([Fix]) -> Void = { _ in }
    var canRecord = true
    var isRunning = false
    func start() { isRunning = true }
    func stop() { isRunning = false }
}

/// Holds nothing and saves nothing.
actor FullDisk: ActivityStore {
    struct Full: Error {}
    func activities() -> [Activity] { [] }
    func workout(id: UUID) -> Workout? { nil }
    func save(_ workout: Workout) throws { throw Full() }
    func delete(id: UUID) {}
    func importNew(_ workouts: [Workout]) -> Int { 0 }
}

/// Newest first, as they are handed in.
actor MemoryStore: ActivityStore {
    struct Broken: Error {}
    private var workouts: [Workout]
    private var isBroken = false

    init(_ workouts: [Workout]) {
        self.workouts = workouts
    }

    func breakDown() { isBroken = true }

    func activities() throws -> [Activity] {
        if isBroken { throw Broken() }
        return workouts.map(\.activity)
    }

    func workout(id: UUID) -> Workout? { workouts.first { $0.activity.id == id } }
    func save(_ workout: Workout) { workouts.insert(workout, at: 0) }
    func delete(id: UUID) { workouts.removeAll { $0.activity.id == id } }
    func importNew(_ workouts: [Workout]) -> Int { 0 }
}

extension Workout {
    /// 2 km around the Île de la Cité in Paris, an hour ago.
    static let sampleRun: Workout = {
        let start = Int64(Date.now.timeIntervalSince1970 * 1000) - 3_600_000
        let points = (0...180).map { (step: Int) -> TrackPoint in
            let angle: Double = Double(step) * Double.pi / 90
            let latitude: Double = 48.8555 + 0.0025 * sin(angle)
            let longitude: Double = 2.3470 + 0.0055 * cos(angle)
            let altitude: Double = 40 + 8 * sin(angle * 3)
            return TrackPoint(
                coordinate: Coordinate(latitude: latitude, longitude: longitude),
                altitude: altitude, timestampMillis: start + Int64(step) * 4000, speedMps: 3.5
            )
        }
        return Workout(
            activity: Activity(
                title: "Morning Run", sport: .run, startTimeMillis: start, durationMillis: 760_000,
                movingDurationMillis: 720_000, distanceMeters: 2180, averagePaceSecondsPerKm: 330,
                elevationGainMeters: 48, elevationLossMeters: 48, minElevationMeters: 32, maxElevationMeters: 48,
                maxSpeedMps: 4.2, encodedPolyline: Polyline.encode(points.map(\.coordinate))
            ),
            points: points
        )
    }()

    /// Up with a lift and down again near Zermatt, three weeks ago.
    static let sampleSkiDay: Workout = {
        let start = Int64(Date.now.timeIntervalSince1970 * 1000) - 21 * 86_400_000
        let points = (0...120).map { (step: Int) -> TrackPoint in
            let height: Double = 1 - abs(Double(step) - 60) / 60
            let turn: Double = step > 60 ? 0.0040 * sin(height * 9) : 0
            let altitude: Double = 2200 + 600 * height
            return TrackPoint(
                coordinate: Coordinate(latitude: 45.9850 - 0.0200 * height, longitude: 7.7200 + turn),
                altitude: altitude, timestampMillis: start + Int64(step) * 10_000, speedMps: 9,
                isLift: step < 60
            )
        }
        return Workout(
            activity: Activity(
                title: "Afternoon Ski", sport: .ski, startTimeMillis: start, durationMillis: 1_200_000,
                movingDurationMillis: 600_000, distanceMeters: 3400, averagePaceSecondsPerKm: 176,
                elevationLossMeters: 600, minElevationMeters: 2200, maxElevationMeters: 2800, maxSpeedMps: 16,
                runsCount: 1, downhillDistanceMeters: 3400, downhillDurationMillis: 600_000,
                verticalDropMeters: 600, maxDownhillSpeedMps: 16,
                encodedPolyline: Polyline.encode(points.map(\.coordinate))
            ),
            points: points
        )
    }()
}

actor MemoryRoutes: RouteStore {
    private var stored: [PlannedRoute] = []
    func routes() -> [PlannedRoute] { stored }
    func save(_ route: PlannedRoute) {
        stored.removeAll { $0.id == route.id }
        stored.insert(route, at: 0)
    }
    func delete(id: UUID) { stored.removeAll { $0.id == id } }
}

/// Answers like the routing server. One more point per leg marks it as snapped: east of the line on foot, west by
/// bike.
actor FakeRouter {
    private var isOnline: Bool
    private var isHeld = false
    private var isBusy: Bool
    /// The costing for which there are no paths.
    private let refused: String?
    /// The latitude to which no path leads.
    private let water: Double?
    /// The longest way it answers, in degrees of latitude.
    private let reach: Double

    init(
        isOnline: Bool = true, isBusy: Bool = false, refused: String? = nil, water: Double? = nil,
        reach: Double = .infinity
    ) {
        self.isOnline = isOnline
        self.isBusy = isBusy
        self.refused = refused
        self.water = water
        self.reach = reach
    }

    func set(isOnline: Bool) { self.isOnline = isOnline }
    func set(isBusy: Bool) { self.isBusy = isBusy }
    /// Lets all requests wait.
    func hold() { isHeld = true }
    func release() { isHeld = false }

    func answer(_ body: Data?) async throws -> HttpReply {
        struct Request: Decodable {
            struct Location: Decodable {
                let lat: Double
                let lon: Double
            }
            let costing: String
            let locations: [Location]?
            let encoded_polyline: String?
        }
        while isHeld { try await Task.sleep(for: .milliseconds(10)) }
        guard isOnline else { throw URLError(.notConnectedToInternet) }
        if isBusy { return HttpReply(code: 503, body: Data()) }
        let request = try JSONDecoder().decode(Request.self, from: body ?? Data())
        guard let locations = request.locations else { return try surfaces(along: request.encoded_polyline ?? "") }
        if request.costing == refused || locations.contains(where: { $0.lat == water }) {
            return HttpReply(code: 400, body: Data(#"{"error_code":442}"#.utf8))
        }
        if zip(locations, locations.dropFirst()).contains(where: { abs($0.lat - $1.lat) > reach }) {
            return HttpReply(code: 400, body: Data(#"{"error_code":154}"#.utf8))
        }
        let stops = locations.map { Coordinate(latitude: $0.lat, longitude: $0.lon) }
        func trip(_ side: Double) -> [String: Any] {
            ["legs": zip(stops, stops.dropFirst()).map { from, to in
                let bend = Coordinate(latitude: from.latitude, longitude: from.longitude + side)
                return ["shape": Polyline.encode([from, bend, to], factor: 1e6)]
            }]
        }
        let side = request.costing == "bicycle" ? -0.001 : 0.001
        let others = stops.count == 2 ? [["trip": trip(side * 2)]] : []
        let reply: [String: Any] = ["trip": trip(side), "alternates": others]
        return HttpReply(code: 200, body: try JSONSerialization.data(withJSONObject: reply))
    }
}

extension FakeRouter {
    /// One after the other, from a busy road to a trail.
    private func surfaces(along shape: String) throws -> HttpReply {
        let kinds = [("paved_smooth", "road", "primary"), ("paved", "footway", "service_other"),
                     ("compacted", "track", "service_other"), ("dirt", "path", "service_other")]
        let edges = (0..<(Polyline.decode(shape, factor: 1e6).count - 1)).map { index -> [String: Any] in
            let (surface, use, road) = kinds[index % kinds.count]
            return ["surface": surface, "use": use, "road_class": road, "begin_shape_index": index,
                    "end_shape_index": index + 1]
        }
        let reply: [String: Any] = ["shape": shape, "edges": edges]
        return HttpReply(code: 200, body: try JSONSerialization.data(withJSONObject: reply))
    }
}

extension RouteServices {
    /// On hills of up to 200 m, without a network.
    static func fake(_ server: FakeRouter) -> RouteServices {
        RouteServices(minRoutingGap: .zero, fetchTile: { _ in
            (0..<(256 * 256)).map { index in
                let height = 100 + 100 * sin(Double(index % 256) / 20) * cos(Double(index / 256) / 20)
                return UInt32(32768 + Int(height)) << 8
            }
        }, fetch: { _, body in try await server.answer(body) })
    }
}
