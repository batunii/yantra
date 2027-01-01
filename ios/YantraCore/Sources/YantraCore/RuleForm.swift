import Foundation

/// A rule as the builder shows it: a few fixed choices and a list of plain lines — `RuleForm.kt`.
///
/// A `Filter` is a tree, and a tree is the right thing to compile and the wrong thing to hand somebody
/// on a phone. So the builder edits this instead — "Due · before · Friday" is one `RuleLine` — and
/// `init(reading:)` and `filter(_:)` are the whole of the translation.
///
/// The translation is where a rule can be damaged, so the one property everything here is held to is:
/// **reading a rule and writing it straight back never changes what it matches**, whoever wrote it and
/// however old it is. Whatever cannot be shown as a line is kept as `.raw` holding the original clause,
/// never dropped.
public struct RuleForm: Equatable, Sendable {

    public enum Show: String, CaseIterable, Sendable {
        case open = "Open"
        /// The tasks you have said you are in the middle of.
        case started = "Started"
        case all = "All"
        case done = "Completed"
        public var label: String { rawValue }
    }

    /// How a rule's lines combine. A `.group` inside it combines the other way.
    public enum Match: CaseIterable, Sendable {
        case all, any
        var other: Match { self == .all ? .any : .all }
    }

    public var show: Show
    /// Workspaces the rule is confined to. Empty is everywhere, not nowhere.
    public var workspaces: Set<String>
    public var match: Match
    public var lines: [RuleLine]
    /// The everywhere-name the stored rule gave each workspace it named, by id. Kept so that a
    /// workspace this device does not have is written back still findable, not reduced to an id.
    public var slugs: [String: String]

    public init(show: Show = .open, workspaces: Set<String> = [], match: Match = .all, lines: [RuleLine] = [],
                slugs: [String: String] = [:]) {
        self.show = show; self.workspaces = workspaces; self.match = match; self.lines = lines; self.slugs = slugs
    }

    /// What a rule's answer is frozen against, for the fallbacks older builds read.
    public struct Saving: Sendable {
        public var now: Date
        public var zone: TimeZone
        /// Who is signed in, for "assigned to me" on a build that cannot ask.
        public var me: String?
        /// Each open workspace's `owner/name`, by its id here.
        public var slugs: [String: String]
        public init(now: Date = Date(), zone: TimeZone = .current, me: String? = nil, slugs: [String: String] = [:]) {
            self.now = now; self.zone = zone; self.me = me; self.slugs = slugs
        }
    }

    public func filter(_ saving: Saving = Saving()) -> Filter {
        var parts: [Filter] = [.type(NodeType.task)]
        switch show {
        case .open: parts.append(.done(false))
        case .done: parts.append(.done(true))
        // No done(false) beside it: finishing a task clears in-progress in the same write, so
        // "started" already means "not finished".
        case .started: parts.append(.inProgress(true))
        case .all: break
        }
        let clauses = lines.compactMap { $0.filter(match, saving) }
        // One line is the same rule either way round, and is written the plain way.
        if match == .any, clauses.count > 1 { parts.append(.anyOf(clauses)) } else { parts += clauses }
        // No clause at all for "everywhere": the absence is what makes the rule portable, and naming
        // every repository would stop covering one added afterwards.
        //
        // Both names, always: the id for this device and builds that know nothing else, the slug for
        // everyone.
        let places = workspaces.sorted { $0.utf16.lexicographicallyPrecedes($1.utf16) }.map { id -> Filter in
            .inWorkspace(id, slug: (saving.slugs[id] ?? slugs[id]).flatMap { KText.isBlank($0) ? nil : $0 })
        }
        if places.count == 1 { parts += places } else if !places.isEmpty { parts.append(.anyOf(places)) }
        return .all(parts)
    }

    /// The order a new rule's tasks come in when nobody has chosen one: by the first date the rule asks
    /// about, since a view about dates is read in date order; otherwise most recent first.
    public var defaultSort: [SortSpec] {
        for case let .date(d) in lines where d.op != .noDate { return [SortSpec(by: .propDate, defId: d.defId)] }
        return [SortSpec(by: .created, desc: true)]
    }

    public static let defaultPriorities = ["High", "Medium", "Low"]

    /// Reads a stored rule. `priorities` is the workspace's own order, most pressing first: it is what
    /// makes `High or Medium` read back as "at least Medium".
    public init(reading filter: Filter, priorities: [String] = defaultPriorities) {
        self.init(show: .all)
        let reader = Reader(priorities: priorities.isEmpty ? Self.defaultPriorities : priorities)
        let parts: [Filter]
        if case let .all(fs) = filter { parts = fs } else { parts = [filter] }
        var doneSaid = false
        var rest: [Filter] = []
        func name(_ f: Filter) {
            guard case let .inWorkspace(w, slug) = f else { return }
            workspaces.insert(w)
            if let slug { slugs[w] = slug }
        }
        for f in parts {
            switch f {
            // Every smart list is tasks only; the builder never offers to change that.
            case .type(NodeType.task): continue
            // Said twice over, a clause is one that must hold as well: "open" and "done" together match
            // nothing, and so do two workspaces. There is one Show and one Look in, so the second is kept
            // as it is. (Android keeps the last Show and joins the workspaces, which widens the rule.)
            // Of Shows the first is the form's and of workspaces the last, as they are written, so a
            // second save changes nothing more.
            case let .done(v):
                if !doneSaid { show = v ? .done : .open; doneSaid = true } else if v != (show == .done) { rest.append(f) }
            case _ where Self.isPlaces(f):
                if f != parts.last(where: Self.isPlaces) { rest.append(f) }
                else if case let .anyOf(fs) = f { fs.forEach(name) } else { name(f) }
            default: rest.append(f)
            }
        }
        // "Started" with nothing said about done is the Show of that name, which is written exactly so.
        // Beside an explicit open-or-done it is a line, and stays one — reading it as Show would drop
        // the other half on the next save.
        if !doneSaid, let at = rest.firstIndex(of: .inProgress(true)) { rest.remove(at: at); show = .started }

        // "Any of these" is a rule whose whole remainder is one OR that is not itself a single line —
        // Today is the shipped example: due today or earlier, OR deadline likewise.
        if rest.count == 1, case let .anyOf(fs) = rest[0], fs.count > 1, reader.line(rest[0]) == nil {
            match = .any
            lines = fs.map { reader.part($0, .any) }
        } else {
            lines = rest.map { reader.part($0, .all) }
        }
    }

    private static func isWorkspace(_ f: Filter) -> Bool { if case .inWorkspace = f { return true }; return false }
    /// One workspace, or any of several: what Look in says.
    private static func isPlaces(_ f: Filter) -> Bool {
        if case let .anyOf(fs) = f { return !fs.isEmpty && fs.allSatisfy(isWorkspace) }
        return isWorkspace(f)
    }

    /// The smart list's file. Its order and the list it is fenced to (`scopeRootId`) have no control in
    /// the builder, so an edit keeps them — `SmartListRepository.defFor`.
    public func definition(replacing old: SmartListDef?, nodeId: String, homeParentId: String?, saving: Saving) -> SmartListDef {
        let filter = filter(saving)
        let apply = deriveApplyOnCreate(filter)
        return SmartListDef(nodeId: nodeId, scopeRootId: old?.scopeRootId, filterJson: FilterJSON.encode(filter),
                            sortJson: old?.sortJson ?? FilterJSON.encode(defaultSort), homeParentId: homeParentId,
                            applyOnCreateJson: apply.isEmpty ? nil : FilterJSON.encode(apply))
    }
}

public enum DateOp: String, CaseIterable, Sendable {
    case before = "before"
    case onOrBefore = "on or before"
    case on = "on"
    case onOrAfter = "on or after"
    case after = "after"
    case between = "between"
    /// A named stretch — this week, the next 7 days. See `DaySpan`.
    case within = "in"
    /// Its day has gone by. The same clause as "before today", under the name people look for; whether
    /// the task is still open is the rule's Show, as it is for every other line.
    case overdue = "overdue"
    case hasDate = "has a date"
    case noDate = "has no date"

    public var label: String { rawValue }

    /// How many days this needs choosing: none, one, or the two ends of `between`.
    public var days: Int {
        switch self {
        case .before, .onOrBefore, .on, .onOrAfter, .after: return 1
        case .between: return 2
        default: return 0
        }
    }
}

/// A stretch of days with a name, both ends included.
public enum DaySpan: String, CaseIterable, Sendable {
    case thisWeek = "this week", nextWeek = "next week", lastWeek = "last week"
    case thisMonth = "this month", nextMonth = "next month"
    case next7 = "the next 7 days", next30 = "the next 30 days", last7 = "the last 7 days", last30 = "the last 30 days"

    public var label: String { rawValue }
    public var from: DayRef {
        switch self {
        case .thisWeek: return DayRef(rel: .weekStart)
        case .nextWeek: return DayRef(rel: .weekStart, n: 1)
        case .lastWeek: return DayRef(rel: .weekStart, n: -1)
        case .thisMonth: return DayRef(rel: .monthStart)
        case .nextMonth: return DayRef(rel: .monthStart, n: 1)
        case .next7, .next30: return .today
        case .last7: return .days(-7)
        case .last30: return .days(-30)
        }
    }
    public var to: DayRef {
        switch self {
        case .thisWeek: return DayRef(rel: .weekEnd)
        case .nextWeek: return DayRef(rel: .weekEnd, n: 1)
        case .lastWeek: return DayRef(rel: .weekEnd, n: -1)
        case .thisMonth: return DayRef(rel: .monthEnd)
        case .nextMonth: return DayRef(rel: .monthEnd, n: 1)
        case .next7: return .days(7)
        case .next30: return .days(30)
        case .last7, .last30: return .today
        }
    }
}

public enum PriorityOp: String, CaseIterable, Sendable {
    case isOne = "is"
    /// Anything but these — including a task with no priority at all, which is what "not High" means.
    case isNot = "is not"
    case atLeast = "at least"
    case none = "none"
    case any = "any"
    public var label: String { rawValue }
}

public enum Who: String, CaseIterable, Sendable {
    case me = "me", person = "", nobody = "nobody", anybody = "anybody"
    /// Assigned, and not to me — what has been handed to somebody.
    case someoneElse = "someone else"
    public var label: String { rawValue }
}

public enum LabelPick: String, CaseIterable, Sendable {
    case any = "any of", all = "all of", none = "none of"
    public var label: String { rawValue }
}

public enum SubtaskOp: String, CaseIterable, Sendable {
    case has = "has subtasks", hasNone = "has no subtasks", isOne = "is a subtask", isNotOne = "is not a subtask"
    public var label: String { rawValue }
}

public enum TimeOp: String, CaseIterable, Sendable {
    case some = "any", none = "none", atLeast = "at least", lessThan = "less than"
    public var label: String { rawValue }
}

public extension DayRef {
    static let today = DayRef(rel: .day)
    static func days(_ n: Int) -> DayRef { DayRef(rel: .day, n: n) }
    /// 1 is Monday.
    static func weekday(_ n: Int) -> DayRef { DayRef(rel: .weekday, n: n) }
    static func on(_ day: LocalDate) -> DayRef { DayRef(date: day.description) }
}

/// A date condition. `day`, `until` and `span` are read only by the operators that need them.
public struct RuleDate: Equatable, Sendable {
    public var defId: String
    public var op: DateOp
    public var day: DayRef
    /// The far end of `between`.
    public var until: DayRef
    public var span: DaySpan
    public init(_ defId: String, _ op: DateOp, _ day: DayRef = .today, until: DayRef = .today, span: DaySpan = .thisWeek) {
        self.defId = defId; self.op = op; self.day = day; self.until = until; self.span = span
    }
}

/// One condition, as one line.
public indirect enum RuleLine: Equatable, Sendable {
    case date(RuleDate)
    case priority(PriorityOp, [String] = [])
    /// `not` only means anything for `.me` and `.person`; the others are their own opposites.
    case assignee(Who, name: String = "", not: Bool = false)
    case labels(LabelPick, [String] = [])
    /// Any of, or none of — never all of: a task is on one list, so "all of these lists" could only ever
    /// be empty.
    case lists(LabelPick, [String] = [])
    case title(String = "", not: Bool = false)
    case subtasks(SubtaskOp)
    case time(TimeOp, minutes: Int = 30)
    /// Started or not, as a line — for "started, or due today". Show covers the plain case.
    case started(Bool = true)
    /// Lines that combine the opposite way to the level they sit in. One deep; deeper is `raw`.
    case group([RuleLine])
    /// A clause with no editor here — written by hand, by an older builder, or by a newer build. Shown,
    /// removable, and otherwise written back exactly as it was read.
    case raw(Filter)

    /// Nil while the line says nothing yet (no labels chosen, an empty group).
    public func filter(_ level: RuleForm.Match, _ saving: RuleForm.Saving) -> Filter? {
        switch self {
        case let .date(d):
            func at(_ op: Op, _ day: DayRef) -> Filter { .onDay(d.defId, op, day, now: saving.now, zone: saving.zone) }
            func span(_ from: DayRef, _ to: DayRef) -> Filter { .all([at(.gte, from), at(.lte, to)]) }
            switch d.op {
            case .before: return at(.lt, d.day)
            case .onOrBefore: return at(.lte, d.day)
            case .onOrAfter: return at(.gte, d.day)
            case .after: return at(.gt, d.day)
            case .on: return span(d.day, d.day)
            case .between: return span(d.day, d.until)
            case .within: return span(d.span.from, d.span.to)
            case .overdue: return at(.lt, .today)
            case .hasDate: return .prop(defId: d.defId, op: .isSet)
            case .noDate: return .prop(defId: d.defId, op: .notSet)
            }
        case let .priority(op, levels):
            let each = levels.map { Filter.prop(defId: BuiltIns.priority, op: .eq, text: $0) }
            let any: Filter? = each.isEmpty ? nil : each.count == 1 ? each[0] : .anyOf(each)
            switch op {
            case .isOne, .atLeast: return any
            case .isNot: return any.map { .not($0) }
            case .none: return .prop(defId: BuiltIns.priority, op: .notSet)
            case .any: return .prop(defId: BuiltIns.priority, op: .isSet)
            }
        case let .assignee(who, name, not):
            func maybeNot(_ f: Filter) -> Filter { not ? .not(f) : f }
            switch who {
            case .me: return maybeNot(.assignedToMe(saving.me))
            case .person:
                let login = RuleLine.login(name)
                return login.isEmpty ? nil : maybeNot(.prop(defId: BuiltIns.assignee, op: .eq, text: login))
            case .nobody: return .prop(defId: BuiltIns.assignee, op: .notSet)
            case .anybody: return .prop(defId: BuiltIns.assignee, op: .isSet)
            // neq, which is "has a value, and it is a different one" — exactly someone else.
            case .someoneElse: return .assignedToMe(saving.me, .neq)
            }
        case let .labels(pick, ids):
            if ids.isEmpty { return nil }
            let has = ids.map { Filter.hasLabel($0) }
            switch pick {
            // Wrapped even for one label, as it always was, so the builder in an older build still
            // recognises the line as its own.
            case .any: return .anyOf(has)
            case .all: return .all(has)
            // One label left out is written the way it always has been, bare.
            case .none: return .not(has.count == 1 ? has[0] : .anyOf(has))
            }
        case let .lists(pick, ids):
            if ids.isEmpty { return nil }
            let inside: Filter = ids.count == 1 ? .inList(ids[0]) : .anyOf(ids.map { .inList($0) })
            return pick == .none ? .not(inside) : inside
        case let .title(text, not):
            let words = KText.trim(text)
            return words.isEmpty ? nil : .title(words, not: not)
        case let .subtasks(op):
            switch op {
            case .has: return .hasSubtasks(true)
            case .hasNone: return .hasSubtasks(false)
            case .isOne: return .isSubtask(true)
            case .isNotOne: return .isSubtask(false)
            }
        case let .time(op, minutes):
            switch op {
            case .some: return .timeSpent(.gt, minutes: 0)
            case .none: return .timeSpent(.eq, minutes: 0)
            case .atLeast: return .timeSpent(.gte, minutes: minutes)
            case .lessThan: return .timeSpent(.lt, minutes: minutes)
            }
        case let .started(v): return .inProgress(v)
        case let .group(lines):
            let inner = lines.compactMap { $0.filter(level.other, saving) }
            if inner.count <= 1 { return inner.first }
            return level == .all ? .anyOf(inner) : .all(inner)
        case let .raw(f): return f
        }
    }

    /// A name as typed, without its `@`.
    static func login(_ name: String) -> String {
        String(String.UnicodeScalarView(KText.trim(name).unicodeScalars.drop { $0 == "@" }))
    }
}

public extension Filter {
    /// A date compared against a day that moves, with the fallback an older build needs. Today is
    /// written in the words older builds already have (`DateRel`), and theirs moves too; any other day
    /// is saved beside the instant it is now.
    static func onDay(_ defId: String, _ op: Op, _ day: DayRef, now: Date = Date(), zone: TimeZone = .current) -> Filter {
        if day == .today { return .prop(defId: defId, op: op, dateRel: startsDay(op) ? .todayStart : .todayEnd) }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = zone
        let today = LocalDate.of(now, calendar)
        let resolved = day.resolve(today) ?? today
        func start(_ d: LocalDate) -> Int64 { TaskOrdering.millis(d.startOfDay(calendar)) }
        return .prop(defId: defId, op: op, date: startsDay(op) ? start(resolved) : start(LocalDate(epochDay: resolved.epochDay + 1)) - 1, day: day)
    }

    /// "Assigned to me" — or, with `neq`, to somebody who is not me. `login` is who that was when the
    /// rule was saved, kept for builds that cannot ask: an empty string when nobody is signed in, never
    /// nil, which an older build falls over on.
    static func assignedToMe(_ login: String?, _ op: Op = .eq) -> Filter {
        .prop(defId: BuiltIns.assignee, op: op, text: login ?? "", me: true)
    }

    /// Whether `op` measures from the first instant of a day (the others, from its last).
    static func startsDay(_ op: Op) -> Bool { op == .lt || op == .gte || op == .eq || op == .neq }

    /// Whether any part of the rule was written by a build newer than this one.
    var hasUnknown: Bool {
        switch self {
        case .unknown: return true
        case let .all(fs), let .anyOf(fs): return fs.contains { $0.hasUnknown }
        case let .not(f): return f.hasUnknown
        default: return false
        }
    }
}

// MARK: - the words

/// What a line needs to be said in words: the names behind the ids it holds.
public struct RuleNames {
    public var label: (String) -> String?
    public var list: (String) -> String?
    public init(label: @escaping (String) -> String? = { _ in nil }, list: @escaping (String) -> String? = { _ in nil }) {
        self.label = label; self.list = list
    }
}

public extension RuleLine {
    /// A line as the words it is read as, in order: what it is about, how, and what against. A part with
    /// nothing to say is left out, never left blank.
    func words(_ names: RuleNames = RuleNames()) -> [String] {
        let said: [String]
        switch self {
        case let .date(d):
            let against: String
            switch d.op {
            case .between: against = "\(dayWords(d.day)) and \(dayWords(d.until))"
            case .within: against = d.span.label
            default: against = d.op.days == 1 ? dayWords(d.day) : ""
            }
            said = [dateFieldName(d.defId), d.op.label, against]
        case let .priority(op, levels):
            let against: String
            switch op {
            case .atLeast: against = levels.last ?? ""
            case .isOne, .isNot: against = levels.isEmpty ? "…" : levels.joined(separator: ", ")
            default: against = ""
            }
            said = ["Priority", op.label, against]
        case let .assignee(who, name, not):
            said = ["Assignee", not ? "is not" : "is", who == .person ? (KText.isBlank(name) ? "…" : name) : who.label]
        case let .labels(pick, ids):
            // A label that has since been deleted says so rather than vanishing from a rule that still
            // names it. One name per tag, whichever workspace's row was remembered.
            let named = distinct(ids.map { names.label($0) ?? "a deleted label" })
            said = ["Label", pick.label, named.isEmpty ? "…" : named.joined(separator: ", ")]
        case let .lists(pick, ids):
            let named = ids.map { names.list($0) ?? "a deleted list" }
            said = ["List", pick == .none ? "is none of" : ids.count > 1 ? "is any of" : "is",
                    named.isEmpty ? "…" : named.joined(separator: ", ")]
        case let .title(text, not): said = ["Title", not ? "doesn't contain" : "contains", KText.isBlank(text) ? "…" : text]
        case let .subtasks(op):
            said = ["Subtasks", op.label.hasSuffix(" subtasks") ? String(op.label.dropLast(" subtasks".count)) : op.label]
        case let .time(op, minutes):
            said = ["Time spent", op.label, op == .atLeast || op == .lessThan ? Durations.short(minutes) : ""]
        case let .started(v): said = ["Status", v ? "is" : "is not", "started"]
        case let .group(lines): said = lines.map { $0.words(names).joined(separator: " ") }
        case let .raw(f): said = rawWords(f)
        }
        return said.filter { !$0.isEmpty }
    }
}

/// Each once, in order.
func distinct(_ words: [String]) -> [String] {
    var seen = Set<String>()
    return words.filter { seen.insert($0).inserted }
}

public func dateFieldName(_ defId: String) -> String {
    switch defId {
    case BuiltIns.due: return "Due"
    case BuiltIns.deadline: return "Deadline"
    default: return "Date"
    }
}

private let englishDays = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"]
private let englishMonths = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

/// "20 Dec 2026", in English as the rest of a rule is, and always with the year.
private func absolute(_ d: LocalDate) -> String { "\(d.day) \(englishMonths[d.month - 1]) \(d.year)" }

/// A `DayRef` as somebody would say it: "tomorrow", "Friday", "the end of next week", "20 Dec 2026".
public func dayWords(_ day: DayRef) -> String {
    if let iso = day.date { return LocalDate(iso).map(absolute) ?? iso }
    let n = day.n
    func nth(_ unit: String) -> String {
        switch n {
        case 0: return "this \(unit)"
        case 1: return "next \(unit)"
        case -1: return "last \(unit)"
        default: return n > 0 ? "the \(unit) \(n) \(unit)s on" : "the \(unit) \(-n) \(unit)s back"
        }
    }
    switch day.rel {
    case nil: return "a day"
    case .day?:
        switch n {
        case 0: return "today"
        case 1: return "tomorrow"
        case -1: return "yesterday"
        default: return n > 0 ? "in \(n) days" : "\(-n) days ago"
        }
    case .weekday?: return (1...7).contains(n) ? englishDays[n - 1] : "a day"
    case .weekStart?: return "the start of \(nth("week"))"
    case .weekEnd?: return "the end of \(nth("week"))"
    case .monthStart?: return "the start of \(nth("month"))"
    case .monthEnd?: return "the end of \(nth("month"))"
    }
}

/// A clause with no editor, said as plainly as it can be.
private func rawWords(_ f: Filter) -> [String] {
    switch f {
    case let .prop(defId, op, text, number, date, bool, dateRel, day, me):
        let field: String
        switch defId {
        case BuiltIns.priority: field = "Priority"
        case BuiltIns.assignee: field = "Assignee"
        case BuiltIns.due, BuiltIns.deadline: field = dateFieldName(defId)
        default: field = "A property"
        }
        let how: String
        switch op {
        case .eq: how = "is exactly"
        // Not "is not": this one leaves out tasks that have no value at all.
        case .neq: how = "is set, and not"
        case .lt: how = "is under"
        case .lte: how = "is at most"
        case .gt: how = "is over"
        case .gte: how = "is at least"
        case .isSet: how = "is set"
        case .notSet: how = "is not set"
        }
        let against: String
        if me { against = "me" }
        else if let day { against = dayWords(day) }
        else if dateRel != nil { against = "today" }
        else if let text { against = text }
        else if let number {
            let whole = number.truncatingRemainder(dividingBy: 1) == 0
            against = whole ? String(Int64(exactly: number) ?? (number < 0 ? .min : .max)) : KotlinJSON.javaDouble(number)
        }
        else if let date { against = absolute(LocalDate.of(Date(timeIntervalSince1970: Double(date) / 1000))) }
        else if let bool { against = bool ? "yes" : "no" }
        else { against = "" }
        return [field, how, against]
    case .unknown: return ["A condition", "from a newer Yantra"]
    default: return ["A condition", "written elsewhere"]
    }
}

// MARK: - reading clauses into lines

/// Holds only what reading depends on: the order priorities come in.
private struct Reader {
    let priorities: [String]

    private func isDate(_ defId: String) -> Bool { defId == BuiltIns.due || defId == BuiltIns.deadline }

    /// A clause sitting at a level that combines by `level`: a line, a group of them, or kept raw.
    func part(_ f: Filter, _ level: RuleForm.Match) -> RuleLine {
        if let line = line(f) { return line }
        // A group combines the other way from its level; one deep, and only when every member is itself
        // a line, because a group shown with a piece missing would be a different rule.
        var members: [Filter] = []
        switch (level, f) {
        case let (.all, .anyOf(fs)), let (.any, .all(fs)): members = fs
        default: break
        }
        if members.count > 1 {
            let lines = members.compactMap(line)
            if lines.count == members.count { return .group(lines) }
        }
        return .raw(f)
    }

    /// `f` as a single line, or nil when it is not one.
    func line(_ f: Filter) -> RuleLine? {
        func labels(_ fs: [Filter]) -> [String]? {
            let ids = fs.compactMap { f -> String? in if case let .hasLabel(id) = f { return id }; return nil }
            return !fs.isEmpty && ids.count == fs.count ? ids : nil
        }
        func lists(_ fs: [Filter]) -> [String]? {
            let ids = fs.compactMap { f -> String? in if case let .inList(id) = f { return id }; return nil }
            return !fs.isEmpty && ids.count == fs.count ? ids : nil
        }
        switch f {
        case .prop: return prop(f)
        case let .hasLabel(id): return .labels(.any, [id])
        case let .inList(id): return .lists(.any, [id])
        case let .inProgress(v): return .started(v)
        // Only as the line would write it: one with spaces round it, or with no words, is kept as it is.
        case let .title(words, not): return !words.isEmpty && KText.trim(words) == words ? .title(words, not: not) : nil
        case let .hasSubtasks(v): return .subtasks(v ? .has : .hasNone)
        case let .isSubtask(v): return .subtasks(v ? .isOne : .isNotOne)
        case let .timeSpent(op, minutes):
            switch op {
            case .gt where minutes == 0: return .time(.some)
            case .eq where minutes == 0: return .time(.none)
            case .gte: return .time(.atLeast, minutes: minutes)
            case .lt: return .time(.lessThan, minutes: minutes)
            default: return nil
            }
        case let .anyOf(fs):
            if let ids = labels(fs) { return .labels(.any, ids) }
            if let ids = lists(fs) { return .lists(.any, ids) }
            guard let levels = levels(fs) else { return nil }
            // The top of the scale down to some level is "at least" that level.
            let top = priorities.prefix(levels.count).map(LabelCanon.key)
            let isTop = levels.count > 1 && levels.count <= priorities.count && levels.map(LabelCanon.key) == top
            return .priority(isTop ? .atLeast : .isOne, levels)
        case let .all(fs):
            if let ids = labels(fs) { return .labels(.all, ids) }
            return between(fs)
        case let .not(x):
            switch line(x) {
            case let .labels(.any, ids)?: return .labels(.none, ids)
            case let .lists(.any, ids)?: return .lists(.none, ids)
            case let .priority(op, levels)? where op == .isOne || op == .atLeast: return .priority(.isNot, levels)
            case let .assignee(who, name, false)? where who == .me || who == .person: return .assignee(who, name: name, not: true)
            default: return nil
            }
        default: return nil
        }
    }

    private func levels(_ fs: [Filter]) -> [String]? {
        if fs.isEmpty { return nil }
        var out: [String] = []
        for f in fs {
            guard case let .prop(defId, .eq, text?, _, _, _, _, _, _) = f, defId == BuiltIns.priority else { return nil }
            out.append(text)
        }
        return out
    }

    private func prop(_ f: Filter) -> RuleLine? {
        guard case let .prop(defId, op, text, _, _, _, _, _, me) = f else { return nil }
        switch defId {
        case BuiltIns.due, BuiltIns.deadline:
            if op == .isSet { return .date(RuleDate(defId, .hasDate)) }
            if op == .notSet { return .date(RuleDate(defId, .noDate)) }
            guard let day = day(of: f) else { return nil }
            switch op {
            case .lt: return .date(day == .today ? RuleDate(defId, .overdue) : RuleDate(defId, .before, day))
            case .lte: return .date(RuleDate(defId, .onOrBefore, day))
            case .gte: return .date(RuleDate(defId, .onOrAfter, day))
            case .gt: return .date(RuleDate(defId, .after, day))
            default: return nil
            }
        case BuiltIns.priority:
            if op == .eq, let text { return .priority(.isOne, [text]) }
            return op == .isSet ? .priority(.any) : op == .notSet ? .priority(.none) : nil
        case BuiltIns.assignee:
            if op == .eq, me { return .assignee(.me) }
            if op == .neq, me { return .assignee(.someoneElse) }
            // A name the line would write differently, or not at all, is kept as it is. An empty one is what
            // an older build leaves of "assigned to me" saved while signed out: dropped, the list would
            // show everybody's tasks.
            if op == .eq, let text { return !text.isEmpty && RuleLine.login(text) == text ? .assignee(.person, name: text) : nil }
            return op == .isSet ? .assignee(.anybody) : op == .notSet ? .assignee(.nobody) : nil
        default: return nil
        }
    }

    /// The day a date clause is about: the moving day when it has one, or "today" for the older
    /// today-relative clauses, which chose their end of the day by name. A bare instant has none.
    private func day(of f: Filter) -> DayRef? {
        guard case let .prop(_, op, _, _, _, _, dateRel, day, _) = f else { return nil }
        if let day { return day }
        // `today_start` with `<=`, say, is not a whole-day comparison and has no line.
        guard let dateRel, Filter.startsDay(op) == (dateRel == .todayStart) else { return nil }
        return .today
    }

    /// `from <= date <= to` as one line: a named stretch, a single day, or the two ends.
    private func between(_ fs: [Filter]) -> RuleLine? {
        guard fs.count == 2, case let .prop(defId, .gte, _, _, _, _, _, _, _) = fs[0],
              case let .prop(other, .lte, _, _, _, _, _, _, _) = fs[1], defId == other, isDate(defId),
              let from = day(of: fs[0]), let to = day(of: fs[1]) else { return nil }
        if let span = DaySpan.allCases.first(where: { $0.from == from && $0.to == to }) {
            return .date(RuleDate(defId, .within, span: span))
        }
        return .date(from == to ? RuleDate(defId, .on, from) : RuleDate(defId, .between, from, until: to))
    }
}
