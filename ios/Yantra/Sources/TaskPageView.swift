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
    /// What the open line has acted on but still shows: finished `#words`, and the "1. " that made it
    /// a list. Left out when it is saved.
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
            CopiedPictureWatch.shared.look()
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
                        BlockRow(pageId: nodeId, index: i, block: b, ordinal: ordinal(blocks, i), isEditing: editing == i, draft: $draft,
                                 closedWords: closedWords, focus: $focus, onBegin: { begin(i, b) }, onCommit: { commit(i) }, onTyped: { typed(i, $0, $1) },
                            onDelete: { remove(i, b) }, onView: { look(at: $0) }, onOpen: { id in path.append(Route.node(id)) },
                            onOpenCalendar: { day in path.append(Route.calendar(day.description)) })
                    }
                    Color.clear.frame(height: 160).contentShape(Rectangle()).onTapGesture { addBlock(NodeType.paragraph) }
                }
                .padding(.leading, Layout.pageMargin).padding(.trailing, 20).padding(.top, 8)
            }
            // On the page's scroll view and not on the picture: a sync can take the line away while
            // its picture is being looked at. Not beside `.sheet` on the page either (one
            // presentation a view, see `PropertyPills`).
            .fullScreenCover(item: $viewing) { PictureViewer(image: $0.image) }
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
                // First of all while it is offered: it exists only because something was just copied,
                // and at the far end of a bar that scrolls it was offered and never seen.
                PastePictureKey(onPaste: pastePicture)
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
        caret = draft.utf16.count; closedWords.reset(holding: draft)
    }

    /// Saves and closes the open line. Returns where its words are on the page now, which is not
    /// always where the line was opened (`WorkspaceWriter.closeLine`): whatever goes under it is put by
    /// this. Nil when the line has gone and nothing was typed on it.
    @discardableResult
    private func commit(_ i: Int) -> Int? {
        guard editing == i, let held = line else { return nil }
        // The words of labels already attached leave the text as it is now.
        let text = closedWords.take(from: draft, caret: caret).text
        editing = nil; line = nil; focus = nil
        // Refused, the page is as it was.
        var closed = WorkspaceWriter.Closed.saved(at: held.index)
        model.write {
            closed = try model.writerFor(nodeId).closeLine(pageId: nodeId, line: held, text: text)
            if case .kept = closed {
                model.refusal = "That line changed elsewhere. What you typed is kept as a note."
            }
        }
        return closed.at
    }

    /// Return with words after it: this line is saved without them, and they open on a new one below,
    /// of the same kind and at the same depth (`NodePageViewModel.splitBlock`).
    private func split(_ i: Int, _ after: String) {
        guard editing == i, let held = line else { return }
        // Gone, and nothing was typed on it: they go where it was.
        let under = commit(i) ?? held.index - 1
        // From the file, for the reason in `begin`.
        let depth = model.storeFor(nodeId).readPage(nodeId)?.blocks[safe: under]?.indent ?? 0
        addBlock(BlockMarkdown.kindAfterReturn(held.type), text: after, under: under, indent: depth)
    }

    /// A picture tapped: the line being written is saved and the keyboard goes, as a tap on any other
    /// line does, and the picture opens.
    private func look(at image: UIImage) {
        if let e = editing { commit(e) }
        viewing = OpenedPicture(image: image)
    }

    /// Delete from a picture's long press.
    private func remove(_ i: Int, _ b: Block) {
        // Found again by what it is, so it does not matter that saving the open line can put a note
        // above it.
        let held = LineRef(b, at: i)
        if let e = editing { commit(e) }
        model.write { try model.writerFor(nodeId).removeBlock(pageId: nodeId, line: held) }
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
        // Under the open line, where saving it leaves it.
        let after = editing.flatMap { commit($0) }
        let name = UUID().uuidString.lowercased() + ".jpg"
        model.write {
            try model.storeFor(nodeId).saveImage(String(name.dropLast(4)), bytes)
            _ = try model.writerFor(nodeId).addBlock(to: nodeId, type: NodeType.image, text: name, afterIndex: after)
        }
    }

    /// The picture on the clipboard, put where the typing is: an item on a list line, and the typing
    /// goes on to a new line after it (`WorkspaceWriter.pastePicture`). With no line open it goes at
    /// the end, as one from the library does.
    private func pastePicture(_ raw: Data?) {
        Task {
            let bytes = await Task.detached(priority: .userInitiated) { raw.flatMap(ImageImport.prepare) }.value
            guard let bytes else { model.refusal = "Couldn't paste that image"; return }
            // A line that has gone is no place to put it.
            guard let e = editing, let at = commit(e) else { addImage(bytes); return }
            let id = UUID().uuidString.lowercased()
            var next: Int?
            model.write {
                try model.storeFor(nodeId).saveImage(id, bytes)
                next = try model.writerFor(nodeId).pastePicture(id, on: nodeId, at: at)
            }
            let fresh = model.storeFor(nodeId).readPage(nodeId)
            page = fresh
            if let next, let b = fresh?.blocks[safe: next] { startTyping(on: b, at: next) }
        }
    }

    /// The typing starts on a line just made.
    private func startTyping(on b: Block, at i: Int) {
        line = LineRef(b, at: i); editing = i; draft = b.text ?? ""; caret = draft.utf16.count; closedWords.reset(holding: draft); focus = i
    }

    private func addBlock(_ type: String, text: String = "", under: Int? = nil, indent: Int = 0) {
        // Under the open line, where saving it leaves it.
        let saved = editing.flatMap { commit($0) }
        let after = under ?? saved
        let added = model.write {
            _ = try model.writerFor(nodeId).addBlock(to: nodeId, type: type, text: text, afterIndex: after, indent: indent)
        }
        let fresh = model.storeFor(nodeId).readPage(nodeId)
        page = fresh
        guard added else { return }
        // Where `addBlock` put it: under that line, or last.
        let last = (fresh?.blocks.count ?? 0) - 1
        let newIndex = after.map { min($0 + 1, last) } ?? last
        if type == NodeType.ink {
            if let inkId = fresh?.blocks[safe: newIndex], case let .ink(id, _, _) = inkId { path.append(Route.ink(id)) }
        } else if let b = fresh?.blocks[safe: newIndex] {
            startTyping(on: b, at: newIndex)
        }
    }

    // MARK: typing

    /// What a change to the open line's field meant besides its letters: a marker that says what the
    /// line is (`BlockMarkdown`), a space or Return that finishes a `#label` on a task, or Return alone.
    ///
    /// **Nothing here sets the field's text while the line stays open.** Keys can be queued below
    /// SwiftUI where this cannot see them, and a text set under them replaces them (`ClosedLabelWords`,
    /// run 52642720402). What was acted on waits in `closedWords` and is left out when the line is saved.
    private func typed(_ i: Int, _ old: String, _ new: String) {
        // `draft` is shared by every line: a change that is another line being loaded into it is not
        // typing here, and must not turn this line into something else.
        guard editing == i, var held = line else { return }
        closedWords.edited(from: old, to: new, at: ProcessInfo.processInfo.systemUptime)
        var closing = false
        // Not once Return has closed the line: a paste just after it was read as more typing.
        defer { if !closing { closedWords.handled(at: ProcessInfo.processInfo.systemUptime) } }
        let at = CaptureParse.caretAfter(before: old, after: new)
        caret = at
        if let become = closedWords.markerTyped(from: old, to: new, currentType: held.type), become.type != held.type {
            let rest = OneLine.spaces(closedWords.taken(from: new, caret: at).text)
            var became = false
            model.write {
                guard let now = try model.writerFor(nodeId).convertBlock(pageId: nodeId, line: held, to: become.type, text: rest) else { return }
                became = true
                // At once: a change to the index looks for the open line by what this says it is.
                line = now
                held = now
            }
            // Refused, or the line has gone: the marker is still words, and is saved as words.
            if !became { closedWords.markerRefused() }
            // The field is the same one (see `BlockRow.body`); this only puts the keyboard back if it went.
            DispatchQueue.main.async { if let e = editing { focus = e } }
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
        // A line is one line of the file. Return closes it, and with words after the caret those go
        // to a new line under it, as on Android. (At the end Android opens an empty one; P1 in
        // docs/IOS_PARITY.md.) Breaks pasted several at a time are left in the field and saved as
        // spaces. A write above may have moved the line, so it is closed where it is now.
        guard let enter, let here = editing else { return }
        closing = true
        let parts = closedWords.returned(new, at: enter.at, typed: enter.typed)
        draft = parts.before
        guard let after = parts.after else { commit(here); return }
        split(here, after)
        // Keys typed after the Return, in the same run, are typing on the new line: a finished tag, a
        // marker or another Return among them counts there, where a paste is only words.
        guard inBurst, enter.typed > 0, let next = editing else { return }
        // As typed: the file does not keep the spaces at the end of a line.
        draft = after
        closedWords.reset(holding: parts.stood)
        closedWords.handled(at: ProcessInfo.processInfo.systemUptime)
        typed(next, parts.stood, after)
    }

    /// The core's convert keeps a task's id when the line stays a task, and takes its page with it
    /// when it stops being one.
    private func convert(_ i: Int, to type: String) {
        guard editing == i, let held = line else { return }
        // Written without what is waiting to leave, and the field left as it is: it is still open.
        let text = closedWords.taken(from: draft, caret: caret).text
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
    /// The open line's text, shared by every row.
    @Binding var draft: String
    let closedWords: ClosedLabelWords
    var focus: FocusState<Int?>.Binding
    let onBegin: () -> Void
    let onCommit: () -> Void
    /// The field went from one text to another (`TaskPageView.typed`).
    let onTyped: (String, String) -> Void
    let onDelete: () -> Void
    /// A picture tapped.
    let onView: (UIImage) -> Void
    let onOpen: (String) -> Void
    /// Where an event line with no id of its own goes: the calendar, on its day. One with an id opens
    /// its own page, as it does from a list and as Android's `EventBlockRow` does on a page.
    let onOpenCalendar: (LocalDate) -> Void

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
                    .contextMenu { deleteKey }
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
                if let n { model.toggleDone(n) }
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
                // Android's long press selects the line. Here a tap used to open it for editing, and
                // now opens the picture, so the line's own keys are under the long press.
                .contextMenu {
                    Button("Edit line", action: onBegin)
                    deleteKey
                }
        } else {
            field(placeholder: look.placeholder, font: look.font, color: look.color, padding: look.padding)
        }
    }

    private var listPicture: String? {
        switch block {
        case .bullet, .numbered: return ImageEmbed.idOf(block.text)
        default: return nil
        }
    }

    private var deleteKey: some View { Button("Delete", role: .destructive, action: onDelete) }

    /// How each kind of line is set.
    private var look: (placeholder: String, font: Font, color: Color, padding: CGFloat) {
        switch block {
        case let .task(t): return ("New task", Face.text(15, .medium), t.status == .done ? y.dim : y.ink, 10)
        case .heading: return ("Heading", Face.text(16, .heavy), y.ink, 14)
        case .bullet, .numbered: return ("List item", Face.text(14.5), y.ink, 6)
        default: return ("Write something…", Face.text(14.5), y.ink, 9)
        }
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

    @ViewBuilder
    private func field(placeholder: String, font: Font, color: Color, padding: CGFloat) -> some View {
        if isEditing {
            TextField(placeholder, text: $draft, axis: .vertical)
                .font(font).foregroundStyle(color).focused(focus, equals: index)
                .onSubmit(onCommit).submitLabel(.done)
                .onChange(of: draft) { old, new in onTyped(old, new) }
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
        case due, label, assignee, recolour(String)
        var id: String {
            switch self {
            case .due: return "due"
            case .label: return "label"
            case .assignee: return "assignee"
            case let .recolour(name): return "recolour." + name
            }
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
                    // `onLongClick`. Only one of the two is ever heard, so holding a label to
                    // recolour it cannot also take it off the task.
                    pill("#\(l)", color: LabelPalette.color(l, registry: model.index.labels, dark: y.dark, neutral: y.secondary),
                         ghost: false, id: "task.label.\(l)", held: { presented = .recolour(l) }) {
                        model.write { try model.writerFor(node.id).editTask(node.id) { t in var x = t; x.labels.removeAll { $0 == l }; return x } }
                    }
                    .accessibilityValue(colourName(l))
                    .accessibilityHint("Removes the label from this task")
                    .accessibilityAction(named: "Change colour") { presented = .recolour(l) }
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
            case let .recolour(name): LabelColourSheet(node: node, label: name)
            }
        }
    }
    /// What a label is wearing, in words — the colour is otherwise the only way it is said.
    private func colourName(_ label: String) -> String {
        guard let stored = LabelPalette.stored(label, registry: model.index.labels) else { return "No colour" }
        return LabelPalette.swatches.first { $0.light == stored || $0.dark == stored }?.name ?? "Custom colour"
    }

    private func cyclePriority() {
        let order: [String?] = ["High", "Medium", "Low", nil]
        // A priority written by hand as "low" is Low: it was not found and the tap jumped to High.
        let i = order.firstIndex { $0?.lowercased() == node.priority?.lowercased() } ?? 3
        model.write { try model.writerFor(node.id).setPriority(node.id, order[(i + 1) % order.count]) }
    }
    /// With `held`, a long press does that instead of `action`. A `Button` cannot be held without also
    /// being tapped when the finger lifts, so such a pill is its face with the two gestures on it.
    @ViewBuilder
    private func pill(_ text: String, color: Color, ghost: Bool, id: String? = nil, held: (() -> Void)? = nil,
                      action: @escaping () -> Void) -> some View {
        if let held {
            pillFace(text, color: color, ghost: ghost)
                .onTapGesture(perform: action)
                .onLongPressGesture(perform: held)
                .accessibilityAddTraits(.isButton)
                .accessibilityAction { action() }
                .accessibilityIdentifier(id ?? "")
        } else {
            Button(action: action) { pillFace(text, color: color, ghost: ghost) }
                .buttonStyle(.plain)
                .accessibilityIdentifier(id ?? "")
        }
    }
    private func pillFace(_ text: String, color: Color, ghost: Bool) -> some View {
        Text(text).font(Face.text(11.5, .semibold)).foregroundStyle(color).padding(.horizontal, 9).padding(.vertical, 5)
            .background(RoundedRectangle(cornerRadius: 5).fill(ghost ? .clear : color.opacity(0.14)))
            .overlay(RoundedRectangle(cornerRadius: 5).stroke(color.opacity(ghost ? 0.55 : 0), style: StrokeStyle(lineWidth: 1, dash: ghost ? [6, 4] : [])))
            .opacity(ghost ? 0.7 : 1)
            // The pill is drawn 24 pt tall; the place a finger can land is 44, so a tap aimed at
            // the row of pills lands on the one under it rather than the gap.
            .frame(minHeight: 44)
            .contentShape(Rectangle())
    }
}

/// A label's colour: the palette in hue order, wrapping, and the neutral at the end — Android's
/// `LabelSwatchRow` in its dialog, laid out as `LabelPicker` lays out the same swatches. A closed set,
/// and tapping one commits: there is nothing to confirm about a colour you can see.
private struct LabelColourSheet: View {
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
