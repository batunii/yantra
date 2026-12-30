import PhotosUI
import SwiftUI
import YantraCore

/// A task's page: the universal renderer's document mode. Blocks are lines; tapping a textual block
/// edits it in place; the type bar converts or inserts.
struct TaskPageView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.y) private var y
    @Binding var path: NavigationPath
    let nodeId: String
    @State private var editing: Int? = nil
    /// Which line that is, so a sync that moves the page's lines cannot send the words to another.
    /// Set and cleared with `editing`.
    @State private var line: LineRef?
    @State private var draft = ""
    /// Where the typing is in `draft`, in UTF-16 units — read from each edit, for `#`.
    @State private var caret = 0
    /// `#words` the open line has made labels of, still in `draft` until it is quiet or saved.
    @State private var closedWords = ClosedLabelWords()
    @State private var titleDraft = ""
    /// The title as the field was filled with it: only a title somebody changed is saved on leaving.
    @State private var titleWas = ""
    /// Deleting takes the page and everything inside it, and none of it comes back. The title is
    /// read back in the question because that is the one thing that stops the wrong page going.
    @State private var confirmingDelete = false
    /// One sheet, chosen by what was asked for: two `.sheet` modifiers on one view is one sheet
    /// (see `PropertyPills`).
    private enum PageSheet: Identifiable {
        case move, time
        var id: Int { self == .move ? 0 : 1 }
    }
    @State private var sheet: PageSheet?
    /// The open line is a task with things on its page, and Delete would take them.
    @State private var confirmingLineDelete = false
    @FocusState private var focus: Int?
    /// The page as last read. Reading and parsing the file in `body` did it on every keystroke; it
    /// is read on arrival and again whenever the index changes, which every write and sync does.
    @State private var page: PageDoc?
    /// Whether the node has been seen, so its going can be told from a page still loading.
    @State private var seen = false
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
            case .time:
                // The model is made when the sheet is, not on every redraw of the page.
                if let n = node, n.event != nil { EventSheet(target: .editing(n.id), cal: CalendarModel()) {} }
            }
        }
        .onAppear {
            // Marked first: `leave` only pops a page that is showing. Coming back to a page whose
            // node went while another was on top of it closes it then.
            shown = true
            page = model.storeFor(nodeId).readPage(nodeId)
            if node != nil { seen = true } else if seen { leave(); return }
            titleDraft = node?.title ?? ""; titleWas = titleDraft
        }
        // Leaving with a line or the title open saves it: Back, a tap on a notification, a child page.
        .onDisappear {
            shown = false
            if let e = editing { commit(e) }
            if titleDraft != titleWas { commitTitle() }
        }
        // `$index` publishes before the new value is stored, so the new value is the one handed in.
        .onReceive(model.$index) { ix in
            page = model.storeFor(nodeId).readPage(nodeId)
            if ix.nodes[nodeId] != nil { seen = true; follow() } else if seen, shown { leave() }
        }
    }

    /// The task or event has gone — deleted from its own sheet, or by a sync — so the page closes.
    /// Nothing open on it is saved: there is nowhere left to save it to.
    private func leave() {
        // Once: a second index change before the pop lands must not pop the page under this one.
        guard shown else { return }
        shown = false
        editing = nil; line = nil; focus = nil; titleWas = titleDraft
        DispatchQueue.main.async { if !path.isEmpty { path.removeLast() } }
    }

    private var document: some View {
        VStack(spacing: 0) {
            band
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    let blocks = page?.blocks ?? []
                    if blocks.isEmpty {
                        Button { addBlock(NodeType.paragraph) } label: {
                            Text("Write something…").font(Face.text(14.5)).foregroundStyle(y.dim).padding(.vertical, 12)
                        }.buttonStyle(.plain)
                    }
                    ForEach(Array(blocks.enumerated()), id: \.offset) { i, b in
                        BlockRow(pageId: nodeId, index: i, block: b, ordinal: ordinal(blocks, i), isEditing: editing == i, editing: $editing, line: $line, draft: $draft, caret: $caret,
                                 closedWords: $closedWords, focus: $focus, onBegin: { begin(i, b) }, onCommit: { commit(i) }, onOpen: { id in path.append(Route.node(id)) },
                            onOpenCalendar: { day in path.append(Route.calendar(day.description)) })
                    }
                    Color.clear.frame(height: 160).contentShape(Rectangle()).onTapGesture { addBlock(NodeType.paragraph) }
                }
                .padding(.leading, Layout.pageMargin).padding(.trailing, 20).padding(.top, 8)
            }
            labelStrip
            typeBar
        }
    }

    /// `#` in a task's row: the tags it could mean, and the typed word as a new one —
    /// `LabelSuggestions.kt`. Tasks only; a heading or a bullet has nowhere to put a label.
    @ViewBuilder
    private var labelStrip: some View {
        if editing != nil, let line, line.type == NodeType.task, !line.id.isEmpty,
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
    private func settleLabel(_ taskId: String, _ span: NSRange, _ name: String) {
        var attached = false
        model.write { try model.writerFor(nodeId).attachLabel(taskId, name, known: model.index); attached = true }
        // Refused (read-only, or the task has gone): the word stays in the title.
        guard attached else { return }
        let (next, at) = CaptureParse.withoutToken(draft, span)
        draft = next; caret = at
    }

    private var band: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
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
            }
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
            if !compact, let n = node, n.type == NodeType.task { PropertyPills(node: n) }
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
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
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

    // MARK: actions

    private func ordinal(_ blocks: [Block], _ i: Int) -> Int {
        guard case .numbered = blocks[i] else { return 0 }
        var n = 1, j = i - 1
        while j >= 0, case .numbered = blocks[j], blocks[j].indent == blocks[i].indent { n += 1; j -= 1 }
        return n
    }

    private func begin(_ i: Int, _ b: Block) {
        let tapped = LineRef(b, at: i)
        if let e = editing, e != i { commit(e) }
        // Saving the other line may have put a note above this one.
        // From the file: the index, and `page` with it, catch up a turn later.
        let at = tapped.find(in: model.storeFor(nodeId).readPage(nodeId)?.blocks ?? []) ?? i
        line = LineRef(b, at: at); editing = at; draft = b.text ?? ""; focus = at
        caret = draft.utf16.count; closedWords.reset()
    }

    private func commit(_ i: Int) {
        guard editing == i, let held = line else { return }
        // The words of labels already attached leave the text as it is now.
        let text = closedWords.take(from: draft, caret: caret).text
        editing = nil; line = nil; focus = nil
        model.write {
            if try !model.writerFor(nodeId).commitLine(pageId: nodeId, line: held, text: text), text != held.text {
                model.refusal = "That line changed elsewhere. What you typed is kept as a note."
            }
        }
    }

    /// A sync may have moved the open line: the field goes with it. One that has gone is closed, and
    /// what was typed on it kept.
    private func follow() {
        guard let e = editing, let held = line, let blocks = page?.blocks else { return }
        guard let at = held.find(in: blocks) else { commit(e); return }
        guard at != e else { return }
        line?.index = at; editing = at
        DispatchQueue.main.async { focus = at }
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
        guard let held = line else { return }
        editing = nil; line = nil
        model.write { try model.writerFor(nodeId).removeBlock(pageId: nodeId, line: held) }
    }

    private func commitTitle() {
        guard let n = node else { return }
        titleWas = titleDraft
        let t = titleDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        if n.type == NodeType.task { model.write { try model.writerFor(n.id).setTitle(n.id, t) } } else { model.write { try model.writerFor(n.id).renamePage(n.id, t) } }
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
        // Under the open line: read before saving it, which closes it.
        let after = editing
        if let e = editing { commit(e) }
        let name = UUID().uuidString.lowercased() + ".jpg"
        model.write {
            model.storeFor(nodeId).writeImage(String(name.dropLast(4)), bytes)
            _ = try model.writerFor(nodeId).addBlock(to: nodeId, type: NodeType.image, text: name, afterIndex: after)
        }
    }

    private func addBlock(_ type: String) {
        // Under the open line: read before saving it, which closes it.
        let after = editing
        if let e = editing { commit(e) }
        var newIndex = (page?.blocks.count ?? 0)
        model.write {
            _ = try model.writerFor(nodeId).addBlock(to: nodeId, type: type, text: "", afterIndex: after)
            newIndex = after.map { $0 + 1 } ?? newIndex
        }
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        page = fresh
        if type == NodeType.ink {
            if let inkId = fresh?.blocks[safe: newIndex], case let .ink(id, _, _) = inkId { path.append(Route.ink(id)) }
        } else if let b = fresh?.blocks[safe: newIndex] {
            line = LineRef(b, at: newIndex); editing = newIndex; draft = ""; caret = 0; closedWords.reset(); focus = newIndex
        }
    }

    /// The core's convert keeps a task's id when the line stays a task, and takes its page with it
    /// when it stops being one.
    private func convert(_ i: Int, to type: String) {
        guard editing == i, let held = line else { return }
        // A tap on the type bar, not typing: the field can take the attached words out now.
        let settled = closedWords.take(from: draft, caret: caret)
        if settled.text != draft { draft = settled.text; caret = settled.caret }
        let text = draft
        model.write {
            guard let now = try model.writerFor(nodeId).convertBlock(pageId: nodeId, line: held, to: type, text: text) else { return }
            line = now
        }
    }

    private func delete() {
        guard let n = node else { return }
        // Nothing on a page being deleted is saved on the way out.
        editing = nil; line = nil; titleWas = titleDraft
        let gone = model.write {
            let w = model.writerFor(n.id)
            if let (home, i) = w.locate(taskId: n.id) { try w.removeBlock(pageId: home, index: i) } else { try w.deletePage(n.id) }
        }
        // Refused (read-only), the page stays where it is, under the reason.
        // `shown` off first, so the index change the delete causes does not pop a second time.
        if gone, !path.isEmpty { shown = false; path.removeLast() }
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
    /// Which line `draft` belongs to now, read when the text changes.
    @Binding var editing: Int?
    /// The line `draft` belongs to, which is not `block` once a sync has moved the page's lines.
    @Binding var line: LineRef?
    @Binding var draft: String
    @Binding var caret: Int
    @Binding var closedWords: ClosedLabelWords
    var focus: FocusState<Int?>.Binding
    let onBegin: () -> Void
    let onCommit: () -> Void
    let onOpen: (String) -> Void
    /// Where an event line with no id of its own goes: the calendar, on its day. One with an id opens
    /// its own page, as it does from a list and as Android's `EventBlockRow` does on a page.
    let onOpenCalendar: (LocalDate) -> Void

    var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Spacer().frame(width: CGFloat(block.indent) * 20)
            switch block {
            case let .task(t):
                // A line written by hand has no id; the index knows it by its place.
                let n = model.index.nodes[t.id.isEmpty ? WorkspaceIndex.blockId(pageId: pageId, index: index) : t.id]
                YantraCheckbox(state: t.status == .done ? .done : t.status == .inProgress ? .inProgress : .open, size: 23) {
                    if let n { model.toggleDone(n) }
                }.padding(.top, 10)
                field(placeholder: "New task", font: Face.text(15, .medium), color: t.status == .done ? y.dim : y.ink, padding: 10)
                if !t.id.isEmpty {
                    Button { onOpen(t.id) } label: {
                        HStack(spacing: 4) {
                            let kids = model.index.openChildCount(t.id)
                            if kids > 0 { Text("\(kids)").font(Face.mono(11)).foregroundStyle(y.dim) }
                            YantraIcon(mark: .forward, size: YantraIcons.small, tint: y.dim)
                        }.padding(.top, 12)
                    }.buttonStyle(.plain)
                    .accessibilityLabel("Open task")
                }
            case .heading:
                field(placeholder: "Heading", font: Face.text(16, .heavy), color: y.ink, padding: 14)
            case .bullet:
                Text("•").font(Face.text(15)).foregroundStyle(y.secondary).frame(width: 22, alignment: .trailing).padding(.top, 6)
                item
            case .numbered:
                Text("\(ordinal).").font(Face.text(14.5)).foregroundStyle(y.secondary).frame(width: 22, alignment: .trailing).padding(.top, 6)
                item
            case .prose:
                field(placeholder: "Write something…", font: Face.text(14.5), color: y.ink, padding: 9)
            case let .ink(id, _, _):
                // On the page itself, no card: a sketch is one of the ways a page is written, not
                // an attachment behind a thumbnail.
                InkBlockPreview(inkId: id) { onOpen(id) }.padding(.vertical, 4)
            case let .image(uri, _, _):
                ImageBlock(uri: uri).padding(.vertical, 6)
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

    /// How long the field must be still before a finished `#word` leaves it (`ClosedLabelWords`).
    /// Long enough that a burst of typing is never cut into; Return or leaving the line takes the
    /// words at once.
    static let quietBeforeWordsLeave: TimeInterval = 0.6

    /// What a keystroke meant besides its letter: a marker that changes the line's kind
    /// (`BlockMarkdown`), a space or Enter that finishes a `#label` on a task, or Enter alone.
    private func typed(_ old: String, _ new: String) {
        // Every change counts, this line's or not: a quiet-moment removal asked for before it is stale.
        closedWords.edited()
        // `draft` is shared by every line: a change that is another line being loaded into it is not
        // typing here, and must not turn this line into something else.
        guard editing == index, let held = line else { return }
        let at = CaptureParse.caretAfter(before: old, after: new)
        caret = at
        if let become = BlockMarkdown.typed(old: old, new: new, currentType: held.type) {
            draft = become.rest
            caret = become.rest.utf16.count
            model.write {
                guard let now = try model.writerFor(pageId).convertBlock(pageId: pageId, line: held, to: become.type, text: become.rest) else { return }
                line = now
            }
            // A new kind of line is a new field, so the keyboard is asked back into it.
            DispatchQueue.main.async { focus.wrappedValue = index }
            return
        }
        // A finished `#word` becomes a label now; the word itself is not taken out of the field
        // here. Setting the text from this handler replaced keys typed after it (run 52642720402:
        // ` !High` and Return lost behind `#pets `), so it waits in `closedWords` and leaves the
        // text as it is when the field goes quiet or the line is saved.
        if held.type == NodeType.task, !held.id.isEmpty,
           let (span, name) = CaptureParse.labelClosedBy(before: old, beforeCaret: at - 1, after: new, afterCaret: at) {
            var attached = false
            model.write { try model.writerFor(pageId).attachLabel(held.id, name, known: model.index); attached = true }
            // The word leaves the title only once the label is on the task.
            if attached { closedWords.closed(name, near: span.location) }
        } else if held.type == NodeType.task, !held.id.isEmpty,
                  let closed = CaptureParse.labelsClosedByInsertion(before: old, after: new) {
            // Several keystrokes in one change: see `labelsClosedByInsertion`.
            var attached = false
            model.write {
                let writer = model.writerFor(pageId)
                for name in closed.names { try writer.attachLabel(held.id, name, known: model.index) }
                attached = true
            }
            if attached { for name in closed.names { closedWords.closed(name, near: at) } }
        }
        if !closedWords.isEmpty { takeWordsWhenQuiet(held) }
        // A line is one line of the file. Return — wherever the caret is — closes it, as Return at
        // the end always has; a pasted break becomes a space. (Android splits the line at the caret,
        // P1 in docs/IOS_PARITY.md, still to come.)
        if OneLine.hasBreak(new) {
            let breaks = new.unicodeScalars.filter { OneLine.hasBreak(String($0)) }.count
            let typedReturn = !OneLine.hasBreak(old) && breaks == 1
                && (new.hasSuffix("\n") || new.utf16.count == old.utf16.count + 1)
            if typedReturn {
                draft = String(String.UnicodeScalarView(new.unicodeScalars.filter { !OneLine.hasBreak(String($0)) }))
                onCommit()
            } else {
                draft = OneLine.spaces(new)
            }
        }
    }

    /// Takes the finished words out once nothing has been typed for a moment, from the text as it
    /// is then. Any change after this was asked for makes it stale (`ClosedLabelWords.settle`).
    private func takeWordsWhenQuiet(_ held: LineRef) {
        let mark = closedWords.edits
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.quietBeforeWordsLeave) {
            guard editing == index, line?.id == held.id,
                  let settled = closedWords.settle(draft, caret: caret, ifStill: mark),
                  settled.text != draft else { return }
            draft = settled.text
            caret = settled.caret
        }
    }

    /// The text of a bullet or numbered line: a line that is exactly one picture embed shows the
    /// picture until it is tapped to edit.
    @ViewBuilder
    private var item: some View {
        if !isEditing, let picture = ImageEmbed.idOf(block.text) {
            ImageBlock(uri: picture).padding(.vertical, 6).onTapGesture(perform: onBegin)
        } else {
            field(placeholder: "List item", font: Face.text(14.5), color: y.ink, padding: 6)
        }
    }

    @ViewBuilder
    private func field(placeholder: String, font: Font, color: Color, padding: CGFloat) -> some View {
        if isEditing {
            TextField(placeholder, text: $draft, axis: .vertical)
                .font(font).foregroundStyle(color).focused(focus, equals: index)
                .onSubmit(onCommit).submitLabel(.done)
                .onChange(of: draft) { old, new in typed(old, new) }
                .padding(.vertical, padding)
        } else {
            let text = block.text ?? ""
            // A line carrying links is drawn by `LinkedText`, which makes each one tappable and
            // renders it as the target's *current* title. A line without them stays a plain Text
            // inside a Button — the ordinary case, and the one where a tap anywhere should start
            // editing rather than navigate.
            if Links.hasLink(text) {
                LinkedText(text: text, font: font, color: color, open: onOpen)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.vertical, padding)
                    .contentShape(Rectangle())
                    .onTapGesture(perform: onBegin)
            } else {
                Button(action: onBegin) {
                    Text(text.isEmpty ? placeholder : inlinePlain(text)).font(font).foregroundStyle(text.isEmpty ? y.dim : color)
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
    let node: Node
    /// One sheet, chosen by what was tapped.
    ///
    /// Two `.sheet` modifiers on one view is not two sheets: SwiftUI honours one and silently drops
    /// the rest, so "+ Label" opened nothing while Due worked, and the pill looked broken rather
    /// than unimplemented. One presentation, one modifier, and adding a third kind cannot
    /// reintroduce it.
    private enum PillSheet: Identifiable {
        case due, label, assignee
        var id: Int {
            switch self { case .due: return 0; case .label: return 1; case .assignee: return 2 }
        }
    }
    @State private var presented: PillSheet?
    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                if let due = node.due { pill("Due · " + dueLabel(due) + (due.reminders.isEmpty ? "" : (due.reminders.count == 1 ? " · 🔔" : " · 🔔\(due.reminders.count)")), color: isOverdue(node) ? y.overdue : y.due, ghost: false, id: "task.due") { presented = .due } }
                if let p = node.priority { pill("Priority · " + p, color: y.priority(p) ?? y.secondary, ghost: false) { cyclePriority() } }
                ForEach(node.labels, id: \.self) { l in
                    // Tap detaches, as on Android; a long press recolours — `LabelChip`'s
                    // `onLongClick`. A context menu is iOS's long press: it cancels the tap, so
                    // holding a label to recolour it cannot also take it off the task.
                    pill("#\(l)", color: LabelPalette.color(l, registry: model.index.labels, dark: y.dark, neutral: y.secondary),
                         ghost: false, id: "task.label.\(l)") {
                        model.write { try model.writerFor(node.id).editTask(node.id) { t in var x = t; x.labels.removeAll { $0 == l }; return x } }
                    }
                    .accessibilityValue(colourName(l))
                    .accessibilityHint("Removes the label from this task")
                    .contextMenu { recolourMenu(l) }
                }
                if let who = node.assignee {
                    pill("@\(who)", color: y.accentText, ghost: false, id: "task.assignee") { presented = .assignee }
                }
                if node.due == nil { pill("+ Due", color: y.muted, ghost: true) { presented = .due } }
                if node.priority == nil { pill("+ Priority", color: y.muted, ghost: true) { cyclePriority() } }
                pill("+ Label", color: y.muted, ghost: true) { presented = .label }
                if node.assignee == nil { pill("+ Who", color: y.muted, ghost: true, id: "task.assign") { presented = .assignee } }
            }
        }
        .sheet(item: $presented) { which in
            switch which {
            case .due: DueSheet(node: node)
            case .label: LabelPicker(node: node)
            case .assignee: AssigneeSheet(node: node)
            }
        }
    }
    /// The five palette colours and the neutral — Android's `SwatchStrip`, as a menu. A closed set,
    /// and tapping one commits: there is nothing to confirm about a colour you can see.
    @ViewBuilder
    private func recolourMenu(_ label: String) -> some View {
        let current = LabelPalette.stored(label, registry: model.index.labels)
        Picker("Colour", selection: Binding(
            get: { current },
            set: { c in model.write { try model.writerFor(node.id).setLabelColor(label, c) } })) {
            ForEach(LabelPalette.swatches, id: \.name) { sw in
                Label { Text(sw.name) } icon: { Image(uiImage: dot(LabelPalette.display(sw.light, dark: y.dark))) }
                    .tag(Optional(sw.light))
            }
            Label { Text("No colour") } icon: { Image(uiImage: dot(nil)) }.tag(Int64?.none)
        }
        .pickerStyle(.inline)
    }

    /// What a label is wearing, in words — the colour is otherwise the only way it is said.
    private func colourName(_ label: String) -> String {
        guard let stored = LabelPalette.stored(label, registry: model.index.labels) else { return "No colour" }
        return LabelPalette.swatches.first { $0.light == stored || $0.dark == stored }?.name ?? "Custom colour"
    }

    /// A menu row's swatch. Drawn as original rendering, or the menu tints every dot the same.
    private func dot(_ argb: Int64?) -> UIImage {
        let colour = argb.map { UIColor(Color(argb: UInt32(truncatingIfNeeded: $0))) } ?? UIColor(y.dim)
        return UIGraphicsImageRenderer(size: CGSize(width: 16, height: 16)).image { _ in
            colour.setFill(); UIBezierPath(ovalIn: CGRect(x: 1, y: 1, width: 14, height: 14)).fill()
        }.withRenderingMode(.alwaysOriginal)
    }

    private func cyclePriority() {
        let order: [String?] = ["High", "Medium", "Low", nil]
        // A priority written by hand as "low" is Low: it was not found and the tap jumped to High.
        let i = order.firstIndex { $0?.lowercased() == node.priority?.lowercased() } ?? 3
        model.write { try model.writerFor(node.id).setPriority(node.id, order[(i + 1) % order.count]) }
    }
    private func pill(_ text: String, color: Color, ghost: Bool, id: String? = nil,
                      action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(text).font(Face.text(11.5, .semibold)).foregroundStyle(color).padding(.horizontal, 9).padding(.vertical, 5)
                .background(RoundedRectangle(cornerRadius: 5).fill(ghost ? .clear : color.opacity(0.14)))
                .overlay(RoundedRectangle(cornerRadius: 5).stroke(color.opacity(ghost ? 0.55 : 0), style: StrokeStyle(lineWidth: 1, dash: ghost ? [6, 4] : [])))
                .opacity(ghost ? 0.7 : 1)
                // The pill is drawn 24 pt tall; the place a finger can land is 44, so a tap aimed at
                // the row of pills lands on the one under it rather than the gap.
                .frame(minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier(id ?? "")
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
            Image(uiImage: image)
                .resizable().scaledToFit()
                .frame(maxWidth: .infinity)
                .clipShape(RoundedRectangle(cornerRadius: Layout.cardRadius))
                .overlay(RoundedRectangle(cornerRadius: Layout.cardRadius).stroke(y.tileBorder, lineWidth: 1))
                .accessibilityLabel("Image")
        } else {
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
}
