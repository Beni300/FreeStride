import XCTest
import FreeStrideCore

final class SportTypeTests: XCTestCase {
    func testEveryNameAndGpxTypeMapsBackToItsSport() {
        for sport in SportType.allCases {
            XCTAssertEqual(SportType(matching: sport.rawValue), sport)
            XCTAssertEqual(SportType(matching: sport.gpxType), sport)
        }
        XCTAssertEqual(SportType(matching: "Mountain bike"), .ride)
        XCTAssertEqual(SportType(matching: "kayaking"), .run)
    }
}
