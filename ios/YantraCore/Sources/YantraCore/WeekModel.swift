import Foundation

/// The week Home — what is on it, as a flat list of lines. A port of `ui/calendar/WeekModel.kt`:
/// which seven days a week is, where a line just written sits while the file catches up, and that
/// nothing is ever on the page twice. No screen draws it yet.

/// A line written on the page that the index has not caught up with yet.
public struct PendingLine: Equatable, Sendable {
    public var key: Int64
    /// The day it was written on, or nil for Someday.
    public var section: LocalDate?
    public var title: String
    public var nodeId: String?
    public init(key: Int64, section: LocalDate?, title: String, nodeId: String? = nil) {
        self.key = key; self.section = section; self.title = title; self.nodeId = nodeId
    }
}

/// A task picked up off the page, and where it was picked up from.
public struct Lifted: Equatable, Sendable {
    public var nodeId: String, title: String, from: LocalDate?
    public init(nodeId: String, title: String, from: LocalDate?) { self.nodeId = nodeId; self.title = title; self.from = from }
}

/// One line of the page.
public enum PageLine: Equatable, Sendable {
    case head(LocalDate?)
    /// The name of a week, above the days of it that are on the page: its Monday.
    case week(LocalDate)
    /// Something with a date: a task, an event, or somebody else's meeting.
    case dated(LocalDate, DayItem)
    /// A task with no date at all — the Someday list.
    case loose(Node)
    case written(PendingLine)
    /// The empty ruled line at the foot of a section, where the next thing gets written.
    case blank(LocalDate?)

    /// The day it belongs to (a week's name, its Monday), or nil for Someday.
    public var section: LocalDate? {
        switch self {
        case let .head(day), let .blank(day): return day
        case let .week(start): return start
        case let .dated(day, _): return day
        case .loose: return nil
        case let .written(line): return line.section
        }
    }

    public var key: String {
        let day = section?.description ?? "null"
        switch self {
        case .head: return "h|\(day)"
        case .week: return "k|\(day)"
        case let .dated(_, item): return "d|\(day)|\(item.nodeId)|\(item.sortKey)"
        case let .loose(task): return "s|\(task.id)"
        case let .written(line): return "w|\(line.key)"
        case .blank: return "b|\(day)"
        }
    }

    /// The task a line can be picked up by, or nil when it is not a task of ours.
    public var liftable: Lifted? {
        switch self {
        case let .dated(day, .task(t)): return Lifted(nodeId: t.nodeId, title: t.title, from: day)
        case let .loose(task): return Lifted(nodeId: task.id, title: task.title ?? "", from: nil)
        default: return nil
        }
    }
}

/// Where the page is: the week the strip should show, by its Monday, and the day in it that has
/// reached the top — nil when what is at the top is a week's name.
public struct WeekPlace: Equatable, Sendable {
    public var week: LocalDate
    public var day: LocalDate?
}

public enum WeekModel {
    public static let weeksBehind = 2
    public static let weeksAhead = 17

    /// Monday first — the same week `monthGrid` draws.
    public static func weekOf(_ day: LocalDate) -> [LocalDate] {
        let monday = mondayOf(day)
        return (0..<7).map { monday.adding(days: $0) }
    }

    public static func mondayOf(_ day: LocalDate) -> LocalDate {
        // 1970-01-01 was a Thursday, three days into its week.
        day.adding(days: -(((day.epochDay + 3) % 7 + 7) % 7))
    }

    /// The month above the strip, by the week's Thursday: "December", and "Jan 2027" when the year
    /// is not this one.
    public static func monthTitle(_ week: [LocalDate], _ today: LocalDate, locale: Locale = .current) -> String {
        let named = week[3]
        if named.year != today.year { return "\(Dates.month(named, locale)) \(named.year)" }
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = locale
        return f.monthSymbols[named.month - 1]
    }

    /// "This week", "Next week", "Last week", or nil for one further off, which is known by its dates.
    public static func weekName(_ week: [LocalDate], _ today: LocalDate) -> String? {
        switch (week[0].epochDay - mondayOf(today).epochDay) / 7 {
        case 0: return "This week"
        case 1: return "Next week"
        case -1: return "Last week"
        default: return nil
        }
    }

    /// The days Home scrolls through: two weeks behind, this one, and seventeen ahead.
    public static func window(_ today: LocalDate) -> [LocalDate] {
        let first = mondayOf(today).adding(days: -7 * weeksBehind)
        return (0..<(weeksBehind + 1 + weeksAhead) * 7).map { first.adding(days: $0) }
    }

    /// What today's heading says beside its name: "2 to go", "All done", or nil with no tasks.
    public static func leftToday(_ items: [DayItem]) -> String? {
        let done = items.compactMap { item -> Bool? in if case let .task(t) = item { return t.done }; return nil }
        if done.isEmpty { return nil }
        let open = done.filter { !$0 }.count
        return open == 0 ? "All done" : "\(open) to go"
    }

    /// The line under today's name (`WeekHome.kt`): what is left, and how much is booked.
    public static func todayNote(_ items: [DayItem], bookedMinutes: Int) -> String? {
        let words = [leftToday(items), bookedMinutes > 0 ? HomeDay.bookedWords(bookedMinutes) + " booked" : nil].compactMap { $0 }
        return words.isEmpty ? nil : words.joined(separator: " · ")
    }

    /// The one dot under a date on the strip.
    public static func hasOpen(_ items: [DayItem]) -> Bool {
        items.contains { item in
            if case let .task(t) = item { return !t.done }
            return true
        }
    }

    /// Every line of the days, top to bottom. A day is on the page when something is on it, something
    /// has just been written on it, it is today, or it has been `opened` from the strip; a week is
    /// there only with its days, named above them unless today is the first of them.
    public static func dayLines(_ days: [LocalDate], _ items: CalendarDays, pending: [PendingLine] = [],
                                today: LocalDate? = nil, opened: LocalDate? = nil) -> [PageLine] {
        var weeks: [(start: LocalDate, days: [LocalDate])] = []
        for day in days {
            let start = mondayOf(day)
            if let i = weeks.firstIndex(where: { $0.start == start }) { weeks[i].days.append(day) }
            else { weeks.append((start, [day])) }
        }
        var out: [PageLine] = []
        for week in weeks {
            var firstShown: LocalDate?
            var body: [PageLine] = []
            for day in week.days {
                let on = withSittingsFolded(items[day] ?? [])
                let here = Set(on.map(\.nodeId))
                let written = pending.filter { line in line.section == day && !(line.nodeId.map(here.contains) ?? false) }
                if on.isEmpty, written.isEmpty, day != today, day != opened { continue }
                if firstShown == nil { firstShown = day }
                body.append(.head(day))
                body += on.map { .dated(day, $0) }
                body += written.map { .written($0) }
                body.append(.blank(day))
            }
            if !body.isEmpty, today == nil || firstShown != today { out.append(.week(week.start)) }
            out += body
        }
        return out
    }

    /// The open tasks with no date and no deadline, as the rail's Undated shelf holds them: by title,
    /// and among equals the last changed first (`NodeDao.railTasks`, `railShelves`).
    public static func someday(_ index: WorkspaceIndex) -> [Node] {
        index.nodes.values
            .filter { $0.type == NodeType.task && !$0.done && !($0.title ?? "").isEmpty && $0.due == nil && $0.deadline == nil }
            .map { (node: $0, title: Array(KText.lowercase($0.title ?? "").utf16)) }
            .sorted {
                if $0.title != $1.title { return $0.title.lexicographicallyPrecedes($1.title) }
                if $0.node.updatedAt != $1.node.updatedAt { return $0.node.updatedAt > $1.node.updatedAt }
                return $0.node.id < $1.node.id
            }
            .map(\.node)
    }

    /// Every line of Someday: what has no date yet, and one blank line. A task just written on a
    /// *day* is kept out, or it would flash through Someday on its way to Thursday.
    public static func somedayLines(_ someday: [Node], pending: [PendingLine] = []) -> [PageLine] {
        let landingOnADay = Set(pending.filter { $0.section != nil }.compactMap(\.nodeId))
        let loose = someday.filter { !landingOnADay.contains($0.id) }
        let here = Set(loose.map(\.id))
        let written = pending.filter { line in line.section == nil && !(line.nodeId.map(here.contains) ?? false) }
        return [.head(nil)] + loose.map { .loose($0) } + written.map { .written($0) } + [.blank(nil)]
    }

    /// The due a line written under `day` is given — `CalendarViewModel.write`. Nil leaves what
    /// capture made of it: written under Someday, or a date was typed, which wins. A typed time is
    /// kept on the day, and so is whatever else capture put on the due.
    public static func dueOnDay(_ read: Captured, current: DueSpec?, day: LocalDate?,
                                calendar: Calendar = .current) -> DueSpec? {
        guard let day, !read.spans.contains(where: { $0.kind == .date }) else { return nil }
        var value = DueValue.allDay(day)
        if let time = read.time {
            var parts = DateComponents()
            parts.year = day.year; parts.month = day.month; parts.day = day.day
            parts.hour = time.hour; parts.minute = time.minute
            if let at = LocalDate.iso(calendar).date(from: parts) { value = .at(at) }
        }
        guard var due = current else { return DueSpec(value) }
        due.value = value
        return due
    }

    /// The due a line written under `day` is created with: `dueOnDay`, else what capture read.
    public static func lineDue(_ read: Captured, day: LocalDate?, calendar: Calendar = .current) -> DueSpec? {
        dueOnDay(read, current: read.due(), day: day, calendar: calendar) ?? read.due()
    }

    /// Where a day's heading is, or -1 when the day is not on the page.
    public static func headIndex(_ lines: [PageLine], _ day: LocalDate) -> Int {
        lines.firstIndex { $0 == .head(day) } ?? -1
    }

    /// Where a week begins: its name, or — for the week that goes unnamed — its first day. -1 when
    /// the week is not on the page, and then the strip shows it alone.
    public static func weekIndex(_ lines: [PageLine], _ start: LocalDate) -> Int {
        lines.firstIndex { line in
            if case let .week(s) = line { return s == start }
            return line.section.map(mondayOf) == start
        } ?? -1
    }

    /// Where the page is, from what is at the top of the screen: a heading that has reached the top
    /// wins, otherwise it is wherever the first line belongs. Nil on Someday.
    public static func placeInView(_ first: PageLine?, _ nearTop: [PageLine]) -> WeekPlace? {
        let heading = nearTop.last { line in
            switch line { case .head, .week: return true; default: return false }
        }
        guard let at = heading ?? first else { return nil }
        if case let .week(start) = at { return WeekPlace(week: start, day: nil) }
        return at.section.map { WeekPlace(week: mondayOf($0), day: $0) }
    }

    /// A task and the time set aside for it, as one line: on a day that lists the task, the sitting
    /// goes and its earliest time is written on the task's line. A sitting whose task is not on the
    /// day stays.
    public static func withSittingsFolded(_ on: [DayItem]) -> [DayItem] {
        let tasks = Set(on.compactMap { item -> String? in if case let .task(t) = item { return t.nodeId }; return nil })
        var earliest: [String: LocalDateTime] = [:]
        for case let .event(e) in on {
            guard let task = e.forTaskId, tasks.contains(task), !e.allDay else { continue }
            earliest[task] = min(earliest[task] ?? e.start, e.start)
        }
        return on.compactMap { item in
            switch item {
            case let .event(e) where e.forTaskId.map(tasks.contains) == true:
                return nil
            case var .task(t) where !t.hasTime:
                if let at = earliest[t.nodeId] { t.at = at; t.hasTime = true }
                return .task(t)
            default:
                return item
            }
        }
    }

    /// The day's items without the tasks that have a sitting on it, for lists that show the sitting
    /// itself with its hours (the month view's day).
    public static func withoutSatTasks(_ on: [DayItem]) -> [DayItem] {
        let sat = Set(on.compactMap { item -> String? in
            if case let .event(e) = item, !e.allDay { return e.forTaskId }
            return nil
        })
        return on.filter { item in
            if case let .task(t) = item { return !sat.contains(t.nodeId) }
            return true
        }
    }
}
