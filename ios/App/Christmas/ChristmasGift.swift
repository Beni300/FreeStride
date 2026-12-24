import Observation
import SwiftUI

/// What the gift shows. Once it is unlocked, only the app.
@MainActor
@Observable
final class ChristmasGift {
    enum Phase {
        case intro, code, celebration, app
    }

    private(set) var phase: Phase

    @ObservationIgnored @AppStorage private var isUnlocked: Bool

    init(defaults: UserDefaults = .standard) {
        let isUnlocked = AppStorage(wrappedValue: false, "christmasUnlocked", store: defaults)
        _isUnlocked = isUnlocked
        phase = isUnlocked.wrappedValue ? .app : .intro
    }

    /// Called by a tap and by the end of the animation. Only the first call counts.
    func finishIntro() {
        if phase == .intro { phase = .code }
    }

    /// False if the code is wrong.
    func unlock(with code: String) -> Bool {
        guard code == "7358" else { return false }
        isUnlocked = true
        phase = .celebration
        return true
    }

    func finishCelebration() {
        if phase == .celebration { phase = .app }
    }
}
