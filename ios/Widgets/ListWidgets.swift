import AppIntents
import EventKit
import SwiftUI
import WidgetKit
import YantraCore

// MARK: - the target picker: any list, smart list or task

struct ListEntity: AppEntity {
    static var typeDisplayRepresentation: TypeDisplayRepresentation = "List"
    static var defaultQuery = ListQuery()
    var id: String
    var title: String
    var kind: String
    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(title)", subtitle: kind == NodeType.smartList ? "Smart list" : kind == NodeType.task ? "Task" : "List") }
}

struct ListQuery: EntityStringQuery {
    func entities(for identifiers: [String]) async throws -> [ListEntity] { all().filter { identifiers.contains($0.id) } }
    /// `searchBindable` in `Daos.kt`: lists, smart lists and tasks at any depth, so a list filed in a
    /// group can be found. Smart lists, then lists, then tasks; a match at the start first; open
    /// before done; shorter titles first.
    func entities(matching string: String) async throws -> [ListEntity] {
        let q = string.trimmingCharacters(in: .whitespaces)
        let lower = q.lowercased()
        func key(_ c: Candidate) -> (Int, Int, Int, Int) {
            let kind: Int = c.entity.kind == NodeType.smartList ? 0 : (c.entity.kind == NodeType.list ? 1 : 2)
            let start: Int = c.title.lowercased().hasPrefix(lower) ? 0 : 1
            return (kind, start, c.done ? 1 : 0, c.title.count)
        }
        let found = all(AppGroup.readIndex()).filter { $0.named && (q.isEmpty || $0.title.localizedCaseInsensitiveContains(q)) }
        let ordered = found.sorted { a, b in
            let ka = key(a), kb = key(b)
            if ka != kb { return ka < kb }
            return a.title.localizedCaseInsensitiveCompare(b.title) == .orderedAscending
        }
        return ordered.prefix(40).map(\.entity)
    }
    /// What is offered before anything is typed: the top-level lists and smart lists, as Android's
    /// picker browses them. Lists inside groups are found by searching.
    func suggestedEntities() async throws -> [ListEntity] {
        let ix = AppGroup.readIndex()
        return all(ix).filter { $0.entity.kind != NodeType.task && ix.nodes[$0.entity.id]?.parentId == nil }.map(\.entity)
    }
    func all() -> [ListEntity] { all(AppGroup.readIndex()).map(\.entity) }

    private struct Candidate { let entity: ListEntity; let named: Bool; let done: Bool; var title: String { entity.title } }
    private func all(_ ix: WorkspaceIndex) -> [Candidate] {
        (ix.allLists + ix.nodes.values.filter { $0.type == NodeType.task }.sorted(by: Node.byRank)).map { n in
            let plain = inlinePlain(n.title ?? "")
            return Candidate(entity: ListEntity(id: n.id, title: plain.isEmpty ? "Untitled" : plain, kind: n.type), named: !plain.isEmpty, done: n.done)
        }
    }
}

struct ListWidgetIntent: WidgetConfigurationIntent {
    static var title: LocalizedStringResource = "List"
    static var description = IntentDescription("Show a list's tasks on your home screen")
    @Parameter(title: "Shows") var target: ListEntity?
    @Parameter(title: "Opacity", default: 94.0, controlStyle: .slider, inclusiveRange: (50.0, 100.0)) var opacity: Double
}

// MARK: - rows

struct WidgetRow: Identifiable {
    let id: String, title: String, done: Bool, inProgress: Bool, priority: String?, due: String?, overdue: Bool, labels: [String], origin: String?, reminder: Bool
}

struct ListSnapshot {
    var title: String
    var summary: String
    /// What is drawn and in what order: tasks by their id in `rows`, and on Today the day's events.
    var sections: [TodaySection]
    private(set) var rows: [String: WidgetRow] = [:]
    var targetId: String?
    var isSmart: Bool
    var isToday = false

    init(title: String, summary: String, sections: [TodaySection], rows: [WidgetRow] = [], targetId: String?, isSmart: Bool, isToday: Bool = false) {
        self.title = title; self.summary = summary; self.sections = sections; self.targetId = targetId
        self.isSmart = isSmart; self.isToday = isToday
        for row in rows { self.rows[row.id] = row }
    }
}

enum WidgetData {
    /// One for the process: making an `EKEventStore` is not free.
    private static let store = EKEventStore()

    /// Today's events of both kinds. Without the calendar permission, or with calendars turned off in the
    /// app, only Yantra's own.
    private static func happening(_ ix: WorkspaceIndex, today: LocalDate) -> [DayItem] {
        let device: [DeviceEvent] = CalendarChoice.enabled
            ? DeviceEvents.read(from: today.startOfDay(), to: today.adding(days: 1).startOfDay(), calendarIds: CalendarChoice.chosen, store: store)
            : []
        return TodayEvents.happening(Array(ix.nodes.values), device: device, today: today)
    }

    private static func plain(_ rows: [WidgetRow]) -> [TodaySection] { [TodaySection(items: rows.map { .task($0.id) })] }

    static func snapshot(targetId: String?, forceToday: Bool, hideTodayDue: Bool) -> ListSnapshot {
        let ix = AppGroup.readIndex()
        let node: Node? = forceToday ? ix.node(systemKey: SystemKey.today) : targetId.flatMap { ix.nodes[$0] }
        guard let n = node else { return ListSnapshot(title: forceToday ? "Today" : "Yantra list", summary: "", sections: [], targetId: nil, isSmart: forceToday) }
        let isSmart = n.type == NodeType.smartList
        func row(_ t: Node) -> WidgetRow {
            var due: String? = nil
            if let d = t.due { due = dueText(d); if hideTodayDue, due == "Today" { due = nil } }
            let origin = isSmart ? ix.ancestors(of: t.id).last { $0.type == NodeType.list }?.title : nil
            return WidgetRow(id: t.id, title: inlinePlain(t.title ?? ""), done: t.done, inProgress: t.inProgress, priority: t.priority, due: due,
                             overdue: overdue(t), labels: t.labels, origin: origin, reminder: !(t.due?.reminders.isEmpty ?? true))
        }
        if isSmart, let def = ix.smartLists[n.id] {
            let tasks: [Node] = SmartListQuery.run(def, in: ix, order: AppGroup.taskOrder)
            let open: [WidgetRow] = tasks.map(row)
            let count = "\(open.count) task\(open.count == 1 ? "" : "s")"
            guard forceToday else {
                return ListSnapshot(title: inlinePlain(n.title ?? "List"), summary: count, sections: plain(open), rows: open, targetId: n.id, isSmart: true)
            }
            let today = LocalDate.today()
            var done: [WidgetRow] = []
            if let f = def.filter, let flipped = completedVariant(f) {
                let doneDef = SmartListDef(nodeId: def.nodeId, scopeRootId: def.scopeRootId, filterJson: FilterJSON.encode(flipped), sortJson: def.sortJson)
                let todayStart = today.startOfDay()
                let all: [Node] = SmartListQuery.run(doneDef, in: ix, order: AppGroup.taskOrder)
                done = all.filter { ($0.doneAt?.startOfDay() ?? .distantPast) >= todayStart }.prefix(3).map(row)
            }
            let shown = Set(tasks.map(\.id))
            let day: [DayItem] = happening(ix, today: today)
            let sections: [TodaySection] = TodayEvents.sections(tasks.map { TodayTask($0, today: today) }, done: done.map(\.id),
                                                                events: TodayEvents.events(day, shown: shown), today: today,
                                                                sittings: TodayEvents.sittings(day, shown: shown))
            let summary = done.isEmpty ? count : "\(open.count) of \(open.count + done.count)"
            return ListSnapshot(title: inlinePlain(n.title ?? "Today"), summary: summary, sections: sections, rows: open + done,
                                targetId: n.id, isSmart: true, isToday: true)
        }
        let kids = ix.children(of: n.id).filter { $0.type == NodeType.task }
        let open = TaskOrdering.sort(kids.filter { !$0.done }, by: AppGroup.taskOrder).map(row)
        return ListSnapshot(title: inlinePlain(n.title ?? "List"), summary: "\(kids.filter(\.done).count) of \(kids.count) done", sections: plain(open), rows: open, targetId: n.id, isSmart: false)
    }

    static func dueText(_ d: DueSpec) -> String {
        let today = LocalDate.today()
        func day(_ x: LocalDate) -> String {
            if x == today { return "Today" }; if x == today.adding(days: 1) { return "Tomorrow" }; if x == today.adding(days: -1) { return "Yesterday" }
            let f = DateFormatter(); f.dateFormat = x.year == today.year ? "d MMM" : "d MMM yyyy"; return f.string(from: x.startOfDay())
        }
        switch d.value {
        case let .allDay(x): return day(x)
        case let .at(t): let f = DateFormatter(); f.dateFormat = "HH:mm"; return day(.of(t)) + " " + f.string(from: t)
        }
    }
    static func overdue(_ n: Node) -> Bool {
        // By the day, as the sections are: 09:00 this morning is under TODAY and is not late yet.
        if let d = n.dueDate, d < LocalDate.today().startOfDay() { return true }
        if let dl = n.deadline, dl < .today() { return true }
        return false
    }
}

// MARK: - widgets

struct ListEntry: TimelineEntry { let date: Date; let snap: ListSnapshot; let opacity: Double }

struct ListProvider: AppIntentTimelineProvider {
    func placeholder(in context: Context) -> ListEntry { ListEntry(date: Date(), snap: ListSnapshot(title: "Yantra list", summary: "", sections: [], targetId: nil, isSmart: false), opacity: 0.94) }
    func snapshot(for c: ListWidgetIntent, in context: Context) async -> ListEntry { entry(c) }
    func timeline(for c: ListWidgetIntent, in context: Context) async -> Timeline<ListEntry> {
        // Also at midnight, when "Today" and "Tomorrow" on the rows change meaning and tasks fall overdue.
        let midnight = LocalDate.today().adding(days: 1).startOfDay()
        return Timeline(entries: [entry(c)], policy: .after(min(midnight, Date().addingTimeInterval(1800))))
    }
    func entry(_ c: ListWidgetIntent) -> ListEntry { ListEntry(date: Date(), snap: WidgetData.snapshot(targetId: c.target?.id, forceToday: false, hideTodayDue: false), opacity: Double(c.opacity) / 100) }
}

struct ListWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(kind: "ie.shoonya.yantra.list", intent: ListWidgetIntent.self, provider: ListProvider()) { e in
            ListPanel(entry: e).containerBackground(SharedPalette().surface.opacity(e.opacity), for: .widget)
        }
        .configurationDisplayName("List")
        .description("Show a list's tasks on your home screen")
        .supportedFamilies([.systemMedium, .systemLarge])
    }
}

struct TodayProvider: TimelineProvider {
    func placeholder(in context: Context) -> ListEntry { ListEntry(date: Date(), snap: ListSnapshot(title: "Today", summary: "", sections: [], targetId: nil, isSmart: true), opacity: 0.94) }
    func getSnapshot(in context: Context, completion: @escaping (ListEntry) -> Void) { completion(entry()) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<ListEntry>) -> Void) {
        // Refresh at the next midnight so "Today" is today's.
        let midnight = LocalDate.today().adding(days: 1).startOfDay()
        completion(Timeline(entries: [entry()], policy: .after(min(midnight, Date().addingTimeInterval(1800)))))
    }
    func entry() -> ListEntry { ListEntry(date: Date(), snap: WidgetData.snapshot(targetId: nil, forceToday: true, hideTodayDue: true), opacity: 0.94) }
}

struct TodayWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "ie.shoonya.yantra.today", provider: TodayProvider()) { e in
            TodayBody(entry: e)
        }
        .configurationDisplayName("Today")
        .description("Today's and overdue tasks at a glance")
        .supportedFamilies([.systemMedium, .systemLarge, .accessoryRectangular])
    }
}

struct TodayBody: View {
    @Environment(\.widgetFamily) var family
    let entry: ListEntry
    var body: some View {
        if family == .accessoryRectangular {
            // No room for what is over, nor for what was finished.
            let left: [TodayItem] = TodayEvents.fitting(entry.snap.sections, budget: 0, now: LocalDateTime.of(entry.date)).flatMap(\.items).filter { item in
                if case let .task(id) = item { return entry.snap.rows[id]?.done == false }
                return true
            }
            VStack(alignment: .leading, spacing: 1) {
                Text("TODAY · \(left.count)").font(.system(size: 10, weight: .bold, design: .monospaced))
                // Titles on the lock screen, tasks' and meetings', are redacted while the phone is locked.
                ForEach(Array(left.prefix(3).enumerated()), id: \.offset) { _, item in
                    Text(line(item)).font(.system(size: 12, weight: .medium)).lineLimit(1).privacySensitive()
                }
            }.containerBackground(for: .widget) { Color.clear }.widgetURL(YantraLink.open(entry.snap.targetId))
        } else {
            ListPanel(entry: entry).containerBackground(SharedPalette().surface.opacity(entry.opacity), for: .widget)
        }
    }

    private func line(_ item: TodayItem) -> String {
        switch item {
        case let .task(id):
            let title = entry.snap.rows[id]?.title ?? ""
            return title.isEmpty ? "Untitled" : title
        case let .event(e):
            guard let time = e.time else { return e.title }
            return YantraCore.Clock.format(time) + " " + e.title
        }
    }
}

struct ListPanel: View {
    @Environment(\.widgetFamily) var family
    let entry: ListEntry
    var body: some View {
        let p = SharedPalette()
        let compact = family == .systemMedium
        let rowTitle: CGFloat = compact ? 13 : 15, meta: CGFloat = compact ? 11 : 12, box: CGFloat = compact ? 19 : 23
        VStack(alignment: .leading, spacing: compact ? 3 : 7) {
            HStack(alignment: .firstTextBaseline, spacing: 8) {
                let heading = Text(entry.snap.title).font(SharedFace.text(compact ? 15 : 19, bold: true)).foregroundStyle(p.ink).lineLimit(1)
                if let open = YantraLink.open(entry.snap.targetId) { Link(destination: open) { heading } } else { heading }
                Text(entry.snap.summary).font(SharedFace.text(compact ? 11 : 12.5)).foregroundStyle(p.dim)
                Spacer()
                if let add = YantraLink.quickAdd(entry.snap.targetId) {
                    Link(destination: add) {
                        ZStack { bhupuraPath(26).fill(p.accent.opacity(0.16)); MarkIcon(mark: .add, size: YantraIcons.small, color: p.accent) }.frame(width: 26, height: 26)
                    }
                    .accessibilityLabel("Add task")
                }
            }
            let budget = compact ? WidgetRows.medium : WidgetRows.large
            let sections: [TodaySection] = TodayEvents.fitting(entry.snap.sections, budget: budget, now: LocalDateTime.of(entry.date))
            if sections.allSatisfy(\.items.isEmpty) {
                Spacer()
                VStack(spacing: 6) {
                    AppMark(size: 24, color: p.accent)
                    Text(entry.snap.targetId == nil ? "Tap and hold to set up" : (entry.snap.isToday ? "Nothing left today" : "All clear")).font(SharedFace.text(12)).foregroundStyle(p.dim)
                }.frame(maxWidth: .infinity)
                Spacer()
            } else {
                // Worked out before the view, in plain code: what fits, header and rows together.
                let fit = WidgetRows.fit(sections.map { WidgetRows.Section(rows: $0.items.count, headed: $0.header != nil) }, budget: budget)
                ForEach(Array(sections.enumerated()), id: \.offset) { i, s in
                    if fit[i] > 0 {
                        if let h = s.header {
                            if i > 0 { Rectangle().fill(p.ink.opacity(0.09)).frame(height: 1) }
                            Text(h).font(SharedFace.text(compact ? 10 : 11, bold: true)).foregroundStyle(s.urgent ? p.overdue : p.dim)
                        }
                        ForEach(Array(s.items.prefix(fit[i]).enumerated()), id: \.offset) { _, item in
                            switch item {
                            case let .task(id):
                                if let r = entry.snap.rows[id] {
                                    RowView(row: r, titleSize: rowTitle, metaSize: meta, box: box, titleLines: compact ? 1 : 2)
                                }
                            case let .event(e):
                                EventRow(event: e, titleSize: rowTitle, metaSize: meta, box: box)
                            }
                        }
                    }
                }
                Spacer(minLength: 0)
            }
        }
        // Anything that still does not fit is cut at the bottom, never the title at the top.
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }
}

/// Something that happens rather than something to do (Android's `EventRow`): a small ring where a task
/// has its glyph, since there is nothing to tick, then the time, then the title, quieter when it is
/// somebody else's meeting. A tap opens the calendar on today.
struct EventRow: View {
    let event: TodayEvent
    let titleSize: CGFloat, metaSize: CGFloat, box: CGFloat

    var body: some View {
        if let calendar = URL(string: "yantra://calendar/\(LocalDate.today())") {
            Link(destination: calendar) { words }
        } else { words }
    }

    private var words: some View {
        let p = SharedPalette()
        return HStack(alignment: .center, spacing: 8) {
            Circle().stroke(p.dim, lineWidth: box * 1.7 / 24).frame(width: box * 6.3 / 24, height: box * 6.3 / 24)
                .frame(width: box, height: box)
            if let time = event.time {
                Text(YantraCore.Clock.format(time)).font(SharedFace.text(metaSize, bold: true)).foregroundStyle(p.dim).lineLimit(1).fixedSize()
                    .privacySensitive()
            }
            Text(event.title).font(SharedFace.text(titleSize)).foregroundStyle(event.ours ? p.ink : p.secondary).lineLimit(1)
                .privacySensitive()
            Spacer(minLength: 0)
        }
    }
}

struct RowView: View {
    let row: WidgetRow
    let titleSize: CGFloat, metaSize: CGFloat, box: CGFloat
    var titleLines = 2
    var body: some View {
        let p = SharedPalette()
        HStack(alignment: .top, spacing: 8) {
            Button(intent: ToggleDoneIntent(taskId: row.id)) {
                ZStack {
                    if !row.done { bhupuraPath(box).stroke(row.priority?.lowercased() == "high" ? p.overdue : row.priority?.lowercased() == "medium" ? Color(argb: 0xFFEF9F27) : p.secondary, lineWidth: 1.3) }
                    if row.inProgress { Circle().fill(p.accent.opacity(0.18)).frame(width: box * 0.5); Circle().stroke(p.accent, lineWidth: 1.5).frame(width: box * 0.5) }
                    if row.done { Circle().fill(p.accent).frame(width: box * 0.26) }
                }.frame(width: box, height: box)
            }.buttonStyle(.plain)
            .accessibilityLabel(row.done ? "Mark not done" : "Mark done")
            if let open = YantraLink.open(row.id) { Link(destination: open) { words } } else { words }
            Spacer(minLength: 0)
        }
    }

    private var words: some View {
        let p = SharedPalette()
        return VStack(alignment: .leading, spacing: 1) {
            Text(row.title.isEmpty ? "Untitled" : row.title).font(SharedFace.text(titleSize, bold: !row.done)).foregroundStyle(row.done ? p.dim : p.ink).strikethrough(row.done, color: p.accent).lineLimit(titleLines)
                // Redacted on a locked phone, in StandBy and beside the lock screen; as it is otherwise.
                .privacySensitive()
            if !row.done {
                let parts = [row.due].compactMap { $0 } + row.labels.prefix(2).map { "#\($0)" } + [row.origin].compactMap { $0 }
                if !parts.isEmpty {
                    HStack(spacing: 4) {
                        if row.reminder { MarkIcon(mark: .alarm, size: metaSize, color: p.dim) }
                        Text(parts.joined(separator: " · ")).font(SharedFace.mono(metaSize)).foregroundStyle(row.overdue ? p.overdue : p.dim).lineLimit(1)
                    }
                    .privacySensitive()
                }
            }
        }
    }
}

/// One-tap capture into the Inbox. On the lock screen too, which Android has no counterpart for.
struct QuickAddWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "ie.shoonya.yantra.quickadd", provider: QuickAddProvider()) { _ in
            QuickAddTile()
        }
        .configurationDisplayName("New task")
        .description("One-tap task capture into your Inbox")
        .supportedFamilies([.systemSmall, .accessoryCircular])
    }
}

struct QuickAddEntry: TimelineEntry { let date: Date }
struct QuickAddProvider: TimelineProvider {
    func placeholder(in context: Context) -> QuickAddEntry { QuickAddEntry(date: Date()) }
    func getSnapshot(in context: Context, completion: @escaping (QuickAddEntry) -> Void) { completion(QuickAddEntry(date: Date())) }
    func getTimeline(in context: Context, completion: @escaping (Timeline<QuickAddEntry>) -> Void) { completion(Timeline(entries: [QuickAddEntry(date: Date())], policy: .never)) }
}

struct QuickAddTile: View {
    @Environment(\.widgetFamily) var family
    var body: some View {
        let p = SharedPalette()
        Group {
            if family == .accessoryCircular {
                ZStack { AccessoryWidgetBackground(); MarkIcon(mark: .add, size: YantraIcons.large, color: .primary) }
                    .containerBackground(for: .widget) { Color.clear }
            } else {
                VStack(spacing: 10) {
                    MarkIcon(mark: .add, size: YantraIcons.large, color: p.onAccent)
                    Text("New task").font(SharedFace.text(15, bold: true)).foregroundStyle(p.onAccent)
                }.frame(maxWidth: .infinity, maxHeight: .infinity).containerBackground(p.accent, for: .widget)
            }
        }
        .widgetURL(URL(string: "yantra://quickadd"))
    }
}
