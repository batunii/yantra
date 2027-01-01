import Foundation

/// Something that happens today, as the Today widget lists it: an event of yours, or a meeting read
/// from the phone's calendars (`WidgetEvent` in `TodayEvents.kt`).
public struct TodayEvent: Equatable, Sendable {
    /// The node's id for one of yours, `device:<occurrence>` for one of theirs. Only a key.
    public var key: String
    public var title: String
    /// Seconds since midnight, here. Nil for an all-day event, which prints no time.
    public var time: Int?
    public var ours: Bool
    /// When it is over. Nil for an all-day event.
    public var end: LocalDateTime?
    public init(key: String, title: String, time: Int?, ours: Bool, end: LocalDateTime? = nil) {
        self.key = key; self.title = title; self.time = time; self.ours = ours; self.end = end
    }
}

/// What the order of a Today row asks of its task.
public struct TodayTask: Equatable, Sendable {
    public var id: String
    public var dueDate: LocalDate?
    /// Seconds since midnight, for a task due at a time.
    public var dueTime: Int?
    /// Under OVERDUE: due on an earlier day, or past its deadline with no date of its own to say.
    public var late: Bool
    public init(id: String, dueDate: LocalDate? = nil, dueTime: Int? = nil, late: Bool = false) {
        self.id = id; self.dueDate = dueDate; self.dueTime = dueTime; self.late = late
    }

    /// `buildRows` and the partition in `groupToday`. Late is by the day, so 09:00 this morning is not.
    public init(_ node: Node, today: LocalDate, zone: TimeZone = .current) {
        var day: LocalDate?, time: Int?
        switch node.due?.value {
        case let .allDay(d)?: day = d
        case let .at(t)?:
            let local = LocalDateTime.of(t, in: zone)
            day = local.date; time = local.secondOfDay
        case nil: break
        }
        // "Today" is not printed on a widget of that name, so it does not count as a date shown.
        let shown = day != nil && !(day == today && time == nil)
        let pastDue = day.map { $0 < today } ?? false, pastDeadline = node.deadline.map { $0 < today } ?? false
        self.init(id: node.id, dueDate: day, dueTime: time, late: pastDue || (pastDeadline && !shown))
    }
}

public enum TodayItem: Equatable, Sendable {
    /// A task, by id.
    case task(String)
    case event(TodayEvent)
}

public struct TodaySection: Equatable, Sendable {
    public var header: String?
    public var urgent: Bool
    public var items: [TodayItem]
    public init(header: String? = nil, urgent: Bool = false, items: [TodayItem]) {
        self.header = header; self.urgent = urgent; self.items = items
    }
}

/// Today's events among its tasks, in the order the Week's Today reads: `TodayEvents.kt` and
/// `groupToday` in `ListWidget.kt`.
public enum TodayEvents {
    /// What is on the calendar today, bucketed as every screen has it (`todayHappenings`).
    ///
    /// `device` is today's meetings only, and a line about a meeting claims the nearest it is given, so
    /// only the lines dated today may claim: last week's note is not about this morning's standup.
    public static func happening(_ nodes: [Node], device: [DeviceEvent], today: LocalDate, zone: TimeZone = .current) -> [DayItem] {
        let midnight = LocalDateTime(date: today), next = midnight.adding(days: 1)
        let near = nodes.filter { n in
            if let e = n.event { return e.external == nil || (e.time.start < next && e.time.end > midnight) || e.time.start.date == today }
            guard n.external != nil, let due = n.dueDate else { return true }
            return LocalDateTime.of(due, in: zone).date == today
        }
        return CalendarBucketer.bucket(nodes: near, device: device, from: today, toExclusive: today.adding(days: 1), zone: zone)[today] ?? []
    }

    /// The day's events, all-day first and then by the clock. `shown` is the tasks the widget draws: one
    /// that is a sitting for such a task, or the meeting such a task is the note for, is that task's line.
    ///
    /// One that began yesterday evening keeps the time it began, and its place: as Android has it, and as the
    /// week and the calendar widget say it here.
    public static func events(_ day: [DayItem], shown: Set<String>) -> [TodayEvent] {
        func named(_ title: String) -> String { KText.isBlank(title) ? "Untitled" : title }
        return sorted(day, by: \.sortKey).compactMap { item in
            switch item {
            case .task: return nil
            case let .event(e):
                if let task = e.forTaskId, shown.contains(task) { return nil }
                return TodayEvent(key: e.nodeId, title: named(e.displayTitle), time: e.allDay ? nil : e.start.secondOfDay,
                                  ours: true, end: e.allDay ? nil : e.end)
            case let .device(d):
                if let task = d.taskId, shown.contains(task) { return nil }
                return TodayEvent(key: d.nodeId, title: named(d.title), time: d.allDay ? nil : d.start.secondOfDay,
                                  ours: false, end: d.allDay ? nil : d.end)
            }
        }
    }

    /// When the first timed sitting for each shown task is: where a task with no time of its own is filed.
    public static func sittings(_ day: [DayItem], shown: Set<String>) -> [String: Int] {
        var first: [String: LocalDateTime] = [:]
        for case let .event(e) in day where !e.allDay {
            guard let task = e.forTaskId, shown.contains(task) else { continue }
            if let had = first[task], had <= e.start { continue }
            first[task] = e.start
        }
        return first.mapValues(\.secondOfDay)
    }

    /// One list of both: all-day events, then everything with a time by its time and an event before a
    /// task at the same one, then the tasks without, in the view's order. A task's time counts only when
    /// it is due today.
    public static func merge(_ tasks: [TodayTask], _ events: [TodayEvent], today: LocalDate, sittings: [String: Int] = [:]) -> [TodayItem] {
        func key(_ t: TodayTask) -> Int { (t.dueDate == today ? t.dueTime : nil) ?? sittings[t.id] ?? DayItem.undatedKey }
        var all: [(key: Int, item: TodayItem)] = events.map { ($0.time ?? DayItem.allDayKey, .event($0)) }
        all += tasks.map { (key($0), .task($0.id)) }
        return sorted(all, by: \.key).map(\.item)
    }

    /// The widget's sections. OVERDUE and TODAY are headed only when both are there; an event is never
    /// overdue; what was finished comes last.
    public static func sections(_ open: [TodayTask], done: [String] = [], events: [TodayEvent] = [], today: LocalDate,
                                sittings: [String: Int] = [:]) -> [TodaySection] {
        let over: [TodayItem] = open.filter(\.late).map { .task($0.id) }
        let day = merge(open.filter { !$0.late }, events, today: today, sittings: sittings)
        var out: [TodaySection]
        if over.isEmpty || day.isEmpty { out = [TodaySection(items: over + day)] } else {
            out = [TodaySection(header: "OVERDUE · \(over.count)", urgent: true, items: over), TodaySection(header: "TODAY", items: day)]
        }
        if !done.isEmpty { out.append(TodaySection(header: "DONE · \(done.count)", items: done.map { .task($0) })) }
        return out
    }

    /// The sections with as many of the events that are over left out as it takes to fit `budget`, the
    /// earliest first. This app's own: Android's widget scrolls, and this one cannot, so a morning of
    /// meetings would otherwise fill it all afternoon and no task be seen.
    public static func fitting(_ sections: [TodaySection], budget: Int, now: LocalDateTime) -> [TodaySection] {
        var out = sections
        var excess = WidgetRows.cost(out.map { WidgetRows.Section(rows: $0.items.count, headed: $0.header != nil) }) - budget
        for i in out.indices {
            out[i].items.removeAll { item in
                guard excess > 0, case let .event(e) = item, let end = e.end, end <= now else { return false }
                excess -= WidgetRows.rowCost
                return true
            }
        }
        return out.filter { !$0.items.isEmpty }
    }

    private static func sorted<T>(_ items: [T], by key: (T) -> Int) -> [T] {
        items.enumerated().sorted { a, b in
            let (ka, kb) = (key(a.element), key(b.element))
            return ka == kb ? a.offset < b.offset : ka < kb
        }.map(\.element)
    }
}
