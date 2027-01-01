import Foundation

/// What the quick-capture grammar understood — `Captured` on Android. Spans are in the original
/// string's UTF-16 coordinates so a field can tint tokens in place without moving the caret.
public struct Captured: Equatable {
    public enum Kind: String { case date, time, label, priority, list, assignee, link }
    public struct Span: Equatable { public let range: NSRange; public let kind: Kind }
    public struct Time: Equatable { public let hour: Int, minute: Int }

    public var title: String
    public var date: LocalDate? = nil
    public var time: Time? = nil
    public var labels: [String] = []
    public var priority: String? = nil
    public var assignee: String? = nil
    public var list: String? = nil
    public var listIsNew: Bool = false
    public var spans: [Span] = []

    public var hasAnything: Bool {
        date != nil || time != nil || !labels.isEmpty || priority != nil || list != nil || assignee != nil || spans.contains { $0.kind == .link }
    }

    /// The due instant: all-day when no time was written, else the exact local time, with a reminder
    /// at that time — a typed time is the same promise as "On time" in the Due sheet
    /// (`NodeRepository.applyCaptured`).
    public func due() -> DueSpec? {
        guard let d = date else { return nil }
        if let t = time {
            var c = DateComponents(); c.year = d.year; c.month = d.month; c.day = d.day; c.hour = t.hour; c.minute = t.minute
            if let at = LocalDate.iso().date(from: c) { return DueSpec(.at(at), reminders: [0]) }
        }
        return DueSpec(.allDay(d))
    }
}

/// The quick-capture grammar — a port of `CaptureParse.kt`, regex for regex. Deterministic, no model.
/// Two invariants: nothing is consumed silently, and if stripping everything would leave a blank
/// title, nothing is stripped.
public enum CaptureParse {
    static let priorities = ["High", "Medium", "Low"]
    public static let listMark: Character = "~"

    static func re(_ p: String, _ opts: NSRegularExpression.Options = []) -> NSRegularExpression { try! NSRegularExpression(pattern: p, options: opts) }
    static let label = re(#"(?<=^|\s)#([\p{L}\p{N}_-]{1,40})"#)
    static let priorityRe = re(#"(?<=^|\s)!([\p{L}]{1,10})"#, .caseInsensitive)
    static let timeRe = re(#"(?<=^|\s)(\d{1,2})(?::(\d{2}))?\s?(am|pm)(?=$|\s)|(?<=^|\s)(\d{1,2}):(\d{2})(?=$|\s)"#, .caseInsensitive)
    static let isoDate = re(#"(?<=^|\s)(\d{4})-(\d{2})-(\d{2})(?=$|\s)"#)
    static let numericDate = re(#"(?<=^|\s)(\d{1,2})[/.](\d{1,2})(?:[/.](\d{2,4}))?(?=$|\s)"#)
    static let dayMonth = re(#"(?<=^|\s)(\d{1,2})(?:st|nd|rd|th)?\s+([a-z]{3,9})(?=$|\s)"#, .caseInsensitive)
    static let monthDay = re(#"(?<=^|\s)([a-z]{3,9})\s+(\d{1,2})(?:st|nd|rd|th)?(?=$|\s)"#, .caseInsensitive)
    static let nextWeekday = re(#"(?<=^|\s)next\s+([a-z]{3,9})(?=$|\s)"#, .caseInsensitive)
    static let weekday = re(#"(?<=^|\s)([a-z]{3,9})(?=$|\s)"#, .caseInsensitive)
    static let assigneeRe = re(#"(?<=^|\s)@([A-Za-z0-9][A-Za-z0-9-]{0,38})(?=$|\s)"#)
    static let linkDraft = re(#"\[\[([^\[\]|\n]+)]]"#)
    static let months = ["january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"]
    static let weekdays = ["monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday"]

    public static func linkNames(_ input: String) -> [String] {
        let ns = input as NSString
        var out: [String] = []
        for m in linkDraft.matches(in: input, range: NSRange(location: 0, length: ns.length)) {
            let n = ns.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
            if !n.isEmpty, !out.contains(n) { out.append(n) }
        }
        return out
    }

    public static func parse(_ input: String, today: LocalDate = .today(), now: Captured.Time? = nil, lists: [String] = [], people: [String] = [],
                             links: [String: String] = [:]) -> Captured {
        let ns = input as NSString
        let all = NSRange(location: 0, length: ns.length)
        var spans: [Captured.Span] = []
        var rewrites: [Int: String] = [:]   // by range.location
        var date: LocalDate? = nil, time: Captured.Time? = nil, priority: String? = nil, assignee: String? = nil
        var labels: [String] = []

        for m in linkDraft.matches(in: input, range: all) {
            let name = ns.substring(with: m.range(at: 1)).trimmingCharacters(in: .whitespaces)
            guard let id = links[name.lowercased()] else { continue }
            spans.append(.init(range: m.range, kind: .link))
            rewrites[m.range.location] = Links.encode(label: name, targetId: id)
        }
        for m in assigneeRe.matches(in: input, range: all) where assignee == nil {
            let typed = ns.substring(with: m.range(at: 1))
            guard let login = people.first(where: { $0.caseInsensitiveCompare(typed) == .orderedSame }) else { continue }
            assignee = login
            spans.append(.init(range: m.range, kind: .assignee))
        }
        var list: String? = nil, listIsNew = false
        if let (name, at) = matchKnownList(input, lists) { list = name; spans.append(.init(range: at, kind: .list)) }
        for m in label.matches(in: input, range: all) { labels.append(ns.substring(with: m.range(at: 1))); spans.append(.init(range: m.range, kind: .label)) }
        for m in priorityRe.matches(in: input, range: all) {
            let w = ns.substring(with: m.range(at: 1))
            if let p = priorities.first(where: { $0.caseInsensitiveCompare(w) == .orderedSame }) ?? shorthandPriority(w) {
                priority = p; spans.append(.init(range: m.range, kind: .priority)); break
            }
        }
        for m in timeRe.matches(in: input, range: all) {
            if let t = parseTime(m, ns) { time = t; spans.append(.init(range: m.range, kind: .time)); break }
        }
        if let (d, r) = findDate(input, today: today, taken: spans.map(\.range)) { date = d; spans.append(.init(range: r, kind: .date)) }
        if date == nil, let t = time {
            let cur = now ?? { let c = Calendar.current.dateComponents([.hour, .minute], from: Date()); return Captured.Time(hour: c.hour!, minute: c.minute!) }()
            date = (t.hour, t.minute) > (cur.hour, cur.minute) ? today : today.adding(days: 1)
        }
        if list == nil, let (name, at) = newListAt(input, claimed: spans.map(\.range)) { list = name; listIsNew = true; spans.append(.init(range: at, kind: .list)) }

        let title = strip(input, spans, rewrites)
        if title.trimmingCharacters(in: .whitespaces).isEmpty { return Captured(title: input.trimmingCharacters(in: .whitespaces)) }
        return Captured(title: title, date: date, time: time, labels: labels, priority: priority, assignee: assignee, list: list, listIsNew: listIsNew,
                        spans: spans.sorted { $0.range.location < $1.range.location })
    }

    // MARK: lists

    static func normalise(_ s: String) -> String { String(s.lowercased().filter { !$0.isWhitespace }) }

    static func matchKnownList(_ input: String, _ lists: [String]) -> (String, NSRange)? {
        let known = lists.filter { !$0.trimmingCharacters(in: .whitespaces).isEmpty }.map { ($0, normalise($0)) }.sorted { $0.1.count > $1.1.count }
        if known.isEmpty { return nil }
        let chars = Array(input.utf16)
        var result: (String, NSRange)? = nil
        eachMark(chars) { mark, from in
            for (name, norm) in known {
                if let end = matchFrom(chars, from, Array(norm.utf16)) {
                    let closed = end < chars.count && chars[end] == listMark.utf16.first!
                    result = (name, NSRange(location: mark, length: (closed ? end : end - 1) - mark + 1)); return true
                }
            }
            return false
        }
        return result
    }

    static func isWS(_ u: UInt16) -> Bool { u == 0x20 || u == 0x09 || u == 0x0A || u == 0x0D }

    static func matchFrom(_ input: [UInt16], _ from: Int, _ norm: [UInt16]) -> Int? {
        var p = from, k = 0
        while p < input.count, k < norm.count {
            let ch = input[p]
            if isWS(ch) { p += 1; continue }
            let lower = String(utf16CodeUnits: [ch], count: 1).lowercased().utf16.first ?? ch
            if lower != norm[k] { return nil }
            p += 1; k += 1
        }
        if k != norm.count { return nil }
        return p == input.count || isWS(input[p]) || input[p] == listMark.utf16.first! ? p : nil
    }

    static func newListAt(_ input: String, claimed: [NSRange]) -> (String, NSRange)? {
        let chars = Array(input.utf16)
        var result: (String, NSRange)? = nil
        eachMark(chars) { mark, from in
            var end = chars.count
            for r in claimed where r.location >= from && r.location < end { end = r.location }
            var close: Int? = nil
            if let c = chars[from..<end].firstIndex(of: listMark.utf16.first!) { close = c }
            let stop = close ?? end
            var nameUnits = Array(chars[from..<stop])
            while let last = nameUnits.last, isWS(last) { nameUnits.removeLast() }
            let name = String(utf16CodeUnits: nameUnits, count: nameUnits.count)
            guard let first = name.first, first.isLetter else { return false }
            let last = close ?? (from + nameUnits.count - 1)
            result = (name, NSRange(location: mark, length: last - mark + 1)); return true
        }
        return result
    }

    /// Calls `body(mark, from)` for each `~` at line start or after whitespace; stops when body returns true.
    static func eachMark(_ chars: [UInt16], _ body: (Int, Int) -> Bool) {
        var at = 0
        let tilde = listMark.utf16.first!
        while at < chars.count {
            guard let mark = chars[at...].firstIndex(of: tilde) else { return }
            at = mark + 1
            if mark > 0, !isWS(chars[mark - 1]) { continue }
            var from = mark + 1
            while from < chars.count, isWS(chars[from]) { from += 1 }
            if from < chars.count, body(mark, from) { return }
        }
    }

    /// An `@` being typed, and the login so far — the assignee's answer to `listDraft`.
    ///
    /// Only at the caret, and only while the word is still being written: an `@` earlier in the line
    /// that already names somebody is a finished assignment, not a question. Returns the range of
    /// `@name` so a pick can replace the whole thing.
    public static func assigneeDraft(_ input: String, caret: Int) -> (NSRange, String)? {
        let ns = input as NSString
        let at = max(0, min(caret, ns.length))
        guard at > 0 else { return nil }
        let chars = Array(ns.substring(to: at).utf16)
        guard let mark = chars.lastIndex(of: UInt16(UInt8(ascii: "@"))) else { return nil }
        // Only where a word can start, or `email me@work` would offer a picker mid-address.
        if mark > 0, !isWS(chars[mark - 1]) { return nil }
        let typed = Array(chars[(mark + 1)...])
        // A space ends it: the login is one word, and by then the parser has already decided.
        if typed.contains(where: { isWS($0) }) { return nil }
        return (NSRange(location: mark, length: at - mark), String(utf16CodeUnits: typed, count: typed.count))
    }

    public static func listDraft(_ input: String) -> (NSRange, String)? {
        let chars = Array(input.utf16); let tilde = listMark.utf16.first!
        var found: (NSRange, String)? = nil
        var at = 0
        while at < chars.count {
            guard let mark = chars[at...].firstIndex(of: tilde) else { return found }
            at = mark + 1
            if mark > 0, !isWS(chars[mark - 1]) { continue }
            let rest = Array(chars[(mark + 1)...])
            if rest.contains(tilde) { found = nil }
            else {
                var trimmed = rest; while let f = trimmed.first, isWS(f) { trimmed.removeFirst() }
                found = (NSRange(location: mark, length: chars.count - mark), String(utf16CodeUnits: trimmed, count: trimmed.count))
            }
        }
        return found
    }

    public static func listSuggestions(_ draft: String, _ lists: [String]) -> [String] {
        let d = normalise(draft)
        if d.isEmpty { return lists }
        let starts = lists.filter { normalise($0).hasPrefix(d) }
        return starts + lists.filter { normalise($0).contains(d) && !starts.contains($0) }
    }

    // MARK: tokens

    static func shorthandPriority(_ w: String) -> String? {
        switch w.lowercased() { case "h", "hi", "urgent": return "High"; case "m", "med": return "Medium"; case "l", "lo": return "Low"; default: return nil }
    }

    static func group(_ m: NSTextCheckingResult, _ i: Int, _ ns: NSString) -> String {
        let r = m.range(at: i); return r.location == NSNotFound ? "" : ns.substring(with: r)
    }

    static func parseTime(_ m: NSTextCheckingResult, _ ns: NSString) -> Captured.Time? {
        let ampm = group(m, 3, ns)
        if !ampm.isEmpty {
            guard let raw = Int(group(m, 1, ns)), (1...12).contains(raw) else { return nil }
            let minute = Int(group(m, 2, ns)) ?? 0
            guard minute < 60 else { return nil }
            let hour = ampm.lowercased() == "am" ? (raw == 12 ? 0 : raw) : (raw == 12 ? 12 : raw + 12)
            return Captured.Time(hour: hour, minute: minute)
        }
        guard let h = Int(group(m, 4, ns)), let mi = Int(group(m, 5, ns)), h < 24, mi < 60 else { return nil }
        return Captured.Time(hour: h, minute: mi)
    }

    static func findDate(_ input: String, today: LocalDate, taken: [NSRange]) -> (LocalDate, NSRange)? {
        let ns = input as NSString
        let all = NSRange(location: 0, length: ns.length)
        func free(_ r: NSRange) -> Bool { !taken.contains { NSIntersectionRange($0, r).length > 0 || ($0.length == 0 && false) } }
        func first(_ re: NSRegularExpression, _ read: (NSTextCheckingResult) -> LocalDate?) -> (LocalDate, NSRange)? {
            for m in re.matches(in: input, range: all) where free(m.range) { if let d = read(m) { return (d, m.range) } }
            return nil
        }
        func make(_ y: Int, _ mo: Int, _ d: Int) -> LocalDate? { LocalDate(String(format: "%04d-%02d-%02d", y, mo, d)) }
        if let r = first(isoDate, { m in make(Int(group(m, 1, ns))!, Int(group(m, 2, ns))!, Int(group(m, 3, ns))!) }) { return r }
        if let r = first(numericDate, { m in
            let yTxt = group(m, 3, ns); let year = Int(yTxt).map { $0 < 100 ? 2000 + $0 : $0 }
            guard let d = make(year ?? today.year, Int(group(m, 2, ns))!, Int(group(m, 1, ns))!) else { return nil }
            return year == nil && d < today ? make(d.year + 1, d.month, d.day) ?? d : d
        }) { return r }
        if let r = first(dayMonth, { m in
            guard let mo = monthOf(group(m, 2, ns)), let d = make(today.year, mo, Int(group(m, 1, ns))!) else { return nil }
            return d < today ? make(d.year + 1, d.month, d.day) ?? d : d
        }) { return r }
        if let r = first(monthDay, { m in
            guard let mo = monthOf(group(m, 1, ns)), let d = make(today.year, mo, Int(group(m, 2, ns))!) else { return nil }
            return d < today ? make(d.year + 1, d.month, d.day) ?? d : d
        }) { return r }
        if let r = first(nextWeekday, { m in weekdayOf(group(m, 1, ns)).map { nextOccurrence(today, $0).adding(days: 7) } }) { return r }
        if let r = first(weekday, { m in
            switch group(m, 1, ns).lowercased() {
            case "today", "tonight": return today
            case "tomorrow", "tmrw": return today.adding(days: 1)
            case let w: return weekdayOf(w).map { nextOccurrence(today, $0) }
            }
        }) { return r }
        return nil
    }

    static func monthOf(_ word: String) -> Int? {
        let w = word.lowercased()
        return months.firstIndex { $0 == w || (w.count >= 3 && $0.hasPrefix(w)) }.map { $0 + 1 }
    }
    /// 1 = Monday … 7 = Sunday, as java.time numbers them.
    static func weekdayOf(_ word: String) -> Int? {
        let w = word.lowercased()
        return weekdays.firstIndex { $0 == w || (w.count >= 3 && $0.hasPrefix(w)) }.map { $0 + 1 }
    }
    static func nextOccurrence(_ today: LocalDate, _ day: Int) -> LocalDate {
        var d = today.adding(days: 1)
        while isoWeekday(d) != day { d = d.adding(days: 1) }
        return d
    }
    static func isoWeekday(_ d: LocalDate) -> Int {
        let wd = Calendar(identifier: .gregorian).component(.weekday, from: d.startOfDay())   // 1 = Sunday
        return wd == 1 ? 7 : wd - 1
    }

    static func strip(_ input: String, _ spans: [Captured.Span], _ rewrites: [Int: String]) -> String {
        if spans.isEmpty { return input.trimmingCharacters(in: .whitespaces) }
        let ns = NSMutableString(string: input)
        for s in spans.sorted { $0.range.location > $1.range.location } { ns.replaceCharacters(in: s.range, with: rewrites[s.range.location] ?? "") }
        return (ns as String).replacingOccurrences(of: #"\s+"#, with: " ", options: .regularExpression).trimmingCharacters(in: .whitespaces)
    }
}

// MARK: - a `#` being typed

/// A tag written in a task's row. A row saves as it is typed, so there is no submit to read the line
/// on: the label becomes real when the word is finished, by a chip or by the space typed after it,
/// and the word leaves the title as the label lands on the task. Tasks only — a heading or a bullet
/// has nowhere to put a label. All positions are UTF-16 units, as the fields count them.
extension CaptureParse {
    private static let labelWord = re(#"\A[\p{L}\p{N}_-]{1,40}\z"#)

    /// The `#…` under the caret, and what has been typed of its name.
    public static func labelDraft(_ input: String, caret: Int) -> (NSRange, String)? {
        let units = Array(input.utf16)
        let at = max(0, min(caret, units.count))
        guard at > 0, let mark = units[..<at].lastIndex(of: UInt16(UInt8(ascii: "#"))) else { return nil }
        if mark > 0, !isSpace(units[mark - 1]) { return nil }
        let word = units[(mark + 1)..<at]
        if word.contains(where: isSpace) { return nil }
        let typed = String(decoding: word, as: UTF16.self)
        if !typed.isEmpty, labelWord.firstMatch(in: typed, range: NSRange(location: 0, length: typed.utf16.count)) == nil { return nil }
        return (NSRange(location: mark, length: at - mark), typed)
    }

    /// Whether a keystroke just finished a label: `before` held a draft under its caret and `after`
    /// is the same text with one space or newline typed there. A caret moved next to an old `#word`,
    /// a paste or a deletion is not a decision.
    public static func labelClosedBy(before: String, beforeCaret: Int, after: String, afterCaret: Int) -> (NSRange, String)? {
        guard let (span, name) = labelDraft(before, caret: beforeCaret), !name.isEmpty else { return nil }
        let was = Array(before.utf16), now = Array(after.utf16)
        guard now.count == was.count + 1, afterCaret == beforeCaret + 1, beforeCaret <= was.count,
              isSpace(now[beforeCaret]),
              now[..<beforeCaret].elementsEqual(was[..<beforeCaret]),
              now[(beforeCaret + 1)...].elementsEqual(was[beforeCaret...])
        else { return nil }
        return (span, name)
    }

    /// The labels finished by a change that inserted several characters at once, each with where its
    /// `#` is in `after`. Empty when there are none.
    ///
    /// iOS only, with no Kotlin twin: Compose reports every keystroke, but a SwiftUI field hands
    /// over the keystrokes that arrive close together as one change (a quick typist, or XCUITest's
    /// `typeText`, which is how this was found on the simulator), so `labelClosedBy`'s
    /// one-character rule never saw the space after `#pets` in `Call the vet #pets !High`. The
    /// keyboard does the same on purpose: a QuickType suggestion or a swiped word arrives with its
    /// space in one change. Each inserted character is put through that rule in order.
    ///
    /// Words that were pasted or dictated are not typed tags: `fix #123 and #124 before release`
    /// pasted into a task must keep its words, as it does on Android. SwiftUI does not say which an
    /// insertion was, so:
    /// - `inBurst`, the change came straight after another (`ClosedLabelWords.inBurst`): keys that
    ///   were batched, and every label they finish counts;
    /// - otherwise only the keyboard completing the word being written: the `#` was there already,
    ///   one label is finished, and its space is the last thing inserted.
    public static func labelsClosedByInsertion(before: String, after: String, inBurst: Bool) -> [(name: String, near: Int)] {
        let a = Array(before.utf16), b = Array(after.utf16)
        guard b.count >= a.count + 2 else { return [] }
        let change = TextChange(a, b)
        guard change.head + change.tail == a.count else { return [] }
        let end = b.count - change.tail
        let rest = Array(b[end...])
        func text(_ upTo: Int) -> String {
            let units: [UInt16] = Array(b[..<upTo]) + rest
            return String(decoding: units, as: UTF16.self)
        }
        func closed(at: Int) -> (name: String, near: Int)? {
            labelClosedBy(before: text(at), beforeCaret: at, after: text(at + 1), afterCaret: at + 1).map { ($0.1, $0.0.location) }
        }
        if inBurst { return (change.head..<end).compactMap(closed(at:)) }
        // A `#` that was there before means the insertion finished that one word and no other.
        guard let word = closed(at: end - 1), word.near < change.head else { return [] }
        return [word]
    }

    /// Where the caret is after an edit, for a field that cannot say (SwiftUI's `TextField` before
    /// iOS 18): just past what changed, in UTF-16 units. Where a repeated character leaves a
    /// choice, one typed space is read as early as it can be, since it closes the word before it,
    /// and anything else as late.
    public static func caretAfter(before: String, after: String) -> Int {
        let a = Array(before.utf16), b = Array(after.utf16)
        let shorter = min(a.count, b.count)
        var head = 0
        while head < shorter, a[head] == b[head] { head += 1 }
        func tail(_ limit: Int) -> Int {
            var n = 0
            while n < limit, a[a.count - 1 - n] == b[b.count - 1 - n] { n += 1 }
            return n
        }
        let late = b.count - tail(shorter - head)
        if b.count == a.count + 1, late > 0, isSpace(b[late - 1]) { return b.count - tail(shorter) }
        return late
    }

    /// `text` without the token at `span` and the one space it was riding on, and where the caret goes.
    public static func withoutToken(_ text: String, _ span: NSRange) -> (String, Int) {
        var units = Array(text.utf16)
        var from = span.location, to = NSMaxRange(span)
        let space = UInt16(0x20)
        if from > 0, units[from - 1] == space { from -= 1 }
        else if to < units.count, units[to] == space { to += 1 }
        units.removeSubrange(from..<to)
        return (String(decoding: units, as: UTF16.self), from)
    }

    /// The tags worth offering for a partial name, best first, or all of them when nothing is typed.
    public static func labelSuggestions(_ draft: String, _ labels: [String]) -> [String] {
        let d = KText.lowercase(draft)
        if d.isEmpty { return labels }
        let starts = labels.filter { KText.starts(KText.lowercase($0), d) }
        return starts + labels.filter { label in
            KText.contains(KText.lowercase(label), d) && !starts.contains { KText.same($0, label) }
        }
    }

    /// The strip under a row (`LabelSuggestions.kt`): the tags offered, and the typed word as a new
    /// one when it is not the name of any. With neither and nothing typed it says
    /// "Type a label, then space to add it".
    public static func rowLabelStrip(_ draft: String, _ labels: [String]) -> (offered: [String], new: String?) {
        let offered = labelSuggestions(draft, labels)
        let exact = offered.contains { KText.sameIgnoringCase($0, draft) }
        return (offered, !KText.isBlank(draft) && !exact ? draft : nil)
    }

    /// The strip over the capture bar (`ListSuggestions.kt`): empty when nothing is left to offer.
    public static func captureLabelMatches(_ draft: String, _ labels: [String]) -> [String] {
        let found = labelSuggestions(draft, labels)
        return found.count == 1 && KText.sameIgnoringCase(found[0], draft) ? [] : found
    }

    /// What a chip picked in the capture bar makes of the line: the token replaced by `written` and
    /// a space, the caret after it.
    public static func settle(_ text: String, _ span: NSRange, _ written: String) -> (String, Int) {
        var units = Array(text.utf16)
        units.replaceSubrange(span.location..<NSMaxRange(span), with: "\(written) ".utf16)
        return (String(decoding: units, as: UTF16.self), span.location + written.utf16.count + 1)
    }

    /// `Char.isWhitespace`; half a surrogate pair is not one.
    private static func isSpace(_ u: UInt16) -> Bool { Unicode.Scalar(u).map(KText.isWhitespace) ?? false }
}
