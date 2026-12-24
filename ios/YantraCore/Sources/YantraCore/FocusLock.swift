import Foundation

/// One clock across all your devices, without anything live between them — `domain/FocusLock.kt`.
///
/// A session is written to the shared log the moment it starts and again when it ends, so the log
/// already says whether you have a clock running *somewhere*. A device knows which open session is
/// its own; an open session of yours that is not that one is running on another device, and starting
/// a second clock here would record attention you were giving twice. So a start is refused, with the
/// offer to stop that one from here — which writes its closing line at the current time, exactly as
/// if it had been stopped where it runs.
///
/// Nothing here is real-time: this device learns about the other one's clock only when the log next
/// syncs. A stale lock is the price of that, and the rule below keeps it from being forever:
///
/// - **Committed** (it has a planned length): stale after its planned end.
/// - **Open** (a stopwatch): stale ninety minutes after it started.
///
/// A stale session is left as it is in the log — it is not this device's to close silently.
///
/// The arithmetic wraps as the JVM's does: a start time somebody mistyped must not trap.
public enum FocusLock {
    public static let graceMs: Int64 = 0
    public static let openStaleMs: Int64 = 90 * 60 * 1000
    public static let stoppedNotice = "Stopped on another device"

    public static func isStale(_ s: FocusSession, now: Int64) -> Bool {
        s.plannedSecs > 0 ? now > s.startedAt &+ Int64(s.plannedSecs) &* 1000 &+ graceMs
            : now > s.startedAt &+ openStaleMs
    }

    /// Seconds or minutes since `s` started, never less than none.
    private static func since(_ s: FocusSession, now: Int64, unit: Int64) -> Int {
        Int(Int32(truncatingIfNeeded: max((now &- s.startedAt) / unit, 0)))
    }

    /// What "Stop it here" records as given: the wall clock since it started, and never more than a
    /// committed session promised. Pauses are not in the log, so a paused session is overcounted.
    public static func credit(_ s: FocusSession, now: Int64) -> Int {
        let elapsed = since(s, now: now, unit: 1000)
        return s.plannedSecs > 0 ? min(elapsed, s.plannedSecs) : elapsed
    }

    /// How long it has been going, in whole minutes.
    public static func minutesIn(_ s: FocusSession, now: Int64) -> Int { since(s, now: now, unit: 60_000) }

    /// Whether `s` was timed by you — `FocusRepository.isMine`. Nobody named is you: Personal's, and
    /// every line written before sessions said whose they were. `logins` is every login this device
    /// is signed in with.
    public static func isMine(_ s: FocusSession, logins: [String]) -> Bool {
        guard let by = s.by else { return true }
        return logins.contains { $0.caseInsensitiveCompare(by) == .orderedSame }
    }

    /// Your clock that is running on another device, or nil. `open` is every open session in the log,
    /// `hereId` the one this device is timing. Somebody else's session is theirs and never locks you.
    public static func elsewhere(_ open: [FocusSession], hereId: String?, isMine: (FocusSession) -> Bool, now: Int64) -> FocusSession? {
        open.filter { $0.endedAt == nil && $0.id != hereId && isMine($0) && !isStale($0, now: now) }
            .max { $0.startedAt < $1.startedAt }
    }

    /// The ledger of every workspace as Android indexes it: a session naming a task its workspace
    /// does not have is not in it (`WorkspaceReconciler.readSessions`).
    static func indexed(_ stores: [WorkspaceStore], index: WorkspaceIndex) -> [FocusSession] {
        stores.flatMap { store in
            FocusLedger.read(store).filter { index.nodes[$0.nodeId]?.workspaceId == store.id }
        }
    }

    /// `elsewhere` over the workspaces on this device — `FocusRepository.runningElsewhere`.
    public static func runningElsewhere(_ stores: [WorkspaceStore], index: WorkspaceIndex, hereId: String?, logins: [String], now: Int64) -> FocusSession? {
        elsewhere(indexed(stores, index: index), hereId: hereId, isMine: { isMine($0, logins: logins) }, now: now)
    }

    /// Whether the session this device is timing has been closed somewhere else: its closing line
    /// arrived by sync. Ask only while the clock is still on it — this device's own stop writes one too.
    public static func closedElsewhere(_ sessionId: String, _ stores: [WorkspaceStore]) -> Bool {
        closedElsewhere(sessionId, stores.flatMap { FocusLedger.read($0) })
    }

    /// The same, over ledger rows already read — after a sync the app has just read every one.
    public static func closedElsewhere(_ sessionId: String, _ sessions: [FocusSession]) -> Bool {
        sessions.contains { $0.id == sessionId && $0.endedAt != nil }
    }

    /// A start that was refused because your clock is running on another device —
    /// `FocusTimer.Elsewhere`, with the words `RunningElsewhereHost` says.
    public struct Elsewhere: Equatable, Sendable {
        public static let confirm = "Stop it here"
        public static let dismiss = "Leave it running"

        public var session: FocusSession
        /// The other session's task, in plain words.
        public var title: String
        public var minutes: Int
        public var wantNodeId: String
        public var wantTitle: String
        public var wantPlannedSecs: Int

        public var heading: String { "Running on \(session.device ?? "another device")" }
        public var message: String {
            "“\(KText.isBlank(title) ? "Untitled" : title)” · \(minutes) min. Stopping it here ends that "
                + "session now and starts this one — the time it has had still counts."
        }
    }

    /// Asked before a start: nil means go ahead.
    public static func refusal(wantNodeId: String, wantTitle: String, wantPlannedSecs: Int, _ stores: [WorkspaceStore],
                               index: WorkspaceIndex, hereId: String?, logins: [String], now: Int64) -> Elsewhere? {
        guard let other = runningElsewhere(stores, index: index, hereId: hereId, logins: logins, now: now) else { return nil }
        return Elsewhere(session: other, title: Links.plain(index.nodes[other.nodeId]?.title ?? ""),
                         minutes: minutesIn(other, now: now),
                         wantNodeId: wantNodeId, wantTitle: wantTitle, wantPlannedSecs: wantPlannedSecs)
    }
}
