import Foundation

/// The smart-list filter tree — `data/filter/Filter.kt`. JSON uses `kind` as the discriminator and
/// omits defaults, exactly as kotlinx.serialization writes it, so a rule made on either phone is
/// the other's to read.
///
/// Read with `parseFilter`, never with `JSONDecoder`: a part this build cannot read has to be kept
/// as `.unknown` and written back as it was, or opening a view here would delete half of it there.
public indirect enum Filter: Equatable, Sendable {
    case all([Filter])
    case anyOf([Filter])
    case not(Filter)
    case done(Bool)
    case inProgress(Bool)
    case type(String)
    /// `day` and `me` are worked out when the rule is asked, and ride beside an ordinary value that
    /// a build which cannot work them out reads instead.
    case prop(defId: String, op: Op, text: String? = nil, number: Double? = nil, date: Int64? = nil, bool: Bool? = nil,
              dateRel: DateRel? = nil, day: DayRef? = nil, me: Bool = false)
    case hasLabel(String)
    /// The id is this device's name for the repository; `slug`, `owner/name`, is everyone's.
    case inWorkspace(String, slug: String? = nil)
    case inList(String)
    case title(String, not: Bool = false)
    case hasSubtasks(Bool)
    case isSubtask(Bool)
    case timeSpent(Op, minutes: Int)
    /// A clause nothing here can read, kept exactly. It matches everything.
    case unknown(KotlinElement)

    public var workspacesNamed: Set<String> {
        switch self {
        case let .inWorkspace(w, _): return [w]
        case let .all(fs), let .anyOf(fs): return fs.reduce(into: []) { $0.formUnion($1.workspacesNamed) }
        case let .not(f): return f.workspacesNamed
        default: return []
        }
    }
}

/// A day, said absolutely (`date`, an ISO day) or from today (`rel` and `n`).
public struct DayRef: Equatable, Sendable {
    public var rel: DayRel?
    public var n: Int
    public var date: String?
    public init(rel: DayRel? = nil, n: Int = 0, date: String? = nil) { self.rel = rel; self.n = n; self.date = date }
}

public enum DayRel: String, Sendable {
    case day, weekday, weekStart = "week_start", weekEnd = "week_end", monthStart = "month_start", monthEnd = "month_end"
}

public enum Op: String, Codable, CaseIterable, Sendable { case eq, neq, lt, lte, gt, gte, isSet = "is_set", notSet = "not_set" }
public enum DateRel: String, Codable, Sendable { case todayStart = "today_start", todayEnd = "today_end" }
public enum SortBy: String, Codable, Sendable { case propDate = "prop_date", propNumber = "prop_number", propText = "prop_text", title, created }

public struct SortSpec: Codable, Equatable, Sendable {
    public var by: SortBy
    public var defId: String?
    public var desc: Bool
    public var nullsLast: Bool
    public init(by: SortBy, defId: String? = nil, desc: Bool = false, nullsLast: Bool = true) {
        self.by = by; self.defId = defId; self.desc = desc; self.nullsLast = nullsLast
    }
    enum CodingKeys: String, CodingKey { case by, defId, desc, nullsLast }
    public init(from d: Decoder) throws {
        let c = try d.container(keyedBy: CodingKeys.self)
        by = try c.decode(SortBy.self, forKey: .by)
        defId = try c.decodeIfPresent(String.self, forKey: .defId)
        desc = try c.decodeIfPresent(Bool.self, forKey: .desc) ?? false
        nullsLast = try c.decodeIfPresent(Bool.self, forKey: .nullsLast) ?? true
    }
    public func encode(to e: Encoder) throws {
        var c = e.container(keyedBy: CodingKeys.self)
        try c.encode(by, forKey: .by)
        try c.encodeIfPresent(defId, forKey: .defId)
        if desc { try c.encode(desc, forKey: .desc) }
        if !nullsLast { try c.encode(nullsLast, forKey: .nullsLast) }
    }
}

public struct ApplyOnCreate: Codable, Equatable, Sendable {
    public var defId: String
    public var text: String?
    public var number: Double?
    public var date: Int64?
    public var bool: Bool?
    public var dateRel: DateRel?
    public init(defId: String, text: String? = nil, number: Double? = nil, date: Int64? = nil, bool: Bool? = nil, dateRel: DateRel? = nil) {
        self.defId = defId; self.text = text; self.number = number; self.date = date; self.bool = bool; self.dateRel = dateRel
    }
}

public enum BuiltIns {
    public static let priority = "builtin-priority", due = "builtin-due", deadline = "builtin-deadline", assignee = "builtin-assignee"
}

// MARK: the `kind` discriminator — `FilterSerializer`

/// A stored rule, read without ever failing — `parseFilter`. Text that is not JSON, or a top-level
/// clause nothing can read, comes back as "every task" with the text kept inside it.
public func parseFilter(_ json: String) -> Filter {
    let f = KotlinElement.parse(json).map(Filter.init(element:)) ?? .unknown(.string(json))
    if case .unknown = f { return .all([.type(NodeType.task), f]) }
    return f
}

extension Filter {
    init(element: KotlinElement) {
        guard case .object = element else { self = .unknown(element); return }
        var name: String?
        if case let .string(k)? = element["kind"] { name = k }
        // The newer kinds are written inside an empty all-of, which older builds read as no
        // condition. One not understood here either keeps its wrapping.
        if name == "all", let newer = element["newer"] {
            let inner = Filter(element: newer)
            if case .unknown = inner { self = .unknown(element); return }
            var beside: [KotlinElement] = []
            if case let .array(a)? = element["filters"] { beside = a }
            self = beside.isEmpty ? inner : .all(beside.map(Filter.init(element:)) + [inner])
            return
        }
        self = name.flatMap { Filter.known($0, element) } ?? .unknown(element)
    }

    /// Nil when the kind is new to this build, or one of its fields holds something it cannot.
    private static func known(_ kind: String, _ o: KotlinElement) -> Filter? {
        let r = FieldReader(object: o)
        let out: Filter
        switch kind {
        case "all", "any":
            guard case let .array(items)? = o["filters"] else { return nil }
            let fs = items.map(Filter.init(element:))
            out = kind == "all" ? .all(fs) : .anyOf(fs)
        case "not":
            guard let inner = o["filter"] else { return nil }
            out = .not(Filter(element: inner))
        case "done": out = .done(r.bool("value"))
        case "in_progress": out = .inProgress(r.bool("value"))
        case "type": out = .type(r.string("value"))
        case "prop":
            out = .prop(defId: r.string("defId"), op: r.value(Op.self, "op"), text: r.optionalString("text"),
                        number: r.optional("number", JavaNumber.finite), date: r.optional("date", JavaNumber.long),
                        bool: r.optional("bool", FieldReader.boolean), dateRel: r.optional("dateRel", DateRel.init(rawValue:)),
                        day: r.day("day"), me: r.bool("me", default: false))
        case "has_label": out = .hasLabel(r.string("labelId"))
        case "in_workspace": out = .inWorkspace(r.string("workspaceId"), slug: r.optionalString("slug"))
        case "in_list": out = .inList(r.string("listId"))
        case "title": out = .title(r.string("contains"), not: r.bool("not", default: false))
        case "has_subtasks": out = .hasSubtasks(r.bool("value"))
        case "is_subtask": out = .isSubtask(r.bool("value"))
        case "time_spent": out = .timeSpent(r.value(Op.self, "op"), minutes: r.int("minutes"))
        default: return nil
        }
        return r.failed ? nil : out
    }

    var element: KotlinElement {
        var members: [KotlinMember] = []
        func put(_ key: String, _ value: KotlinElement) { members.append(KotlinMember(key, value)) }
        func put(_ key: String, _ s: String) { put(key, .string(s)) }
        func put(_ key: String, _ b: Bool) { put(key, .bare(b ? "true" : "false")) }
        var wrapped = false
        switch self {
        case let .unknown(raw): return raw
        case let .all(fs): put("kind", "all"); put("filters", .array(fs.map(\.element)))
        case let .anyOf(fs): put("kind", "any"); put("filters", .array(fs.map(\.element)))
        case let .not(f): put("kind", "not"); put("filter", f.element)
        case let .done(v): put("kind", "done"); put("value", v)
        case let .inProgress(v): put("kind", "in_progress"); put("value", v)
        case let .type(v): put("kind", "type"); put("value", v)
        case let .prop(defId, op, text, number, date, bool, dateRel, day, me):
            put("kind", "prop"); put("defId", defId); put("op", op.rawValue)
            if let text { put("text", text) }
            if let number { put("number", .bare(KotlinJSON.javaDouble(number))) }
            if let date { put("date", .bare(String(date))) }
            if let bool { put("bool", bool) }
            if let dateRel { put("dateRel", dateRel.rawValue) }
            if let day {
                var d: [KotlinMember] = []
                if let rel = day.rel { d.append(KotlinMember("rel", .string(rel.rawValue))) }
                if day.n != 0 { d.append(KotlinMember("n", .bare(String(day.n)))) }
                if let date = day.date { d.append(KotlinMember("date", .string(date))) }
                put("day", .object(d))
            }
            if me { put("me", me) }
        case let .hasLabel(id): put("kind", "has_label"); put("labelId", id)
        case let .inWorkspace(w, slug): put("kind", "in_workspace"); put("workspaceId", w); if let slug { put("slug", slug) }
        case let .inList(id): put("kind", "in_list"); put("listId", id)
        case let .title(words, not): wrapped = true; put("kind", "title"); put("contains", words); if not { put("not", not) }
        case let .hasSubtasks(v): wrapped = true; put("kind", "has_subtasks"); put("value", v)
        case let .isSubtask(v): wrapped = true; put("kind", "is_subtask"); put("value", v)
        case let .timeSpent(op, minutes):
            wrapped = true; put("kind", "time_spent"); put("op", op.rawValue); put("minutes", .bare(String(minutes)))
        }
        if !wrapped { return .object(members) }
        return .object([KotlinMember("kind", .string("all")), KotlinMember("filters", .array([])),
                        KotlinMember("newer", .object(members))])
    }
}

extension Filter: Encodable {
    public func encode(to e: Encoder) throws {
        var c = e.singleValueContainer()
        try c.encode(KotlinJSON.Raw(element.text()))
    }
}

/// The typed fields of one clause, read as kotlinx's tree decoder reads them: a number or a boolean
/// may be quoted, a string may not be bare, a key nobody asked for is ignored.
private final class FieldReader {
    let object: KotlinElement
    var failed = false
    init(object: KotlinElement) { self.object = object }

    private func fail<T>(_ stand: T) -> T { failed = true; return stand }

    func string(_ key: String) -> String {
        if case let .string(s)? = object[key] { return s }
        return fail("")
    }

    /// A nullable field with a null default: absent and `null` are both nothing.
    func optionalString(_ key: String) -> String? {
        switch object[key] {
        case nil, .null?: return nil
        case let .string(s)?: return s
        default: return fail(nil)
        }
    }

    func optional<T>(_ key: String, _ read: (String) -> T?) -> T? {
        guard let v = object[key], v != .null else { return nil }
        guard let out = v.content.flatMap(read) else { return fail(nil) }
        return out
    }

    static func boolean(_ s: String) -> Bool? {
        switch s.utf8.count == s.unicodeScalars.count ? s.lowercased() : "" {
        case "true": return true
        case "false": return false
        default: return nil
        }
    }

    /// A non-null field: `default` stands only when the key is absent, never for `null`.
    func bool(_ key: String, default d: Bool? = nil) -> Bool {
        guard let v = object[key] else { return d ?? fail(false) }
        return v.content.flatMap(Self.boolean) ?? fail(false)
    }

    func value<T: RawRepresentable>(_ type: T.Type, _ key: String) -> T where T.RawValue == String, T: CaseIterable {
        object[key]?.content.flatMap(T.init(rawValue:)) ?? fail(T.allCases.first!)
    }

    func int(_ key: String, default d: Int? = nil) -> Int {
        guard let v = object[key] else { return d ?? fail(0) }
        guard let n = v.content.flatMap(JavaNumber.long), n >= Int64(Int32.min), n <= Int64(Int32.max) else { return fail(0) }
        return Int(n)
    }

    func day(_ key: String) -> DayRef? {
        guard let v = object[key], v != .null else { return nil }
        guard case .object = v else { return fail(nil) }
        let r = FieldReader(object: v)
        let out = DayRef(rel: r.optional("rel", DayRel.init(rawValue:)), n: r.int("n", default: 0), date: r.optionalString("date"))
        return r.failed ? fail(nil) : out
    }
}

/// `FilterJson`: kotlinx-compatible JSON — compact, keys in declaration order, defaults omitted,
/// numbers as the JVM prints them. See `KotlinJSON`.
public enum FilterJSON {
    public static func encode<T: Encodable>(_ v: T) -> String { KotlinJSON.encode(v) }
    public static func decode<T: Decodable>(_ t: T.Type, _ s: String) -> T? {
        try? JSONDecoder().decode(t, from: Data(s.utf8))
    }
    /// A rule is never refused — see `parseFilter`. Optional only so it reads like the others.
    public static func decode(_ t: Filter.Type, _ s: String) -> Filter? { parseFilter(s) }
}

// MARK: derive apply-on-create (write side)

public extension ApplyOnCreate {
    /// The `defId` of an entry that attaches the label whose id is its `text` — `APPLY_LABEL`.
    static let label = "label"
}

/// What a task created through a smart list must carry, read from the rule as it stands rather than
/// from the copy stored beside it, which was written when the rule was saved and may predate what a
/// rule can write. The copy stands in only for a rule that is not JSON at all — `applyOnCreateFor`.
public func applyOnCreateFor(filterJson: String, stored: String?) -> [ApplyOnCreate] {
    if let element = KotlinElement.parse(filterJson) { return deriveApplyOnCreate(Filter(element: element)) }
    return stored.flatMap { FilterJSON.decode([ApplyOnCreate].self, $0) } ?? []
}

/// Equality clauses are writable and self-satisfying — `FilterCompiler.deriveApplyOnCreate`.
public func deriveApplyOnCreate(_ f: Filter) -> [ApplyOnCreate] {
    switch f {
    case let .all(fs): return fs.flatMap(deriveApplyOnCreate)
    case let .anyOf(fs): return fs.lazy.map(deriveApplyOnCreate).first { !$0.isEmpty } ?? []
    case let .prop(defId, op, text, number, date, bool, dateRel, _, _):
        if op == .eq, dateRel == nil { return [ApplyOnCreate(defId: defId, text: text, number: number, date: date, bool: bool)] }
        if (op == .lte && dateRel == .todayEnd) || (op == .gte && dateRel == .todayStart) {
            return [ApplyOnCreate(defId: defId, bool: false, dateRel: .todayStart)]
        }
        return []
    // A label is not a property, but "has #bug" is as writable as "priority is High": without it
    // the new task would not be in the list it was just added to.
    case let .hasLabel(id): return [ApplyOnCreate(defId: ApplyOnCreate.label, text: id)]
    default: return []
    }
}

/// The values a smart list puts on a task made in it, before what was typed on the line.
public struct RuleStamp: Equatable, Sendable {
    public var due: DueSpec?
    public var deadline: LocalDate?
    public var priority: String?
    public var assignee: String?
    public var labels: [String] = []
    public init() {}

    /// The rule's tags, then the typed ones it did not already give.
    public func labels(adding typed: [String]) -> [String] {
        let given = Set(labels.map(KText.lowercase))
        return labels + typed.filter { !given.contains(KText.lowercase($0)) }
    }
}

extension WorkspaceIndex {
    /// `NodeRepository.captureIntoSmartList` and `SmartListRepository.addTask`: the rule's values in
    /// order (a later one wins), and each label rule's tag, found by its row id.
    public func ruleStamp(_ def: SmartListDef, today: LocalDate = .today()) -> RuleStamp {
        var stamp = RuleStamp()
        for a in applyOnCreateFor(filterJson: def.filterJson, stored: def.applyOnCreateJson) {
            switch a.defId {
            case ApplyOnCreate.label:
                if let id = a.text, let name = labelRows[id], !stamp.labels.contains(name) { stamp.labels.append(name) }
            case BuiltIns.priority: stamp.priority = a.text
            // Kotlin writes an empty login as a bare `@`, which the next read takes into the title.
            case BuiltIns.assignee: stamp.assignee = a.text.flatMap { $0.isEmpty ? nil : $0 }
            case BuiltIns.due: stamp.due = DueSpec(.allDay(today))
            case BuiltIns.deadline: stamp.deadline = today
            default: break
            }
        }
        return stamp
    }
}

/// The flipped rule for the "done" half of a view, or nil when the rule has no `done(false)` or asks
/// for in-progress tasks (finishing clears that flag, so the half cannot exist).
public func completedVariant(_ f: Filter) -> Filter? {
    func asksForStarted(_ f: Filter) -> Bool {
        switch f {
        case let .inProgress(v): return v
        case let .all(fs), let .anyOf(fs): return fs.contains(where: asksForStarted)
        default: return false
        }
    }
    func hasOpenClause(_ f: Filter) -> Bool {
        switch f {
        case let .done(v): return !v
        case let .all(fs), let .anyOf(fs): return fs.contains(where: hasOpenClause)
        case let .not(x): return hasOpenClause(x)
        default: return false
        }
    }
    guard hasOpenClause(f), !asksForStarted(f) else { return nil }
    func flip(_ f: Filter) -> Filter {
        switch f {
        case let .done(v): return .done(!v)
        case let .all(fs): return .all(fs.map(flip))
        case let .anyOf(fs): return .anyOf(fs.map(flip))
        case let .not(x): return .not(flip(x))
        default: return f
        }
    }
    return flip(f)
}
