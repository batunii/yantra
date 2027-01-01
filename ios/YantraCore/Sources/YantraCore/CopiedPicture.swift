import Foundation

/// Whether the picture on the clipboard is recent enough to offer "Paste" for.
///
/// The clipboard keeps the last picture copied until something replaces it, so offering it whenever
/// there is one offered it on every page for hours. Android reads when it was copied from the clip's
/// own stamp and offers it for two minutes (`clipboardImageAt`, NodePageScreen.kt).
///
/// iOS has no such stamp. What it gives without asking the person anything is a number that goes up
/// with every copy (`UIPasteboard.changeCount`) and whether a picture is there (`hasImages`). So the
/// two minutes are counted from when Yantra **first saw** that number, which is what Android does too
/// for a clip without a stamp. It is exact for a copy made while the app is in front, and close for
/// the usual one: copy in another app, come back, paste. The one thing it cannot know: a picture
/// copied long before coming back is offered once, for two minutes, and then never again. What was
/// seen is stored, so a relaunch does not offer it afresh.
public struct CopiedPicture: Codable, Equatable, Sendable {
    public static let freshFor: TimeInterval = 120

    /// The clipboard's number when last looked at. Nil before the first look.
    public private(set) var count: Int?
    /// When a picture was first seen under that number. Nil when it holds none.
    public private(set) var seenAt: Date?
    /// How long the phone had been on when last looked at.
    private var uptime: TimeInterval?

    public init() {}

    /// The clipboard as it is now. `uptime` is how long the phone has been on.
    ///
    /// The number starts again at zero when the phone does, so a new copy can land on the one stored
    /// and would not be offered. An uptime lower than last time says so, and so does a picture under
    /// a number that had none. Left: the same number again, a picture both times, in a phone on for
    /// longer than it had been before.
    public mutating func looked(count: Int, hasPicture: Bool, at now: Date, uptime: TimeInterval? = nil) {
        let restarted = uptime.map { $0 < self.uptime ?? 0 } ?? false
        self.uptime = uptime ?? self.uptime
        guard count != self.count || restarted || hasPicture != (seenAt != nil) else { return }
        self.count = count
        seenAt = hasPicture ? now : nil
    }

    /// How much longer to offer it; nil when it should not be offered.
    public func timeLeft(at now: Date) -> TimeInterval? {
        guard let seenAt else { return nil }
        let age = now.timeIntervalSince(seenAt)
        // A clock set back is not a reason to offer it for longer.
        return age >= 0 && age < Self.freshFor ? Self.freshFor - age : nil
    }
}
