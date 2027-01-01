import Foundation

extension SmartListDef {
    /// The page a task added from this view goes on, or nil for a view with nowhere to put one — the
    /// bar is not shown there (`SmartListScreen.kt`).
    public var captureHome: String? { homeParentId ?? scopeRootId }
}

/// A line typed into a view's capture bar, read and ready to write — `captureIntoSmartList`.
///
/// The view's own rule comes first (a task added to Today is due today) and whatever is typed on the
/// line overrides it, because an explicit "friday" must beat the view's default.
public struct ViewCapture: Equatable, Sendable {
    public var home: String
    public var title: String
    public var due: DueSpec?
    public var deadline: LocalDate?
    public var priority: String?
    public var assignee: String?
    public var labels: [String]
    /// The tags typed on the line, for the workspace's registry.
    public var typed: [String]
}

extension WorkspaceIndex {
    /// What each `[[name]]` on a typed line points at, keyed lowercased for `CaptureParse.parse`.
    ///
    /// Exactly one task must answer to the name (`NodeRepository.linkIdsFor`): picking either of two
    /// is how a link comes to point somewhere nobody meant. Otherwise the characters stay as typed.
    public func linkIds(for text: String) -> [String: String] {
        var out: [String: String] = [:]
        for name in CaptureParse.linkNames(text) {
            let hits = nodes.values.filter {
                $0.type == NodeType.task && $0.title?.caseInsensitiveCompare(name) == .orderedSame
            }
            if hits.count == 1, let hit = hits.first { out[name.lowercased()] = hit.id }
        }
        return out
    }

    /// Nil when the view has nowhere to put a task, or the line has no title.
    ///
    /// `people` are the logins of the home list's workspace; `links` maps a typed `[[name]]`,
    /// lowercased, to a node id. **No list names are read**: a `~name` leaves the title and moves
    /// nothing, since a view's task lands on the view's home list.
    public func viewCapture(_ raw: String, def: SmartListDef, people: [String], links: [String: String] = [:],
                            today: LocalDate = .today()) -> ViewCapture? {
        let parsed = CaptureParse.parse(raw, today: today, people: people, links: links)
        guard let home = def.captureHome, !KText.isBlank(parsed.title) else { return nil }
        let stamp = ruleStamp(def, today: today)
        let typed = attaching(parsed.labels, to: [])
        return ViewCapture(home: home, title: parsed.title, due: parsed.due() ?? stamp.due, deadline: stamp.deadline,
                           priority: parsed.priority ?? stamp.priority, assignee: parsed.assignee ?? stamp.assignee,
                           labels: stamp.labels(adding: typed), typed: typed)
    }
}

extension WorkspaceWriter {
    /// Writes it. Call on the writer that owns `capture.home`; `known` is every label there is, which a
    /// tag made here takes its colour beside.
    @discardableResult
    public func add(_ capture: ViewCapture, known: WorkspaceIndex? = nil) throws -> String {
        let id = try addBlock(to: capture.home, type: NodeType.task, text: capture.title, due: capture.due,
                              priority: capture.priority, labels: capture.labels, deadline: capture.deadline,
                              assignee: capture.assignee)
        // Or the tag has no colour of its own to change, and the other device draws it neutral.
        for tag in capture.typed { try upsertLabel(tag, known: known) }
        return id
    }
}
