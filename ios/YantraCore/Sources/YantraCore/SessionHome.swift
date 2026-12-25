import Foundation

/// Which workspace a session's lines belong in, and what follows from it.
///
/// **A session is found by its own lines, not by a task.** The task a new clock is on is not the
/// task of the one being closed, the task of a session from another device may not be in this
/// device's index yet, and a task can have been moved to another workspace while its clock ran. A
/// closing line written to the wrong log leaves the session open where it was, for ever.
public enum SessionHome {
    /// The writer whose log has this session: the one still open there, if several mention it, and
    /// for a session with no line anywhere the workspace that has its task. Nil when neither does.
    public static func writer(of sessionId: String, nodeId: String, among writers: [WorkspaceWriter]) -> WorkspaceWriter? {
        var mentioned: WorkspaceWriter?
        for w in writers {
            guard let logged = FocusLedger.read(w.store).first(where: { $0.id == sessionId }) else { continue }
            if logged.endedAt == nil { return w }
            mentioned = mentioned ?? w
        }
        return mentioned ?? writers.first { $0.locate(taskId: nodeId) != nil }
    }

    /// "Stop it here". False when the closing line could not be written, and then nothing should be
    /// started: the other clock is still running and would only be offered again.
    public static func stopElsewhere(_ session: FocusSession, among writers: [WorkspaceWriter], now: Int64) -> Bool {
        guard let home = writer(of: session.id, nodeId: session.nodeId, among: writers) else { return false }
        return (try? home.stopElsewhere(session, now: now)) ?? false
    }
}

/// A start a widget asked for and was refused. A widget has nowhere to ask "Stop it here?", so the
/// app asks when it is next opened, if that is soon: a day later it would start yesterday's task.
public struct RefusedStart: Codable, Equatable, Sendable {
    public static let freshMs: Int64 = 5 * 60 * 1000

    public var nodeId: String
    public var title: String
    public var plannedSecs: Int
    public var askedAt: Int64
    public init(nodeId: String, title: String, plannedSecs: Int, askedAt: Int64) {
        self.nodeId = nodeId; self.title = title; self.plannedSecs = plannedSecs; self.askedAt = askedAt
    }
    public func isFresh(now: Int64) -> Bool { now - askedAt <= Self.freshMs }
}
