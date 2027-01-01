import Foundation

/// How tasks are ordered: one answer, asked by every view that lists tasks (`TaskOrder.kt`).
///
/// A list page, a smart list, the week, the calendar's day, the shelf and the widgets each had a rule
/// of their own, so one task sat in a different place on every screen.
///
/// Whatever the choice, two things hold:
///  - **Started first.** A task you have said you are on outranks one you have not opened, except in
///    `asWritten`, which is the page exactly as you wrote it.
///  - **Ties keep the order they came in.** Every sort here is stable, and rows arrive in file order:
///    `Node.byRank`, a line's place on its page and then the id. That is the only tie-break there is;
///    nothing that lists tasks compares ranks for itself.
///
/// The raw value is Android's enum name, which is what each app stores.
public enum TaskOrder: String, CaseIterable, Sendable {
    case priorityThenDate = "PRIORITY_THEN_DATE"
    case dateThenPriority = "DATE_THEN_PRIORITY"
    case asWritten = "AS_WRITTEN"

    public static let standard = TaskOrder.priorityThenDate

    public static func from(_ name: String?) -> TaskOrder { name.flatMap(TaskOrder.init(rawValue:)) ?? standard }

    public var label: String {
        switch self {
        case .priorityThenDate: return "Priority, then date"
        case .dateThenPriority: return "Date, then priority"
        case .asWritten: return "As written"
        }
    }

    public var detail: String {
        switch self {
        case .priorityThenDate: return "High first; among equals, the soonest due"
        case .dateThenPriority: return "The soonest due first; among equals, High first"
        case .asWritten: return "The order on the page; a smart list keeps its own sort"
        }
    }

    /// What a drag on a sorted list page says. The rows are not in file order, so there is nowhere
    /// for the line to go.
    public var cannotDrag: String { "Sorted by \(KText.lowercase(label)) — choose “As written” in Settings to arrange by hand" }
}

/// What a task is ordered by. `due` is the due instant in milliseconds, or nil for none.
public struct OrderKey: Equatable, Sendable {
    public var started: Bool
    public var priority: String?
    public var due: Int64?
    public init(started: Bool, priority: String?, due: Int64?) { self.started = started; self.priority = priority; self.due = due }

    static let blank = OrderKey(started: false, priority: nil, due: nil)
}

public extension Node {
    /// Nil for a line that is not a task: an event on a list page has nothing to be ordered by.
    var orderKey: OrderKey? {
        guard type == NodeType.task else { return nil }
        return OrderKey(started: inProgress, priority: priority, due: dueDate.map(TaskOrdering.millis))
    }
}

public enum TaskOrdering {
    static func millis(_ d: Date) -> Int64 { Int64((d.timeIntervalSince1970 * 1000).rounded()) }

    /// High, Medium, Low, then nothing. By the option's name, trimmed and without regard to case, as
    /// the glyph's frame reads it. Any other name is no priority rather than guessed at.
    public static func priorityRank(_ name: String?) -> Int {
        switch name.map({ KText.lowercase(KText.trim($0)) }) {
        case "high"?: return 0
        case "medium"?: return 1
        case "low"?: return 2
        default: return 3
        }
    }

    /// Below, equal or above: -1, 0 or 1. Nil for `asWritten`, which does not reorder.
    public static func comparator(_ order: TaskOrder) -> ((OrderKey, OrderKey) -> Int)? {
        func compare<T: Comparable>(_ a: T, _ b: T) -> Int { a == b ? 0 : a < b ? -1 : 1 }
        let byPriority = { (a: OrderKey, b: OrderKey) in compare(priorityRank(a.priority), priorityRank(b.priority)) }
        // A task with no due date goes after every task that has one, in either reading.
        let byDue = { (a: OrderKey, b: OrderKey) in compare(a.due ?? .max, b.due ?? .max) }
        let steps: [(OrderKey, OrderKey) -> Int]
        switch order {
        case .priorityThenDate: steps = [byPriority, byDue]
        case .dateThenPriority: steps = [byDue, byPriority]
        case .asWritten: return nil
        }
        return { a, b in
            if a.started != b.started { return a.started ? -1 : 1 }
            for step in steps {
                let c = step(a, b)
                if c != 0 { return c }
            }
            return 0
        }
    }

    /// `rows` in `order`. Stable, which Swift's own sort does not promise: equal rows keep the order
    /// they arrived in. A row with no key sorts as a task with nothing set.
    public static func sort<T>(_ rows: [T], by order: TaskOrder, key: (T) -> OrderKey?) -> [T] {
        guard let compare = comparator(order) else { return rows }
        let keyed = rows.enumerated().map { (at: $0.offset, row: $0.element, key: key($0.element) ?? .blank) }
        return keyed.sorted {
            let c = compare($0.key, $1.key)
            return c != 0 ? c < 0 : $0.at < $1.at
        }.map(\.row)
    }

    /// The same for a page's own rows, as `WorkspaceIndex.children(of:)` hands them over.
    public static func sort(_ rows: [Node], by order: TaskOrder) -> [Node] { sort(rows, by: order, key: \.orderKey) }

    /// The order of one shelf of the rail, and of Someday, which is the undated one: the device's
    /// order, with the deadline standing in for a due where there is none, then the title. As written
    /// keeps the shelf's own soonest first. Tasks come from every list, so there is no file order to
    /// keep: what is left equal is the last changed first (`NodeDao.railTasks`), then the id.
    static func shelf(_ tasks: [Node], by order: TaskOrder) -> [Node] {
        let compare = comparator(order) ?? { a, b in
            let x = a.due ?? .max, y = b.due ?? .max
            return x == y ? 0 : x < y ? -1 : 1
        }
        let keyed = tasks.map { n in
            (node: n,
             key: OrderKey(started: n.inProgress, priority: n.priority, due: (n.dueDate ?? n.deadline?.startOfDay()).map(millis)),
             title: Array(KText.lowercase(n.title ?? "").utf16))
        }
        return keyed.sorted {
            let c = compare($0.key, $1.key)
            if c != 0 { return c < 0 }
            if $0.title != $1.title { return $0.title.lexicographicallyPrecedes($1.title) }
            if $0.node.updatedAt != $1.node.updatedAt { return $0.node.updatedAt > $1.node.updatedAt }
            return $0.node.id < $1.node.id
        }.map(\.node)
    }
}
