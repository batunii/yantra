import Foundation

/// How a session ended. Strings, because the log is append-only and an older build must degrade
/// an unknown value to "some session happened".
public enum FocusOutcome {
    public static let ranOut = "ran_out", stopped = "stopped", interrupted = "interrupted", lost = "lost", discarded = "discarded"
    /// A session under this that did not reach a target is a mis-tap.
    public static let minKeptSecs = 60
    public static func countsAsTime(_ o: String) -> Bool { o != discarded }
    public static func wouldBeKept(elapsed: Int, planned: Int) -> Bool { elapsed >= minKeptSecs || (planned >= 1 && planned <= elapsed) }
    public static func keptItsPromise(_ outcome: String, planned: Int) -> Bool { planned > 0 && outcome == ranOut }
}

/// Which line of the focus log is a session's current one — `FocusLog.kt`, the one rule every reader
/// and the conflict merge share.
///
/// A session is appended when it starts and again when it ends. A session left running on one device
/// can be stopped from another, and both may stop it before they hear of each other: two closing lines
/// for one id, in whichever order a merge laid them. **The earliest end wins**, which is order-free. A
/// start line never reopens an ended session, and an id with no closing line keeps its last opening
/// one. Ids keep the position of their first line.
public enum FocusLog {
    /// The end time on a raw line, or nil for a start line (or one too short to say).
    public static func endedAt(_ line: String) -> Int64? {
        let f = KText.split(line, "\t")
        return f.count > 3 ? KText.toLong(f[3]) : nil
    }

    public static func collapse<T>(_ items: [T], id: (T) -> String, endedAt: (T) -> Int64?) -> [T] {
        var kept: [[UInt16]: T] = [:]
        var order: [[UInt16]] = []
        for item in items {
            let key = Array(id(item).utf16)
            guard let held = kept[key] else { order.append(key); kept[key] = item; continue }
            if let end = endedAt(held) {
                if let challenger = endedAt(item), challenger < end { kept[key] = item }
            } else { kept[key] = item }
        }
        return order.compactMap { kept[$0] }
    }

    /// Raw log lines, one per id.
    public static func collapseLines(_ lines: [String]) -> [String] {
        collapse(lines, id: { KText.split($0, "\t")[0] }, endedAt: endedAt)
    }
}

/// One row of the ledger — `focus_session`. Written once at start and again at end; `FocusLog` says
/// which line is current.
public struct FocusSession: Identifiable, Equatable, Sendable {
    public var id: String
    public var nodeId: String
    public var startedAt: Int64
    public var endedAt: Int64?
    /// 0 means open (stopwatch).
    public var plannedSecs: Int
    public var actualSecs: Int?
    public var outcome: String
    /// Field 9, who timed it: a login, on a shared workspace only. Absent on Personal's, which
    /// count as yours.
    public var by: String?
    /// Field 10, the device it ran on.
    public var device: String?
    /// Fields past the tenth, verbatim. Android writes none; a line this build writes *about* a
    /// session that has some carries them on rather than truncating them.
    public var extraFields: [String]

    public init(id: String, nodeId: String, startedAt: Int64, endedAt: Int64? = nil, plannedSecs: Int, actualSecs: Int? = nil,
                outcome: String = FocusOutcome.ranOut, by: String? = nil, device: String? = nil, extraFields: [String] = []) {
        self.id = id; self.nodeId = nodeId; self.startedAt = startedAt; self.endedAt = endedAt; self.plannedSecs = plannedSecs
        self.actualSecs = actualSecs; self.outcome = outcome; self.by = by; self.device = device; self.extraFields = extraFields
    }

    public var counts: Bool { actualSecs != nil && FocusOutcome.countsAsTime(outcome) }
    public var isOpen: Bool { plannedSecs <= 0 }

    /// `WorkspaceReconciler.sessionLine`: id, node, started, ended|"", planned, actual|"", ran_out
    /// flag, outcome, by, device — trailing tabs trimmed. Tabs and line breaks in a device name
    /// would split the line, so they become spaces.
    public var line: String {
        var tidy = String.UnicodeScalarView()
        for u in (device ?? "").unicodeScalars { tidy.append(u == "\t" || u == "\r" || u == "\n" ? " " : u) }
        let ended: String = endedAt.map { String($0) } ?? ""
        let actual: String = actualSecs.map { String($0) } ?? ""
        let ranOutFlag: String = outcome == FocusOutcome.ranOut ? "1" : "0"
        let owner: String = by ?? ""
        let deviceName: String = KText.trim(String(tidy))
        let fields: [String] = [id, nodeId, String(startedAt), ended, String(plannedSecs), actual,
                                ranOutFlag, outcome, owner, deviceName]
        var out: String = (fields + extraFields).joined(separator: "\t")
        while out.unicodeScalars.last == "\t" { out.unicodeScalars.removeLast() }
        return out
    }

    /// Reads a line as `WorkspaceReconciler.readSessions` does: at least seven fields, the start
    /// must be a number, a planned length that is not one reads as 0, a missing or empty eighth
    /// field is derived from the old boolean in the seventh, and an empty ninth or blank tenth is
    /// nobody and no device.
    public static func parse(_ line: String) -> FocusSession? {
        let f = KText.split(line, "\t")
        guard f.count >= 7, let started = KText.toLong(f[2]) else { return nil }
        let outcome = f.count >= 8 && !f[7].isEmpty ? f[7] : (f[6] == "1" ? FocusOutcome.ranOut : FocusOutcome.stopped)
        return FocusSession(id: f[0], nodeId: f[1], startedAt: started, endedAt: KText.toLong(f[3]),
                            plannedSecs: KText.toInt(f[4]) ?? 0, actualSecs: KText.toInt(f[5]), outcome: outcome,
                            by: f.count > 8 && !f[8].isEmpty ? f[8] : nil,
                            device: f.count > 9 && !KText.isBlank(f[9]) ? f[9] : nil,
                            extraFields: f.count > 10 ? Array(f[10...]) : [])
    }

    /// `yyyy-MM` of the start, in the system zone — the log file the line goes to.
    public var monthKey: String {
        let c = Calendar.current.dateComponents([.year, .month], from: Date(timeIntervalSince1970: TimeInterval(startedAt) / 1000))
        return String(format: "%04d-%02d", c.year!, c.month!)
    }
}

/// The ledger over a store: one line per id, the earliest end winning.
public struct FocusLedger {
    public static func read(_ store: WorkspaceStore) -> [FocusSession] {
        // Here rather than only on append, as Android does, so a device that reads a workspace
        // without ever focusing in it still moves the old directory to its current name.
        store.migrateLegacyFocusDir()
        return FocusLog.collapse(store.readFocusLines().compactMap(FocusSession.parse), id: \.id, endedAt: \.endedAt)
    }

    /// Ends a session, downgrading a mis-tap to `discarded` so the row closes either way.
    public static func settle(_ s: FocusSession, actualSecs: Int, outcome: String, now: Int64) -> FocusSession {
        var x = s
        x.endedAt = now
        x.actualSecs = actualSecs
        x.outcome = (actualSecs < FocusOutcome.minKeptSecs && outcome != FocusOutcome.ranOut) ? FocusOutcome.discarded : outcome
        return x
    }
}

/// `"1h 5m"` / `"5m"` / `"30s"` — reported totals, never the live instrument.
public func durationLabel(_ totalSecs: Int) -> String {
    let h = totalSecs / 3600, m = (totalSecs % 3600) / 60
    if h > 0 { return "\(h)h \(m)m" }
    if m > 0 { return "\(m)m" }
    return "\(totalSecs)s"
}
