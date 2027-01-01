import Foundation

/// What a task's row says under its title — `ui/format/RowMeta.kt`. One line, everywhere a task is
/// listed: list pages, smart lists, the Week, widgets, notifications.
///
/// A square **chip** means *this needs you*, and there are three: an overdue date, a date that is
/// today, and "You" on a task assigned to you in a shared workspace. Everything else is coloured
/// words. Plain data in, so no surface can drift from another.

public enum MetaKind: String, Sendable { case chip = "CHIP", text = "TEXT" }
public enum MetaRole: String, Sendable { case date = "DATE", person = "PERSON", list = "LIST", tag = "TAG" }
public enum MetaTone: String, Sendable { case plain = "PLAIN", late = "LATE", today = "TODAY" }

/// One fact on the line. `colour` is a stored ARGB value: the list's for `.list`, the label's for
/// `.tag`. `dot` is the workspace's colour before a list name, nil while only one workspace is open.
public struct MetaPart: Equatable, Sendable {
    public var text: String
    public var role: MetaRole
    public var kind: MetaKind
    public var tone: MetaTone
    public var colour: Int64?
    public var dot: Int64?
    public init(_ text: String, _ role: MetaRole, kind: MetaKind = .text, tone: MetaTone = .plain,
                colour: Int64? = nil, dot: Int64? = nil) {
        self.text = text; self.role = role; self.kind = kind; self.tone = tone; self.colour = colour; self.dot = dot
    }
}

public struct MetaTag: Equatable, Sendable {
    public var id: String, name: String, colour: Int64?
    public init(id: String, name: String, colour: Int64? = nil) { self.id = id; self.name = name; self.colour = colour }
}

/// A task's facts as plain values. Times are seconds since local midnight.
public struct RowMetaTask: Equatable, Sendable {
    public var list: String?
    public var listColour: Int64?
    public var workspaceColour: Int64?
    public var workspaceId: String
    public var due: LocalDate?
    public var dueTime: Int?
    public var deadline: LocalDate?
    /// The assignee's login, undecorated.
    public var assignee: String?
    public var tags: [MetaTag]
    public var done: Bool
    /// The day it was finished. Said only in history.
    public var doneOn: LocalDate?
    public init(list: String? = nil, listColour: Int64? = nil, workspaceColour: Int64? = nil, workspaceId: String = "",
                due: LocalDate? = nil, dueTime: Int? = nil, deadline: LocalDate? = nil, assignee: String? = nil,
                tags: [MetaTag] = [], done: Bool = false, doneOn: LocalDate? = nil) {
        self.list = list; self.listColour = listColour; self.workspaceColour = workspaceColour; self.workspaceId = workspaceId
        self.due = due; self.dueTime = dueTime; self.deadline = deadline; self.assignee = assignee
        self.tags = tags; self.done = done; self.doneOn = doneOn
    }
}

/// Where the row is being read.
public struct RowMetaContext: Sendable {
    public var today: LocalDate
    public var now: Int
    /// The day heading the row sits under (the Week), or the day a view is about (Today). A date-only
    /// due on that day is the heading's to say; one with a time still says its time.
    public var listedUnder: LocalDate?
    /// False on the list's own page.
    public var showList: Bool
    /// False while a clock runs on the task.
    public var showDate: Bool
    /// The hour of a task timed on `listedUnder` leads this line (the Week).
    public var timeOnLine: Bool
    /// False where the view is already about one person.
    public var showPerson: Bool
    /// The reader's login in this task's workspace, for "You".
    public var me: String?
    /// Tags the view already names, by id.
    public var hiddenTagIds: Set<String>
    /// A record, not a to-do list (Stats): the list and the tags, and the day it was finished.
    public var history: Bool
    public var is24: Bool
    public var locale: Locale
    public init(today: LocalDate, now: Int = .max, listedUnder: LocalDate? = nil, showList: Bool = true,
                showDate: Bool = true, timeOnLine: Bool = false, showPerson: Bool = true, me: String? = nil,
                hiddenTagIds: Set<String> = [], history: Bool = false, is24: Bool = Clock.phone24, locale: Locale = .current) {
        self.today = today; self.now = now; self.listedUnder = listedUnder; self.showList = showList
        self.showDate = showDate; self.timeOnLine = timeOnLine; self.showPerson = showPerson; self.me = me
        self.hiddenTagIds = hiddenTagIds; self.history = history; self.is24 = is24; self.locale = locale
    }
}

/// The line's parts in drawing order: chips first, then the list, then the remaining words, then
/// tags — so when the line runs out of room, tags are what give way. A finished task raises no chip.
public func rowMetaParts(_ task: RowMetaTask, _ context: RowMetaContext) -> [MetaPart] {
    let today = context.today
    var chips: [MetaPart] = [], words: [MetaPart] = []
    var hour: MetaPart?
    func time(_ t: Int) -> String { Clock.format(t, is24: context.is24, locale: context.locale) }
    func label(_ day: LocalDate) -> String { Dates.label(day, today, locale: context.locale) }

    if context.showDate && !context.history {
        if let day = task.due {
            let timed = task.dueTime != nil
            let late = day < today || (day == today && task.dueTime.map { $0 < context.now } == true)
            let text: String
            if let t = task.dueTime { text = day == today ? time(t) : "\(label(day)) \(time(t))" }
            else { text = label(day) }
            let hourHere = timed && context.timeOnLine && day == context.listedUnder
            let elsewhere = day != context.listedUnder
            if task.done {
                if elsewhere { words.append(MetaPart(text, .date)) }
                else if hourHere, let t = task.dueTime { hour = MetaPart(time(t), .date) }
            } else if late {
                chips.append(MetaPart(text, .date, kind: .chip, tone: .late))
            } else if day == today {
                if timed || elsewhere { chips.append(MetaPart(text, .date, kind: .chip, tone: .today)) }
            } else if elsewhere {
                words.append(MetaPart(text, .date))
            } else if hourHere, let t = task.dueTime {
                hour = MetaPart(time(t), .date)
            }
        }
        if let day = task.deadline, task.due == nil || day != task.due {
            let text = "by \(label(day))"
            let elsewhere = day != context.listedUnder
            if task.done {
                if elsewhere { words.append(MetaPart(text, .date)) }
            } else if day < today {
                chips.append(MetaPart(text, .date, kind: .chip, tone: .late))
            } else if day == today {
                if elsewhere { chips.append(MetaPart(text, .date, kind: .chip, tone: .today)) }
            } else if elsewhere {
                words.append(MetaPart(text, .date))
            }
        }
    }

    if context.history, let on = task.doneOn {
        words.append(MetaPart("Done \(Dates.short(on, today, locale: context.locale))", .date))
    }

    if context.showPerson, !context.history, let login = task.assignee, !KText.isBlank(login) {
        let mine = context.me.map { KText.sameIgnoringCase($0, login) } ?? false
        let shared = !task.workspaceId.isEmpty
        // Yours, where others could have had it: that needs you. In Personal it says nothing.
        if mine && shared && !task.done { chips.append(MetaPart("You", .person, kind: .chip)) }
        else if !mine { words.append(MetaPart("@\(login)", .person)) }
    }

    var list: [MetaPart] = []
    if context.showList, let name = task.list, !KText.isBlank(name) {
        list = [MetaPart(name, .list, colour: task.listColour, dot: task.workspaceColour)]
    }

    // Written as it is typed and stored, `#bug`: a tag reads as one in plain words and does not lean on
    // its colour alone, which nine colours across a workspace's labels cannot carry.
    let tags = task.tags
        .filter { tag in !context.hiddenTagIds.contains { KText.sameIgnoringCase($0, tag.id) } }
        .map { MetaPart("#" + ($0.name.hasPrefix("#") ? String($0.name.dropFirst()) : $0.name), .tag, colour: $0.colour) }

    return (hour.map { [$0] } ?? []) + chips + list + words + tags
}

/// How many trailing tags to drop so the line fits `available`: none when it all fits, else the
/// fewest that make it fit; `lineWidth` is the width with that many dropped, its "+N" included.
public func tagsToDrop(tagCount: Int, available: Int, lineWidth: (Int) -> Int) -> Int {
    if tagCount > 0 {
        for dropped in 0...tagCount where lineWidth(dropped) <= available { return dropped }
    }
    return tagCount
}

/// The line as plain text: "Today · Errands · #home".
public func rowMetaText(_ parts: [MetaPart]) -> String { parts.map(\.text).joined(separator: " · ") }

// MARK: - the view's part — `ui/components/RowContext.kt`

/// What the reader already knows, so a row can stop saying it.
public struct Expected: Sendable {
    /// The key of the sign-in that stands for a workspace with none of its own.
    public static let account = "\u{0}account"
    /// The viewer's login per workspace id, plus `account`.
    public var logins: [String: String]
    public init(logins: [String: String]) { self.logins = logins }

    /// Who the reader is in the repository this row came from.
    public func me(_ workspaceId: String) -> String? {
        for key in [workspaceId, Self.account] {
            if let login = logins[key], !KText.isBlank(login) { return login }
        }
        return nil
    }
}

/// The grammar of the view a row is read in, and what its reader already knows.
public struct RowContext: Sendable {
    public var grammar: RowGrammar
    public var expected: Expected
    public init(grammar: RowGrammar, expected: Expected) { self.grammar = grammar; self.expected = expected }

    /// The list is said only where the rule leaves it free; a person or a tag the rule pins is not
    /// repeated; a view whose rule speaks to the due date (Today) is listed under today.
    public func metaContext(labelIds: [String], workspaceId: String, timing: Bool,
                            today: LocalDate = .today(), now: Int = RowContext.now()) -> RowMetaContext {
        RowMetaContext(
            today: today,
            now: now,
            listedUnder: grammar.named.contains(.prop(BuiltIns.due)) ? today : nil,
            showList: grammar.subLine.contains(.originList),
            showDate: !timing,
            showPerson: !grammar.pinned.contains(.prop(BuiltIns.assignee)),
            me: expected.me(workspaceId),
            hiddenTagIds: Set(labelIds.filter { id in
                grammar.pinned.contains { field in
                    if case let .label(named) = field { return LabelCanon.sameTag(named, id) }
                    return false
                }
            })
        )
    }

    /// The time of day now, in seconds since midnight.
    public static func now(_ date: Date = Date(), calendar: Calendar = .current) -> Int {
        let c = calendar.dateComponents([.hour, .minute, .second], from: date)
        return c.hour! * 3600 + c.minute! * 60 + c.second!
    }
}

// MARK: - a task's facts, from the index

extension WorkspaceIndex {
    /// Each workspace's dot, by id (`App.workspaceColours`): its own colour or the one its name
    /// seeds, and nothing at all while only one is open.
    public static func workspaceColours(_ open: [(id: String, name: String, color: String?)]) -> [String: Int64] {
        guard open.count >= 2 else { return [:] }
        var out: [String: Int64] = [:]
        for w in open { out[w.id] = LabelPalette.byName(w.color ?? LabelPalette.defaultNameFor(w.name))?.light }
        return out
    }

    /// A row's tags as Android draws them: the line's order, each once, under the name and colour of
    /// the row that speaks for that tag in every open workspace (`LabelCanon.byId`).
    public func rowTags(_ n: Node) -> [MetaTag] {
        guard n.event == nil else { return [] }
        var seen = Set<[UInt16]>()
        return n.labels.compactMap { written in
            let key = LabelCanon.key(written)
            guard !key.isEmpty, seen.insert(Array(key.utf16)).inserted else { return nil }
            return speaker(key).map { MetaTag(id: $0.id, name: $0.name, colour: $0.colour) }
        }
    }

    private func speaker(_ key: String) -> (id: String, name: String, colour: Int64?)? {
        var best: (seeded: Int, stamp: Int64, id: [UInt16], row: (id: String, name: String, colour: Int64?))?
        for place in places {
            let id = WorkspaceWriter.labelId(workspace: place.id, name: key)
            guard let name = labelRows[id], let hue = labelHues[id] else { continue }
            let next = (hue.color == LabelPalette.defaultFor(name) ? 1 : 0, hue.stamp, Array(id.utf16), (id, name, hue.color))
            if let held = best {
                let earlier = next.0 != held.seeded ? next.0 < held.seeded
                    : next.1 != held.stamp ? next.1 < held.stamp
                    : next.2.lexicographicallyPrecedes(held.id)
                if !earlier { continue }
            }
            best = next
        }
        return best?.row
    }

    /// Every tag there is, one name each, the speaking row's (`LabelRepository.all`), in the order
    /// `LabelDao.all` sorts them: by name, folding only ASCII.
    public var labelNames: [String] { labelTags.map(\.name) }

    /// The same with the row id and colour that speak for each.
    public var labelTags: [MetaTag] {
        func folded(_ s: String) -> [UInt8] { s.utf8.map { (65...90).contains($0) ? $0 + 32 : $0 } }
        var seen = Set<[UInt16]>()
        return labelRows.sorted {
            let a = folded($0.value), b = folded($1.value)
            return a != b ? a.lexicographicallyPrecedes(b) : $0.key.utf16.lexicographicallyPrecedes($1.key.utf16)
        }.compactMap { row in
            let key = LabelCanon.key(row.value)
            return seen.insert(Array(key.utf16)).inserted ? speaker(key).map { MetaTag(id: $0.id, name: $0.name, colour: $0.colour) } : nil
        }
    }

    /// The facts of one task (`metaTaskOf`). `list` is where the screen says it lives:
    /// `parentList` on a smart list, `owningList` on the Week, Search and Stats, nil on a page.
    public func rowMetaTask(_ n: Node, list: (name: String, colour: Int64?)? = nil, workspaceColour: Int64? = nil,
                            calendar: Calendar = .current) -> RowMetaTask {
        var due: LocalDate?, dueTime: Int?
        switch n.event == nil ? n.due?.value : nil {
        case let .allDay(day)?: due = day
        case let .at(instant)?: due = LocalDate.of(instant, calendar); dueTime = RowContext.now(instant, calendar: calendar)
        case nil: break
        }
        return RowMetaTask(
            list: list?.name, listColour: list?.colour, workspaceColour: workspaceColour, workspaceId: n.workspaceId,
            due: due, dueTime: dueTime, deadline: n.event == nil ? n.deadline : nil,
            assignee: n.event == nil ? n.assignee : nil, tags: rowTags(n), done: n.done, doneOn: n.doneAt)
    }

    /// A smart list's origin: the page the task is written on (`SmartListViewModel.origins`).
    public func parentList(of n: Node) -> (name: String, colour: Int64?)? {
        guard let parent = n.parentId.flatMap({ nodes[$0] }) else { return nil }
        let name = Links.plain(parent.title ?? "")
        return KText.isBlank(name) ? nil : (name, LabelPalette.byName(parent.color)?.light)
    }

    /// The list a task belongs to, however deep it sits under other tasks (`NodeDao.taskOrigins`).
    public func owningList(of n: Node) -> (name: String, colour: Int64?)? {
        var next = n.parentId, depth = 0
        while let id = next, let node = nodes[id], depth <= 12 {
            if node.type == NodeType.list { return (node.title ?? "", LabelPalette.byName(node.color)?.light) }
            next = node.parentId
            depth += 1
        }
        return nil
    }
}
