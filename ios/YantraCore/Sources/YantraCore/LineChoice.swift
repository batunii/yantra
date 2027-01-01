import Foundation

/// The lines chosen on a page or a list, for Move to…, Copy, Done and Delete: the selection in
/// NodePageScreen.kt.
///
/// A mode rather than a set that happens to have something in it: unticking the last line leaves the
/// page choosing, so "0 selected" can be read, and the bars do not go from under the finger that is
/// about to tick another.
public struct LineChoice: Equatable, Sendable {
    public private(set) var on = false
    /// By the names the index has for lines (`WorkspaceWriter.lineIds`).
    public private(set) var ids: Set<String> = []

    public init() {}

    /// A line held and let go where it was: the way in, and a tick once in.
    public mutating func held(_ id: String) {
        if on { flip(id) } else { on = true; ids = [id] }
    }

    /// The way in with every line chosen: "Whole page".
    public mutating func start(all shown: [String]) { on = true; ids = Set(shown) }

    public mutating func flip(_ id: String) {
        if ids.remove(id) == nil { ids.insert(id) }
    }

    public func hasAll(_ shown: [String]) -> Bool { !shown.isEmpty && ids.isSuperset(of: shown) }

    /// Select all, and Select none once they are. Of what can be seen: nobody would know they had just
    /// deleted the finished half that is folded away.
    public mutating func all(_ shown: [String]) { ids = ids.isSuperset(of: shown) ? [] : Set(shown) }

    public mutating func stop() { on = false; ids = [] }

    /// In the page's order, whatever order they were ticked in.
    public func inOrder(on page: PageDoc) -> [String] { WorkspaceWriter.lineIds(page).filter(ids.contains) }

    public func blocks(on page: PageDoc) -> [Block] {
        zip(WorkspaceWriter.lineIds(page), page.blocks).filter { ids.contains($0.0) }.map(\.1)
    }

    /// The page is read again. A line without a name of its own is known by its number, which another
    /// device's line above it changes, so the choice goes with what the line said. One that has gone, or
    /// says something else now, is not chosen any more.
    public mutating func follow(from was: PageDoc?, to now: PageDoc?) {
        guard !ids.isEmpty else { return }
        guard let was, let now else { ids = []; return }
        let names = WorkspaceWriter.lineIds(now)
        let at = WorkspaceWriter.positions(inOrder(on: was), on: now, WorkspaceWriter.seen(on: was))
        ids = Set(at.map { names[$0] })
    }
}

/// What can be done to the lines chosen, and the words for it.
public struct ChosenLines {
    public enum Copies: Equatable, Sendable {
        case nothing, words
        /// Nothing but pictures is chosen, so they are copied as pictures: these files.
        case pictures([String])
    }

    private let lines: [Block]
    private let onPage: Bool

    /// `onPage` for a task's page, which is a document; a list's rows are tasks and events.
    public init(_ lines: [Block], onPage: Bool) { self.lines = lines; self.onPage = onPage }

    /// Only for what the list it lands on would show: a note filed on a list would be out of sight the
    /// moment it arrived.
    public var canMove: Bool { !lines.isEmpty && lines.allSatisfy { $0.nodeType == NodeType.task || $0.nodeType == NodeType.event } }

    /// Sketches are not copied.
    public var copies: Copies {
        let pictures = lines.compactMap(\.picture)
        let words = lines.contains { $0.nodeType != NodeType.ink && $0.picture == nil }
        if words { return .words }
        return pictures.isEmpty ? .nothing : .pictures(pictures)
    }

    public var showsDone: Bool { !onPage || lines.contains { $0.nodeType == NodeType.task } }
    public var canFinish: Bool {
        lines.contains { if case let .task(t) = $0 { return t.status != .done } else { return false } }
    }
    public var canDelete: Bool { !lines.isEmpty }

    /// "2 tasks" when that is all they are, so the question reads as one about this page.
    public var count: String {
        let n = lines.count
        let noun = lines.allSatisfy { $0.nodeType == NodeType.task } ? "task" : "block"
        return "\(n) \(noun)\(n == 1 ? "" : "s")"
    }
    public var question: String { "Delete \(count)?" }
    public var warning: String {
        lines.contains { $0.nodeType == NodeType.task }
            ? "Anything written inside a task goes with it. Lines indented under one stay."
            : "Lines indented under these stay."
    }

    /// What a line is called when it is read out to be ticked.
    public static func name(of b: Block, title: (String) -> String? = { _ in nil }) -> String {
        if b.nodeType == NodeType.ink { return "Sketch" }
        if b.picture != nil { return "Picture" }
        var text = b.text ?? ""
        if case let .event(e) = b { text = e.title }
        return text.trimmingCharacters(in: .whitespaces).isEmpty ? "Empty line" : inlinePlain(text, title: title)
    }
}
