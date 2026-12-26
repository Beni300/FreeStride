import XCTest
@testable import FreeStrideCore

/// The planner rules both apps share, written by Android's `PlannerFixtureTest`.
final class PlannerFixtureTests: XCTestCase {
    private struct Planner: Decodable {
        struct Surface: Decodable {
            let surface: String
            let use: String
            let type: String?
        }

        enum Option: Decodable, Equatable {
            case number(Double)
            case text(String)

            init(from decoder: any Decoder) throws {
                let container = try decoder.singleValueContainer()
                if let number = try? container.decode(Double.self) {
                    self = .number(number)
                } else {
                    self = .text(try container.decode(String.self))
                }
            }
        }

        struct Choice: Decodable, Equatable {
            let sport: String
            let isLoop: Bool
            let surface: String
            let avoidBusyRoads: Bool
            let costing: String
            let options: [String: Option]
        }

        struct Settings: Decodable {
            let text: String?
            let surface: String
            let avoidBusyRoads: Bool
            let loopMeters: Double?
            let climbMeters: Double?
        }

        struct Loop: Decodable {
            let start: [[Double]]
            let heading: Int
            let circleMeters: Double
            let stops: [[Double]]
        }

        struct Spurs: Decodable {
            let legs: [[[Double]]]
            let trimmed: [[[Double]]]
        }

        let surfaceTypes: [Surface]
        let choices: [Choice]
        let settings: [Settings]
        let loops: [Loop]
        let trimSpurs: Spurs
    }

    private func load() throws -> Planner {
        try Fixtures.decode(Planner.self, from: "planner.json")
    }

    private func route(_ points: [[Double]]) -> [Coordinate] {
        points.map { Coordinate(latitude: $0[0], longitude: $0[1]) }
    }

    func testSurfaceTypes() throws {
        let expected = try load().surfaceTypes
        XCTAssertEqual(expected.count, 63)
        for entry in expected {
            let type = SurfaceType(surface: entry.surface, use: entry.use)
            XCTAssertEqual(type?.rawValue, entry.type, "\(entry.surface) \(entry.use)")
        }
    }

    /// Also that nothing else is offered.
    func testChoicesAndTheirCosting() throws {
        var actual: [Planner.Choice] = []
        for sport in [SportType.run, .ride, .walk, .hike] {
            for isLoop in [false, true] {
                for surface in SurfacePreference.choices(for: sport, isLoop: isLoop) {
                    for avoidsBusy in [false, true] {
                        let preferences = RoutePreferences(surface: surface, avoidsBusyRoads: avoidsBusy)
                        if avoidsBusy, !preferences.canAvoidBusyRoads(for: sport) { continue }
                        let costing = Costing(sport: sport, preferences: preferences)
                        let options = try JSONDecoder().decode(
                            [String: Planner.Option].self, from: JSONEncoder().encode(costing.options)
                        )
                        actual.append(Planner.Choice(
                            sport: sport.rawValue, isLoop: isLoop, surface: surface.rawValue,
                            avoidBusyRoads: avoidsBusy, costing: costing.name, options: options
                        ))
                    }
                }
            }
        }
        XCTAssertEqual(actual, try load().choices)
    }

    func testStoredSettings() throws {
        for entry in try load().settings {
            let (preferences, loop) = RouteCodec.decodeSettings(entry.text)
            let name = entry.text ?? "none"
            XCTAssertEqual(preferences.surface.rawValue, entry.surface, name)
            XCTAssertEqual(preferences.avoidsBusyRoads, entry.avoidBusyRoads, name)
            XCTAssertEqual(loop?.distanceMeters, entry.loopMeters, name)
            XCTAssertEqual(loop?.climbMeters, entry.climbMeters, name)
            let again = RouteCodec.decodeSettings(RouteCodec.encodeSettings(preferences, loop: loop))
            XCTAssertEqual(again.preferences, preferences, name)
            XCTAssertEqual(again.loop, loop, name)
        }
        // Android has to be able to read it too
        let text = RouteCodec.encodeSettings(
            RoutePreferences(surface: .trail), loop: LoopTarget(distanceMeters: 12_500)
        )
        XCTAssertEqual(text, #"{"avoidBusyRoads":false,"loopMeters":12500,"surface":"TRAIL"}"#)
    }

    func testLoopGeometry() throws {
        for loop in try load().loops {
            let start = route(loop.start)[0]
            let stops = LoopPlanning.circle(from: start, heading: loop.heading, meters: loop.circleMeters)
            let expected = route(loop.stops)
            XCTAssertEqual(stops.count, expected.count)
            for (stop, other) in zip(stops, expected) {
                XCTAssertEqual(stop.latitude, other.latitude, accuracy: 1e-7)
                XCTAssertEqual(stop.longitude, other.longitude, accuracy: 1e-7)
            }
        }
    }

    func testDeadEndsAreTrimmed() throws {
        let spurs = try load().trimSpurs
        let trimmed = LoopPlanning.trimSpurs(spurs.legs.map { RouteLeg(route($0), .snapped) })
        XCTAssertEqual(trimmed.map(\.points), spurs.trimmed.map(route))
    }
}
