import PhotosUI
import SwiftUI
import YantraCore

/// A task's page: the universal renderer's document mode. Blocks are lines; tapping a textual block
/// edits it in place; the type bar converts or inserts.
struct TaskPageView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.scenePhase) private var phase
    @Binding var path: NavigationPath
    let nodeId: String
    @State private var editing: Int? = nil
    /// Which line that is, so a sync that moves the page's lines cannot send the words to another.
    /// Set and cleared with `editing`.
    @State private var line: LineRef?
    @State private var draft = ""
    /// Where the typing is in `draft`, in UTF-16 units — read from each edit, for `#`.
    @State private var caret = 0
    /// What the open line has acted on but still shows: finished `#words`, and the "1. " that made it
    /// a list. Left out when it is saved.
    @State private var closedWords = ClosedLabelWords()
    /// Task lines made on this page in this sitting, by id: read like capture when they are left
    /// (`NodePageViewModel.written`).
    @State private var written = WrittenLines()
    /// What this phone keeps the open line's words as, while they could not be saved (`UnsavedLines`).
    @State private var keptAs: String?
    @State private var titleDraft = ""
    /// The title as the field was filled with it: only a title somebody changed is saved on leaving.
    @State private var titleWas = ""
    /// Deleting takes the page and everything inside it, and none of it comes back. The title is
    /// read back in the question because that is the one thing that stops the wrong page going.
    @State private var confirmingDelete = false
    /// One sheet, chosen by what was asked for: two `.sheet` modifiers on one view is one sheet
    /// (see `PropertyPills`).
    private enum PageSheet: Identifiable {
        case move, time, properties(String)
        var id: String {
            switch self {
            case .move: return "move"
            case .time: return "time"
            case let .properties(task): return "properties." + task
            }
        }
    }
    @State private var sheet: PageSheet?
    /// The open line is a task with things on its page, and Delete would take them.
    @State private var confirmingLineDelete = false
    /// The field of the open line (`LineField`).
    @State private var field = OpenLine()
    /// The row being carried to another place on the page, and the page as it was picked up from.
    @State private var lifter = RowLifter()
    @State private var lifted: [Block] = []
    /// The lines chosen, while lines are being chosen (`LineChoice`).
    @State private var choice = LineChoice()
    /// The words selected in the open line.
    @State private var chosenWords = NSRange(location: 0, length: 0)
    /// The task whose page this one is being left for.
    @State private var opening: String?
    /// The page as last read. Reading and parsing the file in `body` did it on every keystroke; it
    /// is read on arrival and again whenever the index changes, which every write and sync does.
    @State private var page: PageDoc?
    /// Whether the node has been seen, so its going can be told from a page still loading.
    @State private var seen = false
    /// The picture opened to be looked at.
    @State private var viewing: OpenedPicture?
    /// On screen, rather than under a page pushed on top of it.
    @State private var shown = false

    private var node: Node? { model.index.nodes[nodeId] }
    private var crumbs: [Node] { model.index.ancestors(of: nodeId) }

    var body: some View {
        GeometryReader { g in
            // A width test, not a device test: a tablet in split screen behaves like a phone.
            let wide = g.size.width >= 840
            let siblings = node?.parentId.map { model.index.children(of: $0).filter { $0.type == NodeType.task } } ?? []
            HStack(spacing: 0) {
                if wide, siblings.count > 1 { TaskRail(siblings: siblings, currentId: nodeId) { path.append(Route.node($0)) }; Rectangle().fill(y.hairline).frame(width: 1) }
                document.frame(maxWidth: wide ? 720 : .infinity).frame(maxWidth: .infinity)
            }
        }
        .background(y.page.ignoresSafeArea())
        .toolbar(.hidden, for: .navigationBar)
        .alert("Delete \u{201C}\(inlinePlain(node?.title ?? "Untitled"))\u{201D}?",
               isPresented: $confirmingDelete) {
            Button("Delete", role: .destructive) { delete() }
            Button("Keep it", role: .cancel) {}
        } message: {
            Text("This page and everything inside it will be deleted.")
        }
        .sheet(item: $sheet) { which in
            switch which {
            case .move: MoveToListSheet(nodeId: nodeId)
            case let .properties(task): PropertySheet(taskId: task)
            case .time:
                // The model is made when the sheet is, not on every redraw of the page.
                if let n = node, n.event != nil { EventSheet(target: .editing(n.id), cal: CalendarModel()) {} }
            }
        }
        .onAppear {
            // Marked first: `leave` only pops a page that is showing. Coming back to a page whose
            // node went while another was on top of it closes it then.
            shown = true
            opening = nil
            page = model.storeFor(nodeId).readPage(nodeId)
            if node != nil { seen = true } else if seen { leave(); return }
            titleDraft = node?.title ?? ""; titleWas = titleDraft
            CopiedPictureWatch.shared.look()
            bringBack()
        }
        // Leaving with a line or the title open saves it: Back, a tap on a notification, a child page.
        .onDisappear {
            shown = false
            if titleDraft != titleWas { commitTitle() }
            if let e = editing, case .refused = commit(e) {
                keepWords()
                editing = nil; line = nil; keptAs = nil
                // Its line stays where it is, however empty the page has it: the words go back there.
                return
            }
            // Empty lines are room to write in until the page is left, and litter after that
            // (`pruneTrailingBlanks`). Tidying that cannot be done is not worth a message.
            _ = try? model.writerFor(nodeId).removeLitter(pageId: nodeId, opening: opening)
        }
        // Out of sight the app can be closed without another word. `.inactive` comes first on the way
        // out, and also over Control Center, where a save does no harm.
        .onChange(of: phase) { _, now in
            guard now != .active else { return }
            lifter.cancel()
            saveOpenLine()
        }
        // `$index` publishes before the new value is stored, so the new value is the one handed in.
        .onReceive(model.$index) { ix in
            take(model.storeFor(nodeId).readPage(nodeId))
            // The numbers of the lines under the finger are those of a page that has gone.
            if lifter.carrying, page?.blocks != lifted { lifter.cancel() }
            guard ix.nodes[nodeId] != nil else {
                if seen, shown { leave() }
                return
            }
            let arrived = !seen
            seen = true
            follow()
            // Opened before the index was read: there was no page then to put kept words on. Next turn,
            // when the index is the new one.
            if arrived { DispatchQueue.main.async { bringBack() } }
        }
        .backLeavesFirst(choice.on) { choice.stop() }
    }

    /// The task or event has gone — deleted from its own sheet, or by a sync — so the page closes.
    /// Nothing open on it is saved: there is nowhere left to save it to.
    private func leave() {
        // Once: a second index change before the pop lands must not pop the page under this one.
        guard shown else { return }
        shown = false
        if editing != nil, let held = line {
            settle()
            let text = closedWords.taken(from: draft, caret: caret).text
            if text != held.text, !text.trimmingCharacters(in: .whitespaces).isEmpty { model.refusal = "This page is gone, and the line you were writing with it" }
        }
        editing = nil; line = nil; keptAs = nil; titleWas = titleDraft
        DispatchQueue.main.async { if !path.isEmpty { path.removeLast() } }
    }

    /// The page as it is now. What was chosen on it goes with its lines.
    private func take(_ fresh: PageDoc?) {
        choice.follow(from: page, to: fresh)
        page = fresh
    }

    private var document: some View {
        VStack(spacing: 0) {
            band
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    let blocks = page?.blocks ?? []
                    let names: [String] = page.map(WorkspaceWriter.lineIds) ?? []
                    if blocks.isEmpty {
                        Button { addBlock(NodeType.paragraph) } label: {
                            Text("Write something…").font(Face.text(14.5)).foregroundStyle(y.dim).padding(.vertical, 12)
                        }.buttonStyle(.plain)
                    }
                    VStack(alignment: .leading, spacing: 0) {
                        ForEach(rows(blocks)) { row in lineRow(row, blocks, name: names[row.index]) }
                    }
                    .carriesRows(lifter, liftRules(blocks))
                    Color.clear.frame(height: 160).contentShape(Rectangle()).onTapGesture(perform: writeBelow)
                }
                .padding(.leading, Layout.pageMargin).padding(.trailing, 20).padding(.top, 8)
            }
            // On the page's scroll view and not on the picture: a sync can take the line away while
            // its picture is being looked at. Not beside `.sheet` on the page either (one
            // presentation a view, see `PropertyPills`).
            .fullScreenCover(item: $viewing) { PictureViewer(image: $0.image) }
            if choice.on, let page {
                ChoiceBar(page: page, choice: $choice, onPage: true)
            } else {
                linkStrip
                labelStrip
                typeBar
            }
        }
    }

    /// One line. `name` is what the index calls it, which is what it is chosen by.
    private func lineRow(_ row: Row, _ blocks: [Block], name: String) -> some View {
        let i = row.index, b = row.block
        let line = BlockRow(pageId: nodeId, index: i, block: b, ordinal: ordinal(blocks, i), isEditing: editing == i,
                            draft: draft, caret: caret, closedWords: closedWords, field: field, said: said,
                            onBegin: { lifter.tap { begin(i, b) } },
                            onTyped: { typed($0, $1, caret: $2, pasted: $3) },
                            onComposing: { draft = $0; caret = $1 }, onBackspace: mergeBack,
                            onView: { image in lifter.tap { look(at: image) } },
                            onOpen: { id in lifter.tap { opening = id; path.append(Route.node(id)) } },
                            onOpenCalendar: { day in lifter.tap { path.append(Route.calendar(day.description)) } },
                            onSelect: { chosenWords = $0 },
                            tap: lifter.tap)
        return line
            .tickable(choice.on, picked: choice.ids.contains(name),
                      name: ChosenLines.name(of: b) { model.index.title(of: $0) }) { lifter.tap { choice.flip(name) } }
            .liftable("\(i)", lifter, grip: Self.hold(b) != nil)
    }

    /// Which row a line is drawn in. The open line has one of its own wherever it is, so its field is
    /// the same field when Return moves it to the next line, and the keyboard stays (`LineField`).
    ///
    /// A sketch or a picture goes by its own name while there is one of it: it keeps what it has loaded
    /// when the lines round it move.
    private enum RowID: Hashable { case open, at(Int), named(String) }
    private struct Row: Identifiable { let id: RowID; let index: Int; let block: Block }
    private func rows(_ blocks: [Block]) -> [Row] {
        let names: [String?] = blocks.map { b in
            switch b {
            case let .ink(id, _, _): return "ink " + id
            case let .image(uri, _, _): return "image " + uri
            default: return nil
            }
        }
        var times: [String: Int] = [:]
        for name in names.compactMap({ $0 }) { times[name, default: 0] += 1 }
        return blocks.enumerated().map { i, b in
            var id = RowID.at(i)
            if i == editing { id = .open } else if let name = names[i], times[name] == 1 { id = .named(name) }
            return Row(id: id, index: i, block: b)
        }
    }

    // MARK: carrying a line

    /// How long a line is held to be picked up, or nil for writing, which stays where it is: a page full
    /// of handles is noise, and a hold on words means the words (`PageRow.draggable`).
    private static func hold(_ b: Block) -> TimeInterval? {
        switch b {
        case .task, .ink: return LiftRules.row
        // A picture as a list item is a picture to the hand.
        default: return b.picture == nil ? nil : LiftRules.picture
        }
    }

    private func liftRules(_ blocks: [Block]) -> LiftRules {
        LiftRules(keys: blocks.indices.map { "\($0)" },
                  hold: { key in Int(key).flatMap { blocks[safe: $0] }.flatMap(Self.hold) },
                  begin: pickUp, drop: putDown, held: choose, sorted: nil)
    }

    /// Held and let go where it was: lines are being chosen now, this one first. The open line was saved
    /// as it was picked up, and nothing is written on the page until this is over.
    private func choose(_ key: String) {
        guard let page, let i = Int(key), let id = WorkspaceWriter.lineIds(page)[safe: i] else { return }
        putKeyboardAway()
        choice.held(id)
    }

    /// Each line is a field of its own, so Select all stops at the one the caret is in. This takes the
    /// page, where Copy, Delete and Move to… reach all of it.
    private func chooseWholePage() {
        if let e = editing, case .refused = commit(e) { return }
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        page = fresh
        putKeyboardAway()
        choice.start(all: fresh.map(WorkspaceWriter.lineIds) ?? [])
    }

    /// The title's too, which is saved.
    private func putKeyboardAway() {
        if titleDraft != titleWas { commitTitle() }
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    /// The line being written is saved first: what moves is the file's lines, and it may be one of them.
    private func pickUp(_ key: String) -> (key: String, wait: Bool)? {
        guard let i = Int(key), let b = page?.blocks[safe: i] else { return nil }
        let mine = LineRef(b, at: i), shown = page?.blocks, writing = editing != nil
        if let e = editing, case .refused = commit(e) { return nil }
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        take(fresh)
        lifted = fresh?.blocks ?? []
        guard let at = mine.find(in: lifted) else { return nil }
        return ("\(at)", writing || lifted != shown)
    }

    /// One write, and the line takes what is indented under it (`WorkspaceWriter.moveRow`).
    private func putDown(_ key: String, _ to: Int) -> Bool {
        guard let from = Int(key) else { return false }
        var came = WorkspaceWriter.Dropped.changed
        let wrote = model.write { came = try model.writerFor(nodeId).moveRow(pageId: nodeId, from: from, to: to, of: lifted) }
        if wrote, came == .changed { model.refusal = "This page changed meanwhile, so the line stays where it was" }
        // At once, with the row let go: the index is a turn behind.
        take(model.storeFor(nodeId).readPage(nodeId))
        return false
    }

    /// What `[[` in the open line could mean (`LinkSuggestions.kt`).
    @ViewBuilder
    private var linkStrip: some View {
        if editing != nil, let (_, typed) = Links.draft(draft, caret: caret) {
            // Never the line being written: it is the one thing sure to match what was just typed.
            let found = model.index.linkTargets(typed, except: [nodeId, line?.id ?? ""])
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    if found.isEmpty {
                        // Nothing is offered to be made: a link to nothing has nowhere to point.
                        Text(typed.trimmingCharacters(in: .whitespaces).isEmpty
                             ? "Type to find a task or list to link" : "Nothing called \u{201C}\(typed)\u{201D} to link to")
                            .font(Face.text(12)).foregroundStyle(y.dim).padding(.vertical, 6)
                    }
                    ForEach(found) { target in
                        let name: String = plainTitle(target)
                        SelectChip(label: name, selected: false, mark: .task) { putLink(to: target) }
                            .accessibilityIdentifier("link.suggestion.\(name)")
                    }
                }
                .padding(.horizontal, Layout.pageMargin).padding(.vertical, 6)
            }
        }
    }

    private func plainTitle(_ n: Node) -> String {
        let words = inlinePlain(n.title ?? "") { model.index.title(of: $0) }
        return words.trimmingCharacters(in: .whitespaces).isEmpty ? "Untitled" : words
    }

    /// The link in place of what was typed, with the caret after it. Inside it the strip would open again
    /// on the name just chosen.
    private func putLink(to target: Node) {
        settle()
        guard let (span, _) = Links.draft(draft, caret: caret) else { return }
        let link: String = Links.encode(label: plainTitle(target), targetId: target.id)
        let units = Array(draft.utf16)
        let next: String = String(decoding: units[..<span.location] + Array(link.utf16) + units[NSMaxRange(span)...], as: UTF16.self)
        let now: TimeInterval = ProcessInfo.processInfo.systemUptime
        closedWords.edited(from: draft, to: next, at: now)
        closedWords.handled(at: now)
        show(next, caret: span.location + link.utf16.count)
    }

    /// Everywhere the page points, in the order it says so: what it is about, and a way there that needs
    /// no line to be found first. Nothing when it points nowhere.
    @ViewBuilder
    private var linksTo: some View {
        let targets: [Node] = model.index.linked(from: node?.title, page?.blocks ?? [])
        if !targets.isEmpty {
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    SectionLabel(text: "Links to")
                    ForEach(targets) { target in
                        let name: String = plainTitle(target)
                        SelectChip(label: name, selected: false, mark: target.type == NodeType.task ? .task : .list) {
                            opening = target.id
                            path.append(Route.node(target.id))
                        }
                        .accessibilityIdentifier("linked.\(name)")
                    }
                }
            }
        }
    }

    /// `#` in a task's row: the tags it could mean, and the typed word as a new one —
    /// `LabelSuggestions.kt`. Tasks only; a heading or a bullet has nowhere to put a label.
    @ViewBuilder
    private var labelStrip: some View {
        if editing != nil, let line, line.type == NodeType.task, !line.id.isEmpty, Links.draft(draft, caret: caret) == nil,
           let (span, typed) = CaptureParse.labelDraft(draft, caret: caret) {
            let strip = CaptureParse.rowLabelStrip(typed, model.index.labelNames)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    if strip.offered.isEmpty, typed.isEmpty {
                        Text("Type a label, then space to add it").font(Face.text(12)).foregroundStyle(y.dim)
                    }
                    ForEach(strip.offered, id: \.self) { name in
                        SelectChip(label: name, selected: false, mark: .label) { settleLabel(line.id, span, name) }
                    }
                    if let new = strip.new {
                        SelectChip(label: "New label \u{201C}\(new)\u{201D}", selected: false, mark: .label) { settleLabel(line.id, span, new) }
                    }
                }
                .padding(.horizontal, Layout.pageMargin).padding(.vertical, 6)
            }
        }
    }

    /// The word leaves the title as the label lands on the task.
    private func settleLabel(_ taskId: String, _ drawn: NSRange, _ name: String) {
        settle()
        // The word may be longer than when the strip was drawn.
        let span: NSRange = CaptureParse.labelDraft(draft, caret: caret)?.0 ?? drawn
        var attached = false
        model.write { try model.writerFor(nodeId).attachLabel(taskId, name, known: model.index); attached = true }
        // Refused (read-only, or the task has gone): the word stays in the title.
        guard attached else { return }
        let (next, at) = CaptureParse.withoutToken(draft, span)
        // The words waiting to leave keep their places in what is left.
        closedWords.edited(from: draft, to: next, at: ProcessInfo.processInfo.systemUptime)
        show(next, caret: at)
    }

    /// Puts text in the open line's field, at once (`OpenLine.show`).
    private func show(_ text: String, caret at: Int) {
        draft = text; caret = at
        field.show(text, caret: at)
    }

    /// Takes a word still being composed as it is. First of all in whatever saves the open line or works
    /// on its text: until then neither the caret nor `closedWords` has moved for it (`OpenLine.settle`).
    private func settle() {
        guard case let .typed(from, to, at) = field.settle() else { return }
        draft = to; caret = at
        let now: TimeInterval = ProcessInfo.processInfo.systemUptime
        closedWords.edited(from: from, to: to, at: now)
        closedWords.handled(at: now)
    }

    private var band: some View {
        VStack(alignment: .leading, spacing: 10) {
            if choice.on, let page {
                ChoiceHeader(choice: $choice, shown: WorkspaceWriter.lineIds(page))
            } else { HStack {
                NavCircle(mark: .back) { if !path.isEmpty { path.removeLast() } }.accessibilityIdentifier("nav.back")
                Spacer()
                if let n = node, n.type == NodeType.task {
                    if let s = model.timer.state, s.nodeId == n.id, !s.isFinished {
                        // Its own view, watching the clock itself, so only the pill redraws each
                        // second rather than the whole page.
                        SessionPill { path.append(Route.focus(nil)) }
                    } else {
                        NavCircle(mark: .focus, accent: true) { path.append(Route.focus(n.id)) }
                            .accessibilityIdentifier("page.focus")
                    }
                }
                Menu {
                    Button("Move to…") { sheet = .move }
                    Button("Delete…", role: .destructive) { confirmingDelete = true }
                } label: {
                    YantraIcon(mark: .more, size: YantraIcons.medium, tint: y.secondary).frame(width: 38, height: 38).background(Circle().fill(y.ink.opacity(0.05)))
                }
                .accessibilityLabel("More")
            } }
            // With a line open the band folds to its title, one line of it: on a small phone the
            // full band, the type bar and the keyboard left no room for the line being typed.
            let compact = editing != nil
            if !crumbs.isEmpty, !compact {
                Text(crumbs.map { inlinePlain($0.title ?? "Untitled") }.joined(separator: "  /  ")).font(Face.text(12)).foregroundStyle(y.muted).lineLimit(1)
            }
            HStack(alignment: .top, spacing: 12) {
                if let n = node, n.type == NodeType.task {
                    YantraCheckbox(state: n.done ? .done : n.inProgress ? .inProgress : .open, size: 30) { model.toggleDone(n) }.padding(.top, 6)
                }
                TextField("Untitled", text: $titleDraft, axis: .vertical)
                    .font(Face.display(compact ? 22 : 32)).foregroundStyle(y.ink).lineLimit(compact ? 1 : 3)
                    .onSubmit(commitTitle)
                    .onChange(of: titleDraft) { _, v in if v.contains("\n") { titleDraft = v.replacingOccurrences(of: "\n", with: ""); commitTitle() } }
            }
            if !compact, let n = node, n.type == NodeType.task {
                PropertyPills(node: n)
                linksTo
            }
            // Who added it and who is on it, when a newer Android build recorded that on the line —
            // in its words: "Added by @sai" or "Added by you", and "On it: @sai".
            if !compact, let n = node, n.addedBy != nil || !n.onIt.isEmpty {
                VStack(alignment: .leading, spacing: 2) {
                    if let who = n.addedBy {
                        Text("Added by \(name(who))").accessibilityIdentifier("task.addedBy")
                    }
                    if !n.onIt.isEmpty {
                        Text("On it: " + n.onIt.map(name).joined(separator: ", ")).accessibilityIdentifier("task.onIt")
                    }
                }
                .font(Face.text(12)).foregroundStyle(y.muted)
            }
            // An event is a node like any other, and what makes it an event — when it is, where it
            // is, whose calendar it came from — belongs at the top of its page rather than in a card
            // you have to dismiss before you can write anything under it.
            if !compact, let n = node, n.type == NodeType.event {
                MeetingHeader(node: n, onEdit: { sheet = .time })
            }
        }
        .padding(.horizontal, Layout.pageMargin).padding(.top, 8).padding(.bottom, 16)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(y.band.clipShape(UnevenRoundedRectangle(bottomLeadingRadius: 18, bottomTrailingRadius: 18)).ignoresSafeArea(edges: .top))
    }

    /// "you" for the signed-in login, "@name" for anybody else — the task page's people words.
    private func name(_ login: String) -> String {
        login.caseInsensitiveCompare(SyncSettings.login ?? "\u{0}") == .orderedSame ? "you" : "@\(login)"
    }

    /// The photo being picked, if the Image key was tapped.
    @State private var picked: PhotosPickerItem?

    private var typeBar: some View {
        HStack(spacing: 0) {
            lineKeys
            // Return makes another line, so something else has to close one and put the keyboard away.
            // Android has its back gesture for it. Outside the keys that scroll, where it is always seen.
            if let e = editing {
                Rectangle().fill(y.hairline).frame(width: 1, height: 22)
                Button { commit(e) } label: {
                    Text("Done").font(Face.text(13, .bold)).foregroundStyle(y.accentText)
                        .padding(.horizontal, 14).frame(minHeight: 44).contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityIdentifier("page.done")
            }
        }
        .background(y.page)
        // On the bar, not beside the page's own delete question: one alert per view is the rule
        // `.sheet` taught (see `PropertyPills`).
        .alert("Delete this task and its page?", isPresented: $confirmingLineDelete) {
            Button("Delete", role: .destructive) { removeOpenLine() }
            Button("Keep it", role: .cancel) {}
        } message: {
            Text("Everything written under it, its subtasks too, will be deleted.")
        }
    }

    private var lineKeys: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                // First of all while it is offered: it exists only because something was just copied,
                // and at the far end of a bar that scrolls it was offered and never seen.
                PastePictureKey(onPaste: pastePicture)
                // Then what the hand that just selected words is reaching for.
                if editing != nil, chosenWords.length > 0 {
                    SelectChip(label: "Whole page", selected: false, action: chooseWholePage)
                    // Prose only: a task's title is a name, and names carry no marks.
                    if line?.type != NodeType.task {
                        SelectChip(label: "Highlight", selected: isMarked(.highlight)) { mark(.highlight) }
                        SelectChip(label: "Underline", selected: isMarked(.underline)) { mark(.underline) }
                    }
                }
                // The kinds, in the Kotlin's order and wearing the Kotlin's marks. Task and Note
                // carry none on purpose: a task's mark is the checkbox its row already draws, and a
                // note is the absence of a kind rather than a kind of its own.
                ForEach([("Task", NodeType.task, YantraMark?.none),
                         ("Note", NodeType.paragraph, nil),
                         ("Heading", NodeType.heading, .heading),
                         ("Bullet", NodeType.bullet, .list),
                         ("Numbered", NodeType.numbered, .numbered)], id: \.1) { label, type, mark in
                    SelectChip(label: label,
                               selected: line?.type == type,
                               mark: mark) {
                        if let i = editing { convert(i, to: type) } else { addBlock(type) }
                    }
                }
                Rectangle().fill(y.hairline).frame(width: 1, height: 22)
                SelectChip(label: "Ink", selected: false, mark: .ink) { addBlock(NodeType.ink) }
                imageChip
                // Indent is *visual*, not nesting — a guillemet on the front of the line, which
                // markdown reads as nothing. It only means something with a line in hand.
                if editing != nil {
                    Rectangle().fill(y.hairline).frame(width: 1, height: 22)
                    SelectChip(label: "Outdent", selected: false, mark: .indentOut) { indent(-1) }
                    SelectChip(label: "Indent", selected: false, mark: .indentIn) { indent(1) }
                    if line?.type == NodeType.task {
                        SelectChip(label: "Props", selected: false, mark: .properties) {
                            if let id = leaveForTask() { sheet = .properties(id) }
                        }
                        SelectChip(label: "Focus", selected: false, mark: .focus) {
                            if let id = leaveForTask() { path.append(Route.focus(id)) }
                        }
                    }
                }
                if editing != nil {
                    Rectangle().fill(y.hairline).frame(width: 1, height: 22)
                    Button { askToRemoveOpenLine() } label: {
                        Text("Delete").font(Face.text(13, .bold)).foregroundStyle(y.overdue).padding(.horizontal, 14).padding(.vertical, 9)
                            .background(RoundedRectangle(cornerRadius: Layout.chipRadius).fill(y.overdue.opacity(0.14)))
                    }.buttonStyle(.plain)
                }
            }.padding(.horizontal, Layout.pageMargin).padding(.vertical, 10)
        }
    }

    // MARK: actions

    private func ordinal(_ blocks: [Block], _ i: Int) -> Int {
        guard case .numbered = blocks[i] else { return 0 }
        var n = 1, j = i - 1
        while j >= 0, case .numbered = blocks[j], blocks[j].indent == blocks[i].indent { n += 1; j -= 1 }
        return n
    }

    private func begin(_ i: Int, _ b: Block) {
        if let e = editing, e != i, case .refused = commit(e) { return }
        // Saving the other line may have put a note above this one.
        // From the file: the index, and `page` with it, catch up a turn later, and the row that opens
        // must be drawn as the line it is.
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        page = fresh
        // Not `b`, which is the line as the page was drawn: a title changed since would be written over
        // with the old one. Gone, the page is drawn again without it and nothing opens.
        guard let now = PageLines.asItIsNow(b, at: i, in: fresh?.blocks ?? []) else { return }
        startTyping(on: now.block, at: now.index)
    }

    /// A tap under the last line: the empty line there, or a new one.
    private func writeBelow() {
        // Nothing is written while lines are being chosen.
        guard !choice.on else { return }
        settle()
        let blocks = page?.blocks ?? []
        // The open line is asked by its field: it is on the page as it was when it was opened.
        if let e = editing, e == blocks.count - 1, draft.trimmingCharacters(in: .whitespaces).isEmpty {
            show(draft, caret: caret)
        } else if let i = PageLines.emptyTail(of: blocks), i != editing {
            begin(i, blocks[i])
        } else {
            addBlock(NodeType.paragraph)
        }
    }


    /// What came of closing the open line.
    private enum Left {
        /// Where its words are on the page now, which is not always where the line was opened
        /// (`WorkspaceWriter.closeLine`): whatever goes under it is put by this.
        case at(Int)
        /// The line has gone, and nothing was typed on it.
        case gone
        /// Not saved, so still open with its words, under the reason. Whatever asked for it to be
        /// closed does nothing more.
        case refused
    }

    /// Reads, saves and closes the open line.
    @discardableResult
    private func commit(_ i: Int) -> Left {
        guard editing == i, let held = line else { return .gone }
        settle()
        // The words of labels already attached leave the text as it is now.
        let text = closedWords.taken(from: draft, caret: caret).text
        let said: Captured? = reading(held, text)
        // Closed first, or the page would be followed to a line that is being changed (`follow`).
        editing = nil; line = nil
        var closed = WorkspaceWriter.Closed.gone
        let saved = model.write {
            closed = try model.writerFor(nodeId).closeLine(pageId: nodeId, line: held, text: text, reading: said, known: model.index)
        }
        guard saved else { editing = i; line = held; return .refused }
        if case .kept = closed { model.refusal = "That line changed elsewhere. What you typed is kept as a note." }
        written.left(held)
        closedWords.reset()
        guard let at = closed.at else {
            // Nothing was written. Words kept from before stay kept, unless they were given up.
            if let id = keptAs { Unsaved.keep(text, of: held, on: nodeId, as: id) }
            keptAs = nil
            return .gone
        }
        forgetKept()
        return .at(at)
    }

    /// What a task line written in this sitting says besides its words. Nil for any other line.
    private func reading(_ held: LineRef, _ text: String) -> Captured? {
        guard held.type == NodeType.task, written.holds(held) else { return nil }
        let typed = closedWords.typedPart(of: draft, caret: caret)
        return model.index.reading(text, typed: typed, people: logins)
    }

    /// Who `@name` can be here.
    private var logins: [String] {
        People.shared.logins(workspaceId: node?.workspaceId ?? "", index: model.index)
    }

    /// The parts of the open field that leaving the line will read: they wear the accent while it is
    /// written, as in the add field.
    private func said(in text: String) -> [NSRange] {
        guard let held = line, held.type == NodeType.task, written.holds(held) else { return [] }
        let seen = closedWords.hidingPasted(in: text)
        let links: [String: String] = model.index.linkIds(for: seen)
        let read: Captured = CaptureParse.parse(seen, people: logins, links: links)
        return read.spans.map(\.range)
    }

    /// The app is being left with the page on the screen. The words are saved and the line stays open:
    /// it has not been left, so it is not read yet.
    private func saveOpenLine() {
        if titleDraft != titleWas { commitTitle() }
        guard let e = editing, let held = line else { return }
        settle()
        let text = closedWords.taken(from: draft, caret: caret).text
        // Back to what the line says: words kept from before that are given up, not for the next opening.
        guard text != held.text else { forgetKept(); return }
        var now: LineRef?
        editing = nil; line = nil
        let wrote = model.write { now = try model.writerFor(nodeId).saveOpenLine(pageId: nodeId, line: held, text: text) }
        editing = e; line = now ?? held
        // Refused, or the line has gone: closing it says which, when there is somebody to tell.
        if wrote, now != nil { forgetKept() } else { keepWords() }
    }

    /// The open line cannot be saved and is about to be lost sight of: this phone keeps its words until
    /// the page is next opened.
    private func keepWords() {
        guard let held = line else { return }
        settle()
        let text = closedWords.taken(from: draft, caret: caret).text
        keptAs = Unsaved.keep(text, of: held, on: nodeId, as: keptAs)
        if keptAs != nil {
            model.refusal = "Not saved. This phone keeps what you typed until you open this page again."
        }
    }

    /// The open line's words are saved, or given up with the line: what was kept of it goes, and nothing
    /// kept of any other.
    private func forgetKept() {
        if let id = keptAs { Unsaved.forget(id) }
        keptAs = nil
    }

    /// Words this phone kept because they could not be saved: put on the page, or, refused again, back
    /// in the field of their line. That is one line; any others stay kept for the next time.
    private func bringBack() {
        guard shown, editing == nil, node != nil else { return }
        let all: [UnsavedLines.Line] = Unsaved.lines(on: nodeId)
        guard !all.isEmpty else { return }
        var saved = false
        var refused: [UnsavedLines.Line] = []
        for kept in all {
            var closed = WorkspaceWriter.Closed.gone
            let wrote = model.write { closed = try model.writerFor(nodeId).saveUnsaved(kept) }
            if !wrote {
                refused.append(kept)
            } else if closed.at != nil {
                Unsaved.forget(kept.id)
                saved = true
            }
        }
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        page = fresh
        // Not over the reason the others were refused.
        if saved, refused.isEmpty { model.refusal = "What you typed here last time is saved now" }
        let blocks = fresh?.blocks ?? []
        for kept in refused {
            guard let i = kept.line.find(in: blocks), blocks[i].text == kept.line.text else { continue }
            startTyping(on: blocks[i], at: i)
            show(kept.words, caret: kept.words.utf16.count)
            keptAs = kept.id
            return
        }
    }

    /// Return: this line is saved with the words before it, and those after it, or none, open on a new
    /// line of this kind below, at the same depth (`NodePageViewModel.splitBlock`). The caret is in
    /// front of them, where Return left it. Android puts it after them (`claimCaret`).
    ///
    /// False when either was refused. The line is open then, for the caller to put the words back.
    private func split(_ i: Int, _ after: String, into kind: String) -> Bool {
        guard editing == i, let held = line else { return false }
        var under: Int?
        switch commit(i) {
        case .refused: return false
        case let .at(at): under = at
        case .gone: break
        }
        // From the file, for the reason in `begin`.
        let above: Block? = under.flatMap { model.storeFor(nodeId).readPage(nodeId)?.blocks[safe: $0] }
        // Gone, and nothing was typed on it: they go where it was.
        if addBlock(kind, text: after, under: under ?? held.index - 1, indent: above?.indent ?? 0, caret: 0) { return true }
        if let under, let above { startTyping(on: above, at: under) } else { editing = i; line = held }
        return false
    }

    /// Return on an empty list item makes a note of it.
    private func leaveList() {
        guard let held = line else { return }
        model.write {
            guard let now = try model.writerFor(nodeId).convertBlock(pageId: nodeId, line: held, to: NodeType.paragraph, text: "") else { return }
            line = now
            forgetKept()
        }
    }

    /// Backspace on an empty line takes it away, and the writing goes on at the end of the line above
    /// (`mergeBack`, NodePageScreen.kt). Not when that is a picture, or the line is a task with a page.
    private func mergeBack() {
        guard let e = editing, let held = line, draft.isEmpty else { return }
        let writer = model.writerFor(nodeId)
        guard let blocks = model.storeFor(nodeId).readPage(nodeId)?.blocks, let i = held.find(in: blocks),
              let above = PageLines.mergesBack(at: i, in: blocks, hasPage: writer.hasPage) else { return }
        // Closed first, or its going would be taken for a sync's (`follow`).
        editing = nil; line = nil
        var gone = false
        model.write { gone = try writer.removeBlock(pageId: nodeId, line: held) }
        guard gone else { editing = e; line = held; return }
        forgetKept()
        page = model.storeFor(nodeId).readPage(nodeId)
        startTyping(on: blocks[above], at: above)
    }

    /// A picture tapped: the line being written is saved and the keyboard goes, as a tap on any other
    /// line does, and the picture opens.
    private func look(at image: UIImage) {
        if let e = editing, case .refused = commit(e) { return }
        viewing = OpenedPicture(image: image)
    }

    /// A sync may have moved the open line: the field goes with it. One that has gone is closed, and
    /// what was typed on it kept.
    private func follow() {
        guard let e = editing, let held = line, let blocks = page?.blocks else { return }
        guard let at = held.find(in: blocks) else { commit(e); return }
        guard at != e else { return }
        line?.index = at; editing = at
    }

    /// Saves the open task line and closes it, for what is done to its task by its id. Nil when it is not
    /// in the file: refused, with its words still open, or gone.
    private func leaveForTask() -> String? {
        guard let e = editing, case let .at(place) = commit(e) else { return nil }
        // From the file: `page` catches up a turn later.
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        page = fresh
        guard let blocks = fresh?.blocks, blocks.indices.contains(place), case let .task(task) = blocks[place] else { return nil }
        return task.id
    }

    private func isMarked(_ kind: Markdown.Kind) -> Bool {
        Markdown.isMarked(draft, chosenWords.location, NSMaxRange(chosenWords), kind)
    }

    /// Puts a mark round the words selected, or takes off the one they are in. They stay selected, for a
    /// second mark. It is saved as typing is, when the line is left.
    private func mark(_ kind: Markdown.Kind) {
        guard editing != nil, let held = line, held.type != NodeType.task else { return }
        settle()
        // The field's own, which is never a turn behind.
        let words: NSRange = field.selection ?? chosenWords
        guard let marked = Markdown.toggleMark(draft, words.location, NSMaxRange(words), kind) else { return }
        let now: TimeInterval = ProcessInfo.processInfo.systemUptime
        // What waits to leave the line keeps its place among the letters.
        closedWords.edited(from: draft, to: marked.text, at: now)
        closedWords.handled(at: now)
        draft = marked.text; caret = NSMaxRange(marked.selection)
        field.show(marked.text, selecting: marked.selection)
        chosenWords = marked.selection
    }

    private func indent(_ delta: Int) {
        guard let held = line else { return }
        model.write { try model.writerFor(nodeId).indentBlock(pageId: nodeId, line: held, by: delta) }
    }

    /// One tap, as on Android, for a line that takes nothing with it. A task whose page holds notes
    /// or subtasks would take them all, and none of it comes back, so that one is asked about first.
    private func askToRemoveOpenLine() {
        guard let held = line else { return }
        if held.type == NodeType.task, !held.id.isEmpty,
           model.storeFor(nodeId).readPage(held.id)?.blocks.isEmpty == false {
            confirmingLineDelete = true
        } else {
            removeOpenLine()
        }
    }

    private func removeOpenLine() {
        guard let e = editing, let held = line else { return }
        editing = nil; line = nil
        let gone = model.write { try model.writerFor(nodeId).removeBlock(pageId: nodeId, line: held) }
        // Refused, it is still there, and so are the words on it.
        if gone { forgetKept() } else { editing = e; line = held }
    }

    private func commitTitle() {
        guard let n = node else { return }
        let t = titleDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        let was = titleWas
        titleWas = titleDraft
        let saved = model.write {
            let w = model.writerFor(n.id)
            if n.type == NodeType.task { try w.setTitle(n.id, t) } else { try w.renamePage(n.id, t) }
        }
        // Refused, it is still to be saved, and is tried again on leaving.
        if !saved { titleWas = was }
    }

    /// The Image key. A `PhotosPicker` rather than a button opening one, so what appears is the
    /// system's own sheet and the app never asks for the photo library as a whole — it is handed
    /// one picked item and nothing else.
    private var imageChip: some View {
        PhotosPicker(selection: $picked, matching: .images, photoLibrary: .shared()) {
            HStack(spacing: 6) {
                YantraIcon(mark: .image, size: YantraIcons.small, tint: y.secondary)
                Text("Image").font(Face.text(13, .medium))
            }
            .padding(.horizontal, 14).padding(.vertical, 9)
            .background(RoundedRectangle(cornerRadius: Layout.chipRadius).fill(y.surfaceHigh))
            .overlay(RoundedRectangle(cornerRadius: Layout.chipRadius).stroke(y.tileBorder, lineWidth: 1))
            .foregroundStyle(y.secondary)
        }
        .onChange(of: picked) { _, item in
            guard let item else { return }
            Task {
                defer { picked = nil }
                // Shrunk off the main thread: a full-size photo held the page still while it ran.
                let raw = try? await item.loadTransferable(type: Data.self)
                let bytes = await Task.detached(priority: .userInitiated) { raw.flatMap(ImageImport.prepare) }.value
                guard let bytes else {
                    // Said, not dropped: the key was tapped and nothing appeared.
                    model.refusal = "Could not add that picture"
                    return
                }
                addImage(bytes)
            }
        }
    }

    /// Writes the photo beside the page and puts a line in for it.
    private func addImage(_ bytes: Data) {
        // Under the open line, where saving it leaves it.
        var after: Int?
        if let e = editing {
            switch commit(e) {
            case .refused: return
            case let .at(at): after = at
            case .gone: break
            }
        }
        let id = UUID().uuidString.lowercased()
        model.write { try model.writerFor(nodeId).addPicture(id, bytes, to: nodeId, afterIndex: after) }
    }

    /// The picture on the clipboard, put where the typing is: an item on a list line, and the typing
    /// goes on to a new line after it (`WorkspaceWriter.pastePicture`). With no line open it goes at
    /// the end, as one from the library does.
    private func pastePicture(_ raw: Data?) {
        Task {
            let bytes = await Task.detached(priority: .userInitiated) { raw.flatMap(ImageImport.prepare) }.value
            guard let bytes else { model.refusal = "Couldn't paste that image"; return }
            guard let e = editing else { addImage(bytes); return }
            let at: Int
            switch commit(e) {
            case .refused: return
            // A line that has gone is no place to put it.
            case .gone: addImage(bytes); return
            case let .at(place): at = place
            }
            let id = UUID().uuidString.lowercased()
            var next: Int?
            model.write { next = try model.writerFor(nodeId).pastePicture(id, bytes, on: nodeId, at: at) }
            let fresh = model.storeFor(nodeId).readPage(nodeId)
            page = fresh
            if let next, let b = fresh?.blocks[safe: next] { startTyping(on: b, at: next) }
        }
    }

    /// The typing starts on a line just made.
    /// At the end of it, unless told where.
    private func startTyping(on b: Block, at i: Int, caret at: Int? = nil) {
        let text = b.text ?? ""
        line = LineRef(b, at: i); editing = i
        closedWords.reset(holding: text)
        chosenWords = NSRange(location: 0, length: 0)
        show(text, caret: at ?? text.utf16.count)
    }

    /// False, with nothing added, when the open line or the new one was refused.
    @discardableResult
    private func addBlock(_ type: String, text: String = "", under: Int? = nil, indent: Int = 0, caret at: Int? = nil) -> Bool {
        // Under the open line, where saving it leaves it.
        var after = under
        if let e = editing {
            switch commit(e) {
            case .refused: return false
            case let .at(place): after = under ?? place
            case .gone: break
            }
        }
        let added = model.write {
            _ = try model.writerFor(nodeId).addBlock(to: nodeId, type: type, text: text, afterIndex: after, indent: indent)
        }
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        page = fresh
        guard added else { return false }
        // Where `addBlock` put it: under that line, or last.
        let last = (fresh?.blocks.count ?? 0) - 1
        let newIndex = after.map { min($0 + 1, last) } ?? last
        if type == NodeType.ink {
            if let inkId = fresh?.blocks[safe: newIndex], case let .ink(id, _, _) = inkId { path.append(Route.ink(id)) }
        } else if let b = fresh?.blocks[safe: newIndex] {
            startTyping(on: b, at: newIndex, caret: at)
            if let line { written.made(line) }
        }
        return true
    }

    // MARK: typing

    /// What a change to the open line's field meant besides its letters: a marker that says what the
    /// line is (`BlockMarkdown`), a space or Return that finishes a `#label` on a task, or Return alone.
    ///
    /// What was acted on is not taken out of the field: it waits in `closedWords` and is left out when
    /// the line is saved.
    ///
    /// Not asked which row it came from: there is one field, and the row it was in when this key was
    /// sent may be the line above by now.
    private func typed(_ old: String, _ new: String, caret at: Int, pasted: Bool = false) {
        guard var held = line, editing != nil else { return }
        draft = new; caret = at
        closedWords.edited(from: old, to: new, at: ProcessInfo.processInfo.systemUptime, pasted: pasted)
        var closing = false
        // Not once Return has closed the line: a paste just after it was read as more typing.
        defer { if !closing { closedWords.handled(at: ProcessInfo.processInfo.systemUptime) } }
        if let become = closedWords.markerTyped(from: old, to: new, currentType: held.type), become.type != held.type {
            let rest = OneLine.spaces(closedWords.taken(from: new, caret: at).text)
            var became = false
            model.write {
                guard let now = try model.writerFor(nodeId).convertBlock(pageId: nodeId, line: held, to: become.type, text: rest) else { return }
                became = true
                // At once: a change to the index looks for the open line by what this says it is.
                line = now
                held = now
                written.became(now, saying: rest)
                forgetKept()
            }
            // Refused, or the line has gone: the marker is still words, and is saved as words.
            if !became { closedWords.markerRefused() }
        }
        let inBurst = closedWords.inBurst
        let enter = BlockMarkdown.returnTyped(old: old, new: new, inBurst: inBurst)
        if held.type == NodeType.task, !held.id.isEmpty {
            var finished: [(name: String, near: Int)] = []
            if let (span, name) = CaptureParse.labelClosedBy(before: old, beforeCaret: at - 1, after: new, afterCaret: at) {
                finished = [(name, span.location)]
            } else {
                // Several keystrokes in one change. What follows a Return is the next line's, and is
                // asked about there, below.
                finished = CaptureParse.labelsClosedByInsertion(before: old, after: new, inBurst: inBurst)
                    .filter { $0.near < (enter?.at ?? Int.max) }
            }
            for word in finished {
                // Each on its own: one refused must not leave another attached and still in the title.
                var attached = false
                model.write { try model.writerFor(nodeId).attachLabel(held.id, word.name, known: model.index); attached = true }
                if attached { closedWords.closed(word.name, near: word.near) }
            }
        }
        // A line is one line of the file, so Return ends it. Breaks pasted several at a time are left in
        // the field and saved as spaces. A write above may have moved the line, so it is closed where
        // it is now.
        guard let enter, let here = editing else { return }
        let whole = closedWords
        let parts = closedWords.returned(new, at: enter.at, typed: enter.typed, written: written.holds(held))
        let after = parts.after ?? ""
        switch PageLines.afterReturn(type: held.type, before: parts.before, after: after) {
        case .nothing:
            closedWords.reset()
            show(parts.before, caret: parts.before.utf16.count)
        case .leaveList:
            leaveList()
            closedWords.reset()
            show("", caret: 0)
        case let .newLine(kind):
            closing = true
            draft = parts.before
            let below = closedWords.pastedBelow
            guard split(here, after, into: kind) else {
                // Not saved: the line has all its words again, without the break. Inside this keystroke,
                // so a key behind it finds them there.
                closing = false
                let halves = BlockMarkdown.split(new, at: enter.at)
                let text = halves.before + halves.after
                closedWords = whole
                closedWords.edited(from: new, to: text, at: ProcessInfo.processInfo.systemUptime)
                show(text, caret: at > enter.at ? at - 1 : at)
                return
            }
            // What came down was on the line above, pasted or not, or was there before this sitting.
            closedWords.reset(holding: after, pasted: below)
            // Keys that came in the same change as the Return, after it, are typing on the new line: a
            // finished tag, a marker or another Return among them counts there, where a paste is only
            // words.
            guard inBurst, enter.typed > 0, !after.isEmpty, editing != nil else { return }
            // As typed: the file does not keep the spaces at the end of a line.
            let came: Int = enter.typed
            let stood: [Range<Int>] = below.map { part in
                let from: Int = max(0, part.lowerBound - came)
                let to: Int = max(from, part.upperBound - came)
                return from..<to
            }
            closedWords.reset(holding: parts.stood, pasted: stood)
            closedWords.handled(at: ProcessInfo.processInfo.systemUptime)
            show(after, caret: min(enter.typed, after.utf16.count))
            typed(parts.stood, after, caret: caret)
        }
    }

    /// The core's convert keeps a task's id when the line stays a task, and takes its page with it
    /// when it stops being one.
    private func convert(_ i: Int, to type: String) {
        guard editing == i, let held = line else { return }
        settle()
        // Written without what is waiting to leave, and the field left as it is: it is still open.
        let text = closedWords.taken(from: draft, caret: caret).text
        model.write {
            guard let now = try model.writerFor(nodeId).convertBlock(pageId: nodeId, line: held, to: type, text: text) else { return }
            line = now
            // A blank line turned into a task is a task being written now.
            written.became(now, saying: text)
            forgetKept()
        }
    }

    private func delete() {
        guard let n = node else { return }
        // Nothing on a page being deleted is saved on the way out.
        let wasEditing = editing, wasLine = line, was = titleWas
        editing = nil; line = nil; titleWas = titleDraft
        let gone = model.write {
            let w = model.writerFor(n.id)
            if let (home, i) = w.locate(taskId: n.id) { try w.removeBlock(pageId: home, index: i) } else { try w.deletePage(n.id) }
        }
        // Refused (read-only), the page stays where it is, under the reason.
        // `shown` off first, so the index change the delete causes does not pop a second time.
        guard gone else {
            editing = wasEditing; line = wasLine; titleWas = was
            return
        }
        Unsaved.forgetPage(nodeId)
        if !path.isEmpty { shown = false; path.removeLast() }
    }
}

/// `UnsavedLines` where this phone keeps them: with its preferences, out of every workspace.
private enum Unsaved {
    private static let key = "unsaved_lines"
    private static var lines: UnsavedLines { UnsavedLines(AppGroup.defaults.data(forKey: key)) }

    static func lines(on pageId: String) -> [UnsavedLines.Line] { lines.lines(on: pageId) }

    @discardableResult
    static func keep(_ words: String, of line: LineRef, on pageId: String, as id: String?) -> String? {
        change { $0.keep(words, of: line, on: pageId, as: id) }
    }

    static func forget(_ id: String) { change { $0.forget(id) } }

    static func forgetPage(_ pageId: String) { change { $0.forgetPage(pageId) } }

    private static func change<T>(_ edit: (inout UnsavedLines) -> T) -> T {
        let was = lines
        var all = was
        let result = edit(&all)
        if all != was { AppGroup.defaults.set(all.data, forKey: key) }
        return result
    }
}

extension Array { subscript(safe i: Int) -> Element? { indices.contains(i) ? self[i] : nil } }

struct BlockRow: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    let pageId: String
    let index: Int
    let block: Block
    let ordinal: Int
    let isEditing: Bool
    /// The open line's text and caret, as its field is first made with them.
    let draft: String
    let caret: Int
    let closedWords: ClosedLabelWords
    let field: OpenLine
    /// What leaving the open line will read in this text.
    let said: (String) -> [NSRange]
    let onBegin: () -> Void
    /// See `LineField`.
    let onTyped: (String, String, Int, Bool) -> Void
    let onComposing: (String, Int) -> Void
    let onBackspace: () -> Void
    /// A picture tapped.
    let onView: (UIImage) -> Void
    let onOpen: (String) -> Void
    /// Where an event line with no id of its own goes: the calendar, on its day. One with an id opens
    /// its own page, as it does from a list and as Android's `EventBlockRow` does on a page.
    let onOpenCalendar: (LocalDate) -> Void
    let onSelect: (NSRange) -> Void
    /// Does what a tap asks for, unless the touch was carrying a line (`RowLifter.tap`).
    let tap: (() -> Void) -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Spacer().frame(width: CGFloat(block.indent) * 20)
            switch block {
            case .task, .heading, .bullet, .numbered, .prose:
                // One branch for every kind of writing, so a line that changes kind while it is typed
                // on ("1. " makes a note a numbered line) keeps its field. A branch each gave it a new
                // one, and the keys typed while the keyboard moved across were lost.
                leading
                words
                trailing
            case let .ink(id, _, _):
                // On the page itself, no card: a sketch is one of the ways a page is written, not
                // an attachment behind a thumbnail.
                InkBlockPreview(inkId: id) { onOpen(id) }.padding(.vertical, 4)
            case let .image(uri, _, _):
                ImageBlock(uri: uri, onView: onView).padding(.vertical, 6)
            case let .event(e):
                // An event has no box to tick — it is not finished, it simply passes — so the row
                // leads with when rather than with a checkbox. It opens its own page, where its
                // notes are, as it does in a list.
                Button { if e.id.isEmpty { onOpenCalendar(e.time.start.date) } else { onOpen(e.id) } } label: {
                    HStack(alignment: .top, spacing: 10) {
                        RoundedRectangle(cornerRadius: 2)
                            .fill(LabelPalette.swatchColor(e.color, dark: y.dark) ?? y.accent)
                            .frame(width: 3).padding(.vertical, 2)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(e.title.isEmpty ? "Event" : e.title)
                                .font(Face.text(14.5, .medium)).foregroundStyle(y.ink)
                                .multilineTextAlignment(.leading)
                            Text(eventWhen(e.time)).font(Face.mono(11)).foregroundStyle(y.muted)
                        }
                        Spacer(minLength: 0)
                    }
                    .padding(.vertical, 8)
                }.buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 6)
        .background(RoundedRectangle(cornerRadius: 10).fill(isEditing ? y.accent.opacity(0.05) : .clear))
    }

    /// What stands in front of a line's words: a task's box, a list's marker.
    @ViewBuilder
    private var leading: some View {
        switch block {
        case let .task(t):
            // A line written by hand has no id; the index knows it by its place.
            let n = model.index.nodes[t.id.isEmpty ? WorkspaceIndex.blockId(pageId: pageId, index: index) : t.id]
            YantraCheckbox(state: t.status == .done ? .done : t.status == .inProgress ? .inProgress : .open, size: 23) {
                if let n { tap { model.toggleDone(n) } }
            }.padding(.top, 10)
        case .bullet: listMarker("•", font: Face.text(15))
        case .numbered: listMarker("\(ordinal).", font: Face.text(14.5))
        default: EmptyView()
        }
    }

    /// Not drawn beside a marker still in the field: it stays there until the line is saved
    /// (`ClosedLabelWords`), and "1. 1. milk" is what that looked like.
    private func listMarker(_ text: String, font: Font) -> some View {
        let inField = isEditing && closedWords.showsMarker(of: block.nodeType)
        return Text(text).font(font).foregroundStyle(y.secondary).frame(width: 22, alignment: .trailing).padding(.top, 6)
            .opacity(inField ? 0 : 1).accessibilityHidden(inField)
    }

    /// The words themselves. A list item that is exactly one picture embed shows the picture until it
    /// is opened to edit.
    @ViewBuilder
    private var words: some View {
        if !isEditing, let picture = listPicture {
            ImageBlock(uri: picture, onView: onView, onMissing: onBegin).padding(.vertical, 6)
        } else {
            writing(look)
        }
    }

    private var listPicture: String? {
        switch block {
        case .bullet, .numbered: return ImageEmbed.idOf(block.text)
        default: return nil
        }
    }


    /// How each kind of line is set.
    private var look: Look {
        switch block {
        case let .task(t): return Look(placeholder: "New task", size: 15, weight: .medium, color: t.status == .done ? y.dim : y.ink, padding: 10)
        case .heading: return Look(placeholder: "Heading", size: 16, weight: .heavy, color: y.ink, padding: 14)
        case .bullet, .numbered: return Look(placeholder: "List item", size: 14.5, weight: .regular, color: y.ink, padding: 6)
        default: return Look(placeholder: "Write something…", size: 14.5, weight: .regular, color: y.ink, padding: 9)
        }
    }

    private struct Look {
        let placeholder: String, size: CGFloat, weight: Font.Weight, color: Color, padding: CGFloat
    }

    /// The way into a task's own page.
    @ViewBuilder
    private var trailing: some View {
        if case let .task(t) = block, !t.id.isEmpty {
            Button { onOpen(t.id) } label: {
                HStack(spacing: 4) {
                    let kids = model.index.openChildCount(t.id)
                    if kids > 0 { Text("\(kids)").font(Face.mono(11)).foregroundStyle(y.dim) }
                    YantraIcon(mark: .forward, size: YantraIcons.small, tint: y.dim)
                }.padding(.top, 12)
            }.buttonStyle(.plain)
            .accessibilityLabel("Open task")
        }
    }

    private func hint(_ words: String) -> AttributedString {
        var out = AttributedString(words)
        out.font = Face.text(look.size, look.weight)
        out.foregroundColor = y.dim
        return out
    }

    @ViewBuilder
    private func writing(_ look: Look) -> some View {
        let placeholder = look.placeholder, padding = look.padding
        let paint = InlinePaint(size: look.size, weight: look.weight, ink: look.color, y)
        let isTask: Bool = block.nodeType == NodeType.task
        if isEditing {
            LineField(line: field, text: draft, caret: caret, placeholder: placeholder, dim: UIColor(y.dim),
                      brush: .init(paint: paint, emphasis: !isTask, isOpen: { model.index.title(of: $0) != nil },
                                   said: said, accent: UIColor(y.accentText)),
                      onTyped: onTyped, onComposing: onComposing, onBackspace: onBackspace,
                      onSelect: onSelect, onFollow: onOpen)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.vertical, padding)
        } else {
            let text = block.text ?? ""
            // A line carrying links is drawn by `LinkedText`, which makes each one tappable and
            // renders it as the target's *current* title. A line without them stays a plain Text
            // inside a Button — the ordinary case, and the one where a tap anywhere should start
            // editing rather than navigate.
            let pieces = InlineLook.pieces(text, emphasis: !isTask) { model.index.title(of: $0) }
            if Links.hasLink(text) {
                LinkedText(pieces: pieces, paint: paint, open: onOpen)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, padding)
                    .contentShape(Rectangle())
                    .onTapGesture(perform: onBegin)
            } else {
                Button(action: onBegin) {
                    Text(text.isEmpty ? hint(placeholder) : paint.text(pieces))
                        .frame(maxWidth: .infinity, alignment: .leading).multilineTextAlignment(.leading)
                        .overlay(alignment: .leading) { if case let .task(t) = block, t.status == .done { InkStrike(id: t.id).frame(height: 20).allowsHitTesting(false) } }
                        .padding(.vertical, padding)
                }.buttonStyle(.plain)
            }
        }
    }
}

/// The set values first at full strength, unset as ghost pills.
struct PropertyPills: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @ObservedObject private var people = People.shared
    let node: Node
    @State private var presented: PropertyAsk?
    @State private var priorities: [SelectOption] = []

    /// What the task has, its labels with it, and then what it could have.
    var body: some View {
        let row = TaskProperty.row(of: node)
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(row.set, id: \.self) { has($0) }
                ForEach(node.labels, id: \.self) { l in LabelPill(node: node, label: l) { presented = .recolour(l) } }
                ForEach(row.unset, id: \.self) { offer($0) }
                pill("+ Label", color: y.muted, ghost: true) { presented = .label }
            }
        }
        .sheet(item: $presented) { PropertyAskView(node: node, ask: $0) }
        .onAppear { priorities = TaskProperty.priorities(in: model.storeFor(node.id).readProperties()) }
    }

    @ViewBuilder
    private func has(_ p: TaskProperty) -> some View {
        switch p {
        case .assignee:
            let who: String = node.assignee ?? ""
            // Nobody GitHub lets near this repository: the task stands, and nobody will be shown it.
            let stranger: Bool = people.candidates(workspaceId: node.workspaceId, index: model.index)
                .contains { $0.onRepo == false && $0.login.lowercased() == who.lowercased() }
            pill(stranger ? "@\(who) · no access" : "@\(who)", color: stranger ? y.warning : y.accentText,
                 mark: .person, id: "task.assignee") { presented = .assignee }
        case .deadline:
            if let day = node.deadline {
                Menu {
                    Button("Change date…") { presented = .deadline }
                    Button("Clear") { model.clear(.deadline, of: node.id) }
                } label: {
                    PillFace(text: "Deadline · " + TaskProperty.countdown(to: day),
                             color: ink(TaskProperty.standing(deadline: day)), mark: .clock)
                }
                .accessibilityIdentifier("task.deadline")
            }
        case .due:
            if let due = node.due, let at = node.dueDate {
                let standing = TaskProperty.standing(due: .of(at))
                let bells: Int = due.reminders.count
                let words: String = "Due · " + dueLabel(due) + (standing == .overdue ? " · overdue" : "")
                    + (bells > 1 ? " · \(bells)" : "")
                pill(words, color: ink(standing), mark: bells > 0 ? .alarm : .calendar, id: "task.due") { presented = .due }
                    .accessibilityHint(bells == 0 ? "" : bells == 1 ? "1 reminder" : "\(bells) reminders")
            }
        case .priority:
            let name: String = TaskProperty.spelled(node.priority ?? "", priorities)
            priorityMenu { PillFace(text: "Priority · " + name, color: y.priority(name) ?? y.secondary, mark: .priority) }
        }
    }

    @ViewBuilder
    private func offer(_ p: TaskProperty) -> some View {
        switch p {
        case .assignee: pill("+ Assignee", color: y.muted, ghost: true, id: "task.assign") { presented = .assignee }
        case .deadline: pill("+ Deadline", color: y.muted, ghost: true, id: "task.deadline.add") { presented = .deadline }
        case .due: pill("+ Due", color: y.muted, ghost: true, id: "task.due.add") { presented = .due }
        case .priority: priorityMenu { PillFace(text: "+ Priority", color: y.muted, ghost: true) }
        }
    }

    private func priorityMenu<Face: View>(@ViewBuilder _ face: () -> Face) -> some View {
        Menu {
            ForEach(priorities, id: \.name) { option in
                Button { setPriority(option.name) } label: {
                    if node.priority?.lowercased() == option.name.lowercased() {
                        Label(option.name, systemImage: "checkmark")
                    } else {
                        Text(option.name)
                    }
                }
            }
            if node.priority != nil { Button("Clear") { model.clear(.priority, of: node.id) } }
        } label: { face() }
            .accessibilityIdentifier("task.priority")
    }

    private func setPriority(_ name: String) {
        model.write { try model.writerFor(node.id).setPriority(node.id, name) }
    }

    private func ink(_ s: TaskProperty.Standing) -> Color {
        switch s {
        case .none: return y.secondary
        case .due: return y.due
        case .warn: return y.warning
        case .overdue: return y.overdue
        }
    }

    private func pill(_ text: String, color: Color, mark: YantraMark? = nil, ghost: Bool = false, id: String? = nil,
                      action: @escaping () -> Void) -> some View {
        Button(action: action) { PillFace(text: text, color: color, mark: mark, ghost: ghost) }
            .buttonStyle(.plain)
            .accessibilityIdentifier(id ?? "")
    }
}

/// A label's colour: the palette in hue order, wrapping, and the neutral at the end — Android's
/// `LabelSwatchRow` in its dialog, laid out as `LabelPicker` lays out the same swatches. A closed set,
/// and tapping one commits: there is nothing to confirm about a colour you can see.
struct LabelColourSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Environment(\.dismiss) private var dismiss
    let node: Node
    let label: String

    var body: some View {
        let current = LabelPalette.stored(label, registry: model.index.labels)
        VStack(alignment: .leading, spacing: 14) {
            Text(label).font(Face.display(22)).foregroundStyle(y.ink)
            YFlow(spacing: 12) {
                ForEach(LabelPalette.inHueOrder, id: \.name) { s in
                    swatch(s.name, LabelPalette.swatchColor(s.name, dark: y.dark) ?? y.dim,
                           chosen: s.light == current || s.dark == current) { pick(s.light) }
                }
                swatch("No colour", y.dim, chosen: current == nil) { pick(nil) }
            }
            Spacer(minLength: 0)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(22).background(y.cardBg.ignoresSafeArea())
        .presentationDetents([.height(200), .medium])
    }

    private func swatch(_ name: String, _ colour: Color, chosen: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Circle().fill(colour).frame(width: 26, height: 26)
                .overlay(Circle().stroke(chosen ? y.ink : .clear, lineWidth: 2).padding(-4))
                .padding(4).contentShape(Circle())
        }
        .buttonStyle(.plain)
        .accessibilityLabel(name)
        .accessibilityAddTraits(chosen ? [.isSelected] : [])
    }

    private func pick(_ colour: Int64?) {
        if model.write({ try model.writerFor(node.id).setLabelColor(label, colour) }) { dismiss() }
    }
}

/// The running clock on a task's page, as a key back to the focus screen.
struct SessionPill: View {
    @EnvironmentObject private var timer: FocusTimer
    @Environment(\.y) private var y
    let action: () -> Void
    var body: some View {
        if let s = timer.state, !s.isFinished {
            Button(action: action) {
                HStack(spacing: 6) { YantraIcon(mark: .focus, size: YantraIcons.small, tint: y.accent); Text(sessionClock(s.isOpen ? s.elapsedSecs : s.remainingSecs)).font(Face.mono(13, bold: true)) }
                    .foregroundStyle(y.accentText).padding(.horizontal, 12).padding(.vertical, 8)
                    .background(RoundedRectangle(cornerRadius: 14).fill(y.accentFill)).overlay(RoundedRectangle(cornerRadius: 14).stroke(y.accentBorder, lineWidth: 1))
            }.buttonStyle(.plain)
        }
    }
}

/// An ink block on its page, **at true scale and in full** — `InkBands` at 17d0beb.
///
/// The page's width is the drawing's 1000 du, so writing on the page is the size it was written,
/// and ten pages of notes read as ten pages. It used to be squeezed to fit a 180 pt box, which made
/// a four-page sketch a smudge nobody could read, and gave no way in closer.
///
/// Drawn in page-slices of 480 du, each holding only the strokes that pass through it, so what a
/// frame costs depends on what is on screen and not on how long the sketch is. A sketch taller than
/// the fold can be folded to its top 180 pt; that is a thing about this phone, kept on it.
struct InkBlockPreview: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    let inkId: String
    let onOpen: () -> Void
    @State private var folded = false
    /// The strokes, decoded once and off the main thread. Decoding in `body` read and inflated the
    /// whole sidecar — 450 KB for a long Android sketch — every time the page redrew, several
    /// times while it animated in, which is what made a page with a drawing slow to open.
    @State private var strokes: [InkBlob.Stroke]?

    static let pad: Float = 24, band: Float = 480, reach: Float = 40
    static let foldHeight: CGFloat = 180

    var body: some View {
        Group {
            if let strokes { drawn(strokes) } else { Color.clear.frame(height: 64) }
        }
        .task(id: inkId) { await load() }
        // Back from the drawing screen: the file may have changed under us.
        .onAppear { Task { await load() } }
    }

    private func load() async {
        let file = model.storeFor(inkId).inkFile(inkId)
        let decoded = await Task.detached(priority: .userInitiated) { InkDecodeCache.strokes(at: file) }.value
        if decoded != strokes { strokes = decoded }
    }

    @ViewBuilder private func drawn(_ strokes: [InkBlob.Stroke]) -> some View {
        if strokes.isEmpty {
            Button(action: onOpen) {
                HStack(spacing: 8) {
                    YantraIcon(mark: .ink, size: YantraIcons.medium, tint: y.dim)
                    Text("Tap to sketch").font(Face.text(14))
                }
                .foregroundStyle(y.dim).padding(.vertical, 10)
                .frame(maxWidth: .infinity, alignment: .leading)
            }.buttonStyle(.plain)
        } else {
            let boxes = strokes.map { s in (s.inputs.y.min() ?? 0, s.inputs.y.max() ?? 0) }
            let top = max(0, (boxes.map(\.0).min() ?? 0) - Self.pad)
            let bottom = (boxes.map(\.1).max() ?? 0) + Self.pad
            // The page's column is the drawing's width; the height follows from it.
            let w = width > 0 ? width : 1
            let scale = w / CGFloat(DocumentUnits.pageWidth)
            let full = max(CGFloat(bottom - top) * scale, 64)
            let shown = folded ? min(full, Self.foldHeight) : full
            ZStack(alignment: .topLeading) {
                VStack(spacing: 0) {
                    ForEach(Array(stride(from: top, to: bottom, by: Self.band)), id: \.self) { lo in
                        let hi = min(lo + Self.band, bottom)
                        // Folded, the slices below the fold are not built at all.
                        if CGFloat(lo - top) * scale < shown {
                            let inside = strokes.indices.filter { boxes[$0].0 - Self.reach < hi && boxes[$0].1 + Self.reach > lo }
                            InkBand(strokes: inside.map { strokes[$0] }, top: lo, scale: scale, dark: y.dark)
                                .frame(height: CGFloat(hi - lo) * scale).clipped()
                        }
                    }
                }
                .frame(maxWidth: .infinity, minHeight: shown, maxHeight: shown, alignment: .top).clipped()
                // A Button, not a tap gesture: this page carries a UIKit swipe, and a SwiftUI tap
                // beside a representable is the one that loses (CLAUDE.md §3). The drawing was on
                // screen and would not open.
                .overlay(Button(action: onOpen) { Color.clear.contentShape(Rectangle()) }
                    .buttonStyle(.plain).accessibilityIdentifier("ink.open.\(inkId)").accessibilityLabel("Open the sketch"))

                Text((model.index.nodes[inkId]?.title.flatMap { $0.isEmpty ? nil : $0 } ?? "Ink").uppercased())
                    .font(Face.mono(10, bold: true)).foregroundStyle(y.dim).padding(4)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                    .allowsHitTesting(false)

                if full > Self.foldHeight {
                    Button {
                        folded.toggle()
                        InkFolds.set(inkId, folded)
                    } label: {
                        YantraIcon(mark: folded ? .expand : .collapse, size: YantraIcons.medium, tint: y.muted)
                            .padding(6)
                            .background(RoundedRectangle(cornerRadius: 10).fill(y.cardBg.opacity(0.85)))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(folded ? "Show the whole sketch" : "Fold the sketch")
                    .padding(4)
                    .frame(maxWidth: .infinity, alignment: .topTrailing)
                }
            }
            .frame(height: shown)
            .background(GeometryReader { g in
                Color.clear
                    .onAppear { width = g.size.width }
                    .onChange(of: g.size.width) { _, v in width = v }
            })
            .onAppear { folded = InkFolds.isFolded(inkId) }
            .accessibilityElement(children: .contain)
            .accessibilityIdentifier("ink.block.\(inkId)")
        }
    }

    @State private var width: CGFloat = 0
}

/// One page-slice of a sketch: the strokes that pass through it, drawn in document units scaled to
/// the page, clipped to the slice so nothing is drawn twice.
private struct InkBand: View {
    let strokes: [InkBlob.Stroke]
    let top: Float
    let scale: CGFloat
    let dark: Bool

    var body: some View {
        Canvas { ctx, _ in
            // Highlighters first, so they sit under the pens — as Android draws them.
            let ordered = strokes.filter { $0.header.family == StrokeCodec.familyHighlighter }
                + strokes.filter { $0.header.family != StrokeCodec.familyHighlighter }
            for s in ordered {
                var path = Path()
                for k in 0..<s.inputs.count {
                    let pt = CGPoint(x: CGFloat(s.inputs.x[k]) * scale, y: CGFloat(s.inputs.y[k] - top) * scale)
                    if k == 0 { path.move(to: pt) } else { path.addLine(to: pt) }
                }
                if s.inputs.count == 1, let p = path.currentPoint {
                    path.addLine(to: CGPoint(x: p.x + 0.01, y: p.y))
                }
                var argb = s.header.color
                // The two theme-native inks swap with the theme, as on Android.
                if argb == StrokeCodec.graphite, dark { argb = StrokeCodec.chalk }
                if argb == StrokeCodec.chalk, !dark { argb = StrokeCodec.graphite }
                if s.header.family == StrokeCodec.familyHighlighter {
                    argb = (argb & 0x00FF_FFFF) | (UInt32(StrokeCodec.highlighterAlpha) << 24)
                }
                ctx.stroke(path, with: .color(Color(argb: argb)),
                           style: StrokeStyle(lineWidth: max(CGFloat(s.header.size) * scale, 0.75), lineCap: .round, lineJoin: .round))
            }
        }
    }
}

/// Decoded sketches, by file, so opening a page twice or coming back from the drawing screen does
/// not inflate the same bytes again.
///
/// Keyed on the file's **bytes**, not its modification date: reading a file is cheap next to
/// decoding it, and a file timestamp is one of Apple's required-reason APIs, which would need its
/// own declaration in every privacy manifest for a cache that does not need it.
enum InkDecodeCache {
    private static var cache: [URL: (Data, [InkBlob.Stroke])] = [:]
    private static let lock = NSLock()

    static func strokes(at file: URL) -> [InkBlob.Stroke] {
        let bytes = (try? Data(contentsOf: file)) ?? Data()
        lock.lock()
        if let hit = cache[file], hit.0 == bytes { lock.unlock(); return hit.1 }
        lock.unlock()
        let blobs = (try? InkSidecar.decode(bytes)) ?? []
        let strokes = blobs.compactMap(InkBlob.decodeOrNull).filter { $0.inputs.count > 0 }
        lock.lock(); cache[file] = (bytes, strokes); lock.unlock()
        return strokes
    }
}

/// Which sketches are folded on this phone — `InkPrefs.isInkCollapsed`. Device-local, like a
/// folded group: how much of a drawing to show is about this screen, not about the file.
enum InkFolds {
    private static let key = "ink_collapsed"
    static func isFolded(_ id: String) -> Bool { (AppGroup.defaults.stringArray(forKey: key) ?? []).contains(id) }
    static func set(_ id: String, _ folded: Bool) {
        var ids = Set(AppGroup.defaults.stringArray(forKey: key) ?? [])
        if folded { ids.insert(id) } else { ids.remove(id) }
        AppGroup.defaults.set(Array(ids), forKey: key)
    }
}

/// The list beside the page on a wide window — `TaskRail`. Marked, not selected: the current row
/// wears the started wash. The glyphs are informational; the page is where you act.
struct TaskRail: View {
    @Environment(\.y) private var y
    let siblings: [Node]
    let currentId: String
    let open: (String) -> Void
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 2) {
                SectionLabel(text: "In this list").padding(.horizontal, 16).padding(.top, 60).padding(.bottom, 8)
                ForEach(siblings) { n in
                    Button { open(n.id) } label: {
                        HStack(alignment: .top, spacing: 10) {
                            YantraCheckbox(state: n.done ? .done : n.inProgress ? .inProgress : .open, size: 23) {}.allowsHitTesting(false)
                            Text(inlinePlain(n.title ?? "").isEmpty ? "Untitled" : inlinePlain(n.title ?? "")).font(Face.text(14.5, n.id == currentId ? .bold : .medium))
                                .foregroundStyle(n.done ? y.dim : y.ink).lineLimit(2).multilineTextAlignment(.leading)
                            Spacer(minLength: 0)
                        }
                        .padding(.horizontal, 12).padding(.vertical, 10)
                        .background(RoundedRectangle(cornerRadius: 12).fill(n.id == currentId ? y.accentFill.opacity(0.6) : .clear))
                    }.buttonStyle(.plain)
                }
            }.padding(.horizontal, 6)
        }
        .frame(width: 340)
        .background(y.rail)
    }
}

/// When an event is, in words — the reading a row wants rather than the bytes the file keeps.
func eventWhen(_ t: EventTime) -> String {
    let day = dateLabel(t.start.date)
    if t.allDay {
        // Exclusive in the model, inclusive in the reading: "the 11th to the 13th" is what somebody
        // who wrote that line meant.
        let last = t.end.date.adding(days: -1)
        return last <= t.start.date ? day : "\(day) – \(dateLabel(last))"
    }
    let f = DateFormatter(); f.dateFormat = "HH:mm"
    let from = f.string(from: t.start.instant())
    if t.isInstantaneous { return "\(day) \(from)" }
    return "\(day) \(from)–\(f.string(from: t.end.instant()))"
}

/// A photo that lives beside the page.
///
/// Read from the workspace rather than from a bundle or a cache: the file *is* the picture, and a
/// block that drew from anywhere else would show something the repository does not contain.
struct ImageBlock: View {
    let uri: String
    /// A tap on the picture, which hands it over already decoded.
    let onView: (UIImage) -> Void
    /// A tap where the picture should be, when its file is not here.
    var onMissing: (() -> Void)? = nil
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y

    /// Read and decoded once, off the main thread — as ink is (`InkBlockPreview`). Doing it in
    /// `body` read and decoded a full JPEG, asking every workspace, on every keystroke on the page.
    @State private var image: UIImage?
    @State private var looked = false

    private func load() async {
        // The line names a file; the bytes sit next to the page under the same stem.
        let stem = uri.hasSuffix(".jpg") ? String(uri.dropLast(4)) : uri
        // The block knows its file's name and not which workspace it is in, so the workspaces are
        // asked in turn. The stem is a uuid, so the first one holding it is the one that wrote it.
        let files = model.allStores.map { $0.imageFile(stem) }
        let decoded = await Task.detached(priority: .userInitiated) { () -> UIImage? in
            for f in files { if let d = try? Data(contentsOf: f), let i = UIImage(data: d) { return i.preparingForDisplay() ?? i } }
            return nil
        }.value
        image = decoded
        looked = true
    }

    var body: some View {
        content.task(id: uri) { await load() }
    }

    @ViewBuilder private var content: some View {
        if !looked {
            Color.clear.frame(height: 96)
        } else if let image {
            // A Button, not a tap gesture: this page carries a UIKit swipe, and a SwiftUI tap beside a
            // representable is the one that loses (see `InkBlockPreview`).
            Button { onView(image) } label: {
                Image(uiImage: image)
                    .resizable().scaledToFit()
                    .frame(maxWidth: Self.width(of: image.size))
                    .clipShape(RoundedRectangle(cornerRadius: Layout.cardRadius))
                    .overlay(RoundedRectangle(cornerRadius: Layout.cardRadius).stroke(y.tileBorder, lineWidth: 1))
                    .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .frame(maxWidth: .infinity, alignment: .leading)
            .accessibilityLabel("Image")
            .accessibilityHint("Open picture")
            .accessibilityIdentifier("picture.open.\(uri)")
        } else if let onMissing {
            Button(action: onMissing) { missing }.buttonStyle(.plain)
        } else {
            missing
        }
    }

    /// The tallest a picture is drawn on a page, `PICTURE_MAX_HEIGHT`: a phone screenshot at full
    /// width is a screen tall, and a page of them was all picture. The whole picture still shows,
    /// never cropped. Held by its width, which a scrolling page does propose; it proposes no height.
    private static let tallest: CGFloat = 320
    private static func width(of size: CGSize) -> CGFloat {
        size.width > 0 && size.height > 0 ? tallest * size.width / size.height : .infinity
    }

    private var missing: some View {
        // A line whose file is missing says so. Drawing nothing would make a block that is
        // plainly in the file look like a blank in the page.
        RoundedRectangle(cornerRadius: Layout.cardRadius).fill(y.surfaceHigh)
            .frame(height: 96)
            .overlay(
                VStack(spacing: 6) {
                    YantraIcon(mark: .image, size: YantraIcons.medium, tint: y.dim)
                    Text("Picture not in this workspace").font(Face.text(11.5)).foregroundStyle(y.dim)
                }
            )
    }
}
