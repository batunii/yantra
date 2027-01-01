import SwiftUI
import YantraCore

/// A list page or a smart list: task rows in the two-line grammar, a capture bar at the bottom.
struct ListView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Binding var path: NavigationPath
    let nodeId: String
    let isSmart: Bool
    @State private var capture = ""
    @State private var showDone = false
    @State private var editingRules = false
    /// Tasks that were open when this list was opened, and stay in place for as long as it is.
    ///
    /// Ticking one used to take it out from under your finger the same instant: the row vanished
    /// into the Done section and everything below jumped up a line. That is the wrong feedback for
    /// the commonest action in the app — you cannot see what you just did, and if it was the wrong
    /// row you cannot see that either.
    ///
    /// So a finished task is struck through **where it is**, and the list tidies itself the next
    /// time you come to it. Held by id rather than by copying the rows, so everything else about
    /// them — the title, the labels, the ring — stays live.
    @State private var standing: Set<String> = []
    /// The open rows as last drawn, which is where a row ticked since then stays.
    @State private var drawn: [String] = []

    /// The row being carried to another place in the list, and the page it was picked up from.
    @State private var lifter = RowLifter()
    @State private var lifted: PageDoc?
    @State private var liftedRows: [String] = []
    /// A finished row is held to be chosen. It is not carried.
    @State private var doneLifter = RowLifter()
    /// The rows chosen, while rows are being chosen, and the page as they were chosen on.
    @State private var choice = LineChoice()
    @State private var chosenOn: PageDoc?

    private var node: Node? { model.index.nodes[nodeId] }

    /// What this view has already said. A plain list page has no rule — its rule is "children of
    /// this page", which pins the list by construction; a smart list hands over its own filter.
    private var grammar: RowGrammar {
        Salience.grammar(ViewContext(filter: isSmart ? model.index.smartLists[nodeId]?.filter : nil,
                                     singleWorkspace: model.allStores.count <= 1))
    }
    /// Every task in the list, however it is gathered.
    private var allRows: [Node] {
        guard let n = node else { return [] }
        if isSmart { return model.smartListRows(n) + model.completedRows(n) }
        // A list is a list of tasks **and events** — `NodePageScreen`'s rule. An event is written
        // here deliberately: the calendar puts a new event and every meeting you open on the Inbox.
        // Filtering them out made the page lie — an Inbox holding two meetings read "Empty", and the
        // only way back to one was the day it happened to fall on.
        //
        // **A sitting is the exception to that exception** (17d0beb). It is written here too, right
        // under its task, but it is that task seen as an hour, and the task's own row is already on
        // the page saying so — drawn, it read as the same item twice. The file still holds it, and
        // the calendar still shows it.
        return model.index.children(of: n.id).filter {
            $0.type == NodeType.task || ($0.type == NodeType.event && $0.event?.forTaskId == nil)
        }
    }
    /// The phone's task order. A smart list's query has already applied it, before the rule's own sort;
    /// a page's rows come in file order. Only how the rows are laid out: the file is never rewritten.
    private func openOf(_ all: [Node]) -> [Node] {
        let open = all.filter { !$0.done }
        return TaskOrdering.holding(all.filter { $0.done && standing.contains($0.id) },
                                    in: isSmart ? open : TaskOrdering.sort(open, by: model.taskOrder), drawn: drawn)
    }
    private func doneOf(_ all: [Node]) -> [Node] {
        let done = all.filter { $0.done && !standing.contains($0.id) }
        return isSmart ? done : TaskOrdering.sort(done, by: model.taskOrder)
    }

    var body: some View {
        // Gathered once a pass: a smart list's query ran about six times for every redraw.
        let rows = allRows
        let openRows = openOf(rows)
        let doneRows = doneOf(rows)
        VStack(spacing: 0) {
            header(rows, shown: (openRows + (showDone ? doneRows : [])).map(\.id))
            ScrollView {
                VStack(alignment: .leading, spacing: 3) {
                    if isSmart { AbsentWorkspacesNote(viewId: nodeId) }
                    if openRows.isEmpty && doneRows.isEmpty {
                        ComposedEmpty(line: isSmart ? "Nothing matches right now" : "Nothing here yet")
                    } else if openRows.isEmpty {
                        ComposedEmpty(line: "All done here")
                    }
                    // Once for the screen: a workspace's name is read from its manifest.
                    let colours = model.workspaceColours
                    VStack(alignment: .leading, spacing: 3) {
                        ForEach(openRows) { row in
                            Group {
                                if row.type == NodeType.event {
                                    EventBlockRow(node: row) { lifter.tap { path.append(Route.node(row.id)) } }
                                } else {
                                    taskRow(row, colours, lifter)
                                }
                            }
                            .tickable(choice.on, picked: choice.ids.contains(row.id), name: name(of: row)) {
                                lifter.tap { choice.flip(row.id) }
                            }
                            .liftable(row.id, lifter, grip: !isSmart && row.type == NodeType.task)
                        }
                    }
                    .carriesRows(lifter, liftRules(openRows))
                    if !doneRows.isEmpty {
                        HStack {
                            SectionLabel(text: "Done · \(doneRows.count)")
                            Spacer()
                            Button(showDone ? "Hide" : "Show") { withAnimation { showDone.toggle() } }.font(Face.text(12, .bold)).foregroundStyle(y.accentText)
                        }.padding(.top, 18).padding(.bottom, 4)
                        if showDone {
                            VStack(alignment: .leading, spacing: 3) {
                                ForEach(doneRows) { row in
                                    taskRow(row, colours, doneLifter)
                                        .tickable(choice.on, picked: choice.ids.contains(row.id), name: name(of: row)) {
                                            doneLifter.tap { choice.flip(row.id) }
                                        }
                                        .liftable(row.id, doneLifter, grip: false)
                                }
                            }
                            .carriesRows(doneLifter, heldRules(doneRows))
                        }
                    }
                    Spacer().frame(height: 20)
                }
                .padding(.horizontal, Layout.pageMargin).padding(.top, 10).readableColumn()
            }
            // Capture is always open — writing something down should never cost a mode — and the
            // player slots in above it, so the field is pinned to the screen edge whatever is or is
            // not running.
            if choice.on, let chosenOn {
                ChoiceBar(page: chosenOn, choice: $choice, onPage: false)
            } else { BottomBar(onOpenNow: { path.append(Route.focus($0.nodeId)) }) {
                if !isSmart || model.index.smartLists[nodeId]?.captureHome != nil {
                    QuickAddBar(text: $capture, placeholder: "Add a task…",
                                workspaceId: node?.workspaceId ?? "") {
                        // Send or Return on an empty field writes nothing.
                        guard !capture.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return }
                        model.capture(capture, into: node); capture = ""
                    }
                }
            } }
        }
        // Pull the list down to sync. The one deliberate, waited-for sync in the app: everything
        // else happens on its own and says so quietly in the chrome. This one is asked for, so it
        // holds the spinner until the pass is done and then says what the pass came to.
        // Scrolling the list away is how a person says they are done typing, so the keyboard goes
        // with the gesture rather than needing a second one aimed at a Done key.
        .scrollDismissesKeyboard(.interactively)
        .refreshable { await model.syncNowAndWait() }
        .background(y.page.ignoresSafeArea())
        .navigationBarBackButtonHidden(true)
        .toolbar(.hidden, for: .navigationBar)
        .onAppear {
            // What was open when you arrived. Recomputed on every appearance, which is what makes
            // "the next time you open it" the moment the list tidies up — including coming back to
            // it from a task page.
            standing = Set(allRows.filter { !$0.done }.map(\.id))
            if LaunchRoute.rulesFor == nodeId { editingRules = true }
        }
        // A task that turns up while the list is open — added in the bar, synced in — is held in
        // place too, or ticking what you just added threw it straight into Done.
        .onChange(of: rows.filter { !$0.done }.map(\.id)) { _, open in standing.formUnion(open) }
        .onChange(of: openRows.map(\.id), initial: true) { _, now in drawn = now }
        // The list with the row in its new place has come, or one that is not the list under the finger.
        .onReceive(model.$index) { _ in
            if lifter.carrying, page?.blocks != lifted?.blocks { lifter.cancel() }
            lifter.settled()
            guard choice.on else { return }
            let now = page
            choice.follow(from: chosenOn, to: now)
            chosenOn = now
        }
        .backLeavesFirst(choice.on) { choice.stop() }
        .sheet(isPresented: $editingRules) { if let n = node { SmartListBuilder(editing: n, path: $path) } }
    }

    private func name(of row: Node) -> String {
        let words = inlinePlain(row.title ?? "") { model.index.title(of: $0) }
        return words.isEmpty ? "Empty line" : words
    }

    private func taskRow(_ row: Node, _ colours: [String: Int64], _ lifter: RowLifter) -> some View {
        TaskRow(node: row, showOrigin: isSmart, grammar: grammar, workspaceColour: colours[row.workspaceId],
                onOpen: { lifter.tap { path.append(Route.node(row.id)) } }, tap: lifter.tap)
    }

    // MARK: carrying a row

    private var page: PageDoc? { model.storeFor(nodeId).readPage(nodeId) }

    /// A list of its own only: a smart list is the answer to a question, and has no order to change.
    private func liftRules(_ rows: [Node]) -> LiftRules {
        let tasks: Set<String> = isSmart ? [] : Set(rows.filter { $0.type == NodeType.task }.map(\.id))
        return LiftRules(keys: rows.map(\.id), hold: { tasks.contains($0) ? LiftRules.row : nil },
                         begin: { key in pickUp(key, rows) }, drop: putDown, held: choose,
                         sorted: model.taskOrder == .asWritten ? nil : saySorted)
    }

    private func heldRules(_ rows: [Node]) -> LiftRules {
        LiftRules(keys: rows.map(\.id), hold: { _ in isSmart ? nil : LiftRules.row },
                  begin: { ($0, false) }, drop: { _, _ in false }, held: choose, sorted: {})
    }

    /// Held and let go where it was: rows are being chosen now, this one first.
    private func choose(_ id: String) {
        guard let now = page else { return }
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        chosenOn = now
        choice.held(id)
    }

    /// Put in order by a rule, a list cannot also be put in order by hand.
    private func saySorted() {
        let by: String = model.taskOrder.label.lowercased()
        model.refusal = "Sorted by \(by) \u{2014} choose \u{201C}As written\u{201D} in Settings to arrange by hand"
    }

    private func pickUp(_ key: String, _ rows: [Node]) -> (key: String, wait: Bool)? {
        guard let now = page else { return nil }
        lifted = now
        liftedRows = rows.map(\.id)
        // The screen is drawn from the index. A row that is not where it says is not carried by it.
        let here = Set(WorkspaceWriter.lineIds(now))
        guard liftedRows.allSatisfy(here.contains) else { return nil }
        return (key, false)
    }

    private func putDown(_ key: String, _ to: Int) -> Bool {
        guard let lifted else { return false }
        let ids: [String] = WorkspaceWriter.lineIds(lifted)
        guard let from = ids.firstIndex(of: key) else { return false }
        let shown: [Int] = liftedRows.compactMap { ids.firstIndex(of: $0) }
        var came = WorkspaceWriter.Dropped.changed
        let wrote = model.write {
            came = try model.writerFor(nodeId).moveRow(pageId: nodeId, from: from, to: to, among: shown, of: lifted.blocks)
        }
        if wrote, came == .changed { model.refusal = "This list changed meanwhile, so the task stays where it was" }
        return came == .moved
    }

    private func header(_ allRows: [Node], shown: [String]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            if choice.on { ChoiceHeader(choice: $choice, shown: shown) } else { HStack {
                // Guarded: a second tap landing during the pop, or a link that reset the path, would
                // otherwise trap on an empty path.
                NavCircle(mark: .back) { if !path.isEmpty { path.removeLast() } }.accessibilityIdentifier("nav.back")
                Spacer()
                // No focus control here. A session is time given to **one thing**, and the file it
                // is written to names a task — `NodePageScreen` gates the same control on
                // `isTask`. A list offering to be focused on was offering to start a clock against
                // a container, which the stats screen would then have to report as work done on
                // nothing in particular.
                if isSmart {
                    Menu { Button("Edit rules") { editingRules = true } } label: {
                        YantraIcon(mark: .more, size: YantraIcons.medium, tint: y.secondary).frame(width: 38, height: 38).background(Circle().fill(y.ink.opacity(0.05)))
                    }
                    .accessibilityLabel("More")
                }
            } }
            if isSmart {
                smartBrief
            }
            Text(inlinePlain(node?.title ?? "").isEmpty ? "Untitled" : inlinePlain(node?.title ?? "")).font(Face.display(isSmart ? 22 : 32)).tracking(-0.6).foregroundStyle(y.ink).lineLimit(3)
            if !isSmart, let n = node {
                let kids = model.index.children(of: n.id).filter { $0.type == NodeType.task }
                // "Empty" only when it is: a page of meetings and no tasks has nothing to count, and
                // saying it is empty is the lie the event rows exist to stop telling.
                if !kids.isEmpty || allRows.isEmpty {
                    Text(kids.isEmpty ? "Empty" : "\(kids.filter(\.done).count) of \(kids.count) done").font(Face.text(13)).foregroundStyle(y.muted)
                }
            }
        }
        .padding(.horizontal, Layout.pageMargin).padding(.top, 8).padding(.bottom, 16)
        // The band runs the full width of the glass; the words in it line up with the rows below,
        // so a wide window does not read as two different columns stacked on each other.
        .readableColumn()
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(y.band.clipShape(UnevenRoundedRectangle(bottomLeadingRadius: 20, bottomTrailingRadius: 20)).ignoresSafeArea(edges: .top))
    }

    /// The rule in a few words, where "SMART VIEW" used to say only what kind of page this is — the mark
    /// beside it already says that. Pressing it opens the whole rule, in the same words.
    private var smartBrief: some View {
        let brief = model.index.smartLists[nodeId].map { model.index.ruleBrief($0) } ?? ""
        return Button { editingRules = true } label: {
            HStack(spacing: 7) {
                // The view's own icon where it has been given one; Today and Inbox keep the mark.
                if let own = node?.icon, node?.systemKey == nil {
                    Text(own).font(Face.text(15))
                } else {
                    YantraIcon(mark: .smartList, size: YantraIcons.small, tint: y.muted)
                }
                Text(brief.isEmpty ? "every task" : brief).font(Face.text(12, .semibold)).foregroundStyle(y.muted)
                    .lineLimit(1).truncationMode(.tail)
            }
            .padding(.vertical, 8).contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityHint("Edit rules")
        .accessibilityIdentifier("smart.brief")
    }
}

/// A task row: the title, and one line about it underneath — `TaskRow.kt`.
struct TaskRow: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    let node: Node
    var showOrigin: Bool = false
    /// What this view has already said, so the row does not say it again — `ROW_SALIENCE.md`.
    /// Nil on a surface that has not been taught its own grammar yet, which reads as a list page.
    var grammar: RowGrammar?
    /// The dot before the list's name; nil while only one workspace is open.
    var workspaceColour: Int64?
    let onOpen: () -> Void
    /// Does what a tap asks for, unless the touch was carrying the row (`RowLifter.tap`).
    var tap: (() -> Void) -> Void = { $0() }
    @State private var swipe: CGFloat = 0

    private var state: TaskGlyphState { node.done ? .done : node.inProgress ? .inProgress : .open }

    var body: some View {
        HStack(alignment: .top, spacing: 12) {
            YantraCheckbox(state: state, size: 23, frameTint: node.done ? nil : y.priority(node.priority),
                           swipeProgress: swipe) { tap { model.toggleDone(node) } }
                .padding(.top, 1)
                .accessibilityIdentifier("task.check.\(inlinePlain(node.title ?? ""))")
                .accessibilityLabel(node.done ? "Mark not done" : "Mark done")
            // Not a Button. A Button is only as big as its label, so the row's padding, the gap
            // beside the due date and everything right of the words were dead: the task opened if
            // you hit the title and did nothing if you hit the card an inch away. The whole row is
            // the target now, with the checkbox keeping its own — see the tap gesture below.
            VStack(alignment: .leading, spacing: 3) {
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(inlinePlain(node.title ?? "").isEmpty ? "Untitled" : inlinePlain(node.title ?? ""))
                            .font(Face.text(15, .medium)).foregroundStyle(node.done ? y.dim : y.ink)
                            .lineLimit(node.done ? 1 : 2).multilineTextAlignment(.leading)
                            .overlay(alignment: .leading) { if node.done { InkStrike(id: node.id).allowsHitTesting(false) } }
                        Spacer(minLength: 4)
                        let kids = model.index.openChildCount(node.id)
                        if kids > 0 { Text("\(kids)").font(Face.mono(11)).foregroundStyle(y.dim) }
                        YantraIcon(mark: .forward, size: YantraIcons.small, tint: y.dim)
                    }
                MetaLine(parts: parts)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            // Combined into one element, and only *this* half of the row.
            //
            // A plain stack publishes no element of its own, so the identifier went nowhere and the
            // row stopped being findable at all — by a test, and by anybody navigating with
            // VoiceOver. Combining fixes that. It is deliberately not applied to the whole row:
            // the checkbox is a control in its own right and folding it in would leave no way to
            // tick a task without opening it.
            .accessibilityElement(children: .combine)
            .accessibilityIdentifier("task.row.\(inlinePlain(node.title ?? ""))")
            .accessibilityAddTraits(.isButton)
            .accessibilityAction { onOpen() }
            // The swipe that starts a task, for anybody who cannot swipe.
            .accessibilityAction(named: Text(verbatim: node.inProgress ? "Put down" : "Start")) {
                if !node.done { model.toggleInProgress(node) }
            }
        }
        .padding(.horizontal, 14).padding(.vertical, 10)
        .background(RoundedRectangle(cornerRadius: 16).fill(node.inProgress ? y.startedWash : y.cardBg))
        // Everything the card covers, including its padding, opens the task.
        .contentShape(Rectangle())
        .onTapGesture(perform: onOpen)
        // The drag used to track a distance nothing drew, so a swipe looked like nothing at all
        // until it committed — and a task already finished still ran the gesture to no effect.
        .swipeToProgress($swipe, enabled: !node.done, inProgress: node.inProgress) { tap { model.toggleInProgress(node) } }
    }

    /// The row's grammar, defaulting to a list page's when nobody has said otherwise.
    private var says: RowGrammar {
        grammar ?? Salience.grammar(ViewContext(filter: nil, singleWorkspace: model.allStores.count <= 1))
    }

    /// What the second line says: chips for what needs you, then words — `rowMetaParts`.
    private var parts: [MetaPart] {
        let task = model.index.rowMetaTask(node, list: showOrigin ? model.index.parentList(of: node) : nil,
                                           workspaceColour: workspaceColour)
        let expected = Expected(logins: SyncSettings.login.map { [Expected.account: $0] } ?? [:])
        let timing = model.timer.state.map { $0.nodeId == node.id && !$0.isFinished } ?? false
        let context = RowContext(grammar: says, expected: expected)
            .metaContext(labelIds: task.tags.map(\.id), workspaceId: node.workspaceId, timing: timing)
        return rowMetaParts(task, context)
    }
}

/// An event, on the page it is written on — `EventBlockRow.kt`.
///
/// Not a task row: an event has no done state to tick, and its title is the least of it — the time
/// is the thing, and a **sitting has no title at all**, so it borrows its task's words the way it
/// does on the calendar. Read-only here; the row opens the event's own page.
struct EventBlockRow: View {
    let node: Node
    let onOpen: () -> Void
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y

    var body: some View {
        let e = node.event
        let sitting = e?.forTaskId != nil
        // The fill is what this thing is — the same colour its block wears on the day, because a
        // line on a page and a block on a day are one object seen from two sides.
        let tint = e?.color.flatMap { swatchColor($0, dark: y.dark) }
        HStack(spacing: 10) {
            RoundedRectangle(cornerRadius: 1.5).fill(tint ?? y.accent).frame(width: 3, height: 30)
            VStack(alignment: .leading, spacing: 2) {
                Text(title(sitting: sitting)).font(Face.text(15, .semibold)).foregroundStyle(y.ink).lineLimit(1)
                Text(EventWords.when(start: e?.time.start, end: e?.time.end,
                                     allDay: e?.time.allDay ?? false, sitting: sitting))
                    .font(Face.mono(11)).foregroundStyle(y.muted).lineLimit(1)
            }
            Spacer(minLength: 8)
            YantraIcon(mark: .forward, size: YantraIcons.small, tint: y.dim)
        }
        .padding(.horizontal, 10).padding(.vertical, 9)
        .background(RoundedRectangle(cornerRadius: 16).fill(tint?.opacity(0.16) ?? y.cardBg))
        .padding(.vertical, 3)
        .contentShape(Rectangle())
        .onTapGesture(perform: onOpen)
        .accessibilityElement(children: .combine)
        .accessibilityIdentifier("event.row.\(title(sitting: sitting))")
        .accessibilityAddTraits(.isButton)
        .accessibilityAction { onOpen() }
    }

    private func title(sitting: Bool) -> String {
        let own = inlinePlain(node.title ?? "")
        if !own.isEmpty { return own }
        if let task = node.event?.forTaskId, let words = model.index.nodes[task]?.title, !words.isEmpty {
            return inlinePlain(words)
        }
        return sitting ? "Time set aside" : "Event"
    }
}

struct QuickAddBar: View {
    @Binding var text: String
    let placeholder: String
    /// Which workspace the capture lands in, so `@` offers the people who can push *there*.
    /// A roster is per repository: the names on a shared project are not the names on your own.
    var workspaceId: String = ""
    let submit: () -> Void
    @EnvironmentObject private var model: AppModel
    @Environment(\.y) private var y
    /// Where the caret is, so `[[` and `~` know what is being typed *now* rather than what the line
    /// happens to end with.
    @State private var caret = 0
    /// What the field says it needs, so the bar is one line until the words need two.
    @State private var captureHeight: CGFloat = 22
    /// One line and the most it grows to, scaled with the reader's text size like the field's words.
    @ScaledMetric(relativeTo: .body) private var oneLine: CGFloat = 22
    @ScaledMetric(relativeTo: .body) private var tallest: CGFloat = 88

    private var lists: [String] {
        model.index.allLists.filter { $0.type == NodeType.list }.map { inlinePlain($0.title ?? "") }
    }
    private var people: [String] { People.shared.logins(workspaceId: workspaceId, index: model.index) }

    var body: some View {
        VStack(spacing: 0) {
            CaptureSuggestions(text: $text, caret: caret, lists: lists, workspaceId: workspaceId,
                               onCaret: { caret = $0 })
            bar
        }
    }

    private var bar: some View {
        HStack(spacing: 10) {
            // Tinted as it is understood — see `CaptureField`. The words that will leave the title
            // say so before the task is made, not after.
            CaptureField(text: $text, caret: $caret, placeholder: placeholder, onSubmit: submit,
                         onHeight: { captureHeight = $0 },
                         lists: lists, people: people,
                         labelColor: { UIColor(LabelPalette.color($0, registry: model.index.labels, dark: y.dark, neutral: y.secondary)) },
                         palette: .init(ink: UIColor(y.ink), dim: UIColor(y.dim), date: UIColor(y.due),
                                        priority: UIColor(y.crimson), list: UIColor(y.accentText),
                                        link: UIColor(y.accentText), assignee: UIColor(y.secondary)))
                // The height of one line, growing only as far as a few — the bar was a slab before
                // this, because a non-scrolling text view takes whatever it is offered.
                .frame(height: max(oneLine, min(captureHeight, tallest)))
            Button(action: submit) {
                YantraIcon(mark: .send, size: YantraIcons.medium, tint: y.onAccent)
                    .foregroundStyle(text.isEmpty ? y.dim : y.accent).frame(width: 40, height: 40)
                    .background(RoundedRectangle(cornerRadius: 12).fill(text.isEmpty ? y.surfaceHigh : y.accentFill))
                    .overlay(RoundedRectangle(cornerRadius: 12).stroke(text.isEmpty ? y.tileBorder : y.accentBorder, lineWidth: 1))
            }.buttonStyle(.plain)
            .accessibilityLabel("Add")
        }
        .padding(.leading, 18).padding(.trailing, 8).padding(.vertical, 8)
        .background(RoundedRectangle(cornerRadius: Layout.barRadius).fill(y.cardBg))
        .overlay(RoundedRectangle(cornerRadius: Layout.barRadius).stroke(y.tileBorder, lineWidth: 1))
        // The safe area supplies the rest of the gap below, so this is the breathing room and not a
        // guess at the home indicator's height on top of it.
        .padding(.horizontal, Layout.pageMargin).padding(.bottom, 10).padding(.top, 10)
        .readableColumn()
    }
}
