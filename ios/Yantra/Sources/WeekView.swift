import SwiftUI
import YantraCore

/// The week as a page — `WeekHome.kt`. Which days are on it, what is on each and in what order are
/// `WeekModel`'s. Tasks are not dragged between days yet.
struct WeekView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Binding var path: NavigationPath

    /// Everything on the days the page scrolls through.
    @State private var days: CalendarDays = [:]
    @State private var someday: [Node] = []
    @State private var showingSomeday = false
    /// A day with nothing on it that was picked from the strip: it is on the page for that.
    @State private var opened: LocalDate?
    /// The key of the line at the top of the page.
    @State private var top: String?
    /// The blank line being written on: its key and its day (nil for Someday).
    @State private var writing: (key: String, day: LocalDate?)?
    @State private var text = ""
    @FocusState private var typing: Bool
    /// Each workspace's colour, read with the index: naming one reads its manifest, and the page is
    /// drawn again for every line that scrolls past.
    @State private var colours: [String: Int64] = [:]

    private var today: LocalDate { .today() }

    private var lines: [PageLine] {
        if showingSomeday { return WeekModel.somedayLines(someday) }
        return WeekModel.dayLines(WeekModel.window(today), days, today: today, opened: opened)
    }

    /// The week the strip shows: the one at the top of the page, else this one.
    private func shownWeek(_ lines: [PageLine]) -> [LocalDate] {
        let first = lines.first { $0.key == top }
        let place = WeekModel.placeInView(first, first.map { [$0] } ?? [])
        return WeekModel.weekOf(place?.week ?? today)
    }

    var body: some View {
        let lines = self.lines
        let week = shownWeek(lines)
        VStack(spacing: 0) {
            header(week)
            strip(week)
            page(lines)
        }
        .background(y.page.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .onAppear {
            rebuild(model.index)
            // After the page has been laid out, or there is nothing to scroll yet.
            if top == nil { DispatchQueue.main.async { top = "h|\(today.description)" } }
        }
        .onReceive(model.$index) { rebuild($0) }
        .onChange(of: model.taskOrder) { _, _ in rebuild(model.index) }
        // Back, a task opened from the week, the calendar: what is typed is written on the way.
        .onDisappear { writePending() }
    }

    private func rebuild(_ index: WorkspaceIndex) {
        let window = WeekModel.window(today)
        guard let from = window.first, let last = window.last else { return }
        let to = last.adding(days: 1)
        let device = CalendarChoice.enabled
            ? DeviceCalendars.shared.events(from: from.startOfDay(), to: to.startOfDay(), calendarIds: CalendarChoice.chosen)
            : []
        days = CalendarBucketer.bucket(nodes: Array(index.nodes.values), device: device, from: from, toExclusive: to, order: model.taskOrder)
        someday = WeekModel.someday(index, order: model.taskOrder)
        colours = model.workspaceColours
    }

    /// Puts a day on the page and brings it to the top.
    private func go(to day: LocalDate) {
        let window = WeekModel.window(today)
        guard let first = window.first, let last = window.last, day >= first, day <= last else { return }
        writePending()
        showingSomeday = false
        opened = day
        DispatchQueue.main.async { withAnimation { top = "h|\(day.description)" } }
    }

    private func header(_ week: [LocalDate]) -> some View {
        HStack(spacing: 10) {
            NavCircle(mark: .back) { writePending(); if !path.isEmpty { path.removeLast() } }.accessibilityIdentifier("nav.back")
            Text(WeekModel.monthTitle(week, today)).font(Face.display(24)).foregroundStyle(y.ink)
            Spacer()
            if week.first != WeekModel.mondayOf(today) || showingSomeday {
                Button("Today") { go(to: today) }.font(Face.text(13, .bold)).foregroundStyle(y.accentText)
            }
            Button(someday.isEmpty ? "Someday" : "Someday \(someday.count)") {
                writePending()
                showingSomeday.toggle()
                writing = nil
            }
            .font(Face.text(13, .bold)).foregroundStyle(showingSomeday ? y.accentText : y.secondary)
        }
        .padding(.horizontal, Layout.pageMargin).padding(.top, 8).padding(.bottom, 8)
        .readableColumn()
    }

    private func strip(_ week: [LocalDate]) -> some View {
        HStack(spacing: 0) {
            ForEach(week, id: \.self) { day in stripDay(day) }
        }
        .padding(.horizontal, Layout.pageMargin).padding(.bottom, 8)
        .contentShape(Rectangle())
        // A swipe along the dates steps a week.
        .gesture(DragGesture(minimumDistance: 30).onEnded { g in
            guard let monday = week.first else { return }
            go(to: monday.adding(days: g.translation.width < 0 ? 7 : -7))
        })
        .readableColumn()
    }

    private func stripDay(_ day: LocalDate) -> some View {
        let isToday = day == today
        let dot = WeekModel.hasOpen(days[day] ?? [])
        return Button { go(to: day) } label: {
            VStack(spacing: 3) {
                Text(String(Dates.long(day).prefix(1))).font(Face.text(10, .bold)).foregroundStyle(y.dim)
                Text("\(day.day)").font(Face.text(14, .semibold)).foregroundStyle(isToday ? y.onAccent : y.ink)
                    .frame(width: 30, height: 30).background(Circle().fill(isToday ? y.accent : .clear))
                Circle().fill(dot ? y.secondary : .clear).frame(width: 4, height: 4)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(Dates.long(day))
    }

    private func page(_ lines: [PageLine]) -> some View {
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 0) {
                ForEach(lines, id: \.key) { line in row(line, colours) }
                // Room for the last day to reach the top.
                Color.clear.frame(height: 400)
            }
            .scrollTargetLayout()
            .padding(.horizontal, Layout.pageMargin).readableColumn()
        }
        .scrollPosition(id: $top, anchor: .top)
        .scrollDismissesKeyboard(.interactively)
    }

    @ViewBuilder
    private func row(_ line: PageLine, _ colours: [String: Int64]) -> some View {
        switch line {
        case let .head(day): head(day)
        case let .week(start): weekName(start)
        case let .dated(day, item): dated(day, item, colours)
        case let .loose(node): task(node, under: nil, colours)
        case let .written(pending): Text(pending.title).font(Face.text(15)).foregroundStyle(y.muted).padding(.vertical, 8)
        case let .blank(day): blank(line.key, day)
        }
    }

    private func head(_ day: LocalDate?) -> some View {
        let name = day.map { Dates.dayName($0, today) } ?? "Someday"
        var note = day.map { Dates.besideName($0, today) } ?? "no date"
        if day == today {
            let items = days[today] ?? []
            let events = items.compactMap { item -> DayItem.EventItem? in if case let .event(e) = item { return e }; return nil }
            let booked = HomeDay.bookedMinutes(events, today: today)
            note = WeekModel.todayNote(WeekModel.withSittingsFolded(items), bookedMinutes: booked) ?? note
        }
        return HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(name).font(Face.text(17, .bold)).foregroundStyle(day == today ? y.accentText : y.ink)
            Text(note).font(Face.text(12)).foregroundStyle(y.muted)
        }
        .padding(.top, 18).padding(.bottom, 6)
    }

    private func weekName(_ start: LocalDate) -> some View {
        let week = WeekModel.weekOf(start)
        let span = Dates.weekSpan(week)
        let name = WeekModel.weekName(week, today)
        return HStack(spacing: 8) {
            SectionLabel(text: name ?? span)
            if name != nil { Text(span).font(Face.text(11)).foregroundStyle(y.dim) }
        }
        .padding(.top, 24)
    }

    @ViewBuilder
    private func dated(_ day: LocalDate, _ item: DayItem, _ colours: [String: Int64]) -> some View {
        switch item {
        case let .task(t):
            if let node = model.index.nodes[t.nodeId] { task(node, under: day, colours) }
        case let .event(e):
            happening(day, e.displayTitle, e.allDay ? nil : e.start)
        case let .device(d):
            happening(day, d.title, d.allDay ? nil : d.start)
        }
    }

    private func happening(_ day: LocalDate, _ title: String, _ start: LocalDateTime?) -> some View {
        let time = start.map { Clock.format($0.hour * 3600 + $0.minute * 60, is24: Clock.phone24) } ?? "All day"
        let plain = inlinePlain(title)
        return Button { path.append(Route.calendar(day.description)) } label: {
            HStack(spacing: 10) {
                YantraIcon(mark: .ring, size: YantraIcons.small, tint: y.secondary).frame(width: 23)
                Text(time).font(Face.mono(11)).foregroundStyle(y.muted)
                Text(plain.isEmpty ? "Event" : plain).font(Face.text(14.5)).foregroundStyle(y.ink).lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.vertical, 8).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func task(_ node: Node, under day: LocalDate?, _ colours: [String: Int64]) -> some View {
        WeekTaskLine(node: node, parts: parts(node, day, colours)) { path.append(Route.node(node.id)) }
    }

    private func parts(_ node: Node, _ day: LocalDate?, _ colours: [String: Int64]) -> [MetaPart] {
        var facts = model.index.rowMetaTask(node, list: model.index.owningList(of: node), workspaceColour: colours[node.workspaceId])
        facts.done = node.done
        let timing = model.timingId == node.id
        let context = RowMetaContext(today: today, now: RowContext.now(), listedUnder: day, showDate: !timing,
                                     timeOnLine: true, me: SyncSettings.login)
        return rowMetaParts(facts, context)
    }

    @ViewBuilder
    private func blank(_ key: String, _ day: LocalDate?) -> some View {
        if writing?.key == key {
            VStack(alignment: .leading, spacing: 0) {
                TextField("Write a task", text: $text)
                    .font(Face.text(15)).foregroundStyle(y.ink).focused($typing).submitLabel(.done)
                    .onSubmit { commit(day) }
                    .padding(.vertical, 8)
                // `#`, `~`, `@` and `[[` offer what they offer on the capture bar.
                CaptureSuggestions(text: $text, caret: text.utf16.count, lists: listNames, workspaceId: "", onCaret: { _ in })
                    .padding(.horizontal, -Layout.pageMargin)
            }
        } else {
            Button {
                // Another line was open: its words are written first. Words that make no task yet
                // come along to this one rather than being thrown away.
                writePending()
                writing = (key, day)
                DispatchQueue.main.async { typing = true }
            } label: {
                HStack {
                    YantraIcon(mark: .add, size: YantraIcons.small, tint: y.dim).frame(width: 23)
                    Spacer()
                }
                .frame(minHeight: 36).contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Write a task")
        }
    }

    private var listNames: [String] {
        // Every list, those in groups too: `knownLists` in `CalendarViewModel.kt`.
        model.index.allLists.filter { $0.type == NodeType.list }.map { inlinePlain($0.title ?? "") }
    }

    /// Done on an empty line puts it away; otherwise the line is written and another waits.
    private func commit(_ day: LocalDate?) {
        if text.trimmingCharacters(in: .whitespaces).isEmpty { writing = nil; return }
        if model.writeLine(text, on: day) { text = "" }
        DispatchQueue.main.async { typing = true }
    }

    /// Writes what is on the open line, on its own day. The field is emptied only once it is written.
    private func writePending() {
        guard let current = writing, model.writeLine(text, on: current.day) else { return }
        text = ""
    }
}

/// A task on the week: the glyph, the name, and its line. Swiped right to take it up, as on a list.
private struct WeekTaskLine: View {
    let node: Node
    let parts: [MetaPart]
    let onOpen: () -> Void
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @State private var swipe: CGFloat = 0

    var body: some View {
        let title = inlinePlain(node.title ?? "")
        HStack(alignment: .top, spacing: 12) {
            YantraCheckbox(state: node.done ? .done : node.inProgress ? .inProgress : .open, size: 23,
                           frameTint: node.done ? nil : y.priority(node.priority), swipeProgress: swipe) { model.toggleDone(node) }
                .accessibilityLabel(node.done ? "Mark not done" : "Mark done")
            VStack(alignment: .leading, spacing: 3) {
                Text(title.isEmpty ? "Untitled" : title)
                    .font(Face.text(15, .medium)).foregroundStyle(node.done ? y.dim : y.ink).lineLimit(2)
                    .strikethrough(node.done)
                MetaLine(parts: parts)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityElement(children: .combine)
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { onOpen() }
        }
        .padding(.vertical, 8)
        .contentShape(Rectangle())
        .onTapGesture(perform: onOpen)
        .swipeToProgress($swipe, enabled: !node.done, inProgress: node.inProgress) { model.toggleInProgress(node) }
    }
}
