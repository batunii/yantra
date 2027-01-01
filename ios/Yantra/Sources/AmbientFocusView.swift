import SwiftUI
import UIKit
import YantraCore

/// The running session on black, dim and awake, until it is touched: Android's `AmbientFocusActivity`.
/// Opened by its key on the focus screen and never by itself. No app can draw on the phone's own
/// always-on display, so this is a screen of Yantra's.
///
/// Only the clock redraws each second. The rest follows `AmbientFrame`, which changes once a minute.
@MainActor
struct AmbientFocusView: View {
    /// Not observed here, or the whole view would follow its every second.
    let timer: FocusTimer
    let dayCounts: [Int]
    @Binding var open: Bool

    @EnvironmentObject private var theme: ThemeController
    @StateObject private var screen = AmbientScreen()
    @State private var frame: AmbientFrame?
    @State private var shift = BurnIn.Shift()

    init(timer: FocusTimer, dayCounts: [Int], open: Binding<Bool>) {
        self.timer = timer
        self.dayCounts = dayCounts
        _open = open
        _frame = State(initialValue: Self.frame(timer.state))
    }

    private static func frame(_ s: FocusTimer.State?) -> AmbientFrame? {
        guard let s else { return nil }
        return AmbientFrame(nodeId: s.nodeId, title: s.nodeTitle, plannedSecs: s.plannedSecs, remainingSecs: s.remainingSecs,
                            elapsedSecs: s.elapsedSecs, isRunning: s.isRunning, isFinished: s.isFinished)
    }

    var body: some View {
        ZStack {
            Color.black
            if let frame { cluster(frame).offset(x: CGFloat(shift.x), y: CGFloat(shift.y)) }
        }
        .ignoresSafeArea()
        .contentShape(Rectangle())
        // Any touch leaves, from the moment it lands. There is nothing here to operate.
        .gesture(DragGesture(minimumDistance: 0).onChanged { _ in leave() })
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Always-on focus view. Tap to return.")
        .accessibilityValue(spoken)
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { leave() }
        .accessibilityIdentifier("focus.ambient")
        .statusBarHidden()
        .persistentSystemOverlays(.hidden)
        .environment(\.y, YantraColors(mode: .oled, accent: theme.accent))
        .onReceive(timer.$state) { state in
            let next = Self.frame(state)
            if next != frame { frame = next }
            // Finished, or stopped from elsewhere: the focus screen underneath says which.
            if next == nil { leave() }
        }
        .onChange(of: frame?.minute) { _, _ in
            var random = SystemRandomNumberGenerator()
            shift = BurnIn.step(from: shift, using: &random)
        }
        // Paused and forgotten: the focus screen comes back, and the phone sleeps as it always does.
        .task(id: frame?.patience) {
            guard let patience = frame?.patience else { return }
            do { try await Task.sleep(for: .seconds(patience)) } catch { return }
            leave()
        }
        .onAppear { if frame != nil { screen.take() } }
        .onDisappear { screen.release() }
        // A call, the control centre, the app switcher: the phone has its own screen back at once.
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willResignActiveNotification)) { _ in screen.release() }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in if open { screen.take() } }
        // Left for good: what is opened next, from a widget perhaps, must not open behind this.
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.didEnterBackgroundNotification)) { _ in leave() }
    }

    private func leave() {
        screen.release()
        if open { open = false }
    }

    private var spoken: String {
        guard let frame else { return "" }
        let amount = frame.unit.isEmpty ? frame.numeral : "\(frame.numeral) \(frame.unit)"
        return "\(named(frame)), \(amount), \(frame.caption)"
    }

    private func named(_ frame: AmbientFrame) -> String { frame.title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? "Untitled task" : frame.title }

    private func cluster(_ frame: AmbientFrame) -> some View {
        // Greys, not the accent, for the words: the fewest lit pixels that can still be read.
        let quiet = Color.white.opacity(0.55)
        return VStack(spacing: 0) {
            FocusGlyph(dayCounts: dayCounts, progress: frame.progress)
                .frame(width: 200, height: 200)
                .opacity(0.7)
            AmbientClock().padding(.top, 28)
            Text(frame.caption).font(Face.mono(11)).kerning(1).foregroundStyle(quiet).padding(.top, 4)
            Text(named(frame))
                .font(Face.text(12.5)).foregroundStyle(quiet)
                .multilineTextAlignment(.center).lineLimit(2)
                .padding(.horizontal, 48).padding(.top, 18)
        }
    }
}

/// The full time, seconds and all, and the one thing here that changes each second.
private struct AmbientClock: View {
    @EnvironmentObject private var timer: FocusTimer

    var body: some View {
        Text(sessionClock(max(timer.state?.readingSecs ?? 0, 0)))
            .font(Face.mono(46)).monospacedDigit().foregroundStyle(Color.white.opacity(0.85))
            .lineLimit(1).minimumScaleFactor(0.5)
    }
}

/// Keeps the phone awake and dim between `take` and `release`, and not a moment longer. Both may be called
/// any number of times: `ScreenHold` remembers what there is to give back.
@MainActor
private final class AmbientScreen: ObservableObject {
    private var hold = ScreenHold()

    func take() {
        let now = ScreenState(brightness: Double(UIScreen.main.brightness), awake: UIApplication.shared.isIdleTimerDisabled)
        if let dimmed = hold.take(now) { set(dimmed) }
    }

    func release() {
        if let before = hold.release() { set(before) }
    }

    private func set(_ screen: ScreenState) {
        UIApplication.shared.isIdleTimerDisabled = screen.awake
        UIScreen.main.brightness = CGFloat(screen.brightness)
    }
}
