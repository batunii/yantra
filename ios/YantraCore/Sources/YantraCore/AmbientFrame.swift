import Foundation

/// What the always-on focus view draws, moved only once a minute: `AmbientFrame.kt`.
///
/// The minute is the session's, not the wall clock's. The view's clock is apart from this, and is the only
/// thing on it that changes each second.
public struct AmbientFrame: Equatable, Sendable {
    public static let paused = "paused"

    public var nodeId: String, title: String
    /// Whole minutes under an hour ("24"), `H:MM` from an hour up ("1:05").
    public var numeral: String
    /// "min", and nothing once the numeral reads `H:MM`.
    public var unit: String
    public var caption: String
    /// The session's arc, 0 to 1, in steps of whole minutes.
    public var progress: Double
    /// Whole minutes given. The shift against burn-in takes a step when it changes.
    public var minute: Int

    /// How long the view may keep the phone awake over this frame, in seconds. A clock that is stopped has
    /// no end of its own, so a paused session left on a table would light it all night.
    public var patience: Int? { caption == Self.paused ? 5 * 60 : nil }

    /// Nil with nothing left to watch, which is the view's cue to step aside.
    public init?(nodeId: String, title: String, plannedSecs: Int, remainingSecs: Int, elapsedSecs: Int, isRunning: Bool, isFinished: Bool) {
        if isFinished { return nil }
        let countdown = plannedSecs > 0
        // What is left rounds up, so the last minute reads 1 and not 0; what was given rounds down.
        let minutes = countdown ? (max(remainingSecs, 0) + 59) / 60 : max(elapsedSecs, 0) / 60
        let given = countdown ? max(plannedSecs - remainingSecs, 0) / 60 : minutes
        let share = countdown ? Double(given * 60) / Double(plannedSecs) : Double(given) / 60
        self.nodeId = nodeId; self.title = title
        numeral = minutes < 60 ? "\(minutes)" : String(format: "%d:%02d", minutes / 60, minutes % 60)
        unit = minutes < 60 ? "min" : ""
        caption = !isRunning ? Self.paused : countdown ? "left" : "focused"
        progress = min(max(share, 0), 1)
        minute = given
    }
}

/// One small step of a random walk a minute, so no pixel is lit in the same shape for an hour. A step that
/// would leave the box turns back, rather than waiting at its edge.
public enum BurnIn {
    public static let step = 2, bound = 8

    public struct Shift: Equatable, Sendable {
        public var x = 0, y = 0
        public init(x: Int = 0, y: Int = 0) { self.x = x; self.y = y }
    }

    public static func step(from s: Shift, using random: inout some RandomNumberGenerator) -> Shift {
        Shift(x: axis(s.x, Int.random(in: -1...1, using: &random)), y: axis(s.y, Int.random(in: -1...1, using: &random)))
    }

    static func axis(_ v: Int, _ way: Int) -> Int {
        let next = v + way * step
        return abs(next) > bound ? v - way * step : next
    }
}

/// How a screen is set: how bright, and whether it is kept from sleeping.
public struct ScreenState: Equatable, Sendable {
    public var brightness: Double
    public var awake: Bool
    public init(brightness: Double, awake: Bool) { self.brightness = brightness; self.awake = awake }
}

/// The screen while the always-on view has it: awake, and no brighter than `dim`.
///
/// On Android both belong to that view's window and go with it. On an iPhone they are the phone's, and stay
/// as they were set after the view has gone, so what was there before is kept here and given back once.
public struct ScreenHold: Equatable, Sendable {
    /// Android's `AMBIENT_BRIGHTNESS`.
    public static let dim = 0.3

    private var before: ScreenState?
    public init() {}
    public var isHeld: Bool { before != nil }

    /// What to set now. Nil when the screen is held already, so the dimmed value is never taken for the
    /// person's own.
    public mutating func take(_ now: ScreenState) -> ScreenState? {
        guard before == nil else { return nil }
        before = now
        return ScreenState(brightness: min(now.brightness, Self.dim), awake: true)
    }

    /// What to put back. Nil when there is nothing to give back.
    public mutating func release() -> ScreenState? {
        defer { before = nil }
        return before
    }
}
