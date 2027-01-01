import Foundation

/// A rule as the builder draws it: sets of chips — `RuleSets.kt`. A task shows if it fits **any** set;
/// within a set, **every** chip must match. One set is the plain case, and the only one most people meet.
///
/// This is not a new format. Sets are `RuleForm`'s own shapes read another way:
///
///     one set         match is all, the set's lines are the rule's lines
///     several sets    match is any, each set one `.group` (a group combines the other way)
///
/// so what is written is what `RuleForm.filter` always wrote. "Or" across sets plus "none of" inside a
/// chip says nearly every rule people mean ("overdue and not #someday, or high and due this week")
/// without a tree.
///
/// What does not fit stays whole: a group inside a one-set rule ("due today or started") is one chip
/// that can be read and removed, as `.raw` is. Nothing is flattened into something that matches
/// differently — see `with(sets:)` for the one place that could go wrong.
public extension RuleForm {
    var sets: [[RuleLine]] {
        if lines.isEmpty { return [[]] }
        if match == .all { return [lines] }
        // At the any level a group is an AND of its lines: exactly one set.
        return lines.map { if case let .group(inner) = $0 { return inner }; return [$0] }
    }

    /// `sets` written back into the form. Show, workspaces and their names are the form's own.
    func with(sets: [[RuleLine]]) -> RuleForm {
        var out = self
        let kept = sets.filter { !$0.isEmpty }
        if kept.count <= 1 {
            out.match = .all
            out.lines = kept.first ?? []
            return out
        }
        out.match = .any
        out.lines = kept.map { set in
            // A lone line is its own set. A lone *group* is not: at this level a group would be read as
            // an AND, and this one is an OR. Wrapped, it is a group of one, which is written as the OR
            // it was — so the rule still matches what it matched.
            if set.count == 1, !set[0].isGroup { return set[0] }
            return .group(set)
        }
        return out
    }
}

/// The kinds of chip, in the order a set offers them.
public enum ChipKind: String, CaseIterable, Sendable {
    case when = "When", priority = "Priority", labels = "Labels", list = "List", assigned = "Assigned"
    case title = "Title has…", started = "Started", subtasks = "Subtasks", time = "Time spent"

    public var label: String { rawValue }
    /// Offered on the page as quiet chips; the rest wait behind More.
    public static let common: [ChipKind] = [.when, .priority, .labels, .list, .assigned]
    public static let more: [ChipKind] = [.title, .started, .subtasks, .time]
    /// Kinds whose first choice is already a whole condition, so opening one adds it.
    public static let addedOnOpen: [ChipKind] = [.assigned, .started, .subtasks, .time]

    /// A new line of this kind that says nothing yet, or the sensible first choice where there is no blank.
    public var blank: RuleLine {
        switch self {
        case .when: return .date(RuleDate(BuiltIns.due, .within, span: .thisWeek))
        case .priority: return .priority(.isOne)
        case .labels: return .labels(.any)
        case .list: return .lists(.any)
        case .assigned: return .assignee(.me)
        case .title: return .title()
        case .started: return .started(true)
        case .subtasks: return .subtasks(.has)
        case .time: return .time(.some)
        }
    }
}

/// The few dates a When chip offers in one tap. Anything else is Custom…, the full editor.
public enum WhenPreset: String, CaseIterable, Sendable {
    case overdue = "Overdue", todayOrEarlier = "Today or earlier", today = "Today", tomorrow = "Tomorrow"
    case thisWeek = "This week", next7 = "Next 7 days", nextWeek = "Next week", thisMonth = "This month"
    case hasDate = "Has a date", noDate = "No date"

    public var label: String { rawValue }

    public func date(_ defId: String) -> RuleDate {
        switch self {
        case .overdue: return RuleDate(defId, .overdue)
        case .todayOrEarlier: return RuleDate(defId, .onOrBefore, .today)
        case .today: return RuleDate(defId, .on, .today)
        case .tomorrow: return RuleDate(defId, .on, .days(1))
        case .thisWeek: return RuleDate(defId, .within, span: .thisWeek)
        case .next7: return RuleDate(defId, .within, span: .next7)
        case .nextWeek: return RuleDate(defId, .within, span: .nextWeek)
        case .thisMonth: return RuleDate(defId, .within, span: .thisMonth)
        case .hasDate: return RuleDate(defId, .hasDate)
        case .noDate: return RuleDate(defId, .noDate)
        }
    }

    /// The preset `date` is, or nil when it is a custom one. Fields a preset ignores don't count.
    public static func of(_ date: RuleDate) -> WhenPreset? {
        allCases.first { p in
            let want = p.date(date.defId)
            guard want.op == date.op else { return false }
            switch date.op {
            case .within: return want.span == date.span
            case .between: return false
            default: return date.op.days == 0 || want.day == date.day
            }
        }
    }
}

public extension RuleLine {
    var isGroup: Bool { if case .group = self { return true }; return false }

    /// Whether a line says anything yet: no labels chosen, an empty group and the like do not.
    var saysSomething: Bool { filter(.all, RuleForm.Saving()) != nil }

    var kind: ChipKind? {
        switch self {
        case .date: return .when
        case .priority: return .priority
        case .labels: return .labels
        case .lists: return .list
        case .assignee: return .assigned
        case .title: return .title
        case .started: return .started
        case .subtasks: return .subtasks
        case .time: return .time
        case .group, .raw: return nil
        }
    }

    /// What a chip says: short, and in the words a person would use. "Due this week", "High, Medium",
    /// "Not #someday", "In Yantra, Inbox". The full sentence is `words`; this is the label on a pill.
    func chipWords(_ names: RuleNames = RuleNames()) -> String {
        switch self {
        case let .date(d):
            let field = dateFieldName(d.defId)
            switch d.op {
            case .overdue: return d.defId == BuiltIns.due ? "Overdue" : "\(field) overdue"
            case .hasDate: return "Has a \(field.lowercased())"
            case .noDate: return "No \(field.lowercased())"
            case .within: return "\(field) \(d.span.label)"
            case .on: return "\(field) \(dayWords(d.day))"
            case .onOrBefore: return d.day == .today ? "\(field) today or earlier" : "\(field) by \(dayWords(d.day))"
            case .between: return "\(field) \(dayWords(d.day)) – \(dayWords(d.until))"
            default: return "\(field) \(d.op.label) \(dayWords(d.day))"
            }
        case let .priority(op, levels):
            switch op {
            case .isOne, .atLeast: return levels.isEmpty ? "Priority" : levels.joined(separator: ", ")
            case .isNot: return levels.isEmpty ? "Priority" : "Not " + levels.joined(separator: ", ")
            case .none: return "No priority"
            case .any: return "Has a priority"
            }
        case let .labels(pick, ids):
            let tags = distinct(ids.map { "#" + (names.label($0) ?? "deleted") })
            if tags.isEmpty { return "Labels" }
            switch pick {
            case .none: return "Not " + tags.joined(separator: ", ")
            case .all: return tags.joined(separator: " and ")
            case .any: return tags.joined(separator: ", ")
            }
        case let .lists(pick, ids):
            let named = ids.map { names.list($0) ?? "a deleted list" }
            if named.isEmpty { return "List" }
            return (pick == .none ? "Not in " : "In ") + named.joined(separator: ", ")
        case let .assignee(who, name, not):
            switch who {
            case .me: return not ? "Not assigned to me" : "Assigned to me"
            case .person:
                let login = RuleLine.login(name)
                return (not ? "Not @" : "Assigned to @") + (login.isEmpty ? "…" : login)
            case .nobody: return "Unassigned"
            case .anybody: return "Assigned to anyone"
            case .someoneElse: return "Assigned to someone else"
            }
        case let .title(text, not):
            if KText.isBlank(text) { return "Title has…" }
            return "\(not ? "Title without" : "Title has") “\(KText.trim(text))”"
        case let .started(v): return v ? "Started" : "Not started"
        case let .subtasks(op): return firstLetter(op.label) { $0.uppercased() }
        case let .time(op, minutes):
            switch op {
            case .some: return "Has focus time"
            case .none: return "No focus time"
            case .atLeast: return "Focused \(Durations.short(minutes)) or more"
            case .lessThan: return "Focused under \(Durations.short(minutes))"
            }
        // Inside a one-set rule a group is an OR; said so.
        case let .group(lines): return lines.map { $0.chipWords(names) }.joined(separator: " or ")
        case .raw: return words(names).joined(separator: " ")
        }
    }
}

private func firstLetter(_ s: String, _ change: (Character) -> String) -> String {
    s.first.map { change($0) + s.dropFirst() } ?? s
}

/// What a piece of `ruleWords` is, so the screen can colour it the way quick add colours it.
public enum WordKind: String, Sendable { case status, date, priority, label, list, person, plain, join }

/// One piece of a rule in quick-add words. `labelId` is set for a `.label`.
public struct RuleWord: Equatable, Sendable {
    public var text: String
    public var kind: WordKind
    public var labelId: String?
    public init(_ text: String, _ kind: WordKind, labelId: String? = nil) { self.text = text; self.kind = kind; self.labelId = labelId }
}

/// The rule in the words quick add already knows — `is:open due:week !high,medium #bug`, sets in brackets
/// joined by OR. Shown under the chips so the syntax is learnt by watching; nothing here has to be typed.
public func ruleWords(_ show: RuleForm.Show, _ sets: [[RuleLine]], _ names: RuleNames = RuleNames()) -> [RuleWord] {
    var out: [RuleWord] = []
    switch show {
    case .open: out.append(RuleWord("is:open", .status))
    case .started: out.append(RuleWord("is:started", .status))
    case .done: out.append(RuleWord("is:done", .status))
    case .all: break
    }
    let said = sets.filter { !$0.isEmpty }
    for (i, set) in said.enumerated() {
        if i > 0 { out.append(RuleWord("OR", .join)) }
        let words = set.flatMap { $0.queryWords(names) }
        if said.count > 1, words.count > 1 {
            out.append(RuleWord("(", .join)); out += words; out.append(RuleWord(")", .join))
        } else {
            out += words
        }
    }
    return out
}

/// The words as one line of text, brackets against what they hold: `is:open (overdue -#someday) OR (…)`.
public func ruleText(_ words: [RuleWord]) -> String {
    var out = ""
    for (i, w) in words.enumerated() {
        if i > 0, words[i - 1].text != "(", w.text != ")" { out += " " }
        out += w.text
    }
    return out
}

/// A name as it is typed after `#` or `~`: with no spaces, which end a word.
func typedName(_ name: String) -> String {
    String(String.UnicodeScalarView(name.unicodeScalars.filter { !KText.isWhitespace($0) }))
}

private extension RuleLine {
    func queryWords(_ names: RuleNames) -> [RuleWord] {
        switch self {
        case let .date(d):
            let f = d.defId == BuiltIns.deadline ? "deadline:" : "due:"
            func day(_ ref: DayRef) -> String {
                let words = dayWords(ref)
                return KText.lowercase((words.hasPrefix("the ") ? String(words.dropFirst(4)) : words).replacingOccurrences(of: " ", with: "-"))
            }
            let text: String
            switch d.op {
            case .overdue: text = d.defId == BuiltIns.due ? "overdue" : "\(f)overdue"
            case .hasDate: text = "\(f)any"
            case .noDate: text = "\(f)none"
            case .within: text = f + (spanWords.first { $0.span == d.span }?.word ?? "")
            case .on: text = f + day(d.day)
            case .before: text = f + "<" + day(d.day)
            case .onOrBefore: text = f + "<=" + day(d.day)
            case .after: text = f + ">" + day(d.day)
            case .onOrAfter: text = f + ">=" + day(d.day)
            case .between: text = "\(f)\(day(d.day))..\(day(d.until))"
            }
            return [RuleWord(text, .date)]
        case let .priority(op, levels):
            let named = levels.map(KText.lowercase).joined(separator: ",")
            switch op {
            case .isOne, .atLeast: return [RuleWord("!" + named, .priority)]
            case .isNot: return [RuleWord("-!" + named, .priority)]
            case .none: return [RuleWord("!none", .priority)]
            case .any: return [RuleWord("!any", .priority)]
            }
        case let .labels(pick, ids):
            func tag(_ id: String) -> String { "#" + typedName(names.label(id) ?? "deleted") }
            switch pick {
            case .any: return [RuleWord(ids.map(tag).joined(separator: ","), .label, labelId: ids.first)]
            case .all: return ids.map { RuleWord(tag($0), .label, labelId: $0) }
            case .none: return ids.map { RuleWord("-" + tag($0), .label, labelId: $0) }
            }
        case let .lists(pick, ids):
            let named = ids.map { "~" + typedName(names.list($0) ?? "deleted") }.joined(separator: ",")
            return [RuleWord(pick == .none ? "-" + named : named, .list)]
        case let .assignee(who, name, not):
            let text: String
            switch who {
            case .me: text = not ? "-@me" : "@me"
            case .person: text = (not ? "-@" : "@") + RuleLine.login(name)
            case .nobody: text = "@none"
            case .anybody: text = "@any"
            case .someoneElse: text = "@others"
            }
            return [RuleWord(text, .person)]
        case let .title(text, not):
            let sign = not ? "-" : ""
            return [RuleWord("\(sign)\"\(KText.trim(text))\"", .plain)]
        case let .started(v): return [RuleWord(v ? "is:started" : "-is:started", .status)]
        case let .subtasks(op):
            switch op {
            case .has: return [RuleWord("has:subtasks", .status)]
            case .hasNone: return [RuleWord("-has:subtasks", .status)]
            case .isOne: return [RuleWord("is:subtask", .status)]
            case .isNotOne: return [RuleWord("-is:subtask", .status)]
            }
        case let .time(op, minutes):
            let length = Durations.short(minutes).replacingOccurrences(of: " ", with: "")
            switch op {
            case .some: return [RuleWord("focus:>0", .status)]
            case .none: return [RuleWord("focus:0", .status)]
            case .atLeast: return [RuleWord("focus:>=" + length, .status)]
            case .lessThan: return [RuleWord("focus:<" + length, .status)]
            }
        // Inside one set a group is an OR of its lines.
        case let .group(lines):
            let inner = lines.map { $0.queryWords(names) }.filter { !$0.isEmpty }
            var out = [RuleWord("(", .join)]
            for (i, w) in inner.enumerated() {
                if i > 0 { out.append(RuleWord("OR", .join)) }
                out += w
            }
            return out + [RuleWord(")", .join)]
        case .raw: return [RuleWord("{" + words(names).joined(separator: " ") + "}", .plain)]
        }
    }
}

/// How each named stretch is typed after `due:`. One table, so what is written is what is read.
let spanWords: [(word: String, span: DaySpan)] = [
    ("week", .thisWeek), ("next-week", .nextWeek), ("last-week", .lastWeek), ("month", .thisMonth), ("next-month", .nextMonth),
    ("next7", .next7), ("next30", .next30), ("last7", .last7), ("last30", .last30),
    // Read, never written.
    ("this-week", .thisWeek), ("this-month", .thisMonth),
]

/// The rule in a few words, for the line over a smart list's name — the chips' own words, so what is read
/// there is what is tapped in the builder: "Due this week · High · #bug", or for several sets "Either due
/// today or earlier, or deadline today or earlier". Open is the usual state and goes unsaid; where it
/// looks and where new tasks go are on the rules page, not here.
public func ruleBrief(_ show: RuleForm.Show, _ sets: [[RuleLine]], _ names: RuleNames = RuleNames()) -> String {
    let said = sets.filter { !$0.isEmpty }.map { set in set.map { $0.chipWords(names) }.joined(separator: " · ") }
    var out: [String] = []
    if show == .started || show == .done { out.append(show.label) }
    if said.count == 1 { out.append(said[0]) }
    if said.count > 1 { out.append("Either " + said.map { firstLetter($0) { $0.lowercased() } }.joined(separator: ", or ")) }
    return out.joined(separator: " · ")
}

// MARK: - a rule as this phone reads it

public extension WorkspaceIndex {
    /// The workspace's own scale, most pressing first: it is what "at least Medium" counts down.
    var priorityLevels: [String] {
        let own = properties.first { $0.id == BuiltIns.priority }?.selectConfig.options.map(\.name) ?? []
        return own.isEmpty ? RuleForm.defaultPriorities : own
    }

    /// The names behind a rule's ids. A saved rule may name another workspace's row for a tag shown
    /// once here, so a label is matched by the tag it spells.
    var ruleNames: RuleNames {
        let tags = labelTags
        return RuleNames(label: { id in (tags.first { $0.id == id } ?? tags.first { LabelCanon.sameTag($0.id, id) })?.name },
                         list: { id in nodes[id].map(ruleListName) })
    }

    func ruleListName(_ list: Node) -> String {
        let words = inlinePlain(list.title ?? "")
        return KText.isBlank(words) ? "Untitled" : words
    }

    /// A stored rule, read through this phone's workspaces first: it may name them by another's ids.
    func ruleForm(_ def: SmartListDef) -> RuleForm {
        RuleForm(reading: parseFilter(def.filterJson).inPlaces(places), priorities: priorityLevels)
    }

    /// The line over a smart list's name (`SmartListViewModel.briefOf`).
    func ruleBrief(_ def: SmartListDef) -> String {
        let form = ruleForm(def)
        return YantraCore.ruleBrief(form.show, form.sets, ruleNames)
    }
}
