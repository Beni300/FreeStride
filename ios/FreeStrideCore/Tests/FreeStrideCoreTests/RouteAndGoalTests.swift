import XCTest
@testable import FreeStrideCore

final class RouteAndGoalTests: XCTestCase {
    func testPrivacyZoneClipsOnlyTheEnds() {
        let home = PrivacyZone(name: "Home", center: Coordinate(latitude: 48.8566, longitude: 2.3522), radiusMeters: 250)
        let latitudes = [48.8566, 48.8570, 48.8620, 48.8567, 48.8640, 48.8568]
        let route = latitudes.map { Coordinate(latitude: $0, longitude: 2.3522) }
        XCTAssertEqual(PrivacyZone.clip(route, zones: [home]) { $0 }, Array(route[2...4]))
        XCTAssertEqual(PrivacyZone.clip(route, zones: []) { $0 }, route)
        XCTAssertEqual(PrivacyZone.clip([Coordinate](), zones: [home]) { $0 }, [])
    }

    func testNavigatorAlertsOnceAndNeedsAClearReturn() {
        let route = [Coordinate(latitude: 48.8566, longitude: 2.3522), Coordinate(latitude: 48.8666, longitude: 2.3522)]
        var navigator = RouteNavigator()
        func evaluate(_ longitude: Double, _ now: Int64) -> RouteNavigator.Result {
            navigator.evaluate(Coordinate(latitude: 48.86, longitude: longitude), route: route, now: now)
        }
        XCTAssertFalse(evaluate(2.3522, 0).isOffCourse)

        let left = evaluate(2.3537, 5000) // about 110 m east
        XCTAssertTrue(left.isOffCourse)
        XCTAssertTrue(left.shouldAlert)
        XCTAssertEqual(left.distanceMeters, 110, accuracy: 1)

        XCTAssertFalse(evaluate(2.3537, 10_000).shouldAlert, "too soon to alert again")
        XCTAssertTrue(evaluate(2.35261, 25_000).isOffCourse, "30 m is not back yet")
        XCTAssertFalse(evaluate(2.35225, 30_000).isOffCourse)
        XCTAssertFalse(navigator.evaluate(route[0], route: [], now: 0).isOffCourse)
    }

    func testPistes() {
        let json = """
            {"features": [
              {"properties": {"name": "Gondola", "aerialway": "gondola"},
               "geometry": {"type": "LineString", "coordinates": [[6.86, 45.92], [6.86, 45.93]]}},
              {"properties": {"aerialway": "t-bar"},
               "geometry": {"type": "LineString", "coordinates": [[6.86, 45.92], [6.87, 45.93]]}},
              {"properties": {"piste:name": "Blue Valley", "name": "Other", "piste:difficulty": "Easy"},
               "geometry": {"type": "LineString", "coordinates": [[6.86, 45.92, 1500], [6.86, 45.93, 1800]]}},
              {"properties": {"piste:difficulty": "easy"},
               "geometry": {"type": "LineString", "coordinates": [[6.86, 45.92], [6.86, 45.93]]}},
              {"properties": {"name": "Area"}, "geometry": {"type": "Polygon", "coordinates": []}},
              7
            ]}
            """
        let pistes = Piste.parse(geoJSON: Data(json.utf8))
        XCTAssertEqual(pistes.map(\.name), ["Gondola", "Lift (t-bar)", "Blue Valley"])
        XCTAssertEqual(pistes.map(\.isLift), [true, true, false])
        XCTAssertEqual(pistes[2].difficulty, "easy")

        let descent = [Coordinate(latitude: 45.928, longitude: 6.8601), Coordinate(latitude: 45.921, longitude: 6.8601)]
        XCTAssertEqual(Piste.match(descent, with: pistes)?.name, "Blue Valley")
        XCTAssertNil(Piste.match(descent, with: Array(pistes.prefix(2))), "lifts are not runs")
        let elsewhere = [Coordinate(latitude: 46, longitude: 7), Coordinate(latitude: 46.01, longitude: 7)]
        XCTAssertNil(Piste.match(elsewhere, with: pistes))

        XCTAssertEqual(Piste.parse(geoJSON: Data()), [])
        XCTAssertEqual(Piste.parse(geoJSON: Data("{not json".utf8)), [])
    }

    func testWeeklyGoalsAndStreak() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Zurich"))
        // The clocks change on 29 March 2026, two days before
        let now = try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: 3, day: 31, hour: 15)))
        func progress(daysAgo: [Int]) throws -> WeeklyProgress {
            let activities = try daysAgo.map { days in
                let date = try XCTUnwrap(calendar.date(byAdding: .day, value: -days, to: now))
                let start = calendar.startOfDay(for: date)
                return Activity(
                    title: "", sport: days == 0 ? .ski : .run,
                    startTimeMillis: Int64(start.timeIntervalSince1970) * 1000, durationMillis: 0,
                    distanceMeters: 5000, elevationGainMeters: 50, verticalDropMeters: 400
                )
            }
            return WeeklyProgress(
                activities: activities, distanceGoalMeters: 30_000, verticalGoalMeters: 500, now: now, calendar: calendar
            )
        }

        let week = try progress(daysAgo: [0, 1, 2, 3, 6, 7])
        XCTAssertEqual(week.distanceMeters, 25_000)
        XCTAssertEqual(week.distanceFraction, 25.0 / 30, accuracy: 1e-9)
        XCTAssertEqual(week.verticalMeters, 600, "descent for skiing, climb for running")
        XCTAssertEqual(week.verticalFraction, 1)
        XCTAssertEqual(week.dayStreak, 4)

        XCTAssertEqual(try progress(daysAgo: [1, 2]).dayStreak, 2, "today is not over yet")
        XCTAssertEqual(try progress(daysAgo: [2, 3]).dayStreak, 0)
        XCTAssertEqual(try progress(daysAgo: []).dayStreak, 0)
    }

    func testGearWarning() {
        var shoes = Gear(name: "Shoes", kind: .shoe, distanceMeters: 400_000)
        XCTAssertFalse(shoes.isNearThreshold)
        shoes.distanceMeters = 425_000
        XCTAssertTrue(shoes.isNearThreshold)
        shoes.thresholdMeters = 0
        XCTAssertFalse(shoes.isNearThreshold)
    }

    func testTotalsOfWeeksAndMonths() throws {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = try XCTUnwrap(TimeZone(identifier: "Europe/Zurich"))
        calendar.firstWeekday = 2
        func date(_ month: Int, _ day: Int, _ hour: Int = 0) throws -> Date {
            try XCTUnwrap(calendar.date(from: DateComponents(year: 2026, month: month, day: day, hour: hour)))
        }
        // The clocks change on Sunday 29 March 2026; the 31st is a Tuesday
        let activities = try [date(3, 30), date(3, 29, 23), date(3, 1), date(2, 28, 23), date(1, 1)].map { start in
            Activity(
                title: "", sport: .run, startTimeMillis: Int64(start.timeIntervalSince1970 * 1000),
                durationMillis: 1000, distanceMeters: 500, elevationGainMeters: 10
            )
        }
        let now = try date(3, 31, 15)
        let weeks = PeriodTotals.last(3, .weekOfYear, of: activities, now: now, calendar: calendar)
        XCTAssertEqual(weeks.map(\.totals.count), [0, 1, 1])
        XCTAssertEqual(weeks.map(\.interval.start), try [date(3, 16), date(3, 23), date(3, 30)])
        let months = PeriodTotals.last(2, .month, of: activities, now: now, calendar: calendar)
        XCTAssertEqual(months.map(\.totals.count), [1, 3])
        XCTAssertEqual(months[1].interval.end, try date(4, 1))

        let all = WorkoutTotals(activities)
        XCTAssertEqual(all.count, 5)
        XCTAssertEqual(all.distanceMeters, 2500)
        XCTAssertEqual(all.durationMillis, 5000)
        XCTAssertEqual(all.elevationGainMeters, 50)
    }

    func testFlyoverPath() throws {
        // 1 km north, then 1 km east
        let step = 0.0009
        var points = (0...10).map { Coordinate(latitude: Double($0) * step, longitude: 0) }
        points += (1...10).map { Coordinate(latitude: 10 * step, longitude: Double($0) * step) }
        let track = points.enumerated().map { index, place in
            TrackPoint(coordinate: place, altitude: Double(index), timestampMillis: Int64(index) * 1000, speedMps: 3)
        }
        let activity = Activity(title: "", sport: .run, startTimeMillis: 0, durationMillis: 0)
        let path = try XCTUnwrap(FlyoverPath(Workout(activity: activity, points: track)))

        let start = path.sample(at: -1)
        XCTAssertEqual(start.coordinate, points[0])
        XCTAssertEqual(start.bearing, 0, accuracy: 0.1)
        let middle = path.sample(at: 0.25)
        XCTAssertEqual(middle.coordinate.latitude, 5 * step, accuracy: 1e-6)
        XCTAssertEqual(middle.altitude, 5, accuracy: 0.01)
        XCTAssertEqual(middle.distanceMeters, 500, accuracy: 2)
        let end = path.sample(at: 2)
        XCTAssertEqual(end.coordinate.longitude, 10 * step, accuracy: 1e-9)
        XCTAssertEqual(end.bearing, 90, accuracy: 0.1)
        XCTAssertEqual(end.index, 19)

        let overview = path.orbitingCamera(bearing: 10, points: 400)
        XCTAssertEqual(overview.center.latitude, 5 * step, accuracy: 1e-6)
        XCTAssertEqual(overview.center.longitude, 5 * step, accuracy: 1e-9)
        // 1.4 km across the middle 320 points, at 78 km per point and zoom 0
        XCTAssertEqual(overview.zoom, log2(320 * 78_271.5 / 1415), accuracy: 0.05)

        XCTAssertNil(FlyoverPath(Workout(activity: activity, points: Array(track.prefix(1)))))
    }

    func testFlyoverCameraTurnsTheShorterWay() {
        var camera = FlyoverCamera(center: Coordinate(latitude: 0, longitude: 0), bearing: 350, zoom: 14)
        let target = FlyoverCamera(center: Coordinate(latitude: 1, longitude: 2), bearing: 10, zoom: 15)
        camera.move(toward: target, seconds: 0.1)
        XCTAssertTrue(camera.bearing > 350 || camera.bearing < 10, "\(camera.bearing)")
        for _ in 0..<50 { camera.move(toward: target, seconds: 0.1) }
        XCTAssertEqual(camera.center.latitude, 1, accuracy: 1e-6)
        XCTAssertEqual(camera.bearing, 10, accuracy: 1e-3)
        XCTAssertEqual(camera.zoom, 15, accuracy: 1e-6)
    }

    func testFlyoverPayload() throws {
        let activity = Activity(
            title: "", sport: .run, startTimeMillis: 0, durationMillis: 0,
            encodedPolyline: Polyline.encode([Coordinate(latitude: 47, longitude: 8), Coordinate(latitude: 47.5, longitude: 8)])
        )
        let flyover = try XCTUnwrap(Flyover(workout: Workout(activity: activity, points: []), layer: "terrain", isDark: false))
        let json = try JSONSerialization.jsonObject(with: JSONEncoder().encode(flyover)) as? [String: Any]
        XCTAssertEqual(json?["layer"] as? String, "terrain")
        XCTAssertEqual(json?["isDark"] as? Bool, false)
        let points = try XCTUnwrap(json?["points"] as? [[String: Any]])
        XCTAssertEqual(points.count, 2)
        XCTAssertEqual(Set(points[0].keys), ["lat", "lng", "alt", "spd", "distM", "tMs"])
        XCTAssertEqual(points[1]["tMs"] as? Int, 1000)

        let empty = Activity(title: "", sport: .run, startTimeMillis: 0, durationMillis: 0)
        XCTAssertNil(Flyover(workout: Workout(activity: empty, points: []), layer: "terrain", isDark: false))
    }
}
