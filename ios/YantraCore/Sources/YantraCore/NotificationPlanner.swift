import Foundation

// What fires when, and what it says — `reminders/NotificationPlanner.kt` and the words of
// `reminders/ReminderReceiver.kt`.
//
// One difference of shape. Android arms an alarm and writes the notification when it fires, reading
// the database then. iOS runs no code at delivery, so `upcoming` writes every notification ahead of
// time, after the checks Android makes at delivery, and the app schedules them again whenever
// anything changes.

/// What the person asked to be told about. Device-local, never synced.
public struct NotifySettings: Equatable, Sendable {
    public var summary: Bool
    /// When the morning note comes, in minutes past midnight.
    public var summaryAt: Int
    public var startingNow: Bool
    public var deadlines: Bool
    public init(summary: Bool = true, summaryAt: Int = 8 * 60, startingNow: Bool = true, deadlines: Bool = true) {
        self.summary = summary; self.summaryAt = summaryAt; self.startingNow = startingNow; self.deadlines = deadlines
    }
}

/// The three kinds: a task's, sitting's or event's own reminder; a deadline's; the morning note.
public enum AlarmKind: String, Sendable { case remind = "reminder", deadline = "deadline", summary = "summary" }

/// One alarm. `offsetMin` is a reminder's lead time, or a deadline's day-before.
public struct Alarm: Equatable, Sendable {
    public var kind: AlarmKind
    public var nodeId: String
    public var offsetMin: Int
    public var atMillis: Int64
    public var key: String { kind == .remind ? "\(nodeId)@\(offsetMin)" : "\(kind.rawValue):\(nodeId)@\(offsetMin)" }
}

/// The buttons under a notification, in Android's words.
public enum NoticeAction: String, CaseIterable, Sendable {
    case startFocus, open, snooze, done
    public var label: String {
        switch self {
        case .startFocus: return "Start focus"
        case .open: return "Open"
        case .snooze: return "Snooze \(NotificationPlanner.snoozeMin) min"
        case .done: return "Done"
        }
    }
}

extension NotifySettings {
    /// What this device has saved, each thing falling back to its default until it has been chosen,
    /// and the time kept inside a day.
    public static func stored(summary: Bool?, summaryAt: Int?, startingNow: Bool?, deadlines: Bool?) -> NotifySettings {
        let d = NotifySettings()
        return NotifySettings(summary: summary ?? d.summary, summaryAt: min(max(summaryAt ?? d.summaryAt, 0), 24 * 60 - 1),
                              startingNow: startingNow ?? d.startingNow, deadlines: deadlines ?? d.deadlines)
    }
}

/// One notification to schedule, with its words.
public struct Notice: Equatable, Sendable {
    public var kind: AlarmKind
    public var nodeId: String
    public var offsetMin: Int
    /// The alarm's identity (`Alarm.key`). Every morning note has the same one: add the day to it.
    public var key: String
    /// When it fires, in milliseconds since 1970.
    public var at: Int64
    public var title: String
    public var body: String
    /// The morning note's first three, a line each with its time. Empty for the others.
    public var lines: [String]
    public var actions: [NoticeAction]
    /// What the notification is grouped and withdrawn by: the task, for a sitting. Also what "Done" finishes.
    public var tag: String
    /// What a tap opens; nil is Home.
    public var opens: String?
    /// What "Start focus" times.
    public var focus: String?
    /// Fires at its instant wherever the phone is: a task due at a time, or an event kept in a zone.
    /// The rest (an all-day due, a floating event, a deadline, the morning note) mean a time on the
    /// local clock, which is what Android's re-arm after a zone change gives them.
    public var pinned: Bool = false
}

public enum NotificationPlanner {
    public static let snoozeMin = 10
    /// A deadline alarm's offset: the day before, or the morning of.
    public static let dayBefore = 1440, morningOf = 0
    /// The morning note has no task; this stands in for one.
    public static let summaryNode = "today"
    public static let summaryTag = "yantra:summary"
    /// iOS keeps 64 pending notifications an app; the rest are left for the focus bell and snoozes.
    public static let limit = 60

    public struct ReminderRow: Equatable, Sendable { public var nodeId: String; public var offsetMin: Int; public var atMillis: Int64 }
    public struct DeadlineRow: Equatable, Sendable { public var nodeId: String; public var day: LocalDate }

    private static func millis(_ date: Date) -> Int64 { Int64((date.timeIntervalSince1970 * 1000 + 0.001).rounded(.down)) }

    public static func instant(_ day: LocalDate, _ minutes: Int, _ zone: TimeZone) -> Int64 {
        millis(LocalDateTime(date: day, hour: minutes / 60, minute: minutes % 60).instant(in: zone))
    }

    /// Today at `at` if that is still ahead, otherwise tomorrow.
    public static func nextSummary(_ now: Int64, _ at: Int, _ zone: TimeZone) -> Int64 {
        let today = day(of: now, zone)
        let todayAt = instant(today, at, zone)
        return todayAt > now ? todayAt : instant(plus(today, 1), at, zone)
    }

    public static func deadlineAlarm(_ deadline: LocalDate, _ offsetMin: Int, _ at: Int, _ zone: TimeZone) -> Int64 {
        instant(offsetMin == dayBefore ? plus(deadline, -1) : deadline, at, zone)
    }

    public static func snoozeUntil(_ now: Int64) -> Int64 { now + Int64(snoozeMin) * 60_000 }

    private static func day(of millis: Int64, _ zone: TimeZone) -> LocalDate {
        LocalDateTime.of(Date(timeIntervalSince1970: Double(millis / 1000)), in: zone).date
    }

    /// Calendar days, counted where no zone can skip one.
    private static func plus(_ d: LocalDate, _ days: Int) -> LocalDate {
        var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(identifier: "UTC")!
        return d.adding(days: days, utc)
    }

    /// The instant a due means: an all-day one is the start of its day here.
    private static func dueMillis(_ due: DueSpec, _ zone: TimeZone) -> Int64 {
        switch due.value {
        case let .allDay(d): return instant(d, 0, zone)
        case let .at(t): return millis(t)
        }
    }

    /// An event's start: in its own zone, or in this device's when it floats.
    private static func startMillis(_ e: EventRef, _ zone: TimeZone) -> Int64 {
        millis(e.time.start.instant(in: e.time.zone.flatMap(TimeZone.init(identifier:)) ?? zone))
    }

    /// The reminder rows Android's two queries read: every open task's, and every event's that is not cancelled.
    public static func reminderRows(_ index: WorkspaceIndex, zone: TimeZone = .current) -> [ReminderRow] {
        index.nodes.values.flatMap { n -> [ReminderRow] in
            if let e = n.event {
                guard let offset = e.reminderMin, !e.cancelled else { return [] }
                return [ReminderRow(nodeId: n.id, offsetMin: offset, atMillis: startMillis(e, zone) - Int64(offset) * 60_000)]
            }
            guard let due = n.due, !n.done else { return [] }
            let at = dueMillis(due, zone)
            return due.reminders.map { ReminderRow(nodeId: n.id, offsetMin: $0, atMillis: at - Int64($0) * 60_000) }
        }
    }

    public static func deadlineRows(_ index: WorkspaceIndex) -> [DeadlineRow] {
        index.nodes.values.compactMap { n in n.done ? nil : n.deadline.map { DeadlineRow(nodeId: n.id, day: $0) } }
    }

    /// Every alarm there should be, past ones included: one that has left this set has been finished,
    /// deleted or cleared, and its notification is withdrawn.
    public static func alarms(_ index: WorkspaceIndex, settings: NotifySettings, now: Int64, zone: TimeZone = .current) -> [Alarm] {
        var out: [Alarm] = []
        if settings.startingNow {
            out += reminderRows(index, zone: zone).map { Alarm(kind: .remind, nodeId: $0.nodeId, offsetMin: $0.offsetMin, atMillis: $0.atMillis) }
        }
        if settings.deadlines {
            for d in deadlineRows(index) {
                for offset in [dayBefore, morningOf] {
                    out.append(Alarm(kind: .deadline, nodeId: d.nodeId, offsetMin: offset, atMillis: deadlineAlarm(d.day, offset, settings.summaryAt, zone)))
                }
            }
        }
        if settings.summary {
            out.append(Alarm(kind: .summary, nodeId: summaryNode, offsetMin: 0, atMillis: nextSummary(now, settings.summaryAt, zone)))
        }
        return out.sorted { $0.key.utf16.lexicographicallyPrecedes($1.key.utf16) }
    }

    // MARK: - at delivery

    /// Whether a reminder armed for `expectedAt` is still to be shown: the task is open, a sitting's
    /// task is too, the event is not cancelled, and nothing has moved. A snoozed one carries the
    /// instant it was first for, so this answers for it as well.
    public static func reminderWanted(_ index: WorkspaceIndex, settings: NotifySettings, nodeId: String, offsetMin: Int,
                                      expectedAt: Int64, zone: TimeZone = .current) -> Bool {
        guard settings.startingNow, let node = index.nodes[nodeId], !node.done else { return false }
        if let e = node.event {
            if let task = e.forTaskId, index.nodes[task].map({ !$0.done }) != true { return false }
            guard !e.cancelled, let offset = e.reminderMin else { return false }
            return startMillis(e, zone) - Int64(offset) * 60_000 == expectedAt
        }
        guard let due = node.due, due.reminders.contains(offsetMin) else { return false }
        return dueMillis(due, zone) - Int64(offsetMin) * 60_000 == expectedAt
    }

    public static func deadlineWanted(_ index: WorkspaceIndex, settings: NotifySettings, nodeId: String, offsetMin: Int,
                                      expectedAt: Int64, zone: TimeZone = .current) -> Bool {
        guard settings.deadlines, let node = index.nodes[nodeId], !node.done, let day = node.deadline else { return false }
        return deadlineAlarm(day, offsetMin, settings.summaryAt, zone) == expectedAt
    }

    // MARK: - the words

    /// "in 30 minutes", rounded to the unit it was chosen in.
    static func leadTime(_ offsetMin: Int) -> String {
        if offsetMin <= 0 { return "It is time" }
        if offsetMin % 1440 == 0 { return "in \(offsetMin / 1440) \(offsetMin == 1440 ? "day" : "days")" }
        if offsetMin % 60 == 0 { return "in \(offsetMin / 60) \(offsetMin == 60 ? "hour" : "hours")" }
        return "in \(offsetMin) minutes"
    }

    private static func title(_ node: Node, or fallback: String) -> String {
        let plain = Links.plain(node.title ?? "")
        return KText.isBlank(plain) ? fallback : plain
    }

    private static func reminder(_ a: Alarm, _ index: WorkspaceIndex, is24: Bool, locale: Locale) -> Notice? {
        guard let node = index.nodes[a.nodeId] else { return nil }
        let event = node.event
        // A sitting is a reminder about a task: it takes the task's words and opens the task.
        let forTask = event?.forTaskId.flatMap { index.nodes[$0] }
        let focus = forTask?.id ?? (event == nil ? a.nodeId : nil)
        let text: String
        if forTask != nil {
            text = a.offsetMin <= 0 ? "Planned for now" : "Planned \(leadTime(a.offsetMin))"
        } else if let e = event {
            let when = e.time.allDay ? "All day" : Clock.format(e.time.start.hour * 3600 + e.time.start.minute * 60, is24: is24, locale: locale)
            text = a.offsetMin <= 0 ? "Starting now · \(when)" : "\(when) · \(leadTime(a.offsetMin))"
        } else {
            text = a.offsetMin <= 0 ? "It is time" : leadTime(a.offsetMin)
        }
        var actions: [NoticeAction] = [focus != nil ? .startFocus : .open, .snooze]
        if event == nil || forTask != nil { actions.append(.done) }
        var pinned = false
        if let e = event { pinned = !e.time.allDay && e.time.zone != nil }
        else if case .at = node.due?.value { pinned = true }
        return Notice(kind: .remind, nodeId: a.nodeId, offsetMin: a.offsetMin, key: a.key, at: a.atMillis,
                      title: title(forTask ?? node, or: "Reminder"), body: text, lines: [], actions: actions,
                      tag: forTask?.id ?? a.nodeId, opens: forTask?.id ?? a.nodeId, focus: focus, pinned: pinned)
    }

    private static func deadline(_ a: Alarm, _ index: WorkspaceIndex) -> Notice? {
        guard let node = index.nodes[a.nodeId] else { return nil }
        return Notice(kind: .deadline, nodeId: a.nodeId, offsetMin: a.offsetMin, key: a.key, at: a.atMillis,
                      title: title(node, or: "A task"), body: a.offsetMin == dayBefore ? "Deadline tomorrow" : "Deadline today",
                      lines: [], actions: [.startFocus, .done], tag: a.nodeId, opens: a.nodeId, focus: a.nodeId)
    }

    /// One thing planned for a day; `minute` is nil for what is simply on that day.
    public struct Planned: Equatable, Sendable { public var title: String; public var minute: Int? }

    /// What is planned for `day`: tasks due then, tasks given a sitting then, and events. A task both
    /// due and sat for is one thing at its earliest time. Timed things first.
    public static func planned(_ index: WorkspaceIndex, day: LocalDate, zone: TimeZone = .current) -> [Planned] {
        let from = instant(day, 0, zone), to = instant(plus(day, 1), 0, zone)
        func minute(_ t: Int64) -> (minute: Int, millisOfDay: Int64) {
            let at = LocalDateTime.of(Date(timeIntervalSince1970: Double(t / 1000)), in: zone)
            return (at.hour * 60 + at.minute, Int64(at.hour * 3600 + at.minute * 60 + at.second) * 1000 + t % 1000)
        }
        // Rows that tie on their instant come from Android's database in no promised order; here by id.
        func inOrder(_ rows: [(at: Int64, node: Node)]) -> [(at: Int64, node: Node)] {
            rows.filter { $0.at >= from && $0.at < to }
                .sorted { $0.at != $1.at ? $0.at < $1.at : $0.node.id.utf16.lexicographicallyPrecedes($1.node.id.utf16) }
        }
        var keys: [String] = []
        var byKey: [String: (title: String, time: (minute: Int, millisOfDay: Int64)?)] = [:]
        func put(_ key: String, _ title: String, _ time: (minute: Int, millisOfDay: Int64)?) {
            guard let had = byKey[key] else { keys.append(key); byKey[key] = (title, time); return }
            if let t = time, had.time.map({ t.millisOfDay < $0.millisOfDay }) ?? true { byKey[key] = (title, time) }
        }
        let due = inOrder(index.nodes.values.compactMap { n in n.event == nil ? n.due.map { (dueMillis($0, zone), n) } : nil })
        for row in due {
            let plain = Links.plain(row.node.title ?? "")
            guard !row.node.done, !KText.isBlank(plain), let spec = row.node.due else { continue }
            var hasTime = false
            if case .at = spec.value { hasTime = true }
            put(row.node.id, plain, hasTime ? minute(row.at) : nil)
        }
        let events = inOrder(index.nodes.values.compactMap { n in n.event.map { (startMillis($0, zone), n) } })
        for row in events {
            guard let e = row.node.event else { continue }
            let task = e.forTaskId.flatMap { index.nodes[$0] }
            let plain = Links.plain((e.forTaskId != nil ? task?.title ?? row.node.title : row.node.title) ?? "")
            guard !e.cancelled, !KText.isBlank(plain) else { continue }
            if let id = e.forTaskId {
                if task?.done != true { put(id, plain, minute(row.at)) }
            } else {
                put(row.node.id, plain, e.time.allDay ? nil : minute(row.at))
            }
        }
        return keys.enumerated().map { (i: $0.offset, v: byKey[$0.element]!) }
            .sorted { a, b in
                switch (a.v.time, b.v.time) {
                case let (x?, y?): return x.millisOfDay != y.millisOfDay ? x.millisOfDay < y.millisOfDay : a.i < b.i
                case (_?, nil): return true
                case (nil, _?): return false
                case (nil, nil): return a.i < b.i
                }
            }
            .map { Planned(title: $0.v.title, minute: $0.v.time?.minute) }
    }

    private static func summaryNotice(at: Int64, _ items: [Planned], is24: Bool, locale: Locale) -> Notice {
        let first = items.prefix(3)
        let more = items.count > 3 ? " and \(items.count - 3) more" : ""
        return Notice(kind: .summary, nodeId: summaryNode, offsetMin: 0, key: "summary:today@0", at: at, title: "Planned for today",
                      body: "\(items.count) planned · " + first.map(\.title).joined(separator: ", ") + more,
                      lines: first.map { p in p.minute.map { "\(Clock.format($0 * 60, is24: is24, locale: locale))  \(p.title)" } ?? p.title },
                      actions: [], tag: summaryTag, opens: nil, focus: nil)
    }

    /// Everything to schedule, soonest first, `limit` at most: the reminders and deadlines still
    /// ahead that would be shown if they fired now, and the morning note for each of the next
    /// `mornings` days that has something planned. Android arms one morning note and writes it when
    /// it fires; written ahead, each day needs its own.
    public static func upcoming(_ index: WorkspaceIndex, settings: NotifySettings, now: Int64, zone: TimeZone = .current,
                                is24: Bool = Clock.phone24, locale: Locale = .current, mornings: Int = 7,
                                limit: Int = NotificationPlanner.limit) -> [Notice] {
        var out: [Notice] = alarms(index, settings: settings, now: now, zone: zone).filter { $0.atMillis > now }.compactMap { a in
            switch a.kind {
            case .remind:
                return reminderWanted(index, settings: settings, nodeId: a.nodeId, offsetMin: a.offsetMin, expectedAt: a.atMillis, zone: zone)
                    ? reminder(a, index, is24: is24, locale: locale) : nil
            case .deadline:
                return deadlineWanted(index, settings: settings, nodeId: a.nodeId, offsetMin: a.offsetMin, expectedAt: a.atMillis, zone: zone)
                    ? deadline(a, index) : nil
            case .summary: return nil
            }
        }
        if settings.summary {
            let first = day(of: nextSummary(now, settings.summaryAt, zone), zone)
            for i in 0..<max(mornings, 0) {
                let at = instant(plus(first, i), settings.summaryAt, zone)
                let items = planned(index, day: day(of: at, zone), zone: zone)
                if !items.isEmpty { out.append(summaryNotice(at: at, items, is24: is24, locale: locale)) }
            }
        }
        out.sort { $0.at != $1.at ? $0.at < $1.at : $0.key.utf16.lexicographicallyPrecedes($1.key.utf16) }
        return Array(out.prefix(limit))
    }
}

// MARK: - naming them on a device that writes them ahead

extension NotificationPlanner {
    /// The reminders in a plan, by alarm key — what is compared to see that one was just turned on.
    public static func reminderKeys(_ notices: [Notice]) -> Set<String> {
        Set(notices.filter { $0.kind == .remind }.map(\.key))
    }

    /// Whether this plan holds a reminder the last one did not: the moment it is honest to ask for
    /// permission, from whichever screen set it (Android asks from the due sheet). The first plan
    /// of a run has nothing to compare with and never asks; a launch is not a choice.
    public static func reminderAdded(before: Set<String>?, after: Set<String>) -> Bool {
        guard let before else { return false }
        return !after.subtracting(before).isEmpty
    }

    /// Every set of buttons `upcoming` puts under a notification: iOS has to be told them all first.
    public static let actionSets: [[NoticeAction]] = [[.startFocus, .snooze, .done], [.open, .snooze], [.startFocus, .done]]

    public static func categoryId(_ actions: [NoticeAction]) -> String {
        "yantra." + actions.map(\.rawValue).joined(separator: ".")
    }

    static let plannedPrefix = "n:", snoozePrefix = "snooze:"

    /// The name a notice is scheduled under, so that scheduling it again replaces it. Every morning
    /// note has the same key, so its day is added.
    public static func requestId(_ n: Notice, zone: TimeZone = .current) -> String {
        plannedPrefix + n.key + (n.kind == .summary ? ":\(day(of: n.at, zone))" : "")
    }

    /// One snooze a task and lead time: snoozing again moves it.
    public static func snoozeId(nodeId: String, offsetMin: Int) -> String { "\(snoozePrefix)\(nodeId):\(offsetMin)" }

    public static func isPlanned(_ id: String) -> Bool { id.hasPrefix(plannedPrefix) }
    public static func isSnooze(_ id: String) -> Bool { id.hasPrefix(snoozePrefix) }

    /// A notification already on screen: its name, the node its alarm was for, and what "Done" finishes.
    public struct Delivered: Equatable, Sendable {
        public var id: String
        public var nodeId: String
        public var tag: String
        public init(id: String, nodeId: String, tag: String) { self.id = id; self.nodeId = nodeId; self.tag = tag }
    }

    /// Whether "Done" on a notification still has something to finish: a task that is there and open.
    /// Finishing one twice would write today over the day it was done.
    public static func doneApplies(_ index: WorkspaceIndex, tag: String) -> Bool {
        index.nodes[tag].map { !$0.done } ?? false
    }

    /// The ones to take down: what they were about has no alarm left (finished, deleted or cleared,
    /// here or by a sync), or the task they ask about is done. The morning note stays, and so does
    /// anything the planner did not write.
    public static func stale(_ shown: [Delivered], _ index: WorkspaceIndex, settings: NotifySettings, now: Int64,
                             zone: TimeZone = .current) -> [String] {
        let alive = Set(alarms(index, settings: settings, now: now, zone: zone).map(\.nodeId))
        return shown.filter { d in
            guard isPlanned(d.id) || isSnooze(d.id), d.tag != summaryTag else { return false }
            return !alive.contains(d.nodeId) || index.nodes[d.tag]?.done == true
        }.map(\.id)
    }
}
