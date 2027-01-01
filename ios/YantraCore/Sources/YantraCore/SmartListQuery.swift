import Foundation

/// Who is asking, so "assigned to me" can be answered per repository — `Viewer` in `Filter.kt`.
/// `fallback` is the account's own login, for a workspace with none of its own.
public struct Viewer: Equatable, Sendable {
    public var logins: [String: String]
    public var fallback: String?
    public init(logins: [String: String] = [:], fallback: String? = nil) { self.logins = logins; self.fallback = fallback }
    public var known: Bool { !logins.isEmpty || fallback.map { !KText.isBlank($0) } == true }
}

/// A workspace as this device has it: its id here, and the name it has everywhere, `owner/name`.
public struct Place: Equatable, Sendable {
    public var id: String
    public var slug: String?
    public init(id: String, slug: String? = nil) { self.id = id; self.slug = slug }
}

public extension Filter {
    /// This rule with every workspace it names turned into this device's id for it — `inPlaces`.
    /// An id that is open here is left alone; one that is not is looked up by its slug. Never
    /// written back to the file.
    func inPlaces(_ open: [Place]) -> Filter {
        let ids = Set(open.map { Array($0.id.utf16) })
        var bySlug: [[UInt16]: String] = [:]
        for p in open {
            if let slug = p.slug, !KText.isBlank(slug) { bySlug[Array(KText.lowercase(slug).utf16)] = p.id }
        }
        func go(_ f: Filter) -> Filter {
            switch f {
            case let .inWorkspace(w, slug):
                if ids.contains(Array(w.utf16)) { return f }
                guard let slug, let here = bySlug[Array(KText.lowercase(slug).utf16)] else { return f }
                return .inWorkspace(here, slug: slug)
            case let .all(fs): return .all(fs.map(go))
            case let .anyOf(fs): return .anyOf(fs.map(go))
            case let .not(x): return .not(go(x))
            default: return f
            }
        }
        return go(self)
    }
}

public extension DayRef {
    /// The calendar day this is on `today`, or nil when it names no day (a date nobody can read).
    func resolve(_ today: LocalDate) -> LocalDate? {
        if let date { return LocalDate(date) }
        // Further than any calendar goes; `java.time` refuses it too.
        guard let rel, abs(n) < 1_000_000 else { return nil }
        func plus(_ days: Int, _ from: LocalDate) -> LocalDate { LocalDate(epochDay: from.epochDay + days) }
        // 1 is Monday. 1970-01-01 was a Thursday.
        let weekday = ((today.epochDay + 3) % 7 + 7) % 7 + 1
        func monthStart(_ along: Int) -> LocalDate {
            let months = today.year * 12 + (today.month - 1) + along
            let year = months >= 0 ? months / 12 : (months - 11) / 12
            return LocalDate(year: year, month: months - year * 12 + 1, day: 1)
        }
        switch rel {
        case .day: return plus(n, today)
        // Today counts: "due on Friday" still means today when today is Friday.
        case .weekday: return (1...7).contains(n) ? plus((n - weekday + 7) % 7, today) : nil
        case .weekStart: return plus(1 - weekday + 7 * n, today)
        case .weekEnd: return plus(1 - weekday + 7 * n + 6, today)
        case .monthStart: return monthStart(n)
        case .monthEnd: return plus(-1, monthStart(n + 1))
        }
    }
}

/// The read side of a smart list over the in-memory index: what the SQL of `FilterCompiler.kt`
/// answers over Room's tables, clause for clause. `meta/views-random.json` holds the two together.
public enum SmartListQuery {
    /// `SmartListRepository.query`: what the view shows. `order` is the device's, and goes before the
    /// rule's own sort, which settles only what it leaves equal; as written leaves the rule in charge.
    public static func run(_ def: SmartListDef, in ix: WorkspaceIndex, now: Date = Date(), zone: TimeZone = .current,
                           order: TaskOrder = .asWritten) -> [Node] {
        let filter = parseFilter(def.filterJson).inPlaces(ix.places)
        return ask(filter, scope: def.scopeRootId, sort: def.sort, in: ix, now: now, zone: zone, order: order)
    }

    /// `SmartListRepository.queryCompleted`: the done half, in the device's order and then newest first,
    /// whatever the view sorts by.
    /// Nil when the rule has no done clause, so `run` already returns both halves.
    public static func completed(_ def: SmartListDef, in ix: WorkspaceIndex, now: Date = Date(), zone: TimeZone = .current,
                                 order: TaskOrder = .asWritten) -> [Node]? {
        guard let flipped = completedVariant(parseFilter(def.filterJson).inPlaces(ix.places)) else { return nil }
        return ask(flipped, scope: def.scopeRootId, sort: [], in: ix, now: now, zone: zone, order: order)
    }

    private static func ask(_ filter: Filter, scope: String?, sort: [SortSpec], in ix: WorkspaceIndex,
                            now: Date, zone: TimeZone, order: TaskOrder) -> [Node] {
        let asked = Asked(ix, now: now, zone: zone)
        let chosen = TaskOrdering.comparator(order)
        var rows: [(node: Node, key: SortKey)] = []
        for n in ix.nodes.values {
            if let scope, !asked.isUnder(n, scope) { continue }
            if asked.test(filter, n) == true { rows.append((n, asked.sortKey(n, sort))) }
        }
        rows.sort { $0.key.precedes($1.key, sort, chosen) }
        return rows.map(\.node)
    }
}

/// What `property_value` holds for one node and field, column by column.
private struct PropertyRow {
    var text: String?
    var number: Double?
    var date: Int64?
    var bool: Bool?
}

/// A value of one column, ordered as SQLite orders it under `BINARY`: text by its UTF-8 bytes.
private enum Column {
    case text([UInt8]), number(Double), date(Int64)

    /// -1, 0 or 1. Only ever asked of two values of one column.
    static func order(_ a: Column, _ b: Column) -> Int {
        switch (a, b) {
        case let (.text(x), .text(y)): return bytes(x, y)
        case let (.number(x), .number(y)): return x == y ? 0 : x < y ? -1 : 1
        case let (.date(x), .date(y)): return x == y ? 0 : x < y ? -1 : 1
        default: return 0
        }
    }

    static func bytes(_ a: [UInt8], _ b: [UInt8]) -> Int { a == b ? 0 : a.lexicographicallyPrecedes(b) ? -1 : 1 }
}

/// SQLite folds the case of ASCII letters and no others: `NOCASE`, `LIKE` and `lower()`.
private func fold(_ s: String) -> [UInt8] { s.utf8.map { $0 >= 0x41 && $0 <= 0x5A ? $0 + 32 : $0 } }

/// One row's place: started first, then the device's order, then the view's sort (newest first when it
/// has none), then where the line sits, so that a tie never moves.
private struct SortKey {
    var inProgress: Bool
    var task: OrderKey
    var created: Int64
    var columns: [Column?]
    var parent: [UInt8]?
    var rank: [UInt8]
    var id: [UInt8]

    func precedes(_ o: SortKey, _ specs: [SortSpec], _ chosen: ((OrderKey, OrderKey) -> Int)?) -> Bool {
        if inProgress != o.inProgress { return inProgress }
        if let c = chosen?(task, o.task), c != 0 { return c < 0 }
        // SQLite puts NULL below every value, so `DESC` puts it last.
        func order(_ a: Column?, _ b: Column?) -> Int {
            switch (a, b) {
            case (nil, nil): return 0
            case (nil, _): return -1
            case (_, nil): return 1
            case let (x?, y?): return Column.order(x, y)
            }
        }
        if specs.isEmpty, created != o.created { return created > o.created }
        for (i, s) in specs.enumerated() {
            let a = columns[i], b = o.columns[i]
            let isProperty = s.by == .propDate || s.by == .propNumber || s.by == .propText
            if isProperty, s.nullsLast, (a == nil) != (b == nil) { return b == nil }
            let c = order(a, b)
            if c != 0 { return s.desc ? c > 0 : c < 0 }
        }
        if parent != o.parent {
            guard let a = parent else { return true }
            guard let b = o.parent else { return false }
            return a.lexicographicallyPrecedes(b)
        }
        if rank != o.rank { return rank.lexicographicallyPrecedes(o.rank) }
        return id.lexicographicallyPrecedes(o.id)
    }
}

/// The things a rule's answer depends on besides the rule: when, where, who is asking, and the rows.
private struct Asked {
    let ix: WorkspaceIndex
    let today: LocalDate
    let calendar: Calendar
    private let parentsOfTasks: Set<String>

    init(_ ix: WorkspaceIndex, now: Date, zone: TimeZone) {
        self.ix = ix
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        self.calendar = calendar
        today = LocalDate.of(now, calendar)
        parentsOfTasks = Set(ix.nodes.values.lazy.filter { $0.type == NodeType.task }.compactMap(\.parentId))
    }

    private func millis(_ d: Date) -> Int64 { Int64((d.timeIntervalSince1970 * 1000).rounded()) }
    private func startOfDay(_ d: LocalDate) -> Int64 { millis(d.startOfDay(calendar)) }
    private func endOfDay(_ d: LocalDate) -> Int64 { startOfDay(LocalDate(epochDay: d.epochDay + 1)) - 1 }

    /// Containment by `parent_id`, however deep — the scope's subtree and `in_list`'s.
    func isUnder(_ n: Node, _ root: String) -> Bool {
        var cur = n.parentId, seen = Set<String>()
        while let c = cur, let parent = ix.nodes[c], seen.insert(c).inserted {
            if KText.same(c, root) { return true }
            cur = parent.parentId
        }
        return false
    }

    /// A picture line's row is titled with the picture's id, though `Node.title` is left empty for it.
    private func title(_ n: Node) -> String? { n.type == NodeType.image ? n.payload : n.title }

    /// Only a task line has values: an event line's priority and labels are not indexed.
    private func property(_ n: Node, _ defId: String) -> PropertyRow? {
        guard n.event == nil else { return nil }
        switch defId {
        case BuiltIns.due:
            guard let due = n.due else { return nil }
            let number = due.firstReminder.map(Double.init)
            switch due.value {
            case let .allDay(d): return PropertyRow(number: number, date: startOfDay(d), bool: false)
            case let .at(t): return PropertyRow(number: number, date: millis(t), bool: true)
            }
        case BuiltIns.deadline: return n.deadline.map { PropertyRow(date: startOfDay($0)) }
        case BuiltIns.priority: return n.priority.map { PropertyRow(text: $0) }
        case BuiltIns.assignee: return n.assignee.map { PropertyRow(text: $0) }
        default: return nil
        }
    }

    /// Nil is SQL's NULL: neither true nor false, and `not` of it is NULL still.
    func test(_ f: Filter, _ n: Node) -> Bool? {
        switch f {
        case let .all(fs):
            var unsure = false
            for g in fs {
                switch test(g, n) {
                case false?: return false
                case nil: unsure = true
                default: break
                }
            }
            return unsure ? nil : true
        case let .anyOf(fs):
            if fs.isEmpty { return true }
            var unsure = false
            for g in fs {
                switch test(g, n) {
                case true?: return true
                case nil: unsure = true
                default: break
                }
            }
            return unsure ? nil : false
        case let .not(x): return test(x, n).map { !$0 }
        case let .done(v): return n.done == v
        case let .inProgress(v): return n.inProgress == v
        case let .type(t): return KText.same(n.type, t)
        case let .prop(defId, op, text, number, date, bool, dateRel, day, me):
            return prop(n, defId: defId, op: op, text: text, number: number, date: date, bool: bool,
                        dateRel: dateRel, day: day, me: me)
        case let .hasLabel(id): return hasLabel(n, id)
        case let .inList(list): return isUnder(n, list)
        case let .inWorkspace(w, _): return KText.same(n.workspaceId, w)
        case let .title(contains, not):
            let words = KText.trim(contains)
            if words.isEmpty { return true }
            guard let title = title(n) else { return not ? true : nil }
            return holds(fold(title), fold(words)) != not
        case let .hasSubtasks(v): return parentsOfTasks.contains(n.id) == v
        case let .isSubtask(v): return (n.parentId.flatMap { ix.nodes[$0] }?.type == NodeType.task) == v
        case let .timeSpent(op, minutes):
            let spent = ix.spentSecs[n.id] ?? 0
            let against: Int64 = op == .isSet || op == .notSet ? 0 : Int64(minutes) * 60
            switch op {
            case .eq: return spent == against
            case .neq: return spent != against
            case .lt: return spent < against
            case .lte, .notSet: return spent <= against
            case .gt, .isSet: return spent > against
            case .gte: return spent >= against
            }
        // No condition — see `Filter.Unknown`.
        case .unknown: return true
        }
    }

    private func holds(_ text: [UInt8], _ words: [UInt8]) -> Bool {
        if words.count > text.count { return false }
        return (0...(text.count - words.count)).contains { text[$0..<($0 + words.count)].elementsEqual(words) }
    }

    /// A tag is its name, not one workspace's row for it: the row id first, then the name the row
    /// spells, with SQLite's `lower()` on that side only.
    private func hasLabel(_ n: Node, _ id: String) -> Bool {
        guard n.event == nil, !n.labels.isEmpty else { return false }
        let wanted = Array(KText.lowercase(id.components(separatedBy: ":label:").last ?? id).utf8)
        return n.labels.contains { label in
            let row = WorkspaceWriter.labelId(workspace: n.workspaceId, name: LabelCanon.key(label))
            guard let spelled = ix.labelRows[row] else { return false }
            return KText.same(row, id) || fold(spelled) == wanted
        }
    }

    private func prop(_ n: Node, defId: String, op: Op, text: String?, number: Double?, date: Int64?, bool: Bool?,
                      dateRel: DateRel?, day: DayRef?, me: Bool) -> Bool {
        let row = property(n, defId)
        if op == .isSet { return row != nil }
        if op == .notSet { return row == nil }
        if me, ix.viewer.known { return isMe(n, row?.text, op) }
        // A day is a span, so "is that day" is being inside it.
        let resolved = day?.resolve(today)
        if let resolved, op == .eq || op == .neq {
            let within = row?.date.map { $0 >= startOfDay(resolved) && $0 <= endOfDay(resolved) } ?? false
            return op == .neq ? !within : within
        }
        // The day that moves wins over the instant saved beside it for older builds.
        if let resolved {
            let first = op == .lt || op == .gte
            return compare(row?.date, first ? startOfDay(resolved) : endOfDay(resolved), op)
        }
        if let dateRel { return compare(row?.date, dateRel == .todayStart ? startOfDay(today) : endOfDay(today), op) }
        if let text {
            guard let held = row?.text else { return false }
            // Equality of text takes no notice of case (`NOCASE`); ordering it does.
            switch op {
            case .eq: return fold(held) == fold(text)
            case .neq: return fold(held) != fold(text)
            default: return ordered(Column.bytes(Array(held.utf8), Array(text.utf8)), op)
            }
        }
        if let number {
            // NaN is bound as NULL, which nothing equals or differs from.
            guard let held = row?.number, !number.isNaN else { return false }
            return ordered(held == number ? 0 : held < number ? -1 : 1, op)
        }
        if let date { return compare(row?.date, date, op) }
        if let bool { return compare(row?.bool.map { $0 ? 1 : 0 }, bool ? 1 : 0, op) }
        // A comparison with nothing to compare against is no condition.
        return true
    }

    private func compare(_ held: Int64?, _ against: Int64, _ op: Op) -> Bool {
        guard let held else { return false }
        return ordered(held == against ? 0 : held < against ? -1 : 1, op)
    }

    private func ordered(_ c: Int, _ op: Op) -> Bool {
        switch op {
        case .eq: return c == 0
        case .neq: return c != 0
        case .lt: return c < 0
        case .lte: return c <= 0
        case .gt: return c > 0
        case .gte: return c >= 0
        case .isSet, .notSet: return false
        }
    }

    /// "Assigned to me", where me depends on which repository the row came from. Any op but `neq`
    /// asks for equality.
    private func isMe(_ n: Node, _ assigned: String?, _ op: Op) -> Bool {
        guard let assigned else { return false }
        let viewer = ix.viewer
        let perWorkspace = viewer.logins.filter { !KText.isBlank($0.value) }
        let fallback = viewer.fallback.flatMap { KText.isBlank($0) ? nil : $0 }
        let login: String?
        if perWorkspace.isEmpty { login = viewer.fallback ?? "" }
        else { login = perWorkspace[n.workspaceId] ?? fallback }
        guard let login else { return false }
        let same = fold(assigned) == Array(KText.lowercase(login).utf8)
        return op == .neq ? !same : same
    }

    func sortKey(_ n: Node, _ specs: [SortSpec]) -> SortKey {
        let columns: [Column?] = specs.map { s in
            switch s.by {
            case .title: return title(n).map { .text(fold($0)) }
            case .created: return .date(n.createdAt)
            // A property sort with no field is one Android refuses to run; here it orders nothing.
            case .propDate: return s.defId.flatMap { property(n, $0)?.date }.map(Column.date)
            case .propNumber: return s.defId.flatMap { property(n, $0)?.number }.map(Column.number)
            case .propText: return s.defId.flatMap { property(n, $0)?.text }.map { .text(Array($0.utf8)) }
            }
        }
        // What `property_value` holds, so a line that is not a task has neither.
        let task = OrderKey(started: n.inProgress, priority: property(n, BuiltIns.priority)?.text, due: property(n, BuiltIns.due)?.date)
        return SortKey(inProgress: n.inProgress, task: task, created: n.createdAt, columns: columns,
                       parent: n.parentId.flatMap { ix.nodes[$0] == nil ? nil : Array($0.utf8) },
                       rank: Array(n.rank.utf8), id: Array(n.id.utf8))
    }
}
