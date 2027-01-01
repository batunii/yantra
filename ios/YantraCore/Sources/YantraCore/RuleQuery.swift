import Foundation

/// Reading typed rule words back into sets — the other half of `ruleWords`, for "Type instead"
/// (`RuleQuery.kt`).
///
/// The language is the one the readout under the chips already shows, so a person learns it by watching
/// and never has to. It is the quick-add words plus three joiners:
///
///     #bug ~Yantra @me !high,medium       the capture words, as in quick add
///     due:week deadline:<=fri overdue     dates
///     is:open is:started has:subtasks     the rest, named
///     space = and · comma = any of · - = not · OR between sets · ( ) around a set or an or-chip
///
/// Whatever reads here writes back the same through `ruleWords`. A clause with no words of its own
/// (written by hand, by a newer build) shows as `{…}` and is carried through by the text it shows
/// (`QueryContext.raws`); it cannot be typed from nothing.
public struct QueryContext {
    /// A tag as typed, without `#`, to the id it names — or nil for no such label.
    public var label: (String) -> String?
    /// A list as typed, without `~` (spaces removed), to its id — or nil.
    public var list: (String) -> String?
    /// A priority as typed to the workspace's own spelling of it — or nil for no such level.
    public var priority: (String) -> String?
    /// `{…}` texts already in the rule, to the clause each stands for.
    public var raws: [String: RuleLine]
    /// Whether more than one list or label (`~` or `#`) goes by what was typed. Two workspaces each have an
    /// Inbox, and taking the first would point the rule at somebody else's.
    public var shared: (_ mark: String, _ typed: String) -> Bool = { _, _ in false }
    public init(label: @escaping (String) -> String?, list: @escaping (String) -> String?,
                priority: @escaping (String) -> String?, raws: [String: RuleLine] = [:]) {
        self.label = label; self.list = list; self.priority = priority; self.raws = raws
    }

    /// The same made from what the workspace has: ids with their names, and the priorities in order.
    public init(labels: [(id: String, name: String)], lists: [(id: String, name: String)], priorities: [String],
                sets: [[RuleLine]] = [], names: RuleNames = RuleNames()) {
        func sameTag(_ a: String, _ b: String) -> Bool { KText.same(LabelCanon.key(a), LabelCanon.key(b)) }
        var raws: [String: RuleLine] = [:]
        for case let .raw(f) in sets.joined() { raws["{" + RuleLine.raw(f).words(names).joined(separator: " ") + "}"] = .raw(f) }
        self.init(label: { typed in labels.first { sameTag(typedName($0.name), typed) }?.id },
                  list: { typed in lists.first { KText.sameIgnoringCase(typedName($0.name), typed) }?.id },
                  priority: { typed in priorities.first { sameTag($0, typed) } }, raws: raws)
        shared = { mark, typed in
            mark == "~" ? lists.filter { KText.sameIgnoringCase(typedName($0.name), typed) }.count > 1
                : mark == "#" && labels.filter { sameTag(typedName($0.name), typed) }.count > 1
        }
    }
}

public enum QueryResult: Equatable, Sendable {
    case read(RuleForm.Show, [[RuleLine]])
    /// Where it went wrong, in words to show under the field. Nothing is changed.
    case wrong(String)
}

public func readRule(_ text: String, _ context: QueryContext) -> QueryResult {
    do {
        var parser = Parser(words: try tokens(text), context: context)
        return try parser.rule()
    } catch let e as Wrong {
        return .wrong(e.why)
    } catch {
        return .wrong("That can't be read as a rule.")
    }
}

private struct Wrong: Error { let why: String; init(_ why: String) { self.why = why } }

/// Words, with brackets split off, a "quoted title" kept whole and a `{…}` kept whole.
private func tokens(_ text: String) throws -> [String] {
    let v = Array(text.unicodeScalars)
    var out: [String] = [], word = String.UnicodeScalarView()
    func flush() { if !word.isEmpty { out.append(String(word)); word = String.UnicodeScalarView() } }
    var i = 0
    while i < v.count {
        let c = v[i]
        if KText.isWhitespace(c) { flush() }
        else if c == "(" || c == ")" { flush(); out.append(String(c)) }
        else if c == "\"" || c == "{" {
            let closing: Unicode.Scalar = c == "{" ? "}" : "\""
            guard let end = v[(i + 1)...].firstIndex(of: closing) else {
                throw Wrong(c == "{" ? "A { is opened and never closed." : "A quote is opened and never closed.")
            }
            word.append(contentsOf: v[i...end]); i = end
        }
        else { word.append(c) }
        i += 1
    }
    flush()
    return out
}

private struct Parser {
    let words: [String]
    let context: QueryContext
    var at = 0
    var show: RuleForm.Show?

    init(words: [String], context: QueryContext) { self.words = words; self.context = context }

    /// A set's piece while reading: a chip, or a bracket not yet known to be a whole set or an or-chip.
    enum Item { case chip(RuleLine), bracket([RuleLine]), ors([RuleLine]) }

    mutating func rule() throws -> QueryResult {
        var sets: [[Item]] = [], set: [Item] = []
        while at < words.count {
            let w = words[at]; at += 1
            if isOr(w) {
                if set.isEmpty { throw Wrong("OR needs something on each side.") }
                sets.append(set); set = []
            } else if w == "(" {
                set.append(try group())
            } else if w == ")" {
                throw Wrong("A ) has no ( to close.")
            // The status said before anything else is the whole rule's.
            } else if show == nil, sets.isEmpty, set.isEmpty, let status = status(w) {
                show = status
            } else {
                set.append(.chip(try term(w)))
            }
        }
        if set.isEmpty, !sets.isEmpty { throw Wrong("OR needs something on each side.") }
        sets.append(set)
        let read = try sets.map { items -> [RuleLine] in
            // A set written as one bracket — `(overdue -#someday) OR …` — is that set.
            if items.count == 1, case let .bracket(lines) = items[0] { return lines }
            return try items.map {
                switch $0 {
                case let .chip(line): return line
                case let .ors(lines): return .group(lines)
                case .bracket: throw Wrong("Brackets inside a set are for \"this OR that\".")
                }
            }
        }
        return .read(show ?? .all, read.map(joinLabels))
    }

    /// `#bug #ui` is one chip, "#bug and #ui", and `-#a -#b` is one, "Not #a, #b" — the way the chips
    /// write them — so typed words come back as the chips they were, not one chip per tag.
    private func joinLabels(_ set: [RuleLine]) -> [RuleLine] {
        func merge(_ lines: [RuleLine], _ pick: LabelPick, _ ids: (RuleLine) -> [String]?) -> [RuleLine] {
            let alike = lines.indices.filter { ids(lines[$0]) != nil }
            guard alike.count > 1 else { return lines }
            let joined = RuleLine.labels(pick, distinct(alike.flatMap { ids(lines[$0]) ?? [] }))
            return lines.indices.compactMap { i in i == alike[0] ? joined : alike.contains(i) ? nil : lines[i] }
        }
        let all = merge(set, .all) { line in
            switch line {
            case let .labels(.any, ids) where ids.count == 1: return ids
            case let .labels(.all, ids): return ids
            default: return nil
            }
        }
        return merge(all, .none) { if case let .labels(.none, ids) = $0 { return ids }; return nil }
    }

    /// After a `(`: either a set's chips (no OR), or single chips joined by OR.
    private mutating func group() throws -> Item {
        var arms: [[RuleLine]] = [], arm: [RuleLine] = []
        while true {
            guard at < words.count else { throw Wrong("A ( is never closed.") }
            let w = words[at]; at += 1
            if w == ")" { break }
            if w == "(" { throw Wrong("Brackets go one deep.") }
            if isOr(w) {
                if arm.isEmpty { throw Wrong("OR needs something on each side.") }
                arms.append(arm); arm = []
            } else {
                arm.append(try term(w))
            }
        }
        if arm.isEmpty { throw Wrong(arms.isEmpty ? "Empty brackets." : "OR needs something on each side.") }
        arms.append(arm)
        if arms.count == 1 { return .bracket(arms[0]) }
        if arms.contains(where: { $0.count != 1 }) { throw Wrong("Inside brackets, each side of OR is one condition.") }
        return .ors(arms.map { $0[0] })
    }

    private func isOr(_ w: String) -> Bool { KText.lowercase(w) == "or" }

    private func status(_ w: String) -> RuleForm.Show? {
        switch KText.lowercase(w) {
        case "is:open": return .open
        case "is:started": return .started
        case "is:done": return .done
        case "is:all", "is:any": return .all
        default: return nil
        }
    }

    /// The names after a `#`, `~` or `!`, each found by `find`.
    private func names(_ w: String, _ mark: String, _ find: (String) -> String?, missing: (String) -> String) throws -> [String] {
        func bare(_ s: Substring) -> String {
            let t = KText.trim(String(s))
            return mark != "!" && t.hasPrefix(mark) ? String(t.dropFirst()) : t
        }
        return try w.dropFirst().split(separator: ",", omittingEmptySubsequences: true).map(bare).filter { !$0.isEmpty }.map {
            if context.shared(mark, $0) {
                throw Wrong("More than one \(mark == "~" ? "list" : "label") is called \(mark)\($0). Choose it from the chips.")
            }
            guard let id = find($0) else { throw Wrong(missing($0)) }
            return id
        }
    }

    private func term(_ raw: String) throws -> RuleLine {
        if raw.hasPrefix("{"), raw.hasSuffix("}") {
            guard let kept = context.raws[raw] else {
                throw Wrong("\(raw) was made elsewhere and can't be typed. Leave it as it was, or delete it.")
            }
            return kept
        }
        let not = raw.hasPrefix("-") && raw.count > 1
        let w = not ? String(raw.dropFirst()) : raw
        let lower = KText.lowercase(w)
        func plain(_ what: String, _ line: RuleLine) throws -> RuleLine {
            if not { throw Wrong("\"-\" can't go before \(what).") }
            return line
        }
        func after(_ prefix: String) -> String { String(lower.dropFirst(prefix.count)) }

        if w.hasPrefix("\"") {
            let inside = w.unicodeScalars.drop { $0 == "\"" }
            let end = inside.lastIndex { $0 != "\"" }.map { inside.index(after: $0) } ?? inside.startIndex
            return .title(String(String.UnicodeScalarView(inside[..<end])), not: not)
        }
        if w.hasPrefix("#") {
            let ids = try names(w, "#", context.label) { "There is no label called #\($0)." }
            if ids.isEmpty { throw Wrong("# needs a label name after it.") }
            return .labels(not ? .none : .any, ids)
        }
        if w.hasPrefix("~") {
            let ids = try names(w, "~", context.list) { "There is no list called ~\($0)." }
            if ids.isEmpty { throw Wrong("~ needs a list name after it.") }
            return .lists(not ? .none : .any, ids)
        }
        if w.hasPrefix("!") {
            if lower == "!none" { return try plain("!none", .priority(.none)) }
            if lower == "!any" { return try plain("!any", .priority(.any)) }
            let levels = try names(w, "!", context.priority) { "There is no priority called !\($0)." }
            if levels.isEmpty { throw Wrong("! needs a priority after it, like !high.") }
            return .priority(not ? .isNot : .isOne, levels)
        }
        if w.hasPrefix("@") {
            switch lower {
            case "@me": return .assignee(.me, not: not)
            case "@none", "@nobody": return .assignee(not ? .anybody : .nobody)
            case "@any", "@anybody": return .assignee(not ? .nobody : .anybody)
            case "@others": return try plain("@others", .assignee(.someoneElse))
            case "@": throw Wrong("@ needs a name after it.")
            default: return .assignee(.person, name: String(w.dropFirst()), not: not)
            }
        }
        if lower == "overdue" { return try plain("overdue", .date(RuleDate(BuiltIns.due, .overdue))) }
        if lower.hasPrefix("due:") { return try date(BuiltIns.due, after("due:"), not) }
        if lower.hasPrefix("deadline:") { return try date(BuiltIns.deadline, after("deadline:"), not) }
        if lower == "is:started" { return .started(!not) }
        if lower == "has:subtasks" { return .subtasks(not ? .hasNone : .has) }
        if lower == "is:subtask" { return .subtasks(not ? .isNotOne : .isOne) }
        if lower.hasPrefix("focus:") {
            if not { throw Wrong("\"-\" can't go before focus:.") }
            return try focus(after("focus:"))
        }
        if status(w) != nil { throw Wrong("\(w) goes at the very start, before anything else.") }
        throw Wrong("“\(raw)” isn't a word rules know. Try #label, ~list, @person, !priority or due:week.")
    }

    private func date(_ defId: String, _ v: String, _ not: Bool) throws -> RuleLine {
        if not { throw Wrong("\"-\" can't go before a date. Use a different date instead, like due:none.") }
        if v.isEmpty { throw Wrong("\(dateFieldName(defId).lowercased()): needs a day after it, like due:today.") }
        switch v {
        case "overdue": return .date(RuleDate(defId, .overdue))
        case "any": return .date(RuleDate(defId, .hasDate))
        case "none": return .date(RuleDate(defId, .noDate))
        default: break
        }
        if let named = spanWords.first(where: { $0.word == v }) { return .date(RuleDate(defId, .within, span: named.span)) }
        if let dots = v.range(of: "..") {
            return .date(RuleDate(defId, .between, try day(String(v[..<dots.lowerBound])), until: try day(String(v[dots.upperBound...]))))
        }
        for (mark, op) in [("<=", DateOp.onOrBefore), (">=", .onOrAfter), ("<", .before), (">", .after)] where v.hasPrefix(mark) {
            return .date(RuleDate(defId, op, try day(String(v.dropFirst(mark.count)))))
        }
        return .date(RuleDate(defId, .on, try day(v)))
    }

    /// The day words `dayWords` writes, hyphenated, and a few short forms people type.
    private func day(_ v: String) throws -> DayRef {
        let s = KText.lowercase(KText.trim(v))
        switch s {
        case "today": return .today
        case "tomorrow": return .days(1)
        case "yesterday": return .days(-1)
        default: break
        }
        let units: [(String, DayRel)] = [("start-of-%-week", .weekStart), ("end-of-%-week", .weekEnd),
                                         ("start-of-%-month", .monthStart), ("end-of-%-month", .monthEnd)]
        for (shape, rel) in units {
            for (which, n) in [("this", 0), ("next", 1), ("last", -1)] where s == shape.replacingOccurrences(of: "%", with: which) {
                // Android reads no "last month" here, though its chips can say it.
                if n == -1, rel == .monthStart || rel == .monthEnd { continue }
                return DayRef(rel: rel, n: n)
            }
        }
        let parts = s.split(separator: "-", omittingEmptySubsequences: false).map(String.init)
        func count(_ p: String) -> Int? { !p.isEmpty && p.unicodeScalars.allSatisfy(KText.isAsciiDigit) ? Int(p).flatMap { $0 <= Int(Int32.max) ? $0 : nil } : nil }
        func isDays(_ p: String) -> Bool { p == "day" || p == "days" }
        if parts.count == 3, parts[0] == "in", isDays(parts[2]), let n = count(parts[1]) { return .days(n) }
        if parts.count == 3, parts[2] == "ago", isDays(parts[1]), let n = count(parts[0]) { return .days(-n) }
        let week = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]
        if let i = week.firstIndex(where: { s == $0 || s == $0.prefix(3) }) { return .weekday(i + 1) }
        if let day = LocalDate(s) { return .on(day) }
        let months = ["jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"]
        if parts.count == 3, let d = count(parts[0]), (1...31).contains(d), let m = months.firstIndex(of: parts[1]),
           parts[2].count == 4, let y = count(parts[2]), y > 0 {
            // A day past the month's end is its last day, as `java.time` reads this pattern.
            let first = LocalDate(year: y, month: m + 1, day: 1)
            let next = m == 11 ? LocalDate(year: y + 1, month: 1, day: 1) : LocalDate(year: y, month: m + 2, day: 1)
            return .on(LocalDate(year: y, month: m + 1, day: min(d, next.epochDay - first.epochDay)))
        }
        throw Wrong("“\(v)” isn't a day rules know. Try today, friday, in-3-days or 2027-01-15.")
    }

    private func focus(_ v: String) throws -> RuleLine {
        func minutes(_ s: String) throws -> Int {
            let unread = Wrong("“\(s)” isn't a length. Try 30m, 1h or 1h30m.")
            var rest = Substring(s), total = 0, said = false
            for (unit, each) in [("h", 60), ("m", 1)] {
                let digits = rest.prefix { $0.isASCII && $0.isNumber }
                guard !digits.isEmpty, rest.dropFirst(digits.count).hasPrefix(unit) else { continue }
                // Too long to hold is not none at all, which every task has (Android reads it so).
                guard let n = Int32(digits) else { throw unread }
                total += Int(n) * each
                rest = rest.dropFirst(digits.count + 1); said = true
            }
            if !said || !rest.isEmpty || total > Int(Int32.max) { throw unread }
            return total
        }
        if v == ">0" { return .time(.some) }
        if v == "0" { return .time(.none) }
        if v.hasPrefix(">=") { return .time(.atLeast, minutes: try minutes(String(v.dropFirst(2)))) }
        if v.hasPrefix("<") { return .time(.lessThan, minutes: try minutes(String(v.dropFirst()))) }
        throw Wrong("focus: takes >0, 0, >=30m or <1h.")
    }
}

/// What was just typed into the rule, with the curly quotes an iPhone's keyboard puts in place of `"`
/// made straight again, since only a straight one opens a title here. Only in what is new: a title that
/// holds curly quotes of its own keeps them.
public func straightQuotes(_ new: String, was old: String) -> String {
    let a = Array(old), b = Array(new)
    var head = 0
    while head < min(a.count, b.count), a[head] == b[head] { head += 1 }
    var tail = 0
    while tail < min(a.count, b.count) - head, a[a.count - 1 - tail] == b[b.count - 1 - tail] { tail += 1 }
    // In steps with their types written out: as one expression Xcode's compiler gives up on it.
    let end = b.count - tail
    let straight: Character = "\""
    let typed: [Character] = b[head..<end].map { (c: Character) -> Character in
        c == "“" || c == "”" ? straight : c
    }
    var out = String(b[..<head])
    out.append(contentsOf: typed)
    out.append(contentsOf: b[end...])
    return out
}
