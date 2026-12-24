import Foundation

// The maths of the Focus page — `ui/focus/StatsScreen.kt`: `StatsViewModel.build`, the breakdown it
// makes and the words the page puts over it.

/// One of the seven days of the review, today last.
public struct DayStat: Equatable, Sendable { public var date: LocalDate; public var completed: Int; public var totalSecs: Int }

/// One row of a breakdown: a task, a list, a workspace or a person, with what was given to it.
public struct GroupStat: Equatable, Sendable, Identifiable {
    public var key: String
    public var title: String
    public var sessions: Int
    public var totalSecs: Int
    /// Where a task stands. False for the rows that are not tasks.
    public var done: Bool
    public var inProgress: Bool
    /// How many different tasks the time went to.
    public var tasks: Int
    /// Where the row lives, said under it: a task's list, a list's workspace. Nil where nothing needs saying.
    public var place: String?
    /// The workspace the row is in, for its colour. Nil when it spans more than one.
    public var workspaceId: String?
    public var id: String { key }

    /// What the line under the title opens with. A row that is not a task and has no `place` says
    /// how many tasks it sums.
    public func note(isTask: Bool) -> String {
        plural(sessions, "session") + (!isTask && place == nil ? " · " + plural(tasks, "task") : "")
    }
}

/// Which way the breakdown is cut. The label is the word you press.
public enum StatsCut: CaseIterable, Sendable {
    case tasks, lists, workspaces, people
    public var label: String {
        switch self {
        case .tasks: return "Tasks"
        case .lists: return "Lists"
        case .workspaces: return "Workspaces"
        case .people: return "People"
        }
    }
}

/// How far back the page reaches.
public enum StatsSpan: CaseIterable, Sendable {
    case week, allTime
    public var label: String { self == .week ? "This week" : "All time" }
}

/// The same time, cut several ways. Everything but `people` is yours; `people` is cut from
/// everybody's, you among them as "You".
public struct Breakdown: Equatable, Sendable {
    public var tasks: [GroupStat] = []
    public var lists: [GroupStat] = []
    public var workspaces: [GroupStat] = []
    public var tasksInList: [String: [GroupStat]] = [:]
    public var tasksInWorkspace: [String: [GroupStat]] = [:]
    public var people: [GroupStat] = []
    public var tasksByPerson: [String: [GroupStat]] = [:]
    /// Your time in the window, all of it: not the sum of the rows, which stop at eight.
    public var secs = 0
    public var count = 0
    public var taskCount = 0
    public var isEmpty: Bool { count == 0 }

    public func of(_ cut: StatsCut) -> [GroupStat] {
        switch cut {
        case .tasks: return tasks
        case .lists: return lists
        case .workspaces: return workspaces
        case .people: return people
        }
    }

    /// The tasks behind one row, or none where the row is not something you can open.
    public func inside(_ cut: StatsCut, _ key: String) -> [GroupStat] {
        switch cut {
        case .tasks: return []
        case .lists: return tasksInList[key] ?? []
        case .workspaces: return tasksInWorkspace[key] ?? []
        case .people: return tasksByPerson[key] ?? []
        }
    }
}

/// What the mark beside the headline draws: days of the week with anything on them, and today's sessions.
public struct WeekReview: Equatable, Sendable {
    public var activeDays = 0
    public var todayCount = 0
    public var isEmpty: Bool { activeDays == 0 }
    /// One trikona per active day, then today's rings after the last of them.
    public var strataDayCounts: [Int] { activeDays == 0 ? [] : Array(repeating: 0, count: activeDays - 1) + [todayCount] }
}

private func plural(_ n: Int, _ one: String) -> String { "\(n) \(one)\(n == 1 ? "" : "s")" }

public struct FocusStats: Equatable, Sendable {
    public var todaySecs = 0, todayCount = 0, weekSecs = 0, weekCount = 0
    public var days: [DayStat] = []
    public var week = Breakdown()
    public var allTime = Breakdown()
    /// Whether anybody but you has a session in the log: without it the People cut is not offered.
    public var others = false

    public func breakdown(_ span: StatsSpan) -> Breakdown { span == .week ? week : allTime }

    public var review: WeekReview { WeekReview(activeDays: days.filter { $0.completed > 0 }.count, todayCount: todayCount) }

    /// The period the page opens on when none has been picked: the week, unless it is empty and
    /// there is a history.
    public var openingSpan: StatsSpan { week.isEmpty && !allTime.isEmpty ? .allTime : .week }

    public var cutsOffered: [StatsCut] { StatsCut.allCases.filter { $0 != .people || others } }

    /// The lines under the headline figure (`HeroWords`). The first is the figure's own unit.
    public func words(_ span: StatsSpan, locale: Locale = .current) -> [String] {
        let b = breakdown(span), review = self.review
        var lines: [String] = []
        if b.isEmpty {
            lines.append("Nothing yet this week")
        } else {
            lines.append("\(plural(b.count, "session")) · \(plural(b.taskCount, "task"))")
            if span == .week {
                // Per day worked, to one place, halves up as Java formats them.
                let days = max(review.activeDays, 1)
                let depth: String
                if weekCount % days == 0 { depth = String(weekCount / days) } else {
                    let tenths = (weekCount * 20 + days) / (days * 2)
                    depth = "\(tenths / 10)\(locale.decimalSeparator ?? ".")\(tenths % 10)"
                }
                lines.append("Focused \(review.activeDays) of the last 7 days · \(depth) a day")
            } else if review.isEmpty {
                lines.append("Nothing yet this week")
            } else {
                lines.append("This week \(Durations.ofSeconds(weekSecs)) · focused \(review.activeDays) of 7 days")
            }
        }
        if todayCount > 0 { lines.append("\(plural(todayCount, "session")) today · \(Durations.ofSeconds(todaySecs))") }
        return lines
    }

    /// The headline figure and how VoiceOver says it. Under a minute reads as minutes, and past a
    /// hundred hours the minutes go.
    public static func figure(_ secs: Int) -> (text: String, spoken: String) {
        let long = secs >= 100 * 3600
        let text = secs < 60 ? "0m" : long ? "\(secs / 3600)h" : Durations.short(secs / 60)
        return (text, Durations.spoken(long ? secs / 3600 * 60 : secs / 60))
    }

    /// The ledger the page is built from: every workspace's sessions that name a task the workspace has.
    public static func log(_ stores: [WorkspaceStore], index: WorkspaceIndex) -> [FocusSession] {
        FocusLock.indexed(stores, index: index)
    }

    /// `StatsViewModel.build`. `open` is every open workspace, Personal included; `logins` every
    /// login this device is signed in with.
    public static func build(sessions: [FocusSession], index: WorkspaceIndex, open: [(id: String, name: String)],
                             logins: [String], today: LocalDate = .today(), calendar: Calendar = .current) -> FocusStats {
        // Newest first, as the DAO hands them over: it decides which of two equal rows comes first.
        let everyone = sessions.enumerated()
            .sorted { $0.element.startedAt != $1.element.startedAt ? $0.element.startedAt > $1.element.startedAt : $0.offset < $1.offset }
            .map(\.element).filter(\.counts)
        func mine(_ s: FocusSession) -> Bool { FocusLock.isMine(s, logins: logins) }
        func dayOf(_ s: FocusSession) -> LocalDate {
            var ms = s.startedAt / 1000
            if s.startedAt % 1000 < 0 { ms -= 1 }
            return LocalDate.of(Date(timeIntervalSince1970: TimeInterval(ms)), calendar)
        }
        func secs(_ rows: [FocusSession]) -> Int { rows.reduce(0) { $0 + ($1.actualSecs ?? 0) } }
        let dated = everyone.map { (day: dayOf($0), s: $0) }
        let counted = dated.filter { mine($0.s) }
        let todays = counted.filter { $0.day == today }.map(\.s)
        let weekStart = today.adding(days: -6, calendar)
        let days = (0...6).map { offset -> DayStat in
            let date = today.adding(days: offset - 6, calendar)
            let on = counted.filter { $0.day == date }.map(\.s)
            return DayStat(date: date, completed: on.count, totalSecs: secs(on))
        }
        let weekCounted = counted.filter { $0.day >= weekStart }.map(\.s)
        let everyoneWeek = dated.filter { $0.day >= weekStart }.map(\.s)

        // Every task that was focused, resolved once.
        var taskOf: [String: (String, String)] = [:]
        var stateOf: [String: (Bool, Bool)] = [:]
        var listOf: [String: (String, String)] = [:]
        for id in Set(everyone.map(\.nodeId)) {
            let node = index.nodes[id]
            let title = Links.plain(node?.title ?? "")
            taskOf[id] = (id, KText.isBlank(title) ? "Untitled task" : title)
            stateOf[id] = (node?.done ?? false, node?.inProgress ?? false)
            // The nearest list above the task, not the top of the chain.
            var next = node?.parentId, hops = 0
            while let at = next, hops < 64, let parent = index.nodes[at] {
                if parent.type == NodeType.list {
                    let name = Links.plain(parent.title ?? "")
                    listOf[id] = (parent.id, KText.isBlank(name) ? "Untitled list" : name)
                    break
                }
                next = parent.parentId
                hops += 1
            }
        }
        func workspace(_ s: FocusSession) -> String { index.nodes[s.nodeId]?.workspaceId ?? "" }
        let names = Dictionary(open.map { ($0.id, $0.name) }, uniquingKeysWith: { _, last in last })
        // Said under a row only while more than one workspace is open.
        let shown = open.count >= 2 ? names : [:]

        /// Sessions grouped by whatever `key` names them, ranked by time given, eight at most.
        func rollup(_ rows: [FocusSession], state: [String: (Bool, Bool)] = [:], place: ([FocusSession]) -> String? = { _ in nil },
                    key: (FocusSession) -> (String, String)?) -> [GroupStat] {
            struct Key: Hashable { var id: [UInt16], title: [UInt16] }
            var order: [Key] = []
            var groups: [Key: (name: (String, String), rows: [FocusSession])] = [:]
            for s in rows {
                guard let name = key(s) else { continue }
                let k = Key(id: Array(name.0.utf16), title: Array(name.1.utf16))
                if groups[k] == nil { order.append(k); groups[k] = (name, []) }
                groups[k]!.rows.append(s)
            }
            let out = order.map { k -> GroupStat in
                let (name, list) = groups[k]!
                let at = state[name.0] ?? (false, false)
                let spaces = Set(list.map(workspace))
                return GroupStat(key: name.0, title: name.1, sessions: list.count, totalSecs: secs(list), done: at.0, inProgress: at.1,
                                 tasks: Set(list.map(\.nodeId)).count, place: place(list), workspaceId: spaces.count == 1 ? spaces.first : nil)
            }
            return Array(out.enumerated()
                .sorted { $0.element.totalSecs != $1.element.totalSecs ? $0.element.totalSecs > $1.element.totalSecs : $0.offset < $1.offset }
                .map(\.element).prefix(8))
        }

        func tasksIn(_ rows: [FocusSession]) -> [GroupStat] {
            rollup(rows, state: stateOf, place: { $0.first.flatMap { listOf[$0.nodeId]?.1 ?? shown[workspace($0)] } }) { taskOf[$0.nodeId] }
        }

        // Who a session was: logins compare without case.
        func person(_ s: FocusSession) -> (String, String) {
            guard !mine(s), let by = s.by else { return ("", "You") }
            return (by.lowercased(), "@\(by)")
        }

        func cuts(_ rows: [FocusSession], _ all: [FocusSession]) -> Breakdown {
            var inList: [String: [FocusSession]] = [:]
            for s in rows { if let list = listOf[s.nodeId] { inList[list.0, default: []].append(s) } }
            return Breakdown(
                tasks: tasksIn(rows),
                lists: rollup(rows, place: { $0.first.flatMap { shown[workspace($0)] } }) { listOf[$0.nodeId] },
                workspaces: rollup(rows) { (workspace($0), names[workspace($0)] ?? "Workspace") },
                tasksInList: inList.mapValues(tasksIn),
                tasksInWorkspace: Dictionary(grouping: rows, by: workspace).mapValues(tasksIn),
                people: rollup(all, key: person),
                tasksByPerson: Dictionary(grouping: all) { person($0).0 }.mapValues(tasksIn),
                secs: secs(rows), count: rows.count, taskCount: Set(rows.map(\.nodeId)).count)
        }

        return FocusStats(
            todaySecs: secs(todays), todayCount: todays.count, weekSecs: secs(weekCounted), weekCount: weekCounted.count,
            days: days, week: cuts(weekCounted, everyoneWeek), allTime: cuts(counted.map(\.s), everyone),
            others: everyone.contains { !mine($0) })
    }
}

/// A length in words — `ui/format/Durations.kt`.
public enum Durations {
    /// 90 is "1h 30m", 120 "2h", 45 "45m", 0 "0m".
    public static func short(_ minutes: Int) -> String {
        let h = minutes / 60, m = minutes % 60
        return h == 0 ? "\(m)m" : m == 0 ? "\(h)h" : "\(h)h \(m)m"
    }
    /// `short` of a length in seconds; under a minute it says the seconds ("42s").
    public static func ofSeconds(_ secs: Int) -> String { secs < 60 ? "\(max(secs, 0))s" : short(secs / 60) }
    /// For VoiceOver: 90 is "1 hour 30 minutes".
    public static func spoken(_ minutes: Int) -> String {
        let h = minutes / 60, m = minutes % 60
        func unit(_ n: Int, _ one: String) -> String { n == 1 ? "1 \(one)" : "\(n) \(one)s" }
        return h == 0 ? unit(m, "minute") : m == 0 ? unit(h, "hour") : "\(unit(h, "hour")) \(unit(m, "minute"))"
    }
}
