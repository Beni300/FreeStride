import XCTest
@testable import FreeStride

@MainActor
final class ChristmasGiftTests: XCTestCase {
    private func emptyDefaults() throws -> UserDefaults {
        let name = "ChristmasGiftTests"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: name))
        defaults.removePersistentDomain(forName: name)
        return defaults
    }

    func testTheCodeUnlocksForever() throws {
        let defaults = try emptyDefaults()
        let gift = ChristmasGift(defaults: defaults)
        XCTAssertEqual(gift.phase, .intro)
        gift.finishIntro()
        XCTAssertEqual(gift.phase, .code)
        XCTAssertFalse(defaults.bool(forKey: "christmasUnlocked"))

        XCTAssertTrue(gift.unlock(with: "7358"))
        XCTAssertEqual(gift.phase, .celebration)
        // Already now, in case the app is closed during the celebration
        XCTAssertTrue(defaults.bool(forKey: "christmasUnlocked"))
        XCTAssertEqual(ChristmasGift(defaults: defaults).phase, .app)

        // The timer of the greeting can still fire while it fades out
        gift.finishIntro()
        XCTAssertEqual(gift.phase, .celebration)
        gift.finishCelebration()
        XCTAssertEqual(gift.phase, .app)
    }

    func testWrongCodesDoNotUnlock() throws {
        let defaults = try emptyDefaults()
        let gift = ChristmasGift(defaults: defaults)
        gift.finishIntro()
        for code in ["", "735", "0000", "8537", "73580", " 7358"] {
            XCTAssertFalse(gift.unlock(with: code), code)
        }
        XCTAssertEqual(gift.phase, .code)
        XCTAssertFalse(defaults.bool(forKey: "christmasUnlocked"))
        XCTAssertEqual(ChristmasGift(defaults: defaults).phase, .intro)
    }

    func testAnUnlockedGiftOpensTheApp() throws {
        let defaults = try emptyDefaults()
        defaults.set(true, forKey: "christmasUnlocked")
        XCTAssertEqual(ChristmasGift(defaults: defaults).phase, .app)
    }
}
