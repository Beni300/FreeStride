import Accessibility
import SwiftUI

/// Shows the Christmas greeting and asks for the code before the first use of the app.
/// The texts are not in the catalog, because only this version of the app has them.
struct ChristmasGate<Content: View>: View {
    let gift: ChristmasGift
    @ViewBuilder let content: Content

    var body: some View {
        ZStack {
            if gift.phase == .app {
                content.transition(.opacity)
            } else {
                christmas.transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.8), value: gift.phase)
        .sensoryFeedback(trigger: gift.phase) { _, phase in
            phase == .celebration ? .success : nil
        }
    }

    private var christmas: some View {
        ZStack {
            LinearGradient(colors: [.christmasNight, .christmasGreen], startPoint: .top, endPoint: .bottom)
                .ignoresSafeArea()
            Snowfall(hasManySparkles: gift.phase == .celebration)
                .ignoresSafeArea()
            switch gift.phase {
            case .intro:
                IntroView(gift: gift).transition(.opacity)
            case .code:
                CodeView(gift: gift).transition(.opacity)
            case .celebration:
                CelebrationView(gift: gift).transition(.opacity)
            case .app:
                EmptyView()
            }
        }
        .foregroundStyle(.white)
        .multilineTextAlignment(.center)
        .environment(\.colorScheme, .dark)
        // Larger text would not fit above the keyboard
        .dynamicTypeSize(...DynamicTypeSize.accessibility2)
        .statusBarHidden()
    }
}

private struct IntroView: View {
    let gift: ChristmasGift

    var body: some View {
        Button { gift.finishIntro() } label: {
            VStack(spacing: 20) {
                Spacer()
                Image(systemName: "gift.fill")
                    .font(.system(size: 72))
                    .foregroundStyle(Color.christmasGold)
                    .accessibilityHidden(true)
                Text(verbatim: "Boldog Karácsonyt, Apa!").font(.largeTitle.bold())
                Text(verbatim: "Készítve szeretettel").font(.title3)
                Spacer()
                Text("intro_tap_to_skip").font(.footnote).opacity(0.7)
            }
            .padding(24)
            .frame(maxWidth: .infinity)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .task {
            try? await Task.sleep(for: .seconds(3.5))
            gift.finishIntro()
        }
    }
}

private struct CodeView: View {
    let gift: ChristmasGift

    @Environment(\.accessibilityReduceMotion) private var reducesMotion
    @FocusState private var isFocused: Bool
    @State private var code = ""
    @State private var wrongCodes = 0
    @State private var showsError = false

    var body: some View {
        ScrollView {
            VStack(spacing: 28) {
                Image(systemName: "lock.fill")
                    .font(.system(size: 44))
                    .foregroundStyle(Color.christmasGold)
                    .accessibilityHidden(true)
                Text(verbatim: "Add meg a karácsonyi kártyán lévő 4-jegyű titkos kódot!").font(.title2.bold())
                codeField
                Text(verbatim: Self.error)
                    .font(.headline)
                    .opacity(showsError ? 1 : 0)
                    .accessibilityHidden(!showsError)
            }
            .padding(24)
            .padding(.top, 32)
            .frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .sensoryFeedback(.error, trigger: wrongCodes)
        .task { isFocused = true }
    }

    private static let error = "Ez nem a jó kód. Próbáld újra!"

    /// The text field is invisible and takes the digits. The boxes show them.
    private var codeField: some View {
        ZStack {
            HStack(spacing: 12) {
                ForEach(0..<4, id: \.self) { index in
                    box(at: index)
                }
            }
            .keyframeAnimator(initialValue: CGFloat.zero, trigger: wrongCodes) { [reducesMotion] boxes, offset in
                boxes.offset(x: reducesMotion ? 0 : offset)
            } keyframes: { _ in
                KeyframeTrack {
                    LinearKeyframe(CGFloat(-10), duration: 0.07)
                    LinearKeyframe(CGFloat(10), duration: 0.1)
                    LinearKeyframe(CGFloat(-7), duration: 0.1)
                    LinearKeyframe(CGFloat(7), duration: 0.1)
                    LinearKeyframe(CGFloat.zero, duration: 0.08)
                }
            }
            .accessibilityHidden(true)
            TextField("", text: $code)
                .keyboardType(.numberPad)
                .focused($isFocused)
                .foregroundStyle(.clear)
                .tint(.clear)
                .frame(width: 260)
                .accessibilityLabel(Text(verbatim: "4-jegyű titkos kód"))
                .onChange(of: code) { check() }
        }
        .contentShape(.rect)
        .onTapGesture { isFocused = true }
    }

    private func box(at index: Int) -> some View {
        let digits = Array(code)
        return Text(verbatim: index < digits.count ? String(digits[index]) : " ")
            .font(.system(size: 34, weight: .bold, design: .rounded))
            .frame(width: 56, height: 68)
            .background(.white.opacity(0.15), in: .rect(cornerRadius: 14))
            .overlay {
                RoundedRectangle(cornerRadius: 14)
                    .stroke(index == digits.count ? Color.christmasGold : Color.white.opacity(0.4), lineWidth: 2)
            }
    }

    private func check() {
        // A pasted text can contain anything
        let digits = String(code.filter { ("0"..."9").contains($0) }.prefix(4))
        guard digits == code else {
            code = digits
            return
        }
        if !digits.isEmpty { showsError = false }
        guard digits.count == 4, !gift.unlock(with: digits) else { return }
        code = ""
        wrongCodes += 1
        showsError = true
        AccessibilityNotification.Announcement(Self.error).post()
    }
}

private struct CelebrationView: View {
    let gift: ChristmasGift

    @Environment(\.accessibilityReduceMotion) private var reducesMotion
    @State private var isLarge = false

    var body: some View {
        VStack(spacing: 24) {
            Image(systemName: "sparkles")
                .font(.system(size: 80))
                .foregroundStyle(Color.christmasGold)
                .accessibilityHidden(true)
            Text(verbatim: "Ügyes vagy, Apa! Indulhat a FreeStride!").font(.largeTitle.bold())
        }
        .padding(24)
        .scaleEffect(isLarge || reducesMotion ? 1 : 0.6)
        .onAppear {
            withAnimation(.spring(duration: 0.7, bounce: 0.4)) { isLarge = true }
        }
        .task {
            try? await Task.sleep(for: .seconds(3))
            gift.finishCelebration()
        }
    }
}

/// Snowflakes with golden sparkles between them. They stand still with Reduce Motion.
private struct Snowfall: View {
    let hasManySparkles: Bool
    @Environment(\.accessibilityReduceMotion) private var reducesMotion

    var body: some View {
        TimelineView(.animation(paused: reducesMotion)) { timeline in
            Canvas { context, size in
                let time = timeline.date.timeIntervalSinceReferenceDate
                let width = Double(size.width)
                let height = Double(size.height) + 40
                var sparkle = context.resolve(Image(systemName: "sparkle"))
                sparkle.shading = .color(.christmasGold)
                for index in 0..<90 {
                    let number = Double(index)
                    // Multiples of these numbers spread evenly, so it looks random but needs no memory
                    let speed: Double = 0.03 + 0.05 * Self.fraction(number * 0.7549)
                    let sway: Double = 12 * sin(time * 0.6 + number)
                    let x: Double = Self.fraction(number * 0.618) * width + sway
                    let y: Double = Self.fraction(number * 0.5698 + time * speed) * height - 20
                    let isSparkle = index % (hasManySparkles ? 2 : 6) == 0
                    let diameter: Double = (isSparkle ? 10 : 2) + 5 * Self.fraction(number * 0.8192)
                    let place = CGRect(x: x, y: y, width: diameter, height: diameter)
                    if isSparkle {
                        context.opacity = 0.3 + 0.7 * abs(sin(time * 1.5 + number))
                        context.draw(sparkle, in: place)
                    } else {
                        context.opacity = 0.8
                        context.fill(Path(ellipseIn: place), with: .color(.white))
                    }
                }
            }
        }
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }

    nonisolated private static func fraction(_ value: Double) -> Double {
        value - value.rounded(.down)
    }
}

extension Color {
    fileprivate static let christmasNight = Color(red: 0.03, green: 0.08, blue: 0.20)
    fileprivate static let christmasGreen = Color(red: 0.04, green: 0.26, blue: 0.18)
    fileprivate static let christmasGold = Color(red: 1.00, green: 0.82, blue: 0.40)
}
